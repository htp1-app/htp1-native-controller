package app.htp1.shared.beq

import app.htp1.shared.client.BeqFilter
import app.htp1.shared.client.BeqFilterType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * One slimmed catalog entry (see `tools/slim_beq_catalog.py` — the bundled
 * snapshot and refreshed cache share this shape; upstream scalars are all
 * strings). Entries whose filters include an unknown type are dropped whole
 * at parse time.
 */
@Serializable
data class BeqCatalogEntry(
    val digest: String,
    val title: String,
    val sortTitle: String? = null,
    val year: String? = null,
    @SerialName("content_type") val contentType: String? = null,
    val season: String? = null,
    val episode: String? = null,
    val edition: String? = null,
    val author: String? = null,
    val audioTypes: List<String> = emptyList(),
    val language: String? = null,
    val source: String? = null,
    val mv: String? = null,
    val warning: String? = null,
    val images: List<String> = emptyList(),
    val overview: String? = null,
    val rating: String? = null,
    val genres: List<String> = emptyList(),
    val runtime: String? = null,
    @SerialName("catalogue_url") val catalogueUrl: String? = null,
    val filters: List<CatalogFilter> = emptyList(),
) {
    val isTv: Boolean get() = contentType != null && contentType != "film"

    /** "10 Cloverfield Lane (2016)" / "The Bear (2022) S1E3" style label. */
    val displayTitle: String
        get() = buildString {
            append(title)
            year?.let { append(" ($it)") }
            season?.let { append(" S$it") }
            episode?.let { append("E$it") }
            edition?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
        }

    /** Device-ready filters (count-expanded); null if any type is unknown. */
    fun toBeqFilters(): List<BeqFilter>? {
        val out = mutableListOf<BeqFilter>()
        for (f in filters) {
            val type = BeqFilterType.fromCatalog(f.type) ?: return null
            repeat(f.count) { out += BeqFilter(f.freq, f.gain, f.q, type) }
        }
        return out
    }

    /** Sum of positive shelf gain — surfaced as a headroom warning above ~6 dB. */
    fun totalPositiveShelfGain(): Double = filters
        .filter { it.type != "PeakingEQ" && it.gain > 0 }
        .sumOf { it.gain * it.count }
}

@Serializable
data class CatalogFilter(
    val type: String,
    val freq: Double,
    val gain: Double,
    val q: Double,
    val count: Int = 1,
)

data class BeqSearchFilters(
    val query: String = "",
    val contentType: String? = null, // "film" | "TV"
    val year: String? = null,
    val source: String? = null,
    val language: String? = null,
)

/** In-memory catalog with on-phone search. */
class BeqCatalog(val entries: List<BeqCatalogEntry>) {

    private val byDigest: Map<String, BeqCatalogEntry> by lazy { entries.associateBy { it.digest } }

    fun lookup(digest: String): BeqCatalogEntry? = byDigest[digest]

    fun search(filters: BeqSearchFilters): List<BeqCatalogEntry> {
        val q = filters.query.trim().lowercase()
        return entries.asSequence()
            .filter { e ->
                (q.isEmpty() || (e.sortTitle ?: e.title.lowercase()).contains(q)) &&
                    (filters.contentType == null ||
                        (filters.contentType == "film") == (e.contentType == "film")) &&
                    (filters.year == null || e.year == filters.year) &&
                    (filters.source == null || e.source == filters.source) &&
                    (filters.language == null || e.language == filters.language)
            }
            .sortedBy { it.sortTitle ?: it.title.lowercase() }
            .toList()
    }

    fun uniqueYears(): List<String> = entries.mapNotNull { it.year }.distinct().sortedDescending()
    fun uniqueSources(): List<String> = entries.mapNotNull { it.source }.distinct().sorted()
    fun uniqueLanguages(): List<String> = entries.mapNotNull { it.language }.distinct().sorted()

    companion object {
        private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

        /** Parses slim-catalog JSON, dropping unparseable/unknown-type entries whole. */
        fun parse(slimJson: String): BeqCatalog {
            val raw = json.decodeFromString<List<BeqCatalogEntry>>(slimJson)
            return BeqCatalog(raw.filter { it.toBeqFilters()?.isNotEmpty() == true })
        }
    }
}
