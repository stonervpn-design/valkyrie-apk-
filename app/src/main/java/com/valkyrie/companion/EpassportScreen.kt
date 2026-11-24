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
 * ePassport reader — reads your OWN passport's MRZ data over NFC using ICAO 9303 Basic Access
 * Control. Type the passport number, date of birth and expiry (YYMMDD) — those derive the access
 * keys, proving you hold the document — then tap the passport to the phone. Read-only.
 */
@Composable
fun EpassportScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    val adapter = remember { NfcAdapter.getDefaultAdapter(ctx) }

    var docNum by remember { mutableStateOf("") }
    var dob by remember { mutableStateOf("") }      // YYMMDD
    var exp by remember { mutableStateOf("") }      // YYMMDD
    var result by remember { mutableStateOf<PassportBac.Result?>(null) }
    var status by remember { mutableStateOf(if (adapter == null) "No NFC on this phone." else "Enter the 3 fields, then tap the passport.") }

    DisposableEffect(adapter, activity, docNum, dob, exp) {
        if (adapter != null && activity != null) {
            val cb = NfcAdapter.ReaderCallback { tag: Tag ->
                if (docNum.isBlank() || dob.length != 6 || exp.length != 6) { status = "Fill passport no + DOB(YYMMDD) + expiry(YYMMDD) first."; return@ReaderCallback }
                val iso = IsoDep.get(tag)
                if (iso == null) { status = "Not a passport chip (ISO-DEP)."; return@ReaderCallback }
                status = "Authenticating (BAC)…"
                runCatching { iso.connect(); iso.timeout = 5000 }
                val r = PassportBac.read(docNum.trim(), dob.trim(), exp.trim()) { cmd -> runCatching { iso.transceive(cmd) }.getOrNull() }
                runCatching { iso.close() }
                result = r
                status = if (r.ok) "Read OK." else (r.error ?: "Failed.")
            }
            runCatching { adapter.enableReaderMode(activity, cb, NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK, null) }
        }
        onDispose { if (adapter != null && activity != null) runCatching { adapter.disableReaderMode(activity) } }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("ePassport Reader", "ICAO 9303 · BAC · READ-ONLY", onClose) {
            if (result?.ok == true) Pill("read", Valkyrie.live, Valkyrie.liveDim, dot = true)
        }
        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(docNum, { docNum = it.uppercase() }, Modifier.fillMaxWidth(), label = { Text("Passport number", fontSize = 11.sp) }, singleLine = true)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(dob, { dob = it.filter { c -> c.isDigit() }.take(6) }, Modifier.weight(1f), label = { Text("DOB YYMMDD", fontSize = 11.sp) }, singleLine = true)
                    OutlinedTextField(exp, { exp = it.filter { c -> c.isDigit() }.take(6) }, Modifier.weight(1f), label = { Text("Expiry YYMMDD", fontSize = 11.sp) }, singleLine = true)
                }
                Text("These three derive the access keys (that's why you must type them — it proves you hold the passport). Then hold the passport flat against the phone's NFC.",
                    color = Valkyrie.faint, fontSize = 10.sp, lineHeight = 13.5.sp)
            }
        }
        ValkyrieCard(border = Valkyrie.amber.copy(alpha = 0.5f)) { Text(status, color = Valkyrie.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }

        result?.takeIf { it.ok }?.let { r ->
            ValkyrieCard(border = Valkyrie.info.copy(alpha = 0.6f)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    r.fields.forEach { (k, v) -> Text("$k: $v", color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 12.sp) }
                    r.mrz?.let { Text("\nMRZ:\n$it", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp, lineHeight = 14.sp) }
                }
            }
        }
        ValkyrieCard { Text("Read-only — passports are digitally signed and can't be altered or forged by reading them. BAC reads DG1 (the printed MRZ data). Reads your own passport.", color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.5.sp) }
        if (adapter != null && !adapter.isEnabled) Text("NFC is off — enable it in system settings.", color = Valkyrie.warn, fontSize = 11.sp)
    }
}
