package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MitmParserTest {

    @Test fun parsesConnect() {
        val r = MitmParser.parse("CONNECT example.com:443 HTTP/1.1")!!
        assertTrue(r.isConnect)
        assertEquals("example.com:443", r.hostPort)
    }

    @Test fun parsesAbsoluteHttpGet() {
        val r = MitmParser.parse("GET http://box.local/admin/login HTTP/1.1")!!
        assertFalse(r.isConnect)
        assertEquals("GET", r.method)
        assertEquals("box.local:80", r.hostPort)
        assertEquals("/admin/login", r.path)
    }

    @Test fun absoluteWithPort() {
        val r = MitmParser.parse("POST http://10.0.0.5:8080/x HTTP/1.1")!!
        assertEquals("10.0.0.5:8080", r.hostPort)
        assertEquals("/x", r.path)
    }

    @Test fun rootPathWhenMissing() {
        val r = MitmParser.parse("GET http://h.local HTTP/1.1")!!
        assertEquals("/", r.path)
    }

    @Test fun rejectsRelativeAndGarbage() {
        assertNull(MitmParser.parse("GET /relative HTTP/1.1"))
        assertNull(MitmParser.parse("garbage"))
    }

    @Test fun splitHostPort() {
        assertEquals("h" to 443, MitmParser.splitHostPort("h:443", 80))
        assertEquals("h" to 80, MitmParser.splitHostPort("h", 80))
    }
}
