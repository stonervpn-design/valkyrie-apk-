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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * NetHunter · bettercap panel. L3 recon + ARP-spoof MITM + sniffing on the JOINED managed Wi-Fi
 * (no monitor mode). Drives [NhBettercap] over its local REST API. Behind the NetHunter gate.
 */
@Composable
fun NhBettercapScreen(onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val bc = remember { NhBettercap() }
    var confirmMitm by remember { mutableStateOf<NhBettercap.Host?>(null) }

    DisposableEffect(Unit) {
        onDispose { if (bc.running) bc.stop(CoroutineScope(SupervisorJob() + Dispatchers.Main)) }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("bettercap", "L3 MITM · SNIFF · JOINED WI-FI", onClose) {
            if (bc.running) Pill("LIVE", Valkyrie.live, Valkyrie.liveDim, dot = true)
            else Pill("NetHunter", Valkyrie.violet, Valkyrie.violetDim, dot = true)
        }

        ValkyrieCard(border = Valkyrie.violet.copy(alpha = 0.4f)) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Eyebrow("ON THE NETWORK YOU'RE JOINED TO")
                Text("Works on the phone's normal Wi-Fi (wlan0) — no monitor mode, no adapter. " +
                    "Complements the BFFB: it does L2/802.11, this does L3 (ARP-spoof MITM, live sniff, LAN recon).",
                    color = Valkyrie.muted, fontSize = 10.5.sp, lineHeight = 14.5.sp)
            }
        }

        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(bc.status, color = if (bc.status.startsWith("bettercap didn't")) Valkyrie.crit else Valkyrie.fg,
                    fontFamily = ValkyrieMono, fontSize = 11.sp, lineHeight = 15.sp)
                if (!bc.running) {
                    SecButton("▶ Start bettercap on ${bc.iface}", Modifier.fillMaxWidth(), accent = true) {
                        bc.start(scope, bc.iface)
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecButton(if (bc.probing) "◉ probe on" else "○ probe off", Modifier.weight(1f),
                            accent = bc.probing) { bc.toggleProbe(scope) }
                        SecButton(if (bc.sniffing) "◉ sniff on" else "○ sniff off", Modifier.weight(1f),
                            accent = bc.sniffing) { bc.toggleSniff(scope) }
                    }
                    bc.mitmTarget?.let {
                        SecButton("■ stop MITM on $it", Modifier.fillMaxWidth()) { bc.stopMitm(scope) }
                    }
                    SecButton("■ Stop bettercap", Modifier.fillMaxWidth()) { bc.stop(scope) }
                }
            }
        }

        // ---- LAN hosts ----
        if (bc.running) ValkyrieCard {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Eyebrow("LAN HOSTS · ${bc.hosts.size}")
                    Spacer(Modifier.weight(1f))
                    Text("refresh", color = Valkyrie.amber, fontFamily = ValkyrieMono, fontSize = 10.sp,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { bc.refresh(scope) }.padding(4.dp))
                }
                Spacer(Modifier.height(6.dp))
                if (bc.hosts.isEmpty()) Text("probing… hosts appear as they're discovered.",
                    color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp)
                bc.hosts.forEach { h ->
                    val tgt = bc.mitmTarget == h.ip
                    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(h.ip + if (h.name.isNotBlank()) "  ${h.name}" else "",
                                color = if (tgt) Valkyrie.amber else Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text("${h.mac}${if (h.vendor.isNotBlank()) " · ${h.vendor.take(22)}" else ""}",
                                color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 9.5.sp, maxLines = 1)
                        }
                        if (!tgt) Text("MITM →", color = Valkyrie.crit, fontFamily = ValkyrieMono, fontSize = 11.sp,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { confirmMitm = h }.padding(6.dp))
                        else Text("● target", color = Valkyrie.amber, fontFamily = ValkyrieMono, fontSize = 10.sp)
                    }
                }
            }
        }

        // ---- quick actions (buttons, no typing) ----
        if (bc.running) ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Eyebrow("QUICK ACTIONS")
                val quick = listOf(
                    "Show LAN" to "net.show",
                    "Full recon" to "net.probe on; net.sniff on",
                    "Find gateway" to "net.probe on",
                    "HTTP creds sniff" to "set net.sniff.local true; net.sniff on",
                    "DNS spoof on" to "dns.spoof on",
                    "Clear events" to "events.clear",
                )
                quick.chunked(2).forEach { r ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        r.forEach { (lbl, c) ->
                            SecButton(lbl, Modifier.weight(1f)) { scope.launch { bc.cmd(c) } }
                        }
                        if (r.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        // ---- events ----
        if (bc.running) ValkyrieCard {
            Column {
                Eyebrow("EVENTS")
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().heightIn(min = 60.dp, max = 260.dp).verticalScroll(rememberScrollState())) {
                    Column {
                        if (bc.events.isEmpty()) Text("—", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp)
                        bc.events.forEach { e ->
                            Text(e, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 9.5.sp, lineHeight = 13.sp)
                        }
                    }
                }
            }
        }
    }

    confirmMitm?.let { h ->
        AlertDialog(
            onDismissRequest = { confirmMitm = null },
            title = { Text("ARP-spoof MITM?", color = Valkyrie.crit) },
            text = {
                Text("This poisons ARP on the LAN so ${h.ip}'s traffic routes through this phone, and " +
                    "starts sniffing it. Only on a network you own or are authorized to test.",
                    color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 12.sp)
            },
            confirmButton = { TextButton(onClick = { confirmMitm = null; bc.mitm(scope, h) }) { Text("MITM it", color = Valkyrie.crit) } },
            dismissButton = { TextButton(onClick = { confirmMitm = null }) { Text("Cancel", color = Valkyrie.muted) } },
            containerColor = Valkyrie.surface,
        )
    }
}
