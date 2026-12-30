package com.valkyrie.companion.crypto

/**
 * KeeLoq block cipher — 32-bit block, 64-bit key, 528-round NLFSR.
 *
 * This is the canonical algorithm used across the Valkyrie codebase (Flipper `keeloq.c`,
 * `kl_crack.py`, the ONYX `klrx` engine). Constants are the authoritative set:
 *   NLF lookup word = 0x3A5C742E, NLF taps = {31,26,20,9,1}, linear taps = {16,0}, key index = i mod 64, 528 rounds.
 *
 * Pure Kotlin — compiles identically for Android and iOS, no platform dependency.
 * Round-trip (decrypt(encrypt(p,k),k) == p) is bit-exact; see KeeLoqTest for known-answer vectors.
 */
object KeeLoq {
    private const val NLF = 0x3A5C742EL

    private fun bit(x: Long, n: Int): Int = ((x ushr n) and 1L).toInt()
    private fun keyBit(key: Long, n: Int): Int = ((key ushr n) and 1L).toInt()

    /** 5-input NLF index = 16a + 8b + 4c + 2d + e, read from the taps in order {msb..lsb}. */
    private fun g5(x: Long, a: Int, b: Int, c: Int, d: Int, e: Int): Int =
        bit(x, a) or (bit(x, b) shl 1) or (bit(x, c) shl 2) or (bit(x, d) shl 3) or (bit(x, e) shl 4)

    private fun nlf(idx: Int): Int = ((NLF ushr idx) and 1L).toInt()

    /** Encrypt a 32-bit block under a 64-bit key. */
    fun encrypt(data: Long, key: Long): Long {
        var x = data and 0xFFFFFFFFL
        for (r in 0 until 528) {
            val fb = bit(x, 0) xor bit(x, 16) xor keyBit(key, r and 63) xor nlf(g5(x, 1, 9, 20, 26, 31))
            x = ((x ushr 1) or (fb.toLong() shl 31)) and 0xFFFFFFFFL
        }
        return x
    }

    /** Decrypt a 32-bit block under a 64-bit key (the inverse of [encrypt]). */
    fun decrypt(data: Long, key: Long): Long {
        var x = data and 0xFFFFFFFFL
        for (r in 0 until 528) {
            val fb = bit(x, 31) xor bit(x, 15) xor keyBit(key, (15 - r) and 63) xor nlf(g5(x, 0, 8, 19, 25, 30))
            x = ((x shl 1) or fb.toLong()) and 0xFFFFFFFFL
        }
        return x
    }

    /** Decoded fields of a typical KeeLoq hopping-code plaintext. */
    data class Hop(val counter: Int, val discrimination: Int, val button: Int) {
        val raw: Long get() = (counter.toLong() and 0xFFFF) or
            ((discrimination.toLong() and 0xFFF) shl 16) or
            ((button.toLong() and 0xF) shl 28)
    }

    /** Split a decrypted 32-bit plaintext into the conventional {button[4] | disc[12] | counter[16]} fields. */
    fun decodeHop(plain: Long): Hop = Hop(
        counter = (plain and 0xFFFF).toInt(),
        discrimination = ((plain ushr 16) and 0xFFF).toInt(),
        button = ((plain ushr 28) and 0xF).toInt(),
    )
}
