package com.valkyrie.companion

import android.app.Activity
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.Pill

private val NFC_TYPES = listOf("URL", "Text", "Tel", "Email", "SMS", "Geo", "App", "WiFi")
private fun hintFor(t: String) = when (t) {
    "URL" -> "https://…"; "Text" -> "any text"; "Tel" -> "+441234567890"; "Email" -> "name@host.com"
    "SMS" -> "+44…?body=hi"; "Geo" -> "51.5,-0.12"; "App" -> "com.package.name (Android app to launch)"
    "WiFi" -> "SSID|password"; else -> ""
}

/**
 * Phone NFC Write + Emulate — the phone writing/being a tag on its own (no Flipper / Chameleon).
 * Supports URL, Text, Tel, Email, SMS, Geo, App-launch, and WiFi-join NDEF records.
 *  - WRITE: pick a type, fill it in, tap a writable tag to program it.
 *  - EMULATE: the phone becomes a Type-4 NDEF tag (HCE) serving that record to any reader.
 */
@Composable
fun NfcWriteScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    val adapter = remember { NfcAdapter.getDefaultAdapter(ctx) }

    var mode by remember { mutableStateOf("write") }          // "write" | "emulate"
    var recType by remember { mutableStateOf("URL") }
    var content by remember { mutableStateOf("https://") }
    var emulating by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(if (adapter == null) "No NFC on this phone." else "Ready.") }

    fun ndefMsg(): NdefMessage = NdefMessage(recordFor(recType, content))

    DisposableEffect(mode, recType, content, adapter, activity) {
        if (mode == "write" && adapter != null && activity != null) {
            val cb = NfcAdapter.ReaderCallback { tag -> status = writeTag(tag, ndefMsg()) }
            val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
                NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
            runCatching { adapter.enableReaderMode(activity, cb, flags, null) }
            onDispose { runCatching { adapter.disableReaderMode(activity) } }
        } else onDispose { }
    }
    DisposableEffect(Unit) { onDispose { NdefStore.enabled = false } }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Phone NFC", "WRITE & EMULATE — NO FLIPPER", onClose) {
            if (emulating) Pill("emulating", Valkyrie.amber, Valkyrie.amberDim, dot = true)
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecButton("Write to tag", Modifier.weight(1f), accent = mode == "write") { mode = "write"; NdefStore.enabled = false; emulating = false }
            SecButton("Emulate (be a tag)", Modifier.weight(1f), accent = mode == "emulate") { mode = "emulate" }
        }

        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // type chips (4 per row)
                NFC_TYPES.chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { t -> SecButton(t, Modifier.weight(1f), accent = recType == t) {
                            recType = t
                            if (t == "URL" && !content.startsWith("http")) content = "https://"
                        } }
                    }
                }
                OutlinedTextField(content, { content = it }, Modifier.fillMaxWidth(),
                    label = { Text(hintFor(recType), fontSize = 11.sp) }, singleLine = recType != "Text")

                if (mode == "write") {
                    Text("Tap a writable tag (NTAG / Ultralight / NDEF) to the back of the phone to program it.",
                        color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.sp)
                } else {
                    SecButton(if (emulating) "■ Stop emulating" else "▶ Emulate this as a tag", Modifier.fillMaxWidth(), accent = !emulating) {
                        if (emulating) { NdefStore.enabled = false; emulating = false; status = "Stopped emulating." }
                        else {
                            NdefStore.ndef = ndefMsg().toByteArray()
                            NdefStore.enabled = true; emulating = true
                            status = "Emulating — tap the phone to any NFC reader."
                        }
                    }
                    Text("Your phone now presents as a Type-4 NDEF tag. HCE serves NDEF (URL/text/handoff) — it can't clone a MIFARE UID (that's the Chameleon's job).",
                        color = Valkyrie.faint, fontSize = 10.sp, lineHeight = 13.5.sp)
                }
            }
        }

        ValkyrieCard(border = Valkyrie.amber.copy(alpha = 0.4f)) { Text(status, color = Valkyrie.fg, fontSize = 12.sp) }
        if (adapter != null && !adapter.isEnabled) Text("NFC is off — enable it in system settings.", color = Valkyrie.warn, fontSize = 11.sp)
    }
}

/** Build the NDEF record for a given type + content. */
private fun recordFor(type: String, content: String): NdefRecord = when (type) {
    "Text" -> NdefRecord.createTextRecord("en", content)
    "Tel" -> NdefRecord.createUri("tel:" + content.trim())
    "Email" -> NdefRecord.createUri("mailto:" + content.trim())
    "SMS" -> NdefRecord.createUri("sms:" + content.trim())
    "Geo" -> NdefRecord.createUri("geo:" + content.trim())
    "App" -> NdefRecord.createApplicationRecord(content.trim())
    "WiFi" -> wifiRecord(content)
    else -> NdefRecord.createUri(content.trim())
}

/** WiFi Simple Config (WSC) handover record: "SSID|password" -> WPA2/AES credential. */
private fun wifiRecord(ssidPass: String): NdefRecord {
    val ssid = ssidPass.substringBefore('|')
    val pass = ssidPass.substringAfter('|', "")
    fun tlv(type: Int, value: ByteArray): ByteArray =
        byteArrayOf((type shr 8).toByte(), type.toByte(), (value.size shr 8).toByte(), value.size.toByte()) + value
    val cred = tlv(0x1026, byteArrayOf(1)) +                         // Network Index
        tlv(0x1045, ssid.toByteArray(Charsets.UTF_8)) +             // SSID
        tlv(0x1003, byteArrayOf(0x00, 0x20)) +                      // Auth: WPA2-PSK
        tlv(0x100F, byteArrayOf(0x00, 0x08)) +                      // Encr: AES
        tlv(0x1027, pass.toByteArray(Charsets.UTF_8)) +             // Network Key
        tlv(0x1020, ByteArray(6))                                   // MAC (any)
    val payload = tlv(0x100E, cred)                                 // Credential
    return NdefRecord(NdefRecord.TNF_MIME_MEDIA, "application/vnd.wfa.wsc".toByteArray(Charsets.US_ASCII), ByteArray(0), payload)
}

private fun writeTag(tag: Tag, msg: NdefMessage): String {
    return runCatching {
        val ndef = Ndef.get(tag)
        if (ndef != null) {
            ndef.connect()
            if (!ndef.isWritable) { ndef.close(); return "Tag is read-only." }
            if (ndef.maxSize < msg.toByteArray().size) { ndef.close(); return "Tag too small (${ndef.maxSize} B)." }
            ndef.writeNdefMessage(msg); ndef.close()
            "✓ Written ${msg.toByteArray().size} B to ${tag.id.joinToString("") { "%02X".format(it) }}"
        } else {
            val fmt = NdefFormatable.get(tag) ?: return "Tag isn't NDEF-writable."
            fmt.connect(); fmt.format(msg); fmt.close()
            "✓ Formatted + written to ${tag.id.joinToString("") { "%02X".format(it) }}"
        }
    }.getOrElse { "Write failed: ${it.message}" }
}
