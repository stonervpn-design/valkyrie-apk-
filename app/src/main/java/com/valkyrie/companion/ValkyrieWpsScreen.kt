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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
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
 * ValkyrieWPS control screen — drives the ValkyrieWPS ESP32 board over USB-OTG. Scan WiFi (with WPS flags),
 * one-tap deauth, probe sniff, beacon flood, WPS push-button, and a raw console. Designed to work
 * with the BFFB v2 (or any CH340/CP210x/CDC-ACM ESP32) plugged into the phone via OTG.
 */
@Composable
fun ValkyrieWpsScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val link = remember { ValkyrieWpsUsbLink(ctx.applicationContext) }

    val lines = remember { mutableStateListOf<String>() }
    val aps = remember { mutableStateListOf<ValkyrieWps.Ap>() }
    val probes = remember { mutableStateListOf<ValkyrieWps.Probe>() }
    var connected by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Plug the ValkyrieWPS ESP32 into the phone via OTG.") }
    var scanning by remember { mutableStateOf(false) }
    var probing by remember { mutableStateOf(false) }
    var deauthing by remember { mutableStateOf(false) }
    var beaconing by remember { mutableStateOf(false) }
    var raw by remember { mutableStateOf("") }
    var beaconSsid by remember { mutableStateOf("") }
    var deauthCount by remember { mutableIntStateOf(0) }

    fun log(line: String) {
        lines.add(line)
        if (lines.size > 400) lines.removeRange(0, lines.size - 400)
    }

    remember {
        link.onLine { l ->
            log(l)
            ValkyrieWps.parseAp(l)?.let { ap -> aps.add(ap) }
            ValkyrieWps.parseProbe(l)?.let { p -> probes.add(p) }
            ValkyrieWps.parseScanDone(l)?.let { scanning = false; status = "$it networks found." }
            ValkyrieWps.parseDeauthProg(l)?.let { deauthCount = it }
            if (l.startsWith("SCAN_START")) { scanning = true; aps.clear(); status = "Scanning…" }
            if (l.startsWith("DEAUTH_START")) { deauthing = true; deauthCount = 0 }
            if (l.startsWith("DEAUTH_DONE")) { deauthing = false; status = "Deauth done — $deauthCount sent." }
            if (l.startsWith("PROBE_START")) { probing = true; probes.clear(); status = "Sniffing probes…" }
            if (l.startsWith("PROBE_DONE")) { probing = false; status = "${probes.size} probes captured." }
            if (l.startsWith("BEACON_START")) { beaconing = true; status = "Beacon flood running…" }
            if (l.startsWith("BEACON_DONE")) { beaconing = false; status = "Beacon flood stopped." }
            if (l.startsWith("WPS_PBC_START")) status = "WPS PBC enrollment started…"
            if (l.startsWith("WPS_PBC_OK")) status = "WPS enrollment succeeded!"
            if (l.startsWith("WPS_PBC_FAIL")) status = "WPS enrollment failed."
        }
        true
    }

    DisposableEffect(Unit) {
        onDispose {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { runCatching { link.disconnect() } }
        }
    }

    fun send(cmd: String) {
        log("› $cmd")
        scope.launch { link.send(cmd) }
    }

    fun doConnect() {
        scope.launch {
            val dev = ValkyrieWpsUsbLink.find(ctx)
            if (dev == null) { status = "No ESP32 USB device found. Plug it in via OTG."; return@launch }
            if (!link.ensurePermission(dev)) { status = "USB permission denied."; return@launch }
            val r = link.connect(dev)
            connected = link.connected
            status = r
            if (connected) {
                send(ValkyrieWps.INFO)
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(10.dp))
                    .border(1.dp, Valkyrie.line, RoundedCornerShape(10.dp)).clickable { onClose() },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Valkyrie.fg, modifier = Modifier.size(18.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("ValkyrieWPS", color = Valkyrie.fg, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("USB-OTG · ESP32 · WIFI TOOLKIT", color = Valkyrie.muted, fontFamily = ValkyrieMono,
                    fontSize = 10.sp, letterSpacing = 1.sp)
            }
            Pill(
                if (connected) "USB" else "Off",
                if (connected) Valkyrie.live else Valkyrie.faint,
                if (connected) Valkyrie.liveDim else Valkyrie.surface2, dot = true,
            )
        }

        // Connect button
        if (!connected) {
            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(status, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp, lineHeight = 15.sp)
                    SecButton("Connect USB", Modifier.fillMaxWidth(), accent = true) { doConnect() }
                }
            }
        } else {
            Text(status, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp,
                modifier = Modifier.padding(horizontal = 4.dp))
        }

        if (connected) {
            // ---- Scan ----
            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Eyebrow("WIFI SCAN")
                        Spacer(Modifier.weight(1f))
                        if (scanning) Pill("Scanning", Valkyrie.violet, Valkyrie.violetDim, dot = true)
                        else if (aps.isNotEmpty()) Text("${aps.size} APs", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp)
                    }
                    SecButton(if (scanning) "Scanning…" else "Scan Networks", Modifier.fillMaxWidth(),
                        accent = !scanning, enabled = !scanning) { send(ValkyrieWps.SCAN) }

                    if (aps.isNotEmpty()) {
                        val wpsAps = aps.filter { it.wps }.sortedByDescending { it.rssi }
                        val otherAps = aps.filter { !it.wps }.sortedByDescending { it.rssi }

                        if (wpsAps.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text("WPS-ENABLED", color = Valkyrie.live, fontFamily = ValkyrieMono, fontSize = 9.sp, letterSpacing = 1.sp)
                            wpsAps.forEach { ap -> ApRow(ap, true) { send(ValkyrieWps.deauth(ap.bssid, ap.channel)) } }
                        }
                        if (otherAps.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text("OTHER", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 9.sp, letterSpacing = 1.sp)
                            otherAps.forEach { ap -> ApRow(ap, false) { send(ValkyrieWps.deauth(ap.bssid, ap.channel)) } }
                        }
                    }
                }
            }

            // ---- Deauth ----
            if (deauthing) {
                ValkyrieCard(border = Valkyrie.crit.copy(alpha = 0.4f)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Eyebrow("DEAUTH ACTIVE")
                            Spacer(Modifier.weight(1f))
                            Pill("$deauthCount sent", Valkyrie.crit, Valkyrie.crit.copy(alpha = 0.15f), dot = true)
                        }
                        SecButton("Stop", Modifier.fillMaxWidth()) { send(ValkyrieWps.STOP) }
                    }
                }
            }

            // ---- Probe Sniff ----
            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Eyebrow("PROBE SNIFF")
                        Spacer(Modifier.weight(1f))
                        if (probing) Pill("Sniffing", Valkyrie.violet, Valkyrie.violetDim, dot = true)
                        else if (probes.isNotEmpty()) Text("${probes.size} probes", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecButton(if (probing) "Sniffing…" else "Start Probes", Modifier.weight(1f),
                            accent = !probing, enabled = !probing) { send(ValkyrieWps.probe()) }
                        if (probing) SecButton("Stop", Modifier.weight(1f)) { send(ValkyrieWps.STOP) }
                    }
                    if (probes.isNotEmpty()) {
                        val unique = probes.distinctBy { it.mac + it.ssid }.sortedByDescending { it.rssi }
                        unique.take(20).forEach { p ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                Text(p.mac, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 10.sp, modifier = Modifier.weight(1f))
                                Text(p.ssid.ifEmpty { "—" }, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp)
                                Spacer(Modifier.width(8.dp))
                                Text("${p.rssi}dBm", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.sp)
                            }
                        }
                        if (unique.size > 20) Text("… and ${unique.size - 20} more", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.sp)
                    }
                }
            }

            // ---- Beacon Flood ----
            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Eyebrow("BEACON FLOOD")
                        Spacer(Modifier.weight(1f))
                        if (beaconing) Pill("Flooding", Valkyrie.crit, Valkyrie.crit.copy(alpha = 0.15f), dot = true)
                    }
                    OutlinedTextField(beaconSsid, { beaconSsid = it }, Modifier.fillMaxWidth(),
                        label = { Text("SSID to add", fontSize = 10.sp) },
                        textStyle = TextStyle(fontFamily = ValkyrieMono, fontSize = 12.sp, color = Valkyrie.fg),
                        singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecButton("Add SSID", Modifier.weight(1f), enabled = beaconSsid.isNotBlank()) {
                            send(ValkyrieWps.beaconAdd(beaconSsid.trim())); beaconSsid = ""
                        }
                        SecButton("Clear", Modifier.weight(1f)) { send(ValkyrieWps.BEACON_CLEAR) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecButton(if (beaconing) "Flooding…" else "Start Flood", Modifier.weight(1f),
                            accent = !beaconing, enabled = !beaconing) { send(ValkyrieWps.beaconGo()) }
                        if (beaconing) SecButton("Stop", Modifier.weight(1f)) { send(ValkyrieWps.STOP) }
                    }
                    Text("Broadcasts fake SSIDs. Authorized testing only.", color = Valkyrie.faint, fontSize = 9.5.sp)
                }
            }

            // ---- WPS Push-Button ----
            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Eyebrow("WPS PUSH-BUTTON")
                    Text("Tries WPS PBC enrollment with any AP in range that has PBC active. Press the WPS button on the target router, then tap below within 2 minutes.",
                        color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.sp)
                    SecButton("WPS PBC Enroll", Modifier.fillMaxWidth(), accent = true) {
                        send(ValkyrieWps.WPS_PBC)
                    }
                }
            }

            // ---- Raw Console ----
            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Eyebrow("CONSOLE")
                    OutlinedTextField(raw, { raw = it }, Modifier.fillMaxWidth(),
                        placeholder = { Text("raw command…", fontSize = 11.sp) },
                        textStyle = TextStyle(fontFamily = ValkyrieMono, fontSize = 11.sp, color = Valkyrie.fg),
                        singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecButton("Send", Modifier.weight(1f), accent = true, enabled = raw.isNotBlank()) {
                            send(raw.trim()); raw = ""
                        }
                        SecButton("STOP", Modifier.weight(1f)) { send(ValkyrieWps.STOP) }
                        SecButton("Clear", Modifier.weight(1f)) { lines.clear() }
                    }
                    Box(
                        Modifier.fillMaxWidth().heightIn(max = 240.dp)
                            .clip(RoundedCornerShape(8.dp)).background(Valkyrie.screen)
                            .verticalScroll(rememberScrollState()).padding(8.dp)
                    ) {
                        Text(
                            lines.takeLast(80).joinToString("\n"),
                            color = Valkyrie.phos, fontFamily = ValkyrieMono, fontSize = 9.sp, lineHeight = 13.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ApRow(ap: ValkyrieWps.Ap, wps: Boolean, onDeauth: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(ap.ssid, color = if (wps) Valkyrie.live else Valkyrie.fg, fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text("${ap.bssid} · ch${ap.channel} · ${ap.auth}", color = Valkyrie.muted,
                fontFamily = ValkyrieMono, fontSize = 9.sp)
        }
        Spacer(Modifier.width(6.dp))
        Text("${ap.rssi}", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.sp)
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier.clip(RoundedCornerShape(6.dp)).background(Valkyrie.crit.copy(alpha = 0.12f))
                .border(1.dp, Valkyrie.crit.copy(alpha = 0.3f), RoundedCornerShape(6.dp))
                .clickable { onDeauth() }.padding(horizontal = 8.dp, vertical = 4.dp),
        ) { Text("Deauth", color = Valkyrie.crit, fontFamily = ValkyrieMono, fontSize = 9.sp) }
    }
}
