package com.valkyrie.companion

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.valkyrie.companion.ui.Eyebrow
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Purple-team Engagement Report. Runs a WiFi assessment (WiFi Auditor + Evil-Twin Watch) and an
 * optional LAN host scan, then rolls the findings into a shareable Markdown report via
 * [EngagementReport]. Pure phone.
 */
@Composable
fun EngagementReportScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val scanner = remember { WifiBandScanner(ctx) }
    val self = remember { localIpv4(ctx) }

    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }

    var wifi by remember { mutableStateOf<List<WifiAudit.Finding>>(emptyList()) }
    var twins by remember { mutableStateOf<List<EvilTwin.Finding>>(emptyList()) }
    var ssidCount by remember { mutableIntStateOf(0) }
    var ranWifi by remember { mutableStateOf(false) }
    val hosts = remember { mutableStateListOf<LanScan.Host>() }
    var lanBusy by remember { mutableStateOf(false) }
    var lanProgress by remember { mutableStateOf(0 to 0) }

    DisposableEffect(Unit) {
        var stop: (() -> Unit)? = null
        if (granted) stop = scanner.start { }
        onDispose { stop?.invoke() }
    }

    fun runWifi() {
        if (!granted) { permLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION); return }
        scanner.requestScan()
        val rows = scanner.auditRows()
        ssidCount = rows.size
        wifi = WifiAudit.audit(rows)
        twins = EvilTwin.analyze(scanner.securityObservations(), etLoad(ctx).mapValues { it.value.toSet() })
        ranWifi = true
    }

    fun runLan() {
        val s = self ?: return
        if (lanBusy) return
        hosts.clear(); lanBusy = true
        val targets = LanScan.hostsForCidr(s.first, s.second)
        scope.launch {
            withContext(Dispatchers.Default) {
                LanScan.scan(targets, onProgress = { d, t -> lanProgress = d to t },
                    onHost = { h -> scope.launch { if (hosts.none { it.ip == h.ip }) hosts.add(h) } })
            }
            hosts.sortBy { LanScan.ipToInt(it.ip) ?: 0 }
            lanBusy = false
        }
    }

    val subnet = self?.let { "${it.first}/${it.second}" }
    val report = EngagementReport.build("Valkyrie Security Assessment", System.currentTimeMillis(), ssidCount, subnet, wifi, twins, hosts.toList())

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Engagement Report", "ASSESSMENT · SHARE", onClose)

        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Run a WiFi assessment and an optional LAN scan, then share a Markdown report of the findings.",
                    color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecButton(if (ranWifi) "Re-run WiFi" else "Run WiFi assessment", Modifier.weight(1f), accent = !ranWifi) { runWifi() }
                    SecButton(if (lanBusy) "${lanProgress.first}/${lanProgress.second}" else "+ Scan LAN", Modifier.weight(1f), enabled = self != null && !lanBusy) { runLan() }
                }
                val crit = wifi.count { WifiAudit.isCritical(it.risk) }
                Text("$ssidCount APs · ${wifi.size} weak ($crit critical) · ${twins.size} rogue-AP · ${hosts.size} hosts",
                    color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp)
                SecButton("Share report (.md)", Modifier.fillMaxWidth(), accent = ranWifi, enabled = ranWifi) {
                    Sharing.share(ctx, "valkyrie_assessment.md", report, "text/markdown")
                }
            }
        }

        if (ranWifi) {
            ValkyrieCard {
                Column {
                    Eyebrow("REPORT PREVIEW")
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Valkyrie.screen).padding(10.dp)) {
                        Text(report.take(1600), color = Valkyrie.phos, fontFamily = ValkyrieMono, fontSize = 9.5.sp, lineHeight = 13.sp)
                    }
                }
            }
        }
    }
}
