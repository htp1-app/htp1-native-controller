package app.htp1.shared.state

import app.htp1.shared.testutil.TestMso
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MsoViewTest {

    private val view = MsoView.from(Json.parseToJsonElement(TestMso.STATE).jsonObject)

    @Test
    fun volumeAndZeroPointMath() {
        assertEquals(-25, view.volume.raw)
        assertEquals(-4, view.volume.zeroPoint)
        assertEquals(-21, view.volume.display) // raw − zeroPoint
        assertEquals(-100, view.volume.min)
        assertEquals(0, view.volume.max)
        assertFalse(view.volume.muted)
    }

    @Test
    fun basicsParse() {
        assertEquals("HTP-1", view.unitName)
        assertTrue(view.powerIsOn)
        assertTrue(view.pipelineRunning)
        assertEquals("h1", view.currentInput)
        assertEquals("off", view.night)
        assertEquals(4, view.dialogEnh)
        assertEquals(5, view.fpBright)
        assertEquals(-25, view.powerOnVolume)
    }

    @Test
    fun inputsSortedByDeviceOrder() {
        assertEquals("h1", view.inputs.first().id)
        assertEquals("Apple TV", view.inputs.first().label)
        // tv has order 200 — must come after the HDMI block
        val tvIndex = view.inputs.indexOfFirst { it.id == "tv" }
        val h8Index = view.inputs.indexOfFirst { it.id == "h8" }
        assertTrue(tvIndex > h8Index)
    }

    @Test
    fun diracSlotSelectionRules() {
        val slots = view.dirac.slots
        assertEquals(3, slots.size)
        assertTrue(slots[0].selectable)                    // valid + real checksum
        assertFalse(slots[1].selectable)                   // checksum 31802 = empty
        assertTrue(slots[1].isEmpty)
        assertFalse(slots[2].selectable)                   // invalid
        assertEquals(listOf(0), view.dirac.selectableSlots.map { it.index })
        assertEquals("Slot 3", slots[2].name)              // blank name gets a fallback
    }

    @Test
    fun upmixParsesSelectionAndVisibility() {
        assertEquals("dts", view.upmix.selected)
        assertTrue(view.upmix.visibleModes.containsAll(listOf("off", "native", "dolby", "dts")))
        assertEquals(7, view.upmix.allModes.size)
    }

    @Test
    fun peqAndShaker() {
        assertFalse(view.peq.enabled)
        assertNull(view.shaker) // dump has no shaker configured
    }

    @Test
    fun advancedControls() {
        assertFalse(view.advanced.loudness)
        assertFalse(view.advanced.bassEnhance)
        assertTrue(view.advanced.toneControl)
        assertEquals(0, view.advanced.lipsyncMs)
    }

    @Test
    fun signalPathAndVideoStatus() {
        assertEquals("DTS Neural:X", view.signalPath.surroundMode)
        assertEquals("PCM", view.signalPath.sourceProgram)
        assertEquals("5.1.4", view.signalPath.listeningFormat)
        assertFalse(view.videoStatus.hasVideo) // dashes = no video
    }

    @Test
    fun firmwareVersionParsedAndSupported() {
        assertEquals("V2.0.2", view.firmware.swVer)
        assertEquals("000123", view.firmware.serialNumber)
        assertEquals(true, view.firmware.supported)
        assertFalse(view.firmware.updateAvailable) // dump has no stat block
    }

    @Test
    fun diracHealthMirrorsWebUiBadge() {
        fun mso(diracactive: String, diracState: String?, error: Int) = MsoView.from(
            Json.parseToJsonElement(
                """{"cal":{"diracactive":"$diracactive","currentdiracslot":0,
                    "slots":[{"name":"Flat","valid":true,"filterType":"Dirac Live","checksum":1}]},
                    "status":{${diracState?.let { "\"DiracState\":\"$it\"," } ?: ""}"raw":{"DiracError":$error}}}"""
            ).jsonObject
        )
        assertEquals(DiracHealth.INACTIVE, mso("off", "off", 0).diracHealth)
        assertEquals(DiracHealth.OK, mso("on", "on", 0).diracHealth)
        assertEquals(DiracHealth.UNEXPECTED_STATE, mso("on", "off", 0).diracHealth)
        assertEquals(DiracHealth.ERROR, mso("on", "on", 3).diracHealth)
        // No engine report yet → trust the command (web UI does the same).
        assertEquals(DiracHealth.OK, mso("on", null, 0).diracHealth)
        // Empty/invalid current slot → INACTIVE even when commanded on.
        val emptySlot = MsoView.from(
            Json.parseToJsonElement(
                """{"cal":{"diracactive":"on","currentdiracslot":0,
                    "slots":[{"name":"","valid":false,"filterType":"","checksum":null}]},
                    "status":{"DiracState":"on","raw":{"DiracError":0}}}"""
            ).jsonObject
        )
        assertEquals(DiracHealth.INACTIVE, emptySlot.diracHealth)
    }

    @Test
    fun firmwareUpdateFlagParsedFromStat() {
        val withUpdate = Json.parseToJsonElement(
            """{"stat":{"newupdate":"updateavailable"}}"""
        ).jsonObject
        assertTrue(MsoView.from(withUpdate).firmware.updateAvailable)

        val without = Json.parseToJsonElement(
            """{"stat":{"newupdate":"noupdate"}}"""
        ).jsonObject
        assertFalse(MsoView.from(without).firmware.updateAvailable)
    }

    @Test
    fun preArtFirmwareDetectedAsUnsupported() {
        assertEquals(false, FirmwareView("V1.4.35", null).supported)
        assertEquals(false, FirmwareView("1.9.402", null).supported)
        assertEquals(true, FirmwareView("V2.0.0", null).supported)
        assertEquals(true, FirmwareView("v3.1", null).supported)
        assertNull(FirmwareView(null, null).supported)          // no versions block
        assertNull(FirmwareView("garbage", null).supported)     // unparseable
    }

    @Test
    fun emptyObjectParsesWithSaneDefaults() {
        val empty = MsoView.from(buildJsonObject {})
        assertFalse(empty.powerIsOn)
        assertEquals(0, empty.volume.display - (empty.volume.raw - empty.volume.zeroPoint))
        assertTrue(empty.inputs.isEmpty())
        assertTrue(empty.dirac.slots.isEmpty())
        assertNull(empty.shaker)
    }
}
