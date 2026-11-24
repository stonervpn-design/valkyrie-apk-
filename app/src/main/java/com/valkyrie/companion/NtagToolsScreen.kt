package com.valkyrie.companion

import android.app.Activity
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.MifareUltralight
import android.nfc.tech.NfcA
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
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

/**
 * NTAG / Ultralight info — GET_VERSION → exact model (NTAG213/215/216, Ultralight EV1…), memory
 * size, the NFC read-counter, and whether the tag is password-protected (AUTH0). Read-only, so it
 * can't brick a tag by writing a bad config.
 */
@Composable
fun NtagToolsScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    val adapter = remember { NfcAdapter.getDefaultAdapter(ctx) }
    var lines by remember { mutableStateOf<List<String>>(emptyList()) }
    var status by remember { mutableStateOf(if (adapter == null) "No NFC on this phone." else "Hold an NTAG / Ultralight to the phone…") }

    DisposableEffect(adapter, activity) {
        if (adapter != null && activity != null) {
            val cb = NfcAdapter.ReaderCallback { tag ->
                val r = runCatching { ntagInfo(tag) }.getOrNull()
                if (r.isNullOrEmpty()) status = "Not an NTAG/Ultralight (or moved too soon)." else { lines = r; status = "Read OK — tap another." }
            }
            runCatching { adapter.enableReaderMode(activity, cb, NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK, null) }
        }
        onDispose { if (adapter != null && activity != null) runCatching { adapter.disableReaderMode(activity) } }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("NTAG Tools", "MODEL · MEMORY · PROTECTION", onClose) { if (lines.isNotEmpty()) Pill("read", Valkyrie.live, Valkyrie.liveDim, dot = true) }
        ValkyrieCard(border = Valkyrie.amber.copy(alpha = 0.5f)) { Text(status, color = Valkyrie.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        if (lines.isNotEmpty()) ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                lines.forEach {
                    val head = it.startsWith("Model")
                    Text(it, color = if (head) Valkyrie.info else Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = if (head) 13.sp else 11.sp, fontWeight = if (head) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
        if (adapter != null && !adapter.isEnabled) Text("NFC is off — enable it in system settings.", color = Valkyrie.warn, fontSize = 11.sp)
    }
}

private fun ntagInfo(tag: Tag): List<String>? {
    val a = NfcA.get(tag) ?: return null
    a.connect()
    return try {
        val lines = ArrayList<String>()
        lines.add("UID: " + tag.id.joinToString("") { "%02X".format(it) })
        // GET_VERSION (0x60)
        val ver = runCatching { a.transceive(byteArrayOf(0x60)) }.getOrNull()
        var userPages = 0
        if (ver != null && ver.size >= 8) {
            val prod = ver[2].toInt() and 0xFF
            val storage = ver[6].toInt() and 0xFF
            val model = when {
                prod == 0x04 && storage == 0x0F -> { userPages = 36; "NTAG213 (144 B user)" }
                prod == 0x04 && storage == 0x11 -> { userPages = 126; "NTAG215 (504 B user)" }
                prod == 0x04 && storage == 0x13 -> { userPages = 231; "NTAG216 (888 B user)" }
                prod == 0x03 -> { userPages = 12; "MIFARE Ultralight EV1" }
                else -> "NTAG/Ultralight (prod 0x%02X storage 0x%02X)".format(prod, storage)
            }
            lines.add("Model: $model")
            lines.add("Version: vendor %02X type %02X sub %02X v%d.%d proto %02X".format(ver[1], ver[2], ver[3], ver[4].toInt() and 0xFF, ver[5].toInt() and 0xFF, ver[7]))
        } else {
            lines.add("Model: MIFARE Ultralight (no GET_VERSION)")
        }
        // NFC counter READ_CNT (0x39 0x00) if supported
        runCatching { a.transceive(byteArrayOf(0x39, 0x00)) }.getOrNull()?.let {
            if (it.size >= 3) { val c = (it[2].toInt() and 0xFF shl 16) or (it[1].toInt() and 0xFF shl 8) or (it[0].toInt() and 0xFF); lines.add("Scan counter: $c") }
        }
        // password protection: read the config page's AUTH0 (NTAG213 cfg at 0x29, 215 at 0x83, 216 at 0xE3)
        val cfgPage = when (userPages) { 36 -> 0x29; 126 -> 0x83; 231 -> 0xE3; else -> -1 }
        if (cfgPage > 0) {
            val cfg = runCatching { a.transceive(byteArrayOf(0x30, cfgPage.toByte())) }.getOrNull()
            if (cfg != null && cfg.size >= 4) {
                val auth0 = cfg[3].toInt() and 0xFF
                lines.add(if (auth0 <= userPages + 4) "🔒 Password-protected from page $auth0" else "Unprotected (AUTH0 0x%02X)".format(auth0))
            }
        }
        lines
    } catch (_: Throwable) { listOf("UID: " + tag.id.joinToString("") { "%02X".format(it) }) } finally { runCatching { a.close() } }
}
