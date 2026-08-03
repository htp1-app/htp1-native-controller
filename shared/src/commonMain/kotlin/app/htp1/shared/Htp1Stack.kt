package app.htp1.shared

import app.htp1.shared.client.Htp1Controller
import app.htp1.shared.client.MsoClient
import app.htp1.shared.connection.ConnectionEngine
import app.htp1.shared.connection.NetworkMonitor
import app.htp1.shared.transport.Transport
import app.htp1.shared.transport.WsTransport
import kotlinx.coroutines.CoroutineScope

/**
 * Composition root for both apps: wires transport → engine → client →
 * controller in the required construction order (the client must exist —
 * i.e. be collecting — before the engine dials).
 *
 * [scope] must be single-threaded (Dispatchers.Main on both platforms).
 */
class Htp1Stack(
    scope: CoroutineScope,
    networkMonitor: NetworkMonitor = NetworkMonitor.Always,
    transport: Transport = WsTransport(),
) {
    val engine = ConnectionEngine(transport, scope, networkMonitor)
    val client = MsoClient(engine, scope)
    val controller = Htp1Controller(client, engine, scope)

    fun connect(host: String) = engine.start(host)
    fun disconnect() = engine.stop()
}
