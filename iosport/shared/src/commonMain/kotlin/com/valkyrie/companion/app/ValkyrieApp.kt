package com.valkyrie.companion.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.crypto.KeeLoq
import com.valkyrie.companion.crypto.Totp
import com.valkyrie.companion.ui.Eyebrow
import com.valkyrie.companion.ui.GradientBar
import com.valkyrie.companion.ui.GradientText
import com.valkyrie.companion.ui.GraticuleScreen
import com.valkyrie.companion.ui.InstrumentBackdrop
import com.valkyrie.companion.ui.Pill
import com.valkyrie.companion.ui.ProtocolBadge
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieLogo
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.ValkyrieTheme
import com.valkyrie.companion.ui.VkPrimaryButton
import com.valkyrie.companion.ui.pressable
import com.valkyrie.companion.ui.protoHitag
import com.valkyrie.companion.ui.protoKeeloq

private enum class Screen { HOME, KEELOQ, TOTP }

/** The Valkyrie iOS app root. Rendered by both the iOS and Android entry points. */
@Composable
fun ValkyrieApp() {
    var screen by remember { mutableStateOf(Screen.HOME) }
    ValkyrieTheme {
        Box(Modifier.fillMaxSize()) {
            InstrumentBackdrop(Modifier.fillMaxSize())
            when (screen) {
                Screen.HOME -> HomeScreen(onOpen = { screen = it })
                Screen.KEELOQ -> KeeLoqScreen(onBack = { screen = Screen.HOME })
                Screen.TOTP -> TotpScreen(onBack = { screen = Screen.HOME })
            }
        }
    }
}

@Composable
private fun ScreenScaffold(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

@Composable
private fun HomeScreen(onOpen: (Screen) -> Unit) {
    ScreenScaffold {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ValkyrieLogo(46.dp)
            Column {
                GradientText("VALKYRIE", fontSize = 26, weight = FontWeight.Bold, letterSpacing = 1.5)
                Spacer(Modifier.height(2.dp))
                Eyebrow("iOS FIELD BUILD · OFFLINE TOOLS")
            }
        }

        Spacer(Modifier.height(2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("LIVE", Valkyrie.live, Valkyrie.liveDim, dot = true)
            Pill("NO HARDWARE NEEDED", Valkyrie.info, Color(0x1E5AA9FF))
        }

        Eyebrow("WORKING TOOLS")
        ToolTile(
            title = "KeeLoq Calculator",
            subtitle = "Encrypt / decrypt the 32-bit hopping code · decode counter, discrimination & button",
            accent = Valkyrie.amber,
            badge = { ProtocolBadge(protoKeeloq) },
            onClick = { onOpen(Screen.KEELOQ) },
        )
        ToolTile(
            title = "TOTP Authenticator",
            subtitle = "RFC 6238 time-based codes from a Base32 secret · live, no network",
            accent = Valkyrie.info,
            badge = { Pill("2FA", Valkyrie.info, Color(0x1E5AA9FF)) },
            onClick = { onOpen(Screen.TOTP) },
        )

        Spacer(Modifier.height(4.dp))
        ValkyrieCard(border = Valkyrie.line2) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Eyebrow("PORTING FROM THE ANDROID BUILD", Valkyrie.faint)
                Text(
                    "Flipper-over-BLE, RF capture & replay, the arke / KeeLoq / Hitag2 decoder engine, and NFC " +
                        "are being migrated to iOS session by session. The Android build runs them today.",
                    color = Valkyrie.muted, fontSize = 12.sp, lineHeight = 17.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ProtocolBadge(protoHitag)
                    Pill("BLE", Valkyrie.faint, Valkyrie.surface2)
                    Pill("SUB-GHZ", Valkyrie.faint, Valkyrie.surface2)
                    Pill("NFC", Valkyrie.faint, Valkyrie.surface2)
                }
            }
        }

        Text(
            "Kotlin Multiplatform · Compose 1.13 · one codebase shared with Android",
            color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.sp, letterSpacing = 0.5.sp,
        )
    }
}

