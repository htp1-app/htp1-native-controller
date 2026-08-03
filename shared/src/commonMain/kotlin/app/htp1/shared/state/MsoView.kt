package app.htp1.shared.state

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Typed, null-tolerant projection of the paths this app uses over the raw mso
 * tree. The raw [JsonObject] stays the source of truth; this view is derived
 * on every change. Every field degrades gracefully when a path is absent
 * (firmware variance), so parsing can never fail.
 */
data class MsoView(
    val unitName: String,
    val powerIsOn: Boolean,
    val pipelineRunning: Boolean,
    val volume: VolumeView,
    val currentInput: String?,
    val inputs: List<InputView>,
    val upmix: UpmixView,
    val dirac: DiracView,
    val night: String,
    val dialogEnh: Int,
    val peq: PeqView,
    val shaker: ShakerView?,
    val fpBright: Int?,
    val advanced: AdvancedView,
    val powerOnVolume: Int?,
    val signalPath: SignalPathView,
    val videoStatus: VideoStatusView,
    val firmware: FirmwareView,
) {
    /**
     * Dirac engine health — the stock web UI's badge formula (`useMso`):
     * not engaged / no filter → INACTIVE; `status.raw.DiracError != 0` → ERROR;
     * engine state ≠ commanded state → UNEXPECTED_STATE; else OK.
     */
    val diracHealth: DiracHealth
        get() = when {
            dirac.mode != "on" -> DiracHealth.INACTIVE
            dirac.slots.getOrNull(dirac.currentSlot)?.selectable != true -> DiracHealth.INACTIVE
            signalPath.diracErrorCode != 0 -> DiracHealth.ERROR
            signalPath.diracState != null && signalPath.diracState != dirac.mode ->
                DiracHealth.UNEXPECTED_STATE
            else -> DiracHealth.OK
        }

    companion object {
        fun from(mso: JsonObject): MsoView = MsoViewParser.parse(mso)
    }
}

data class VolumeView(
    val raw: Int,
    val zeroPoint: Int,
    val min: Int,
    val max: Int,
    val muted: Boolean,
) {
    /** What the front panel shows: raw − zeroPoint. */
    val display: Int get() = raw - zeroPoint
    val displayMin: Int get() = min - zeroPoint
    val displayMax: Int get() = max - zeroPoint
}

data class InputView(
    val id: String,
    val label: String,
    val visible: Boolean,
    val defaultUpmix: String?,
    val delayMs: Int,
    val diracSlot: Int?,
    val order: Int,
)

data class UpmixView(
    val selected: String,
    /** Modes flagged homevis, in canonical order. */
    val visibleModes: List<String>,
    /** All modes the unit reports, for the curation settings screen. */
    val allModes: List<UpmixModeView>,
)

data class UpmixModeView(val key: String, val homeVisible: Boolean)

/**
 * Dirac engine health, mirroring the stock web UI's status badge
 * (INACTIVE/GREEN/YELLOW/RED in `useMso`).
 */
enum class DiracHealth {
    /** Dirac not engaged (mode != on, or the current slot has no filter). */
    INACTIVE,

    /** Engaged and the engine confirms it — filters running as expected. */
    OK,

    /** Engaged but the engine reports a different state than commanded —
     * "calibration is in an unexpected state"; toggling Dirac off/on fixes. */
    UNEXPECTED_STATE,

    /** The engine reported an error — "filter failed to load"; a processor
     * (or Dirac server) restart is the documented fix. */
    ERROR,
}

data class DiracView(
    val mode: String, // "on" | "bypass" | "off"
    val currentSlot: Int,
    val slots: List<DiracSlotView>,
) {
    val selectableSlots: List<DiracSlotView> get() = slots.filter { it.selectable }
}

data class DiracSlotView(
    val index: Int,
    val name: String,
    val valid: Boolean,
    val filterType: String,
    val checksum: Int?,
) {
    /** Firmware reports checksum 31802 for an empty filter. */
    val isEmpty: Boolean get() = checksum == EMPTY_CHECKSUM || !valid
    val selectable: Boolean get() = valid && checksum != EMPTY_CHECKSUM

    companion object {
        const val EMPTY_CHECKSUM = 31802
    }
}

