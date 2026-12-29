package com.valkyrie.companion

import androidx.core.content.edit
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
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

private const val NG_PREFS = "valkyrie_prefs"
private const val NG_KEY = "netguard_baseline_sig"
private fun ngLoadSig(ctx: Context): Map<String, Set<Int>> =
    NetworkGuard.deserializeSig(ctx.getSharedPreferences(NG_PREFS, Context.MODE_PRIVATE).getString(NG_KEY, "") ?: "")
private fun ngSaveSig(ctx: Context, sig: Map<String, Set<Int>>) =
    ctx.getSharedPreferences(NG_PREFS, Context.MODE_PRIVATE).edit { putString(NG_KEY, NetworkGuard.serializeSig(sig)) }

/**
 * Blue-team Network Guard. Scans your LAN ([LanScan]), lets you pin the current hosts as a trusted
 * baseline, and flags any host that appears later but isn't on it — someone joined your network.
 * Pure phone. Identity is the IPv4 (home DHCP is stable enough; a reassigned lease can read as new).
 */
@Composable
fun NetworkGuardScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val self = remember { localIpv4(ctx) }
    val hosts = remember { mutableStateListOf<LanScan.Host>() }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0 to 0) }
    var scannedOnce by remember { mutableStateOf(false) }
    var baselineSig by remember { mutableStateOf(ngLoadSig(ctx)) }
    var status by remember {
        mutableStateOf(
            when {
                self == null -> "Join a WiFi network to guard its LAN."
                baselineSig.isEmpty() -> "Ready — ${self.first}/${self.second}. Scan, then Trust all to set your baseline."
                else -> "Ready — ${baselineSig.size} trusted devices. Scan to check for newcomers / new services."
            },
        )
    }

    fun scan() {
        val s = self ?: run { status = "Not on a WiFi network."; return }
        if (busy) return
        hosts.clear(); busy = true; scannedOnce = true
        val targets = LanScan.hostsForCidr(s.first, s.second)
        status = "Scanning ${targets.size} hosts on /${s.second}…"
        scope.launch {
            withContext(Dispatchers.Default) {
                LanScan.scan(
                    targets,
                    onProgress = { d, t -> progress = d to t },
                    onHost = { h -> scope.launch { if (hosts.none { it.ip == h.ip }) hosts.add(h) } },
                )
            }
            hosts.sortBy { LanScan.ipToInt(it.ip) ?: 0 }
            busy = false
            status = "Found ${hosts.size} live host(s)."
        }
    }
    fun trustAll() {
        baselineSig = NetworkGuard.portSignature(hosts.map { NetworkGuard.Device(it.ip, it.name, it.openPorts) })
        ngSaveSig(ctx, baselineSig)
        status = "Baseline set — ${baselineSig.size} trusted devices + their services."
    }

    val current = hosts.map { NetworkGuard.Device(it.ip, it.name, it.openPorts) }
    val baseIps = baselineSig.keys
    val newIps = (if (baselineSig.isEmpty()) emptyList() else NetworkGuard.newDevices(current, baseIps)).map { it.ip }.toSet()
    val svcChanges = if (baselineSig.isEmpty()) emptyList() else NetworkGuard.newServices(current, baselineSig)
    val missing = if (baselineSig.isEmpty()) emptyList() else NetworkGuard.missingIps(hosts.map { it.ip }.toSet(), baseIps)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Network Guard", "NEW-DEVICE WATCH", onClose) {
            when {
                busy -> Pill("${progress.first}/${progress.second}", Valkyrie.amber, Valkyrie.amberDim)
                newIps.isNotEmpty() -> Pill("${newIps.size} new", Valkyrie.crit, Valkyrie.amberDim, dot = true)
                scannedOnce -> Pill("${hosts.size} hosts", Valkyrie.live, Valkyrie.liveDim)
                else -> {}
            }
        }

        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(self?.let { "This device: ${it.first}/${it.second}" } ?: "No IPv4 WiFi address.",
                    color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecButton(if (busy) "Scanning…" else "⚡ Scan LAN", Modifier.weight(1f), accent = true, enabled = !busy && self != null) { scan() }
                    SecButton("Trust all (${hosts.size})", Modifier.weight(1f), enabled = hosts.isNotEmpty() && !busy) { trustAll() }
                }
                Text(status, color = Valkyrie.faint, fontSize = 11.sp, lineHeight = 15.sp)
            }
        }

        if (newIps.isNotEmpty()) {
            ValkyrieCard(border = Valkyrie.crit.copy(alpha = 0.6f)) {
                Text("⚠ ${newIps.size} new device(s) joined since your baseline", color = Valkyrie.crit, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        if (svcChanges.isNotEmpty()) {
            ValkyrieCard(border = Valkyrie.warn.copy(alpha = 0.6f)) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("⚠ ${svcChanges.size} host(s) opened a new service", color = Valkyrie.warn, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    svcChanges.forEach { sc ->
                        Text("${sc.ip}  + ${sc.newPorts.joinToString(" ") { LanScan.serviceName(it) }}", color = Valkyrie.warn, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
                    }
                }
            }
        }

        if (hosts.isNotEmpty()) {
            ValkyrieCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Eyebrow("HOSTS ON YOUR LAN")
                    hosts.forEach { h ->
                        val isNew = h.ip in newIps
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                                .background(if (isNew) Valkyrie.crit.copy(alpha = 0.12f) else androidx.compose.ui.graphics.Color.Transparent)
                                .padding(vertical = 5.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(h.ip, color = if (isNew) Valkyrie.crit else Valkyrie.live, fontFamily = ValkyrieMono, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                    if (isNew) { Spacer(Modifier.width(8.dp)); Text("NEW", color = Valkyrie.crit, fontFamily = ValkyrieMono, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp) }
                                }
                                h.name?.let { Text(it, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 9.5.sp) }
                            }
                            Text(h.openPorts.joinToString(" ") { LanScan.serviceName(it) }.take(28), color = Valkyrie.amber, fontFamily = ValkyrieMono, fontSize = 9.5.sp)
                        }
                    }
                }
            }
        }

        if (missing.isNotEmpty()) {
            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Eyebrow("GONE SINCE BASELINE")
                    missing.forEach { ip -> Text(ip, color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 11.sp) }
                }
            }
        }
    }
}
