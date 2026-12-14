package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests EMV parsing with hand-built BER-TLV / Track-2 vectors (synthetic test PANs, never real
 * card data). Covers the Track-2 Equivalent decoder, the TLV walker feeding EmvCard, PAN
 * formatting (grouping + 'F' truncation), tag search, and the summary renderer's scheme/currency/
 * country lookups.
 */
class EmvCoreTest {
    private fun bytes(hex: String): ByteArray {
        val h = hex.replace(" ", "")
        return ByteArray(h.length / 2) { ((Character.digit(h[it * 2], 16) shl 4) or Character.digit(h[it * 2 + 1], 16)).toByte() }
    }

    @Test fun decodesTrack2EquivalentData() {
        // PAN 4000001234567899, sep D, expiry 2512, service 201 — 24 nibbles, no pad
        val t2 = bytes("4000001234567899D2512201")
        val card = EmvCard()
        EmvCore.decodeTrack2(t2, t2.size, card)
        EmvCore.formatPan(card)
        assertEquals(8, card.panLen)
        assertEquals("4000 0012 3456 7899", card.panStr)
        assertEquals(0x25, card.expY)
        assertEquals(0x12, card.expM)
        assertEquals(201, card.serviceCode)
    }

    @Test fun walkParsesPanExpiryAndSeqFromRecordTlv() {
        // 5A (PAN, BCD) + 5F24 (expiry YYMMDD) + 5F34 (PAN seq)
        val rec = bytes("5A 08 4012345678909999 5F24 03 251231 5F34 01 05")
        val card = EmvCard()
        EmvCore.walk(rec, rec.size, card, 0, EmvCore.Scratch())
        EmvCore.formatPan(card)
        assertEquals("4012 3456 7890 9999", card.panStr)
        assertEquals(0x25, card.expY); assertEquals(0x12, card.expM); assertEquals(0x31, card.expD)
        assertEquals(5, card.panSeq)
    }

    @Test fun walkRecursesIntoConstructedTemplates() {
        // 70 (constructed record template) wrapping 57 (Track-2) — walker must recurse to find it
        val inner = "57 0C 4000001234567899D2512201"
        val innerLen = inner.replace(" ", "").length / 2
        val rec = bytes("70 %02X %s".format(innerLen, inner))
        val card = EmvCard()
        EmvCore.walk(rec, rec.size, card, 0, EmvCore.Scratch())
        EmvCore.formatPan(card)
        assertEquals("4000 0012 3456 7899", card.panStr)
        assertEquals(12, card.track2Len)
    }

    @Test fun formatPanStopsAtPaddingNibble() {
        val card = EmvCard()
        bytes("400000123456789F").copyInto(card.pan); card.panLen = 8
        EmvCore.formatPan(card)
        assertEquals("4000 0012 3456 789", card.panStr)
    }

    @Test fun findTagIsFlatAndReturnsNullWhenAbsent() {
        val tlv = bytes("57 05 1234567890 9F36 02 0001")
        assertEquals("0001", EmvCore.findTag(tlv, tlv.size, 0x9F36)?.joinToString("") { "%02X".format(it) })
        assertNull(EmvCore.findTag(tlv, tlv.size, 0x9F17))
    }

    @Test fun describeResolvesSchemeCurrencyCountry() {
        val card = EmvCard()
        bytes("A0000000031010").copyInto(card.aid); card.aidLen = 7
        card.currencyCode = 0x826; card.countryCode = 0x826
        card.panStr = "4000 0012 3456 7899"; card.expM = 0x12; card.expY = 0x25
        val d = EmvCore.describe(card)
        assertTrue(d.contains("Scheme Visa"))
        assertTrue(d.contains("PAN 4000 0012 3456 7899"))
        assertTrue(d.any { it.startsWith("Currency GBP") })
        assertTrue(d.any { it.startsWith("Country GB") })
        assertTrue(d.contains("Expires 12/25"))
    }
}
