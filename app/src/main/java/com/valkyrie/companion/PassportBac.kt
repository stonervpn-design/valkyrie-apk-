package com.valkyrie.companion

import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * ePassport (ICAO 9303) Basic Access Control + Secure Messaging, enough to read DG1 (the MRZ: name,
 * document number, nationality, date of birth, sex, expiry). Pure logic over a caller-supplied
 * ISO-DEP transceive. BAC keys derive from the MRZ "key" (doc number + DOB + expiry, with check
 * digits), which is why you must type those in — it proves you physically hold the passport.
 *
 * Reads your OWN passport. It cannot forge or write anything; passports are read-only + signed.
 */
object PassportBac {

    data class Result(val ok: Boolean, val error: String?, val mrz: String?, val fields: List<Pair<String, String>>)

    // ---- MRZ helpers ----
    fun checkDigit(s: String): Char {
        val w = intArrayOf(7, 3, 1); var sum = 0
        s.forEachIndexed { i, ch ->
            val v = when { ch in '0'..'9' -> ch - '0'; ch in 'A'..'Z' -> ch - 'A' + 10; else -> 0 }
            sum += v * w[i % 3]
        }
        return ('0' + (sum % 10))
    }

    internal fun mrzKey(doc: String, dob: String, exp: String): String {
        val d = doc.uppercase().padEnd(9, '<').take(9)
        return d + checkDigit(d) + dob + checkDigit(dob) + exp + checkDigit(exp)
    }

    // ---- crypto primitives ----
    internal fun sha1(b: ByteArray) = MessageDigest.getInstance("SHA-1").digest(b)

    private fun adjustParity(key: ByteArray): ByteArray {
        val k = key.copyOf()
        for (i in k.indices) {
            var b = k[i].toInt() and 0xFE
            var ones = Integer.bitCount(b)
            if (ones % 2 == 0) b = b or 1
            k[i] = b.toByte()
        }
        return k
    }

    /** Derive a 16-byte BAC/session key from a seed: SHA1(seed || c)[0..15], parity-adjusted. c=1 enc, 2 mac. */
    internal fun deriveKey(seed: ByteArray, c: Int): ByteArray {
        val d = sha1(seed + byteArrayOf(0, 0, 0, c.toByte()))
        return adjustParity(d.copyOf(16))
    }

    private fun des3Key(k16: ByteArray): SecretKeySpec = SecretKeySpec(k16 + k16.copyOf(8), "DESede") // K1K2K1
    private fun desKey(k8: ByteArray): SecretKeySpec = SecretKeySpec(k8, "DES")

    private fun tdesEnc(k16: ByteArray, data: ByteArray): ByteArray {
        val c = Cipher.getInstance("DESede/CBC/NoPadding"); c.init(Cipher.ENCRYPT_MODE, des3Key(k16), IvParameterSpec(ByteArray(8))); return c.doFinal(data)
    }
    private fun tdesDec(k16: ByteArray, data: ByteArray): ByteArray {
        val c = Cipher.getInstance("DESede/CBC/NoPadding"); c.init(Cipher.DECRYPT_MODE, des3Key(k16), IvParameterSpec(ByteArray(8))); return c.doFinal(data)
    }
    private fun desEncEcb(k8: ByteArray, block: ByteArray): ByteArray {
        val c = Cipher.getInstance("DES/ECB/NoPadding"); c.init(Cipher.ENCRYPT_MODE, desKey(k8)); return c.doFinal(block)
    }
    private fun desDecEcb(k8: ByteArray, block: ByteArray): ByteArray {
        val c = Cipher.getInstance("DES/ECB/NoPadding"); c.init(Cipher.DECRYPT_MODE, desKey(k8)); return c.doFinal(block)
    }

    private fun pad(data: ByteArray): ByteArray {
        val out = data + byteArrayOf(0x80.toByte())
        val padLen = (8 - out.size % 8) % 8
        return out + ByteArray(padLen)
    }
    private fun unpad(data: ByteArray): ByteArray {
        var i = data.size - 1
        while (i >= 0 && data[i].toInt() == 0) i--
        return if (i >= 0 && data[i].toInt() and 0xFF == 0x80) data.copyOf(i) else data
    }

    /** ISO 9797-1 MAC algorithm 3 (retail MAC) with key = Ka(8)||Kb(8); input already padded. */
    private fun retailMac(k16: ByteArray, padded: ByteArray): ByteArray {
        val ka = k16.copyOf(8); val kb = k16.copyOfRange(8, 16)
        var y = ByteArray(8)
        var i = 0
        while (i < padded.size) {
            val blk = padded.copyOfRange(i, i + 8)
            val x = ByteArray(8) { (y[it].toInt() xor blk[it].toInt()).toByte() }
            y = desEncEcb(ka, x)
            i += 8
        }
        return desEncEcb(ka, desDecEcb(kb, y))
    }

