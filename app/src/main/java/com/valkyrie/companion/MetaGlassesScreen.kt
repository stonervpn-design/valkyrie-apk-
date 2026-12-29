package com.valkyrie.companion

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.Pill
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** One Meta-glasses advertiser we've seen, aggregated across adverts. */
private data class GlassDev(
    val addr: String,
    val name: String?,
    val match: MetaGlasses.Match,
    val rssi: Int,
    val bestRssi: Int,
    val lastMs: Long,
)

/** Any BLE advert seen, for the diagnostic list (so we can tell "not scanning" from "not matching"). */
private data class SeenDev(
    val addr: String,
    val name: String?,
    val companyIds: List<Int>,
    val rssi: Int,
    val lastMs: Long,
)

private const val MG_STALE_MS = 12_000L // drop a device from the list this long after its last advert

/**
 * Meta Glasses Fox Hunt. Passively scans BLE for the public signatures of Ray-Ban Meta / Oakley Meta
 * camera glasses (Luxottica company ID 0x0D53, the Meta glasses service UUID 0xFD5F, Meta company IDs,
 * and name hints), lists each one live with signal strength, and taps through to the Valkyrie-hunt RSSI
 * geiger so you can walk the wearer down. This is detection + direction-finding only — nothing is
 * transmitted, paired, or decoded; it's the "someone near me is wearing recording glasses, where are
 * they" tool. The generic Meta radio ID (0x058E) is shown dimmed and labelled, because Quest headsets
 * emit it too.
 *
 * The phone's own radio can miss the glasses if they use BLE 5 extended advertising (handled via
 * legacy=false), and the BFFB's ESP32-C5 can't hear extended adverts at all — for those, hunt on the
 * Pineapple Pager instead (its MT7921 hears them; see the find_glasses payload).
 */
