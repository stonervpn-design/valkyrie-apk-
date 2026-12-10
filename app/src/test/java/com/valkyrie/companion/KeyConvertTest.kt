package com.valkyrie.companion

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A Chameleon Ultra reads the fob's 125 kHz Hitag2 transponder and recovers the
 * standard (pm3/ht2crack) 48-bit key. The Flipper's Fiat V1 RKE encoder consumes
 * the same secret but in the fiat cipher's bit order, which is the standard key
 * under a full 48-bit reversal (i<->47-i). KeyConvert.pm3Hitag2ToFiat performs
 * that reversal. Vectors are generated from keeloq-crack/fiat_v1_crack.py brev48,
 * big-endian in and out. The semantic equivalence (CU key == RKE key on a real
 * fob) is UNVERIFIED until tested against a car; these tests pin the port only.
 */
class KeyConvertTest {
    private fun hex(s: String) = ByteArray(s.length / 2) {
        ((Character.digit(s[it * 2], 16) shl 4) or Character.digit(s[it * 2 + 1], 16)).toByte()
    }

    @Test fun reversesKnownVectors() {
        assertArrayEquals(hex("D591E6A2C480"), KeyConvert.pm3Hitag2ToFiat(hex("0123456789AB")))
        assertArrayEquals(hex("FF00146B87AE"), KeyConvert.pm3Hitag2ToFiat(hex("75E1D62800FF")))
        assertArrayEquals(hex("65A525290149"), KeyConvert.pm3Hitag2ToFiat(hex("928094A4A5A6")))
    }

    @Test fun edgeCasesAreSymmetric() {
        assertArrayEquals(hex("000000000000"), KeyConvert.pm3Hitag2ToFiat(hex("000000000000")))
        assertArrayEquals(hex("FFFFFFFFFFFF"), KeyConvert.pm3Hitag2ToFiat(hex("FFFFFFFFFFFF")))
    }

    @Test fun isItsOwnInverse() {
        val k = hex("A1B2C3D4E5F6")
        assertArrayEquals(k, KeyConvert.pm3Hitag2ToFiat(KeyConvert.pm3Hitag2ToFiat(k)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsWrongLength() {
        KeyConvert.pm3Hitag2ToFiat(hex("0011223344"))
    }

    @Test fun doesNotMutateInput() {
        val k = hex("0123456789AB")
        KeyConvert.pm3Hitag2ToFiat(k)
        assertEquals("0123456789AB", k.joinToString("") { "%02X".format(it) })
    }
}
