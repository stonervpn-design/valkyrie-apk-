package com.valkyrie.companion

import androidx.core.content.edit
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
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

private const val ET_PREFS = "valkyrie_prefs"
private const val ET_KEY = "eviltwin_trusted"

internal fun etLoad(ctx: Context): Map<String, MutableSet<String>> {
    val raw = ctx.getSharedPreferences(ET_PREFS, Context.MODE_PRIVATE).getString(ET_KEY, "") ?: ""
    val m = LinkedHashMap<String, MutableSet<String>>()
    raw.split("\n").forEach { ln ->
        val p = ln.split("\t")
        if (p.size == 2 && p[0].isNotBlank() && p[1].isNotBlank()) m.getOrPut(p[0]) { linkedSetOf() }.add(p[1])
    }
    return m
}

private fun etSave(ctx: Context, m: Map<String, Set<String>>) {
    val raw = m.entries.flatMap { (s, bs) -> bs.map { "$s\t$it" } }.joinToString("\n")
    ctx.getSharedPreferences(ET_PREFS, Context.MODE_PRIVATE).edit { putString(ET_KEY, raw) }
}

/**
 * Blue-team Evil-Twin Watch. The phone's own WiFi scan is checked against [EvilTwin]: pin the real
 * BSSID of each network you trust, and the detector flags anyone broadcasting your SSID from another
 * radio (IMPOSTOR), an open clone of your secured network (OPEN_CLONE), or any SSID seen on two
 * BSSIDs (TWIN — could be a mesh). Pure phone — no Flipper or BFFB needed.
 */
@Composable
fun EvilTwinScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scanner = remember { WifiBandScanner(ctx) }
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) permLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION) }

    var observations by remember { mutableStateOf<List<EvilTwin.Observation>>(emptyList()) }
    val trusted = remember { mutableStateMapOf<String, MutableSet<String>>().apply { putAll(etLoad(ctx)) } }

    DisposableEffect(granted) {
        var stop: (() -> Unit)? = null
        if (granted) stop = scanner.start { observations = scanner.securityObservations() }
        onDispose { stop?.invoke() }
    }
    LaunchedEffect(granted) {
        while (granted && isActive) { scanner.requestScan(); delay(12_000); observations = scanner.securityObservations() }
    }

    val trustedSnapshot: Map<String, Set<String>> = trusted.mapValues { it.value.toSet() }
    val findings = EvilTwin.analyze(observations, trustedSnapshot)
    val critical = EvilTwin.hasCritical(findings)
    val seen = observations.filter { it.ssid.isNotBlank() }
        .distinctBy { it.ssid + "|" + it.bssid.lowercase() }.sortedByDescending { it.rssi }

    fun pinned(o: EvilTwin.Observation) = trusted[o.ssid]?.any { it.equals(o.bssid, true) } == true
    fun togglePin(o: EvilTwin.Observation) {
        val set = trusted.getOrPut(o.ssid) { linkedSetOf() }
        val existing = set.firstOrNull { it.equals(o.bssid, true) }
        if (existing != null) { set.remove(existing); if (set.isEmpty()) trusted.remove(o.ssid) }
        else set.add(o.bssid)
        etSave(ctx, trusted)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Evil-Twin Watch", "ROGUE AP DETECTOR", onClose) {
            if (observations.isNotEmpty()) {
                if (critical) Pill("alert", Valkyrie.crit, Valkyrie.amberDim, dot = true) else Pill("clear", Valkyrie.live, Valkyrie.liveDim)
            }
        }

        if (!granted) {
            ValkyrieCard(border = Valkyrie.warn.copy(alpha = 0.5f)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Location needed", color = Valkyrie.warn, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text("Android only returns WiFi scan results to apps with location permission. It's used purely to read the APs around you — no location is stored.",
                        color = Valkyrie.muted, fontSize = 12.sp, lineHeight = 16.sp)
                    SecButton("Grant location", accent = true) { permLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION) }
                }
            }
        }

        ValkyrieCard(border = if (critical) Valkyrie.crit.copy(alpha = 0.6f) else Valkyrie.line) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (critical) "⚠ Rogue AP detected" else if (findings.isNotEmpty()) "Possible twins seen" else "No rogue APs",
                        color = if (critical) Valkyrie.crit else if (findings.isNotEmpty()) Valkyrie.warn else Valkyrie.live,
                        fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                    )
                    Text("${seen.size} APs · ${trusted.size} trusted", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp)
                }
                Text("Pin the real BSSID of each network you trust below — then anything else wearing its name gets flagged.",
                    color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.sp)
            }
        }

        findings.forEach { f ->
            val col = secSeverityColor(f.severity)
            ValkyrieCard(border = col.copy(alpha = 0.5f)) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            when (f.kind) {
                                EvilTwin.Kind.IMPOSTOR -> "IMPOSTOR"
                                EvilTwin.Kind.OPEN_CLONE -> "OPEN CLONE"
                                EvilTwin.Kind.TWIN -> "POSSIBLE TWIN"
                            },
                            color = col, fontFamily = ValkyrieMono, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(f.ssid, color = Valkyrie.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    Text(f.detail, color = Valkyrie.muted, fontSize = 11.5.sp, lineHeight = 15.sp)
                    f.bssids.forEach { b -> Text(b, color = col, fontFamily = ValkyrieMono, fontSize = 10.5.sp) }
                }
            }
        }

        ValkyrieCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Eyebrow("SEEN NETWORKS · TAP TO PIN THE REAL ONE")
                if (seen.isEmpty()) {
                    Text(if (granted) "Scanning…" else "Grant location to scan.", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 11.sp)
                }
                seen.forEach { o ->
                    val isPinned = pinned(o)
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                            .background(if (isPinned) Valkyrie.liveDim else androidx.compose.ui.graphics.Color.Transparent)
                            .clickable { togglePin(o) }.padding(vertical = 5.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(if (isPinned) "✓" else "+", color = if (isPinned) Valkyrie.live else Valkyrie.faint, fontSize = 12.sp, modifier = Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(o.ssid, color = if (isPinned) Valkyrie.live else Valkyrie.fg, fontSize = 12.5.sp, maxLines = 1)
                            Text(o.bssid, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp)
                        }
                        Text(if (o.secure) "🔒" else "open", color = if (o.secure) Valkyrie.muted else Valkyrie.warn, fontFamily = ValkyrieMono, fontSize = 10.sp)
                        Spacer(Modifier.width(8.dp))
                        Text("${o.rssi}", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
                    }
                }
            }
        }
    }
}
