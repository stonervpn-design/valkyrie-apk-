package com.valkyrie.companion.crypto

/** Pure-Kotlin SHA-1 (FIPS 180-1). No platform crypto — runs on Android and iOS alike. */
object Sha1 {
    fun hash(message: ByteArray): ByteArray {
        var h0 = 0x67452301
        var h1 = 0xEFCDAB89.toInt()
        var h2 = 0x98BADCFE.toInt()
        var h3 = 0x10325476
        var h4 = 0xC3D2E1F0.toInt()

        val ml = message.size.toLong() * 8
        val withOne = message + byteArrayOf(0x80.toByte())
        var padLen = 56 - (withOne.size % 64)
        if (padLen <= 0) padLen += 64
        val lenBytes = ByteArray(8) { (ml ushr (56 - it * 8)).toByte() }
        val padded = withOne + ByteArray(padLen) + lenBytes

        val w = IntArray(80)
        var i = 0
        while (i < padded.size) {
            for (t in 0 until 16) {
                w[t] = ((padded[i + t * 4].toInt() and 0xFF) shl 24) or
                    ((padded[i + t * 4 + 1].toInt() and 0xFF) shl 16) or
                    ((padded[i + t * 4 + 2].toInt() and 0xFF) shl 8) or
                    (padded[i + t * 4 + 3].toInt() and 0xFF)
            }
            for (t in 16 until 80) {
                val v = w[t - 3] xor w[t - 8] xor w[t - 14] xor w[t - 16]
                w[t] = (v shl 1) or (v ushr 31)
            }
            var a = h0; var b = h1; var c = h2; var d = h3; var e = h4
            for (t in 0 until 80) {
                val f: Int
                val k: Int
                when {
                    t < 20 -> { f = (b and c) or (b.inv() and d); k = 0x5A827999 }
                    t < 40 -> { f = b xor c xor d; k = 0x6ED9EBA1 }
                    t < 60 -> { f = (b and c) or (b and d) or (c and d); k = 0x8F1BBCDC.toInt() }
                    else -> { f = b xor c xor d; k = 0xCA62C1D6.toInt() }
                }
                val tmp = ((a shl 5) or (a ushr 27)) + f + e + k + w[t]
                e = d; d = c; c = (b shl 30) or (b ushr 2); b = a; a = tmp
            }
            h0 += a; h1 += b; h2 += c; h3 += d; h4 += e
            i += 64
        }
        return intBE(h0) + intBE(h1) + intBE(h2) + intBE(h3) + intBE(h4)
    }

    private fun intBE(x: Int) = byteArrayOf((x ushr 24).toByte(), (x ushr 16).toByte(), (x ushr 8).toByte(), x.toByte())
}

/** HMAC-SHA1 (RFC 2104) built on the pure-Kotlin [Sha1]. */
object HmacSha1 {
    fun mac(key: ByteArray, message: ByteArray): ByteArray {
        val block = 64
        var k = if (key.size > block) Sha1.hash(key) else key
        if (k.size < block) k = k + ByteArray(block - k.size)
        val ipad = ByteArray(block) { (k[it].toInt() xor 0x36).toByte() }
        val opad = ByteArray(block) { (k[it].toInt() xor 0x5c).toByte() }
        return Sha1.hash(opad + Sha1.hash(ipad + message))
    }
}

/** TOTP (RFC 6238) and the Base32 secret decoding used by Google Authenticator / otpauth URIs. */
object Totp {
    /** Current one-time code for [key] at [timeSeconds] (Unix). Default: 6 digits, 30-second step. */
    fun codeAt(key: ByteArray, timeSeconds: Long, step: Int = 30, t0: Long = 0, digits: Int = 6): String {
        val counter = (timeSeconds - t0) / step
        val msg = ByteArray(8) { ((counter ushr (56 - it * 8)) and 0xFF).toByte() }
        val h = HmacSha1.mac(key, msg)
        val off = h[h.size - 1].toInt() and 0x0F
        val bin = ((h[off].toInt() and 0x7F) shl 24) or
            ((h[off + 1].toInt() and 0xFF) shl 16) or
            ((h[off + 2].toInt() and 0xFF) shl 8) or
            (h[off + 3].toInt() and 0xFF)
        var mod = 1
        repeat(digits) { mod *= 10 }
        return (bin % mod).toString().padStart(digits, '0')
    }

    /** Seconds remaining in the current [step] window at [timeSeconds]. */
    fun secondsRemaining(timeSeconds: Long, step: Int = 30): Int = (step - (timeSeconds % step)).toInt()

    /** RFC 4648 Base32 decode (case-insensitive, tolerant of spaces and padding). Returns empty on no valid chars. */
    fun base32Decode(input: String): ByteArray {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        var buffer = 0
        var bitsLeft = 0
        val out = ArrayList<Byte>()
        for (ch in input.trim().uppercase()) {
            if (ch == '=' || ch == ' ' || ch == '-') continue
            val v = alphabet.indexOf(ch)
            if (v < 0) continue
            buffer = (buffer shl 5) or v
            bitsLeft += 5
            if (bitsLeft >= 8) {
                bitsLeft -= 8
                out.add(((buffer ushr bitsLeft) and 0xFF).toByte())
            }
        }
        return out.toByteArray()
    }
}
