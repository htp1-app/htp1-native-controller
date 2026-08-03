package app.htp1.shared.connection

import app.htp1.shared.protocol.MsoFrame
import app.htp1.shared.transport.Transport
import app.htp1.shared.transport.TransportConnection
import app.htp1.shared.transport.TransportException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

sealed interface ConnectionPhase {
    data object Idle : ConnectionPhase
    data class Connecting(val attempt: Int) : ConnectionPhase
    data object Open : ConnectionPhase
    data class Retrying(val attempt: Int, val nextDelayMs: Long) : ConnectionPhase
}

/**
 * Owns the connect/reconnect lifecycle over a [Transport]. Ports the proven
 * patterns from the reference clients:
 *
 * - Reconnect pacing 1000 ms → ×1.1 → cap 5000 ms (ReconnectingWebSocket's
 *   settings, as the stock web UI uses).
 * - **Connected-on-first-message:** the phase flips to [ConnectionPhase.Open]
 *   (and backoff resets) only when the first `mso` frame arrives, not when the
 *   socket opens.
 * - Network regain (via [NetworkMonitor]) skips the remaining backoff delay.
 * - Keepalive: `getmso` is sent on open and every [Config.keepaliveMs] while
 *   connected — this doubles as the status re-poll, because firmware does not
 *   broadcast `status`/`videostat` changes.
 *
 * Restarting with a new host cancels the old loop before the new one dials, so
 * a superseded connection can never tear down its replacement (the bug the
 * reference implementations guarded with generation counters).
 *
 * [scope] must be single-threaded (e.g. Dispatchers.Main) — all state is
 * confined to it.
 */
class ConnectionEngine(
    private val transport: Transport,
    private val scope: CoroutineScope,
    private val networkMonitor: NetworkMonitor = NetworkMonitor.Always,
    private val config: Config = Config(),
) {
    data class Config(
        val minRetryMs: Long = 1_000,
        val maxRetryMs: Long = 5_000,
        val retryGrowth: Double = 1.1,
        val keepaliveMs: Long = 10_000,
    )

    private val _phase = MutableStateFlow<ConnectionPhase>(ConnectionPhase.Idle)
    val phase: StateFlow<ConnectionPhase> = _phase

    private val _frames = MutableSharedFlow<MsoFrame>(extraBufferCapacity = 64)
    val frames: SharedFlow<MsoFrame> = _frames

    private var loopJob: Job? = null
    private var connection: TransportConnection? = null

    /** Starts (or restarts, e.g. with a new host) the connection loop. */
    fun start(host: String) {
        val previous = loopJob
        loopJob = scope.launch {
            previous?.cancelAndJoin()
            runLoop(host)
        }
    }

    fun stop() {
        loopJob?.cancel()
        loopJob = null
        _phase.value = ConnectionPhase.Idle
    }

    /** Sends one frame if connected; returns false (dropping it) otherwise. */
    suspend fun send(frame: MsoFrame): Boolean {
        val conn = connection ?: return false
        return try {
            conn.send(frame.encode())
            true
        } catch (_: TransportException) {
            false
        }
    }

    private suspend fun runLoop(host: String) = coroutineScope {
        val regained = Channel<Unit>(Channel.CONFLATED)
        val watcher = launch {
            var last = true
            networkMonitor.available.collect { available ->
                if (available && !last) regained.trySend(Unit)
                last = available
            }
        }
        try {
            var attempt = 1
            var delayMs = config.minRetryMs
            while (isActive) {
                _phase.value = ConnectionPhase.Connecting(attempt)
                var gotFirstState = false
                try {
                    val conn = transport.open(host)
                    connection = conn
                    try {
                        coroutineScope {
                            val keepalive = launch {
                                while (true) {
                                    conn.send(MsoFrame("getmso", null).encode())
                                    delay(config.keepaliveMs)
                                }
                            }
                            conn.incoming.collect { text ->
                                val frame = MsoFrame.parse(text)
                                if (!gotFirstState && frame.verb == "mso") {
                                    gotFirstState = true
                                    attempt = 1
                                    delayMs = config.minRetryMs
                                    _phase.value = ConnectionPhase.Open
                                }
                                _frames.emit(frame)
                            }
                            keepalive.cancelAndJoin()
                        }
                    } finally {
                        connection = null
                        conn.close()
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Dial or mid-connection failure — fall through to retry.
                    // Broader than TransportException on purpose: any foreign
                    // exception escaping a transport must mean "reconnect",
                    // never an app-killing uncaught coroutine exception.
                }
                if (!isActive) break
                _phase.value = ConnectionPhase.Retrying(attempt, delayMs)
                // Wait out the backoff, but wake immediately on network regain.
                withTimeoutOrNull(delayMs) { regained.receive() }
                delayMs = (delayMs * config.retryGrowth).toLong().coerceAtMost(config.maxRetryMs)
                attempt++
            }
        } finally {
            watcher.cancel()
        }
    }
}
