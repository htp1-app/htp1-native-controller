package app.htp1.shared.client

import app.htp1.shared.connection.ConnectionEngine
import app.htp1.shared.protocol.PatchOp
import app.htp1.shared.testutil.FakeTransport
import app.htp1.shared.testutil.TestMso
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class Htp1ControllerTest {

    private class Harness(scope: TestScope, val transport: FakeTransport) {
        val engine = ConnectionEngine(transport, scope.backgroundScope)
        val client = MsoClient(engine, scope.backgroundScope)
        val controller = Htp1Controller(client, engine, scope.backgroundScope)
    }

    private fun TestScope.connected(state: String = TestMso.STATE): Harness {
        val h = Harness(this, FakeTransport(state = state))
        runCurrent()
        h.engine.start("htp1.local")
        runCurrent()
        return h
    }

    private val diracOnState = TestMso.STATE.replace("\"diracactive\":\"off\"", "\"diracactive\":\"on\"")

    private fun Harness.sentChangemso(): List<List<PatchOp>> =
        transport.connections.flatMap { it.sentFrames() }
            .filter { it.verb == "changemso" }
            .map { Json.decodeFromString(it.payload!!) }

    // ---- Volume ----------------------------------------------------------

    @Test
    fun volumeStepsClampToDeviceLimits() = runTest {
        val h = connected()
        h.controller.volumeUp() // -25 → -24 (1 dB steps)
        runCurrent()
        assertEquals(-24, h.client.view.value!!.volume.raw)

        // Ramp up far past vph=0: must clamp at 0.
        repeat(30) { h.controller.volumeUp() }
        advanceTimeBy(5_000)
        assertEquals(0, h.client.view.value!!.volume.raw)
    }

    @Test
    fun displayVolumeReAddsZeroPoint() = runTest {
        val h = connected()
        h.controller.setDisplayVolume(-30) // zeroPoint −4 → raw −34
        runCurrent()
        assertEquals(-34, h.client.view.value!!.volume.raw)
        assertEquals(-30, h.client.view.value!!.volume.display)
    }

    @Test
    fun muteToggles() = runTest {
        val h = connected()
        h.controller.toggleMute()
        runCurrent()
        assertTrue(h.client.view.value!!.volume.muted)
    }

    // ---- Dirac input-transition guard ------------------------------------

    @Test
    fun inputSwitchWithDiracOnBracketsWithSettleDelays() = runTest {
        val h = connected(diracOnState)
        h.controller.selectInput("tv")
        runCurrent()
        // Immediately: only the diracactive off write has gone out.
        assertEquals(listOf(PatchOp.replace("/cal/diracactive", "off")), h.sentChangemso().last())
        assertEquals(1, h.sentChangemso().size)

        advanceTimeBy(1_500)
        runCurrent()
        assertEquals(listOf(PatchOp.replace("/input", "tv")), h.sentChangemso().last())

        advanceTimeBy(1_500)
        runCurrent()
        assertEquals(listOf(PatchOp.replace("/cal/diracactive", "on")), h.sentChangemso().last())
        assertEquals(3, h.sentChangemso().size)
        assertEquals("tv", h.client.view.value!!.currentInput)
        assertEquals("on", h.client.view.value!!.dirac.mode)
    }

    @Test
    fun rapidInputTapsCoalesceToFinalTarget() = runTest {
        val h = connected(diracOnState)
        h.controller.selectInput("tv")
        runCurrent()
        h.controller.selectInput("a1") // retarget during the settle window
        advanceTimeBy(10_000)
        runCurrent()
        val inputWrites = h.sentChangemso().flatten().filter { it.path == "/input" }
        assertEquals(listOf(JsonPrimitive("a1")), inputWrites.map { it.value })
        assertEquals("a1", h.client.view.value!!.currentInput)
        assertEquals("on", h.client.view.value!!.dirac.mode) // restored exactly once
    }

    @Test
    fun inputSwitchWithoutDiracIsDirect() = runTest {
        val h = connected() // diracactive off
        h.controller.selectInput("tv")
        advanceTimeBy(10_000)
        runCurrent()
        val ops = h.sentChangemso().flatten()
        assertTrue(ops.none { it.path == "/cal/diracactive" })
        assertEquals(1, ops.count { it.path == "/input" })
    }

    @Test
    fun retappingActiveHdmiInputSendsHandshake() = runTest {
        val h = connected() // current input h1
        h.controller.selectInput("h1")
        runCurrent()
        val frames = h.transport.connections.flatMap { it.sentFrames() }
        assertTrue(frames.any { it.verb == "avcui" && it.payload == "\"hpe\"" })
        assertTrue(h.sentChangemso().isEmpty())
    }

    // ---- Dirac slots -----------------------------------------------------

    @Test
    fun invalidAndEmptySlotsAreRefused() = runTest {
        val h = connected()
        assertFalse(h.controller.selectDiracSlot(1)) // empty checksum 31802
        assertFalse(h.controller.selectDiracSlot(2)) // invalid
        assertFalse(h.controller.selectDiracSlot(9)) // out of range
        assertTrue(h.controller.selectDiracSlot(0))  // the calibrated slot
        runCurrent()
        assertEquals(0, h.client.view.value!!.dirac.currentSlot)
    }

    // ---- Ranged setters --------------------------------------------------

    @Test
    fun rangedSettersClamp() = runTest {
        val h = connected()
        h.controller.setDialogEnhancement(99)
        h.controller.setFrontPanelBrightness(99)
        h.controller.setLipsync(999)
        advanceTimeBy(5_000)
        runCurrent()
        val view = h.client.view.value!!
        assertEquals(6, view.dialogEnh)
        assertEquals(7, view.fpBright)
        assertEquals(340, view.advanced.lipsyncMs)
    }
}
