package com.valkyrie.companion

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Eyebrow
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.Pill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * NetHunter · Kali console. A thin REPL over [NetHunter.nh] (chroot) / [NetHunter.su] (userland).
 * Each command runs non-interactively (no PTY), so it's best for one-shot tools: nmap, arp-scan,
 * iw, bettercap -eval, hcxpcapngtool, apt, etc. Long-running interactive TUIs won't work here.
 */
@Composable
fun NhConsoleScreen(onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var cmd by remember { mutableStateOf("") }
    var inChroot by remember { mutableStateOf(true) }   // true = run inside Kali, false = Android root
    var busy by remember { mutableStateOf(false) }
    val log = remember { mutableStateListOf<Pair<String, Boolean>>() }  // text, isCommand
    val scroll = rememberScrollState()
    // Root status — probed off the main thread (su exec blocks), re-checked on Grant.
    var rootMsg by remember { mutableStateOf("checking root…") }
    var granting by remember { mutableStateOf(false) }
    // Report status only (no forced prompt) — describe() probes root once, cached after. The Grant
    // button is the one thing that re-prompts, so opening the console never nags for superuser.
    LaunchedEffect(Unit) { rootMsg = withContext(Dispatchers.IO) { NetHunter.describe() } }
    fun grant() {
        if (granting) return
        granting = true; rootMsg = "requesting superuser — approve the prompt…"
        scope.launch { NetHunter.requestRoot(); rootMsg = NetHunter.describe(); granting = false }
    }

    fun run(c: String) {
        val t = c.trim()
        if (t.isEmpty() || busy) return
        log.add(("${if (inChroot) "kali" else "root"}# $t") to true)
        cmd = ""; busy = true
        scope.launch {
            val r = if (inChroot) NetHunter.nh(t) else NetHunter.su(t)
            if (r.out.isNotBlank()) log.add(r.out to false)
            if (!r.ok) log.add("[exit ${r.code}]" to false)
            busy = false
            scroll.animateScrollTo(scroll.maxValue)
        }
    }

    val quick = listOf(
        "id && uname -a", "iw dev", "ip -br addr", "nmap -sn 192.168.1.0/24",
        "arp-scan --localnet", "hcxpcapngtool --version", "airmon-ng",
    )

    Column(
        Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SecHeader("Kali Console", "CHROOT · ONE-SHOT COMMANDS", onClose) {
            Pill(if (NetHunter.available) "ready" else "no chroot",
                if (NetHunter.available) Valkyrie.live else Valkyrie.warn,
                if (NetHunter.available) Valkyrie.liveDim else Valkyrie.surface2, dot = true)
        }

        // context toggle
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CtxChip("kali (chroot)", inChroot) { inChroot = true }
            CtxChip("root (android)", !inChroot) { inChroot = false }
        }

        // superuser grant — forces the su prompt + re-probes across su locations on rooted ROMs.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier.clip(RoundedCornerShape(8.dp)).background(Valkyrie.surface2)
                    .border(1.dp, Valkyrie.amber, RoundedCornerShape(8.dp))
                    .clickable(enabled = !granting) { grant() }.padding(vertical = 8.dp, horizontal = 12.dp),
            ) {
                Text(if (granting) "GRANTING…" else "GRANT SUPERUSER", color = Valkyrie.amber,
                    fontFamily = ValkyrieMono, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            }
            Text(rootMsg, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp, lineHeight = 13.sp)
        }

        // output
        ValkyrieCard(modifier = Modifier.weight(1f)) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                if (log.isEmpty()) Text(
                    "Type a command, or tap a shortcut below. Runs non-interactively — great for " +
                        "nmap / arp-scan / iw / bettercap -eval. No full-screen TUIs.",
                    color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp, lineHeight = 15.sp,
                )
                log.forEach { (line, isCmd) ->
                    Text(line, color = if (isCmd) Valkyrie.amber else Valkyrie.fg, fontFamily = ValkyrieMono,
                        fontSize = 11.sp, lineHeight = 14.5.sp)
                }
                if (busy) Text("…", color = Valkyrie.violet, fontFamily = ValkyrieMono, fontSize = 13.sp)
            }
        }

        // quick commands
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            quick.chunked(2).forEach { r ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    r.forEach { q ->
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(Valkyrie.surface2)
                                .border(1.dp, Valkyrie.line, RoundedCornerShape(8.dp))
                                .clickable(enabled = !busy) { run(q) }.padding(vertical = 8.dp, horizontal = 8.dp),
                        ) { Text(q, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 10.sp, maxLines = 1) }
                    }
                    if (r.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        // input
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = cmd, onValueChange = { cmd = it },
                placeholder = { Text("command", fontSize = 12.sp) },
                modifier = Modifier.weight(1f), singleLine = true,
                textStyle = TextStyle(fontFamily = ValkyrieMono, fontSize = 12.sp),
            )
            SecButton(if (busy) "…" else "RUN", accent = true, enabled = !busy && cmd.isNotBlank()) { run(cmd) }
        }
    }
}

@Composable
private fun CtxChip(label: String, sel: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(8.dp)).background(if (sel) Valkyrie.amber else Valkyrie.surface2)
            .border(1.dp, if (sel) Valkyrie.amber else Valkyrie.line, RoundedCornerShape(8.dp))
            .clickable { onClick() }.padding(horizontal = 12.dp, vertical = 7.dp),
    ) { Text(label, color = if (sel) Valkyrie.amberInk else Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp, fontWeight = FontWeight.SemiBold) }
}
