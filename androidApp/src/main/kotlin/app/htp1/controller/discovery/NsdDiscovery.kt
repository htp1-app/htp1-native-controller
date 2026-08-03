package app.htp1.controller.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Continuous discovery of the HTP-1's `_htp1._tcp` responder via NsdManager.
 * Runs while the connect screen is visible; results stream in as they
 * resolve. Failures never block the manual-entry path.
 */
class NsdDiscovery(context: Context) {

    data class Device(val host: String, val unitName: String?, val model: String?, val swVer: String?) {
        /** TXT `name` is the owner's unit name; the instance name is an ugly
         * unique identifier and is never shown. */
        val displayName: String
            get() = unitName?.takeIf { it.isNotBlank() } ?: model?.takeIf { it.isNotBlank() } ?: "HTP-1"
    }

    var devices by mutableStateOf<List<Device>>(emptyList())
        private set
    var searching by mutableStateOf(false)
        private set

    private val nsd = context.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val main = Handler(Looper.getMainLooper())
    private var listener: NsdManager.DiscoveryListener? = null

    fun start() {
        if (listener != null) return
        launch()
    }

    fun restart() {
        stop()
        devices = emptyList()
        launch()
    }

    fun stop() {
        listener?.let { runCatching { nsd.stopServiceDiscovery(it) } }
        listener = null
        searching = false
    }

    private fun launch() {
        searching = true
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}

            override fun onServiceFound(info: NsdServiceInfo) {
                @Suppress("DEPRECATION")
                nsd.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                        // Transient; NSD re-reports services periodically.
                    }

                    override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                        val hostAddress = serviceInfo.host?.hostAddress ?: return
                        // Strip any IPv6 scope; prefer plain address text.
                        val host = hostAddress.substringBefore('%')
                        fun txt(key: String): String? =
                            serviceInfo.attributes[key]?.let { String(it, Charsets.UTF_8) }
                        main.post {
                            if (devices.none { it.host == host }) {
                                devices = devices + Device(
                                    host = host,
                                    unitName = txt("name"),
                                    model = txt("model"),
                                    swVer = txt("swVer"),
                                )
                            }
                        }
                    }
                })
            }

            override fun onServiceLost(info: NsdServiceInfo) {}

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                main.post { searching = false; listener = null }
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }
        listener = l
        nsd.discoverServices("_htp1._tcp", NsdManager.PROTOCOL_DNS_SD, l)
    }
}
