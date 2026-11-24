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
import java.security.MessageDigest
import java.util.zip.CRC32

/** Hash + encode/decode toolkit — MD5/SHA/CRC32 and Base64/Hex/URL, offline and instant. */
@Composable
fun HashToolScreen(onClose: () -> Unit) {
    val clip: ClipboardManager = LocalClipboardManager.current
    var input by remember { mutableStateOf("") }
    val results = remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }

    fun digest(algo: String, b: ByteArray) = MessageDigest.getInstance(algo).digest(b).joinToString("") { "%02x".format(it) }

    fun compute() {
        val b = input.toByteArray(Charsets.UTF_8)
        val crc = CRC32().apply { update(b) }.value
        results.value = listOf(
            "MD5" to digest("MD5", b),
            "SHA-1" to digest("SHA-1", b),
            "SHA-256" to digest("SHA-256", b),
            "SHA-512" to digest("SHA-512", b),
            "CRC32" to "%08x".format(crc),
            "Base64" to android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP),
            "Hex" to b.joinToString("") { "%02x".format(it) },
            "URL-encoded" to java.net.URLEncoder.encode(input, "UTF-8"),
            "Length" to "${input.length} chars · ${b.size} bytes",
        )
    }

    fun decode(kind: String) {
        val out = runCatching {
            when (kind) {
                "b64" -> String(android.util.Base64.decode(input.trim(), android.util.Base64.DEFAULT), Charsets.UTF_8)
                "hex" -> {
                    val h = input.trim().replace(" ", "")
                    String(ByteArray(h.length / 2) { ((Character.digit(h[it * 2], 16) shl 4) + Character.digit(h[it * 2 + 1], 16)).toByte() }, Charsets.UTF_8)
                }
                "url" -> java.net.URLDecoder.decode(input, "UTF-8")
                else -> ""
            }
        }.getOrElse { "decode error: ${it.message}" }
        results.value = listOf("${kind.uppercase()} → text" to out)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Hash & Encode", "MD5 · SHA · CRC · BASE64 · HEX", onClose)
        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(input, { input = it }, Modifier.fillMaxWidth(), label = { Text("input text", fontSize = 11.sp) })
                SecButton("Hash & encode all", Modifier.fillMaxWidth(), accent = true) { compute() }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecButton("B64 decode", Modifier.weight(1f)) { decode("b64") }
                    SecButton("Hex decode", Modifier.weight(1f)) { decode("hex") }
                    SecButton("URL decode", Modifier.weight(1f)) { decode("url") }
                }
            }
        }
        results.value.forEach { (k, v) ->
            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(k, color = Valkyrie.info, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Text(v, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.fillMaxWidth())
                    SecButton("Copy") { clip.setText(AnnotatedString(v)) }
                }
            }
        }
    }
}
