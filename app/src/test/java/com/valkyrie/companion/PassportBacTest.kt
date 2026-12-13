package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Known-answer tests for ICAO 9303 Basic Access Control, pinned to the official worked example in
 * Doc 9303 Part 11, Appendix D (document L898902C<, DOB 690806, expiry 940623). The expected Kseed/
 * Kenc/Kmac are the standard's published constants, independently reproduced with a separate SHA-1/
 * DES-parity oracle — not captured from the code under test.
 */
class PassportBacTest {
    private fun hex(b: ByteArray) = b.joinToString("") { "%02X".format(it) }
    private fun seed(doc: String, dob: String, exp: String) =
        PassportBac.sha1(PassportBac.mrzKey(doc, dob, exp).toByteArray(Charsets.US_ASCII)).copyOf(16)

    @Test fun mrzInformationMatchesIcaoExample() {
        assertEquals("L898902C<369080619406236", PassportBac.mrzKey("L898902C<", "690806", "940623"))
    }

    @Test fun checkDigitsMatchIcaoExample() {
        assertEquals('3', PassportBac.checkDigit("L898902C<"))
        assertEquals('1', PassportBac.checkDigit("690806"))
        assertEquals('6', PassportBac.checkDigit("940623"))
    }

    @Test fun kSeedMatchesIcaoExample() {
        assertEquals("239AB9CB282DAF66231DC5A4DF6BFBAE", hex(seed("L898902C<", "690806", "940623")))
    }

    @Test fun kEncMatchesIcaoExample() {
        val s = seed("L898902C<", "690806", "940623")
        assertEquals("AB94FDECF2674FDFB9B391F85D7F76F2", hex(PassportBac.deriveKey(s, 1)))
    }

    @Test fun kMacMatchesIcaoExample() {
        val s = seed("L898902C<", "690806", "940623")
        assertEquals("7962D9ECE03D1ACD4C76089DCE131543", hex(PassportBac.deriveKey(s, 2)))
    }

    @Test fun derivedDesKeysHaveOddParityEveryByte() {
        val s = seed("L898902C<", "690806", "940623")
        for (k in listOf(PassportBac.deriveKey(s, 1), PassportBac.deriveKey(s, 2))) {
            for (b in k) assertEquals("odd DES parity", 1, Integer.bitCount(b.toInt() and 0xFF) % 2)
        }
    }

    @Test fun parsesTd3SpecimenMrz() {
        val l1 = "P<UTOERIKSSON<<ANNA<MARIA" + "<".repeat(19)
        val l2 = "L898902C<3UTO6908061F9406236ZE184226B<<<<<10"
        assertEquals(44, l1.length); assertEquals(44, l2.length)
        val m = PassportBac.parseMrz(l1 + l2).toMap()
        assertEquals("P", m["Type"])
        assertEquals("UTO", m["Country"])
        assertEquals("ERIKSSON", m["Surname"])
        assertEquals("ANNA MARIA", m["Given names"])
        assertEquals("L898902C", m["Passport no"])
        assertEquals("UTO", m["Nationality"])
        assertEquals("06/08/69", m["Date of birth"])
        assertEquals("F", m["Sex"])
        assertEquals("23/06/94", m["Expiry"])
    }

    @Test fun extractsMrzFromDg1Tlv() {
        val mrz = "P<UTOERIKSSON<<ANNA<MARIA" + "<".repeat(19) + "L898902C<3UTO6908061F9406236ZE184226B<<<<<10"
        val dg1 = byteArrayOf(0x5F, 0x1F, mrz.length.toByte()) + mrz.toByteArray(Charsets.US_ASCII)
        assertEquals(mrz, PassportBac.extractMrz(dg1))
    }
}
