package app.htp1.shared.connection

import app.htp1.shared.testutil.FakeTransport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ConnectionEngineTest {

    @Test
    fun opensOnlyOnFirstMsoFrame() = runTest {
        val transport = FakeTransport(respondToGetmso = false)
        val engine = ConnectionEngine(transport, backgroundScope)
        engine.start("htp1.local")
        runCurrent()

        // Socket is open, getmso sent, but no mso yet → still Connecting.
        assertEquals(1, transport.connections.size)
        assertIs<ConnectionPhase.Connecting>(engine.phase.value)

        transport.current.deviceSends("mso {}")
        runCurrent()
        assertEquals(ConnectionPhase.Open, engine.phase.value)
    }

    @Test
    fun sendsGetmsoOnOpenAndEveryKeepalive() = runTest {
        val transport = FakeTransport()
        val engine = ConnectionEngine(transport, backgroundScope)
        engine.start("htp1.local")
        runCurrent()

        assertEquals(listOf("getmso"), transport.current.sent)
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(listOf("getmso", "getmso"), transport.current.sent)
    }

    @Test
    fun backoffSeriesGrowsByTenPercentToCap() = runTest {
        val transport = FakeTransport(failNextOpens = Int.MAX_VALUE)
        val engine = ConnectionEngine(transport, backgroundScope)
        val delays = mutableListOf<Long>()
        val watcher = backgroundScope.launch {
            engine.phase.collect { if (it is ConnectionPhase.Retrying) delays.add(it.nextDelayMs) }
        }
        engine.start("htp1.local")
        // Let several retry cycles elapse.
        advanceTimeBy(60_000)
        runCurrent()
        watcher.cancel()

        assertEquals(1000L, delays[0])
        assertEquals(1100L, delays[1])
        assertEquals(1210L, delays[2])
        assertTrue(delays.last() <= 5000L)
        assertTrue(delays.any { it == 5000L }) // reaches the cap
    }

    @Test
    fun backoffResetsAfterSuccessfulState() = runTest {
        val transport = FakeTransport(failNextOpens = 3)
        val engine = ConnectionEngine(transport, backgroundScope)
        engine.start("htp1.local")
        advanceTimeBy(10_000) // ride out the 3 failures (1000+1100+1210)
        runCurrent()
        assertEquals(ConnectionPhase.Open, engine.phase.value)

        // Drop the connection: next retry must start back at 1000ms.
        transport.current.dropConnection()
        runCurrent()
        val phase = engine.phase.value
        assertIs<ConnectionPhase.Retrying>(phase)
        assertEquals(1000L, phase.nextDelayMs)
    }

    @Test
    fun reconnectsAfterConnectionDrop() = runTest {
        val transport = FakeTransport()
        val engine = ConnectionEngine(transport, backgroundScope)
        engine.start("htp1.local")
        runCurrent()
        assertEquals(ConnectionPhase.Open, engine.phase.value)

        transport.current.dropConnection()
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(2, transport.connections.size)
        assertEquals(ConnectionPhase.Open, engine.phase.value)
    }

    /**
     * Regression (on-device crash): abrupt breaks surface FOREIGN exception
     * types from real engines (EOF/POSIX/websocket errors) — anything escaping
     * the transport must mean "reconnect". On Kotlin/Native an uncaught
     * coroutine exception aborts the entire process.
     */
    @Test
    fun foreignTransportExceptionRetriesInsteadOfPropagating() = runTest {
        val transport = FakeTransport()
        val engine = ConnectionEngine(transport, backgroundScope)
        engine.start("htp1.local")
        runCurrent()
        assertEquals(ConnectionPhase.Open, engine.phase.value)

        transport.current.failIncoming(RuntimeException("darwin: Socket is not connected"))
        runCurrent()
        assertIs<ConnectionPhase.Retrying>(engine.phase.value)

        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(2, transport.connections.size)
        assertEquals(ConnectionPhase.Open, engine.phase.value)
    }

    @Test
    fun networkRegainSkipsRemainingBackoff() = runTest {
        val available = MutableStateFlow(true)
        val monitor = object : NetworkMonitor {
            override val available = available
        }
        val transport = FakeTransport(failNextOpens = 6)
        val engine = ConnectionEngine(transport, backgroundScope, monitor)
        engine.start("htp1.local")
        advanceTimeBy(5_000)
        runCurrent()
        assertIs<ConnectionPhase.Retrying>(engine.phase.value)
        val attemptsBeforeRegain = transport.connections.size

        transport.failNextOpens = 0
        available.value = false
        runCurrent()
        available.value = true // regain → immediate re-dial, no backoff wait
        runCurrent()
        assertEquals(ConnectionPhase.Open, engine.phase.value)
        assertEquals(attemptsBeforeRegain + 1, transport.connections.size)
    }

    @Test
    fun restartSupersedesOldLoop() = runTest {
        val transport = FakeTransport()
        val engine = ConnectionEngine(transport, backgroundScope)
        engine.start("192.168.1.10")
        runCurrent()
        val firstConn = transport.current

        engine.start("192.168.1.20")
        runCurrent()
        assertTrue(firstConn.closed)
        assertEquals(2, transport.connections.size)
        assertEquals(ConnectionPhase.Open, engine.phase.value)
    }

    @Test
    fun stopGoesIdleAndStopsDialing() = runTest {
        val transport = FakeTransport()
        val engine = ConnectionEngine(transport, backgroundScope)
        engine.start("htp1.local")
        runCurrent()
        engine.stop()
        runCurrent()
        assertEquals(ConnectionPhase.Idle, engine.phase.value)
        val count = transport.connections.size
        advanceTimeBy(30_000)
        assertEquals(count, transport.connections.size)
    }
}
