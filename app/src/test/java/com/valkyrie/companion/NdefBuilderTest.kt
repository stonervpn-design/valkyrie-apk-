package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Known-answer tests for NDEF record/TLV/NTAG assembly, byte-for-byte against the NFC Forum URI &
 * Text RTD specs and the NTAG215 memory map. Hand-derived vectors, not captured from the code.
 */
class NdefBuilderTest {
    private fun hex(b: ByteArray) = b.joinToString(" ") { "%02X".format(it) }

    @Test fun uriRecordAbbreviatesLongestPrefix() {
        // "https://www." is code 2 and is a longer match than "https://" (code 4) — must win.
        // record = D1 01 0C 'U' 02 "example.com"
        val r = NdefBuilder.uriRecord("https://www.example.com")
        assertEquals("D1 01 0C 55 02 65 78 61 6D 70 6C 65 2E 63 6F 6D", hex(r))
    }

    @Test fun uriRecordTelPrefix() {
        // "tel:" = code 5; payload = 05 "12345"
        val r = NdefBuilder.uriRecord("tel:12345")
        assertEquals("D1 01 06 55 05 31 32 33 34 35", hex(r))
    }

    @Test fun uriRecordNoKnownPrefixUsesCodeZero() {
        val r = NdefBuilder.uriRecord("ftp://x")
        // code 0, whole URL in payload
        assertEquals("D1 01 08 55 00 66 74 70 3A 2F 2F 78", hex(r))
    }

    @Test fun textRecordUtf8EnglishStatusByte() {
        // status 0x02 = UTF-8 (bit7=0), lang length 2; "en" then "Hi"
        val r = NdefBuilder.textRecord("Hi")
        assertEquals("D1 01 05 54 02 65 6E 48 69", hex(r))
    }

    @Test fun ndefTlvWrapsWithTypeAndTerminator() {
        val msg = NdefBuilder.uriRecord("https://www.example.com") // 16 bytes
        val tlv = NdefBuilder.ndefTlv(msg)
        assertEquals(0x03.toByte(), tlv[0])         // NDEF-message TLV tag
        assertEquals(msg.size.toByte(), tlv[1])     // length
        assertEquals(0xFE.toByte(), tlv.last())     // terminator
        assertEquals(msg.size + 3, tlv.size)
    }

    @Test fun shortRecordRejectsOversizePayload() {
        assertThrows(IllegalArgumentException::class.java) {
            NdefBuilder.textRecord("x".repeat(300))
        }
    }

    @Test fun ntagPagesLayoutIsCorrect() {
        val uid = byteArrayOf(0x04, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66)
        val msg = NdefBuilder.uriRecord("tel:12345")
        val pages = NdefBuilder.ntagPages(TagType.NTAG215, uid, msg)
        assertEquals(135, pages.size)
        // page0 = uid0..2 + BCC0 (0x88 ^ uid0 ^ uid1 ^ uid2)
        assertEquals("04 11 22 BF", hex(pages[0]))
        // page1 = uid3..6
        assertEquals("33 44 55 66", hex(pages[1]))
        // page2[0] = BCC1 (uid3^uid4^uid5^uid6)
        assertEquals(0x44.toByte(), pages[2][0])
        // page3 = CC: E1 10 <size=0x3E for NTAG215> 00
        assertEquals("E1 10 3E 00", hex(pages[3]))
        // page4 = first 4 bytes of the NDEF TLV (03 <len> <msg...>)
        val tlv = NdefBuilder.ndefTlv(msg)
        assertEquals(hex(tlv.copyOfRange(0, 4)), hex(pages[4]))
    }

    @Test fun ntagPagesRejectsWrongUidLength() {
        assertThrows(IllegalArgumentException::class.java) {
            NdefBuilder.ntagPages(TagType.NTAG215, ByteArray(4), NdefBuilder.textRecord("x"))
        }
    }

    @Test fun ultralightHasNoReservedTrailer() {
        // Ultralight geo = 16 pages, reserve 0 — user data can fill through page 15.
        val pages = NdefBuilder.ntagPages(TagType.MIFARE_ULTRALIGHT, ByteArray(7), NdefBuilder.textRecord("hello ultralight tag data"))
        assertEquals(16, pages.size)
        assertTrue("CC size byte for Ultralight is 0x06", pages[3][2] == 0x06.toByte())
    }
}
