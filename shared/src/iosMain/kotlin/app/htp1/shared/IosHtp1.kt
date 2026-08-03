package app.htp1.shared

import app.htp1.shared.beq.BeqCatalogRepository
import app.htp1.shared.beq.IosBeqCatalogStore
import app.htp1.shared.connection.IosNetworkMonitor
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Swift-facing factories: a [CoroutineScope] and a Ktor [HttpClient] cannot
 * be constructed from Swift, so the pieces that need them are assembled here.
 * Call on the main actor.
 */
fun createIosHtp1Stack(): Htp1Stack =
    Htp1Stack(
        // The handler is a last resort: on Kotlin/Native an uncaught coroutine
        // exception ABORTS the process. A remote-control app must log and keep
        // running (the engine reconnects; state resyncs on the next full mso).
        scope = CoroutineScope(
            SupervisorJob() + Dispatchers.Main +
                CoroutineExceptionHandler { _, throwable ->
                    println("htp1-stack: uncaught coroutine exception: $throwable\n${throwable.stackTraceToString()}")
                }
        ),
        networkMonitor = IosNetworkMonitor(),
    )

fun createIosBeqCatalogRepository(): BeqCatalogRepository =
    BeqCatalogRepository(store = IosBeqCatalogStore(), http = HttpClient())
