package com.valkyrie.companion

import android.app.Activity
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.MifareClassic
import android.nfc.tech.MifareUltralight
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

/** Well-known / factory MIFARE Classic keys (public defaults — a dictionary attack, not a crack). */
private val MIFARE_KEYS: List<ByteArray> = listOf(
    "FFFFFFFFFFFF", "000000000000", "A0A1A2A3A4A5", "B0B1B2B3B4B5", "D3F7D3F7D3F7",
    "AABBCCDDEEFF", "4D3A99C351DD", "1A982C7E459A", "000000000001", "A0B0C0D0E0F0",
    "A1B1C1D1E1F1", "714C5C886E97", "587EE5F9350F", "A64598A77478", "5C598C9C58B5",
    "8FD0A4F256E9", "100500000000", "B578F38A5C61", "4B0B20107CCB", "44AB09010845",
).map { h -> ByteArray(6) { ((Character.digit(h[it * 2], 16) shl 4) + Character.digit(h[it * 2 + 1], 16)).toByte() } }

private data class SectorDump(val sector: Int, val keyType: String?, val keyHex: String?, val blocks: List<String>)
private data class CardDump(val kind: String, val uid: String, val size: String, val sectors: List<SectorDump>, val readable: Int, val total: Int)

/**
 * MIFARE reader on the phone — reads MIFARE Classic (and Ultralight/NTAG) with the phone's own NFC,
 * no Flipper / Chameleon. For Classic it runs a DICTIONARY attack over the public factory/common keys
 * and dumps every sector it can authenticate.
 *
 * Honest scope: a stock phone can only try KNOWN keys. Recovering an UNKNOWN key needs the nested /
 * darkside / hardnested attacks, which require a Proxmark or Chameleon (timing/low-level access the
 * Android NFC stack doesn't expose). This tells you a card's type, UID, and everything protected by a
 * default/known key — which is most access cards, hotel keys and transit stock in the wild.
 */
@Composable
fun MifareScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    val adapter = remember { NfcAdapter.getDefaultAdapter(ctx) }
    val clip: ClipboardManager = LocalClipboardManager.current

    var dump by remember { mutableStateOf<CardDump?>(null) }
    var status by remember { mutableStateOf(if (adapter == null) "No NFC on this phone." else "Hold a MIFARE card to the back of the phone…") }
    var armWrite by remember { mutableStateOf(false) }
    var wBlock by remember { mutableStateOf("") }
    var wKey by remember { mutableStateOf("FFFFFFFFFFFF") }
    var wData by remember { mutableStateOf("") }

    DisposableEffect(adapter, activity, armWrite, wBlock, wKey, wData) {
        if (adapter != null && activity != null) {
            val cb = NfcAdapter.ReaderCallback { tag ->
                if (armWrite) {
                    status = writeMifareBlock(tag, wBlock.toIntOrNull() ?: -1, wKey, wData)
                    armWrite = false
                } else {
                    status = "Reading…"
                    val d = runCatching { readCard(tag) }.getOrNull()
                    if (d == null) status = "Couldn't read this tag (not MIFARE, or moved too soon)."
                    else { dump = d; status = "Read ${d.readable}/${d.total} blocks — tap another to re-read." }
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
        SecHeader("MIFARE Reader", "PHONE NFC · DICTIONARY DUMP", onClose) {
            if (dump != null) Pill("read", Valkyrie.live, Valkyrie.liveDim, dot = true)
        }
        ValkyrieCard(border = Valkyrie.amber.copy(alpha = 0.5f)) { Text(status, color = Valkyrie.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }

        dump?.let { d ->
            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(d.kind, color = Valkyrie.fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("UID: ${d.uid}", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp)
                    Text(d.size, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
                    Text("${d.readable}/${d.total} blocks recovered with known keys", color = if (d.readable == d.total) Valkyrie.live else Valkyrie.warn, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
                    SecButton("Copy dump") { clip.setText(AnnotatedString(dumpText(d))) }
                }
            }
            d.sectors.forEach { s ->
                val ok = s.keyType != null
                ValkyrieCard(border = if (ok) Valkyrie.line else Valkyrie.warn.copy(alpha = 0.5f)) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Sector ${s.sector}" + if (ok) " · key ${s.keyType} ${s.keyHex}" else " · locked (no known key)",
                            color = if (ok) Valkyrie.fg else Valkyrie.warn, fontFamily = ValkyrieMono, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        s.blocks.forEach { Text(it, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp) }
                    }
                }
            }
        }

        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Write a block", color = Valkyrie.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(wBlock, { wBlock = it.filter { c -> c.isDigit() } }, Modifier.fillMaxWidth(), label = { Text("block number", fontSize = 11.sp) }, singleLine = true)
                OutlinedTextField(wKey, { wKey = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(12) }, Modifier.fillMaxWidth(), label = { Text("key A (12 hex)", fontSize = 11.sp) }, singleLine = true)
                OutlinedTextField(wData, { wData = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(32) }, Modifier.fillMaxWidth(), label = { Text("data (32 hex = 16 bytes)", fontSize = 11.sp) }, singleLine = true)
                SecButton(if (armWrite) "Tap the card now…" else "Arm write → tap card", Modifier.fillMaxWidth(), accent = armWrite) {
                    armWrite = !armWrite; status = if (armWrite) "WRITE armed — tap the card." else "Write cancelled."
                }
                Text("Don't write sector-trailer blocks (every 4th: 3,7,11…) unless you know the key/access bytes — a bad trailer locks the sector permanently.", color = Valkyrie.faint, fontSize = 9.5.sp, lineHeight = 13.sp)
            }
        }
        ValkyrieCard {
            Text("Phone-only dictionary attack over ${MIFARE_KEYS.size} public/factory keys. A locked sector means its key isn't a default — recovering that needs a Proxmark/Chameleon (nested/darkside), which a stock phone can't do.",
                color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.5.sp)
        }
        if (adapter != null && !adapter.isEnabled) Text("NFC is off — enable it in system settings.", color = Valkyrie.warn, fontSize = 11.sp)
    }
}

