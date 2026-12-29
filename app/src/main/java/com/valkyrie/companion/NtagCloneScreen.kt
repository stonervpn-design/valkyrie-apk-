package com.valkyrie.companion

import android.app.Activity
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.MifareUltralight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.mutableIntStateOf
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
 * NTAG / Ultralight cloner — read every page of a source tag, then write the user data onto a blank
 * NTAG of the same (or larger) type. Phone-only. Clones the USER DATA (pages 4 up); the UID (pages
 * 0–2) is factory-locked on genuine tags, so a byte-perfect UID clone needs a "magic"/UID-writable
 * tag (and even then only the Chameleon/Proxmark fully control it). Good for duplicating NDEF/NTAG
 * access tags, amiibo-style NTAG215s, etc.
 */
@Composable
fun NtagCloneScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    val adapter = remember { NfcAdapter.getDefaultAdapter(ctx) }

    var mode by remember { mutableStateOf("read") }   // "read" | "write"
    var dump by remember { mutableStateOf<ByteArray?>(null) }
    var pageCount by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf(if (adapter == null) "No NFC on this phone." else "READ: tap the source tag.") }

    DisposableEffect(mode, dump, adapter, activity) {
        if (adapter != null && activity != null) {
            val cb = NfcAdapter.ReaderCallback { tag ->
                if (mode == "read") {
                    val d = runCatching { readAll(tag) }.getOrNull()
                    if (d == null) status = "Not an Ultralight/NTAG, or moved too soon."
                    else { dump = d; pageCount = d.size / 4; status = "Read $pageCount pages. Switch to WRITE and tap a blank tag." }
                } else {
                    val d = dump
                    if (d == null) status = "Read a source tag first."
                    else status = writeClone(tag, d)
                }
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
        SecHeader("NTAG Cloner", "ULTRALIGHT / NTAG · PHONE", onClose) {
            if (dump != null) Pill("$pageCount pg", Valkyrie.live, Valkyrie.liveDim, dot = true)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecButton("1 · Read source", Modifier.weight(1f), accent = mode == "read") { mode = "read"; status = "READ: tap the source tag." }
            SecButton("2 · Write clone", Modifier.weight(1f), accent = mode == "write", enabled = dump != null) { mode = "write"; status = "WRITE: tap a blank tag." }
        }
        ValkyrieCard(border = Valkyrie.amber.copy(alpha = 0.5f)) { Text(status, color = Valkyrie.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        dump?.let { d ->
            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Source dump ($pageCount pages)", color = Valkyrie.fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    for (p in 0 until minOf(pageCount, 40)) {
                        val off = p * 4
                        Text("pg %02d: %s".format(p, (0 until 4).joinToString("") { "%02X".format(d[off + it]) }), color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp)
                    }
                }
            }
        }
        ValkyrieCard { Text("Clones user data (pages 4+). UID (pages 0–2) is factory-locked on real tags — a UID clone needs a magic/UID-writable tag. Target must be the same size or larger.", color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.5.sp) }
        if (adapter != null && !adapter.isEnabled) Text("NFC is off — enable it in system settings.", color = Valkyrie.warn, fontSize = 11.sp)
    }
}

private fun readAll(tag: Tag): ByteArray? {
    val mu = MifareUltralight.get(tag) ?: return null
    mu.connect()
    return try {
        val out = ArrayList<Byte>()
        var p = 0
        while (p < 231) {
            val four = runCatching { mu.readPages(p) }.getOrNull() ?: break
            // readPages returns 16 bytes (4 pages); keep 4 pages, advance 4
            for (b in four.copyOf(16)) out.add(b)
            p += 4
        }
        if (out.isEmpty()) null else out.toByteArray()
    } finally { runCatching { mu.close() } }
}

private fun writeClone(tag: Tag, dump: ByteArray): String {
    val mu = MifareUltralight.get(tag) ?: return "Target isn't Ultralight/NTAG."
    mu.connect()
    return try {
        val pages = dump.size / 4
        var written = 0
        // write user pages 4 .. pages-6 (leave UID/lock pages 0-3 and the config pages at the tail)
        for (p in 4 until maxOf(4, pages - 5)) {
            val off = p * 4
            val page = dump.copyOfRange(off, off + 4)
            if (runCatching { mu.writePage(p, page) }.isSuccess) written++ else break
        }
        "✓ Wrote $written user pages to ${tag.id.joinToString("") { "%02X".format(it) }}"
    } catch (e: Throwable) { "Write failed: ${e.message}" } finally { runCatching { mu.close() } }
}
