package com.valkyrie.companion

import android.app.Activity
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.NfcF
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
 * FeliCa reader (NFC-F) — reads the IDm/PMm and system code, and for Suica/transit stock reads the
 * history service (0x090F) without encryption: current balance + recent entries. Read-only.
 */
@Composable
fun FelicaScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    val adapter = remember { NfcAdapter.getDefaultAdapter(ctx) }
    var lines by remember { mutableStateOf<List<String>>(emptyList()) }
    var status by remember { mutableStateOf(if (adapter == null) "No NFC on this phone." else "Hold a FeliCa / Suica card to the phone…") }

    DisposableEffect(adapter, activity) {
        if (adapter != null && activity != null) {
            val cb = NfcAdapter.ReaderCallback { tag ->
                val r = runCatching { readFelica(tag) }.getOrNull()
                if (r.isNullOrEmpty()) status = "Not a FeliCa card (or moved too soon)." else { lines = r; status = "Read OK — tap another." }
            }
            runCatching { adapter.enableReaderMode(activity, cb, NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK, null) }
        }
        onDispose { if (adapter != null && activity != null) runCatching { adapter.disableReaderMode(activity) } }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("FeliCa Reader", "NFC-F · SUICA / TRANSIT", onClose) { if (lines.isNotEmpty()) Pill("read", Valkyrie.live, Valkyrie.liveDim, dot = true) }
        ValkyrieCard(border = Valkyrie.amber.copy(alpha = 0.5f)) { Text(status, color = Valkyrie.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        if (lines.isNotEmpty()) ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) { lines.forEach { Text(it, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 11.sp, lineHeight = 15.sp) } }
        }
        if (adapter != null && !adapter.isEnabled) Text("NFC is off — enable it in system settings.", color = Valkyrie.warn, fontSize = 11.sp)
    }
}

private fun readFelica(tag: Tag): List<String>? {
    val f = NfcF.get(tag) ?: return null
    f.connect()
    return try {
        val lines = ArrayList<String>()
        val idm = tag.id
        lines.add("IDm: " + idm.joinToString("") { "%02X".format(it) })
        f.manufacturer?.let { lines.add("PMm: " + it.joinToString("") { b -> "%02X".format(b) }) }
        f.systemCode?.let { lines.add("System: " + it.joinToString("") { b -> "%02X".format(b) }) }
        // Suica history service 0x090F, read without encryption (cmd 0x06), blocks 0..9
        var balance: Int? = null
        for (blk in 0 until 10) {
            val cmd = byteArrayOf(0x00, 0x06) + idm + byteArrayOf(0x01, 0x0F, 0x09, 0x01, 0x80.toByte(), blk.toByte())
            cmd[0] = cmd.size.toByte()
            val r = runCatching { f.transceive(cmd) }.getOrNull() ?: break
            if (r.size < 13 || r[10].toInt() != 0) break   // status flag non-zero => no such block
            val data = r.copyOfRange(13, minOf(r.size, 29))
            if (blk == 0 && data.size >= 12) balance = (data[11].toInt() and 0xFF shl 8) or (data[10].toInt() and 0xFF)
            lines.add("blk $blk: " + data.joinToString("") { "%02X".format(it) })
        }
        balance?.let { lines.add(1, "Balance: ¥$it") }
        lines
    } catch (_: Throwable) { listOf("IDm: " + tag.id.joinToString("") { "%02X".format(it) }) } finally { runCatching { f.close() } }
}
