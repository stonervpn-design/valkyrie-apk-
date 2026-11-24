package com.valkyrie.companion

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.valkyrie.companion.ui.Eyebrow
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.Pill
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun WpsBruteScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scanner = remember { WifiBandScanner(ctx) }
    var rows by remember { mutableStateOf<List<WifiAudit.ScanRow>>(emptyList()) }

    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }

    DisposableEffect(Unit) {
        var stop: (() -> Unit)? = null
        if (granted) stop = scanner.start { rows = scanner.auditRows() }
        onDispose { stop?.invoke() }
    }
    LaunchedEffect(granted) {
        while (granted && isActive) { scanner.requestScan(); delay(12_000); rows = scanner.auditRows() }
    }

    val wpsNets = rows.filter { "WPS" in it.capabilities.uppercase() && it.ssid.isNotBlank() }

    var selected by remember { mutableStateOf<WpsBrute.Target?>(null) }
    var session by remember { mutableStateOf<WpsBrute.Session?>(null) }
    var tool by remember { mutableStateOf("reaver") }
    var iface by remember { mutableStateOf("wlan0mon") }
    var reaverOut by remember { mutableStateOf("") }
    var parseResult by remember { mutableStateOf("") }
    var copied by remember { mutableStateOf(false) }

    fun selectNet(row: WifiAudit.ScanRow) {
        val t = WpsBrute.Target(row.bssid, row.ssid, row.freqMhz.let {
            when {
                it in 2412..2472 -> (it - 2407) / 5
                it == 2484 -> 14
                it in 5170..5825 -> (it - 5000) / 5
                else -> 0
            }
        }, row.rssi)
        selected = t
        session = WpsBrute.createSession(t)
        copied = false
    }

    fun parseOutput() {
        if (reaverOut.isBlank()) { parseResult = "Paste reaver/bully output to track progress."; return }
        val lines = reaverOut.lines()
        val s = session ?: return

        for (line in lines) {
            WpsBrute.parseSuccess(line)?.let { (pin, psk) ->
                if (pin.isNotBlank() || psk.isNotBlank()) {
                    s.found = pin.ifBlank { null }
                    parseResult = buildString {
                        if (pin.isNotBlank()) append("PIN FOUND: $pin")
                        if (psk.isNotBlank()) { if (isNotEmpty()) append(" — "); append("PSK: $psk") }
                    }
                    session = s.copy()
                    return
                }
            }
            WpsBrute.parseLock(line)?.let { secs ->
                s.locked = true; s.lockSeconds = secs
            }
            WpsBrute.parseProgress(line)?.let { prog ->
                s.tried = prog.attempt; s.locked = false
            }
        }
        val pct = "%1.1f".format(s.progress * 100)
        parseResult = "Attempt ${s.tried}/${WpsBrute.TOTAL_ATTEMPTS} ($pct%) — ${s.remaining} PINs remaining"
        if (s.locked) parseResult += " — AP LOCKED (${s.lockSeconds}s wait)"
        session = s.copy()
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("WPS PIN Brute", "ONLINE · REAVER", onClose) {
            if (session?.found != null) Pill("found", Valkyrie.live, Valkyrie.liveDim, dot = true)
            else if (session?.locked == true) Pill("locked", Valkyrie.amber, Valkyrie.amberDim, dot = true)
        }

        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Online WPS PIN brute-force via reaver/bully. The phone generates the optimal PIN list and commands — run them on NetHunter/Kali (monitor-mode required). Android cannot send WPS enrollment requests natively. Authorised testing only.",
                    color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.sp)
                if (!granted) {
                    SecButton("Grant WiFi scan", Modifier.fillMaxWidth(), accent = true) {
                        permLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                    }
                }
            }
        }

        if (granted) ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Eyebrow("NEARBY WPS NETWORKS")
                if (rows.isEmpty()) {
                    Text("Scanning…", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
                } else if (wpsNets.isEmpty()) {
                    Text("No WPS-enabled APs in range.", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
                } else {
                    wpsNets.sortedByDescending { it.rssi }.forEach { net ->
                        val isSel = selected?.bssid == net.bssid
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSel) Valkyrie.liveDim else Valkyrie.screen)
                                .border(1.dp, if (isSel) Valkyrie.live else Valkyrie.screen, RoundedCornerShape(8.dp))
                                .clickable { selectNet(net) }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(net.ssid, color = if (isSel) Valkyrie.live else Valkyrie.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text(net.bssid, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 9.sp, maxLines = 1)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text("${net.rssi} dBm", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp)
                        }
                    }
                }
            }
        }

        if (selected != null && session != null) {
            val s = session!!
            val t = selected!!

            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Eyebrow("SESSION: ${t.ssid}")
                    Text("~${WpsBrute.TOTAL_ATTEMPTS} effective attempts · defaults first · ch${t.channel} · ${t.signal} dBm",
                        color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp)
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(Valkyrie.screen)) {
                        Box(Modifier.fillMaxWidth(s.progress).clip(RoundedCornerShape(4.dp)).background(
                            if (s.found != null) Valkyrie.live else if (s.locked == true) Valkyrie.amber else Valkyrie.violet
                        ).padding(vertical = 3.dp)) {}
                    }
                    Text(
                        if (s.found != null) "PIN FOUND: ${s.found}" +
                            if (Pixiewps.pinValid(s.found!!)) " (checksum OK)" else ""
                        else "Tried ${s.tried}/${WpsBrute.TOTAL_ATTEMPTS} · ${s.remaining} remaining" +
                            if (s.locked == true) " · LOCKED (${s.lockSeconds}s)" else "",
                        color = if (s.found != null) Valkyrie.live else Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp,
                    )
                }
            }

            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Eyebrow("COMMAND BUILDER")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecButton("reaver", Modifier.weight(1f), accent = tool == "reaver") { tool = "reaver" }
                        SecButton("bully", Modifier.weight(1f), accent = tool == "bully") { tool = "bully" }
                    }
                    OutlinedTextField(iface, { iface = it }, Modifier.fillMaxWidth(),
                        label = { Text("Interface", fontSize = 10.sp) },
                        textStyle = TextStyle(fontFamily = ValkyrieMono, fontSize = 11.sp, color = Valkyrie.fg), singleLine = true)

                    Text("1. Setup monitor mode:", color = Valkyrie.faint, fontSize = 10.sp)
                    WpsBrute.monitorCmds(iface.replace("mon", "")).forEach { cmd ->
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(Valkyrie.screen).padding(8.dp)) {
                            Text(cmd, color = Valkyrie.phos, fontFamily = ValkyrieMono, fontSize = 9.5.sp)
                        }
                    }

                    Text("2. Run the brute:", color = Valkyrie.faint, fontSize = 10.sp)
                    val fullCmd = if (tool == "reaver") WpsBrute.reaverCmd(t, iface = iface)
                        else WpsBrute.bullyCmd(t, iface = iface)
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(Valkyrie.screen)
                            .clickable { clipboard.setText(AnnotatedString(fullCmd)); copied = true }.padding(8.dp)
                    ) {
                        Text(fullCmd, color = Valkyrie.live, fontFamily = ValkyrieMono, fontSize = 9.5.sp)
                    }
                    Text(if (copied) "Copied!" else "Tap command to copy",
                        color = if (copied) Valkyrie.live else Valkyrie.muted, fontSize = 9.sp)

                    Text("reaver -vv auto-tries all 11k PINs. To force a specific PIN: add -p <pin>.",
                        color = Valkyrie.faint, fontSize = 9.5.sp, lineHeight = 13.sp)

                    Text("Try defaults first (-p flag):", color = Valkyrie.faint, fontSize = 10.sp)
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(Valkyrie.screen).padding(8.dp)) {
                        Text(s.defaults.joinToString(" · "), color = Valkyrie.violet, fontFamily = ValkyrieMono, fontSize = 9.sp)
                    }

                    Text("Worst-case: ${WpsBrute.estimateTime(s.remaining, 3f)} at 3s/attempt (typical)",
                        color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 9.5.sp)
                }
            }

            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Eyebrow("TRACK PROGRESS")
                    Text("Paste reaver/bully output here to track the session. It auto-detects PINs found, lock-outs, and attempt counts.",
                        color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.sp)
                    OutlinedTextField(reaverOut, { reaverOut = it }, Modifier.fillMaxWidth(),
                        label = { Text("Paste reaver output", fontSize = 10.sp) },
                        placeholder = { Text("[+] Trying pin 12345670 (attempt 1/11000, 0.01%)", fontSize = 9.sp) },
                        textStyle = TextStyle(fontFamily = ValkyrieMono, fontSize = 9.5.sp, color = Valkyrie.fg),
                        minLines = 3, maxLines = 6)
                    SecButton("Parse output", Modifier.fillMaxWidth(), accent = true) { parseOutput() }
                    if (parseResult.isNotBlank()) {
                        Text(parseResult, color = if (session?.found != null) Valkyrie.live else Valkyrie.muted,
                            fontFamily = ValkyrieMono, fontSize = 10.sp, lineHeight = 14.sp)
                    }
                }
            }
        }
    }
}
