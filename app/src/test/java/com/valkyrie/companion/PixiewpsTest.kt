package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** JVM unit tests for the pure WPS pixie-dust PIN recovery (no Android deps). */
class PixiewpsTest {
    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test fun hmacSha256MatchesRfc4231Case2() {
        // RFC 4231 test case 2: key="Jefe", data="what do ya want for nothing?"
        val mac = Pixiewps.hmacSha256("Jefe".toByteArray(), "what do ya want for nothing?".toByteArray())
        assertEquals(
            "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843",
            mac.joinToString("") { "%02x".format(it) },
        )
    }

    @Test fun wpsChecksumOfKnownPin() {
        assertEquals(0, Pixiewps.checksum(1234567)) // 12345670 is a valid WPS PIN
    }

    @Test fun recoversPinWhenEsIsZero() {
        // Build a self-consistent capture: choose AuthKey/PKE/PKR/PIN, derive the E-Hashes forward,
        // then prove crack() inverts it. E-S1=E-S2=0 (the Ralink/MediaTek pixie-dust case).
        val authKey = hex("de".repeat(32))
        val pke = hex("ab".repeat(192))
        val pkr = hex("cd".repeat(192))
        val zero = ByteArray(16)
        val psk1 = Pixiewps.hmacSha256(authKey, "1234".toByteArray()).copyOf(16)
        val psk2 = Pixiewps.hmacSha256(authKey, "5670".toByteArray()).copyOf(16)
        val eHash1 = Pixiewps.hmacSha256(authKey, zero + psk1 + pke + pkr)
        val eHash2 = Pixiewps.hmacSha256(authKey, zero + psk2 + pke + pkr)

        val r = Pixiewps.crack(Pixiewps.Input(authKey, pke, pkr, eHash1, eHash2, ByteArray(16)))
        assertNotNull(r)
        assertEquals("12345670", r!!.pin)
        assertEquals(Pixiewps.Mode.ZERO, r.mode)
    }

    @Test fun recoversPinWhenEsIsENonce() {
        val authKey = hex("11".repeat(32))
        val pke = hex("22".repeat(192))
        val pkr = hex("33".repeat(192))
        val eNonce = hex("44".repeat(16))
        val psk1 = Pixiewps.hmacSha256(authKey, "0000".toByteArray()).copyOf(16)
        val psk2 = Pixiewps.hmacSha256(authKey, "0000".toByteArray()).copyOf(16)
        val eHash1 = Pixiewps.hmacSha256(authKey, eNonce + psk1 + pke + pkr)
        val eHash2 = Pixiewps.hmacSha256(authKey, eNonce + psk2 + pke + pkr)

        val r = Pixiewps.crack(Pixiewps.Input(authKey, pke, pkr, eHash1, eHash2, eNonce))
        assertNotNull(r)
        assertEquals("00000000", r!!.pin)
        assertEquals(Pixiewps.Mode.ENONCE, r.mode)
    }

    @Test fun glibcRandomMatchesKnownSrandom1Sequence() {
        // The canonical glibc srandom(1) → random() sequence.
        val g = Pixiewps.GlibcRandom(1)
        val expected = intArrayOf(1804289383, 846930886, 1681692777, 1714636915, 1957747793)
        for (e in expected) assertEquals(e, g.next())
    }

    @Test fun ecosLcgFirstOutputForSeed1() {
        assertEquals(16838, Pixiewps.ecosSeeded(1)()) // ANSI/ECOS rand() with seed 1
    }

    @Test fun crackSeedRecoversGlibcTimeSeededNonce() {
        val seed = 1_700_000_000
        val authKey = hex("77".repeat(32)); val pke = hex("88".repeat(192)); val pkr = hex("99".repeat(192))
        // The device's nonces come straight from glibc random() seeded by time.
        val g = Pixiewps.GlibcRandom(seed)
        val buf = ByteArray(48) { (g.next() and 0xFF).toByte() }
        val eNonce = buf.copyOfRange(0, 16); val es1 = buf.copyOfRange(16, 32); val es2 = buf.copyOfRange(32, 48)
        val psk1 = Pixiewps.hmacSha256(authKey, "4321".toByteArray()).copyOf(16)
        val psk2 = Pixiewps.hmacSha256(authKey, "8765".toByteArray()).copyOf(16)
        val eHash1 = Pixiewps.hmacSha256(authKey, es1 + psk1 + pke + pkr)
        val eHash2 = Pixiewps.hmacSha256(authKey, es2 + psk2 + pke + pkr)

        val r = Pixiewps.crackSeed(
            Pixiewps.Input(authKey, pke, pkr, eHash1, eHash2, eNonce),
            Pixiewps.Prng.GLIBC, seed - 3L, seed + 3L,
        )
        assertNotNull(r)
        assertEquals("43218765", r!!.pin)
        assertEquals(Pixiewps.Mode.SEED, r.mode)
    }

    @Test fun crackSeedReturnsNullOutsideWindow() {
        val seed = 1_700_000_000
        val authKey = hex("77".repeat(32)); val pke = hex("88".repeat(192)); val pkr = hex("99".repeat(192))
        val g = Pixiewps.GlibcRandom(seed)
        val buf = ByteArray(48) { (g.next() and 0xFF).toByte() }
        val eNonce = buf.copyOfRange(0, 16)
        val r = Pixiewps.crackSeed(
            Pixiewps.Input(authKey, pke, pkr, ByteArray(32), ByteArray(32), eNonce),
            Pixiewps.Prng.GLIBC, seed + 100L, seed + 103L, // window misses the real seed
        )
        assertNull(r)
    }

    @Test fun returnsNullWhenNotVulnerable() {
        // Random hashes that don't correspond to E-S=0 or E-Nonce → no recovery.
        val r = Pixiewps.crack(Pixiewps.Input(
            hex("de".repeat(32)), hex("ab".repeat(192)), hex("cd".repeat(192)),
            hex("ff".repeat(32)), hex("ee".repeat(32)), hex("00".repeat(16)),
        ))
        assertNull(r)
    }

    @Test fun parseArgsFromReaverPixiewpsLine() {
        val a = Pixiewps.parseArgs("[+] Pixiewps: pixiewps -e 11:22:33 -r 44:55 -s aabbcc -z ddeeff -a 99 -n 00 -m 77")!!
        assertEquals("112233", a.pke)
        assertEquals("4455", a.pkr)
        assertEquals("aabbcc", a.eHash1)
        assertEquals("ddeeff", a.eHash2)
        assertEquals("99", a.authKey)
        assertEquals("00", a.eNonce)
    }

    @Test fun parseArgsNullWhenIncomplete() {
        assertNull(Pixiewps.parseArgs("pixiewps -e 11 -r 22"))
    }
}