/**
 * PEQ at remote altitude: the master switch only. `/peq/slots` are the 16
 * bands (not presets) and `currentpeqslot` is the web editor's band cursor —
 * neither belongs in a controller UI.
 */
data class PeqView(
    val enabled: Boolean,
    /** `underlying` key of the active BEQ entry (`/peq/beqActive`), if any. */
    val beqActive: String?,
    /** BEQ requires PEQ pre-Dirac; the unit reports `cal.allowBEQ == "yes"`. */
    val allowBeq: Boolean,
)

data class ShakerView(val enabled: Boolean)

data class AdvancedView(
    val loudness: Boolean,
    val bassEnhance: Boolean,
    val toneControl: Boolean,
    val lipsyncMs: Int,
)

data class SignalPathView(
    val sourceProgram: String?,   // status.DECSourceProgram, e.g. "Dolby TrueHD"
    val programFormat: String?,   // status.DECProgramFormat, e.g. "5.1.2"
    val listeningFormat: String?, // status.ENCListeningFormat, e.g. "5.1.4"
    val surroundMode: String?,    // status.SurroundMode, e.g. "DTS Neural:X"
    val sampleRate: String?,      // status.DECSampleRate
    val diracState: String?,      // status.DiracState — the ENGINE's report
    val diracErrorCode: Int,      // status.raw.DiracError — 0 = healthy
)

/**
 * Firmware identity from `versions.*`. The app is built against the V2.x
 * (Dirac ART era) mso surface; pre-ART V1.x units miss paths this app writes,
 * so the UI shows a prominent compatibility warning (best-effort controls
 * remain — parsing is null-tolerant throughout).
 */
data class FirmwareView(
    val swVer: String?,        // e.g. "V2.0.2"
    val serialNumber: String?,
    /** `stat.newupdate == "updateavailable"` — the unit checked its update
     * server and found a newer firmware. Installs happen in the web UI. */
    val updateAvailable: Boolean = false,
) {
    /** null = unknown (no versions block / unparseable — warn softly). */
    val supported: Boolean? get() = parseMajorMinor(swVer)?.let { (major, _) -> major >= 2 }

    companion object {
        /** "V2.0.2" / "2.0.2" → (2, 0). */
        fun parseMajorMinor(swVer: String?): Pair<Int, Int>? {
            if (swVer == null) return null
            val match = Regex("""[Vv]?(\d+)\.(\d+)""").find(swVer.trim()) ?: return null
            return match.groupValues[1].toInt() to match.groupValues[2].toInt()
        }
    }
}

data class VideoStatusView(
    val resolution: String?,
    val colorSpace: String?,
    val hdrStatus: String?,
    val bitDepth: String?,
) {
    /** Firmware reports dashes when no video is present. */
    val hasVideo: Boolean get() = resolution != null && !resolution.all { it == '-' }
}

private object MsoViewParser {

    /** Canonical input ordering used when the unit's own `order` fields tie. */
    private val canonicalInputOrder = listOf(
        "h1", "h2", "h3", "h4", "h5", "h6", "h7", "h8",
        "tv", "a1", "a2", "spdif1", "spdif2", "spdif3",
        "optical1", "optical2", "optical3", "roon", "aes", "b", "fm", "usb",
    )

    private val upmixModeOrder = listOf("off", "native", "dolby", "dts", "auro", "mono", "stereo")

