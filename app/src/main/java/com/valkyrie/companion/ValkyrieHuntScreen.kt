package com.valkyrie.companion

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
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

/** A device/signal to home in on. [freqHz] set only for RF targets (Flipper CC1101 geiger). */
data class HuntTarget(val source: String, val id: String, val label: String, val freqHz: Int? = null) {
    /** Bare address for BLE/Wi-Fi/C5 targets. Strips a known "ble:/wifi:/mar:" prefix if present, but
     *  leaves a raw MAC (which also contains colons) intact — a freshly-classified threat's id IS the
     *  raw MAC, so a blind substringAfter(':') would wrongly drop its first octet. */
    val addr: String get() {
        val base = id.substringBefore('@')
        return when {
            base.startsWith("ble:") -> base.removePrefix("ble:")
            base.startsWith("wifi:") -> base.removePrefix("wifi:")
            base.startsWith("mar:") -> base.removePrefix("mar:")
            else -> base
        }
    }
}

private const val RSSI_FAR = -100   // meter bottom
private const val RSSI_NEAR = -35    // meter top

/**
 * Valkyrie-hunt one device: a live RSSI proximity meter + haptic "geiger" that buzzes faster as the
 * signal gets stronger, so you can walk a tracker / camera / bug / emergency-RF source down to where
 * it physically is. BLE + Wi-Fi targets use the phone's own radios; an RF-band target uses the
 * Flipper CC1101 (narrow sweep around the hit frequency, peak RSSI). Signal strength only gives
 * distance, not bearing — sweep your body/phone to shadow the signal and follow the peak.
 */
