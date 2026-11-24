package com.valkyrie.companion

import java.util.Collections

/**
 * Uses the BFFB v2 (ESP32-C5) as an external counter-surveillance sensor, driven over the Flipper
 * BLE/USB relay ([MarauderBleLink]). It adds exactly what the phone and the Flipper CC1101 can't do:
 *
 *  - **Dual-band Wi-Fi AP dump** — the C5 sees 5 GHz APs with monitor-mode detail, so Wi-Fi cameras
 *    / body-cam offload / rogue SSIDs on 5 GHz (which the phone can list but not scrutinise) get run
 *    through the same [Surveillance.classifyWifi] heuristics. (The board's `list -a` gives ESSID +
 *    channel + RSSI but NOT the BSSID, so the hunt key is synthesised as `mar:<essid>|<channel>`.)
 *  - **Deauth-against-you** — the C5's `sniffdeauth` catches 802.11 deauth/disassoc floods aimed at
 *    knocking you off your network (a common precursor to an evil-twin MITM), which no phone can see.
 *
 * All command/line formats reuse the already-verified [Marauder] parsers and the [DeauthWatch] core.
 */
object MarauderSurv {

    /** True when the board can be driven right now: the BFFB rides the Flipper UART, so it needs a live Flipper link. */
    val available: Boolean get() = FlipperTransport.active?.connected == true

    /** Collect every reply line to [cmd] within its capture window into a list. */
    private suspend fun capture(link: MarauderBleLink, cmd: String, ms: Int): List<String> {
        val lines = Collections.synchronizedList(ArrayList<String>())
        link.onLine { lines.add(it) }
        link.sendCapturing(cmd, ms)
        return synchronized(lines) { ArrayList(lines) }
    }

    /**
     * Scan both bands and classify surveillance APs. Returns threats tagged with the band
     * (`C5·5G` / `C5·2.4G`) so the sweep can show what the external radio added over the phone.
     */
    suspend fun scanWifi(link: MarauderBleLink, learned: List<Surveillance.Learned>): List<Surveillance.Threat> {
        capture(link, Marauder.SCAN_AP, 5000)                 // board builds its AP list over this window
        val dump = capture(link, Marauder.LIST_AP, 3500)       // then dump the indexed list
        runCatching { link.sendCapturing(Marauder.STOP, 800) }
        // strongest RSSI per (essid|channel)
        val best = HashMap<String, Marauder.Ap>()
        dump.mapNotNull { Marauder.parseAp(it) }.forEach { ap ->
            val k = "${ap.essid}|${ap.channel}"
            val cur = best[k]
            if (cur == null || ap.rssi > cur.rssi) best[k] = ap
        }
        val out = ArrayList<Surveillance.Threat>()
        for (ap in best.values) {
            if (ap.essid.isBlank() || ap.essid == "<hidden>") continue
            val t = Surveillance.classifyWifi(ap.essid, "mar:${ap.essid}|${ap.channel}", ap.rssi, learned) ?: continue
            val is5 = ap.band == BandScan.Band.GHZ5
            out.add(t.copy(source = if (is5) "C5·5G" else "C5·2.4G", detail = "${t.detail} · ch ${ap.channel}", band = if (is5) "5 GHz" else "2.4 GHz"))
        }
        return out
    }

    /** Listen for a deauth flood aimed at you; returns an ATTACK threat when the flood threshold trips. */
    suspend fun sniffDeauth(link: MarauderBleLink, windowMs: Int = 8000, floodThreshold: Int = 5): Surveillance.Threat? {
        val lines = capture(link, "sniffdeauth", windowMs)
        runCatching { link.sendCapturing(Marauder.STOP, 800) }
        val s = DeauthWatch.summarize(lines, floodThreshold)
        if (!s.flood) return null
        val top = s.bySrc.maxByOrNull { it.value }
        val who = top?.key ?: "unknown"
        return Surveillance.Threat(
            Surveillance.Category.ATTACK, "Deauth attack on you",
            "${s.total} deauth/disassoc frames${top?.let { " · ${it.value} from $who" } ?: ""} — someone is forcing devices off Wi-Fi (evil-twin / MITM precursor).",
            Surveillance.Confidence.LIKELY, "C5", "deauth:$who", -40,
        )
    }

    /** One quick re-scan for the valkyrie-hunt: match an ESSID back to its live RSSI (null if not seen now). */
    suspend fun huntRssi(link: MarauderBleLink, essid: String): Int? {
        capture(link, Marauder.SCAN_AP, 2500)
        val dump = capture(link, Marauder.LIST_AP, 2000)
        runCatching { link.sendCapturing(Marauder.STOP, 600) }
        return dump.mapNotNull { Marauder.parseAp(it) }.filter { it.essid == essid }.maxByOrNull { it.rssi }?.rssi
    }

    // ---- Meta smart-glasses, via the BFFB's native Ray-Ban/Meta BLE scan ----
    // The board's `sniffbt -t meta` (BT_SCAN_RAYBAN) filters on the public Meta/Luxottica company IDs +
    // the glasses service UUID and prints one line per device: "Meta Device: <rssi> <name-or-MAC>".
    // Each scan start clears the board's seen-MAC list, so re-running it re-emits fresh RSSI — which is
    // how both discovery and the fox-hunt poll work here, mirroring [huntRssi].

    const val SNIFF_META = "sniffbt -t meta"

    /** One Meta device the board reported: [id] is its advertised name, or its MAC when it has no name. */
    data class MetaHit(val id: String, val rssi: Int)

    private val META_RE = Regex("""Meta Device:\s*(-?\d+)\s+(.+?)\s*$""")

    /** Parse a board line into a [MetaHit], or null if it isn't a Meta-device report. */
    fun parseMeta(line: String): MetaHit? {
        val m = META_RE.find(line.trim()) ?: return null
        val rssi = m.groupValues[1].toIntOrNull() ?: return null
        val id = m.groupValues[2].trim()
        if (id.isEmpty()) return null
        return MetaHit(id, rssi)
    }

    /** Run the board's Meta scan for [ms] and return the strongest sighting per device id. */
    suspend fun scanMeta(link: MarauderBleLink, ms: Int): List<MetaHit> {
        val lines = capture(link, SNIFF_META, ms)
        runCatching { link.sendCapturing(Marauder.STOP, 500) }
        val best = HashMap<String, Int>()
        for (l in lines) parseMeta(l)?.let { h -> best[h.id] = maxOf(best[h.id] ?: -127, h.rssi) }
        return best.map { (id, rssi) -> MetaHit(id, rssi) }.sortedByDescending { it.rssi }
    }

    /** One short Meta scan for the fox-hunt: current RSSI of the device whose id matches (null if not seen now). */
    suspend fun huntMeta(link: MarauderBleLink, id: String): Int? {
        val lines = capture(link, SNIFF_META, 1500)
        runCatching { link.sendCapturing(Marauder.STOP, 400) }
        return lines.mapNotNull { parseMeta(it) }.filter { it.id == id }.maxByOrNull { it.rssi }?.rssi
    }
}
