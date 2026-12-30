package com.valkyrie.companion.ui

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Valkyrie 2.1 brand palette — dark "device-screen" world, amber -> violet gradient.
 *  Ported verbatim from the Android app's design system so iOS renders the identical identity. */
object Valkyrie {
    // Field-instrument chassis — warm, amber-biased neutrals.
    val bg = Color(0xFF09070A)
    val page = Color(0xFF070509)
    val surface = Color(0xFF17120B)
    val surface2 = Color(0xFF201910)
    val line = Color(0xFF2E2719)
    val line2 = Color(0xFF3D3321)

    val fg = Color(0xFFECE4D6)
    val muted = Color(0xFF9C9384)
    val faint = Color(0xFF6E6757)

    val amber = Color(0xFFFF9A3D)
    val amberInk = Color(0xFF1A0F06)
    val pink = Color(0xFFFF6FB0)
    val violet = Color(0xFFB06BFF)

    val live = Color(0xFF4FE08A)
    val warn = Color(0xFFFFB020)
    val crit = Color(0xFFFF5C5C)
    val info = Color(0xFF5AA9FF)

    // recessed-screen + phosphor tokens for the instrument surfaces
    val screen = Color(0xFF080705)
    val phos = Color(0xFFFFD49B)
    val grat = Color(0x12FFB45A)
    val axis = Color(0x22FFB45A)
    val hi = Color(0x10FFE0AA)

    val amberDim = Color(0x24FF9A3D)
    val violetDim = Color(0x26B06BFF)
    val liveDim = Color(0x244FE08A)

    val edgeHi = Color(0x14FFE7C4)
    val edgeLo = Color(0x30000000)

    /** The signature VALKYRIE gradient (amber -> pink -> violet). */
    fun gradient(from: Offset = Offset.Zero, to: Offset = Offset.Infinite) =
        Brush.linearGradient(listOf(Color(0xFFFF9A3D), Color(0xFFFF6FB0), Color(0xFF9D6BFF)), from, to)

    /** Per-category accent palette — colour-codes the tool grid into instrument banks. */
    val accents = listOf(
        Color(0xFFFF9A3D), Color(0xFF5AD1FF), Color(0xFF8E7BFF), Color(0xFF4FE08A), Color(0xFFFF6FB0),
        Color(0xFFFFC65A), Color(0xFF6FD0FF), Color(0xFFB06BFF), Color(0xFFFF7E6B), Color(0xFF55E6C4),
    )

    fun accent(i: Int): Color = accents[((i % accents.size) + accents.size) % accents.size]
}

private val ValkyrieColorScheme = darkColorScheme(
    primary = Valkyrie.amber,
    onPrimary = Valkyrie.amberInk,
    secondary = Valkyrie.violet,
    background = Valkyrie.bg,
    onBackground = Valkyrie.fg,
    surface = Valkyrie.surface,
    onSurface = Valkyrie.fg,
    surfaceVariant = Valkyrie.surface2,
    outline = Valkyrie.line2,
    error = Valkyrie.crit,
)

// Display face: Chakra Petch on Android via bundled resources (ported next); system sans here.
val Display = FontFamily.SansSerif

// Data face: IBM Plex Mono on Android; system monospace here — keeps the hex/RSSI readout look.
val ValkyrieMono = FontFamily.Monospace

val ValkyrieType = Typography(
    headlineMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, letterSpacing = 0.3.sp),
    titleLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, letterSpacing = 0.2.sp),
    titleMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
    bodyMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = ValkyrieMono, fontWeight = FontWeight.Medium, fontSize = 12.sp),
    labelSmall = TextStyle(fontFamily = ValkyrieMono, fontWeight = FontWeight.SemiBold, fontSize = 10.sp, letterSpacing = 1.4.sp),
    labelMedium = TextStyle(fontFamily = ValkyrieMono, fontWeight = FontWeight.Medium, fontSize = 12.sp),
)

@Composable
fun ValkyrieTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = ValkyrieColorScheme, typography = ValkyrieType) {
        CompositionLocalProvider(
            LocalTextStyle provides TextStyle(fontFamily = Display, color = Valkyrie.fg),
            content = content,
        )
    }
}
