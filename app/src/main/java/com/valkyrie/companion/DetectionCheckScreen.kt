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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Purple-team Detection Check. For each [DetectionCheck.Capability], you fire the Red action against
 * your OWN gear while this runs the matching Blue detector live for a window; it then scores PASS/FAIL
 * on whether the expected signature appeared. Self-contained to the two phone-side detectors this app
 * ships (Evil-Twin Watch, BLE Tracker Watch), so a green check means Blue genuinely caught Red.
 */
@Composable
fun DetectionCheckScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val wifi = remember { WifiBandScanner(ctx) }
    val ble = remember { BleBandScanner(ctx) }
    val outcomes = remember { mutableStateMapOf<String, DetectionCheck.Outcome>() }
    var runningId by remember { mutableStateOf<String?>(null) }
    var countdown by remember { mutableIntStateOf(0) }
    var liveNote by remember { mutableStateOf("") }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    fun neededFor(id: String): List<String> =
        if (id == "ble_tracker") buildList {
            if (Build.VERSION.SDK_INT >= 31) { add(Manifest.permission.BLUETOOTH_SCAN); add(Manifest.permission.BLUETOOTH_CONNECT) }
            add(Manifest.permission.ACCESS_FINE_LOCATION)
        } else listOf(Manifest.permission.ACCESS_FINE_LOCATION)

    fun runCheck(cap: DetectionCheck.Capability) {
        if (runningId != null) return
        val needed = neededFor(cap.id)
        if (needed.any { ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED }) {
            permLauncher.launch(needed.toTypedArray()); return
        }
        runningId = cap.id
        countdown = 30
        scope.launch {
            val detected = AtomicBoolean(false)
            if (cap.id == "ble_tracker") {
                val stop = ble.startSightings { raw ->
                    val s = BleTracker.Sighting(raw.addr, raw.name, raw.serviceUuids, raw.manufacturerIds, raw.rssi, 0L, null, null)
                    if (BleTracker.classify(s) != BleTracker.TrackerType.NONE) detected.set(true)
                }
                for (s in 30 downTo 1) {
                    countdown = s; liveNote = if (detected.get()) "tracker signature seen ✓" else "listening for a tracker advert…"
                    delay(1000)
                }
                stop()
            } else {
                val trusted = etLoad(ctx).mapValues { it.value.toSet() }
                val stop = wifi.start { }
                for (s in 30 downTo 1) {
                    wifi.requestScan()
                    val f = EvilTwin.analyze(wifi.securityObservations(), trusted)
                    val hit = if (cap.id == "open_clone") f.any { it.kind == EvilTwin.Kind.OPEN_CLONE }
                    else f.any { it.kind == EvilTwin.Kind.TWIN || it.kind == EvilTwin.Kind.IMPOSTOR }
                    if (hit) detected.set(true)
                    countdown = s; liveNote = if (detected.get()) "signature seen ✓" else "watching ${f.size} finding(s)…"
                    delay(1000)
                }
                stop()
            }
            outcomes[cap.id] = DetectionCheck.Outcome(
                cap.id, DetectionCheck.verdict(detected.get()),
                if (detected.get()) "Blue caught it" else "no signature in 30s",
            )
            runningId = null; countdown = 0; liveNote = ""
        }
    }

    val (passed, run) = DetectionCheck.coverage(outcomes.values.toList())

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Detection Check", "PURPLE · RED → BLUE", onClose) {
            if (run > 0) Pill("$passed/$run caught", if (passed == run) Valkyrie.live else Valkyrie.warn, if (passed == run) Valkyrie.liveDim else Valkyrie.amberDim)
        }

        ValkyrieCard {
            Text("Fire each Red action against your OWN gear (another phone, the BFFB, a real tag) and confirm the Blue side catches it. Keep this screen open while you trigger the attack.",
                color = Valkyrie.muted, fontSize = 11.5.sp, lineHeight = 16.sp)
        }

        DetectionCheck.matrix.forEach { cap ->
            val oc = outcomes[cap.id]
            val isRunning = runningId == cap.id
            val resultColor = when (oc?.result) {
                DetectionCheck.Result.PASS -> Valkyrie.live
                DetectionCheck.Result.FAIL -> Valkyrie.crit
                else -> Valkyrie.muted
            }
            ValkyrieCard(border = if (isRunning) Valkyrie.amber.copy(alpha = 0.6f) else resultColor.copy(alpha = 0.4f)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(cap.redAction, color = Valkyrie.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Pill(cap.blueDetector.removeSuffix(" Watch"), Valkyrie.info, Valkyrie.surface2)
                    }
                    Text("Red: ${cap.redHow}", color = Valkyrie.muted, fontSize = 11.sp, lineHeight = 15.sp)
                    Text("Expect: ${cap.blueSignature}", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.5.sp, lineHeight = 14.sp)
                    if (isRunning) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Pill("${countdown}s", Valkyrie.amber, Valkyrie.amberDim, dot = true)
                            Spacer(Modifier.width(10.dp))
                            Text(liveNote, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            oc?.let {
                                Text(
                                    if (it.result == DetectionCheck.Result.PASS) "✓ PASS" else "✕ FAIL",
                                    color = resultColor, fontFamily = ValkyrieMono, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(it.evidence, color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.sp, modifier = Modifier.weight(1f))
                            } ?: Spacer(Modifier.weight(1f))
                            SecButton(if (oc == null) "Run 30s check" else "Re-run", accent = oc == null, enabled = runningId == null) { runCheck(cap) }
                        }
                    }
                }
            }
        }
    }
}