@Composable
private fun ToolTile(
    title: String,
    subtitle: String,
    accent: Color,
    badge: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    ValkyrieCard(modifier = Modifier.pressable { onClick() }, accent = accent, glow = true) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(accent.copy(alpha = 0.16f))
                    .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) { GradientText("›", fontSize = 20) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, color = Valkyrie.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = Valkyrie.muted, fontSize = 11.sp, lineHeight = 15.sp)
            }
            badge()
        }
    }
}

@Composable
private fun BackBar(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.clip(RoundedCornerShape(999.dp)).background(Valkyrie.surface2)
                .border(1.dp, Valkyrie.line2, RoundedCornerShape(999.dp))
                .pressable { onBack() }.padding(horizontal = 12.dp, vertical = 7.dp),
        ) { Text("‹ BACK", color = Valkyrie.amber, fontFamily = ValkyrieMono, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
        GradientText(title, fontSize = 20, letterSpacing = 1.0)
    }
}

/* ----------------------------- KeeLoq ----------------------------- */

private fun parseHex(input: String): Long? {
    val c = input.trim().removePrefix("0x").removePrefix("0X").replace(" ", "")
    if (c.isEmpty() || c.length > 16) return null
    var v = 0L
    for (ch in c) {
        val d = when (ch) {
            in '0'..'9' -> ch - '0'
            in 'a'..'f' -> ch - 'a' + 10
            in 'A'..'F' -> ch - 'A' + 10
            else -> return null
        }
        v = (v shl 4) or d.toLong()
    }
    return v
}

private fun hex32(v: Long): String = (v and 0xFFFFFFFFL).toString(16).uppercase().padStart(8, '0')

@Composable
private fun KeeLoqScreen(onBack: () -> Unit) {
    var key by remember { mutableStateOf("0123456789ABCDEF") }
    var value by remember { mutableStateOf("12345678") }
    var decrypt by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Long?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    ScreenScaffold {
        BackBar("KEELOQ", onBack)
        Eyebrow("32-BIT BLOCK · 64-BIT KEY · 528-ROUND NLFSR")

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ModePill("ENCRYPT", !decrypt) { decrypt = false; result = null }
            ModePill("DECRYPT", decrypt) { decrypt = true; result = null }
        }

        HexField("KEY (HEX, UP TO 64-BIT)", key) { key = it.take(16); result = null }
        HexField(if (decrypt) "CIPHERTEXT (HEX, 32-BIT)" else "PLAINTEXT (HEX, 32-BIT)", value) { value = it.take(8); result = null }

        VkPrimaryButton(if (decrypt) "DECRYPT" else "ENCRYPT") {
            val k = parseHex(key)
            val d = parseHex(value)
            when {
                k == null -> { error = "Key must be valid hex (≤ 16 digits)"; result = null }
                d == null -> { error = "Value must be valid hex (≤ 8 digits)"; result = null }
                else -> { error = null; result = if (decrypt) KeeLoq.decrypt(d, k) else KeeLoq.encrypt(d, k) }
            }
        }

        error?.let { Text(it, color = Valkyrie.crit, fontSize = 12.sp) }

        result?.let { r ->
            ValkyrieCard(accent = Valkyrie.amber, glow = true) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Eyebrow(if (decrypt) "DECRYPTED PLAINTEXT" else "CIPHERTEXT", Valkyrie.amber)
                    GraticuleScreen(Modifier.fillMaxWidth().height(58.dp)) {
                        Text(
                            "0x" + hex32(r),
                            color = Valkyrie.phos, fontFamily = ValkyrieMono, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp, modifier = Modifier.align(Alignment.Center),
                        )
                    }
                    if (decrypt) {
                        val hop = KeeLoq.decodeHop(r)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Readout("COUNTER", "0x" + hop.counter.toString(16).uppercase())
                            Readout("DISC", "0x" + hop.discrimination.toString(16).uppercase())
                            Readout("BUTTON", "0x" + hop.button.toString(16).uppercase())
                        }
                    }
                }
            }
        }

        ValkyrieCard(border = Valkyrie.line2) {
            Text(
                "Rolling fobs encrypt the hop under a device key derived from the serial via a manufacturer scheme. " +
                    "This calculator runs the core cipher; manufacturer-key derivation lives in the decoder engine (porting).",
                color = Valkyrie.faint, fontSize = 11.sp, lineHeight = 16.sp,
            )
        }
    }
}

