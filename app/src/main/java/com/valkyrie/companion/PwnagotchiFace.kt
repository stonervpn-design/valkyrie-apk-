package com.valkyrie.companion

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.ValkyrieMono

/**
 * The classic pwnagotchi face — a 2.13" e-paper look: pale paper, black mono text, a big emoticon
 * face that reacts to what the unit is doing, and the signature status line (name · CH · APS · UP ·
 * PWND · mode). Pure original aesthetic; no battle, no sprites. Wired straight to the live hunt.
 */
private val PaperBg   = Color(0xFFE7E5D6)   // e-ink paper
private val PaperEdge = Color(0xFF3B3C33)
private val Ink       = Color(0xFF16170F)   // near-black ink
private val InkDim    = Color(0xFF5C5D4F)

/** Pick the face for the current phase; [blink] flips it on a slow clock so the pet feels alive. */
private fun faceFor(phase: GlitchHunt.Phase, blink: Boolean): String = when (phase) {
    GlitchHunt.Phase.OFFLINE,
    GlitchHunt.Phase.RESTING    -> if (blink) "(⇀‿‿↼)" else "(≖‿‿≖)"   // sleeping
    GlitchHunt.Phase.CONNECTING -> if (blink) "(◕‿‿◕)" else "(◕‿‿◕ )"  // waking up
    GlitchHunt.Phase.SCANNING   -> if (blink) "( ⚆_⚆ )" else "( ☉_☉ )" // looking around
    GlitchHunt.Phase.STALKING   -> if (blink) "(°▃▃°)" else "(⌐■_■)"   // locked on, intense
    GlitchHunt.Phase.STRIKING   -> if (blink) "(ᵔ◡◡ᵔ)" else "(•‿‿•)"   // excited / got one
    GlitchHunt.Phase.LOSING     -> if (blink) "(ب__ب)" else "(☓‿‿☓)"   // beaten back
}

/** A short idle utterance when there's no live status to show. */
private fun idleVoice(phase: GlitchHunt.Phase): String = when (phase) {
    GlitchHunt.Phase.OFFLINE    -> "zZz... tap WAKE to hunt"
    GlitchHunt.Phase.RESTING    -> "quiet out here... zZz"
    GlitchHunt.Phase.CONNECTING -> "booting up the radio..."
    GlitchHunt.Phase.SCANNING   -> "sniffing the airwaves..."
    GlitchHunt.Phase.STALKING   -> "locking on a target..."
    GlitchHunt.Phase.STRIKING   -> "gotcha! handshake!"
    GlitchHunt.Phase.LOSING     -> "too strong... beaten back"
}

private fun uptimeOf(startMs: Long): String {
    if (startMs <= 0L) return "00:00:00"
    val s = ((System.currentTimeMillis() - startMs) / 1000).coerceAtLeast(0)
    return "%02d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60)
}

@Composable
fun PwnagotchiFace(
    phase: GlitchHunt.Phase,
    name: String,
    channel: Int,
    aps: Int,
    clients: Int,
    pwndSession: Int,
    pwndTotal: Int,
    startMs: Long,
    status: String,
    running: Boolean,
    modifier: Modifier = Modifier,
) {
    // slow frame clock — drives the blink / look-around and keeps the uptime ticking
    var t by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { withFrameMillis { t = it } } }
    val blink = (t / 560) % 2 == 0L

    val face = faceFor(phase, blink)
    val voice = status.ifBlank { idleVoice(phase) }
    val mode = if (running) "AUTO" else "MANU"
    val up = uptimeOf(startMs)
    val ch = if (channel > 0) channel.toString() else "*"

    Box(
        modifier
            .fillMaxWidth()
            .height(168.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(PaperBg)
            .border(1.dp, PaperEdge, RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Column(Modifier.fillMaxSize()) {
            // ---- top bar: name ............ CH / APS / UP --------------------------------
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("$name>", Ink, 12.sp, FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text("CH $ch", InkDim, 10.sp)
                Spacer(Modifier.width(10.dp))
                Text("APS $aps" + if (clients > 0) " ($clients)" else "", InkDim, 10.sp)
                Spacer(Modifier.width(10.dp))
                Text("UP $up", InkDim, 10.sp)
            }

            // ---- the face, big and centered -------------------------------------------
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text(face, Ink, 34.sp, FontWeight.Bold)
            }

            // ---- voice line ------------------------------------------------------------
            Text(
                voice, Ink, 12.sp, FontWeight.Normal,
                modifier = Modifier.fillMaxWidth(),
                maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp,
            )

            Spacer(Modifier.height(5.dp))
            Canvas(Modifier.fillMaxWidth().height(1.dp)) {
                drawRect(PaperEdge, size = size.copy(height = 1f))
            }
            Spacer(Modifier.height(5.dp))

            // ---- bottom bar: PWND ............ mode -----------------------------------
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("PWND $pwndSession ($pwndTotal)", Ink, 11.sp, FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text(mode, Ink, 11.sp, FontWeight.Bold)
            }
        }
    }
}

// Small helpers so the composable reads like the original UI without extra imports noise.
@Composable
private fun Text(text: String, color: Color, size: androidx.compose.ui.unit.TextUnit,
                 weight: FontWeight = FontWeight.Normal, modifier: Modifier = Modifier,
                 maxLines: Int = 1, overflow: TextOverflow = TextOverflow.Clip,
                 lineHeight: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified) =
    androidx.compose.material3.Text(
        text = text, color = color, fontFamily = ValkyrieMono, fontSize = size,
        fontWeight = weight, modifier = modifier, maxLines = maxLines,
        overflow = overflow, lineHeight = lineHeight,
    )
