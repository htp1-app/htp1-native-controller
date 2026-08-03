package app.htp1.shared.client

import app.htp1.shared.connection.ConnectionEngine
import app.htp1.shared.protocol.MsoFrame
import app.htp1.shared.protocol.PatchOp
import app.htp1.shared.state.MsoView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/**
 * Intent-level facade the UIs call. Every HTP-1 protocol rule (clamps,
 * zeroPoint math, slot validity, the Dirac input-transition guard) lives here
 * so ViewModels stay thin.
 */
class Htp1Controller(
    private val client: MsoClient,
    private val engine: ConnectionEngine,
    private val scope: CoroutineScope,
    private val diracGuardSettleMs: Long = 1_500,
    private val volumeStepDb: Int = 1,
) {
    private val view: MsoView? get() = client.view.value

    // ---- Power -----------------------------------------------------------

    fun powerOn() = client.set(PatchOp.replace("/powerIsOn", true))
    fun powerOff() = client.set(PatchOp.replace("/powerAction", "off"))
    fun sleep() = client.set(PatchOp.replace("/powerAction", "sleep"))
    fun reboot() = client.set(PatchOp.replace("/powerAction", "reboot"))

    // ---- Volume ----------------------------------------------------------

    fun volumeUp() = stepVolume(+volumeStepDb)
    fun volumeDown() = stepVolume(-volumeStepDb)

    private fun stepVolume(deltaDb: Int) {
        val v = view?.volume ?: return
        setRawVolume(v.raw + deltaDb)
    }

    /** [displayDb] is what the front panel shows; zeroPoint is re-added. */
    fun setDisplayVolume(displayDb: Int) {
        val v = view?.volume ?: return
        setRawVolume(displayDb + v.zeroPoint)
    }

    private fun setRawVolume(rawDb: Int) {
        val v = view?.volume ?: return
        client.set(PatchOp.replace("/volume", rawDb.coerceIn(v.min, v.max)))
    }

    fun toggleMute() {
        val muted = view?.volume?.muted ?: return
        client.set(PatchOp.replace("/muted", !muted))
    }

    // ---- Input (with the Dirac transition guard) -------------------------

    private var inputSwitchJob: Job? = null
    private var inputTarget: String? = null

    /**
     * Switching inputs while Dirac is engaged can corrupt the unit's audio
     * pipeline until a mains cycle (verified firmware bug). Every transition
     * is bracketed: diracactive off → settle → input → settle → restore.
     * Rapid taps coalesce to the LAST target; brackets never interleave.
     * The writes bypass the debounce batcher ([MsoClient.setNow]) because
     * their temporal separation is the point.
     */
    fun selectInput(id: String) {
        val current = view ?: return
        if (current.currentInput == id) {
            // Re-tapping the active HDMI input re-handshakes the link
            // (matches web UI behavior).
            if (id.startsWith("h")) {
                scope.launch { engine.send(MsoFrame("avcui", "\"hpe\"")) }
            }
            return
        }
        inputTarget = id
        if (inputSwitchJob?.isActive == true) return // running guard picks up the new target
        inputSwitchJob = scope.launch {
            val diracWasOn = view?.dirac?.mode == "on"
            if (diracWasOn) {
                client.setNow(listOf(PatchOp.replace("/cal/diracactive", "off")))
                delay(diracGuardSettleMs)
            }
            // Send the LATEST requested target (taps during the settle above
            // update inputTarget rather than starting competing brackets).
            var target = inputTarget
            while (target != null) {
                inputTarget = null
                client.setNow(listOf(PatchOp.replace("/input", target)))
                delay(diracGuardSettleMs)
                target = inputTarget
            }
            if (diracWasOn) {
                client.setNow(listOf(PatchOp.replace("/cal/diracactive", "on")))
            }
        }
    }

    /** True while a guarded input switch is in flight (UI shows "switching…"). */
    val inputSwitchInFlight: Boolean get() = inputSwitchJob?.isActive == true

    // ---- Upmix -----------------------------------------------------------

    fun selectUpmix(key: String) = client.set(PatchOp.replace("/upmix/select", key))

    fun setUpmixHomeVisible(key: String, visible: Boolean) =
        client.set(PatchOp.replace("/upmix/$key/homevis", visible))

    // ---- Dirac -----------------------------------------------------------

    fun setDiracMode(mode: String) {
        require(mode in setOf("on", "bypass", "off")) { "invalid dirac mode: $mode" }
        client.set(PatchOp.replace("/cal/diracactive", mode))
    }

    /** Refuses invalid/empty slots — the unit would run Dirac with no filter. */
    fun selectDiracSlot(index: Int): Boolean {
        val slot = view?.dirac?.slots?.getOrNull(index) ?: return false
        if (!slot.selectable) return false
        client.set(PatchOp.replace("/cal/currentdiracslot", index))
        return true
    }

    // ---- Sound modes -----------------------------------------------------

    fun setNight(mode: String) {
        require(mode in setOf("on", "auto", "off")) { "invalid night mode: $mode" }
        client.set(PatchOp.replace("/night", mode))
    }

    fun setDialogEnhancement(level: Int) =
        client.set(PatchOp.replace("/dialogEnh", level.coerceIn(0, 6)))

    // NOTE: there is deliberately no "select PEQ slot" intent — `/peq/slots`
    // are the 16 BANDS (not presets) and `/peq/currentpeqslot` is only the
    // web editor's selected-band cursor (audibly a no-op to write).
    fun setPeqEnabled(enabled: Boolean) = client.set(PatchOp.replace("/peq/peqsw", enabled))

    fun setShakerEnabled(enabled: Boolean) = client.set(PatchOp.replace("/shaker/enabled", enabled))

    // ---- BEQ -------------------------------------------------------------

    /**
     * User-authored PEQ bands the next [applyBeq] would replace (BEQ owns the
     * reserved slot range). The UI must warn about these — once, with the
     * why — before the first load on a device that has filters there.
     */
    fun beqUserBandsAtRisk(): List<UserBandAtRisk> {
        val peq = client.currentValue("/peq") as? kotlinx.serialization.json.JsonObject
        val groups = client.currentValue("/speakers/groups") as? kotlinx.serialization.json.JsonObject
        return Beq.userBandsAtRisk(peq, Beq.subwooferChannels(groups))
    }

    /**
     * Applies a BEQ catalog entry: clears any previous BEQ bands (wherever
     * they are), whole-band-writes the reserved range of every present sub
     * channel, records the entry's [digest] at `/peq/beqActive`, and switches
     * PEQ on — one atomic batch. The UI resolves the digest back to a title
     * via the local catalog.
     */
    suspend fun applyBeq(digest: String, filters: List<BeqFilter>): BeqResult {
        val v = view ?: return BeqResult.NotConnected
        if (!v.peq.allowBeq) return BeqResult.Locked
        val peq = client.currentValue("/peq") as? kotlinx.serialization.json.JsonObject
        val groups = client.currentValue("/speakers/groups") as? kotlinx.serialization.json.JsonObject
        val subs = Beq.subwooferChannels(groups)
        if (subs.isEmpty()) return BeqResult.NotConnected
        val clear = Beq.clearOps(peq, beqActive = v.peq.beqActive != null)
        return when (val apply = Beq.applyOps(peq, subs, digest, filters)) {
            is Beq.Result.Err -> apply.error
            is Beq.Result.Ok -> {
                client.setNow(clear + apply.value)
                BeqResult.Applied
            }
        }
    }

    /** Resets all BEQ-owned PEQ bands and clears the active marker. */
    suspend fun clearBeq(): BeqResult {
        val v = view ?: return BeqResult.NotConnected
        val peq = client.currentValue("/peq") as? kotlinx.serialization.json.JsonObject
        val ops = Beq.clearOps(peq, beqActive = v.peq.beqActive != null)
        if (ops.isNotEmpty()) client.setNow(ops)
        return BeqResult.Cleared
    }

    fun setFrontPanelBrightness(level: Int) =
        client.set(PatchOp.replace("/hw/fpBright", level.coerceIn(0, 7)))

    // ---- Advanced --------------------------------------------------------

    fun setLoudness(on: Boolean) =
        client.set(PatchOp.replace("/loudness", if (on) "on" else "off"))

    fun setBassEnhance(on: Boolean) =
        client.set(PatchOp.replace("/bassenhance", if (on) "on" else "off"))

    fun setToneControl(on: Boolean) = client.set(PatchOp.replace("/eq/tc", on))

    fun setLipsync(ms: Int) =
        client.set(PatchOp.replace("/cal/lipsync", ms.coerceIn(0, 340)))

    // ---- Device settings -------------------------------------------------

    fun setPowerOnVolume(rawDb: Int) {
        val v = view?.volume ?: return
        client.set(PatchOp.replace("/powerOnVol", rawDb.coerceIn(v.min, v.max)))
    }

    fun renameInput(id: String, label: String) =
        client.set(PatchOp.replace("/inputs/$id/label", label))

    fun setInputVisible(id: String, visible: Boolean) =
        client.set(PatchOp.replace("/inputs/$id/visible", visible))

    fun setInputDefaultUpmix(id: String, upmix: String?) =
        client.set(PatchOp.replace("/inputs/$id/defaultUpmix", upmix?.let(::JsonPrimitive) ?: JsonNull))

    fun setInputDelay(id: String, ms: Int) =
        client.set(PatchOp.replace("/inputs/$id/delay", ms.coerceIn(0, 340)))

    fun setInputDiracSlot(id: String, slot: Int?) =
        client.set(PatchOp.replace("/inputs/$id/diracslot", slot?.let(::JsonPrimitive) ?: JsonNull))
}
