package com.valkyrie.companion

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.Pill

private data class Beacon(val addr: String, val kind: String, val id: String, val detail: String, val rssi: Int)

/** iBeacon / Eddystone / AltBeacon decoder — names and decodes the beacon frames nearby. */
@Composable
fun BeaconScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scanner = remember { BleBandScanner(ctx) }
    val beacons = remember { mutableStateMapOf<String, Beacon>() }

    val needed = buildList {
        if (Build.VERSION.SDK_INT >= 31) { add(Manifest.permission.BLUETOOTH_SCAN); add(Manifest.permission.BLUETOOTH_CONNECT) }
        add(Manifest.permission.ACCESS_FINE_LOCATION)
    }
    fun hasAll() = needed.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
    var granted by remember { mutableStateOf(hasAll()) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted = hasAll() }
    var running by remember { mutableStateOf(false) }

    DisposableEffect(running, granted) {
        var stop: (() -> Unit)? = null
        if (running && granted) {
            stop = scanner.startSightings { s -> decodeBeacon(s)?.let { beacons[it.addr] = it } }
        }
        onDispose { stop?.invoke() }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Beacon Decoder", "iBEACON · EDDYSTONE · ALTBEACON", onClose) {
            if (running) Pill("scanning", Valkyrie.live, Valkyrie.liveDim, dot = true)
        }
        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${beacons.size} beacon(s) decoded", color = Valkyrie.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                SecButton(if (running) "■ Stop" else "▶ Scan for beacons", Modifier.fillMaxWidth(), accent = !running) {
                    if (running) running = false else if (!granted) perm.launch(needed.toTypedArray()) else { beacons.clear(); running = true }
                }
            }
        }
        beacons.values.sortedByDescending { it.rssi }.forEach { b ->
            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(b.kind, color = Valkyrie.info, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Pill("${b.rssi} dBm", Valkyrie.muted, Valkyrie.surface2)
                    }
                    Text(b.id, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 11.sp, lineHeight = 15.sp)
                    if (b.detail.isNotBlank()) Text(b.detail, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp)
                    Text(b.addr, color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 9.5.sp)
                }
            }
        }
        if (!granted) Text("Grant Bluetooth + location to scan.", color = Valkyrie.warn, fontSize = 11.sp)
    }
}

private fun hex(b: ByteArray, from: Int, to: Int) = (from until to).joinToString("") { "%02X".format(b[it].toInt() and 0xFF) }

/** Rough beacon distance from the 1 m reference TX power and current RSSI (path-loss exponent ~2). */
private fun beaconDist(txRef: Int, rssi: Int): String {
    if (rssi == 0) return "?"
    val ratio = (txRef - rssi) / 20.0
    return "%.1f".format(Math.pow(10.0, ratio))
}

private fun decodeBeacon(s: BleBandScanner.RawSighting): Beacon? {
    // iBeacon: Apple 0x004C, 02 15 <uuid16> <major2> <minor2> <tx1>
    s.mfrData[0x004C]?.let { d ->
        if (d.size >= 23 && (d[0].toInt() and 0xFF) == 0x02 && (d[1].toInt() and 0xFF) == 0x15) {
            val uuid = hex(d, 2, 18)
            val major = (d[18].toInt() and 0xFF shl 8) or (d[19].toInt() and 0xFF)
            val minor = (d[20].toInt() and 0xFF shl 8) or (d[21].toInt() and 0xFF)
            val u = "${uuid.substring(0,8)}-${uuid.substring(8,12)}-${uuid.substring(12,16)}-${uuid.substring(16,20)}-${uuid.substring(20)}"
            val txRef = d[22].toInt()
            return Beacon(s.addr, "iBeacon", u, "major $major · minor $minor · tx $txRef dBm · ~${beaconDist(txRef, s.rssi)} m", s.rssi)
        }
    }
    // AltBeacon: mfr data beacon code 0xBEAC at [0..1]
    s.mfrData.values.firstOrNull { it.size >= 24 && (it[0].toInt() and 0xFF) == 0xBE && (it[1].toInt() and 0xFF) == 0xAC }?.let { d ->
        return Beacon(s.addr, "AltBeacon", hex(d, 2, 22), "", s.rssi)
    }
    // Eddystone: service data under 0xFEAA, frame type byte
    s.serviceData["feaa"]?.let { d ->
        if (d.isEmpty()) return null
        return when (d[0].toInt() and 0xFF) {
            0x00 -> Beacon(s.addr, "Eddystone-UID", "ns " + hex(d, 2, 12) + " · inst " + hex(d, 12, 18), "tx ${d[1].toInt()} dBm", s.rssi)
            0x10 -> Beacon(s.addr, "Eddystone-URL", eddystoneUrl(d), "tx ${d[1].toInt()} dBm", s.rssi)
            0x20 -> Beacon(s.addr, "Eddystone-TLM", "voltage ${((d[2].toInt() and 0xFF) shl 8) or (d[3].toInt() and 0xFF)} mV", "temp/beacon telemetry", s.rssi)
            else -> Beacon(s.addr, "Eddystone", "frame 0x%02X".format(d[0]), "", s.rssi)
        }
    }
    return null
}

private fun eddystoneUrl(d: ByteArray): String {
    if (d.size < 3) return "(url)"
    val scheme = when (d[2].toInt() and 0xFF) { 0 -> "http://www."; 1 -> "https://www."; 2 -> "http://"; 3 -> "https://"; else -> "" }
    val sb = StringBuilder(scheme)
    for (i in 3 until d.size) {
        val c = d[i].toInt() and 0xFF
        sb.append(when (c) { 0 -> ".com/"; 1 -> ".org/"; 2 -> ".edu/"; 7 -> ".com"; 8 -> ".org"; else -> c.toChar().toString() })
    }
    return sb.toString()
}
