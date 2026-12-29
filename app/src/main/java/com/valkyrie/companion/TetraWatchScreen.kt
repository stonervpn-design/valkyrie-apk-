package com.valkyrie.companion

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.Pill
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * TETRA-only watch: a focused, continuous presence monitor for the UK emergency-services Airwave
 * band (TETRA handset-receive, ~390–395 MHz, inside the CC1101's reach). Sweeps ONLY that band on a
 * tight loop via the Flipper's CC1101 (the BFFB's external CC1101 when present) and throws a big
 * 🚨 alert the moment there's RF energy there — i.e. police/fire/ambulance transmitting nearby.
 *
 * HONEST SCOPE: TETRA is encrypted. This detects PRESENCE/activity only — it never decodes or
 * decrypts any traffic (that's infeasible and illegal). Runs until you press Stop.
 */
@Composable
fun TetraWatchScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val gps = remember { PhoneGps(ctx) }
    val band = remember { Surveillance.RF_BANDS.first { it.id == "airwave" } }

    var running by remember { mutableStateOf(false) }
    var detected by remember { mutableStateOf(false) }
    var peak by remember { mutableIntStateOf(-127) }
    var peakHz by remember { mutableIntStateOf(0) }
    var lastHitMs by remember { mutableLongStateOf(0L) }
    var hitLoc by remember { mutableStateOf<String?>(null) }
    var passes by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("idle") }
    var radio by remember { mutableStateOf("") }
    val history = remember { androidx.compose.runtime.mutableStateListOf<Int>() }

    DisposableEffect(running) {
        var stop: (() -> Unit)? = null
        if (running) stop = runCatching { gps.start { } }.getOrNull()
        onDispose { stop?.invoke() }
    }

    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        detected = false; passes = 0
        if (!FlipperRf.connected) { status = "Link the Flipper first (Device tab)."; return@LaunchedEffect }
        status = "Checking radio…"
        val ext = FlipperRf.detectExternalCc1101()
        val dev = FlipperRf.rfDevice()
        radio = if (ext) "external CC1101 (BFFB)" else "internal CC1101"
        val step = maxOf(25_000, ((band.stopHz - band.startHz) / 80).toInt())
        while (running && isActive) {
            val pts = runCatching { FlipperRf.specAn(band.startHz.toInt(), band.stopHz.toInt(), step, dev) }.getOrNull()
            if (pts != null && pts.isNotEmpty()) {
                passes++
                val p = pts.maxByOrNull { it.rssi }!!
                peak = p.rssi; peakHz = p.freqHz
                history.add(p.rssi); while (history.size > 60) history.removeAt(0)
                val t = Surveillance.rfThreat(band, pts)
                if (t != null) {
                    detected = true; lastHitMs = System.currentTimeMillis()
                    hitLoc = gps.last?.let { "%.5f, %.5f".format(it.latitude, it.longitude) }
                } else if (System.currentTimeMillis() - lastHitMs > 5000) detected = false
                status = "Watching 390–395 MHz · $radio · $passes passes"
            } else {
                status = "No sweep — ${FlipperRf.lastSpecDiag.ifBlank { "radio/loader busy — hold Back on the Flipper" }}"
            }
            delay(350)
        }
    }

    val blink = rememberInfiniteTransition(label = "tetra")
    val a by blink.animateFloat(0.4f, 1f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "tetraA")
    val c = when { detected -> Valkyrie.crit; running -> Valkyrie.live; else -> Valkyrie.muted }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("TETRA Watch", "UK EMERGENCY-SERVICES RF (AIRWAVE)", onClose) {
            if (running) Pill(if (detected) "ACTIVE" else "clear", c, c.copy(alpha = 0.18f), dot = true)
        }

        // big status card
        ValkyrieCard(border = if (detected) Valkyrie.crit else c.copy(alpha = 0.6f), bg = if (detected) Valkyrie.crit.copy(alpha = 0.16f * a) else Valkyrie.surface) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    when { detected -> "🚨 EMERGENCY SERVICES RF 🚨"; running -> "CLEAR — no TETRA activity"; else -> "TETRA watch idle" },
                    color = c, fontSize = if (detected) 20.sp else 16.sp, fontWeight = FontWeight.Bold,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (peak > -127) "$peak" else "—", color = c, fontSize = 34.sp, fontWeight = FontWeight.Bold, fontFamily = ValkyrieMono)
                    Text(" dBm peak", color = Valkyrie.muted, fontSize = 12.sp)
                    Spacer(Modifier.weight(1f))
                    if (peakHz > 0) Text("%.3f MHz".format(peakHz / 1e6), color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 13.sp)
                }
                Text(status, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
                if (detected) hitLoc?.let { Text("🚨 Detected at: $it", color = Valkyrie.crit, fontFamily = ValkyrieMono, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                SecButton(if (running) "■ Stop watch" else "▶ Start TETRA watch", Modifier.fillMaxWidth(), accent = !running) { running = !running }
            }
        }

        if (history.isNotEmpty()) ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Peak history (390–395 MHz)", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth().height(44.dp), horizontalArrangement = Arrangement.spacedBy(1.dp), verticalAlignment = Alignment.Bottom) {
                    history.takeLast(60).forEach { r ->
                        val frac = ((r + 110) / 70f).coerceIn(0.05f, 1f)   // -110..-40 dBm
                        Box(Modifier.weight(1f).height((4 + frac * 40).dp).clip(RoundedCornerShape(1.dp)).background(if (r > -85) Valkyrie.crit else if (r > -95) Valkyrie.warn else Valkyrie.live))
                    }
                }
                Text("tall/red = stronger signal in the band", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 9.sp)
            }
        }
        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("What this is", color = Valkyrie.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text("Band: Airwave TETRA downlink 390–395 MHz (what police / fire / ambulance handsets receive). It sits inside the CC1101's range, so the Flipper — or the BFFB's external CC1101 — can measure energy there.",
                    color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.5.sp)
                Text("PRESENCE ONLY. TETRA is encrypted — this never decodes or decrypts any traffic (infeasible and illegal). It tells you emergency-service radio is transmitting nearby, and — with GPS on — where.",
                    color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.5.sp)
                Text("ESN note: UK Emergency Services Network data rides commercial 4G (~1800 MHz) and is NOT detectable here — only the legacy Airwave voice band is.",
                    color = Valkyrie.faint, fontSize = 10.sp, lineHeight = 13.5.sp)
                Spacer(Modifier.height(2.dp))
            }
        }
        if (!FlipperRf.connected) Text("Flipper not linked — connect it on the Device tab to watch.", color = Valkyrie.warn, fontSize = 11.sp)
    }
}
