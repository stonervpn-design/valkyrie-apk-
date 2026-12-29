package com.valkyrie.companion

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Eyebrow
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.Pill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Tools -> Capture Sound. Turn an MP3/MP4 file or a YouTube link's lead melody into a
 * monophonic Flipper tone and push it to the SD as the Sub-GHz capture chirp.
 */
@Composable
fun CaptureSoundScreen(fle: FlipperBle, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("MyCapture") }
    var busy by remember { mutableStateOf(false) }
    var status by remember {
        mutableStateOf(
            if (CaptureSound.pythonReady) "Pick an MP3 or MP4 — I'll lift its lead melody into a capture chirp."
            else "Audio engine not started."
        )
    }
    var tone by remember { mutableStateOf<CaptureSound.Tone?>(null) }
    var sounds by remember { mutableStateOf<List<String>>(emptyList()) }
    var active by remember { mutableStateOf<String?>(null) }
    var ytUrl by remember { mutableStateOf("") }

    fun refreshSounds() {
        scope.launch {
            sounds = withContext(Dispatchers.IO) {
                runCatching { CaptureSound.listSounds(fle) }.getOrDefault(emptyList())
            }
        }
    }
    LaunchedEffect(Unit) { if (fle.connected) refreshSounds() }

    fun fetchFromYt() {
        val link = ytUrl.trim()
        if (link.isBlank()) return
        busy = true; tone = null; status = "Resolving YouTube audio…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val yt = CaptureSound.ytResolve(link)
                    if (!yt.ok || yt.url == null) throw IllegalStateException(yt.error ?: "couldn't resolve link")
                    val pcm = CaptureSound.decodeToPcmUrl(yt.url, yt.headers)
                    CaptureSound.convert(pcm, name)
                }.getOrElse { CaptureSound.Tone(false, null, null, 0, null, it.message ?: "youtube error") }
            }
            tone = result
            status = when {
                !result.ok -> "Couldn't convert: ${result.error}"
                result.notes == 0 -> "No melody found in that clip — try a louder, cleaner lead section or a different source."
                else -> "Found ${result.notes} notes. Review, then push to the Flipper."
            }
            busy = false
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            busy = true; tone = null; status = "Decoding & extracting melody…"
            scope.launch {
                val result = withContext(Dispatchers.Default) {
                    runCatching {
                        val pcm = CaptureSound.decodeToPcm(ctx, uri)
                        CaptureSound.convert(pcm, name)
                    }.getOrElse { CaptureSound.Tone(false, null, null, 0, null, it.message ?: "decode error") }
                }
                tone = result
                status = when {
                    !result.ok -> "Couldn't convert: ${result.error}"
                    result.notes == 0 -> "No melody found in that clip — try a louder, cleaner lead section or a different source."
                    else -> "Found ${result.notes} notes. Review, then push to the Flipper."
                }
                busy = false
            }
        }
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp, 2.dp, 16.dp, 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(10.dp))
                    .border(1.dp, Valkyrie.line, RoundedCornerShape(10.dp)).clickable { onClose() },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Valkyrie.fg, modifier = Modifier.size(18.dp)) }
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Capture Sound", color = Valkyrie.fg, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Eyebrow("your audio → capture chirp")
            }
            Spacer(Modifier.weight(1f))
            Pill(
                if (fle.connected) "Flipper" else "Offline",
                if (fle.connected) Valkyrie.live else Valkyrie.amber,
                if (fle.connected) Valkyrie.liveDim else Valkyrie.amberDim, dot = true,
            )
        }

        ValkyrieCard {
            Column {
                Eyebrow("How it works"); Spacer(Modifier.height(6.dp))
                Text(
                    "The Flipper buzzer is a single-tone piezo, so this lifts the lead melody of the first " +
                        "few seconds and plays that — not the recording. A clean, simple hook comes out " +
                        "recognisable; a dense full mix comes out rough.",
                    color = Valkyrie.faint, fontSize = 12.sp,
                )
            }
        }

        ValkyrieCard {
            Column {
                Eyebrow("Capture → phone alerts"); Spacer(Modifier.height(4.dp))
                Text(
                    if (CaptureWatchState.running)
                        "On — a notification on every Sub-GHz capture, even with the app closed (${CaptureWatchState.count} so far)."
                    else "Get an Android notification whenever the Flipper decodes a Sub-GHz capture. Runs a background service that holds the Flipper's BLE link.",
                    color = Valkyrie.faint, fontSize = 12.sp,
                )
                Spacer(Modifier.height(10.dp))
                LocalButton(if (CaptureWatchState.running) "Stop capture alerts" else "Notify me on captures", true) {
                    if (CaptureWatchState.running) CaptureWatchService.stop(ctx) else CaptureWatchService.start(ctx)
                }
                CaptureWatchState.last?.let {
                    Spacer(Modifier.height(6.dp))
                    Text("last: $it", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 11.sp)
                }
            }
        }

        ValkyrieCard {
            Column {
                Eyebrow("Name"); Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    name, { name = it }, Modifier.fillMaxWidth(),
                    placeholder = { Text("MyCapture", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 12.sp) },
                )
                Spacer(Modifier.height(10.dp))
                LocalButton(if (busy) "Working…" else "Pick MP3 / MP4", !busy && CaptureSound.pythonReady) {
                    picker.launch(arrayOf("audio/*", "video/*"))
                }
            }
        }

        ValkyrieCard {
            Column {
                Eyebrow("From YouTube"); Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    ytUrl, { ytUrl = it }, Modifier.fillMaxWidth(),
                    placeholder = { Text("https://youtu.be/…", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 12.sp) },
                )
                Spacer(Modifier.height(10.dp))
                LocalButton(
                    if (busy) "Working…" else "Fetch from YouTube",
                    !busy && CaptureSound.pythonReady && ytUrl.isNotBlank(),
                ) { fetchFromYt() }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Streams just the lead-in audio to lift the melody — needs internet. Reliability " +
                        "depends on yt-dlp keeping up with YouTube's changes.",
                    color = Valkyrie.faint, fontSize = 11.sp,
                )
            }
        }

        ValkyrieCard {
            Column {
                Eyebrow("Status"); Spacer(Modifier.height(4.dp))
                Text(status, color = Valkyrie.fg, fontSize = 12.sp)
                tone?.takeIf { it.ok }?.let { t ->
                    Spacer(Modifier.height(8.dp))
                    if (t.notes == 0) {
                        Text(
                            "No melody detected in that clip — nothing to push. Try a section with a " +
                                "clearer, simpler lead, or a different source.",
                            color = Valkyrie.amber, fontSize = 12.sp,
                        )
                    } else {
                    t.letters?.let { KvRow("melody", it) }
                    t.rtttl?.let { KvRow("rtttl", it) }
                    Spacer(Modifier.height(10.dp))
                    LocalButton(if (busy) "…" else "Push to Flipper /sounds", !busy && fle.connected && t.fmf != null) {
                        busy = true; status = "Pushing to Flipper…"
                        scope.launch {
                            val pushed = withContext(Dispatchers.IO) {
                                runCatching { CaptureSound.push(fle, name, t.fmf!!) }.getOrNull()
                            }
                            if (pushed != null) {
                                val a = withContext(Dispatchers.IO) {
                                    runCatching { CaptureSound.setActive(fle, pushed) }.getOrDefault(false)
                                }
                                active = pushed
                                status = if (a) "Pushed $pushed.fmf and set it active — the firmware reads it on the next capture."
                                else "Pushed $pushed.fmf (couldn't set active; tap it below)."
                                refreshSounds()
                            } else {
                                status = "Push failed — is the Flipper connected over BLE?"
                            }
                            busy = false
                        }
                    }
                    }
                }
            }
        }

        ValkyrieCard {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Eyebrow("On the Flipper — ${sounds.size}")
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (fle.connected) "refresh" else "offline",
                        color = Valkyrie.amber, fontFamily = ValkyrieMono, fontSize = 10.sp,
                        modifier = Modifier.clickable(enabled = fle.connected) { refreshSounds() },
                    )
                }
                Spacer(Modifier.height(4.dp))
                if (sounds.isEmpty()) {
                    Text(
                        if (fle.connected) "No tones yet — convert one above." else "Connect the Flipper to manage tones.",
                        color = Valkyrie.faint, fontSize = 12.sp,
                    )
                }
                sounds.forEach { s ->
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = fle.connected && !busy) {
                            busy = true
                            scope.launch {
                                val a = withContext(Dispatchers.IO) {
                                    runCatching { CaptureSound.setActive(fle, s) }.getOrDefault(false)
                                }
                                if (a) { active = s; status = "Active capture sound: $s.fmf" } else status = "Couldn't set active."
                                busy = false
                            }
                        }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(if (s == active) "● " else "○ ", color = if (s == active) Valkyrie.live else Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 12.sp)
                        Text("$s.fmf", color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text(if (s == active) "active" else "set", color = if (s == active) Valkyrie.live else Valkyrie.amber, fontFamily = ValkyrieMono, fontSize = 10.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp))
            .background(if (enabled) Valkyrie.surface2 else Valkyrie.surface2.copy(alpha = 0.4f))
            .border(1.dp, Valkyrie.line, RoundedCornerShape(11.dp))
            .clickable(enabled = enabled) { onClick() }.padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (enabled) Valkyrie.fg else Valkyrie.faint, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun KvRow(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(k, color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 11.sp, modifier = Modifier.width(60.dp))
        Text(v, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 11.sp, modifier = Modifier.weight(1f))
    }
}
