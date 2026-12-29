package com.valkyrie.companion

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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Car / access cipher workbench: exercise the native engines (DST40, DST80, AUT64, HID iClass,
 * Jaguar/JLR) directly — one-shot sign/encipher/diversify ops run instantly on the JNI call; the two
 * brute searches (DST40 2^40, JLR 2^32) run off the main thread with live progress and a cancel. All
 * math is the host-KAT'd native code; nothing here touches RF — this is the crypto, not a radio.
 */
@Composable
fun CipherLabScreen(onClose: () -> Unit) {
    val clip = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Car Cipher Lab", "DST40/80 · AUT64 · iCLASS · JLR", onClose)

        if (!CarCipher.available) {
            ValkyrieCard(border = Valkyrie.crit.copy(alpha = 0.5f)) {
                Text("Native cipher engine not loaded (libvalkyriesolver). Reinstall the APK.",
                    color = Valkyrie.crit, fontSize = 12.sp)
            }
            return@Column
        }

        Dst40Section(clip, scope)
        Dst80Section(clip)
        Aut64Section(clip)
        IclassSection(clip)
        JlrSection(clip, scope)

        ValkyrieCard {
            Text("Every engine is a faithful C port of the proven keeloq-crack/onyx reference, verified " +
                "against published test vectors before shipping. DST40 and JLR sweeps use all 6 cores " +
                "(JLR via the 808's hardware AES). Brute timings are real-world unverified until you run " +
                "one on a live capture.", color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.sp)
        }
    }
}

// ---------- shared helpers ----------

private fun hexBytes(s: String, n: Int): ByteArray? {
    val clean = s.filter { !it.isWhitespace() }
    if (clean.length != n * 2 || clean.any { it.digitToIntOrNull(16) == null }) return null
    return ByteArray(n) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
private fun hexLong(s: String, maxBytes: Int): Long? {
    val clean = s.filter { !it.isWhitespace() }
    if (clean.isEmpty() || clean.length > maxBytes * 2 || clean.any { it.digitToIntOrNull(16) == null }) return null
    return clean.toLong(16)
}
private fun ByteArray.hex(): String = joinToString("") { "%02X".format(it) }

@Composable
private fun Field(value: String, label: String, onChange: (String) -> Unit) =
    OutlinedTextField(value, { onChange(it.uppercase()) }, Modifier.fillMaxWidth(),
        label = { Text(label, fontSize = 11.sp) }, singleLine = true)

@Composable
private fun Result(text: String, clip: ClipboardManager, ok: Boolean = true) =
    ValkyrieCard(border = (if (ok) Valkyrie.live else Valkyrie.crit).copy(alpha = 0.4f)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(text, color = if (ok) Valkyrie.fg else Valkyrie.crit, fontFamily = ValkyrieMono,
                fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.fillMaxWidth())
            if (ok) SecButton("Copy") { clip.setText(AnnotatedString(text)) }
        }
    }

@Composable
private fun SectionTitle(name: String, sub: String) = Column {
    Text(name, color = Valkyrie.fg, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    Text(sub, color = Valkyrie.muted, fontSize = 10.5.sp)
}

// ---------- DST40 ----------

@Composable
private fun Dst40Section(clip: ClipboardManager, scope: kotlinx.coroutines.CoroutineScope) {
    var key by remember { mutableStateOf("") }
    var chal by remember { mutableStateOf("") }
    var chal2 by remember { mutableStateOf("") }
    var resp by remember { mutableStateOf("") }
    var resp2 by remember { mutableStateOf("") }
    var out by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableLongStateOf(0L) }

    DisposableEffect(Unit) { onDispose { if (running) CarCipher.carCancel() } }

    ValkyrieCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle("DST40", "TI 40-bit · Speedpass / 1st-gen immobiliser")
            Field(key, "key (40-bit, 10 hex)") { key = it }
            Field(chal, "challenge (40-bit, 10 hex)") { chal = it }
            SecButton("Sign", accent = true) {
                val k = hexLong(key, 5); val c = hexLong(chal, 5)
                out = if (k == null || c == null) "need 10-hex key + challenge" to false
                else "response = %06X".format(CarCipher.dst40Sign(c, k) and 0xFFFFFF) to true
            }
            Text("Crack: two challenge/response pairs → 40-bit key. Full 2^40 is an overnight-scale " +
                "run even on all 6 cores — honest.", color = Valkyrie.faint, fontSize = 10.sp, lineHeight = 13.sp)
            Field(resp, "response 1 (24-bit, 6 hex)") { resp = it }
            Field(chal2, "challenge 2 (10 hex)") { chal2 = it }
            Field(resp2, "response 2 (6 hex)") { resp2 = it }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecButton(if (running) "Cracking…" else "Crack", Modifier.weight(1f)) {
                    if (running) return@SecButton
                    val c1 = hexLong(chal, 5); val r1 = hexLong(resp, 3)
                    val c2 = hexLong(chal2, 5); val r2 = hexLong(resp2, 3)
                    if (c1 == null || r1 == null || c2 == null || r2 == null) {
                        out = "need both chal/resp pairs (10 + 6 hex each)" to false; return@SecButton
                    }
                    running = true; out = null; progress = 0
                    scope.launch {
                        val found = withContext(Dispatchers.Default) {
                            CarCipher.dst40Crack(c1, r1.toInt(), c2, r2.toInt(), true, 0L, 1L shl 40, 6)
                        }
                        running = false
                        out = if (found >= 0) "key = %010X".format(found) to true
                        else "no key found (cancelled or exhausted)" to false
                    }
                    scope.launch {
                        while (isActive && running) { progress = CarCipher.carScanned(); delay(400) }
                    }
                }
                if (running) SecButton("Stop", Modifier.weight(1f)) { CarCipher.carCancel() }
            }
            if (running) Text("tried %,d keys".format(progress), color = Valkyrie.amber,
                fontFamily = ValkyrieMono, fontSize = 11.sp)
        }
    }
    out?.let { Result(it.first, clip, it.second) }
}

