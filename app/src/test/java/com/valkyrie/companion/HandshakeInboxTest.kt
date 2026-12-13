package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit tests for the pure hc22000 handshake parser (no Android deps). */
class HandshakeInboxTest {
    @Test fun parsesPmkidLine() {
        val e = HandshakeInbox.parse("WPA*01*0123456789abcdef0123456789abcdef*e475dc1d2fc8*001122334455*56616c6b79726965")!!
        assertEquals(HandshakeInbox.Type.PMKID, e.type)
        assertEquals("e4:75:dc:1d:2f:c8", e.apMac)
        assertEquals("00:11:22:33:44:55", e.staMac)
        assertEquals("Valkyrie", e.essid)
    }

    @Test fun parsesEapolLine() {
        val e = HandshakeInbox.parse("WPA*02*deadbeef*aabbccddeeff*112233445566*4a656e6e79*...")!!
        assertEquals(HandshakeInbox.Type.EAPOL, e.type)
        assertEquals("Jenny", e.essid)
    }

    @Test fun rejectsNonHandshakeLines() {
        assertNull(HandshakeInbox.parse("Scanning..."))
        assertNull(HandshakeInbox.parse("WPA*01*onlythreefields"))
        assertNull(HandshakeInbox.parse(""))
    }

    @Test fun hexToAscii() {
        assertEquals("Valkyrie", HandshakeInbox.hexToAscii("56616c6b79726965"))
    }

    @Test fun foldDedupsBySameApStaType() {
        val list = HandshakeInbox.fold(
            listOf(
                "WPA*01*aaa*e475dc1d2fc8*001122334455*56616c6b79726965",
                "WPA*01*bbb*e475dc1d2fc8*001122334455*56616c6b79726965", // same ap/sta/type -> dup
                "WPA*02*ccc*e475dc1d2fc8*001122334455*56616c6b79726965", // different type -> kept
                "garbage",
            ),
        )
        assertEquals(2, list.size)
        assertTrue(list.any { it.type == HandshakeInbox.Type.PMKID })
        assertTrue(list.any { it.type == HandshakeInbox.Type.EAPOL })
    }
}
