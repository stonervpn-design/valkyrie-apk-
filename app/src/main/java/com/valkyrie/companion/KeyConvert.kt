package com.valkyrie.companion

/**
 * Converts a Chameleon-Ultra-recovered standard Hitag2 key (pm3/ht2crack order)
 * into the byte/bit order the Flipper's Fiat V1 RKE encoder consumes.
 *
 * The fiat BCM-Hitag2 cipher is standard Hitag2 under a full 48-bit reversal
 * (bit i <-> bit 47-i); see keeloq-crack/fiat_v1_crack.py brev48 and the Flipper
 * enc_fiat_v1.c key layout. Both sides treat the 48-bit key as big-endian bytes
 * (key[0] = MSB ... key[5] = LSB), matching hitag2_keys.key6_bytes.
 *
 * NOTE: that the CU-read transponder key equals the RKE secret on a given fob is
 * UNVERIFIED until round-tripped against a real car. This function is a faithful
 * port of the documented transform only; callers must surface the caveat.
 */
object KeyConvert {
    /** 6-byte big-endian pm3 Hitag2 key -> 6-byte big-endian fiat key. Own inverse. */
    fun pm3Hitag2ToFiat(key48: ByteArray): ByteArray {
        require(key48.size == 6) { "Hitag2 key must be 6 bytes, got ${key48.size}" }
        var x = 0L
        for (b in key48) x = (x shl 8) or (b.toLong() and 0xFF)
        var r = 0L
        for (i in 0 until 48) {
            r = (r shl 1) or ((x shr i) and 1L)
        }
        return ByteArray(6) { ((r shr (8 * (5 - it))) and 0xFF).toByte() }
    }
}
