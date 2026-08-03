package app.htp1.shared.beq

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSBundle
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile

/**
 * iOS [BeqCatalogStore]: bundled snapshot from the app bundle resource
 * `beq-catalog.json` (add the same file the Android app ships in assets —
 * exact name), refreshed cache + ETag in Application Support.
 */
@OptIn(ExperimentalForeignApi::class)
class IosBeqCatalogStore : BeqCatalogStore {

    private val dir: String by lazy {
        val base = NSSearchPathForDirectoriesInDomains(
            NSApplicationSupportDirectory, NSUserDomainMask, true
        ).firstOrNull() as? String ?: NSBundle.mainBundle.bundlePath
        val path = "$base/beq"
        NSFileManager.defaultManager.createDirectoryAtPath(
            path, withIntermediateDirectories = true, attributes = null, error = null
        )
        path
    }

    private val cachePath get() = "$dir/beq-catalog.json"
    private val etagPath get() = "$dir/beq-catalog.etag"

    override fun readBundled(): String {
        val path = NSBundle.mainBundle.pathForResource("beq-catalog", ofType = "json")
            ?: error("beq-catalog.json missing from the app bundle (see iosApp/HANDOFF.md)")
        return read(path) ?: error("bundled beq-catalog.json unreadable")
    }

    override fun readCache(): String? = read(cachePath)

    override fun writeCache(slimJson: String) {
        write(cachePath, slimJson)
    }

    override fun readEtag(): String? = read(etagPath)

    override fun writeEtag(etag: String?) {
        if (etag == null) {
            NSFileManager.defaultManager.removeItemAtPath(etagPath, error = null)
        } else {
            write(etagPath, etag)
        }
    }

    private fun read(path: String): String? =
        NSString.stringWithContentsOfFile(path, encoding = NSUTF8StringEncoding, error = null)

    @Suppress("CAST_NEVER_SUCCEEDS")
    private fun write(path: String, content: String) {
        (content as NSString).writeToFile(
            path, atomically = true, encoding = NSUTF8StringEncoding, error = null
        )
    }
}
