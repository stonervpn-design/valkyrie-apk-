package com.valkyrie.companion.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.composed
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.R

/** The living instrument field every screen sits on: a deep glass void lit by a cool power-glow at
 *  the top, washed with a faint measurement graticule, and darkened at the edges by a vignette.
 *  This is the single biggest break from "flat tinted-black" — it makes panels read as lit hardware. */
@Composable
fun InstrumentBackdrop(modifier: Modifier = Modifier) {
    Box(
        modifier.background(Valkyrie.page).drawBehind {
            val w = size.width; val h = size.height
            // top power-glow — amber core bleeding to violet, as if the chassis is energised
            drawRect(
                Brush.radialGradient(
                    listOf(Valkyrie.amber.copy(alpha = 0.10f), Valkyrie.violet.copy(alpha = 0.05f), Color.Transparent),
                    center = Offset(w * 0.5f, h * -0.02f), radius = w * 0.95f,
                )
            )
            // faint graticule wash — large cells, barely-there, reads as an instrument screen
            val cell = 46.dp.toPx()
            var gx = cell; while (gx < w) { drawLine(Color(0x07FFB45A), Offset(gx, 0f), Offset(gx, h), 1f); gx += cell }
            var gy = cell; while (gy < h) { drawLine(Color(0x07FFB45A), Offset(0f, gy), Offset(w, gy), 1f); gy += cell }
            // edge vignette — pulls focus to the centre column
            drawRect(
                Brush.radialGradient(
                    listOf(Color.Transparent, Color.Transparent, Color(0x55000000)),
                    center = Offset(w * 0.5f, h * 0.42f), radius = w * 1.15f,
                )
            )
        }
    )
}

/** Tactile press: a subtle scale-down + haptic tick on touch, no Material ripple. Makes a tap feel
 *  like pressing a physical key — one of the cheapest signals that this is a real product, not a demo. */
fun Modifier.pressable(enabled: Boolean = true, haptics: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.968f else 1f, spring(stiffness = 650f), label = "press")
    val haptic = LocalHapticFeedback.current
    this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = interaction, indication = null, enabled = enabled) {
            if (haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }
}

@Composable
fun ValkyrieLogo(size: Dp, modifier: Modifier = Modifier, glow: Boolean = true) {
    val t = rememberInfiniteTransition(label = "valkyrieglow")
    val a by t.animateFloat(
        initialValue = 0.4f, targetValue = 0.85f,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Reverse),
        label = "glow",
    )
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        if (glow) Box(
            Modifier.matchParentSize().graphicsLayer { alpha = a }.background(
                Brush.radialGradient(
                    listOf(Valkyrie.amber.copy(alpha = 0.38f), Valkyrie.violet.copy(alpha = 0.28f), Color.Transparent)
                )
            )
        )
        Image(
            painter = painterResource(R.drawable.valkyrie_valkyrie),
            contentDescription = "Valkyrie",
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
fun GradientText(text: String, fontSize: Int = 18, weight: FontWeight = FontWeight.Bold, letterSpacing: Double = 0.5) {
    Text(
        text = text,
        style = TextStyle(
            brush = Valkyrie.gradient(),
            fontSize = fontSize.sp,
            fontWeight = weight,
            letterSpacing = letterSpacing.sp,
        ),
    )
}

@Composable
fun Eyebrow(text: String, color: Color = Valkyrie.faint) {
    Text(text.uppercase(), color = color, fontFamily = ValkyrieMono, fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold, letterSpacing = 1.6.sp)
}

@Composable
fun ValkyrieCard(
    modifier: Modifier = Modifier,
    border: Color = Valkyrie.line,
    bg: Color = Valkyrie.surface,
    accent: Color? = null,
    glow: Boolean = false,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    // chassis treatment: a soft top-light gradient on the default surface; solid when a caller tints it
    val brush = if (bg == Valkyrie.surface) Brush.verticalGradient(listOf(Valkyrie.surface2, Valkyrie.surface)) else SolidColor(bg)
    val rim = accent?.copy(alpha = 0.5f) ?: border
    Box(
        modifier
            .then(if (glow && accent != null) Modifier.drawBehind {
                // soft ambient pool beneath an active/hero card
                drawRoundRect(
                    Brush.radialGradient(
                        listOf(accent.copy(alpha = 0.16f), Color.Transparent),
                        center = Offset(size.width / 2f, size.height * 0.1f),
                        radius = size.width * 0.9f,
                    ),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(16.dp.toPx()),
                )
            } else Modifier)
            .clip(shape)
            .background(brush)
            .drawBehind {
                // 1px lit top edge + darker bottom edge → the panel reads as raised, not painted on
                val r = 16.dp.toPx()
                drawLine(Valkyrie.edgeHi, Offset(r, 0.6f), Offset(size.width - r, 0.6f), 1.2f)
                drawLine(Valkyrie.edgeLo, Offset(r, size.height - 0.6f), Offset(size.width - r, size.height - 0.6f), 1.2f)
                // a short accent tab at the top-left corner marks the card's category/state
                if (accent != null) drawLine(accent, Offset(16.dp.toPx(), 0.8f), Offset(44.dp.toPx(), 0.8f), 2.4f)
            }
            .border(BorderStroke(1.dp, rim), shape)
            .padding(15.dp)
    ) { content() }
}

/** A recessed instrument "screen": deep background, faint measurement graticule, centre axis. The
 *  spine of the Field-Instrument look — put a live trace, a readout or a header strip inside it. */
@Composable
fun GraticuleScreen(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {}) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier.clip(shape).background(Valkyrie.screen).border(BorderStroke(1.dp, Color.Black), shape).drawBehind {
            val sx = 24.dp.toPx(); val sy = 20.dp.toPx()
            var gx = sx; while (gx < size.width) { drawLine(Valkyrie.grat, Offset(gx, 0f), Offset(gx, size.height), 1f); gx += sx }
            var gy = sy; while (gy < size.height) { drawLine(Valkyrie.grat, Offset(0f, gy), Offset(size.width, gy), 1f); gy += sy }
            drawLine(Valkyrie.axis, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1f)
        },
        content = content,
    )
}

