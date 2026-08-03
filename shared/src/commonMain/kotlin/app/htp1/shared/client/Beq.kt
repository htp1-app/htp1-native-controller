package app.htp1.shared.client

import app.htp1.shared.protocol.PatchOp
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

/**
 * Device PEQ filter types. The catalog's `type` strings map 1:1; entries
 * carrying any type outside this set must be dropped whole at parse time —
 * never load a partially understood curve.
 */
enum class BeqFilterType(val deviceValue: Int) {
    PEAKING(0),
    LOW_SHELF(1),
    HIGH_SHELF(2);

    companion object {
        fun fromCatalog(type: String): BeqFilterType? = when (type) {
            "PeakingEQ" -> PEAKING
            "LowShelf" -> LOW_SHELF
            "HighShelf" -> HIGH_SHELF
            else -> null
        }
    }
}

/** One biquad from a BEQ catalog entry. */
data class BeqFilter(
    val freq: Double,
    val gain: Double,
    val q: Double,
    val type: BeqFilterType,
)

/** A user-authored PEQ band inside the BEQ-reserved range that a load will replace. */
data class UserBandAtRisk(val channel: String, val slot: Int)

sealed interface BeqResult {
    data object Applied : BeqResult
    data object Cleared : BeqResult
    data object NotConnected : BeqResult
    /** `cal.allowBEQ != "yes"` — PEQ is post-Dirac; the unit refuses BEQ. */
    data object Locked : BeqResult
    /** The entry needs more filters than the reserved range holds. */
    data class TooManyFilters(val needed: Int, val capacity: Int) : BeqResult
}

/**
 * BEQ application mechanics — the cross-ecosystem synthesis convention:
 *
 * - **Reserved range:** BEQ owns PEQ bands `0..RESERVED_SLOTS-1` (the
 *   ezbeq/hub convention); bands above it are the user's and are never
 *   touched by a load. A load whole-band-replaces the ENTIRE reserved range
 *   (curve bands + inert resets) so a shorter curve fully replaces a longer
 *   one — including any pre-existing user filters there, which callers must
 *   warn about via [userBandsAtRisk] before the first apply.
 * - **Ownership markers** (the community web UI convention): written bands
 *   carry `beq: true`, and `/peq/beqActive` holds the entry's digest. Other
 *   controllers use these to show and clear the loaded BEQ; inert resets are
 *   whole-band replaces WITHOUT the marker, stripping stale flags.
 * - Clearing scans ALL slots for flagged bands (not just the reserved range)
 *   so curves applied by web-UI versions that packed bands anywhere are
 *   still fully cleaned up.
 */
internal object Beq {

    const val RESERVED_SLOTS = 10

    val INERT_BAND: JsonObject = buildJsonObject {
        put("Fc", 100)
        put("gaindB", 0)
        put("Q", 1)
        put("FilterType", 0)
    }

    fun subwooferChannels(groups: JsonObject?): List<String> =
        groups?.entries
            ?.filter { (key, value) ->
                key.startsWith("sub") &&
                    ((value as? JsonObject)?.get("present") as? JsonPrimitive)?.booleanOrNull == true
            }
            ?.map { it.key }
            ?.sorted()
            ?: emptyList()

    private fun band(slots: JsonArray?, slot: Int, channel: String): JsonObject? =
        ((slots?.getOrNull(slot) as? JsonObject)?.get("channels") as? JsonObject)
            ?.get(channel) as? JsonObject

    private fun JsonObject.isBeqFlagged(): Boolean =
        (this["beq"] as? JsonPrimitive)?.booleanOrNull == true

    private fun JsonObject.isInert(): Boolean =
        (this["gaindB"] as? JsonPrimitive)?.doubleOrNull == 0.0 && !isBeqFlagged()

    /**
     * User-authored (unflagged, non-inert) bands inside the reserved range —
     * these get replaced by a load. The UI warns once, with the why.
     */
    fun userBandsAtRisk(peq: JsonObject?, subs: List<String>): List<UserBandAtRisk> {
        val slots = peq?.get("slots") as? JsonArray
        val atRisk = mutableListOf<UserBandAtRisk>()
        for (sub in subs) {
            for (slot in 0 until minOf(RESERVED_SLOTS, slots?.size ?: 0)) {
                val b = band(slots, slot, sub) ?: continue
                if (!b.isInert() && !b.isBeqFlagged()) atRisk += UserBandAtRisk(sub, slot)
            }
        }
        return atRisk
    }

    /** Ops that reset every BEQ-flagged band (any slot) and drop the marker. */
    fun clearOps(peq: JsonObject?, beqActive: Boolean): List<PatchOp> {
        val ops = mutableListOf<PatchOp>()
        val slots = peq?.get("slots") as? JsonArray
        slots?.forEachIndexed { slotIndex, slotEl ->
            val channels = (slotEl as? JsonObject)?.get("channels") as? JsonObject ?: return@forEachIndexed
            for ((channel, b) in channels) {
                if ((b as? JsonObject)?.isBeqFlagged() == true) {
                    ops += PatchOp.replace("/peq/slots/$slotIndex/channels/$channel", INERT_BAND)
                }
            }
        }
        if (beqActive) ops += PatchOp.remove("/peq/beqActive")
        return ops
    }

    /**
     * Ops loading [filters] for the entry identified by [digest]: whole-band
     * replaces across the full reserved range of every present sub (curve
     * first, inert resets after), the digest marker, and PEQ on.
     */
    fun applyOps(
        peq: JsonObject?,
        subs: List<String>,
        digest: String,
        filters: List<BeqFilter>,
    ): Result<List<PatchOp>, BeqResult.TooManyFilters> {
        val slotCount = (peq?.get("slots") as? JsonArray)?.size ?: 0
        val capacity = minOf(RESERVED_SLOTS, slotCount)
        if (filters.size > capacity) {
            return Result.Err(BeqResult.TooManyFilters(needed = filters.size, capacity = capacity))
        }
        val ops = mutableListOf<PatchOp>()
        for (slot in 0 until capacity) {
            val value = filters.getOrNull(slot)?.let { f ->
                buildJsonObject {
                    put("Fc", f.freq.coerceIn(10.0, 20000.0))
                    put("gaindB", f.gain.coerceIn(-99.0, 20.0))
                    put("Q", f.q.coerceIn(0.1, 10.0))
                    put("FilterType", f.type.deviceValue)
                    put("beq", true)
                }
            } ?: INERT_BAND
            for (sub in subs) {
                ops += PatchOp.replace("/peq/slots/$slot/channels/$sub", value)
            }
        }
        ops += PatchOp.add("/peq/beqActive", JsonPrimitive(digest))
        ops += PatchOp.replace("/peq/peqsw", JsonPrimitive(true))
        return Result.Ok(ops)
    }

    sealed interface Result<out T, out E> {
        data class Ok<T>(val value: T) : Result<T, Nothing>
        data class Err<E>(val error: E) : Result<Nothing, E>
    }
}
