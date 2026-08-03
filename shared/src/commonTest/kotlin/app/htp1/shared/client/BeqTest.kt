package app.htp1.shared.client

import app.htp1.shared.connection.ConnectionEngine
import app.htp1.shared.testutil.FakeTransport
import app.htp1.shared.testutil.TestMso
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class BeqTest {

    /** Canned state with BEQ unlocked (`cal.allowBEQ: "yes"`). */
    private val allowedState =
        TestMso.STATE.replace("\"zeroPoint\"", "\"allowBEQ\":\"yes\",\"zeroPoint\"")

    private class Harness(scope: TestScope, state: String) {
        val transport = FakeTransport(state = state)
        val engine = ConnectionEngine(transport, scope.backgroundScope)
        val client = MsoClient(engine, scope.backgroundScope)
        val controller = Htp1Controller(client, engine, scope.backgroundScope)
    }

    private fun TestScope.connected(state: String): Harness {
        val h = Harness(this, state)
        runCurrent()
        h.engine.start("htp1.local")
        runCurrent()
        return h
    }

    private val cloverfield = listOf(
        BeqFilter(freq = 33.0, gain = 5.6, q = 0.68, type = BeqFilterType.LOW_SHELF),
        BeqFilter(freq = 62.0, gain = -2.4, q = 1.1, type = BeqFilterType.PEAKING),
    )

    private fun Harness.rawPeq(): JsonObject =
        (client.currentValue("/peq") as JsonObject)

    private fun JsonObject.band(slot: Int, sub: String): JsonObject =
        this["slots"]!!.jsonArray[slot].jsonObject["channels"]!!.jsonObject[sub]!!.jsonObject

    @Test
    fun applyWritesReservedRangeOnPresentSubsOnly() = runTest {
        val h = connected(allowedState)
        val result = h.controller.applyBeq("digest-cloverfield", cloverfield)
        runCurrent()
        assertEquals(BeqResult.Applied, result)

        val view = h.client.view.value!!
        assertEquals("digest-cloverfield", view.peq.beqActive)
        assertTrue(view.peq.enabled) // peqsw switched on

        val peq = h.rawPeq()
        // sub1 is the only present sub: bands 0 and 1 hold the filters.
        val band0 = peq.band(0, "sub1")
        assertEquals(33.0, band0["Fc"]!!.jsonPrimitive.doubleOrNull)
        assertEquals(5.6, band0["gaindB"]!!.jsonPrimitive.doubleOrNull)
        assertEquals(1, band0["FilterType"]!!.jsonPrimitive.content.toInt()) // LowShelf
        assertEquals(true, band0["beq"]!!.jsonPrimitive.content.toBoolean())
        val band1 = peq.band(1, "sub1")
        assertEquals(62.0, band1["Fc"]!!.jsonPrimitive.doubleOrNull)
        assertEquals(0, band1["FilterType"]!!.jsonPrimitive.content.toInt())
        // Rest of the reserved range inert-reset without markers…
        val band9 = peq.band(9, "sub1")
        assertNull(band9["beq"])
        assertEquals(100.0, band9["Fc"]!!.jsonPrimitive.doubleOrNull)
        // …and the user's upper slots plus absent subs untouched.
        assertNull(peq.band(10, "sub1")["beq"])
        assertNull(peq.band(0, "sub2")["beq"])
    }

    @Test
    fun applyingNewEntryClearsPreviousBands() = runTest {
        val h = connected(allowedState)
        h.controller.applyBeq("first-title", cloverfield)
        runCurrent()
        h.controller.applyBeq("second-title", listOf(BeqFilter(45.0, 3.0, 0.9, BeqFilterType.PEAKING)))
        runCurrent()

        val view = h.client.view.value!!
        assertEquals("second-title", view.peq.beqActive)
        val peq = h.rawPeq()
        // New single filter occupies band 0; old band 1 reset to defaults.
        assertEquals(45.0, peq.band(0, "sub1")["Fc"]!!.jsonPrimitive.doubleOrNull)
        val band1 = peq.band(1, "sub1")
        assertNull(band1["beq"])
        assertEquals(100.0, band1["Fc"]!!.jsonPrimitive.doubleOrNull)
        assertEquals(0.0, band1["gaindB"]!!.jsonPrimitive.doubleOrNull)
    }

    @Test
    fun clearRestoresDefaultsAndDropsMarker() = runTest {
        val h = connected(allowedState)
        h.controller.applyBeq("some-title", cloverfield)
        runCurrent()
        val result = h.controller.clearBeq()
        runCurrent()
        assertEquals(BeqResult.Cleared, result)

        val view = h.client.view.value!!
        assertNull(view.peq.beqActive)
        val band0 = h.rawPeq().band(0, "sub1")
        assertNull(band0["beq"])
        assertEquals(100.0, band0["Fc"]!!.jsonPrimitive.doubleOrNull)
        // peqsw stays on after clear (web UI behavior).
        assertTrue(view.peq.enabled)
    }

    @Test
    fun lockedWhenDeviceDisallowsBeq() = runTest {
        val h = connected(TestMso.STATE) // no allowBEQ field
        val result = h.controller.applyBeq("anything", cloverfield)
        assertEquals(BeqResult.Locked, result)
        assertNull(h.client.view.value!!.peq.beqActive)
    }

    @Test
    fun tooManyFiltersIsReportedNotCrashed() = runTest {
        val h = connected(allowedState)
        val eleven = List(11) { BeqFilter(20.0 + it, 1.0, 1.0, BeqFilterType.PEAKING) }
        val result = h.controller.applyBeq("too-big", eleven)
        assertIs<BeqResult.TooManyFilters>(result)
        assertEquals(11, result.needed)
        assertEquals(10, result.capacity)
        assertNull(h.client.view.value!!.peq.beqActive) // nothing was written
    }

    @Test
    fun userBandsInReservedRangeAreReportedThenReplaced() = runTest {
        // A user filter (non-zero gain, no beq flag) occupies band 0.
        val occupied = allowedState.replace(
            "\"slots\":[{\"channels\":{\"sub1\":{\"Fc\":100,\"gaindB\":0,",
            "\"slots\":[{\"channels\":{\"sub1\":{\"Fc\":40,\"gaindB\":-6,",
        )
        val h = connected(occupied)
        // The UI can warn: the risk report names the band.
        assertEquals(listOf(UserBandAtRisk("sub1", 0)), h.controller.beqUserBandsAtRisk())

        // BEQ owns the reserved range: the load replaces the user band.
        h.controller.applyBeq("some-digest", cloverfield)
        runCurrent()
        val peq = h.rawPeq()
        assertEquals(33.0, peq.band(0, "sub1")["Fc"]!!.jsonPrimitive.doubleOrNull)
        assertEquals(true, peq.band(0, "sub1")["beq"]!!.jsonPrimitive.content.toBoolean())
        // After the load, nothing is "at risk" anymore (bands are BEQ-owned).
        assertTrue(h.controller.beqUserBandsAtRisk().isEmpty())
    }

    @Test
    fun beqStateSurvivesRepoll() = runTest {
        val h = connected(allowedState)
        h.controller.applyBeq("persistent-title", cloverfield)
        runCurrent()
        // Keepalive re-poll: the fake device returns its own (updated) state.
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals("persistent-title", h.client.view.value!!.peq.beqActive)
    }
}
