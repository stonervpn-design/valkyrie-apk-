package com.valkyrie.companion

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import java.util.Collections

private const val BT_MIN_PERSIST = 120_000L // 2 min near you before a device counts
private const val BT_MIN_MOVE = 80.0        // metres moved with an unknown device

/**
 * Blue-team BLE Tracker Watch. Accumulates GPS-tagged BLE sightings while you move and runs
 * [BleTracker.followers] to surface devices behaving like a personal tracker — a known AirTag/Tile/
 * SmartTag that persists, or an unknown device that stayed with you across distance. Your own
 * accessories show up too, so results are presented to judge, not as a verdict.
 */
@Composable
fun BleTrackerScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scanner = remember { BleBandScanner(ctx) }
    val gps = remember { PhoneGps(ctx) }
    val sightings = remember { Collections.synchronizedList(ArrayList<BleTracker.Sighting>()) }

    val needed = buildList {
        if (Build.VERSION.SDK_INT >= 31) { add(Manifest.permission.BLUETOOTH_SCAN); add(Manifest.permission.BLUETOOTH_CONNECT) }
        add(Manifest.permission.ACCESS_FINE_LOCATION)
    }
    fun hasAll() = needed.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
    var granted by remember { mutableStateOf(hasAll()) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted = hasAll() }

    var running by remember { mutableStateOf(false) }
    var followers by remember { mutableStateOf<List<BleTracker.Follower>>(emptyList()) }
    var deviceCount by remember { mutableIntStateOf(0) }
    var startedMs by remember { mutableLongStateOf(0L) }
    var elapsedS by remember { mutableIntStateOf(0) }

    DisposableEffect(running, granted) {
        var stopScan: (() -> Unit)? = null
        var stopGps: (() -> Unit)? = null
        if (running && granted) {
            stopGps = gps.start { }
            stopScan = scanner.startSightings { raw ->
                val loc = gps.last
                sightings.add(
                    BleTracker.Sighting(
                        raw.addr, raw.name, raw.serviceUuids, raw.manufacturerIds, raw.rssi,
                        System.currentTimeMillis(), loc?.latitude, loc?.longitude,
                    ),
                )
                if (sightings.size > 8000) synchronized(sightings) { while (sightings.size > 8000) sightings.removeAt(0) }
            }
        }
        onDispose { stopScan?.invoke(); stopGps?.invoke() }
    }

    LaunchedEffect(running) {
        while (running && isActive) {
            val snap = synchronized(sightings) { ArrayList(sightings) }
            followers = BleTracker.followers(snap, BT_MIN_PERSIST, BT_MIN_MOVE)
            deviceCount = snap.distinctBy { it.addr }.size
            elapsedS = if (startedMs > 0) ((System.currentTimeMillis() - startedMs) / 1000).toInt() else 0
            delay(2000)
        }
    }

    fun toggle() {
        if (running) { running = false; return }
        if (!granted) { permLauncher.launch(needed.toTypedArray()); return }
        synchronized(sightings) { sightings.clear() }
        followers = emptyList(); deviceCount = 0
        startedMs = System.currentTimeMillis(); running = true
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("BLE Tracker Watch", "IS SOMETHING FOLLOWING YOU", onClose) {
            if (running) Pill("scanning", Valkyrie.live, Valkyrie.liveDim, dot = true)
        }

        val alert = followers.isNotEmpty()
        ValkyrieCard(border = if (alert) Valkyrie.warn.copy(alpha = 0.6f) else Valkyrie.line) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (alert) "⚠ ${followers.size} device(s) staying with you" else if (running) "Watching…" else "Not scanning",
                    color = if (alert) Valkyrie.warn else if (running) Valkyrie.live else Valkyrie.muted,
                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                )
                Text("$deviceCount devices seen · ${elapsedS}s · GPS ${if (gps.available()) "on" else "off"}",
                    color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp)
                Text("Walk around for a few minutes. Your own AirPods / tags appear too — look for a tracker you don't recognise that moved with you.",
                    color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.sp)
                SecButton(if (running) "■ Stop" else "▶ Start scanning", Modifier.fillMaxWidth(), accent = !running) { toggle() }
            }
        }

        if (followers.isEmpty() && running) {
            ValkyrieCard { Text("Nothing is following you yet — keep moving so the detector can tell a passer-by from a tail.", color = Valkyrie.faint, fontSize = 11.sp, lineHeight = 15.sp) }
        }

        followers.forEach { f ->
            val col = if (f.known) Valkyrie.warn else Valkyrie.info
            ValkyrieCard(border = col.copy(alpha = 0.5f)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(BleTracker.typeName(f.type), color = col, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        if (f.known) Pill("known tag", Valkyrie.warn, Valkyrie.amberDim)
                    }
                    f.name?.let { Text(it, color = Valkyrie.fg, fontSize = 12.sp) }
                    Text(f.addr, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
                    Row {
                        Text("${f.persistMs / 60_000} min near you", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
                        Spacer(Modifier.width(10.dp))
                        Text("moved %.0f m".format(f.movedMeters), color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
                        Spacer(Modifier.width(10.dp))
                        Text("${f.minRssi}…${f.maxRssi} dBm", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
                    }
                }
            }
        }
    }
}
