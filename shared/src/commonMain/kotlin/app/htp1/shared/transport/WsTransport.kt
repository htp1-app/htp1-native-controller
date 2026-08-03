package app.htp1.shared.transport

import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * The device's stock endpoint: `ws://<host>/ws/controller`, plain WebSocket,
 * text frames, no subprotocol — exactly what the built-in web UI uses.
 */
class WsTransport(
    private val client: HttpClient = defaultClient(),
) : Transport {

    override suspend fun open(host: String): TransportConnection {
        val session = try {
            client.webSocketSession(urlString = "ws://$host/ws/controller")
        } catch (e: Exception) {
            throw TransportException("cannot reach $host", e)
        }
        return WsConnection(session)
    }

    private class WsConnection(
        private val session: DefaultClientWebSocketSession,
    ) : TransportConnection {

        override val incoming: Flow<String> = flow {
            try {
                for (frame in session.incoming) {
                    if (frame is Frame.Text) emit(frame.readText())
                    // mso protocol is text-only; other frame types are dropped
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The Transport contract: connection loss of ANY kind is a
                // completion, not an error. Engines surface abrupt breaks as
                // varied types (ClosedReceiveChannelException, EOF, POSIX
                // errors from the Darwin engine, ...) — on Kotlin/Native an
                // uncaught one aborts the whole process.
            }
        }

        override suspend fun send(text: String) {
            try {
                session.send(Frame.Text(text))
            } catch (e: Exception) {
                throw TransportException("send failed", e)
            }
        }

        override suspend fun close() {
            try {
                session.close()
            } catch (_: Exception) {
                // already gone
            }
        }
    }

    companion object {
        fun defaultClient(): HttpClient = HttpClient { install(WebSockets) }
    }
}