@Composable
fun Pill(text: String, fg: Color, bg: Color, dot: Boolean = false) {
    Surface(shape = RoundedCornerShape(999.dp), color = bg, border = BorderStroke(1.dp, fg.copy(alpha = 0.4f))) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            if (dot) {
                Box(Modifier.size(7.dp).clip(RoundedCornerShape(999.dp)).background(fg))
                Spacer(Modifier.width(6.dp))
            }
            Text(text.uppercase(), color = fg, fontFamily = ValkyrieMono, fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
        }
    }
}

@Composable
fun SignalBars(level: Int, on: Color = Valkyrie.live, off: Color = Valkyrie.line2) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (i in 0 until 4) {
            Box(
                Modifier.width(3.dp).height((5 + i * 3).dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(if (i < level) on else off)
            )
        }
    }
}

data class Proto(val name: String, val color: Color, val bg: Color)

val protoVag = Proto("VAG", Color(0xFFB79BFF), Color(0x24967DFF))
val protoPsa = Proto("PSA", Color(0xFF8ECBFF), Color(0x1E5AA9FF))
val protoFiat = Proto("FIAT", Color(0xFFFF9E6B), Valkyrie.amberDim)
val protoKia = Proto("KIA", Color(0xFF6FE0C0), Color(0x1E49DFAA))
val protoKeeloq = Proto("KeeLoq", Color(0xFFFFD166), Color(0x1EFFB020))
val protoHitag = Proto("Hitag2", Color(0xFFFF8FA3), Color(0x1EFF5C78))
val protoPandora = Proto("Pandora", Color(0xFF9AD0FF), Color(0x1A5AA9FF))

@Composable
fun ProtocolBadge(p: Proto) {
    Surface(shape = RoundedCornerShape(9.dp), color = p.bg, border = BorderStroke(1.dp, p.color.copy(alpha = 0.35f))) {
        Box(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(p.name, color = p.color, fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 0.5.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The one bold action on a screen: a moulded, brand-gradient key with a top sheen and press feel.
 *  Use for the single primary CTA per screen — everything else should be a VkGhostButton. */
@Composable
fun VkPrimaryButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val fill = if (enabled) Modifier.background(Valkyrie.gradient()) else Modifier.background(Valkyrie.surface2)
    Box(
        modifier.fillMaxWidth().clip(shape).then(fill)
            .drawBehind {
                if (enabled) {
                    drawLine(Color(0x66FFFFFF), Offset(16.dp.toPx(), 1.6f), Offset(size.width - 16.dp.toPx(), 1.6f), 1.6f)
                    drawLine(Color(0x33000000), Offset(16.dp.toPx(), size.height - 1.6f), Offset(size.width - 16.dp.toPx(), size.height - 1.6f), 1.6f)
                }
            }
            .pressable(enabled = enabled) { onClick() }.padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (enabled) Valkyrie.amberInk else Valkyrie.faint, fontFamily = ValkyrieMono,
            fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.3.sp)
    }
}

/** A quiet, outlined secondary action — the supporting choices around a VkPrimaryButton. `danger`
 *  turns it red for destructive actions. */
@Composable
fun VkGhostButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val rim = when { !enabled -> Valkyrie.line2; danger -> Valkyrie.crit.copy(alpha = 0.6f); else -> Valkyrie.amber.copy(alpha = 0.55f) }
    val fg = when { !enabled -> Valkyrie.faint; danger -> Valkyrie.crit; else -> Valkyrie.amber }
    Box(
        modifier.fillMaxWidth().clip(shape).background(if (danger) Valkyrie.crit.copy(alpha = 0.10f) else Valkyrie.surface2)
            .border(BorderStroke(1.dp, rim), shape)
            .pressable(enabled = enabled) { onClick() }.padding(vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = fg, fontFamily = ValkyrieMono, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun GradientBar(fraction: Float, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(999.dp)).background(Valkyrie.surface2)) {
        Box(
            Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(height)
                .clip(RoundedCornerShape(999.dp))
                .background(Valkyrie.gradient())
        )
    }
}
