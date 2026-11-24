package com.valkyrie.companion

import android.util.Base64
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** AES‑256‑GCM text encrypt/decrypt with a passphrase (PBKDF2). Output = base64(salt|iv|cipher). Offline. */
@Composable
fun AesCryptoScreen(onClose: () -> Unit) {
    val clip: ClipboardManager = LocalClipboardManager.current
    var pass by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var out by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("AES Crypto", "AES-256-GCM · PASSPHRASE", onClose)
        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(pass, { pass = it }, Modifier.fillMaxWidth(), label = { Text("passphrase", fontSize = 11.sp) }, singleLine = true)
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("plaintext (encrypt) or base64 (decrypt)", fontSize = 11.sp) })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecButton("Encrypt", Modifier.weight(1f), accent = true) { err = null; runCatching { out = encrypt(pass, text) }.onFailure { err = it.message } }
                    SecButton("Decrypt", Modifier.weight(1f)) { err = null; runCatching { out = decrypt(pass, text) }.onFailure { err = "decrypt failed (wrong passphrase / data)" } }
                }
            }
        }
        err?.let { ValkyrieCard(border = Valkyrie.crit.copy(alpha = 0.5f)) { Text(it, color = Valkyrie.crit, fontSize = 12.sp) } }
        if (out.isNotBlank()) ValkyrieCard(border = Valkyrie.live.copy(alpha = 0.4f)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(out, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.fillMaxWidth())
                SecButton("Copy") { clip.setText(AnnotatedString(out)) }
            }
        }
        ValkyrieCard { Text("AES-256-GCM, key from PBKDF2-HMAC-SHA256 (120k iters). Output packs salt+IV+ciphertext as base64. Lose the passphrase and it's unrecoverable — that's the point.", color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.sp) }
    }
}

private fun deriveKey(pass: String, salt: ByteArray): SecretKeySpec {
    val spec = PBEKeySpec(pass.toCharArray(), salt, 120_000, 256)
    val k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    return SecretKeySpec(k, "AES")
}

private fun encrypt(pass: String, plain: String): String {
    val rng = SecureRandom()
    val salt = ByteArray(16).also { rng.nextBytes(it) }
    val iv = ByteArray(12).also { rng.nextBytes(it) }
    val c = Cipher.getInstance("AES/GCM/NoPadding")
    c.init(Cipher.ENCRYPT_MODE, deriveKey(pass, salt), GCMParameterSpec(128, iv))
    val ct = c.doFinal(plain.toByteArray(Charsets.UTF_8))
    return Base64.encodeToString(salt + iv + ct, Base64.NO_WRAP)
}

private fun decrypt(pass: String, b64: String): String {
    val all = Base64.decode(b64.trim(), Base64.DEFAULT)
    val salt = all.copyOfRange(0, 16); val iv = all.copyOfRange(16, 28); val ct = all.copyOfRange(28, all.size)
    val c = Cipher.getInstance("AES/GCM/NoPadding")
    c.init(Cipher.DECRYPT_MODE, deriveKey(pass, salt), GCMParameterSpec(128, iv))
    return String(c.doFinal(ct), Charsets.UTF_8)
}