// ---------- DST80 ----------

@Composable
private fun Dst80Section(clip: ClipboardManager) {
    var keyl by remember { mutableStateOf("") }
    var keyr by remember { mutableStateOf("") }
    var chal by remember { mutableStateOf("") }
    var out by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    ValkyrieCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle("DST80", "TI 80-bit · Toyota/Lexus · response generator")
            Field(keyl, "key left (40-bit, 10 hex)") { keyl = it }
            Field(keyr, "key right (40-bit, 10 hex)") { keyr = it }
            Field(chal, "challenge (40-bit, 10 hex)") { chal = it }
            SecButton("Response", accent = true) {
                val l = hexLong(keyl, 5); val r = hexLong(keyr, 5); val c = hexLong(chal, 5)
                out = if (l == null || r == null || c == null) "need 10-hex keyL, keyR, challenge" to false
                else "response = %06X".format(CarCipher.dst80Response(l, r, c) and 0xFFFFFF) to true
            }
        }
    }
    out?.let { Result(it.first, clip, it.second) }
}

// ---------- AUT64 ----------

@Composable
private fun Aut64Section(clip: ClipboardManager) {
    var pkey by remember { mutableStateOf("") }
    var block by remember { mutableStateOf("") }
    var out by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    ValkyrieCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle("AUT64", "64-bit Feistel · VAG/Mazda immobiliser")
            Field(pkey, "packed key (16 bytes, 32 hex)") { pkey = it }
            Field(block, "block (8 bytes, 16 hex)") { block = it }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecButton("Encrypt", Modifier.weight(1f), accent = true) {
                    val k = hexBytes(pkey, 16); val b = hexBytes(block, 8)
                    out = if (k == null || b == null) "need 32-hex key + 16-hex block" to false
                    else CarCipher.aut64Encrypt(k, b)?.let { "cipher = ${it.hex()}" to true }
                        ?: ("invalid key (not a permutation)" to false)
                }
                SecButton("Decrypt", Modifier.weight(1f)) {
                    val k = hexBytes(pkey, 16); val b = hexBytes(block, 8)
                    out = if (k == null || b == null) "need 32-hex key + 16-hex block" to false
                    else CarCipher.aut64Decrypt(k, b)?.let { "plain = ${it.hex()}" to true }
                        ?: ("invalid key (not a permutation)" to false)
                }
            }
        }
    }
    out?.let { Result(it.first, clip, it.second) }
}

// ---------- iCLASS ----------

@Composable
private fun IclassSection(clip: ClipboardManager) {
    var csn by remember { mutableStateOf("") }
    var master by remember { mutableStateOf("") }
    var divKey by remember { mutableStateOf("") }
    var ccnr by remember { mutableStateOf("") }
    var out by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    ValkyrieCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle("HID iCLASS / Picopass", "DES key diversification + CHECK MAC")
            Field(csn, "CSN / card serial (8 bytes, 16 hex)") { csn = it }
            Field(master, "master / custom key (8 bytes, 16 hex)") { master = it }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecButton("Diversify", Modifier.weight(1f), accent = true) {
                    val c = hexBytes(csn, 8); val m = hexBytes(master, 8)
                    out = if (c == null || m == null) "need 16-hex CSN + key" to false
                    else CarCipher.iclassDiversify(c, m)?.let { divKey = it.hex(); "std divKey = ${it.hex()}" to true }
                        ?: ("diversify failed" to false)
                }
                SecButton("Elite", Modifier.weight(1f)) {
                    val c = hexBytes(csn, 8); val m = hexBytes(master, 8)
                    out = if (c == null || m == null) "need 16-hex CSN + custom key" to false
                    else CarCipher.iclassEliteDiversify(c, m)?.let { divKey = it.hex(); "elite divKey = ${it.hex()}" to true }
                        ?: ("elite diversify failed" to false)
                }
            }
            Field(divKey, "diversified key (8 bytes, 16 hex)") { divKey = it }
            Field(ccnr, "reader chal||nonce (12 bytes, 24 hex)") { ccnr = it }
            SecButton("CHECK MAC") {
                val d = hexBytes(divKey, 8); val n = hexBytes(ccnr, 12)
                out = if (d == null || n == null) "need 16-hex divKey + 24-hex ccNr" to false
                else CarCipher.iclassDoMac(n, d)?.let { "MAC = ${it.hex()}" to true } ?: ("MAC failed" to false)
            }
        }
    }
    out?.let { Result(it.first, clip, it.second) }
}

