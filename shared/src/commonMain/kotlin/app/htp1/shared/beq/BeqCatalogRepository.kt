package app.htp1.shared.beq

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray

/**
 * Platform storage for the catalog: the read-only bundled snapshot (APK asset
 * / iOS bundle resource) plus a writable cache that a manual refresh fills.
 */
interface BeqCatalogStore {
    fun readBundled(): String
    fun readCache(): String?
    fun writeCache(slimJson: String)
    fun readEtag(): String?
    fun writeEtag(etag: String?)
}

sealed interface BeqRefreshResult {
    data class Updated(val entryCount: Int) : BeqRefreshResult
    data object NotModified : BeqRefreshResult
    data class Failed(val reason: String) : BeqRefreshResult
}

/**
 * Catalog lifecycle: loads cache-else-bundled instantly; a user-triggered
 * [refresh] pulls the canonical upstream database (ETag-conditional), slims
 * it on-device to the bundled-snapshot shape, and swaps the cache in. Any
 * failure keeps serving the current catalog — refresh can never make things
 * worse.
 */
class BeqCatalogRepository(
    private val store: BeqCatalogStore,
    private val http: HttpClient,
    private val upstreamUrl: String = UPSTREAM_URL,
) {
    fun load(): BeqCatalog = BeqCatalog.parse(store.readCache() ?: store.readBundled())

    suspend fun refresh(): BeqRefreshResult {
        val response = try {
            http.get(upstreamUrl) {
                store.readEtag()?.let { header("If-None-Match", it) }
            }
        } catch (e: Exception) {
            return BeqRefreshResult.Failed(e.message ?: "download failed")
        }
        return when (response.status) {
            HttpStatusCode.NotModified -> BeqRefreshResult.NotModified
            HttpStatusCode.OK -> {
                val slim = try {
                    slimUpstream(response.bodyAsText())
                } catch (e: Exception) {
                    return BeqRefreshResult.Failed("unparseable catalogue: ${e.message}")
                }
                store.writeCache(slim.first)
                store.writeEtag(response.headers["ETag"])
                BeqRefreshResult.Updated(slim.second)
            }
            else -> BeqRefreshResult.Failed("HTTP ${response.status.value}")
        }
    }

    companion object {
        const val UPSTREAM_URL = "https://beqcatalogue.readthedocs.io/en/latest/database.json"

        private val KEEP = listOf(
            "digest", "title", "sortTitle", "year", "content_type", "season", "episode",
            "edition", "author", "audioTypes", "language", "source", "mv", "warning",
            "images", "overview", "rating", "genres", "runtime", "catalogue_url",
        )
        private val KNOWN_TYPES = setOf("PeakingEQ", "LowShelf", "HighShelf")

        /**
         * On-device port of `tools/slim_beq_catalog.py`: keep the rendered
         * fields, drop entries with unknown filter types whole. Returns the
         * slim JSON plus the kept-entry count.
         */
        fun slimUpstream(fullJson: String): Pair<String, Int> {
            val root = Json.parseToJsonElement(fullJson).jsonArray
            val slimmed = buildJsonArray {
                for (element in root) {
                    val entry = element as? JsonObject ?: continue
                    val filters = entry["filters"] as? JsonArray ?: continue
                    if (filters.isEmpty()) continue
                    val slimFilters = buildJsonArray {
                        for (f in filters) {
                            val fo = f as? JsonObject ?: return@buildJsonArray
                            val type = (fo["type"] as? JsonPrimitive)?.content
                            if (type !in KNOWN_TYPES) return@buildJsonArray
                            add(
                                buildJsonObject {
                                    put("type", fo["type"]!!)
                                    put("freq", fo["freq"]!!)
                                    put("gain", fo["gain"]!!)
                                    put("q", fo["q"]!!)
                                    fo["count"]?.let { c ->
                                        if ((c as? JsonPrimitive)?.content !in setOf(null, "1")) put("count", c)
                                    }
                                }
                            )
                        }
                    }
                    if (slimFilters.size != filters.size) continue // dropped an unknown type
                    add(
                        buildJsonObject {
                            for (key in KEEP) {
                                val v = entry[key] ?: continue
                                if (v is JsonPrimitive && v.content.isEmpty()) continue
                                put(key, v)
                            }
                            put("filters", slimFilters)
                        }
                    )
                }
            }
            return Json.encodeToString(JsonArray.serializer(), slimmed) to slimmed.size
        }
    }
}
