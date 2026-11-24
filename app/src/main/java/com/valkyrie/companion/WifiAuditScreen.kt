package com.valkyrie.companion

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalContext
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

private fun riskColor(r: WifiAudit.Risk): androidx.compose.ui.graphics.Color = when (r) {
    WifiAudit.Risk.OPEN, WifiAudit.Risk.WEP -> Valkyrie.crit
    WifiAudit.Risk.WPS, WifiAudit.Risk.WPA_TKIP -> Valkyrie.warn
    WifiAudit.Risk.OK -> Valkyrie.live
}

private fun riskLabel(r: WifiAudit.Risk): String = when (r) {
    WifiAudit.Risk.OPEN -> "OPEN"
    WifiAudit.Risk.WEP -> "WEP"
    WifiAudit.Risk.WPS -> "WPS ON"
    WifiAudit.Risk.WPA_TKIP -> "WPA/TKIP"
    WifiAudit.Risk.OK -> "OK"
}

/**
 * Blue-team WiFi Security Auditor. Audits the networks the phone can see (yours + neighbours') for
 * weak security via [WifiAudit] — open, WEP, WPS-on, WPA/TKIP. Read-only; nothing is transmitted.
 */
@Composable
fun WifiAuditScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scanner = remember { WifiBandScanner(ctx) }
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) permLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION) }

    var rows by remember { mutableStateOf<List<WifiAudit.ScanRow>>(emptyList()) }
    DisposableEffect(granted) {
        var stop: (() -> Unit)? = null
        if (granted) stop = scanner.start { rows = scanner.auditRows() }
        onDispose { stop?.invoke() }
    }
    LaunchedEffect(granted) {
        while (granted && isActive) { scanner.requestScan(); delay(12_000); rows = scanner.auditRows() }
    }

    val findings = WifiAudit.audit(rows)
    val crit = findings.count { WifiAudit.isCritical(it.risk) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("WiFi Security Auditor", "WEAK NETWORK SCAN", onClose) {
            if (rows.isNotEmpty()) {
                if (crit > 0) Pill("$crit critical", Valkyrie.crit, Valkyrie.amberDim, dot = true)
                else if (findings.isNotEmpty()) Pill("${findings.size} warn", Valkyrie.warn, Valkyrie.amberDim)
                else Pill("clean", Valkyrie.live, Valkyrie.liveDim)
            }
        }

        if (!granted) {
            ValkyrieCard(border = Valkyrie.warn.copy(alpha = 0.5f)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Location needed", color = Valkyrie.warn, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text("Android gates WiFi scan results behind location permission. Used only to read the APs around you.",
                        color = Valkyrie.muted, fontSize = 12.sp, lineHeight = 16.sp)
                    SecButton("Grant location", accent = true) { permLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION) }
                }
            }
        }

        ValkyrieCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (findings.isEmpty() && rows.isNotEmpty()) "All networks look modern" else "${findings.size} weak network(s)",
                    color = if (crit > 0) Valkyrie.crit else if (findings.isNotEmpty()) Valkyrie.warn else Valkyrie.live,
                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                )
                Text("${rows.size} APs scanned", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp)
            }
        }

        findings.forEach { f ->
            val col = riskColor(f.risk)
            ValkyrieCard(border = col.copy(alpha = 0.5f)) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(riskLabel(f.risk), color = col, fontFamily = ValkyrieMono, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        Spacer(Modifier.width(8.dp))
                        Text(f.ssid, color = Valkyrie.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
                        Text("${f.rssi}", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
                    }
                    Text(f.detail, color = Valkyrie.muted, fontSize = 11.5.sp, lineHeight = 15.sp)
                    Text(f.bssid, color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.sp)
                }
            }
        }

        if (findings.isEmpty() && rows.isNotEmpty()) {
            ValkyrieCard { Text("Every network in range advertises WPA2 or WPA3 with a modern cipher and no WPS. Nothing to flag.", color = Valkyrie.faint, fontSize = 11.sp, lineHeight = 15.sp) }
        }
    }
}
