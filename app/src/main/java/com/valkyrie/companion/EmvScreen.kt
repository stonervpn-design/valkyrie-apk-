package com.valkyrie.companion

import android.app.Activity
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.IsoDep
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
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.Pill
import kotlinx.coroutines.runBlocking

/**
 * EMV contactless reader — tap a bank card and read what it hands any reader over the air: PAN,
 * expiry, app label/scheme, and (where the card exposes it) the on-card transaction log. Reuses the
 * app's proven [EmvCore] flow (PPSE → AID → GPO → READ RECORD → log), feeding it the PHONE's own
 * ISO-DEP instead of the Chameleon — so this is pure phone NFC, no Flipper/Chameleon needed.
 *
 * READ-ONLY and safe: the CVV isn't on the chip, and EMV signs a fresh cryptogram per tap, so this
 * can't pay or be cloned. Read your own cards.
 */
@Composable
fun EmvScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    val adapter = remember { NfcAdapter.getDefaultAdapter(ctx) }
    val clip: ClipboardManager = LocalClipboardManager.current

    var pan by remember { mutableStateOf<String?>(null) }
    var lines by remember { mutableStateOf<List<String>>(emptyList()) }
    var raw by remember { mutableStateOf<List<String>>(emptyList()) }
    var status by remember { mutableStateOf(if (adapter == null) "No NFC on this phone." else "Hold a contactless card to the back of the phone…") }

    DisposableEffect(adapter, activity) {
        if (adapter != null && activity != null) {
            val cb = NfcAdapter.ReaderCallback { tag ->
                status = "Reading card…"
                val card = runCatching { readEmv(tag) }.getOrNull()
                if (card == null || !card.valid) { status = "Not an EMV card, or moved too soon." }
                else {
                    pan = card.panStr.ifBlank { null }
                    lines = EmvCore.describe(card)
                    raw = EmvCore.rawLines(card)
                    status = "Read OK — tap another to re-read."
                }
            }
            val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
            runCatching { adapter.enableReaderMode(activity, cb, flags, null) }
        }
        onDispose { if (adapter != null && activity != null) runCatching { adapter.disableReaderMode(activity) } }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("EMV Reader", "CONTACTLESS BANK CARD · READ-ONLY", onClose) {
            if (lines.isNotEmpty()) Pill("read", Valkyrie.live, Valkyrie.liveDim, dot = true)
        }
        ValkyrieCard(border = Valkyrie.amber.copy(alpha = 0.5f)) { Text(status, color = Valkyrie.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }

        if (lines.isNotEmpty()) {
            ValkyrieCard(border = Valkyrie.info.copy(alpha = 0.6f)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    pan?.let { Text(it, color = Valkyrie.info, fontFamily = ValkyrieMono, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
                    lines.forEach { Text(it, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 11.sp, lineHeight = 15.sp) }
                    SecButton("Copy") { clip.setText(AnnotatedString(lines.joinToString("\n"))) }
                }
            }
            if (raw.isNotEmpty()) ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Raw TLV", color = Valkyrie.fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    raw.take(30).forEach { Text(it, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 9.5.sp) }
                }
            }
        }

        ValkyrieCard {
            Text("Read-only. The CVV isn't on the chip, and EMV signs a fresh cryptogram per tap — so this can't pay or be cloned. It shows what your card broadcasts to any contactless reader. Read your own cards only.",
                color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.5.sp)
        }
        if (adapter != null && !adapter.isEnabled) Text("NFC is off — enable it in system settings.", color = Valkyrie.warn, fontSize = 11.sp)
    }
}

/** Run [EmvCore] over the phone's ISO-DEP (blocking transceive wrapped as the suspend transport). */
private fun readEmv(tag: Tag): EmvCard? {
    val iso = IsoDep.get(tag) ?: return null
    iso.connect(); iso.timeout = 4000
    return try {
        runBlocking { EmvCore.run { cmd -> runCatching { iso.transceive(cmd) }.getOrNull() } }
    } finally { runCatching { iso.close() } }
}
