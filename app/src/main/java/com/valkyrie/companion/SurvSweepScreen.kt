package com.valkyrie.companion

import androidx.core.content.edit
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.mutableStateListOf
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
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.Pill
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.Collections

private const val SWEEP_SECONDS = 25
private const val TAIL_MIN_PERSIST = 90_000L  // 1.5 min near you before a device counts as a tail
private const val TAIL_MIN_MOVE = 70.0        // metres moved with an unknown device

/** One device we've seen this sweep that DIDN'T match a signature — offered for the user to tag. */
private data class SeenDevice(val source: String, val key: String, val label: String, val rssi: Int)

/**
 * Counter-Surveillance sweep — one screen that answers "is anything watching, recording or tailing me
 * right now". Runs the phone's BLE scan, the phone's Wi-Fi scan, and (when the Flipper is linked) a
 * CC1101 spectrum sweep of the reachable surveillance bands, matches everything against
 * [Surveillance], and reuses [BleTracker.followers] for the moved-with-you tail signal. Results are
 * CANDIDATES with a confidence — your own tags/cameras show up too. Nothing is decoded or jammed.
 */
@Composable
fun SurvSweepScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { LearnedStore(ctx) }
    val bleScanner = remember { BleBandScanner(ctx) }
    val wifiScanner = remember { runCatching { WifiBandScanner(ctx) }.getOrNull() }
    val gps = remember { PhoneGps(ctx) }
    val sightings = remember { Collections.synchronizedList(ArrayList<BleTracker.Sighting>()) }

    val needed = buildList {
        if (Build.VERSION.SDK_INT >= 31) { add(Manifest.permission.BLUETOOTH_SCAN); add(Manifest.permission.BLUETOOTH_CONNECT) }
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS) // background-watch alerts
    }
    fun hasAll() = needed.all { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
    var granted by remember { mutableStateOf(hasAll()) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted = hasAll() }

    var learned by remember { mutableStateOf(store.all()) }
    var running by remember { mutableStateOf(false) }
    var elapsedS by remember { mutableIntStateOf(0) }
    var startedMs by remember { mutableLongStateOf(0L) }
    var rfDone by remember { mutableStateOf(false) }
    var rfNote by remember { mutableStateOf<String?>(null) }
    var deepRf by remember { mutableStateOf(false) }   // opt-in 433/868 covert bands (noisy — own fobs live there)
    var useC5 by remember { mutableStateOf(false) }    // opt-in external BFFB (ESP32-C5): 5 GHz Wi-Fi + deauth
    var c5Note by remember { mutableStateOf<String?>(null) }
    val bleMar = remember { MarauderBleLink() }
    var deployedIo by remember { mutableStateOf(false) } // valkyrie_io.fap pushed to SD this session?

    // live result stores, keyed by stable id so repeated adverts don't pile up
    val threats = remember { mutableStateListOf<Surveillance.Threat>() }
    val rfThreats = remember { mutableStateListOf<Surveillance.Threat>() }
    val seen = remember { mutableStateListOf<SeenDevice>() }
    var tails by remember { mutableStateOf<List<BleTracker.Follower>>(emptyList()) }

    fun upsertThreat(t: Surveillance.Threat) {
        val i = threats.indexOfFirst { it.id == t.id }
        if (i >= 0) {
            // keep the strongest confidence + loudest rssi seen for this device
            val old = threats[i]
            val better = if (t.confidence.ordinal < old.confidence.ordinal) t else old
            threats[i] = better.copy(rssi = maxOf(old.rssi, t.rssi))
        } else threats.add(t)
    }
    fun noteSeen(d: SeenDevice) {
        if (threats.any { it.id == d.key }) return            // already a known threat
        val i = seen.indexOfFirst { it.key == d.key }
        if (i >= 0) { if (d.rssi > seen[i].rssi) seen[i] = d } else if (seen.size < 60) seen.add(d)
    }

    // ---- live scanning while running ----
    DisposableEffect(running, granted) {
        var stopBle: (() -> Unit)? = null
        var stopGps: (() -> Unit)? = null
        if (running && granted) {
            stopGps = gps.start { }
            stopBle = bleScanner.startSightings { raw ->
                val loc = gps.last
                sightings.add(
                    BleTracker.Sighting(raw.addr, raw.name, raw.serviceUuids, raw.manufacturerIds, raw.rssi,
                        System.currentTimeMillis(), loc?.latitude, loc?.longitude),
                )
                if (sightings.size > 8000) synchronized(sightings) { while (sightings.size > 8000) sightings.removeAt(0) }
                val t = Surveillance.classifyBle(raw.name, raw.serviceUuids, raw.manufacturerIds, raw.addr, raw.rssi, learned, raw.mfrData, raw.txPower)
                if (t != null) upsertThreat(t)
                else noteSeen(SeenDevice("BLE", "ble:${raw.addr}", raw.name ?: raw.addr, raw.rssi))
            }
        }
        onDispose { stopBle?.invoke(); stopGps?.invoke() }
    }

    // ---- periodic Wi-Fi scan + tail recompute while running ----
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        wifiScanner?.requestScan()
        while (running && isActive) {
            wifiScanner?.auditRows()?.forEach { row ->
                val t = Surveillance.classifyWifi(row.ssid, row.bssid, row.rssi, learned, row.freqMhz, row.capabilities)
                if (t != null) upsertThreat(t)
                else if (row.ssid.isNotBlank()) noteSeen(SeenDevice("Wi-Fi", "wifi:${row.bssid}", row.ssid, row.rssi))
            }
            val snap = synchronized(sightings) { ArrayList(sightings) }
            tails = BleTracker.followers(snap, TAIL_MIN_PERSIST, TAIL_MIN_MOVE)
            elapsedS = if (startedMs > 0) ((System.currentTimeMillis() - startedMs) / 1000).toInt() else 0
            if (elapsedS > 0 && elapsedS % 4 == 0) wifiScanner?.requestScan()
            // Runs until the user presses Stop (no auto-stop) — continuous watch.
            delay(2000)
        }
    }

    // ---- continuous Flipper CC1101 RF band sweep: re-sweeps every pass until Stop ----
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        rfDone = false; rfNote = null
        if (!FlipperRf.connected) { rfNote = "Flipper not linked — RF bands skipped (BLE + Wi-Fi only)."; rfDone = true; return@LaunchedEffect }
        rfNote = "Checking radio…"
        val ext = FlipperRf.detectExternalCc1101()
        val dev = FlipperRf.rfDevice()
        val radio = if (ext) "external CC1101" else "internal CC1101"
        val bands = Surveillance.RF_BANDS.filter { it.cc1101 && (deepRf || it.id == "airwave") }
        fun stepFor(b: Surveillance.RfBand) = maxOf(50_000, ((b.stopHz - b.startHz) / 60).toInt())
        if (useC5 && !deployedIo) { runCatching { FlipperIo.deploy(ctx.assets.open("valkyrie_io.fap").readBytes()) }; deployedIo = true }
        try {
            if (useC5) FlipperIo.ensureDaemon() // one resident valkyrie_io for all passes — no per-pass loader thrash
            while (running && isActive) {
                val found = ArrayList<Surveillance.Threat>()
                rfNote = "Sweeping $radio" + if (useC5) " + BFFB C5…" else "…"
                for (band in bands) {
                    if (!running) break
                    val pts = runCatching {
                        if (useC5) FlipperIo.sweepOnce(band.startHz.toInt(), band.stopHz.toInt(), stepFor(band), dev)
                        else FlipperRf.specAn(band.startHz.toInt(), band.stopHz.toInt(), stepFor(band), dev)
                    }.getOrNull() ?: continue
                    Surveillance.rfThreat(band, pts)?.let { found.add(it) }
                }
                // swap in this pass's RF results (rebuild so cleared bands drop out)
                rfThreats.clear(); rfThreats.addAll(found)
                rfNote = if (found.isEmpty()) "RF clear via $radio (${bands.size} bands)" else "RF via $radio"
                if (useC5 && running) {
                    c5Note = "BFFB C5: 5 GHz + deauth…"
                    val learnedNow = store.all()
                    runCatching { MarauderSurv.scanWifi(bleMar, learnedNow) }.getOrNull()?.forEach { upsertThreat(it) }
                    if (running) runCatching { MarauderSurv.sniffDeauth(bleMar) }.getOrNull()?.let { upsertThreat(it) }
                    c5Note = "BFFB C5 live — valkyrie_io keeps CC1101 + board up together."
                }
                rfDone = true
                var w = 0; while (running && isActive && w < 15) { delay(1000); w++ } // brief pause, then re-sweep
            }
        } finally {
            if (useC5) withContext(NonCancellable) { FlipperIo.stopDaemon() }
        }
    }

    fun start() {
        if (!granted) { permLauncher.launch(needed.toTypedArray()); return }
        synchronized(sightings) { sightings.clear() }
        threats.clear(); rfThreats.clear(); seen.clear(); tails = emptyList()
        learned = store.all()
        elapsedS = 0; startedMs = System.currentTimeMillis(); running = true
    }

    var huntTarget by remember { mutableStateOf<HuntTarget?>(null) }
    huntTarget?.let { tgt ->
        BackHandler { huntTarget = null }
        ValkyrieHuntScreen(tgt) { huntTarget = null }
        return
    }

    val all = (threats + rfThreats)
    val score = Surveillance.score(all)
    val scoreColor = when { score >= 55 -> Valkyrie.crit; score >= 25 -> Valkyrie.warn; score > 0 -> Valkyrie.info; else -> Valkyrie.live }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Counter-Surveillance", "WHO'S WATCHING YOU", onClose) {
            if (running) Pill("sweeping ${elapsedS}s", Valkyrie.live, Valkyrie.liveDim, dot = true)
        }

        // score / summary card
        ValkyrieCard(border = scoreColor.copy(alpha = 0.6f)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("$score", color = scoreColor, fontSize = 30.sp, fontWeight = FontWeight.Bold, fontFamily = ValkyrieMono)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when { score >= 55 -> "high exposure"; score >= 25 -> "some watchers nearby"; score > 0 -> "low — a few signals"; running -> "scanning…"; else -> "idle" },
                        color = scoreColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
                Text("${all.size} signal(s) · ${tails.size} following · ${seen.size} other devices",
                    color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp)
                gps.last?.let {
                    Text("GPS %.5f, %.5f · geo-tagging detections & confirming tails".format(it.latitude, it.longitude),
                        color = Valkyrie.live, fontFamily = ValkyrieMono, fontSize = 10.sp)
                } ?: Text("GPS: no fix yet (needed to tell a tail from a passer-by)", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.sp)
                rfNote?.let { Text(it, color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.sp) }
                Text("Passive awareness only. Candidates — your own tags/cameras appear too; judge by confidence and whether a device is tailing you.",
                    color = Valkyrie.faint, fontSize = 10.sp, lineHeight = 13.5.sp)
                SecButton(if (running) "■ Stop sweep" else "▶ Start sweep", Modifier.fillMaxWidth(), accent = !running) {
                    if (running) running = false else start()
                }
            }
        }

        // ---- impossible-to-miss EMERGENCY-SERVICES banner ----
        val emergencies = all.filter { it.category == Surveillance.Category.EMERGENCY }
        if (emergencies.isNotEmpty()) {
            val blink = rememberInfiniteTransition(label = "sos")
            val a by blink.animateFloat(0.45f, 1f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "sosA")
            ValkyrieCard(border = Valkyrie.crit, bg = Valkyrie.crit.copy(alpha = 0.16f * a)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("🚨 EMERGENCY SERVICES RF NEARBY 🚨", color = Valkyrie.crit, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    emergencies.forEach { e ->
                        Text("🚨 ${e.label} · ${e.band}", color = Valkyrie.crit, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(e.detail, color = Valkyrie.fg, fontSize = 10.5.sp, lineHeight = 14.sp)
                    }
                    gps.last?.let { Text("Here: %.5f, %.5f".format(it.latitude, it.longitude), color = Valkyrie.crit, fontFamily = ValkyrieMono, fontSize = 10.sp) }
                }
            }
        }

        // ---- controls: deep RF opt-in + background watch ----
        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ToggleRow(
                    "Deep RF sweep",
                    if (deepRf) "Airwave + 433/868 covert bands" else "Airwave only (433/868 off — your own fobs live there)",
                    deepRf,
                ) { deepRf = !deepRf }

                ToggleRow(
                    "External BFFB (C5)",
                    if (!MarauderSurv.available) "Needs the BFFB on the Flipper + Flipper linked — adds 5 GHz Wi-Fi cameras & deauth-on-you"
                    else if (useC5) "5 GHz cameras/rogue APs + deauth via the C5 — unified valkyrie_io daemon keeps CC1101 + board live together"
                    else "Off — phone covers 2.4 GHz only; the C5 adds 5 GHz + deauth (via valkyrie_io, concurrent with the CC1101)",
                    useC5,
                ) { useC5 = !useC5 }
                c5Note?.let { Text(it, color = Valkyrie.faint, fontSize = 10.sp) }

                val watching = SurvWatchState.running
                ToggleRow(
                    "Background watch",
                    if (watching) "Running — alerts you to new watchers & tails (BLE + Wi-Fi, no Flipper RF)"
                    else "Off — keep watching with the screen locked",
                    watching,
                ) {
                    if (watching) SurveillanceWatchService.stop(ctx)
                    else if (!granted) permLauncher.launch(needed.toTypedArray())
                    else SurveillanceWatchService.start(ctx)
                }
                if (SurvWatchState.alerts.isNotEmpty()) {
                    Text("Recent background alerts", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
                    SurvWatchState.alerts.take(6).forEach { a ->
                        Text("⚠ $a", color = Valkyrie.warn, fontSize = 11.sp)
                    }
                }
            }
        }

        // tail / stalking signal
        if (tails.isNotEmpty()) {
            SectionLabel("Following you")
            tails.forEach { f ->
                val col = if (f.known) Valkyrie.warn else Valkyrie.crit
                ValkyrieCard(
                    modifier = Modifier.clickable {
                        huntTarget = HuntTarget("BLE", "ble:${f.addr}",
                            if (f.known) BleTracker.typeName(f.type) else "Unknown follower", null)
                    },
                    border = col.copy(alpha = 0.5f),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (f.known) "${BleTracker.typeName(f.type)} staying with you" else "Unknown device moved with you",
                                color = col, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Pill("hunt ▸", Valkyrie.amber, Valkyrie.amberDim)
                        }
                        f.name?.let { Text(it, color = Valkyrie.fg, fontSize = 12.sp) }
                        Text("${f.addr} · ${f.persistMs / 60_000} min · moved %.0f m".format(f.movedMeters),
                            color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
                    }
                }
            }
        }

        // threats grouped by category
        val byCat = all.groupBy { it.category }
        Surveillance.Category.values().forEach { cat ->
            val list = byCat[cat] ?: return@forEach
            SectionLabel(Surveillance.categoryLabel(cat) + " (${list.size})")
            list.sortedBy { it.confidence.ordinal }.forEach { t -> ThreatCard(t) { huntTarget = huntTargetFor(t) } }
        }

        if (running && all.isEmpty() && tails.isEmpty()) {
            ValkyrieCard { Text("Nothing flagged yet — keep moving so a tail can be told from a passer-by, and link your Flipper to add the RF bands.",
                color = Valkyrie.faint, fontSize = 11.sp, lineHeight = 15.sp) }
        }

        // learn mode — tag an unknown device you physically confirmed is surveillance
        if (seen.isNotEmpty()) {
            SectionLabel("Tag a device you recognise")
            Text("Physically confirmed a body-cam / camera / tracker? Tag it so it alerts on sight next time.",
                color = Valkyrie.faint, fontSize = 10.sp, lineHeight = 13.5.sp)
            seen.sortedByDescending { it.rssi }.take(14).forEach { d ->
                ValkyrieCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(d.label, color = Valkyrie.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text("${d.source} · ${d.key.substringAfter(':')} · ${d.rssi} dBm",
                                color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp)
                        }
                        SecButton("Tag", accent = true) {
                            store.add(Surveillance.Learned(d.key, Surveillance.Category.LEARNED, "Tagged: ${d.label}"))
                            learned = store.all()
                            upsertThreat(Surveillance.Threat(Surveillance.Category.LEARNED, "Tagged: ${d.label}",
                                "Confirmed by you", Surveillance.Confidence.CONFIRMED, d.source, d.key, d.rssi))
                            seen.remove(d)
                        }
                    }
                }
            }
        }

        if (learned.isNotEmpty()) {
            SectionLabel("Your tagged devices (${learned.size})")
            learned.forEach { l ->
                ValkyrieCard(modifier = Modifier.clickable {
                    huntTarget = HuntTarget(if (l.key.startsWith("wifi:")) "Wi-Fi" else "BLE", l.key, l.label, null)
                }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(l.label, color = Valkyrie.fg, fontSize = 12.sp)
                            Text(l.key, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp)
                        }
                        Pill("hunt ▸", Valkyrie.amber, Valkyrie.amberDim)
                        Spacer(Modifier.width(8.dp))
                        SecButton("Forget") { store.remove(l.key); learned = store.all() }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(title: String, sub: String, on: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onToggle() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Valkyrie.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = Valkyrie.faint, fontSize = 10.sp, lineHeight = 13.sp)
        }
        Spacer(Modifier.width(10.dp))
        if (on) Pill("on", Valkyrie.live, Valkyrie.liveDim, dot = true) else Pill("off", Valkyrie.faint, Valkyrie.surface2)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text.uppercase(), color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
}

