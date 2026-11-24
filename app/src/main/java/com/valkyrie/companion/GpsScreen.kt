package com.valkyrie.companion

import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.Pill

@Composable
fun GpsScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val gps = remember { PhoneGps(ctx) }
    val clip: ClipboardManager = LocalClipboardManager.current
    fun has() = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(has()) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = has() }
    var loc by remember { mutableStateOf<Location?>(null) }
    var recording by remember { mutableStateOf(false) }
    val track = remember { androidx.compose.runtime.mutableStateListOf<Triple<Double, Double, Long>>() }

    DisposableEffect(granted) {
        var stop: (() -> Unit)? = null
        if (granted) stop = gps.start { l ->
            loc = l
            if (recording) {
                val last = track.lastOrNull()
                val moved = last?.let { BleTracker.haversineMeters(it.first, it.second, l.latitude, l.longitude) } ?: 999.0
                if (moved >= 3.0) track.add(Triple(l.latitude, l.longitude, System.currentTimeMillis()))
            }
        }
        onDispose { stop?.invoke() }
    }

    val trackDist = run {
        var d = 0.0
        for (i in 1 until track.size) d += BleTracker.haversineMeters(track[i - 1].first, track[i - 1].second, track[i].first, track[i].second)
        d
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("GPS Tools", "LOCATION · FIX · SHARE", onClose) {
            Pill(if (loc != null) "fix" else "no fix", if (loc != null) Valkyrie.live else Valkyrie.faint, if (loc != null) Valkyrie.liveDim else Valkyrie.surface2, dot = loc != null)
        }
        if (!granted) {
            ValkyrieCard { Column { Text("Location permission is needed.", color = Valkyrie.fg, fontSize = 12.sp); SecButton("Grant", Modifier.fillMaxWidth().padding(top = 8.dp), accent = true) { perm.launch(Manifest.permission.ACCESS_FINE_LOCATION) } } }
            return@Column
        }
        val l = loc
        if (l == null) {
            ValkyrieCard { Text("Acquiring GPS fix… (go near a window / outdoors)", color = Valkyrie.faint, fontSize = 12.sp) }
        } else {
            val coords = "%.6f, %.6f".format(l.latitude, l.longitude)
            ValkyrieCard(border = Valkyrie.live.copy(alpha = 0.5f)) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(coords, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    row("Accuracy", if (l.hasAccuracy()) "±%.0f m".format(l.accuracy) else "—")
                    row("Altitude", if (l.hasAltitude()) "%.0f m".format(l.altitude) else "—")
                    row("Speed", if (l.hasSpeed()) "%.1f m/s (%.0f km/h)".format(l.speed, l.speed * 3.6) else "—")
                    row("Bearing", if (l.hasBearing()) "%.0f°".format(l.bearing) else "—")
                    row("Provider", l.provider ?: "—")
                    SecButton("Copy coordinates", Modifier.fillMaxWidth().padding(top = 4.dp)) { clip.setText(AnnotatedString(coords)) }
                    SecButton("Copy maps link", Modifier.fillMaxWidth()) { clip.setText(AnnotatedString("https://maps.google.com/?q=${l.latitude},${l.longitude}")) }
                }
            }
            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    androidx.compose.foundation.layout.Row {
                        Text("Track: ${track.size} pts · %.0f m".format(trackDist), color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth(0.6f))
                    }
                    SecButton(if (recording) "■ Stop recording" else "▶ Record track", Modifier.fillMaxWidth(), accent = !recording) { recording = !recording }
                    if (track.isNotEmpty()) {
                        SecButton("Copy track (CSV)") { clip.setText(AnnotatedString("lat,lon,epoch_ms\n" + track.joinToString("\n") { "%.6f,%.6f,%d".format(it.first, it.second, it.third) })) }
                        SecButton("Clear track") { track.clear() }
                    }
                }
            }
            ValkyrieCard { Text("Live GPS + track recorder — geotag a detection, log a site-survey, or record a route (points ≥3 m apart). Export as CSV. Coordinates are never sent anywhere.", color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.sp) }
        }
    }
}

@Composable
private fun row(k: String, v: String) {
    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth()) {
        Text(k, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp, modifier = Modifier.fillMaxWidth(0.4f))
        Text(v, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 11.sp)
    }
}
