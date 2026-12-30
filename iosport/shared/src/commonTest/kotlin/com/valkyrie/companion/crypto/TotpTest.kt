package com.valkyrie.companion.crypto

import kotlin.test.Test
import kotlin.test.assertEquals

class TotpTest {

    private fun hex(b: ByteArray) = b.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    // RFC 6238 Appendix B SHA-1 seed.
    private val seed = "12345678901234567890".encodeToByteArray()

    @Test
    fun sha1KnownAnswers() {
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", hex(Sha1.hash("abc".encodeToByteArray())))
        assertEquals("da39a3ee5e6b4b0d3255bfef95601890afd80709", hex(Sha1.hash(ByteArray(0))))
    }

    @Test
    fun hmacSha1KnownAnswer() {
        val msg = ByteArray(8).also { it[7] = 1 } // counter = 1
        assertEquals("75a48a19d4cbe100644e8ac1397eea747a2d33ab", hex(HmacSha1.mac(seed, msg)))
    }

    @Test
    fun rfc6238Vectors() {
        assertEquals("94287082", Totp.codeAt(seed, 59L, digits = 8))
        assertEquals("07081804", Totp.codeAt(seed, 1111111109L, digits = 8))
        assertEquals("14050471", Totp.codeAt(seed, 1111111111L, digits = 8))
        assertEquals("89005924", Totp.codeAt(seed, 1234567890L, digits = 8))
        assertEquals("69279037", Totp.codeAt(seed, 2000000000L, digits = 8))
        assertEquals("287082", Totp.codeAt(seed, 59L, digits = 6))
    }

    @Test
    fun base32Decode() {
        assertEquals("foo", Totp.base32Decode("MZXW6").decodeToString())
        assertEquals("foobar", Totp.base32Decode("MZXW6YTBOI======").decodeToString())
        assertEquals("12345678901234567890", Totp.base32Decode("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ").decodeToString())
    }

    @Test
    fun secondsRemaining() {
        assertEquals(1, Totp.secondsRemaining(89L))   // 89 % 30 = 29 -> 1 left
        assertEquals(30, Totp.secondsRemaining(60L))  // exact boundary
    }
}
