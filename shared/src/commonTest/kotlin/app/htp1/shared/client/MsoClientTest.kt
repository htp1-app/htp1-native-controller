package app.htp1.shared.client

import app.htp1.shared.connection.ConnectionEngine
import app.htp1.shared.connection.ConnectionPhase
import app.htp1.shared.protocol.MsoFrame
import app.htp1.shared.protocol.PatchOp
import app.htp1.shared.testutil.FakeTransport
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class MsoClientTest {

    private class Harness(scope: TestScope, val transport: FakeTransport = FakeTransport()) {
        val engine = ConnectionEngine(transport, scope.backgroundScope)
        val client = MsoClient(engine, scope.backgroundScope)
    }

    private fun TestScope.connectedHarness(transport: FakeTransport = FakeTransport()): Harness {
        val h = Harness(this, transport)
        runCurrent() // subscribe collectors before dialing
        h.engine.start("htp1.local")
        runCurrent()
        return h
    }

    private fun Harness.changemsoPayloads(): List<List<PatchOp>> =
        transport.connections.flatMap { it.sentFrames() }
            .filter { it.verb == "changemso" }
            .map { Json.decodeFromString(it.payload!!) }

    @Test
    fun connectsAndProjectsState() = runTest {
        val h = connectedHarness()
        assertEquals(ConnectionPhase.Open, h.client.connection.value)
        val view = assertNotNull(h.client.view.value)
        assertEquals(-25, view.volume.raw)
    }

    @Test
    fun setAppliesOptimisticallyAndFlushesLeadingEdge() = runTest {
        val h = connectedHarness()
        h.client.set(PatchOp.replace("/volume", -20))
        // Optimistic: local view updated before any network round trip.
        assertEquals(-20, h.client.view.value!!.volume.raw)
        runCurrent()
        val batches = h.changemsoPayloads()
        assertEquals(1, batches.size)
        assertEquals(listOf(PatchOp.replace("/volume", -20)), batches[0])
    }

    @Test
    fun noOpWritesAreSuppressed() = runTest {
        val h = connectedHarness()
        h.client.set(PatchOp.replace("/volume", -25)) // already -25
        runCurrent()
        assertTrue(h.changemsoPayloads().isEmpty())
    }

    @Test
    fun rapidWritesDedupeToLatestValue() = runTest {
        val h = connectedHarness()
        h.client.set(PatchOp.replace("/volume", -24))
        runCurrent() // leading flush
        h.client.set(PatchOp.replace("/volume", -22))
        h.client.set(PatchOp.replace("/volume", -20))
        h.client.set(PatchOp.replace("/volume", -18))
        advanceTimeBy(250) // trailing edge
        runCurrent()
        val batches = h.changemsoPayloads()
        assertEquals(2, batches.size)
        assertEquals(listOf(PatchOp.replace("/volume", -24)), batches[0])
        // held ops collapsed to the latest value only
        assertEquals(listOf(PatchOp.replace("/volume", -18)), batches[1])
    }

    @Test
    fun diracactiveOpsAreNeverDeduped() = runTest {
        val h = connectedHarness()
        h.client.set(PatchOp.replace("/cal/diracactive", "on"))
        runCurrent()
        h.client.set(PatchOp.replace("/cal/diracactive", "bypass"))
        h.client.set(PatchOp.replace("/cal/diracactive", "off"))
        advanceTimeBy(250)
        runCurrent()
        val batches = h.changemsoPayloads()
        // Both ops survive in the second batch, in order.
        assertEquals(
            listOf("bypass", "off"),
            batches[1].map { it.value!!.jsonPrimitiveContent() },
        )
    }

    @Test
    fun echoDoesNotReapplyOrDisturbState() = runTest {
        val h = connectedHarness() // fake echoes changemso automatically
        h.client.set(PatchOp.replace("/volume", -20))
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(-20, h.client.view.value!!.volume.raw)
    }

    @Test
    fun externalUpdatesHeldWhileWritesInFlightThenApplied() = runTest {
        val h = connectedHarness(FakeTransport(echoChangemso = false))
        h.client.set(PatchOp.replace("/volume", -20))
        runCurrent() // sent; awaiting non-empty (no echo)

        // Someone else flips night mode via the web UI.
        h.transport.current.deviceSends("""msoupdate [{"op":"replace","path":"/night","value":"on"}]""")
        runCurrent()
        assertEquals("off", h.client.view.value!!.night) // held, not applied yet

        // Our echo finally arrives → awaiting empties → held update applies.
        h.transport.current.deviceSends("""msoupdate [{"op":"replace","path":"/volume","value":-20}]""")
        runCurrent()
        assertEquals("on", h.client.view.value!!.night)
        assertEquals(-20, h.client.view.value!!.volume.raw)
    }

    @Test
    fun powerActionDoesNotBlockLaterExternalUpdates() = runTest {
        // /powerAction is a verb the unit acts on and never echoes. Tracking it
        // as an outstanding write used to strand it in `awaiting` for the life
        // of the connection, after which the unit going to standby was
        // collected and never applied: the app slept the unit and then showed
        // it as awake until the socket dropped.
        val h = connectedHarness(FakeTransport(echoChangemso = false))
        h.client.set(PatchOp.replace("/powerAction", "sleep"))
        advanceTimeBy(1_000)
        runCurrent()

        h.transport.current.deviceSends(
            """msoupdate [{"op":"replace","path":"/powerIsOn","value":false}]"""
        )
        runCurrent()
        assertEquals(false, h.client.view.value!!.powerIsOn)
    }

    @Test
    fun sleepTwiceInOneSessionSendsTwice() = runTest {
        // The command must not be held locally either: a stale local
        // "/powerAction": "sleep" made a second Sleep look like a no-op.
        val h = connectedHarness(FakeTransport(echoChangemso = false))
        h.client.set(PatchOp.replace("/powerAction", "sleep"))
        advanceTimeBy(1_000); runCurrent()
        h.client.set(PatchOp.replace("/powerAction", "sleep"))
        advanceTimeBy(1_000); runCurrent()

        val sleeps = h.changemsoPayloads().flatten()
            .count { it.path == "/powerAction" }
        assertEquals(2, sleeps)
    }

    @Test
    fun unacknowledgedWriteStopsBlockingAfterTwoPolls() = runTest {
        // Systemic guard: any write the unit never echoes must expire, or a
        // single lost echo freezes the view until reconnect.
        val h = connectedHarness(FakeTransport(echoChangemso = false))
        h.client.set(PatchOp.replace("/volume", -20))
        runCurrent()

        h.transport.current.deviceSends("""msoupdate [{"op":"replace","path":"/night","value":"on"}]""")
        runCurrent()
        assertEquals("off", h.client.view.value!!.night) // held: the echo may yet arrive

        // Two keepalive polls pass with no echo, so the write is abandoned.
        repeat(2) {
            h.transport.current.deviceSends("mso ${h.transport.state}")
            runCurrent()
        }
        h.transport.current.deviceSends("""msoupdate [{"op":"replace","path":"/night","value":"on"}]""")
        runCurrent()
        assertEquals("on", h.client.view.value!!.night)
    }

    @Test
    fun repollRefreshesStatusButNotOptimisticState() = runTest {
        val h = connectedHarness(FakeTransport(echoChangemso = false))
        h.client.set(PatchOp.replace("/volume", -20))
        runCurrent()

        // Keepalive re-poll returns stale volume but fresh status.
        val stale = Json.parseToJsonElement(h.transport.state).jsonArraySafeObject()
            .replaceTop("volume", "-25")
            .replaceStatusSurround("Dolby Atmos")
        h.transport.current.deviceSends("mso $stale")
        runCurrent()

        val view = h.client.view.value!!
        assertEquals(-20, view.volume.raw) // optimistic value survives
        assertEquals("Dolby Atmos", view.signalPath.surroundMode) // status refreshed
    }

    @Test
    fun unknownVerbsSurfaceAsEventsNotFailures() = runTest {
        val h = connectedHarness()
        val events = mutableListOf<MsoEvent>()
        val job = backgroundScope.launch { h.client.events.collect { events.add(it) } }
        runCurrent()
        h.transport.current.deviceSends("vuupdate [1,2,3]")
        h.transport.current.deviceSends("""error "boom"""")
        runCurrent()
        job.cancel()
        assertTrue(events.any { it is MsoEvent.UnknownVerb && it.verb == "vuupdate" })
        assertTrue(events.any { it is MsoEvent.DeviceError })
        assertEquals(ConnectionPhase.Open, h.client.connection.value)
    }

    @Test
    fun disconnectClearsInFlightBookkeeping() = runTest {
        // Device neither echoes nor applies: the write is effectively lost.
        val h = connectedHarness(FakeTransport(echoChangemso = false, applyChangemso = false))
        h.client.set(PatchOp.replace("/volume", -20))
        runCurrent()
        h.transport.current.dropConnection()
        advanceTimeBy(1_000)
        runCurrent()
        // Reconnected; the fresh full mso must be adopted wholesale (nothing
        // awaiting anymore), overwriting the never-acknowledged optimistic write.
        assertEquals(ConnectionPhase.Open, h.client.connection.value)
        assertEquals(-25, h.client.view.value!!.volume.raw)
    }
}

// -- small test-side JSON string helpers ------------------------------------

private fun kotlinx.serialization.json.JsonElement.jsonPrimitiveContent(): String =
    (this as kotlinx.serialization.json.JsonPrimitive).content

private fun kotlinx.serialization.json.JsonElement.jsonArraySafeObject(): String = toString()

private fun String.replaceTop(key: String, newValue: String): String =
    replace(Regex("\"$key\":-?\\w+"), "\"$key\":$newValue")

private fun String.replaceStatusSurround(mode: String): String =
    replace(Regex("\"SurroundMode\":\"[^\"]*\""), "\"SurroundMode\":\"$mode\"")
