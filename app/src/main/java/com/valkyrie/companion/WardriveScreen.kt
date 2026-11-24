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
import androidx.compose.runtime.mutableStateMapOf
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

/**
 * Red-team phone-side Wardrive. Pairs each AP the phone's WiFi radio sees with its GPS fix and folds
 * it through [Wardrive] into a live, de-duplicated map of BSSID -> strongest-sighting location.
 * Exports standard WiGLE pre-SQL CSV (import at wigle.net) and KML. Pure phone — no BFFB needed
 * (the board's own on-SD `wardrive` is in the Marauder console if you want the dual-band version).
 */
@Composable
fun WardriveScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scanner = remember { WifiBandScanner(ctx) }
    val gps = remember { PhoneGps(ctx) }
    val spots = remember { mutableStateMapOf<String, Wardrive.Spot>() }

    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var running by remember { mutableStateOf(false) }

    DisposableEffect(running, granted) {
        var stopGps: (() -> Unit)? = null
        if (running && granted) stopGps = gps.start { }
        onDispose { stopGps?.invoke() }
    }

    LaunchedEffect(running, granted) {
        while (running && granted && isActive) {
            scanner.requestScan()
            val loc = gps.last
            if (loc != null) {
                scanner.currentAps().forEach { ap ->
                    val ch = BandScan.freqToChannel(ap.freqMhz)
                    val band = BandScan.bandOf(ap.freqMhz)
                    if (ch != null && band != null && ap.bssid.isNotBlank()) {
                        Wardrive.merge(spots, ap.bssid, ap.ssid, ch, band, ap.rssi, loc.latitude, loc.longitude, System.currentTimeMillis())
                    }
                }
            }
            delay(3000)
        }
    }

    fun toggle() {
        if (running) { running = false; return }
        if (!granted) { permLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION); return }
        running = true
    }

    val list = spots.values.sortedByDescending { it.bestRssi }
    val g24 = list.count { it.band == BandScan.Band.GHZ24 }
    val g5 = list.count { it.band == BandScan.Band.GHZ5 }
    val hasFix = gps.last != null

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Wardrive", "GPS WIFI SURVEY", onClose) {
            if (running) Pill("logging", Valkyrie.live, Valkyrie.liveDim, dot = true)
        }

        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row {
                    Text("${list.size} APs", color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(12.dp))
                    Text("2.4G $g24", color = Valkyrie.live, fontFamily = ValkyrieMono, fontSize = 11.sp)
                    Spacer(Modifier.width(8.dp))
                    Text("5G $g5", color = Valkyrie.violet, fontFamily = ValkyrieMono, fontSize = 11.sp)
                    Spacer(Modifier.weight(1f))
                    Text(if (hasFix) "GPS fix" else "waiting for GPS", color = if (hasFix) Valkyrie.live else Valkyrie.warn, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
                }
                if (running && !hasFix) {
                    Text("No GPS fix yet — step outside / wait a moment. APs are only logged once a fix lands.",
                        color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.sp)
                }
                SecButton(if (running) "■ Stop logging" else "▶ Start wardrive", Modifier.fillMaxWidth(), accent = !running) { toggle() }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecButton("Export WiGLE CSV", Modifier.weight(1f), enabled = list.isNotEmpty()) {
                        Sharing.share(ctx, "valkyrie_wardrive.csv", Wardrive.wigleCsv(list, WhatsNew.VERSION), "text/csv")
                    }
                    SecButton("Export KML", Modifier.weight(1f), enabled = list.isNotEmpty()) {
                        Sharing.share(ctx, "valkyrie_wardrive.kml", Wardrive.kml(list), "application/vnd.google-earth.kml+xml")
                    }
                }
            }
        }

        if (list.isNotEmpty()) {
            ValkyrieCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Eyebrow("LOGGED APs")
                    list.take(200).forEach { s ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("CH${s.channel}", color = if (s.band == BandScan.Band.GHZ5) Valkyrie.violet else Valkyrie.live,
                                fontFamily = ValkyrieMono, fontSize = 10.sp, modifier = Modifier.width(46.dp))
                            Column(Modifier.weight(1f)) {
                                Text(if (s.ssid.isBlank()) "(hidden)" else s.ssid, color = Valkyrie.fg, fontSize = 12.sp, maxLines = 1)
                                Text(s.bssid, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 9.5.sp)
                            }
                            Text("${s.bestRssi}", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
                            Spacer(Modifier.width(8.dp))
                            Text("×${s.count}", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.sp)
                        }
                    }
                    if (list.size > 200) Text("+ ${list.size - 200} more (all exported)", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.sp)
                }
            }
        }
    }
}
