package com.valkyrie.companion

import android.app.Activity
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.IsoDep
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
import androidx.compose.runtime.mutableStateListOf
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

/** Human meaning for a 4-hex ISO 7816 status word. */
private fun swMeaning(sw: String): String = when {
    sw == "9000" -> "OK"
    sw.startsWith("61") -> "OK, ${sw.takeLast(2).toInt(16)} more bytes"
    sw.startsWith("6C") -> "wrong Le, use ${sw.takeLast(2).toInt(16)}"
    sw == "6A82" -> "file/app not found"
    sw == "6982" -> "security status not satisfied"
    sw == "6700" -> "wrong length"
    sw == "6D00" -> "INS not supported"
    sw == "6E00" -> "CLA not supported"
    sw == "6A86" -> "wrong P1/P2"
    sw == "6983" -> "auth blocked"
    sw == "6300" -> "auth failed"
    else -> "error"
}

private val APDU_PRESETS = listOf(
    "SELECT PPSE" to "00A404000E325041592E5359532E4444463031",
    "SELECT MF" to "00A40000023F00",
    "GET CHALLENGE" to "0084000008",
    "DESFire GetVersion" to "9060000000",
    "DESFire GetAppIDs" to "906A000000",
)

/**
 * Raw ISO-DEP (ISO 14443-4) APDU console — type a hex APDU, tap a smartcard, see the raw response.
 * The power tool for poking any contactless smartcard (EMV, DESFire, JavaCard, passport, SIM-style).
 * Read/interactive; it only sends what you type. Keeps the card field alive so you can send several.
 */
@Composable
fun ApduConsoleScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    val adapter = remember { NfcAdapter.getDefaultAdapter(ctx) }

    var apduHex by remember { mutableStateOf("00A404000E325041592E5359532E4444463031") }
    val transcript = remember { mutableStateListOf<String>() }
    var connected by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(if (adapter == null) "No NFC on this phone." else "Hold a card to the phone and keep it still…") }
    // keep the live IsoDep so multiple APDUs hit the same session
    var iso by remember { mutableStateOf<IsoDep?>(null) }

    DisposableEffect(adapter, activity) {
        if (adapter != null && activity != null) {
            val cb = NfcAdapter.ReaderCallback { tag: Tag ->
                runCatching { iso?.close() }
                val d = IsoDep.get(tag)
                if (d == null) { status = "Not an ISO-DEP card."; connected = false }
                else {
                    runCatching { d.connect(); d.timeout = 4000 }
                    iso = d; connected = true
                    status = "Connected: ${tag.id.joinToString("") { "%02X".format(it) }} · ${d.historicalBytes?.size ?: 0}B hist"
                }
            }
            runCatching { adapter.enableReaderMode(activity, cb, NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK, null) }
        }
        onDispose { runCatching { iso?.close() }; if (adapter != null && activity != null) runCatching { adapter.disableReaderMode(activity) } }
    }

    fun send() {
        val d = iso
        if (d == null || !d.isConnected) { status = "No card connected — hold one to the phone."; return }
        val clean = apduHex.replace(" ", "")
        if (clean.length < 8 || clean.length % 2 != 0) { status = "APDU must be at least CLA INS P1 P2 in hex."; return }
        val bytes = ByteArray(clean.length / 2) { ((Character.digit(clean[it * 2], 16) shl 4) + Character.digit(clean[it * 2 + 1], 16)).toByte() }
        val resp = runCatching { d.transceive(bytes) }.getOrNull()
        if (resp == null) { transcript.add(0, "← (no response / link dropped)"); return }
        val h = resp.joinToString("") { "%02X".format(it) }
        val sw = if (resp.size >= 2) " [SW ${h.takeLast(4)} ${swMeaning(h.takeLast(4))}]" else ""
        transcript.add(0, "← $h$sw")
        transcript.add(0, "→ $clean")
        while (transcript.size > 60) transcript.removeAt(transcript.size - 1)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SecHeader("APDU Console", "RAW ISO-DEP SMARTCARD", onClose) { Pill(if (connected) "card" else "no card", if (connected) Valkyrie.live else Valkyrie.faint, if (connected) Valkyrie.liveDim else Valkyrie.surface2, dot = true) }
        ValkyrieCard(border = Valkyrie.amber.copy(alpha = 0.5f)) { Text(status, color = Valkyrie.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(apduHex, { apduHex = it.uppercase() }, Modifier.fillMaxWidth(), label = { Text("APDU hex (CLA INS P1 P2 …)", fontSize = 11.sp) })
                SecButton("▶ Send APDU", Modifier.fillMaxWidth(), accent = true) { send() }
                Text("Presets", color = Valkyrie.faint, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                APDU_PRESETS.chunked(2).forEach { r ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        r.forEach { (name, hex) -> SecButton(name, Modifier.weight(1f)) { apduHex = hex } }
                        if (r.size == 1) SecButton("", Modifier.weight(1f)) {}
                    }
                }
            }
        }
        if (transcript.isNotEmpty()) ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Transcript", color = Valkyrie.fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                transcript.forEach { Text(it, color = if (it.startsWith("→")) Valkyrie.amber else Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 10.sp, lineHeight = 14.sp) }
            }
        }
        if (adapter != null && !adapter.isEnabled) Text("NFC is off — enable it in system settings.", color = Valkyrie.warn, fontSize = 11.sp)
    }
}