    private fun incSsc(ssc: ByteArray) {
        for (i in ssc.indices.reversed()) { val v = (ssc[i].toInt() and 0xFF) + 1; ssc[i] = v.toByte(); if (v <= 0xFF) break }
    }

    // ---- secure messaging ----
    private class Sm(val ksenc: ByteArray, val ksmac: ByteArray, val ssc: ByteArray)

    private fun smProtect(sm: Sm, cla: Int, ins: Int, p1: Int, p2: Int, data: ByteArray?, le: Int?): ByteArray {
        incSsc(sm.ssc)
        val header = byteArrayOf((cla or 0x0C).toByte(), ins.toByte(), p1.toByte(), p2.toByte())
        var do87 = ByteArray(0); var do97 = ByteArray(0)
        if (data != null) {
            val enc = tdesEnc(sm.ksenc, pad(data))
            val v = byteArrayOf(0x01) + enc
            do87 = byteArrayOf(0x87.toByte(), v.size.toByte()) + v
        }
        if (le != null) do97 = byteArrayOf(0x97.toByte(), 0x01, le.toByte())
        val m = pad(header) + do87 + do97
        val n = pad(sm.ssc + m)
        val mac = retailMac(sm.ksmac, n)
        val do8e = byteArrayOf(0x8E.toByte(), 0x08) + mac
        val body = do87 + do97 + do8e
        return header + byteArrayOf(body.size.toByte()) + body + byteArrayOf(0x00)
    }

    /** Returns decrypted response data (without SW), or null on MAC/parse failure. */
    private fun smUnprotect(sm: Sm, resp: ByteArray): ByteArray? {
        if (resp.size < 2) return null
        incSsc(sm.ssc)
        var p = 0; var do87: ByteArray? = null; var do99: ByteArray? = null; var do8e: ByteArray? = null
        val r = resp.copyOf(resp.size - 2)   // drop outer SW (90 00)
        while (p < r.size) {
            val tag = r[p].toInt() and 0xFF; p++
            var len = r[p].toInt() and 0xFF; p++
            if (len and 0x80 != 0) { val n = len and 0x7F; len = 0; repeat(n) { len = (len shl 8) or (r[p].toInt() and 0xFF); p++ } }
            val v = r.copyOfRange(p, p + len); p += len
            when (tag) { 0x87 -> do87 = v; 0x99 -> do99 = v; 0x8E -> do8e = v }
        }
        if (do8e == null) return null
        val k = (do87?.let { byteArrayOf(0x87.toByte(), it.size.toByte()) + it } ?: ByteArray(0)) +
            (do99?.let { byteArrayOf(0x99.toByte(), it.size.toByte()) + it } ?: ByteArray(0))
        val mac = retailMac(sm.ksmac, pad(sm.ssc + k))
        if (!mac.contentEquals(do8e)) return null
        val enc = do87 ?: return ByteArray(0)
        return unpad(tdesDec(sm.ksenc, enc.copyOfRange(1, enc.size)))
    }

