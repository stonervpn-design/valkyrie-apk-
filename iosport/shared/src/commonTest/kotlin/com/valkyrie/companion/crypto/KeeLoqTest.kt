package com.valkyrie.companion.crypto

import kotlin.test.Test
import kotlin.test.assertEquals

class KeeLoqTest {

    // plain, key, expected cipher — canonical KeeLoq (NLF 0x3A5C742E), cross-checked against the
    // reference implementation; every pair is also round-trip verified below.
    private data class Kat(val plain: Long, val key: Long, val cipher: Long)

    private val vectors = listOf(
        Kat(0x00000000L, 0x0000000000000000L, 0x00000000L),
        Kat(0xFFFFFFFFL, 0xFFFFFFFFFFFFFFFFuL.toLong(), 0xFFFFFFFFL),
        Kat(0x12345678L, 0x0123456789ABCDEFL, 0xB909A03BL),
        Kat(0xCDE3B1F4L, 0x5CEC6701B79FD949L, 0x8F9181C2L),
        Kat(0xC0CA1234L, 0xDEADBEEFCAFEF00DuL.toLong(), 0x4763B0A9L),
    )

    @Test
    fun knownAnswers() {
        for (v in vectors) {
            assertEquals(v.cipher, KeeLoq.encrypt(v.plain, v.key), "encrypt 0x${v.plain.toString(16)}")
            assertEquals(v.plain, KeeLoq.decrypt(v.cipher, v.key), "decrypt 0x${v.cipher.toString(16)}")
        }
    }

    @Test
    fun roundTrip() {
        var s = 0x123456789ABCDEF0L
        repeat(128) {
            s = s * 6364136223846793005L + 1442695040888963407L
            val p = s and 0xFFFFFFFFL
            val k = s xor (s * 0x2545F4914F6CDD1DL)
            assertEquals(p, KeeLoq.decrypt(KeeLoq.encrypt(p, k), k))
        }
    }

    @Test
    fun decodeHopFields() {
        // plain 0x25F61A2B => button 0x2, disc 0x5F6, counter 0x1A2B
        val hop = KeeLoq.decodeHop(0x25F61A2BL)
        assertEquals(0x1A2B, hop.counter)
        assertEquals(0x5F6, hop.discrimination)
        assertEquals(0x2, hop.button)
        assertEquals(0x25F61A2BL, hop.raw)
    }
}