/** Strip a known id prefix for display, leaving a raw MAC/BSSID intact (it has colons too). */
private fun cleanId(id: String): String =
    id.substringBefore('@').removePrefix("ble:").removePrefix("wifi:").removePrefix("mar:")

/** Build a valkyrie-hunt target from a threat (parses the frequency out of an RF threat's id). */
private fun huntTargetFor(t: Surveillance.Threat): HuntTarget {
    val freq = if (t.source == "RF") t.id.substringAfter('@').toIntOrNull() else null
    return HuntTarget(t.source, t.id, t.label, freq)
}

@Composable
private fun ThreatCard(t: Surveillance.Threat, onHunt: () -> Unit) {
    val emergency = t.category == Surveillance.Category.EMERGENCY
    val col = if (emergency) Valkyrie.crit else when (t.confidence) {
        Surveillance.Confidence.CONFIRMED -> Valkyrie.crit
        Surveillance.Confidence.LIKELY -> Valkyrie.warn
        Surveillance.Confidence.POSSIBLE -> Valkyrie.info
    }
    ValkyrieCard(modifier = Modifier.clickable { onHunt() }, border = col.copy(alpha = if (emergency) 0.9f else 0.45f)) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text((if (emergency) "🚨 " else "") + t.label, color = col, fontSize = if (emergency) 15.sp else 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (t.band.isNotEmpty()) { Pill(t.band, Valkyrie.info, Valkyrie.info.copy(alpha = 0.14f)); Spacer(Modifier.width(6.dp)) }
                Pill("hunt ▸", Valkyrie.amber, Valkyrie.amberDim)
            }
            Text(t.detail, color = Valkyrie.fg, fontSize = 11.sp, lineHeight = 15.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${t.source} · ${cleanId(t.id)} · ${t.rssi} dBm", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp, modifier = Modifier.weight(1f))
                Pill(t.confidence.name.lowercase(), col, col.copy(alpha = 0.14f))
            }
        }
    }
}

/** Persistent store of user-tagged surveillance signatures (SharedPreferences, one line per entry). */
class LearnedStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("surv_learned", Context.MODE_PRIVATE)
    private val KEY = "entries"

    fun all(): List<Surveillance.Learned> =
        prefs.getStringSet(KEY, emptySet())!!.mapNotNull { line ->
            val p = line.split("\u0001")
            if (p.size != 3) return@mapNotNull null
            runCatching { Surveillance.Learned(p[0], Surveillance.Category.valueOf(p[1]), p[2]) }.getOrNull()
        }.sortedBy { it.label }

    fun add(l: Surveillance.Learned) {
        val set = HashSet(prefs.getStringSet(KEY, emptySet())!!)
        set.removeAll { it.startsWith(l.key + "\u0001") }
        set.add("${l.key}\u0001${l.category.name}\u0001${l.label}")
        prefs.edit { putStringSet(KEY, set) }
    }

    fun remove(key: String) {
        val set = HashSet(prefs.getStringSet(KEY, emptySet())!!)
        set.removeAll { it.startsWith("$key\u0001") }
        prefs.edit { putStringSet(KEY, set) }
    }
}
