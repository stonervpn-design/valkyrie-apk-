package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests NDEF decoding: round-trips against NdefBuilder (build pages → parse them back) so a layout
 * mismatch between the two modules is caught, plus direct TLV vectors and truncation safety.
 */
class NfcParseTest {
    @Test fun roundTripUriRecordThroughNtagPages() {
        val pages = NdefBuilder.ntagPages(
            TagType.NTAG215, ByteArray(7), NdefBuilder.uriRecord("https://www.example.com"))
        assertEquals(listOf("URI  https://www.example.com"), NfcParse.decodeNdef(pages))
    }

    @Test fun roundTripTextRecordThroughNtagPages() {
        val pages = NdefBuilder.ntagPages(
            TagType.NTAG213, ByteArray(7), NdefBuilder.textRecord("Hi", "en"))
        assertEquals(listOf("Text (en)  Hi"), NfcParse.decodeNdef(pages))
    }

    @Test fun roundTripTelUriExpandsAbbreviation() {
        val pages = NdefBuilder.ntagPages(
            TagType.NTAG215, ByteArray(7), NdefBuilder.uriRecord("tel:12345"))
        assertEquals(listOf("URI  tel:12345"), NfcParse.decodeNdef(pages))
    }

    @Test fun emptyWhenNoUserPages() {
        // pages <= 4 means only UID/CC header present, no NDEF data
        assertTrue(NfcParse.decodeNdef(List(4) { ByteArray(4) }).isEmpty())
    }

    @Test fun nullTlvIsSkippedAndTerminatorStops() {
        // page4 = 00 (NULL TLV) then 03 03 D1... (a tiny NDEF URI) then FE terminator
        val uri = NdefBuilder.uriRecord("tel:1")            // D1 01 02 55 05 31  (6 bytes)
        val tlv = byteArrayOf(0x00) + NdefBuilder.ndefTlv(uri) + byteArrayOf(0xFE.toByte())
        val pages = ArrayList<ByteArray>()
        repeat(4) { pages.add(ByteArray(4)) }
        var i = 0
        while (i < tlv.size) { pages.add(ByteArray(4).also { for (j in 0 until 4) if (i + j < tlv.size) it[j] = tlv[i + j] }); i += 4 }
        assertEquals(listOf("URI  tel:1"), NfcParse.decodeNdef(pages))
    }

    @Test fun truncatedRecordDoesNotCrash() {
        // A TLV claiming an NDEF message but cut off mid-record must return safely, not throw.
        val pages = ArrayList<ByteArray>()
        repeat(4) { pages.add(ByteArray(4)) }
        pages.add(byteArrayOf(0x03, 0x10, 0xD1.toByte(), 0x01)) // tag 03, len 16, header, typelen — then nothing
        val out = NfcParse.decodeNdef(pages) // must not throw
        assertTrue(out.isEmpty() || out.all { it.isNotEmpty() })
    }
}
