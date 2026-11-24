package com.valkyrie.companion

import android.app.Activity
import android.nfc.NfcAdapter
import android.nfc.Tag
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.Pill
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class TapEntry(val time: String, val uid: String, val type: String)

/** NFC monitor — logs every tag the phone sees (UID, chip type, time) this session. */
@Composable
fun NfcLogScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    val adapter = remember { NfcAdapter.getDefaultAdapter(ctx) }
    val log = remember { mutableStateListOf<TapEntry>() }
    var status by remember { mutableStateOf(if (adapter == null) "No NFC on this phone." else "Monitoring — tap any tag/card…") }
    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    DisposableEffect(adapter, activity) {
        if (adapter != null && activity != null) {
            val cb = NfcAdapter.ReaderCallback { tag ->
                val uid = tag.id.joinToString(":") { "%02X".format(it) }
                log.add(0, TapEntry(fmt.format(Date()), uid, chipOf(tag)))
                if (log.size > 100) log.removeAt(log.size - 1)
                status = "${log.size} tap(s) logged."
            }
            val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
                NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
            runCatching { adapter.enableReaderMode(activity, cb, flags, null) }
        }
        onDispose { if (adapter != null && activity != null) runCatching { adapter.disableReaderMode(activity) } }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SecHeader("NFC Monitor", "LOG EVERY TAP", onClose) { Pill("${log.size}", Valkyrie.live, Valkyrie.liveDim, dot = true) }
        ValkyrieCard(border = Valkyrie.amber.copy(alpha = 0.5f)) { Text(status, color = Valkyrie.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        if (log.isNotEmpty()) SecButton("Clear log") { log.clear() }
        log.forEach { e ->
            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("${e.time} · ${e.type}", color = Valkyrie.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(e.uid, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
                }
            }
        }
    }
}

private fun chipOf(tag: Tag): String {
    val t = tag.techList.map { it.substringAfterLast('.').lowercase() }
    return when {
        "mifareclassic" in t -> "MIFARE Classic"
        "mifareultralight" in t -> "Ultralight / NTAG"
        "nfcf" in t -> "FeliCa"
        "nfcv" in t -> "ISO 15693"
        "isodep" in t -> "ISO 14443-4 (DESFire/EMV)"
        "ndef" in t -> "NDEF tag"
        "nfca" in t -> "ISO 14443-A"
        "nfcb" in t -> "ISO 14443-B"
        else -> tag.techList.firstOrNull()?.substringAfterLast('.') ?: "tag"
    }
}
