package com.valkyrie.companion

import android.app.Activity
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import java.net.URLDecoder

/** What we managed to read off a tapped tag. */
private data class TagRead(
    val uid: String,
    val type: String,
    val techs: List<String>,
    val records: List<String>,
    val airtagUrl: String?,
    val airtagParams: Map<String, String>,
)

/** Name the chip/standard from the tag's supported technologies. */
private fun fingerprint(techs: List<String>): String {
    val t = techs.map { it.lowercase() }
    return when {
        "mifareclassic" in t -> "MIFARE Classic (13.56 MHz, ISO 14443-A)"
        "mifareultralight" in t -> "MIFARE Ultralight / NTAG (ISO 14443-A)"
        "nfcf" in t -> "FeliCa (NFC-F / JIS X 6319-4)"
        "nfcv" in t -> "ISO 15693 vicinity tag (NFC-V)"
        "isodep" in t && "nfcb" in t -> "ISO 14443-4 Type B (DESFire/EMV/passport-class)"
        "isodep" in t -> "ISO 14443-4 Type A (DESFire / EMV / JavaCard)"
        "ndefformatable" in t -> "Blank NDEF-formatable tag"
        "nfca" in t -> "ISO 14443-A tag"
        else -> techs.firstOrNull() ?: "Unknown"
    }
}

/**
 * Tap-a-tag identifier: puts the phone's NFC into reader mode and reads whatever tag you touch. Built
 * for the counter-surveillance case — tap a tracker you found (e.g. an AirTag) and it reads the
 * **lost-mode NDEF** the tag exposes: the found.apple.com URL plus the owner's PARTIAL phone number
 * and the tag serial, so a planted tracker becomes attributable. Also decodes ordinary NDEF tags
 * (URL / text / NTAG / MIFARE) generically. Phone NFC only — no Flipper needed.
 */
@Composable
fun TagIdentifyScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    val adapter = remember { NfcAdapter.getDefaultAdapter(ctx) }

    var read by remember { mutableStateOf<TagRead?>(null) }
    var status by remember { mutableStateOf(if (adapter == null) "This phone has no NFC." else if (adapter.isEnabled) "Hold the tag to the back of your phone…" else "Turn NFC on in system settings.") }

    DisposableEffect(adapter, activity) {
        if (adapter != null && activity != null) {
            val cb = NfcAdapter.ReaderCallback { tag -> read = parseTag(tag); status = "Read OK — tap another to re-read." }
            val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
                NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V or
                NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
            runCatching { adapter.enableReaderMode(activity, cb, flags, null) }
        }
        onDispose { if (adapter != null && activity != null) runCatching { adapter.disableReaderMode(activity) } }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Tag Identify", "TAP A TRACKER / NFC TAG", onClose) {
            Pill(if (read != null) "read" else "ready", Valkyrie.live, Valkyrie.liveDim, dot = true)
        }

        ValkyrieCard(border = Valkyrie.amber.copy(alpha = 0.5f)) {
            Text(status, color = Valkyrie.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }

        read?.let { r ->
            if (r.airtagUrl != null) {
                ValkyrieCard(border = Valkyrie.warn.copy(alpha = 0.7f)) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("🔎 Apple Find My tag (AirTag)", color = Valkyrie.warn, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        r.airtagParams["serial"]?.let { Text("Serial: $it", color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 12.sp) }
                        r.airtagParams["phone"]?.let { Text("Owner phone (partial): $it", color = Valkyrie.crit, fontFamily = ValkyrieMono, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                        r.airtagParams["message"]?.let { Text("Lost-mode message: $it", color = Valkyrie.fg, fontSize = 12.sp) }
                        Text(r.airtagUrl, color = Valkyrie.info, fontFamily = ValkyrieMono, fontSize = 10.sp)
                        Text("A tag showing a partial phone number is in LOST MODE — it's actively registered to someone. Open the URL to see the owner's recovery message.",
                            color = Valkyrie.faint, fontSize = 10.sp, lineHeight = 13.5.sp)
                    }
                }
            }
            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Tag details", color = Valkyrie.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(r.type, color = Valkyrie.info, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("UID: ${r.uid}", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp)
                    Text("Tech: ${r.techs.joinToString(", ")}", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
                    if (r.records.isEmpty()) Text("No NDEF records.", color = Valkyrie.faint, fontSize = 10.5.sp)
                    r.records.forEach { Text("• $it", color = Valkyrie.fg, fontSize = 11.sp, lineHeight = 15.sp) }
                }
            }
        }

        ValkyrieCard {
            Text("Found a tracker on you? Tap it here to read its lost-mode info, then neutralise it — pull the battery or Faraday-bag it. (Phone NFC only; works on AirTags, NTAG/MIFARE access cards, NFC posters, etc.)",
                color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.5.sp)
        }
    }
}