    // ---- public flow ----
    fun read(doc: String, dob: String, exp: String, io: (ByteArray) -> ByteArray?): Result {
        try {
            val seed = sha1(mrzKey(doc, dob, exp).toByteArray(Charsets.US_ASCII)).copyOf(16)
            val kenc = deriveKey(seed, 1); val kmac = deriveKey(seed, 2)
            // SELECT eMRTD application
            io(byteArrayOf(0x00, 0xA4.toByte(), 0x04, 0x0C, 0x07, 0xA0.toByte(), 0x00, 0x00, 0x02, 0x47, 0x10, 0x01)) ?: return err("no app select")
            // GET CHALLENGE -> RND.ICC
            val gc = io(byteArrayOf(0x00, 0x84.toByte(), 0x00, 0x00, 0x08)) ?: return err("no challenge")
            if (gc.size < 10) return err("bad challenge")
            val rndIcc = gc.copyOf(8)
            val rndIfd = ByteArray(8).also { java.security.SecureRandom().nextBytes(it) }
            val kifd = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
            val s = rndIfd + rndIcc + kifd
            val eifd = tdesEnc(kenc, s)
            val mifd = retailMac(kmac, pad(eifd))
            val ext = byteArrayOf(0x00, 0x82.toByte(), 0x00, 0x00, 0x28) + eifd + mifd + byteArrayOf(0x28)
            val ea = io(ext) ?: return err("auth failed (no resp)")
            if (ea.size < 42 || (ea[ea.size - 2].toInt() and 0xFF) != 0x90) return err("BAC rejected — check the passport number / DOB / expiry")
            val eicc = ea.copyOf(32)
            val r = tdesDec(kenc, eicc)
            val kicc = r.copyOfRange(16, 32)
            val sessionSeed = ByteArray(16) { (kifd[it].toInt() xor kicc[it].toInt()).toByte() }
            val ksenc = deriveKey(sessionSeed, 1); val ksmac = deriveKey(sessionSeed, 2)
            val ssc = rndIcc.copyOfRange(4, 8) + rndIfd.copyOfRange(4, 8)
            val sm = Sm(ksenc, ksmac, ssc)

            // SELECT EF.DG1 (file 0x0101)
            io(smProtect(sm, 0x00, 0xA4, 0x02, 0x0C, byteArrayOf(0x01, 0x01), null))?.let { smUnprotect(sm, it) } ?: return err("select DG1 failed")
            // READ BINARY: first 4 bytes to get ASN.1 length, then the rest
            val head = io(smProtect(sm, 0x00, 0xB0, 0x00, 0x00, null, 0x04))?.let { smUnprotect(sm, it) } ?: return err("read DG1 header failed")
            if (head.size < 4) return err("short DG1")
            val (contentLen, lenOfLen) = asn1Len(head, 1)
            val total = 1 + lenOfLen + contentLen
            val buf = ArrayList<Byte>(); buf.addAll(head.toList())
            var off = head.size
            while (off < total) {
                val chunk = minOf(0xDF, total - off)
                val part = io(smProtect(sm, 0x00, 0xB0, (off shr 8) and 0xFF, off and 0xFF, null, chunk))?.let { smUnprotect(sm, it) } ?: break
                if (part.isEmpty()) break
                buf.addAll(part.toList()); off += part.size
            }
            val dg1 = buf.toByteArray()
            // DG1 = 61 .. 5F1F <mrz>
            val mrz = extractMrz(dg1) ?: return err("couldn't parse MRZ")
            return Result(true, null, mrz, parseMrz(mrz))
        } catch (e: Throwable) {
            return err("error: ${e.message}")
        }
    }

    private fun err(m: String) = Result(false, m, null, emptyList())

    private fun asn1Len(b: ByteArray, at: Int): Pair<Int, Int> {
        var i = at; val first = b[i].toInt() and 0xFF; i++
        return if (first and 0x80 == 0) first to 1
        else { val n = first and 0x7F; var len = 0; repeat(n) { len = (len shl 8) or (b[i].toInt() and 0xFF); i++ }; len to (1 + n) }
    }

    internal fun extractMrz(dg1: ByteArray): String? {
        // find tag 5F1F
        var i = 0
        while (i < dg1.size - 1) {
            if ((dg1[i].toInt() and 0xFF) == 0x5F && (dg1[i + 1].toInt() and 0xFF) == 0x1F) {
                val (len, ll) = asn1Len(dg1, i + 2)
                val start = i + 2 + ll
                if (start + len <= dg1.size) return String(dg1, start, len, Charsets.US_ASCII)
            }
            i++
        }
        return null
    }

    /** Parse a TD1/TD2/TD3 MRZ string into readable fields. */
    internal fun parseMrz(mrz: String): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        val lines = mrz.chunked(if (mrz.length % 44 == 0) 44 else if (mrz.length % 36 == 0) 36 else 30)
        if (mrz.length >= 88) { // TD3 passport: 2x44
            val l1 = mrz.substring(0, 44); val l2 = mrz.substring(44, 88)
            out.add("Type" to l1.substring(0, 2).replace("<", ""))
            out.add("Country" to l1.substring(2, 5).replace("<", ""))
            val names = l1.substring(5).split("<<")
            out.add("Surname" to names.getOrElse(0) { "" }.replace("<", " ").trim())
            out.add("Given names" to names.getOrElse(1) { "" }.replace("<", " ").trim())
            out.add("Passport no" to l2.substring(0, 9).replace("<", ""))
            out.add("Nationality" to l2.substring(10, 13).replace("<", ""))
            out.add("Date of birth" to fmtDate(l2.substring(13, 19)))
            out.add("Sex" to l2.substring(20, 21))
            out.add("Expiry" to fmtDate(l2.substring(21, 27)))
        } else {
            lines.forEachIndexed { i, l -> out.add("Line ${i + 1}" to l) }
        }
        return out
    }

    private fun fmtDate(yymmdd: String): String =
        if (yymmdd.length >= 6) "${yymmdd.substring(4, 6)}/${yymmdd.substring(2, 4)}/${yymmdd.substring(0, 2)}" else yymmdd
}
