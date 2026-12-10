package com.valkyrie.companion

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * SET_FOB is the phone->Flipper message that hands a Chameleon-Ultra-sourced key
 * to the "Receive fob from CU" firmware flow. Wire format on the custom channel:
 *   [0x30][uid:4 LE][button:1][key:6]  = 12 bytes
 * UID is little-endian to match the channel's existing BEGIN/TRACE convention.
 */
class SetFobFrameTest {
    private fun hex(s: String) = ByteArray(s.length / 2) {
        ((Character.digit(s[it * 2], 16) shl 4) or Character.digit(s[it * 2 + 1], 16)).toByte()
    }

    @Test fun framesUidLittleEndianWithKey() {
        val f = frameSetFob(0x75E1D628L, 0x01, hex("FF00146B87AE"))
        assertArrayEquals(hex("30" + "28D6E175" + "01" + "FF00146B87AE"), f)
    }

    @Test fun lengthAndOpcode() {
        val f = frameSetFob(0x00000001L, 0x08, hex("000000000000"))
        assertEquals(12, f.size)
        assertEquals(OP_SET_FOB.toByte(), f[0])
        assertEquals(0x08.toByte(), f[5])
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsWrongKeyLength() {
        frameSetFob(1L, 1, hex("0011223344"))
    }
}
