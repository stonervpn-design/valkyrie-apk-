package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Parser for the CU DATA_CMD_LF_IDENTIFY response:
 *  [family(1)][confidence(1)][freq_khz(1)][n_iv(1)][iv... 2*n big-endian]. */
class LfIdentifyTest {

    @Test fun hitag2_is_clonable() {
        val r = LfIdentify.parse(byteArrayOf(0x02, 0x5F.toByte(), 0x7D, 0x00))
        assertEquals(LfTagFamily.HITAG2, r.family)
        assertEquals(95, r.confidence)
        assertEquals(125, r.freqKhz)
        assertTrue(r.clonable)
    }

    @Test fun none_when_silent() {
        val r = LfIdentify.parse(byteArrayOf(0x00, 0x64, 0x7D, 0x00))
        assertEquals(LfTagFamily.NONE, r.family)
        assertEquals(100, r.confidence)
        assertFalse(r.clonable)
    }

    @Test fun hitag3_aes_not_clonable_and_verdict_says_so() {
        val r = LfIdentify.parse(byteArrayOf(0x03, 0x46, 0x7D, 0x00))
        assertEquals(LfTagFamily.HITAG3_AES, r.family)
        assertFalse(r.clonable)
        assertTrue(r.verdict.contains("not clonable", ignoreCase = true))
    }

    @Test fun known_decoded_family() {
        val r = LfIdentify.parse(byteArrayOf(0x01, 0x64, 0x7D, 0x00))
        assertEquals(LfTagFamily.KNOWN_DECODED, r.family)
    }

    @Test fun unknown_present_parses_intervals() {
        // family=4, conf=40, freq=125, n=2, iv=[0x0030, 0x001F]
        val r = LfIdentify.parse(
            byteArrayOf(0x04, 0x28, 0x7D, 0x02, 0x00, 0x30, 0x00, 0x1F),
        )
        assertEquals(LfTagFamily.UNKNOWN_PRESENT, r.family)
        assertEquals(40, r.confidence)
        assertEquals(2, r.intervals.size)
        assertEquals(0x30, r.intervals[0])
        assertEquals(0x1F, r.intervals[1])
        assertFalse(r.clonable)
    }

    @Test fun short_response_does_not_crash() {
        val r = LfIdentify.parse(byteArrayOf())
        assertEquals(LfTagFamily.NONE, r.family)
        assertEquals(0, r.intervals.size)
        val r2 = LfIdentify.parse(byteArrayOf(0x02))
        assertEquals(0, r2.intervals.size)
    }

    @Test fun over_claimed_n_is_clamped_to_available() {
        // n claims 5 pairs but only 1 pair of bytes is present -> clamp to 1.
        val r = LfIdentify.parse(byteArrayOf(0x04, 0x28, 0x7D, 0x05, 0x00, 0x30))
        assertEquals(1, r.intervals.size)
        assertEquals(0x30, r.intervals[0])
    }

    @Test fun unknown_family_code_maps_to_unknown_present() {
        val r = LfIdentify.parse(byteArrayOf(0x7F, 0x20, 0x7D, 0x00))
        assertEquals(LfTagFamily.UNKNOWN_PRESENT, r.family)
    }
}
