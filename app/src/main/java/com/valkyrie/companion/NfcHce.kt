package com.valkyrie.companion

import android.nfc.cardemulation.HostApduService
import android.os.Bundle

/**
 * Host Card Emulation: makes the PHONE emulate a Type-4 NFC tag, so another NFC reader (or another
 * phone) tapped to it reads back whatever NDEF we're serving — a URL, text, a Wi-Fi/contact handoff.
 * This is the phone doing NFC on its own, no Flipper / Chameleon needed.
 *
 * Scope is honest: Android HCE can emulate a **Type-4 NDEF tag** (great for URL/text/handoff). It
 * CANNOT clone a MIFARE Classic UID or emulate low-level card types — that's what the Chameleon is
 * for. [NdefStore.enabled] gates serving so the phone is only a tag when you turn Emulate on.
 */
object NdefStore {
    @Volatile var enabled: Boolean = false
    @Volatile var ndef: ByteArray = buildUri("https://valkyrie.local") // default payload

    /** Build an NDEF message wrapping a single URI record. */
    fun buildUri(url: String): ByteArray {
        // URI record with no abbreviation (prefix byte 0x00)
        val uriBytes = url.toByteArray(Charsets.UTF_8)
        val payload = ByteArray(uriBytes.size + 1).also { it[0] = 0x00; uriBytes.copyInto(it, 1) }
        return ndefSingle(0xD1, byteArrayOf('U'.code.toByte()), payload)
    }

    /** Build an NDEF message wrapping a single UTF-8 Text record (lang "en"). */
    fun buildText(text: String): ByteArray {
        val lang = "en".toByteArray(Charsets.US_ASCII)
        val body = text.toByteArray(Charsets.UTF_8)
        val payload = ByteArray(1 + lang.size + body.size)
        payload[0] = lang.size.toByte()
        lang.copyInto(payload, 1)
        body.copyInto(payload, 1 + lang.size)
        return ndefSingle(0xD1, byteArrayOf('T'.code.toByte()), payload)
    }

    /** One well-known NDEF record as a complete message (MB+ME short record). */
    private fun ndefSingle(header: Int, type: ByteArray, payload: ByteArray): ByteArray {
        val short = payload.size < 256
        val out = ArrayList<Byte>()
        out.add((if (short) 0xD1 else 0xC1).toByte()) // MB|ME|SR|TNF=1(well-known), or non-short
        out.add(type.size.toByte())
        if (short) out.add(payload.size.toByte())
        else {
            out.add((payload.size ushr 24).toByte()); out.add((payload.size ushr 16).toByte())
            out.add((payload.size ushr 8).toByte()); out.add(payload.size.toByte())
        }
        out.addAll(type.toList()); out.addAll(payload.toList())
        return out.toByteArray()
    }
}

class NdefHostApduService : HostApduService() {

    private var selectedFile = 0 // 0 none, 1 CC, 2 NDEF
    private val okSw = byteArrayOf(0x90.toByte(), 0x00)
    private val notFoundSw = byteArrayOf(0x6A, 0x82.toByte())
    private val wrongSw = byteArrayOf(0x6A, 0x00)

    // Type-4 NDEF application AID
    private val aidNdef = hexBytes("D2760000850101")
    // Capability Container: points at NDEF file 0xE104, max 0x7FFF
    private val ccFile = hexBytes("000F20007FFF7FFF0406E104FFFE00FF")

    override fun processCommandApdu(apdu: ByteArray?, extras: Bundle?): ByteArray {
        if (apdu == null || apdu.size < 4) return wrongSw
        if (!NdefStore.enabled) return notFoundSw
        val ins = apdu[1].toInt() and 0xFF
        val p1 = apdu[2].toInt() and 0xFF
        val p2 = apdu[3].toInt() and 0xFF

        // SELECT
        if (ins == 0xA4) {
            if (p1 == 0x04) { // select by AID
                val lc = apdu[4].toInt() and 0xFF
                val aid = apdu.copyOfRange(5, 5 + lc)
                return if (aid.contentEquals(aidNdef)) okSw else notFoundSw
            }
            if (p1 == 0x00) { // select by file id (2 bytes)
                val fid = ((apdu[5].toInt() and 0xFF) shl 8) or (apdu[6].toInt() and 0xFF)
                return when (fid) {
                    0xE103 -> { selectedFile = 1; okSw }   // CC
                    0xE104 -> { selectedFile = 2; okSw }   // NDEF
                    else -> notFoundSw
                }
            }
        }
        // READ BINARY
        if (ins == 0xB0) {
            val offset = (p1 shl 8) or p2
            val le = if (apdu.size >= 5) apdu[apdu.size - 1].toInt() and 0xFF else 0
            val file = when (selectedFile) {
                1 -> ccFile
                2 -> ndefFile()
                else -> return wrongSw
            }
            if (offset > file.size) return wrongSw
            val end = minOf(file.size, offset + if (le == 0) file.size else le)
            return file.copyOfRange(offset, end) + okSw
        }
        return wrongSw
    }

    /** NDEF file = 2-byte NLEN + the NDEF message. */
    private fun ndefFile(): ByteArray {
        val msg = NdefStore.ndef
        val nlen = byteArrayOf((msg.size ushr 8).toByte(), msg.size.toByte())
        return nlen + msg
    }

    override fun onDeactivated(reason: Int) { selectedFile = 0 }

    private fun hexBytes(s: String): ByteArray =
        ByteArray(s.length / 2) { ((Character.digit(s[it * 2], 16) shl 4) + Character.digit(s[it * 2 + 1], 16)).toByte() }
}
