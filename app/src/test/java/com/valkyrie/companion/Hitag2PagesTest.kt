package com.valkyrie.companion

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Extracting a candidate 48-bit Hitag2 key + UID from a Chameleon Ultra page dump.
 * Standard layout: page0 = UID, page4 = KEYLOW (32b), page5 low 2 bytes = KEYHIGH (16b).
 * The exact byte order vs the fiat cipher is finalised against a real dump (then fed
 * through KeyConvert.pm3Hitag2ToFiat); until then this is the documented default and
 * callers label the result UNVERIFIED. Protected/unreadable key pages (all 00 or all FF)
 * yield null so the UI can fall back to the nonce route instead of sending a junk key.
 */
class Hitag2PagesTest {
    private fun pages(vararg hex: String) = Array(hex.size) { i ->
        ByteArray(4) { ((Character.digit(hex[i][it * 2], 16) shl 4) or Character.digit(hex[i][it * 2 + 1], 16)).toByte() }
    }

    @Test fun extractsKeyFromPages4And5() {
        val p = pages("75E1D628", "00000000", "00000000", "4B000000", "11223344", "5566AABB", "00000000", "00000000")
        assertArrayEquals(
            byteArrayOf(0x11, 0x22, 0x33, 0x44, 0x55, 0x66),
            hitag2KeyFromPages(p),
        )
    }

    @Test fun uidFromPage0BigEndian() {
        val p = pages("75E1D628", "00000000", "00000000", "00000000", "11223344", "55660000")
        assertEquals(0x75E1D628L, hitag2UidFromPages(p))
    }

    @Test fun protectedKeyPagesYieldNull() {
        assertNull(hitag2KeyFromPages(pages("75E1D628", "00000000", "00000000", "00000000", "00000000", "00000000")))
        assertNull(hitag2KeyFromPages(pages("75E1D628", "00000000", "00000000", "00000000", "FFFFFFFF", "FFFF0000")))
    }

    @Test fun tooFewPagesYieldNull() {
        assertNull(hitag2KeyFromPages(pages("75E1D628", "11223344")))
    }
}
