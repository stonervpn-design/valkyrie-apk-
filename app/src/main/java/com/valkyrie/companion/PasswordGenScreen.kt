package com.valkyrie.companion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import kotlin.math.ln

/** Password generator + entropy/strength meter. Uses SecureRandom. */
@Composable
fun PasswordGenScreen(onClose: () -> Unit) {
    val clip: ClipboardManager = LocalClipboardManager.current
    val rng = remember { SecureRandom() }
    var len by remember { mutableIntStateOf(20) }
    var upper by remember { mutableStateOf(true) }
    var lower by remember { mutableStateOf(true) }
    var digits by remember { mutableStateOf(true) }
    var symbols by remember { mutableStateOf(true) }
    var pw by remember { mutableStateOf("") }

    fun pool(): String = buildString {
        if (upper) append("ABCDEFGHIJKLMNOPQRSTUVWXYZ")
        if (lower) append("abcdefghijklmnopqrstuvwxyz")
        if (digits) append("0123456789")
        if (symbols) append("!@#\$%^&*()-_=+[]{};:,.?/")
    }
    fun gen() { val p = pool(); if (p.isEmpty()) { pw = ""; return }; pw = (0 until len).map { p[rng.nextInt(p.length)] }.joinToString("") }

    val poolSize = pool().length
    val bits = if (poolSize > 0) (len * (ln(poolSize.toDouble()) / ln(2.0))).toInt() else 0
    val strength = when { bits >= 100 -> "very strong"; bits >= 70 -> "strong"; bits >= 45 -> "ok"; else -> "weak" }
    val col = when { bits >= 100 -> Valkyrie.live; bits >= 70 -> Valkyrie.live; bits >= 45 -> Valkyrie.amber; else -> Valkyrie.crit }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Password Gen", "SECURE RANDOM · ENTROPY", onClose)
        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Length: $len", color = Valkyrie.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Slider(len.toFloat(), { len = it.toInt() }, valueRange = 6f..64f)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecButton("A-Z", Modifier.weight(1f), accent = upper) { upper = !upper }
                    SecButton("a-z", Modifier.weight(1f), accent = lower) { lower = !lower }
                    SecButton("0-9", Modifier.weight(1f), accent = digits) { digits = !digits }
                    SecButton("!@#", Modifier.weight(1f), accent = symbols) { symbols = !symbols }
                }
                SecButton("Generate", Modifier.fillMaxWidth(), accent = true) { gen() }
            }
        }
        if (pw.isNotEmpty()) ValkyrieCard(border = col.copy(alpha = 0.5f)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(pw, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("~$bits bits entropy · $strength", color = col, fontFamily = ValkyrieMono, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                SecButton("Copy") { clip.setText(AnnotatedString(pw)) }
            }
        }
    }
}