private fun parseTag(tag: Tag): TagRead {
    val uid = tag.id.joinToString(":") { "%02X".format(it) }
    val techs = tag.techList.map { it.substringAfterLast('.') }
    val records = ArrayList<String>()
    var airtagUrl: String? = null
    var airtagParams: Map<String, String> = emptyMap()

    runCatching {
        val ndef = Ndef.get(tag)
        if (ndef != null) {
            ndef.connect()
            val msg = ndef.ndefMessage ?: ndef.cachedNdefMessage
            ndef.close()
            msg?.records?.forEach { rec ->
                val decoded = decodeRecord(rec)
                records.add(decoded)
                if (decoded.contains("found.apple.com", ignoreCase = true)) {
                    airtagUrl = decoded.substringAfter(": ", decoded)
                    airtagParams = parseAirtagUrl(airtagUrl!!)
                }
            }
        }
    }
    return TagRead(uid, fingerprint(techs), techs, records, airtagUrl, airtagParams)
}

private fun decodeRecord(rec: NdefRecord): String {
    return when (rec.tnf) {
        NdefRecord.TNF_WELL_KNOWN -> when {
            rec.type.contentEquals(NdefRecord.RTD_URI) -> {
                val p = rec.payload
                if (p.isEmpty()) "URI: (empty)" else "URI: " + uriPrefix(p[0].toInt() and 0xFF) + String(p, 1, p.size - 1, Charsets.UTF_8)
            }
            rec.type.contentEquals(NdefRecord.RTD_TEXT) -> {
                val p = rec.payload
                if (p.isEmpty()) "Text: (empty)" else {
                    val langLen = p[0].toInt() and 0x3F
                    "Text: " + String(p, 1 + langLen, p.size - 1 - langLen, Charsets.UTF_8)
                }
            }
            else -> "Record: " + String(rec.payload, Charsets.UTF_8)
        }
        NdefRecord.TNF_ABSOLUTE_URI, NdefRecord.TNF_EXTERNAL_TYPE -> "URI: " + String(rec.type, Charsets.UTF_8) + String(rec.payload, Charsets.UTF_8)
        NdefRecord.TNF_MIME_MEDIA -> "MIME ${String(rec.type, Charsets.UTF_8)}: " + String(rec.payload, Charsets.UTF_8)
        else -> "Record (tnf ${rec.tnf}): " + rec.payload.joinToString("") { "%02X".format(it) }.take(48)
    }
}

/** NDEF URI record abbreviation table (the first payload byte). */
private fun uriPrefix(code: Int): String = when (code) {
    0x00 -> ""; 0x01 -> "http://www."; 0x02 -> "https://www."; 0x03 -> "http://"; 0x04 -> "https://"
    0x05 -> "tel:"; 0x06 -> "mailto:"; else -> ""
}

/** Pull serial / partial phone / message out of a found.apple.com lost-mode URL. */
private fun parseAirtagUrl(url: String): Map<String, String> {
    val out = HashMap<String, String>()
    val q = url.substringAfter('?', "")
    q.split('&').forEach { kv ->
        val k = kv.substringBefore('=')
        val v = runCatching { URLDecoder.decode(kv.substringAfter('=', ""), "UTF-8") }.getOrDefault("")
        when (k.lowercase()) {
            "pid", "s", "serial" -> out["serial"] = v
            "n", "phone", "num" -> out["phone"] = v
            "m", "message", "msg" -> out["message"] = v
        }
    }
    return out
}