// ---------- JLR ----------

@Composable
private fun JlrSection(clip: ClipboardManager, scope: kotlinx.coroutines.CoroutineScope) {
    var key by remember { mutableStateOf("") }
    var payload by remember { mutableStateOf("") }
    var payload2 by remember { mutableStateOf("") }
    var folded by remember { mutableStateOf("") }
    var out by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableLongStateOf(0L) }

    DisposableEffect(Unit) { onDispose { if (running) CarCipher.carCancel() } }

    ValkyrieCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle("Jaguar / Land Rover", "Ford V1 JLR · AES-Feistel rolling · HW-AES sweep")
            Field(key, "car key (16 bytes, 32 hex)") { key = it }
            Field(payload, "rolling payload (8 bytes, 16 hex)") { payload = it }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecButton("Decipher", Modifier.weight(1f), accent = true) {
                    val k = hexBytes(key, 16); val p = hexBytes(payload, 8)
                    out = if (k == null || p == null) "need 32-hex key + 16-hex payload" to false
                    else CarCipher.jlrDecipher(k, p)?.let {
                        val btn = it[0].toInt() and 0xFF
                        val cnt = ((it[1].toInt() and 0xFF) shl 16) or ((it[2].toInt() and 0xFF) shl 8) or (it[3].toInt() and 0xFF)
                        val id = it.copyOfRange(4, 8).hex()
                        "btn=%02X cnt=%d id=%s".format(btn, cnt, id) to true
                    } ?: ("decipher failed" to false)
                }
                SecButton("Encipher", Modifier.weight(1f)) {
                    val k = hexBytes(key, 16); val p = hexBytes(payload, 8)
                    out = if (k == null || p == null) "need 32-hex key + 16-hex plaintext" to false
                    else CarCipher.jlrEncipher(k, p)?.let { "payload = ${it.hex()}" to true } ?: ("encipher failed" to false)
                }
            }
            Text("Sweep: recover the car key (2^32, X||~X||~X||X) from captured payload(s). " +
                "folded = frame raw[5..6]. Two payloads pin it uniquely. Minutes on hardware AES.",
                color = Valkyrie.faint, fontSize = 10.sp, lineHeight = 13.sp)
            Field(folded, "folded fob id (2 bytes, 4 hex)") { folded = it }
            Field(payload2, "payload 2 (optional, 16 hex)") { payload2 = it }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecButton(if (running) "Sweeping…" else "Sweep key", Modifier.weight(1f)) {
                    if (running) return@SecButton
                    val p1 = hexBytes(payload, 8); val f = hexLong(folded, 2)
                    if (p1 == null || f == null) { out = "need 16-hex payload + 4-hex folded id" to false; return@SecButton }
                    val p2 = hexBytes(payload2, 8); val has2 = p2 != null
                    running = true; out = null; progress = 0
                    scope.launch {
                        val found = withContext(Dispatchers.Default) {
                            CarCipher.jlrSweep(p1, f.toInt(), p2 ?: ByteArray(8), has2, 0L, 1L shl 32, 6)
                        }
                        running = false
                        out = if (found >= 0) {
                            val x = found.toInt()
                            val xb = byteArrayOf((x ushr 24).toByte(), (x ushr 16).toByte(), (x ushr 8).toByte(), x.toByte())
                            val nb = xb.map { it.toInt().inv().toByte() }.toByteArray()
                            val full = xb + nb + nb + xb
                            "X = %08X\ncar key = %s".format(x, full.hex()) to true
                        } else "no key found (cancelled or exhausted)" to false
                    }
                    scope.launch { while (isActive && running) { progress = CarCipher.carScanned(); delay(400) } }
                }
                if (running) SecButton("Stop", Modifier.weight(1f)) { CarCipher.carCancel() }
            }
            if (running) Text("tried %,d / 4.29B".format(progress), color = Valkyrie.amber,
                fontFamily = ValkyrieMono, fontSize = 11.sp)
        }
    }
    out?.let { Result(it.first, clip, it.second) }
}
