package app.htp1.shared.client

import app.htp1.shared.connection.ConnectionEngine
import app.htp1.shared.connection.ConnectionPhase
import app.htp1.shared.protocol.JsonPatch
import app.htp1.shared.protocol.MsoFrame
import app.htp1.shared.protocol.PatchOp
import app.htp1.shared.state.MsoView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

sealed interface MsoEvent {
    data class ProtocolError(val verb: String, val reason: String) : MsoEvent
    data class UnknownVerb(val verb: String) : MsoEvent
    data class DeviceError(val payload: String?) : MsoEvent
    data class PatchFailures(val failures: List<JsonPatch.Failure>) : MsoEvent
}

/**
 * The mso protocol state machine — a 1:1 port of the reference web client's
 * behavior (`useMso.js`):
 *
 * - `mso` frame → replace the raw state tree (or, when writes are in flight
 *   or this is a re-poll, replace only the `status`/`videostat` subtrees the
 *   re-poll exists to refresh).
 * - Writes apply to local state IMMEDIATELY (optimistic), then batch out via
 *   [DebouncedBatcher] as `changemso`.
 * - Sent ops sit in an awaiting-response list. `msoupdate` echoes remove
 *   their op by deep equality; non-echo (external) updates are held and
 *   applied only once nothing is awaiting — device echoes never fight the
 *   user's in-flight edits.
 * - Disconnection clears the in-flight bookkeeping (the next full `mso`
 *   resyncs truth); the last known state stays visible.
 *
 * Must be driven from a single-threaded scope.
 */
class MsoClient(
    private val engine: ConnectionEngine,
    scope: CoroutineScope,
    debounceMs: Long = 250,
    maxWaitMs: Long = 375,
) {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    private var raw: JsonObject? = null
    private val awaiting = mutableListOf<PatchOp>()
    private val heldExternal = mutableListOf<PatchOp>()

    private val _view = MutableStateFlow<MsoView?>(null)
    val view: StateFlow<MsoView?> = _view

    val connection: StateFlow<ConnectionPhase> = engine.phase

    private val _events = MutableSharedFlow<MsoEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<MsoEvent> = _events

    private val batcher = DebouncedBatcher(scope, debounceMs, maxWaitMs) { ops -> sendOps(ops) }

    init {
        scope.launch { engine.frames.collect(::onFrame) }
        scope.launch {
            engine.phase.collect { phase ->
                if (phase !is ConnectionPhase.Open) {
                    awaiting.clear()
                    heldExternal.clear()
                }
            }
        }
    }

    /** Current raw value at [path], if any — used for no-op suppression. */
    fun currentValue(path: String): kotlinx.serialization.json.JsonElement? {
        var node: kotlinx.serialization.json.JsonElement = raw ?: return null
        val segments = JsonPatch.parsePointer(path) ?: return null
        for (segment in segments) {
            node = when (node) {
                is JsonObject -> node[segment] ?: return null
                is kotlinx.serialization.json.JsonArray ->
                    segment.toIntOrNull()?.let { node.getOrNull(it) } ?: return null
                else -> return null
            }
        }
        return node
    }

    /**
     * Optimistically applies [op] and queues it for debounced send. No-ops if
     * no state has been received yet (the UI is disabled then anyway) or the
     * value already matches.
     */
    fun set(op: PatchOp) {
        if (raw == null) return
        if (op.op == "replace" && currentValue(op.path) == op.value) return
        applyLocal(listOf(op))
        batcher.enqueue(op)
    }

    /**
     * Applies and sends [ops] immediately, bypassing the debounce window.
     * Used by sequences whose TEMPORAL separation matters (the Dirac input
     * guard sleeps between writes — batching would defeat it).
     */
    suspend fun setNow(ops: List<PatchOp>) {
        if (raw == null) return
        applyLocal(ops)
        sendOps(ops)
    }

    private suspend fun sendOps(ops: List<PatchOp>) {
        if (ops.isEmpty()) return
        val payload = json.encodeToString(ops)
        val sent = engine.send(MsoFrame("changemso", payload))
        if (sent) awaiting.addAll(ops)
        // On send failure the ops are dropped; the periodic full `mso` re-poll
        // resyncs local state to device truth.
    }

    private fun applyLocal(ops: List<PatchOp>) {
        val current = raw ?: return
        val result = JsonPatch.apply(current, ops)
        if (result.failures.isNotEmpty()) {
            _events.tryEmit(MsoEvent.PatchFailures(result.failures))
        }
        raw = result.root
        _view.value = MsoView.from(result.root)
    }

    private fun onFrame(frame: MsoFrame) {
        when (frame.verb) {
            "mso" -> onFullState(frame)
            "msoupdate" -> onUpdate(frame)
            "error" -> _events.tryEmit(MsoEvent.DeviceError(frame.payload))
            // Verbs this app deliberately doesn't consume (vuupdate, avcui
            // replies, btevent, …) are surfaced as events, never fatal.
            else -> _events.tryEmit(MsoEvent.UnknownVerb(frame.verb))
        }
    }

    private fun onFullState(frame: MsoFrame) {
        val parsed = frame.payload?.let {
            try {
                json.parseToJsonElement(it).jsonObject
            } catch (e: Exception) {
                _events.tryEmit(MsoEvent.ProtocolError("mso", e.message ?: "unparseable payload"))
                return
            }
        } ?: return
        val current = raw
        raw = if (current == null || (awaiting.isEmpty() && heldExternal.isEmpty())) {
            // First state, or nothing in flight: adopt device truth wholesale.
            parsed
        } else {
            // Writes in flight: this is the keepalive re-poll. Refresh only the
            // subtrees the re-poll exists for; don't stomp optimistic edits.
            JsonObject(
                current.toMutableMap().apply {
                    parsed["status"]?.let { put("status", it) }
                    parsed["videostat"]?.let { put("videostat", it) }
                }
            )
        }
        _view.value = MsoView.from(raw!!)
    }

    private fun onUpdate(frame: MsoFrame) {
        val payload = frame.payload ?: return
        val ops: List<PatchOp> = try {
            // Firmware normally sends an array; tolerate a single bare op too.
            if (payload.trimStart().startsWith("[")) {
                json.decodeFromString<List<PatchOp>>(payload)
            } else {
                listOf(json.decodeFromString<PatchOp>(payload))
            }
        } catch (e: Exception) {
            _events.tryEmit(MsoEvent.ProtocolError("msoupdate", e.message ?: "unparseable payload"))
            return
        }
        for (op in ops) {
            val echoIndex = awaiting.indexOfFirst { it == op }
            if (echoIndex >= 0) {
                // Our own write coming back: already applied optimistically.
                awaiting.removeAt(echoIndex)
            } else {
                heldExternal.add(op)
            }
        }
        if (awaiting.isEmpty() && heldExternal.isNotEmpty()) {
            val external = heldExternal.toList()
            heldExternal.clear()
            applyLocal(external)
        }
    }
}
