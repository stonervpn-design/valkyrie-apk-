package com.valkyrie.companion

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import kotlin.math.sqrt

/**
 * Ultrasonic tracking-beacon detector. Cross-device "ultrasonic beacon" tracking (uBeacons) hides
 * inaudible tones (~18–20 kHz) in ads, TV, shop audio and some apps to link your devices and follow
 * you. This listens on the mic and shows the energy in the near-ultrasonic band vs the audible band,
 * flagging a persistent tone up there. Passive — mic only, nothing transmitted.
 */
@Composable
fun UltrasonicScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    fun hasMic() = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(hasMic()) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }

    var running by remember { mutableStateOf(false) }
    var ultra by remember { mutableFloatStateOf(0f) }        // near-ultrasonic energy (normalised)
    var peakHz by remember { mutableIntStateOf(0) }
    var audible by remember { mutableFloatStateOf(0f) }
    var spectrum by remember { mutableStateOf(FloatArray(28)) } // 14–22 kHz bins

    DisposableEffect(running, granted) {
        var alive = true
        var rec: AudioRecord? = null
        if (running && granted) {
            Thread {
                val sr = 44100
                val n = 4096
                val minBuf = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                try {
                    @Suppress("MissingPermission")
                    rec = AudioRecord(MediaRecorder.AudioSource.MIC, sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf, n * 2))
                    rec?.startRecording()
                    val buf = ShortArray(n)
                    val re = FloatArray(n); val im = FloatArray(n)
                    while (alive) {
                        var off = 0
                        while (off < n && alive) { val r = rec?.read(buf, off, n - off) ?: -1; if (r <= 0) break; off += r }
                        if (off < n) continue
                        for (i in 0 until n) { re[i] = buf[i] / 32768f * hann(i, n); im[i] = 0f }
                        fft(re, im)
                        var uMax = 0f; var uBin = 0; var uSum = 0f; var aSum = 0f
                        val spec = FloatArray(28)
                        for (k in 0 until n / 2) {
                            val mag = sqrt(re[k] * re[k] + im[k] * im[k])
                            val hz = k * sr / n
                            if (hz in 18000..22000) { uSum += mag; if (mag > uMax) { uMax = mag; uBin = hz } }
                            else if (hz in 300..17000) aSum += mag
                            if (hz in 14000..22000) { val b = ((hz - 14000) * 28 / 8000).coerceIn(0, 27); if (mag > spec[b]) spec[b] = mag }
                        }
                        ultra = (uSum / n * 8f).coerceIn(0f, 1f)
                        audible = (aSum / n).coerceIn(0f, 1f)
                        peakHz = uBin
                        spectrum = FloatArray(28) { (spec[it] / n * 20f).coerceIn(0f, 1f) }
                        Thread.sleep(60)
                    }
                } catch (_: Throwable) {} finally { runCatching { rec?.stop(); rec?.release() } }
            }.start()
        }
        onDispose { alive = false; runCatching { rec?.stop() } }
    }

    val col = when { ultra > 0.5f -> Valkyrie.crit; ultra > 0.2f -> Valkyrie.warn; ultra > 0.05f -> Valkyrie.amber; else -> Valkyrie.live }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SecHeader("Ultrasonic Watch", "CROSS-DEVICE TRACKING BEACONS", onClose) {
            if (running) Pill("listening", Valkyrie.live, Valkyrie.liveDim, dot = true)
        }
        ValkyrieCard(border = col.copy(alpha = 0.6f)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(when { ultra > 0.5f -> "🚨 STRONG ultrasonic"; ultra > 0.2f -> "ultrasonic present"; ultra > 0.05f -> "faint ultrasonic"; running -> "18–22 kHz clear"; else -> "idle" },
                        color = col, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    if (peakHz > 0 && ultra > 0.05f) Text("%.1f kHz".format(peakHz / 1000.0), color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 12.sp)
                }
                Box(Modifier.fillMaxWidth().height(20.dp).clip(RoundedCornerShape(10.dp)).background(Valkyrie.surface2)) {
                    Box(Modifier.fillMaxWidth(ultra).height(20.dp).clip(RoundedCornerShape(10.dp)).background(col))
                }
                Text("near-ultrasonic (18–22 kHz) energy", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.sp)
                SecButton(if (running) "■ Stop" else "▶ Listen", Modifier.fillMaxWidth(), accent = !running) {
                    if (running) running = false else if (!granted) perm.launch(Manifest.permission.RECORD_AUDIO) else running = true
                }
            }
        }
        if (running) ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("14–22 kHz spectrum", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth().height(52.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
                    spectrum.forEach { v ->
                        Box(Modifier.weight(1f).height((4 + v * 48).dp).clip(RoundedCornerShape(2.dp)).background(if (v > 0.5f) Valkyrie.crit else if (v > 0.2f) Valkyrie.warn else Valkyrie.amber))
                    }
                }
                Text("14 kHz ———— 18 kHz (ultrasonic) ———— 22 kHz", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 9.sp)
            }
        }
        ValkyrieCard {
            Text("A persistent tone up here, especially near a TV, speaker, shop audio or a phone running an app, can be an ultrasonic cross-device tracking beacon (uBeacon). Note: many phone mics roll off near 20 kHz, so this is a near-ultrasonic indicator, not a lab measurement.",
                color = Valkyrie.faint, fontSize = 11.sp, lineHeight = 15.sp)
        }
        if (!granted) Text("Grant microphone access to listen.", color = Valkyrie.warn, fontSize = 11.sp)
    }
}

private fun hann(i: Int, n: Int): Float = (0.5 - 0.5 * kotlin.math.cos(2.0 * Math.PI * i / (n - 1))).toFloat()

/** In-place iterative radix-2 Cooley-Tukey FFT. n must be a power of two. */
private fun fft(re: FloatArray, im: FloatArray) {
    val n = re.size
    var j = 0
    for (i in 1 until n) {
        var bit = n shr 1
        while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
        j = j or bit
        if (i < j) { val tr = re[i]; re[i] = re[j]; re[j] = tr; val ti = im[i]; im[i] = im[j]; im[j] = ti }
    }
    var len = 2
    while (len <= n) {
        val ang = -2.0 * Math.PI / len
        val wr = kotlin.math.cos(ang).toFloat(); val wi = kotlin.math.sin(ang).toFloat()
        var i = 0
        while (i < n) {
            var curR = 1f; var curI = 0f
            for (k in 0 until len / 2) {
                val aR = re[i + k]; val aI = im[i + k]
                val bR = re[i + k + len / 2] * curR - im[i + k + len / 2] * curI
                val bI = re[i + k + len / 2] * curI + im[i + k + len / 2] * curR
                re[i + k] = aR + bR; im[i + k] = aI + bI
                re[i + k + len / 2] = aR - bR; im[i + k + len / 2] = aI - bI
                val ncR = curR * wr - curI * wi; curI = curR * wi + curI * wr; curR = ncR
            }
            i += len
        }
        len = len shl 1
    }
}
