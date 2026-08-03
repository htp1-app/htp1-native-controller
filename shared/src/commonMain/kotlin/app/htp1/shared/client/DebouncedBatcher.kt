package app.htp1.shared.client

import app.htp1.shared.protocol.PatchOp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Batches patch ops the way the reference web client does (lodash
 * `debounce(250, {maxWait: 375, leading: true, trailing: true})`):
 *
 * - First op after an idle period flushes IMMEDIATELY (leading edge) — a
 *   single tap feels instant.
 * - Ops arriving while the window is open are held and flushed together once
 *   [debounceMs] passes without a new op (trailing edge)…
 * - …but a continuous stream (volume ramp) still flushes every [maxWaitMs],
 *   so the device tracks the ramp at a steady cadence.
 *
 * Queued ops are deduped by op+path (latest wins) EXCEPT `/cal/diracactive`,
 * whose writes are order-significant (the Dirac two-step) and must all be
 * delivered.
 *
 * Must be driven from a single-threaded scope.
 */
class DebouncedBatcher(
    private val scope: CoroutineScope,
    private val debounceMs: Long = 250,
    private val maxWaitMs: Long = 375,
    private val flush: suspend (List<PatchOp>) -> Unit,
) {
    private val pending = mutableListOf<PatchOp>()
    private var debounceJob: Job? = null
    private var maxWaitJob: Job? = null
    private val windowOpen: Boolean get() = maxWaitJob != null

    fun enqueue(op: PatchOp) {
        dedupeInto(op)
        if (!windowOpen) {
            // Leading edge: flush immediately, then hold a window for followers.
            scope.launch { flushNow() }
            maxWaitJob = scope.launch {
                while (true) {
                    delay(maxWaitMs)
                    flushNow()
                }
            }
            restartDebounce()
        } else {
            restartDebounce()
        }
    }

    private fun restartDebounce() {
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(debounceMs)
            flushNow()
            closeWindow()
        }
    }

    private fun closeWindow() {
        maxWaitJob?.cancel()
        maxWaitJob = null
        debounceJob?.cancel()
        debounceJob = null
    }

    private fun dedupeInto(op: PatchOp) {
        if (op.path != DIRAC_ACTIVE_PATH) {
            pending.removeAll { it.op == op.op && it.path == op.path }
        }
        pending.add(op)
    }

    private suspend fun flushNow() {
        if (pending.isEmpty()) return
        val batch = pending.toList()
        pending.clear()
        flush(batch)
    }

    companion object {
        const val DIRAC_ACTIVE_PATH = "/cal/diracactive"
    }
}
