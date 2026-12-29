package com.valkyrie.companion

import androidx.core.content.edit
import android.content.Context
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Offline TOTP (RFC 6238) authenticator — add a base32 secret, get rotating 6-digit 2FA codes. */
@Composable
fun TotpScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { TotpStore(ctx) }
    val clip: ClipboardManager = LocalClipboardManager.current
    var entries by remember { mutableStateOf(store.all()) }
    var label by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var tick by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) { while (true) { tick = System.currentTimeMillis() / 1000; kotlinx.coroutines.delay(1000) } }
    val remaining = (30 - (tick % 30)).toInt()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Authenticator", "TOTP 2FA · OFFLINE", onClose) { Pill("${remaining}s", Valkyrie.amber, Valkyrie.amberDim) }
        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(label, { label = it }, Modifier.fillMaxWidth(), label = { Text("label (e.g. GitHub)", fontSize = 11.sp) }, singleLine = true)
                OutlinedTextField(secret, { secret = it.uppercase().filter { c -> c.isLetterOrDigit() } }, Modifier.fillMaxWidth(), label = { Text("base32 secret", fontSize = 11.sp) }, singleLine = true)
                SecButton("Add account", Modifier.fillMaxWidth(), accent = true) {
                    if (label.isNotBlank() && secret.length >= 8) { store.add(label.trim(), secret.trim()); entries = store.all(); label = ""; secret = "" }
                }
            }
        }
        entries.forEach { (lab, sec) ->
            val code = runCatching { totp(sec, tick / 30) }.getOrDefault("------")
            ValkyrieCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(lab, color = Valkyrie.muted, fontSize = 11.sp)
                        Text(code.chunked(3).joinToString(" "), color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("${remaining}s", color = if (remaining <= 5) Valkyrie.crit else Valkyrie.amber, fontFamily = ValkyrieMono, fontSize = 13.sp)
                    androidx.compose.foundation.layout.Spacer(Modifier.padding(4.dp))
                    SecButton("Copy") { clip.setText(AnnotatedString(code)) }
                    androidx.compose.foundation.layout.Spacer(Modifier.padding(2.dp))
                    SecButton("✕") { store.remove(lab); entries = store.all() }
                }
            }
        }
        ValkyrieCard { Text("Codes are generated on-device from the secret — nothing is sent anywhere. Secrets are stored locally in app prefs; this is a convenience authenticator, not a secure vault.", color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.sp) }
    }
}

/** RFC 6238 TOTP: HMAC-SHA1 over the 30s counter, dynamic-truncated to 6 digits. */
private fun totp(base32: String, counter: Long): String {
    val key = base32Decode(base32)
    val msg = ByteArray(8); var c = counter
    for (i in 7 downTo 0) { msg[i] = (c and 0xFF).toByte(); c = c shr 8 }
    val mac = Mac.getInstance("HmacSHA1"); mac.init(SecretKeySpec(key, "HmacSHA1"))
    val h = mac.doFinal(msg)
    val off = h[h.size - 1].toInt() and 0x0F
    val bin = ((h[off].toInt() and 0x7F) shl 24) or ((h[off + 1].toInt() and 0xFF) shl 16) or ((h[off + 2].toInt() and 0xFF) shl 8) or (h[off + 3].toInt() and 0xFF)
    return "%06d".format(bin % 1_000_000)
}

private fun base32Decode(s: String): ByteArray {
    val alpha = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    val clean = s.trim().trimEnd('=').uppercase()
    var buffer = 0; var bits = 0
    val out = ArrayList<Byte>()
    for (ch in clean) {
        val v = alpha.indexOf(ch); if (v < 0) continue
        buffer = (buffer shl 5) or v; bits += 5
        if (bits >= 8) { bits -= 8; out.add(((buffer shr bits) and 0xFF).toByte()) }
    }
    return out.toByteArray()
}

class TotpStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("totp_accts", Context.MODE_PRIVATE)
    private val KEY = "accts"
    fun all(): List<Pair<String, String>> = prefs.getStringSet(KEY, emptySet())!!.mapNotNull {
        val p = it.split("\u0001"); if (p.size == 2) p[0] to p[1] else null
    }.sortedBy { it.first }
    fun add(label: String, secret: String) {
        val set = HashSet(prefs.getStringSet(KEY, emptySet())!!)
        set.removeAll { it.startsWith("$label\u0001") }
        set.add("$label\u0001$secret"); prefs.edit { putStringSet(KEY, set) }
    }
    fun remove(label: String) {
        val set = HashSet(prefs.getStringSet(KEY, emptySet())!!)
        set.removeAll { it.startsWith("$label\u0001") }; prefs.edit { putStringSet(KEY, set) }
    }
}