private fun hex(b: ByteArray): String = b.joinToString("") { "%02X".format(it) }

private fun writeMifareBlock(tag: android.nfc.Tag, block: Int, keyHex: String, dataHex: String): String {
    if (block < 0) return "Enter a valid block number."
    if (keyHex.length != 12) return "Key must be 12 hex chars."
    if (dataHex.length != 32) return "Data must be 32 hex chars (16 bytes)."
    val key = ByteArray(6) { ((Character.digit(keyHex[it * 2], 16) shl 4) + Character.digit(keyHex[it * 2 + 1], 16)).toByte() }
    val data = ByteArray(16) { ((Character.digit(dataHex[it * 2], 16) shl 4) + Character.digit(dataHex[it * 2 + 1], 16)).toByte() }
    val mc = MifareClassic.get(tag) ?: return "Not a MIFARE Classic card."
    mc.connect()
    return try {
        val sector = mc.blockToSector(block)
        if (!mc.authenticateSectorWithKeyA(sector, key)) return "Auth failed for sector $sector with that key."
        mc.writeBlock(block, data)
        "✓ Wrote block $block"
    } catch (e: Throwable) { "Write failed: ${e.message}" } finally { runCatching { mc.close() } }
}

private fun readCard(tag: Tag): CardDump? {
    val uid = tag.id.joinToString(":") { "%02X".format(it) }
    // ---- MIFARE Classic ----
    MifareClassic.get(tag)?.let { mc ->
        return runCatching {
            mc.connect()
            val typeName = when (mc.type) {
                MifareClassic.TYPE_CLASSIC -> "MIFARE Classic"
                MifareClassic.TYPE_PLUS -> "MIFARE Plus"
                MifareClassic.TYPE_PRO -> "MIFARE Pro"
                else -> "MIFARE (unknown)"
            }
            val sectors = ArrayList<SectorDump>()
            var readable = 0; var total = 0
            for (s in 0 until mc.sectorCount) {
                var keyType: String? = null; var keyHex: String? = null
                for (k in MIFARE_KEYS) {
                    if (runCatching { mc.authenticateSectorWithKeyA(s, k) }.getOrDefault(false)) { keyType = "A"; keyHex = hex(k); break }
                }
                if (keyType == null) for (k in MIFARE_KEYS) {
                    if (runCatching { mc.authenticateSectorWithKeyB(s, k) }.getOrDefault(false)) { keyType = "B"; keyHex = hex(k); break }
                }
                val first = mc.sectorToBlock(s)
                val count = mc.getBlockCountInSector(s)
                total += count
                val blocks = ArrayList<String>()
                for (b in 0 until count) {
                    val data = if (keyType != null) runCatching { mc.readBlock(first + b) }.getOrNull() else null
                    if (data != null) { readable++; blocks.add("blk ${first + b}: ${hex(data)}") }
                    else blocks.add("blk ${first + b}: --")
                }
                sectors.add(SectorDump(s, keyType, keyHex, blocks))
            }
            mc.close()
            CardDump(typeName, uid, "${mc.size} B · ${mc.sectorCount} sectors · ${mc.blockCount} blocks", sectors, readable, total)
        }.getOrNull()
    }
    // ---- MIFARE Ultralight / NTAG ----
    MifareUltralight.get(tag)?.let { mu ->
        return runCatching {
            mu.connect()
            val pages = ArrayList<String>()
            var read = 0; val maxPages = 48
            var p = 0
            while (p < maxPages) {
                val four = runCatching { mu.readPages(p) }.getOrNull() ?: break
                for (i in 0 until 4) { pages.add("page ${p + i}: ${hex(four.copyOfRange(i * 4, i * 4 + 4))}"); read++ }
                p += 4
            }
            mu.close()
            CardDump("MIFARE Ultralight / NTAG", uid, "$read pages read", listOf(SectorDump(0, "open", null, pages)), read, read)
        }.getOrNull()
    }
    return null
}

private fun dumpText(d: CardDump): String = buildString {
    appendLine("${d.kind}  UID ${d.uid}")
    appendLine(d.size)
    d.sectors.forEach { s ->
        appendLine("-- Sector ${s.sector} ${s.keyType?.let { "key $it ${s.keyHex}" } ?: "(locked)"}")
        s.blocks.forEach { appendLine(it) }
    }
}