@Composable
fun MetaGlassesScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scanner = remember { BleBandScanner(ctx) }
    val devices = remember { HashMap<String, GlassDev>() }
    val seen = remember { HashMap<String, SeenDev>() }
    val bffbLink = remember { MarauderBleLink() }

    // Scan source: the phone's own radio, or the BFFB v2 (ESP32-C5) over the Flipper link.
    var useBffb by remember { mutableStateOf(false) }
    var bffbList by remember { mutableStateOf<List<MarauderSurv.MetaHit>>(emptyList()) }
    var bffbStatus by remember { mutableStateOf("") }

    val needed = buildList {
        if (Build.VERSION.SDK_INT >= 31) { add(Manifest.permission.BLUETOOTH_SCAN); add(Manifest.permission.BLUETOOTH_CONNECT) }
        add(Manifest.permission.ACCESS_FINE_LOCATION)
    }
    fun hasAll() = needed.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
    var granted by remember { mutableStateOf(hasAll()) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted = hasAll() }

    var running by remember { mutableStateOf(false) }
    var list by remember { mutableStateOf<List<GlassDev>>(emptyList()) }
    var diag by remember { mutableStateOf<List<SeenDev>>(emptyList()) }
    var totalSeen by remember { mutableIntStateOf(0) }
    var showDiag by remember { mutableStateOf(false) }
    var huntTarget by remember { mutableStateOf<HuntTarget?>(null) }

    // --- hunt overlay: hand the picked device to the shared RSSI-geiger fox hunter ---
    huntTarget?.let { tgt ->
        BackHandler { huntTarget = null }
        ValkyrieHuntScreen(tgt) { huntTarget = null }
        return
    }

    DisposableEffect(running, granted, useBffb) {
        var stop: (() -> Unit)? = null
        if (running && granted && !useBffb) {
            // legacy=false so BLE 5 extended advertisers (Meta Ray-Ban glasses use these) are reported.
            stop = scanner.startSightings(legacy = false) { raw ->
                val now = System.currentTimeMillis()
                synchronized(seen) {
                    seen[raw.addr] = SeenDev(raw.addr, raw.name ?: seen[raw.addr]?.name, raw.manufacturerIds, raw.rssi, now)
                }
                val m = MetaGlasses.classify(raw.name, raw.serviceUuids, raw.manufacturerIds) ?: return@startSightings
                synchronized(devices) {
                    val prev = devices[raw.addr]
                    devices[raw.addr] = GlassDev(
                        addr = raw.addr,
                        name = raw.name ?: prev?.name,
                        match = m,
                        rssi = raw.rssi,
                        bestRssi = maxOf(raw.rssi, prev?.bestRssi ?: -127),
                        lastMs = now,
                    )
                }
            }
        }
        onDispose { stop?.invoke() }
    }

    // BFFB source: poll the board's `sniffbt -t meta` and refresh the list each cycle.
    LaunchedEffect(running, useBffb) {
        if (!(running && useBffb)) return@LaunchedEffect
        while (running && useBffb && isActive) {
            if (!MarauderSurv.available) {
                bffbStatus = "Link the Flipper (with the BFFB v2 on it) to scan via the board."
                bffbList = emptyList()
                delay(1500)
                continue
            }
            bffbStatus = "Scanning via BFFB v2…"
            val hits = runCatching { MarauderSurv.scanMeta(bffbLink, 4000) }.getOrNull()
            if (hits != null) { bffbList = hits; bffbStatus = "BFFB v2 · ${hits.size} Meta device(s)" }
            delay(400)
        }
    }

    LaunchedEffect(running, useBffb) {
        while (running && !useBffb && isActive) {
            val now = System.currentTimeMillis()
            list = synchronized(devices) {
                devices.values.removeAll { now - it.lastMs > MG_STALE_MS }
                devices.values.sortedByDescending { it.rssi }
            }
            synchronized(seen) {
                seen.values.removeAll { now - it.lastMs > MG_STALE_MS }
                totalSeen = seen.size
                diag = seen.values.sortedByDescending { it.rssi }.take(12)
            }
            delay(700)
        }
    }

    fun toggle() {
        if (running) { running = false; return }
        if (!useBffb && !granted) { permLauncher.launch(needed.toTypedArray()); return }
        synchronized(devices) { devices.clear() }
        synchronized(seen) { seen.clear() }
        list = emptyList(); diag = emptyList(); totalSeen = 0; bffbList = emptyList(); running = true
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Meta Glasses Hunt", "FIND THE CAMERA GLASSES", onClose) {
            if (running) Pill("scanning", Valkyrie.live, Valkyrie.liveDim, dot = true)
        }

        val hits = list.count { it.match.cameraGlasses }
        val metaCount = if (useBffb) bffbList.size else hits
        ValkyrieCard(border = if (metaCount > 0) Valkyrie.warn.copy(alpha = 0.6f) else Valkyrie.line) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // scan source
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecButton("Phone", Modifier.weight(1f), accent = !useBffb) { if (useBffb) { running = false; useBffb = false } }
                    SecButton("BFFB v2", Modifier.weight(1f), accent = useBffb) { if (!useBffb) { running = false; useBffb = true } }
                }
                Text(
                    when {
                        metaCount > 0 -> "⚠ $metaCount Meta ${if (useBffb) "device(s) — via BFFB" else "camera-glasses nearby"}"
                        running -> "Scanning… none yet"
                        else -> "Not scanning"
                    },
                    color = if (metaCount > 0) Valkyrie.warn else if (running) Valkyrie.live else Valkyrie.muted,
                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                )
                Text(
                    if (useBffb) (if (running) bffbStatus.ifBlank { "Scanning via BFFB v2…" } else "BFFB v2 (ESP32-C5) · needs the Flipper linked with the board")
                    else "${list.size} Meta match · $totalSeen BLE device(s) in range",
                    color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp,
                )
                Text("Tap a device to open the RSSI geiger and walk it down. Detection only — nothing is transmitted or paired.",
                    color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.sp)
                if (useBffb && !MarauderSurv.available) Text("Link the Flipper (with the BFFB v2 on it) first — Marauder tile / FlipperBle.",
                    color = Valkyrie.warn, fontSize = 10.5.sp)
                SecButton(if (running) "■ Stop" else "▶ Start scanning", Modifier.fillMaxWidth(), accent = !running) { toggle() }
                if (running && !useBffb) SecButton(if (showDiag) "Hide all nearby BLE" else "Show all nearby BLE (diagnostic)", Modifier.fillMaxWidth()) { showDiag = !showDiag }
            }
        }

        // ---- BFFB v2 result list ----
        if (useBffb) {
            if (bffbList.isEmpty() && running) {
                ValkyrieCard {
                    Text("No Meta devices from the board yet. The glasses must be powered on and advertising; keep scanning and move around.",
                        color = Valkyrie.faint, fontSize = 11.sp, lineHeight = 15.sp)
                }
            }
            bffbList.forEach { h ->
                val col = when { h.rssi > -55 -> Valkyrie.warn; h.rssi > -75 -> Valkyrie.amber; else -> Valkyrie.info }
                ValkyrieCard(border = col.copy(alpha = 0.5f)) {
                    Column(
                        Modifier.fillMaxWidth().clickable { huntTarget = HuntTarget("C5·BLE", "mar:${h.id}", "Meta Glasses · ${h.id}") },
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Meta device", color = col, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Pill("BFFB", col, Valkyrie.surface2)
                        }
                        Text(h.id, color = Valkyrie.fg, fontSize = 12.sp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${h.rssi} dBm", color = col, fontFamily = ValkyrieMono, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.weight(1f))
                            Text("tap to hunt ›", color = Valkyrie.faint, fontSize = 10.5.sp)
                        }
                    }
                }
            }
            return@Column
        }

        if (list.isEmpty() && running) {
            ValkyrieCard {
                Text("No Meta glasses in range yet. Ray-Ban / Oakley Meta frames advertise only intermittently — keep scanning and move around.",
                    color = Valkyrie.faint, fontSize = 11.sp, lineHeight = 15.sp)
            }
        }

        list.forEach { d ->
            val camera = d.match.cameraGlasses
            val col = when {
                !camera -> Valkyrie.muted
                d.match.confidence == MetaGlasses.Confidence.HIGH -> Valkyrie.warn
                d.match.confidence == MetaGlasses.Confidence.MEDIUM -> Valkyrie.amber
                else -> Valkyrie.info
            }
            ValkyrieCard(border = col.copy(alpha = 0.5f)) {
                Column(
                    Modifier.fillMaxWidth().clickable { huntTarget = HuntTarget("BLE", "ble:${d.addr}", d.match.label) },
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(d.match.label, color = col, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Pill(MetaGlasses.confidenceLabel(d.match.confidence), col, Valkyrie.surface2)
                    }
                    d.name?.let { Text(it, color = Valkyrie.fg, fontSize = 12.sp) }
                    Text(d.addr, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${d.rssi} dBm", color = col, fontFamily = ValkyrieMono, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.width(10.dp))
                        Text("peak ${d.bestRssi}", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
                        Spacer(Modifier.weight(1f))
                        Text("tap to hunt ›", color = Valkyrie.faint, fontSize = 10.5.sp)
                    }
                    Text(d.match.reason, color = Valkyrie.faint, fontSize = 10.sp, lineHeight = 13.sp)
                }
            }
        }

        if (showDiag && running) {
            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("All nearby BLE ($totalSeen) — strongest first", color = Valkyrie.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("Every advert the phone sees. A Meta company ID (0D53/01AB/058E) is highlighted. If your glasses appear here but aren't matched above, tell me their name + company ID.",
                        color = Valkyrie.faint, fontSize = 10.sp, lineHeight = 13.sp)
                    if (diag.isEmpty()) {
                        Text("Nothing seen yet.", color = Valkyrie.muted, fontSize = 11.sp)
                    }
                    diag.forEach { d ->
                        val metaCid = d.companyIds.any { it == MetaGlasses.CID_LUXOTTICA || it == MetaGlasses.CID_META || it == MetaGlasses.CID_META_TECH }
                        val cids = if (d.companyIds.isEmpty()) "no mfr id" else d.companyIds.joinToString(",") { "0x%04X".format(it) }
                        Row(
                            Modifier.fillMaxWidth().clickable { huntTarget = HuntTarget("BLE", "ble:${d.addr}", d.name ?: d.addr) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${d.rssi}", color = if (metaCid) Valkyrie.warn else Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.5.sp, modifier = Modifier.width(34.dp))
                            Column(Modifier.weight(1f)) {
                                Text(d.name ?: "(no name)", color = if (metaCid) Valkyrie.warn else Valkyrie.fg, fontSize = 11.sp)
                                Text("$cids · ${d.addr}", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 9.5.sp)
                            }
                            if (metaCid) Pill("meta", Valkyrie.warn, Valkyrie.surface2)
                        }
                    }
                }
            }
        }

        if (!granted) Text("Grant Bluetooth + location to scan.", color = Valkyrie.warn, fontSize = 11.sp)

        ValkyrieCard {
            Text(
                "0x0D53 (Luxottica) or the 0xFD5F glasses service is a strong signal; 0x058E is shared with Quest VR headsets, so it's shown dimmed as “Meta wearable”. Signal gives distance, not bearing — turn slowly and use your body to shadow the 2.4 GHz signal, then follow the peak.",
                color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.5.sp,
            )
        }
    }
}
