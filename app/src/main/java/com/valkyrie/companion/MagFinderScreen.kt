package com.valkyrie.companion

import android.content.Context
import android.os.Build
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.Pill
import kotlinx.coroutines.isActive
import kotlin.math.sqrt

/**
 * Magnetic hidden-device finder — the phone's magnetometer as a metal/magnet detector. Hidden
 * cameras, mics and GPS trackers contain magnets, speakers and metal shielding that distort the
 * local magnetic field; sweep the phone slowly over a surface and watch for a spike above the
 * ambient baseline. An AID, not proof (any metal/magnet/speaker trips it) — pair it with the RF
 * sweep, the LAN camera scan and a visual/IR check.
 */
@Composable
fun MagFinderScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val sm = remember { ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager }
    val sensor = remember { sm?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) }

    var field by remember { mutableFloatStateOf(0f) }       // current magnitude µT
    var baseline by remember { mutableFloatStateOf(0f) }     // slow EWMA
    var peak by remember { mutableFloatStateOf(0f) }

    DisposableEffect(sensor) {
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val m = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2])
                field = m
                baseline = if (baseline == 0f) m else baseline + 0.02f * (m - baseline)
                val d = m - baseline
                if (d > peak) peak = d
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (sensor != null) sm?.registerListener(l, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose { sm?.unregisterListener(l) }
    }

    var haptics by remember { mutableStateOf(true) }
    val vib = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? android.os.VibratorManager)?.defaultVibrator
        else @Suppress("DEPRECATION") (ctx.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator)
    }

    val delta = field - baseline
    val frac = (delta / 60f).coerceIn(0f, 1f)        // 60 µT over baseline = full

    LaunchedEffect(haptics) {
        while (haptics && isActive) {
            val f = ((field - baseline) / 60f).coerceIn(0f, 1f)
            if (f > 0.08f) {
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                        vib?.vibrate(android.os.VibrationEffect.createOneShot(20, (40 + 200 * f).toInt().coerceIn(1, 255)))
                    else @Suppress("DEPRECATION") vib?.vibrate(20)
                }
                kotlinx.coroutines.delay((900 - 820 * f).toLong().coerceAtLeast(70))
            } else kotlinx.coroutines.delay(300)
        }
    }
    val bar by animateFloatAsState(frac, tween(150), label = "mag")
    val col = when { frac > 0.6f -> Valkyrie.crit; frac > 0.3f -> Valkyrie.warn; frac > 0.1f -> Valkyrie.amber; else -> Valkyrie.live }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SecHeader("Magnetic Finder", "METAL / MAGNET DETECTOR", onClose) {
            Pill(if (sensor != null) "live" else "no sensor", if (sensor != null) Valkyrie.live else Valkyrie.faint, if (sensor != null) Valkyrie.liveDim else Valkyrie.surface2, dot = true)
        }
        ValkyrieCard(border = col.copy(alpha = 0.6f)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("%+.0f".format(delta), color = col, fontSize = 44.sp, fontWeight = FontWeight.Bold, fontFamily = ValkyrieMono)
                    Text(" µT vs baseline", color = Valkyrie.muted, fontSize = 13.sp)
                    Spacer(Modifier.weight(1f))
                    Text(when { frac > 0.6f -> "STRONG"; frac > 0.3f -> "elevated"; frac > 0.1f -> "slight"; else -> "clear" }, color = col, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(11.dp)).background(Valkyrie.surface2)) {
                    Box(Modifier.fillMaxWidth(bar).height(22.dp).clip(RoundedCornerShape(11.dp)).background(col))
                }
                Text("Field %.0f µT · baseline %.0f µT · peak +%.0f".format(field, baseline, peak), color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
                SecButton("Reset baseline / peak", Modifier.fillMaxWidth()) { baseline = field; peak = 0f }
                SecButton(if (haptics) "Haptic geiger: on" else "Haptic geiger: off", Modifier.fillMaxWidth(), accent = haptics) { haptics = !haptics }
            }
        }
        ValkyrieCard {
            Text("Sweep the phone slowly ~2 cm over the surface (behind mirrors, in vents, smoke detectors, sockets, soft furnishings). A sharp spike = concentrated metal/magnet — a camera, mic, speaker or tracker. Earth's field is ~25–65 µT; look for sudden jumps above your local baseline, not the absolute number.",
                color = Valkyrie.faint, fontSize = 11.sp, lineHeight = 15.sp)
        }
        if (sensor == null) Text("This phone has no magnetometer.", color = Valkyrie.warn, fontSize = 11.sp)
    }
}