@Composable
fun ValkyrieHuntScreen(target: HuntTarget, onClose: () -> Unit) {
    val ctx = LocalContext.current

    val needed = buildList {
        if (Build.VERSION.SDK_INT >= 31) { add(Manifest.permission.BLUETOOTH_SCAN); add(Manifest.permission.BLUETOOTH_CONNECT) }
        add(Manifest.permission.ACCESS_FINE_LOCATION)
    }
    fun hasAll() = needed.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
    val granted = remember { hasAll() }

    val isRf = target.source == "RF" || target.freqHz != null
    val isMetaBffb = target.source == "C5·BLE"             // BFFB-sourced Meta glasses — hunt via the board's BLE scan
    val isC5 = target.source.startsWith("C5") && !isMetaBffb // BFFB-sourced Wi-Fi AP — hunt via the board
    val bleMar = remember { MarauderBleLink() }
    var rssi by remember { mutableIntStateOf(-127) }        // latest
    var smooth by remember { mutableStateOf(-127f) }     // EWMA for the bar + geiger
    var peak by remember { mutableIntStateOf(-127) }
    var lastSeenMs by remember { mutableLongStateOf(0L) }
    var hint by remember { mutableStateOf("—") }         // warmer / colder
    var prevSmooth by remember { mutableStateOf(-127f) }
    var status by remember { mutableStateOf(if (isRf && !FlipperRf.connected) "Link the Flipper to hunt RF." else "Hunting…") }
    var haptics by remember { mutableStateOf(true) }

    fun onRssi(r: Int) {
        rssi = r; lastSeenMs = System.currentTimeMillis()
        if (r > peak) peak = r
        smooth = if (smooth <= -127f) r.toFloat() else smooth + 0.35f * (r - smooth)
    }

    // ---- BLE / Wi-Fi sources (phone radios) ----
    DisposableEffect(isRf, granted) {
        var stop: (() -> Unit)? = null
        if (!isRf && !isC5 && !isMetaBffb && granted) {
            if (target.source == "BLE") {
                val sc = BleBandScanner(ctx)
                // legacy=false so BLE 5 extended advertisers (e.g. Meta glasses) keep feeding the geiger.
                stop = sc.startSightings(legacy = false) { s -> if (s.addr.equals(target.addr, true)) onRssi(s.rssi) }
            } else {
                // Wi-Fi: poll scan results, filter our BSSID
                val wifi = runCatching { WifiBandScanner(ctx) }.getOrNull()
                var alive = true
                Thread {
                    while (alive) {
                        wifi?.requestScan()
                        wifi?.auditRows()?.firstOrNull { it.bssid.equals(target.addr, true) }?.let { onRssi(it.rssi) }
                        try { Thread.sleep(1500) } catch (_: InterruptedException) { break }
                    }
                }.also { it.start() }
                stop = { alive = false }
            }
        }
        onDispose { stop?.invoke() }
    }

    // ---- RF source (Flipper CC1101 narrow sweep around the hit frequency) ----
    LaunchedEffect(isRf) {
        if (!isRf) return@LaunchedEffect
        val f = target.freqHz ?: return@LaunchedEffect
        if (!FlipperRf.connected) return@LaunchedEffect
        val ext = FlipperRf.detectExternalCc1101()
        val dev = FlipperRf.rfDevice()
        val radio = if (ext) "external CC1101" else "internal CC1101"
        while (isActive) {
            val pts = runCatching {
                FlipperRf.specAn(f - 500_000, f + 500_000, 25_000, dev)
            }.getOrNull()
            val p = pts?.maxByOrNull { it.rssi }
            if (p != null) { onRssi(p.rssi); status = "Hunting %.3f MHz · %s".format(p.freqHz / 1e6, radio) }
            delay(250)
        }
    }

    // ---- C5 / BFFB source (hunt a 5 GHz AP via the board, matched by ESSID) ----
    LaunchedEffect(isC5) {
        if (!isC5) return@LaunchedEffect
        val essid = target.addr.substringBefore('|')
        if (!MarauderSurv.available) { status = "Link the Flipper (with the BFFB on it) to hunt this AP."; return@LaunchedEffect }
        status = "Hunting “$essid” via BFFB C5…"
        while (isActive) {
            val r = runCatching { MarauderSurv.huntRssi(bleMar, essid) }.getOrNull()
            if (r != null) onRssi(r)
            delay(300)
        }
    }

    // ---- Meta glasses via the BFFB (poll the board's `sniffbt -t meta`, matched by id) ----
    LaunchedEffect(isMetaBffb) {
        if (!isMetaBffb) return@LaunchedEffect
        val id = target.addr
        if (!MarauderSurv.available) { status = "Link the Flipper (with the BFFB on it) to hunt via the board."; return@LaunchedEffect }
        status = "Hunting “$id” via BFFB Meta scan…"
        while (isActive) {
            val r = runCatching { MarauderSurv.huntMeta(bleMar, id) }.getOrNull()
            if (r != null) onRssi(r)
            delay(200)
        }
    }

    // ---- warmer/colder + stale decay ----
    LaunchedEffect(Unit) {
        while (isActive) {
            delay(900)
            val d = smooth - prevSmooth
            hint = when {
                System.currentTimeMillis() - lastSeenMs > 6000 -> "no signal"
                d > 1.5f -> "▲ warmer"
                d < -1.5f -> "▼ colder"
                else -> "hold"
            }
            prevSmooth = smooth
            if (System.currentTimeMillis() - lastSeenMs > 4000) { rssi = -127; smooth = -127f }
        }
    }

    // ---- haptic geiger: buzz interval shrinks as the signal strengthens ----
    val vib = remember { phoneVibrator(ctx) }
    LaunchedEffect(haptics) {
        while (isActive && haptics) {
            val frac = ((smooth - RSSI_FAR) / (RSSI_NEAR - RSSI_FAR)).coerceIn(0f, 1f)
            if (System.currentTimeMillis() - lastSeenMs < 5000 && frac > 0.02f) {
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                        vib?.vibrate(VibrationEffect.createOneShot(22, (40 + 215 * frac).toInt().coerceIn(1, 255)))
                    else @Suppress("DEPRECATION") vib?.vibrate(22)
                }
                delay((1200 - 1120 * frac).toLong().coerceAtLeast(70))
            } else delay(400)
        }
    }

    val frac = ((smooth - RSSI_FAR) / (RSSI_NEAR - RSSI_FAR)).coerceIn(0f, 1f)
    val barFrac by animateFloatAsState(frac, tween(250), label = "bar")
    val col = when { frac > 0.72f -> Valkyrie.crit; frac > 0.4f -> Valkyrie.warn; frac > 0.08f -> Valkyrie.amber; else -> Valkyrie.info }
    val live = System.currentTimeMillis() - lastSeenMs < 5000

    Column(
        Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SecHeader("Valkyrie-hunt", "WALK IT DOWN", onClose) {
            Pill(if (live) "signal" else "waiting", if (live) Valkyrie.live else Valkyrie.faint,
                if (live) Valkyrie.liveDim else Valkyrie.surface2, dot = true)
        }

        ValkyrieCard(border = col.copy(alpha = 0.6f)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(target.label, color = Valkyrie.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("${target.source} · ${if (isRf) "%.3f MHz".format((target.freqHz ?: 0) / 1e6) else target.addr}",
                    color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp)
            }
        }

        // big meter
        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (live) "$rssi" else "—", color = col, fontSize = 46.sp, fontWeight = FontWeight.Bold, fontFamily = ValkyrieMono)
                    Text(" dBm", color = Valkyrie.muted, fontSize = 14.sp)
                    Spacer(Modifier.weight(1f))
                    Text(hint, color = col, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                // proximity bar
                Box(Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(11.dp)).background(Valkyrie.surface2)) {
                    Box(Modifier.fillMaxWidth(barFrac).height(22.dp).clip(RoundedCornerShape(11.dp)).background(col))
                }
                Row {
                    Text("far", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.sp)
                    Spacer(Modifier.weight(1f))
                    Text("peak $peak dBm", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp)
                    Spacer(Modifier.weight(1f))
                    Text("close", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.sp)
                }
            }
        }

        SecButton(if (haptics) "Haptic geiger: on" else "Haptic geiger: off", Modifier.fillMaxWidth(), accent = haptics) { haptics = !haptics }

        // ---- Decode an RF carrier: capture it via the CC1101 and run it through the protocol decoders ----
        if (isRf && target.freqHz != null) {
            val scope = rememberCoroutineScope()
            var decoding by remember { mutableStateOf(false) }
            var decodeOut by remember { mutableStateOf<String?>(null) }
            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Decode this signal", color = Valkyrie.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("Captures ~4 s on this frequency and runs it through ${ArkeEngine.PROTOCOL_COUNT} protocol decoders to identify the device. NOTE: this DECODES (demodulates + identifies) — most covert/tracker sub-GHz isn't encrypted. Airwave/TETRA IS encrypted and can't be decrypted, only detected.",
                        color = Valkyrie.faint, fontSize = 10.sp, lineHeight = 13.5.sp)
                    SecButton(if (decoding) "Capturing + decoding…" else "▶ Capture & decode", Modifier.fillMaxWidth(), accent = !decoding, enabled = !decoding && FlipperRf.connected) {
                        decoding = true; decodeOut = null
                        scope.launch {
                            val sub = runCatching { FlipperRf.rx(target.freqHz, FlipperRf.rfDevice(), 4000) }.getOrNull()
                            if (sub == null) { decodeOut = "No capture — ${FlipperRf.lastRxDiag.ifBlank { "radio/link issue" }}"; decoding = false; return@launch }
                            val (frames, err) = runCatching { ArkeEngine.decode(sub) }.getOrDefault(emptyList<ArkeEngine.Frame>() to "decoder error")
                            decodeOut = if (frames.isNotEmpty()) {
                                frames.joinToString("\n") { f -> "✓ ${f.make} · serial ${f.serialHex ?: "?"} · btn ${f.btnName ?: f.btn} · cnt ${f.cnt}" + (f.gate?.let { " · GATE $it" } ?: "") }
                            } else "Captured, but no known protocol matched" + (err?.let { " ($it)" } ?: "") + ". Raw .sub saved — could be an unencoded/encrypted/unknown emitter."
                            decoding = false
                        }
                    }
                    decodeOut?.let { Text(it, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 10.5.sp, lineHeight = 14.sp) }
                    if (!FlipperRf.connected) Text("Link the Flipper to capture.", color = Valkyrie.warn, fontSize = 10.sp)
                }
            }
        }

        ValkyrieCard {
            Text(
                if (isRf) "RF signal strength gives distance, not bearing. Walk while watching the bar; the carrier may be intermittent (keyed radio), so pause where it peaks."
                else "Signal strength = distance, not direction. Your body blocks 2.4 GHz — turn slowly and use yourself as a shield; the peak points the way. Move toward “warmer”.",
                color = Valkyrie.faint, fontSize = 11.sp, lineHeight = 15.sp,
            )
            Spacer(Modifier.height(4.dp))
        }

        if (!granted && !isRf && !isC5 && !isMetaBffb) Text("Grant Bluetooth + location to hunt — reopen from the sweep after allowing.", color = Valkyrie.warn, fontSize = 11.sp)
        if (isRf || isC5 || isMetaBffb) Text(status, color = if (isMetaBffb || isC5) { if (MarauderSurv.available) Valkyrie.muted else Valkyrie.warn } else if (FlipperRf.connected) Valkyrie.muted else Valkyrie.warn, fontFamily = ValkyrieMono, fontSize = 11.sp)
    }
}

private fun phoneVibrator(ctx: Context): Vibrator? = try {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    else @Suppress("DEPRECATION") (ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)
} catch (_: Throwable) { null }