@Composable
private fun Readout(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Eyebrow(label, Valkyrie.faint)
        Text(value, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

/* ----------------------------- TOTP ----------------------------- */

@Composable
private fun TotpScreen(onBack: () -> Unit) {
    var secret by remember { mutableStateOf("") }
    var digits by remember { mutableStateOf(6) }
    var now by remember { mutableStateOf(epochSeconds()) }
    LaunchedEffect(Unit) {
        while (true) {
            withFrameMillis { }       // yields a frame; setting `now` to the same second is a no-op, so
            now = epochSeconds()      // recomposition only happens when the second actually ticks over
        }
    }

    ScreenScaffold {
        BackBar("TOTP", onBack)
        Eyebrow("RFC 6238 · HMAC-SHA1 · 30-SECOND STEP")

        HexField("BASE32 SECRET", secret, mono = false) { secret = it }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ModePill("6 DIGITS", digits == 6) { digits = 6 }
            ModePill("8 DIGITS", digits == 8) { digits = 8 }
        }

        val keyBytes = remember(secret) { Totp.base32Decode(secret) }
        val remaining = Totp.secondsRemaining(now)
        ValkyrieCard(accent = Valkyrie.info, glow = true) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Eyebrow("CURRENT CODE", Valkyrie.info)
                GraticuleScreen(Modifier.fillMaxWidth().height(70.dp)) {
                    val code = if (keyBytes.isEmpty()) "— — —" else spaced(Totp.codeAt(keyBytes, now, digits = digits))
                    Text(
                        code,
                        color = if (keyBytes.isEmpty()) Valkyrie.faint else Valkyrie.phos,
                        fontFamily = ValkyrieMono, fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                GradientBar(remaining / 30f)
                Text(
                    if (keyBytes.isEmpty()) "Enter a Base32 secret (e.g. an authenticator setup key)."
                    else "Refreshes in ${remaining}s",
                    color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp,
                )
            }
        }
    }
}

private fun spaced(code: String): String =
    if (code.length == 6) code.substring(0, 3) + " " + code.substring(3) else code

/* ----------------------------- shared small bits ----------------------------- */

@Composable
private fun ModePill(label: String, active: Boolean, onClick: () -> Unit) {
    val fg = if (active) Valkyrie.amberInk else Valkyrie.muted
    Box(
        Modifier.clip(RoundedCornerShape(999.dp))
            .background(if (active) Valkyrie.amber else Valkyrie.surface2)
            .border(1.dp, if (active) Valkyrie.amber else Valkyrie.line2, RoundedCornerShape(999.dp))
            .pressable { onClick() }.padding(horizontal = 14.dp, vertical = 8.dp),
    ) { Text(label, color = fg, fontFamily = ValkyrieMono, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp) }
}

@Composable
private fun HexField(label: String, value: String, mono: Boolean = true, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, fontFamily = ValkyrieMono, fontSize = 10.sp, letterSpacing = 1.2.sp) },
        singleLine = true,
        textStyle = TextStyle(
            fontFamily = if (mono) ValkyrieMono else androidx.compose.ui.text.font.FontFamily.Default,
            color = Valkyrie.fg, fontSize = 15.sp, letterSpacing = if (mono) 1.5.sp else 0.sp,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}
