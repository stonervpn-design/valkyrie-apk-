package com.valkyrie.companion

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Eyebrow
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.pressable

/** Shared chrome for the red/blue/purple tool screens — one back-arrow header + one button style,
 *  so the new tools match the existing screens (Marauder, Hitag2, …) without each re-rolling them. */

@Composable
fun SecHeader(title: String, subtitle: String, onClose: () -> Unit, trailing: @Composable (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(Valkyrie.surface2)
                .border(1.dp, Valkyrie.line, RoundedCornerShape(10.dp)).pressable { onClose() },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Valkyrie.fg, modifier = Modifier.size(18.dp)) }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = Valkyrie.fg, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Eyebrow(subtitle)
        }
        if (trailing != null) {
            Spacer(Modifier.weight(1f))
            trailing()
        }
    }
}

@Composable
fun SecButton(
    text: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(11.dp)
    val base = modifier.clip(shape)
    // accent = the screen's one primary action → solid brand-gradient key with a moulded sheen.
    val styled = when {
        !enabled -> base.background(Valkyrie.surface2)
        accent -> base.background(Valkyrie.gradient())
            .drawBehind {
                drawLine(Color(0x66FFFFFF), Offset(16.dp.toPx(), 1.6f), Offset(size.width - 16.dp.toPx(), 1.6f), 1.6f)
                drawLine(Color(0x33000000), Offset(16.dp.toPx(), size.height - 1.6f), Offset(size.width - 16.dp.toPx(), size.height - 1.6f), 1.6f)
            }
            .pressable { onClick() }
        else -> base.background(Valkyrie.surface2).border(1.dp, Valkyrie.line, shape).pressable { onClick() }
    }
    Box(styled.padding(vertical = if (accent) 13.dp else 11.dp, horizontal = 12.dp), contentAlignment = Alignment.Center) {
        Text(
            text,
            color = if (!enabled) Valkyrie.faint else if (accent) Valkyrie.amberInk else Valkyrie.fg,
            fontSize = 12.5.sp, fontWeight = if (accent) FontWeight.Bold else FontWeight.SemiBold,
        )
    }
}

/** Severity tint shared by the detectors. */
fun secSeverityColor(s: EvilTwin.Severity): Color = when (s) {
    EvilTwin.Severity.CRITICAL -> Valkyrie.crit
    EvilTwin.Severity.WARN -> Valkyrie.warn
    EvilTwin.Severity.INFO -> Valkyrie.info
}