    fun parse(mso: JsonObject): MsoView {
        val cal = mso.obj("cal")
        return MsoView(
            unitName = mso.string("unitname") ?: "HTP-1",
            powerIsOn = mso.bool("powerIsOn") ?: false,
            pipelineRunning = (mso.string("pipelineState") ?: "running") == "running",
            volume = VolumeView(
                raw = mso.int("volume") ?: -100,
                zeroPoint = cal?.int("zeroPoint") ?: 0,
                min = cal?.int("vpl") ?: -100,
                max = cal?.int("vph") ?: 0,
                muted = mso.bool("muted") ?: false,
            ),
            currentInput = mso.string("input"),
            inputs = parseInputs(mso.obj("inputs")),
            upmix = parseUpmix(mso.obj("upmix")),
            dirac = DiracView(
                mode = cal?.string("diracactive") ?: "off",
                currentSlot = cal?.int("currentdiracslot") ?: 0,
                slots = parseDiracSlots(cal?.arr("slots")),
            ),
            night = mso.string("night") ?: "off",
            dialogEnh = mso.int("dialogEnh") ?: 0,
            peq = parsePeq(mso.obj("peq"), cal),
            shaker = mso.obj("shaker")?.let { ShakerView(enabled = it.bool("enabled") ?: false) },
            fpBright = mso.obj("hw")?.int("fpBright"),
            advanced = AdvancedView(
                loudness = mso.string("loudness") == "on",
                bassEnhance = mso.string("bassenhance") == "on",
                toneControl = mso.obj("eq")?.bool("tc") ?: false,
                lipsyncMs = cal?.int("lipsync") ?: 0,
            ),
            powerOnVolume = mso.int("powerOnVol"),
            signalPath = parseSignalPath(mso.obj("status")),
            videoStatus = parseVideoStatus(mso.obj("videostat")),
            firmware = FirmwareView(
                swVer = mso.obj("versions")?.string("swVer"),
                serialNumber = mso.obj("versions")?.string("SerialNumber"),
                updateAvailable = mso.obj("stat")?.string("newupdate") == "updateavailable",
            ),
        )
    }

    private fun parseInputs(inputs: JsonObject?): List<InputView> {
        if (inputs == null) return emptyList()
        return inputs.mapNotNull { (id, element) ->
            val o = element as? JsonObject ?: return@mapNotNull null
            InputView(
                id = id,
                label = o.string("label")?.takeIf { it.isNotBlank() } ?: id,
                visible = o.bool("visible") ?: false,
                defaultUpmix = o.string("defaultUpmix"),
                delayMs = o.int("delay") ?: 0,
                diracSlot = o.int("diracslot"),
                order = o.int("order") ?: Int.MAX_VALUE,
            )
        }.sortedWith(
            compareBy({ it.order }, { canonicalInputOrder.indexOf(it.id).let { i -> if (i < 0) Int.MAX_VALUE else i } })
        )
    }

    private fun parseUpmix(upmix: JsonObject?): UpmixView {
        val selected = upmix?.string("select") ?: "off"
        val all = upmixModeOrder.mapNotNull { key ->
            val mode = upmix?.obj(key) ?: return@mapNotNull null
            UpmixModeView(key = key, homeVisible = mode.bool("homevis") ?: false)
        }
        return UpmixView(
            selected = selected,
            visibleModes = all.filter { it.homeVisible }.map { it.key },
            allModes = all,
        )
    }

    private fun parseDiracSlots(slots: JsonArray?): List<DiracSlotView> {
        if (slots == null) return emptyList()
        return slots.mapIndexedNotNull { index, element ->
            val o = element as? JsonObject ?: return@mapIndexedNotNull null
            DiracSlotView(
                index = index,
                name = o.string("name")?.takeIf { it.isNotBlank() } ?: "Slot ${index + 1}",
                valid = o.bool("valid") ?: false,
                filterType = o.string("filterType") ?: "",
                checksum = o.int("checksum"),
            )
        }
    }

    private fun parsePeq(peq: JsonObject?, cal: JsonObject?): PeqView = PeqView(
        enabled = peq?.bool("peqsw") ?: false,
        beqActive = peq?.string("beqActive"),
        allowBeq = cal?.string("allowBEQ") == "yes",
    )

    private fun parseSignalPath(status: JsonObject?): SignalPathView = SignalPathView(
        sourceProgram = status?.string("DECSourceProgram"),
        programFormat = status?.string("DECProgramFormat"),
        listeningFormat = status?.string("ENCListeningFormat"),
        surroundMode = status?.string("SurroundMode"),
        sampleRate = status?.string("DECSampleRate"),
        diracState = status?.string("DiracState"),
        diracErrorCode = status?.obj("raw")?.int("DiracError") ?: 0,
    )

    private fun parseVideoStatus(videostat: JsonObject?): VideoStatusView = VideoStatusView(
        resolution = videostat?.string("VideoResolution"),
        colorSpace = videostat?.string("VideoColorSpace"),
        hdrStatus = videostat?.string("HDRstatus"),
        bitDepth = videostat?.string("VideoBitDepth"),
    )

    // Null-tolerant JsonObject accessors
    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
        ?: (this[key] as? JsonPrimitive)?.doubleOrNull?.toInt()
    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
}
