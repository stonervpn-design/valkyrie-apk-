package com.valkyrie.companion

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Pure helpers from the ChameleonUltra ops. Covers the gen1a magic-card block-0 builder, including a
 * regression for the ATQA byte order: this codebase sends ATQA low-byte-first (a MIFARE-1K's 0x0004
 * is the bytes 04 00, matching FUZZ_CASES + setAntiColl), so block 0 bytes 6/7 must be 04 00 too.
 */
class ChameleonOpsTest {
    @Test fun block0LaysOutUidBccSakAtqa() {
        val uid = byteArrayOf(0xDE.toByte(), 0xAD.toByte(), 0xBE.toByte(), 0xEF.toByte())
        val b = mifareBlock0(uid, 0x08, byteArrayOf(0x04, 0x00))
        assertEquals(16, b.size)
        assertArrayEquals(uid, b.copyOfRange(0, 4))
        assertEquals("BCC = XOR of the UID", (0xDE xor 0xAD xor 0xBE xor 0xEF).toByte(), b[4])
        assertEquals("SAK", 0x08.toByte(), b[5])
        assertEquals("ATQA low byte first", 0x04.toByte(), b[6])
        assertEquals("ATQA high byte", 0x00.toByte(), b[7])
    }

    @Test fun block0CopiesOnlyFirstFourUidBytesForSevenByteUid() {
        val uid = byteArrayOf(0x04, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66)
        val b = mifareBlock0(uid, 0x00, byteArrayOf(0x44, 0x00))
        assertArrayEquals(byteArrayOf(0x04, 0x11, 0x22, 0x33), b.copyOfRange(0, 4))
        assertEquals((0x04 xor 0x11 xor 0x22 xor 0x33).toByte(), b[4])
    }

    // Must not throw on a short (invalid) UID — the old inline builder indexed uid[3] unconditionally.
    @Test fun block0ShortUidDoesNotCrash() {
        val b = mifareBlock0(byteArrayOf(0x11, 0x22, 0x33), 0x08, byteArrayOf(0x04, 0x00))
        assertEquals((0x11 xor 0x22 xor 0x33).toByte(), b[4])
    }
}
