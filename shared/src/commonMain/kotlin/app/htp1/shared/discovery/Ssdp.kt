package app.htp1.shared.discovery

import kotlinx.coroutines.flow.Flow

/**
 * SSDP protocol pieces for finding HTP-1s. The unit's Dirac service (concord,
 * stock firmware) advertises `urn:schemas-dirac-com:diracio:2` and serves a
 * UPnP `Device.xml` with a friendlyName. Socket work is platform code
 * (Network.framework on iOS, MulticastSocket on Android) — everything
 * string-shaped lives here so both implementations stay thin and tested.
 */
object Ssdp {
    const val MULTICAST_ADDRESS = "239.255.255.250"
    const val PORT = 1900

    /** Dirac's service URN — matches only Dirac-enabled devices on the LAN. */
    const val SEARCH_TARGET = "urn:schemas-dirac-com:diracio:2"

    /** The M-SEARCH datagram to multicast; responses arrive unicast. */
    fun mSearchDatagram(searchTarget: String = SEARCH_TARGET, mxSeconds: Int = 2): String =
        "M-SEARCH * HTTP/1.1\r\n" +
            "HOST: $MULTICAST_ADDRESS:$PORT\r\n" +
            "MAN: \"ssdp:discover\"\r\n" +
            "MX: $mxSeconds\r\n" +
            "ST: $searchTarget\r\n" +
            "\r\n"

    /** Parses an SSDP response datagram; null unless it's a 200 with a LOCATION. */
    fun parseResponse(datagram: String): SsdpResponse? {
        val lines = datagram.split("\r\n", "\n")
        if (lines.isEmpty() || !lines[0].contains("200")) return null
        val headers = lines.drop(1).mapNotNull { line ->
            val i = line.indexOf(':')
            if (i <= 0) null else line.take(i).trim().uppercase() to line.substring(i + 1).trim()
        }.toMap()
        val location = headers["LOCATION"] ?: return null
        return SsdpResponse(
            location = location,
            searchTarget = headers["ST"],
            usn = headers["USN"],
        )
    }

    /** `http://192.168.1.40:41234/Device.xml` → `192.168.1.40`. */
    fun hostFromLocation(location: String): String? {
        val match = Regex("""^https?://([^/:]+)""").find(location.trim()) ?: return null
        return match.groupValues[1]
    }

    /** Extracts `<friendlyName>` from a UPnP Device.xml document. */
    fun parseFriendlyName(deviceXml: String): String? =
        Regex("""<friendlyName>\s*([^<]*?)\s*</friendlyName>""")
            .find(deviceXml)?.groupValues?.get(1)?.takeIf { it.isNotEmpty() }
}

data class SsdpResponse(
    val location: String,
    val searchTarget: String?,
    val usn: String?,
)

data class DiscoveredHtp1(
    /** IP/host to connect the controller WebSocket to. */
    val host: String,
    /** UPnP friendlyName when Device.xml was fetched successfully. */
    val friendlyName: String?,
)

/**
 * Platform discovery: multicast one M-SEARCH, emit each unique responding
 * device (resolving friendlyName from its Device.xml when possible), complete
 * after the search window. Implementations: `AndroidSsdpDiscovery`
 * (MulticastSocket) and the Swift Network.framework implementation described
 * with Network.framework (iOS multicast entitlement required).
 */
interface DeviceDiscovery {
    fun discover(timeoutMs: Long = 3_000): Flow<DiscoveredHtp1>
}
