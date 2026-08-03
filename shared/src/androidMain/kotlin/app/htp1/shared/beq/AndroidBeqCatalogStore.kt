package app.htp1.shared.beq

import android.content.Context
import java.io.File

/**
 * Android [BeqCatalogStore]: bundled snapshot from the APK asset
 * `beq-catalog.json`, refreshed cache + ETag in app-private files.
 */
class AndroidBeqCatalogStore(context: Context) : BeqCatalogStore {

    private val appContext = context.applicationContext
    private val dir = File(appContext.filesDir, "beq").apply { mkdirs() }
    private val cacheFile = File(dir, "beq-catalog.json")
    private val etagFile = File(dir, "beq-catalog.etag")

    override fun readBundled(): String =
        appContext.assets.open("beq-catalog.json").bufferedReader().use { it.readText() }

    override fun readCache(): String? =
        cacheFile.takeIf { it.exists() }?.readText()

    override fun writeCache(slimJson: String) {
        cacheFile.writeText(slimJson)
    }

    override fun readEtag(): String? = etagFile.takeIf { it.exists() }?.readText()

    override fun writeEtag(etag: String?) {
        if (etag == null) etagFile.delete() else etagFile.writeText(etag)
    }
}
