package com.valkyrie.companion

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The multi-core EAPOL crack must agree with the single-threaded WpaCrack oracle: find a passphrase
 * that's in the list (at any lane position) and return null when it isn't. Uses a synthetic keyver-2
 * handshake whose MIC we compute with WpaCrack itself, so the test is a pure round-trip (JCE only,
 * no Android classes — JVM-safe).
 */
class WpaEapolParallelTest {

    private fun synthTarget(pass: String): WpaCrack.EapolTarget {
        val ssid = "TestNet".toByteArray(Charsets.UTF_8)
        val ap = byteArrayOf(0x00, 0x11, 0x22, 0x33, 0x44, 0x55)
        val sta = byteArrayOf(0x66, 0x77, 0x11.toByte(), 0x22, 0x33, 0x44)
        val anonce = ByteArray(32) { (it * 7 + 1).toByte() }
        val snonce = ByteArray(32) { (it * 3 + 9).toByte() }
        val eapol = ByteArray(99)
        // Key Information at bytes 5..6 (big-endian); low 3 bits = keyver. 0x008a -> keyver 2.
        eapol[5] = 0x00; eapol[6] = 0x8a.toByte()
        System.arraycopy(snonce, 0, eapol, 17, 32) // SNonce lives at offset 17 (not read by kck, but realistic)
        val zeroMic = WpaCrack.EapolTarget(ByteArray(16), ap, sta, ssid, anonce, snonce, eapol, 2)
        val kck = WpaCrack.kck(pass, zeroMic)
        val mic = WpaCrack.eapolMic(kck, eapol, 2)!!
        return WpaCrack.EapolTarget(mic, ap, sta, ssid, anonce, snonce, eapol, 2)
    }

    @Test fun findsPassphraseInList() = runBlocking {
        val t = synthTarget("correcthorse")
        val words = listOf("wrongpass1", "nope12345", "correcthorse", "alsowrong9", "zzzzzzzz9")
        val hit = CpuCrackBackend.crackEapol(t, words) {}
        assertEquals("correcthorse", hit)
    }

    @Test fun nullWhenAbsent() = runBlocking {
        val t = synthTarget("correcthorse")
        val words = listOf("wrongpass1", "nope12345", "alsowrong9")
        assertNull(CpuCrackBackend.crackEapol(t, words) {})
    }

    @Test fun matchesSequentialOracle() = runBlocking {
        val t = synthTarget("hunter2hunter")
        val words = listOf("aaaaaaaa1", "bbbbbbbb2", "hunter2hunter", "cccccccc3", "dddddddd4", "eeeeeeee5")
        val parallel = CpuCrackBackend.crackEapol(t, words) {}
        val sequential = WpaCrack.crackEapol(t, words.asSequence())
        assertEquals(sequential, parallel)
    }
}
