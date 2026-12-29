package com.valkyrie.companion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.Pill
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay

/**
 * Glitch — the valkyriefire pwnagotchi, shown as a classic e-ink pwnagotchi face ([PwnagotchiFace]). Tap WAKE and
 * she autonomously drives the BFFB: scans both bands, locks the juiciest target, deauths + captures
 * handshakes, and EATS them to level up — getting more digitally corrupted the stronger she gets. She
 * breathes, flickers with firelight, drifts embers, and glitch-bursts on every real capture.
 */
@Composable
fun PwnagotchiScreen(onClose: () -> Unit) {
    val ctx = LocalContext()
    val scope = rememberCoroutineScope()
    val hunt = remember { GlitchHunt(ctx.applicationContext) }
    LaunchedEffect(Unit) { PetState.ensureLoaded(ctx) }

    DisposableEffect(Unit) {
        onDispose { hunt.stop(CoroutineScope(SupervisorJob() + Dispatchers.Main)) }
    }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(hunt.running) { while (hunt.running) { delay(1000); tick++ } }

    val pwnd = PetState.pwnd.coerceAtLeast(0)
    val level = PetState.level(pwnd)
    var confirmWake by remember { mutableStateOf(false) }

    // safe visual preview (NO radio) — cycles scan→stalk→win, then scan→stalk→lose, so both outcomes show
    var preview by remember { mutableStateOf(false) }
    var pvPhase by remember { mutableStateOf(GlitchHunt.Phase.SCANNING) }
    var pvStrike by remember { mutableLongStateOf(0L) }
    var pvLose by remember { mutableLongStateOf(0L) }
    var pvTier by remember { mutableIntStateOf(0) }
    LaunchedEffect(preview) {
        var round = 0
        while (preview) {
            pvTier = round % 3                                     // cycle weak → beast → boss
            pvPhase = GlitchHunt.Phase.SCANNING; delay(2200)
            pvPhase = GlitchHunt.Phase.STALKING; delay(2400)
            if (round % 2 == 0) { pvStrike = System.currentTimeMillis(); pvPhase = GlitchHunt.Phase.STRIKING; delay(1700) }
            else { pvLose = System.currentTimeMillis(); pvPhase = GlitchHunt.Phase.LOSING; delay(1800) }
            round++
        }
    }
    val heroPhase = if (hunt.running) hunt.phase else if (preview) pvPhase else hunt.phase
    val heroStrike = if (preview && !hunt.running) pvStrike else hunt.strikeMs
    val heroLose = if (preview && !hunt.running) pvLose else hunt.loseMs
    val heroTier = if (preview && !hunt.running) pvTier else hunt.enemyTier
    val heroLevel = if (preview && !hunt.running) maxOf(level, 11) else level  // show full corruption in preview

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Glitch", "VALKYRIEFIRE PWNAGOTCHI", onClose) {
            if (hunt.running) Pill("HUNTING", Valkyrie.live, Valkyrie.liveDim, dot = true)
            else Pill("Lv $level", Valkyrie.violet, Valkyrie.violetDim, dot = true)
        }

        // ---- the pwnagotchi (classic e-ink face) ----
        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PwnagotchiFace(
                    phase = heroPhase,
                    name = "Glitch",
                    channel = if (hunt.running) hunt.targetCh else 0,
                    aps = hunt.net,
                    clients = hunt.clients,
                    pwndSession = hunt.pwndSession,
                    pwndTotal = pwnd,
                    startMs = hunt.startMs,
                    status = if (preview && !hunt.running) "preview (no radio) — just the face" else hunt.status,
                    running = hunt.running,
                    modifier = Modifier.fillMaxWidth(),
                )
                tick.let {}
                SecButton(if (hunt.running) "■ Sleep (stop hunt)" else "▶ WAKE — hunt handshakes",
                    Modifier.fillMaxWidth(), accent = !hunt.running) {
                    if (hunt.running) hunt.stop(scope) else confirmWake = true
                }
                if (!hunt.running) Text(if (preview) "■ stop preview" else "✨ preview the face (no radio)",
                    color = Valkyrie.amber, fontFamily = ValkyrieMono, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { preview = !preview }.padding(6.dp))
            }
        }

        // ---- live hunt HUD ----
        if (hunt.running) ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("ON THE HUNT", color = Valkyrie.live, fontFamily = ValkyrieMono, fontSize = 10.sp, letterSpacing = 1.sp)
                    Spacer(Modifier.weight(1f))
                    if (hunt.transport.isNotEmpty()) Pill(hunt.transport, Valkyrie.amber, Valkyrie.amberDim)
                }
                Row {
                    Stat("${hunt.net}", "networks", Modifier.weight(1f))
                    Stat("${hunt.clients}", "clients", Modifier.weight(1f))
                    Stat("${hunt.pwndSession}", "caught", Modifier.weight(1f), accent = hunt.pwndSession > 0)
                    Stat(uptime(hunt.startMs), "uptime", Modifier.weight(1f))
                }
                hunt.targetName?.let { Text("🎯 $it · ch ${hunt.targetCh}", color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 11.sp) }
                hunt.homeSsid?.let { Text("🛡 shielding $it (2.4 + 5 GHz) — never a target", color = Valkyrie.amber, fontFamily = ValkyrieMono, fontSize = 10.5.sp) }
                if (hunt.savedSession > 0) Text("💾 ${hunt.savedSession} .pcap pulled to phone this run", color = Valkyrie.live, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
                hunt.lastHit?.let { Text("⚡ last: $it", color = Valkyrie.live, fontFamily = ValkyrieMono, fontSize = 10.5.sp) }
            }
        }

        // ---- lifetime stats ----
        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row {
                    Stat("$pwnd", "handshakes eaten", Modifier.weight(1f))
                    Stat("$level", "level", Modifier.weight(1f))
                    Stat("${((level - 1).coerceIn(0, 12) * 100 / 12)}%", "corruption", Modifier.weight(1f), accent = level >= 10)
                }
                Text("Every real handshake the BFFB captures feeds Glitch — she levels up and grows more corrupted. " +
                    "Hunt with the board plugged into the phone (USB) or relayed through the Flipper.",
                    color = Valkyrie.muted, fontSize = 10.5.sp, lineHeight = 14.5.sp)
                Text("💾 Each catch is logged to History. With readfile-capable BFFB firmware, Glitch also pulls " +
                    "the .pcap to the phone (saved as .pcap + crackable .22000) — otherwise grab it off the BFFB " +
                    "microSD with a card reader and load it in Wi-Fi Crack.",
                    color = Valkyrie.amber, fontSize = 10.sp, lineHeight = 14.sp)
            }
        }
    }

    if (confirmWake) {
        AlertDialog(
            onDismissRequest = { confirmWake = false },
            title = { Text("Authorized use only", color = Valkyrie.crit) },
            text = {
                Text(
                    "Hunting is autonomous: Glitch will repeatedly DEAUTHENTICATE nearby networks to force " +
                        "their clients to reconnect and hand over the handshake. That disrupts every AP it targets.\n\n" +
                        "Only run this where you own — or are explicitly authorized to test — every network in range.",
                    color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 12.sp,
                )
            },
            confirmButton = { TextButton(onClick = { confirmWake = false; hunt.start(scope) }) { Text("I'm authorized — hunt", color = Valkyrie.crit) } },
            dismissButton = { TextButton(onClick = { confirmWake = false }) { Text("Cancel", color = Valkyrie.muted) } },
            containerColor = Valkyrie.surface,
        )
    }
}

@Composable
private fun LocalContext() = androidx.compose.ui.platform.LocalContext.current

private fun uptime(startMs: Long): String {
    if (startMs <= 0) return "0:00"
    val s = ((System.currentTimeMillis() - startMs) / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier = Modifier, accent: Boolean = false) {
    Column(modifier) {
        Text(value, color = if (accent) Valkyrie.live else Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Valkyrie.muted, fontSize = 9.5.sp)
    }
}
