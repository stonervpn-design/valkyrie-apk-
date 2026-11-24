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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.Pill
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun WifiAnalyzerScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val wifi = remember { runCatching { WifiBandScanner(ctx) }.getOrNull() }
    fun has() = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(has()) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = has() }
    var rows by remember { mutableStateOf<List<WifiAudit.ScanRow>>(emptyList()) }

    LaunchedEffect(granted) {
        if (!granted) return@LaunchedEffect
        while (isActive) {
            wifi?.requestScan()
            rows = wifi?.auditRows()?.sortedByDescending { it.rssi } ?: emptyList()
            delay(4000)
        }
    }

    // 2.4 GHz channel occupancy (count + strongest per channel 1..13)
    val ch24 = IntArray(14); val best24 = IntArray(14) { -127 }
    rows.forEach { val c = BandScan.freqToChannel(it.freqMhz) ?: -1; if (c in 1..13) { ch24[c]++; if (it.rssi > best24[c]) best24[c] = it.rssi } }
    val leastBusy = (1..11).minByOrNull { ch24[it] + ch24.getOrElse(it - 1) { 0 } + ch24.getOrElse(it + 1) { 0 } } ?: 1
    // 5 GHz occupancy (channel -> count, strongest)
    val ch5 = sortedMapOf<Int, Int>(); val best5 = HashMap<Int, Int>()
    rows.forEach { val c = BandScan.freqToChannel(it.freqMhz) ?: -1; if (c >= 32) { ch5[c] = (ch5[c] ?: 0) + 1; best5[c] = maxOf(best5[c] ?: -127, it.rssi) } }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("WiFi Analyzer", "CHANNELS · SIGNAL · SECURITY", onClose) {
            Pill("${rows.size} AP", Valkyrie.live, Valkyrie.liveDim, dot = true)
        }
        if (!granted) {
            ValkyrieCard { Column { Text("Location permission is needed to list WiFi.", color = Valkyrie.fg, fontSize = 12.sp); Spacer(Modifier.height(8.dp)); SecButton("Grant", Modifier.fillMaxWidth(), accent = true) { perm.launch(Manifest.permission.ACCESS_FINE_LOCATION) } } }
            return@Column
        }
        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("2.4 GHz channel occupancy", color = Valkyrie.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                for (c in 1..13) {
                    val n = ch24[c]
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("%2d".format(c), color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp, modifier = Modifier.width(22.dp))
                        Box(Modifier.weight(1f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(Valkyrie.surface2)) {
                            if (n > 0) Box(Modifier.fillMaxWidth((n / 6f).coerceIn(0.08f, 1f)).height(14.dp).clip(RoundedCornerShape(7.dp))
                                .background(if (c == leastBusy) Valkyrie.live else Valkyrie.amber))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(if (n > 0) "$n · ${best24[c]}dBm" else "—", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 9.5.sp, modifier = Modifier.width(78.dp))
                    }
                }
                Text("Least congested 2.4 GHz channel: $leastBusy", color = Valkyrie.live, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
            }
        }
        if (ch5.isNotEmpty()) ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("5 GHz channels in use", color = Valkyrie.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                ch5.forEach { (c, n) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("%3d".format(c), color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp, modifier = Modifier.width(30.dp))
                        Box(Modifier.weight(1f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(Valkyrie.surface2)) {
                            Box(Modifier.fillMaxWidth((n / 4f).coerceIn(0.1f, 1f)).height(14.dp).clip(RoundedCornerShape(7.dp)).background(Valkyrie.violet))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text("$n · ${best5[c]}dBm", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 9.5.sp, modifier = Modifier.width(78.dp))
                    }
                }
            }
        }
        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("Access points (${rows.size})", color = Valkyrie.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                rows.take(40).forEach { r ->
                    val ch = BandScan.freqToChannel(r.freqMhz) ?: 0
                    val band = Surveillance.wifiBand(r.freqMhz)
                    val sec = Surveillance.wifiSecurity(r.capabilities)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.ssid.ifBlank { "<hidden>" }, color = Valkyrie.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text("${r.bssid} · ch $ch · $band · $sec", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 9.5.sp)
                        }
                        Text("${r.rssi}", color = if (r.rssi > -60) Valkyrie.live else if (r.rssi > -75) Valkyrie.amber else Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
