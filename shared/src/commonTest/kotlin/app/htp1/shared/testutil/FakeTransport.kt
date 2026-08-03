package app.htp1.shared.testutil

import app.htp1.shared.protocol.JsonPatch
import app.htp1.shared.protocol.MsoFrame
import app.htp1.shared.protocol.PatchOp
import app.htp1.shared.transport.Transport
import app.htp1.shared.transport.TransportConnection
import app.htp1.shared.transport.TransportException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * Scripted device double. Default behavior mirrors real firmware:
 * `getmso` → `mso <canned>`, `changemso [ops]` → echo `msoupdate [ops]`.
 * Behavior is configurable per test (drop echoes, fail dials, inject frames).
 */
class FakeTransport(
    var state: String = TestMso.STATE,
    var echoChangemso: Boolean = true,
    var applyChangemso: Boolean = true,
    var respondToGetmso: Boolean = true,
    var failNextOpens: Int = 0,
) : Transport {

    val connections = mutableListOf<FakeConnection>()
    val current: FakeConnection get() = connections.last()

    /**
     * Like real firmware, accepted `changemso` ops mutate the device state, so
     * a later `getmso` re-poll returns what the client wrote (not a stale
     * snapshot that would stomp optimistic client state).
     */
    fun applyToState(opsJson: String) {
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
        val ops: List<PatchOp> = json.decodeFromString(opsJson)
        val root = json.parseToJsonElement(state).jsonObject
        state = JsonPatch.apply(root, ops).root.toString()
    }

    override suspend fun open(host: String): TransportConnection {
        if (failNextOpens > 0) {
            failNextOpens--
            throw TransportException("scripted dial failure")
        }
        val conn = FakeConnection(this)
        connections.add(conn)
        return conn
    }

    class FakeConnection(private val transport: FakeTransport) : TransportConnection {
        private val inbound = Channel<String>(Channel.UNLIMITED)
        val sent = mutableListOf<String>()
        var closed = false
            private set

        override val incoming: Flow<String> = inbound.consumeAsFlow()

        override suspend fun send(text: String) {
            if (closed) throw TransportException("scripted: connection closed")
            sent.add(text)
            val frame = MsoFrame.parse(text)
            when (frame.verb) {
                "getmso" -> if (transport.respondToGetmso) deviceSends("mso ${transport.state}")
                "changemso" -> if (frame.payload != null) {
                    if (transport.applyChangemso) transport.applyToState(frame.payload)
                    if (transport.echoChangemso) deviceSends("msoupdate ${frame.payload}")
                }
            }
        }

        /** Injects a device→client frame. */
        fun deviceSends(text: String) {
            inbound.trySend(text)
        }

        /** Simulates the device dropping the connection. */
        fun dropConnection() {
            closed = true
            inbound.close()
        }

        /**
         * Simulates a transport-internal failure surfacing a FOREIGN exception
         * type from the incoming flow (real engines throw EOF/POSIX/websocket
         * errors on abrupt breaks, not [TransportException]).
         */
        fun failIncoming(cause: Throwable) {
            closed = true
            inbound.close(cause)
        }

        override suspend fun close() {
            closed = true
            inbound.close()
        }

        /** Frames sent by the client, parsed. */
        fun sentFrames(): List<MsoFrame> = sent.map { MsoFrame.parse(it) }
    }
}
