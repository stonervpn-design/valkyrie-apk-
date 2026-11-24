package com.valkyrie.companion

import android.app.Activity
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.NfcV
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
 * ISO-15693 (NFC-V) reader/writer — dumps every block of a vicinity tag and can write one block.
 * Covers ski-pass / inventory / some access tags. Phone-only, read + single-block write.
 */
@Composable
fun NfcVScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    val adapter = remember { NfcAdapter.getDefaultAdapter(ctx) }

    var lines by remember { mutableStateOf<List<String>>(emptyList()) }
    var wBlock by remember { mutableStateOf("") }
    var wData by remember { mutableStateOf("") }    // hex, 4 or 8 bytes
    var armWrite by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(if (adapter == null) "No NFC on this phone." else "Hold an ISO-15693 tag to the phone…") }

    DisposableEffect(adapter, activity, armWrite, wBlock, wData) {
        if (adapter != null && activity != null) {
            val cb = NfcAdapter.ReaderCallback { tag ->
                if (armWrite) {
                    status = writeBlock(tag, wBlock.toIntOrNull() ?: -1, wData)
                    armWrite = false
                } else {
                    val r = runCatching { dumpNfcV(tag) }.getOrNull()
                    if (r.isNullOrEmpty()) status = "Not an ISO-15693 tag (or moved too soon)." else { lines = r; status = "Read OK — tap another." }
                }
            }
            runCatching { adapter.enableReaderMode(activity, cb, NfcAdapter.FLAG_READER_NFC_V or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK, null) }
        }
        onDispose { if (adapter != null && activity != null) runCatching { adapter.disableReaderMode(activity) } }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("NFC-V Reader", "ISO 15693 · READ + WRITE", onClose) { if (lines.isNotEmpty()) Pill("read", Valkyrie.live, Valkyrie.liveDim, dot = true) }
        ValkyrieCard(border = Valkyrie.amber.copy(alpha = 0.5f)) { Text(status, color = Valkyrie.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        if (lines.isNotEmpty()) ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { lines.forEach { Text(it, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 10.5.sp) } }
        }
        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Write a block", color = Valkyrie.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(wBlock, { wBlock = it }, Modifier.fillMaxWidth(), label = { Text("block # (0–n)", fontSize = 11.sp) }, singleLine = true)
                OutlinedTextField(wData, { wData = it }, Modifier.fillMaxWidth(), label = { Text("data hex (4 or 8 bytes, e.g. DEADBEEF)", fontSize = 11.sp) }, singleLine = true)
                SecButton(if (armWrite) "Tap the tag now…" else "Arm write → then tap tag", Modifier.fillMaxWidth(), accent = armWrite) {
                    armWrite = !armWrite; status = if (armWrite) "WRITE armed — tap the tag." else "Write cancelled."
                }
            }
        }
        if (adapter != null && !adapter.isEnabled) Text("NFC is off — enable it in system settings.", color = Valkyrie.warn, fontSize = 11.sp)
    }
}

private fun dumpNfcV(tag: Tag): List<String>? {
    val v = NfcV.get(tag) ?: return null
    v.connect()
    return try {
        val lines = ArrayList<String>()
        lines.add("UID: " + tag.id.reversedArray().joinToString("") { "%02X".format(it) })
        lines.add("DSFID 0x%02X · AFI via Get System Info".format(v.dsfId.toInt() and 0xFF))
        for (blk in 0 until 64) {
            // Read Single Block: flags 0x02 (high data rate), cmd 0x20, block number
            val r = runCatching { v.transceive(byteArrayOf(0x02, 0x20, blk.toByte())) }.getOrNull() ?: break
            if (r.isEmpty() || (r[0].toInt() and 0xFF) != 0x00) break   // flags byte non-zero = error
            val data = r.copyOfRange(1, r.size)
            lines.add("blk %02d: %s".format(blk, data.joinToString("") { "%02X".format(it) }))
        }
        lines
    } catch (_: Throwable) { listOf("UID: " + tag.id.reversedArray().joinToString("") { "%02X".format(it) }) } finally { runCatching { v.close() } }
}

private fun writeBlock(tag: Tag, block: Int, hexData: String): String {
    if (block < 0) return "Enter a valid block number."
    val clean = hexData.replace(" ", "")
    if (clean.length % 2 != 0 || clean.isEmpty()) return "Data must be hex bytes."
    val bytes = ByteArray(clean.length / 2) { ((Character.digit(clean[it * 2], 16) shl 4) + Character.digit(clean[it * 2 + 1], 16)).toByte() }
    val v = NfcV.get(tag) ?: return "Not an ISO-15693 tag."
    v.connect()
    return try {
        // Write Single Block: flags 0x02, cmd 0x21, block, data
        val r = v.transceive(byteArrayOf(0x02, 0x21, block.toByte()) + bytes)
        if (r.isNotEmpty() && (r[0].toInt() and 0xFF) == 0x00) "✓ Wrote block $block" else "Write rejected (locked / wrong length?)"
    } catch (e: Throwable) { "Write failed: ${e.message}" } finally { runCatching { v.close() } }
}
