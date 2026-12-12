package com.spotineil.core.player.dlna

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DlnaParseTest {

    @Test
    fun `ssdp headers parse case-insensitively`() {
        val headers = parseSsdpHeaders(
            "HTTP/1.1 200 OK\r\nLOCATION: http://192.168.1.50:9999/root.xml\r\nST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n",
        )
        assertEquals("http://192.168.1.50:9999/root.xml", headers["location"])
        assertEquals("urn:schemas-upnp-org:device:MediaRenderer:1", headers["st"])
    }

    @Test
    fun `description yields the AVTransport control address, not an earlier service's`() {
        val xml = """
            <root><device>
              <friendlyName>Living Room TV</friendlyName>
              <UDN>uuid:tv-1</UDN>
              <serviceList>
                <service><serviceType>urn:schemas-upnp-org:service:ConnectionManager:1</serviceType>
                  <controlURL>/ctl/cm</controlURL></service>
                <service><serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType>
                  <controlURL>/ctl/av</controlURL></service>
              </serviceList>
            </device></root>
        """.trimIndent()

        val device = parseDeviceDescription(xml, "http://192.168.1.50:9999/root.xml")

        assertEquals("Living Room TV", device?.name)
        assertEquals("uuid:tv-1", device?.udn)
        assertEquals("http://192.168.1.50:9999/ctl/av", device?.controlUrl)
    }

    @Test
    fun `description without AVTransport or a name is not a renderer`() {
        val xml = """<root><device><friendlyName>Router</friendlyName><UDN>uuid:r</UDN>
            <serviceList><service><serviceType>urn:schemas-upnp-org:service:ContentDirectory:1</serviceType>
            <controlURL>/ctl/cds</controlURL></service></serviceList></device></root>"""
        assertNull(parseDeviceDescription(xml, "http://192.168.1.2:5000/root.xml"))
        assertNull(parseDeviceDescription("<root><device><UDN>uuid:x</UDN></device></root>", "http://h/x.xml"))
    }

    @Test
    fun `xml escaping round-trips the common entities`() {
        assertEquals("A &amp; B &lt;C&gt;", escapeXml("A & B <C>"))
        assertEquals("A & B <C>", unescapeXml("A &amp; B &lt;C&gt;"))
        assertTrue(escapeXml("\"quoted\"").contains("&quot;"))
    }
}
