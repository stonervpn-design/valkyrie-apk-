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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.Pill

/**
 * MIFARE DESFire explorer — reads the card's structure over ISO-DEP (ISO7816-wrapped DESFire native
 * commands): version/UID, the list of applications (AIDs), and the files inside each. Read-only
 * directory info — file CONTENTS need the right key (DESFire is strongly encrypted), which a stock
 * phone can't brute. Great for fingerprinting access cards, transit cards, and what apps a card hosts.
 */
@Composable
fun DesfireScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    val adapter = remember { NfcAdapter.getDefaultAdapter(ctx) }

    var report by remember { mutableStateOf<List<String>>(emptyList()) }
    var status by remember { mutableStateOf(if (adapter == null) "No NFC on this phone." else "Hold a DESFire card to the back of the phone…") }

    DisposableEffect(adapter, activity) {
        if (adapter != null && activity != null) {
            val cb = NfcAdapter.ReaderCallback { tag ->
                status = "Reading structure…"
                val r = runCatching { exploreDesfire(tag) }.getOrNull()
                if (r.isNullOrEmpty()) status = "Not a DESFire card (or moved too soon)." else { report = r; status = "Read OK — tap another." }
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
        SecHeader("DESFire Explorer", "APPS & FILES · READ-ONLY", onClose) {
            if (report.isNotEmpty()) Pill("read", Valkyrie.live, Valkyrie.liveDim, dot = true)
        }
        ValkyrieCard(border = Valkyrie.amber.copy(alpha = 0.5f)) { Text(status, color = Valkyrie.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        if (report.isNotEmpty()) ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                report.forEach {
                    val bold = it.startsWith("App ") || it.startsWith("DESFire")
                    Text(it, color = if (bold) Valkyrie.info else Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = if (bold) 12.sp else 10.5.sp,
                        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal, lineHeight = 15.sp)
                }
            }
        }
        ValkyrieCard {
            Text("Reads the directory only — the applications and files on the card. File contents are encrypted under per-app keys (DESFire EV1/2/3 AES/3DES), which a phone can't recover; that's Proxmark territory.",
                color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.5.sp)
        }
        if (adapter != null && !adapter.isEnabled) Text("NFC is off — enable it in system settings.", color = Valkyrie.warn, fontSize = 11.sp)
    }
}

private fun hx(b: ByteArray, n: Int = b.size): String = (0 until n).joinToString("") { "%02X".format(b[it].toInt() and 0xFF) }

/** One ISO7816-wrapped DESFire exchange: 90 <cmd> 00 00 <Lc> <data> 00; auto-follows 91AF frames. */
private fun desfire(iso: IsoDep, cmd: Int, data: ByteArray = ByteArray(0)): ByteArray? {
    val out = ArrayList<Byte>()
    var apdu = byteArrayOf(0x90.toByte(), cmd.toByte(), 0x00, 0x00, data.size.toByte()) + data + byteArrayOf(0x00)
    var guard = 0
    while (guard++ < 12) {
        val r = runCatching { iso.transceive(apdu) }.getOrNull() ?: return null
        if (r.size < 2) return null
        val sw1 = r[r.size - 2].toInt() and 0xFF; val sw2 = r[r.size - 1].toInt() and 0xFF
        for (i in 0 until r.size - 2) out.add(r[i])
        if (sw1 == 0x91 && sw2 == 0x00) return out.toByteArray()        // done
        if (sw1 == 0x91 && sw2 == 0xAF) { apdu = byteArrayOf(0x90.toByte(), 0xAF.toByte(), 0x00, 0x00, 0x00); continue } // more
        return if (out.isEmpty()) null else out.toByteArray()          // other status
    }
    return out.toByteArray()
}

private fun exploreDesfire(tag: Tag): List<String>? {
    val iso = IsoDep.get(tag) ?: return null
    iso.connect(); iso.timeout = 3000
    return try {
        val lines = ArrayList<String>()
        // GetVersion (0x60) -> HW frame, SW frame, UID/production frame (concatenated by the follower)
        val ver = desfire(iso, 0x60) ?: return null
        if (ver.size >= 14) {
            val hwType = ver[1].toInt() and 0xFF
            val hwMajor = ver[3].toInt() and 0xFF
            val storageByte = ver[5].toInt() and 0xFF
            val sizeKb = (1 shl (storageByte / 2)) / 1024 * if (storageByte % 2 == 1) 1 else 1
            lines.add("DESFire — HW type 0x%02X · v%d · ~%d bytes storage".format(hwType, hwMajor, 1 shl (storageByte / 2)))
        }
        // UID sits in the 3rd GetVersion frame; with the follower concatenation it's near the tail
        if (ver.size >= 21) lines.add("UID: " + hx(ver.copyOfRange(14, 21)))
        // GetFreeMemory (0x6E)
        desfire(iso, 0x6E)?.let { if (it.size >= 3) lines.add("Free memory: " + (((it[2].toInt() and 0xFF) shl 16) or ((it[1].toInt() and 0xFF) shl 8) or (it[0].toInt() and 0xFF)) + " B") }
        // GetApplicationIDs (0x6A) -> 3 bytes per AID
        val aids = desfire(iso, 0x6A)
        if (aids == null || aids.isEmpty()) { lines.add("Applications: none / locked"); return lines }
        val n = aids.size / 3
        lines.add("Applications: $n")
        for (a in 0 until n) {
            val aid = byteArrayOf(aids[a * 3], aids[a * 3 + 1], aids[a * 3 + 2])
            lines.add("App ${hx(aid)}")
            if (desfire(iso, 0x5A, aid) != null) {
                val files = desfire(iso, 0x6F)
                if (files == null || files.isEmpty()) { lines.add("  files: none / auth required"); continue }
                for (fb in files) {
                    val fno = fb.toInt() and 0xFF
                    val st = desfire(iso, 0xF5, byteArrayOf(fb))
                    if (st != null && st.size >= 4) {
                        val type = when (st[0].toInt() and 0xFF) { 0 -> "std-data"; 1 -> "backup-data"; 2 -> "value"; 3 -> "linear-record"; 4 -> "cyclic-record"; else -> "type?" }
                        val size = if (st.size >= 7) ((st[6].toInt() and 0xFF) shl 16) or ((st[5].toInt() and 0xFF) shl 8) or (st[4].toInt() and 0xFF) else 0
                        lines.add("  file $fno: $type" + if (size > 0) " · $size B" else "")
                        // try a free-access read (works when the file's read right is 0xE = free)
                        if ((st[0].toInt() and 0xFF) == 2) {
                            desfire(iso, 0x6C, byteArrayOf(fb))?.let { if (it.size >= 4) lines.add("    value: " + (((it[3].toInt() and 0xFF) shl 24) or ((it[2].toInt() and 0xFF) shl 16) or ((it[1].toInt() and 0xFF) shl 8) or (it[0].toInt() and 0xFF))) }
                        } else {
                            desfire(iso, 0xBD, byteArrayOf(fb, 0, 0, 0, 0, 0, 0))?.let { if (it.isNotEmpty()) lines.add("    data: " + hx(it, minOf(it.size, 24))) }
                        }
                    } else lines.add("  file $fno")
                }
            }
        }
        lines
    } catch (_: Throwable) { null } finally { runCatching { iso.close() } }
}
