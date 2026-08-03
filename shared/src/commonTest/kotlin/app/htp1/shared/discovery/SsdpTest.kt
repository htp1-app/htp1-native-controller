package app.htp1.shared.discovery

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SsdpTest {

    @Test
    fun mSearchDatagramShape() {
        val d = Ssdp.mSearchDatagram()
        assertTrue(d.startsWith("M-SEARCH * HTTP/1.1\r\n"))
        assertTrue("HOST: 239.255.255.250:1900\r\n" in d)
        assertTrue("MAN: \"ssdp:discover\"\r\n" in d)
        assertTrue("ST: urn:schemas-dirac-com:diracio:2\r\n" in d)
        assertTrue(d.endsWith("\r\n\r\n"))
    }

    @Test
    fun parsesTypicalResponse() {
        val response = Ssdp.parseResponse(
            "HTTP/1.1 200 OK\r\n" +
                "CACHE-CONTROL: max-age=1800\r\n" +
                "LOCATION: http://192.168.1.40:49152/Device.xml\r\n" +
                "ST: urn:schemas-dirac-com:diracio:2\r\n" +
                "USN: uuid:abc-123::urn:schemas-dirac-com:diracio:2\r\n\r\n"
        )!!
        assertEquals("http://192.168.1.40:49152/Device.xml", response.location)
        assertEquals("urn:schemas-dirac-com:diracio:2", response.searchTarget)
        assertEquals("192.168.1.40", Ssdp.hostFromLocation(response.location))
    }

    @Test
    fun headerNamesAreCaseInsensitive() {
        val response = Ssdp.parseResponse(
            "HTTP/1.1 200 OK\r\nLocation: http://10.0.0.5/Device.xml\r\n\r\n"
        )
        assertEquals("http://10.0.0.5/Device.xml", response?.location)
        assertEquals("10.0.0.5", Ssdp.hostFromLocation(response!!.location))
    }

    @Test
    fun rejectsNonOkAndLocationlessDatagrams() {
        assertNull(Ssdp.parseResponse("NOTIFY * HTTP/1.1\r\nNTS: ssdp:alive\r\n\r\n"))
        assertNull(Ssdp.parseResponse("HTTP/1.1 200 OK\r\nST: something\r\n\r\n"))
        assertNull(Ssdp.parseResponse(""))
    }

    @Test
    fun friendlyNameFromDeviceXml() {
        val xml = """
            <?xml version="1.0"?>
            <root xmlns="urn:schemas-upnp-org:device-1-0">
              <device>
                <deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType>
                <friendlyName> Living Room HTP-1 </friendlyName>
                <manufacturer>Monoprice</manufacturer>
              </device>
            </root>
        """.trimIndent()
        assertEquals("Living Room HTP-1", Ssdp.parseFriendlyName(xml))
        assertNull(Ssdp.parseFriendlyName("<root><device></device></root>"))
    }
}
