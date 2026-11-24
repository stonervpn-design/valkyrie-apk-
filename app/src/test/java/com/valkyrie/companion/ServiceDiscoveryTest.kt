package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit tests for the pure SSDP + mDNS/DNS-SD parsers (no Android deps). */
class ServiceDiscoveryTest {
    @Test fun parsesSsdpResponse() {
        val resp = "HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=1800\r\n" +
            "LOCATION: http://192.168.1.5:8008/ssdp/device-desc.xml\r\n" +
            "SERVER: Linux/3.8 UPnP/1.0 Chromecast\r\n" +
            "ST: urn:dial-multiscreen-org:service:dial:1\r\nUSN: uuid:abcd\r\n\r\n"
        val d = ServiceDiscovery.parseSsdp(resp)!!
        assertEquals("http://192.168.1.5:8008/ssdp/device-desc.xml", d.location)
        assertTrue(d.server.contains("Chromecast"))
        assertTrue(d.st.contains("dial"))
    }

    @Test fun ssdpWithoutLocationIsNull() {
        assertNull(ServiceDiscovery.parseSsdp("HTTP/1.1 200 OK\r\nST: foo\r\n\r\n"))
    }

    @Test fun parsesDnsPtrWithNameCompression() {
        val hdr = byteArrayOf(0, 0, 0x84.toByte(), 0, 0, 0, 0, 1, 0, 0, 0, 0) // an=1
        val name = byteArrayOf(5) + "_http".toByteArray() + byteArrayOf(4) + "_tcp".toByteArray() +
            byteArrayOf(5) + "local".toByteArray() + byteArrayOf(0)
        val rr = byteArrayOf(0, 12, 0, 1, 0, 0, 0, 0x78, 0, 12) + // PTR, IN, ttl, rdlen=12
            byteArrayOf(9) + "MyPrinter".toByteArray() + byteArrayOf(0xC0.toByte(), 12) // ptr -> offset 12
        val pkt = hdr + name + rr

        val recs = ServiceDiscovery.parseDns(pkt)
        assertEquals(1, recs.size)
        assertEquals("_http._tcp.local", recs[0].name)
        assertEquals(12, recs[0].type)
        assertTrue(recs[0].data.contains("MyPrinter"))
    }

    @Test fun buildsAPtrQuery() {
        val q = ServiceDiscovery.buildMdnsQuery("_http._tcp.local", 12)
        assertEquals(1, ((q[4].toInt() and 0xff) shl 8) or (q[5].toInt() and 0xff)) // QD=1
        assertEquals(12, ((q[q.size - 4].toInt() and 0xff) shl 8) or (q[q.size - 3].toInt() and 0xff)) // QTYPE=PTR
        assertTrue(String(q, Charsets.ISO_8859_1).contains("_http"))
    }
}
