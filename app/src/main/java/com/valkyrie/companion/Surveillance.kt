package com.valkyrie.companion

/**
 * Counter-surveillance detection logic — "is something watching / recording / tailing me right now".
 * Pure, Android-free, unit-testable (mirrors [BleTracker]). The screen feeds it live BLE adverts,
 * Wi-Fi scan rows, and Flipper CC1101 spectrum points; this classifies each against the signatures
 * we can honestly stand behind and returns [Threat] CANDIDATES with an explicit [Confidence] — never
 * a verdict. Everything here is PASSIVE presence/recording awareness: no content is decoded (Airwave
 * TETRA is encrypted; we only note the band is active near you).
 *
 * Signature honesty (per the project's no-placeholder rule):
 *  - Consumer trackers use the publicly documented BLE company IDs / 16-bit UUIDs (via [BleTracker]).
 *  - Body-cams / dash-cams / Wi-Fi cameras / ALPR / emergency SSIDs are NAME/BRAND heuristics — a
 *    broadcast name that contains a vendor string. They are flagged LIKELY/POSSIBLE, not CONFIRMED,
 *    because a name can be spoofed and many of these devices (e.g. Flock ALPR) are cellular and emit
 *    no Wi-Fi/BLE at all. There is NO fabricated MAC-OUI table pretending to be authoritative.
 *  - The only CONFIRMED path is a LEARNED signature: a device the user physically confirmed and
 *    tagged, whose exact BLE/Wi-Fi address is then matched on re-encounter and across movement.
 *  - RF bands are real frequencies; [RfBand.cc1101] says whether the Flipper's radio can even reach
 *    them, so the UI never claims a sweep it can't perform.
 */
object Surveillance {

    enum class Category { TRACKER, BODYCAM, DASHCAM, WIFI_CAMERA, ALPR, EMERGENCY, COVERT_RF, ATTACK, LEARNED }

    /** CONFIRMED = learned/tagged device or an unambiguous company ID; others are heuristics. */
    enum class Confidence { CONFIRMED, LIKELY, POSSIBLE }

    data class Threat(
        val category: Category,
        val label: String,
        val detail: String,
        val confidence: Confidence,
        val source: String,     // "BLE" | "Wi-Fi" | "RF"
        val id: String,         // MAC / BSSID / band id — stable key for de-dup + learning
        val rssi: Int = -127,
        /** true when this is an UNKNOWN device the user could physically confirm and tag. */
        val canLearn: Boolean = false,
        /** RF band this device lives on, for the UI: "2.4 GHz" / "5 GHz" / "6 GHz" / "<n> MHz" / "". */
        val band: String = "",
    )

    /** Map a Wi-Fi channel frequency (MHz) to its band label. */
    fun wifiBand(freqMhz: Int): String = when {
        freqMhz in 2400..2500 -> "2.4 GHz"
        freqMhz in 4900..5895 -> "5 GHz"
        freqMhz in 5925..7125 -> "6 GHz"
        else -> ""
    }

    /** A device the user physically confirmed once and tagged, matched again by address on sight. */
    data class Learned(val key: String, val category: Category, val label: String)

    // ---- brand/name heuristics (lower-case substring match on advertised name or SSID) ----
    // Each entry: the substring to look for, and whether a hit is LIKELY (specific product/brand) or
    // POSSIBLE (generic word that legit devices also use). Ordered most-specific first.

    private data class Kw(val needle: String, val likely: Boolean)

    private val BODYCAM = listOf(
        Kw("axon", true), Kw("bodycam", true), Kw("body-worn", true), Kw("bodyworn", true),
        Kw("watchguard", true), Kw("vievu", true), Kw("zepcam", true), Kw("reveal media", true),
        Kw("digital ally", true), Kw("arbitrator", true), Kw("bwc", false), Kw("body cam", true),
    )
    private val DASHCAM = listOf(
        Kw("viofo", true), Kw("blackvue", true), Kw("70mai", true), Kw("nextbase", true),
        Kw("thinkware", true), Kw("ddpai", true), Kw("vantrue", true), Kw("redtiger", true),
        Kw("dashcam", true), Kw("dash cam", true),
    )
    private val WIFI_CAM = listOf(
        Kw("hikvision", true), Kw("ds-2", true), Kw("dahua", true), Kw("reolink", true),
        Kw("wyze", true), Kw("tapo", true), Kw("ezviz", true), Kw("foscam", true), Kw("annke", true),
        Kw("amcrest", true), Kw("lorex", true), Kw("unifi protect", true), Kw("arlo", true),
        Kw("nest cam", true), Kw("eufy", true), Kw("netvue", true), Kw("sv3c", true),
        Kw("ipcam", true), Kw("ip camera", true), Kw("ipc-", true), Kw("-cam", false),
        Kw("camera", false), Kw("gopro", false),
    )
    private val ALPR = listOf(
        Kw("flock", true), Kw("flocksafety", true), Kw("vigilant", true), Kw("platesmart", true),
        Kw("genetec", true), Kw("neology", true), Kw("elsag", true), Kw("rekor", true),
    )
    // SSID names that assert an emergency-service network. Names are cheap to spoof, so POSSIBLE only,
    // but worth surfacing. (UK ESN/Airwave infra does not broadcast open consumer SSIDs — treat with
    // suspicion either way: a real one is surveillance-adjacent, a fake one is a lure.)
    private val EMERGENCY_SSID = listOf(
        Kw("airwave", false), Kw("tetra", false), Kw("police", false), Kw("constabulary", false),
        Kw("npas", false), Kw("bluelight", false), Kw("ambulance", false), Kw("fire service", false),
        Kw("emergency services", false), Kw("esn ", false),
    )

    private fun matchKw(hay: String?, table: List<Kw>): Kw? {
        val h = hay?.lowercase() ?: return null
        if (h.isBlank()) return null
        return table.firstOrNull { it.needle in h }
    }

    private fun conf(likely: Boolean) = if (likely) Confidence.LIKELY else Confidence.POSSIBLE

    // ---- BLE classification ----

    /**
     * Classify a single BLE advert. Order: learned (CONFIRMED) → known consumer tracker → body-cam /
     * camera name heuristic → null (not of interest). Unknown-but-uninteresting adverts return null;
     * the screen's own persistence/tail logic (via [BleTracker]) handles unknown followers separately.
     */
    fun classifyBle(
        name: String?,
        serviceUuids: List<String>,
        manufacturerIds: List<Int>,
        addr: String,
        rssi: Int,
        learned: List<Learned> = emptyList(),
        mfrData: Map<Int, ByteArray> = emptyMap(),
        txPower: Int? = null,
    ): Threat? {
        val t = classifyBleRaw(name, serviceUuids, manufacturerIds, addr, rssi, learned) ?: return null
        return t.copy(band = "2.4 GHz", detail = bleDetail(t.detail, name, serviceUuids, manufacturerIds, mfrData, txPower, rssi, txPower))
    }

    // ---- BLE advert decoding (parse everything the advert exposes into readable text) ----

    /** Bluetooth SIG company identifiers for the vendors we care about (public assigned numbers). */
    fun bleCompanyName(id: Int): String? = when (id) {
        0x004C -> "Apple"
        0x0075 -> "Samsung"
        0x00E0 -> "Google"
        0x0006 -> "Microsoft"
        0x00CC -> "Tile/Life360"
        0x0A38 -> "Chipolo"
        0x0059 -> "Nordic"
        0x0499 -> "Ruuvi"
        0x0001 -> "Nokia"
        0x038F -> "Xiaomi"
        0x0157 -> "Anhui Huami (Amazfit)"
        else -> null
    }

    /** Decode an Apple FindMy / AirTag advert (company 0x004C, type 0x12) into a human status string. */
    fun decodeAppleFindMy(data: ByteArray): String? {
        if (data.size < 2) return null
        // Apple advert: [type][len][status]... type 0x12 = FindMy, 0x07 = AirPods/proximity, 0x10 = Nearby
        val type = data[0].toInt() and 0xFF
        if (type == 0x12) {
            val status = if (data.size >= 3) data[2].toInt() and 0xFF else 0
            // status bit 2 (0x04) = maintained/registered; without it the tag is "separated" (lost mode)
            val registered = status and 0x04 != 0
            val maintained = status and 0x40 != 0  // owner connected recently
            return "Find My beacon · " + when {
                !registered -> "UNREGISTERED (fresh/unpaired tag)"
                maintained -> "owner nearby"
                else -> "SEPARATED — in lost mode, actively tracking"
            } + " (status 0x%02X)".format(status)
        }
        if (type == 0x07) return "Apple proximity/AirPods beacon"
        if (type == 0x10) return "Apple Nearby beacon"
        return "Apple advert type 0x%02X".format(type)
    }

    private fun hex(b: ByteArray, max: Int = 16): String {
        val n = minOf(b.size, max)
        val s = (0 until n).joinToString(" ") { "%02X".format(b[it]) }
        return if (b.size > max) "$s …(${b.size}B)" else s
    }

    /** Build the rich, multi-line detail shown on a BLE device card — everything we can read off it. */
    private fun bleDetail(
        base: String,
        name: String?,
        serviceUuids: List<String>,
        manufacturerIds: List<Int>,
        mfrData: Map<Int, ByteArray>,
        txAdv: Int?,
        rssi: Int,
        txPower: Int?,
    ): String {
        val sb = StringBuilder(base)
        name?.takeIf { it.isNotBlank() }?.let { sb.append("\nName: ").append(it) }
        if (manufacturerIds.isNotEmpty()) {
            sb.append("\nVendor: ").append(manufacturerIds.joinToString(", ") { id ->
                (bleCompanyName(id) ?: "Unknown") + " (0x%04X)".format(id)
            })
        }
        // decode known manufacturer payloads
        mfrData[0x004C]?.let { decodeAppleFindMy(it)?.let { d -> sb.append("\n").append(d) } }
        if (serviceUuids.isNotEmpty()) sb.append("\nServices: ").append(serviceUuids.joinToString(", "))
        // raw manufacturer bytes (so nothing is hidden)
        mfrData.entries.firstOrNull()?.let { (id, bytes) ->
            sb.append("\nMfr data [0x%04X]: ".format(id)).append(hex(bytes))
        }
        txPower?.let { sb.append("\nTX power: ").append(it).append(" dBm · path loss ~").append(it - rssi).append(" dB") }
        return sb.toString()
    }

    private fun classifyBleRaw(
        name: String?,
        serviceUuids: List<String>,
        manufacturerIds: List<Int>,
        addr: String,
        rssi: Int,
        learned: List<Learned>,
    ): Threat? {
        learned.firstOrNull { it.key.equals("ble:$addr", ignoreCase = true) }?.let {
            return Threat(it.category, it.label, "Tagged by you · $addr", Confidence.CONFIRMED, "BLE", addr, rssi)
        }
        val t = BleTracker.classify(
            BleTracker.Sighting(addr, name, serviceUuids, manufacturerIds, rssi, 0L, null, null),
        )
        if (t != BleTracker.TrackerType.NONE) {
            return Threat(
                Category.TRACKER, BleTracker.typeName(t),
                "Known tracker advert" + (name?.let { " · $it" } ?: ""),
                if (t == BleTracker.TrackerType.APPLE_FINDMY) Confidence.LIKELY else Confidence.LIKELY,
                "BLE", addr, rssi,
            )
        }
        matchKw(name, BODYCAM)?.let { return Threat(Category.BODYCAM, "Body-worn camera", "BLE name “$name”", conf(it.likely), "BLE", addr, rssi) }
        matchKw(name, WIFI_CAM)?.let { return Threat(Category.WIFI_CAMERA, "Camera", "BLE name “$name”", conf(it.likely), "BLE", addr, rssi) }
        matchKw(name, DASHCAM)?.let { return Threat(Category.DASHCAM, "Dash-cam", "BLE name “$name”", conf(it.likely), "BLE", addr, rssi) }
        matchKw(name, ALPR)?.let { return Threat(Category.ALPR, "ALPR / plate reader", "BLE name “$name”", conf(it.likely), "BLE", addr, rssi) }
        return null
    }

    // ---- Wi-Fi classification ----

    fun classifyWifi(
        ssid: String,
        bssid: String,
        rssi: Int,
        learned: List<Learned> = emptyList(),
        freqMhz: Int = 0,
        caps: String = "",
    ): Threat? {
        val t = classifyWifiRaw(ssid, bssid, rssi, learned) ?: return null
        val ch = wifiChannel(freqMhz)
        val d = buildString {
            append(t.detail)
            append("\nBSSID: ").append(bssid)
            if (bssid.length >= 8) append("\nOUI: ").append(bssid.take(8).uppercase()).append(" (vendor prefix)")
            if (ch > 0) append("\nChannel ").append(ch).append(" · ").append(wifiBand(freqMhz)).append(" · ").append(freqMhz).append(" MHz")
            append("\nSecurity: ").append(wifiSecurity(caps))
        }
        return t.copy(band = wifiBand(freqMhz), detail = d)
    }

    /** Wi-Fi channel from centre frequency (2.4 / 5 / 6 GHz). 0 if unknown. */
    fun wifiChannel(freqMhz: Int): Int = when {
        freqMhz == 2484 -> 14
        freqMhz in 2412..2472 -> (freqMhz - 2407) / 5
        freqMhz in 5160..5895 -> (freqMhz - 5000) / 5
        freqMhz in 5955..7115 -> (freqMhz - 5950) / 5
        else -> 0
    }

    /** Human security summary from the scan capabilities string. */
    fun wifiSecurity(caps: String): String {
        val c = caps.uppercase()
        return when {
            "WPA3" in c || "SAE" in c -> "WPA3"
            "WPA2" in c || "RSN" in c -> "WPA2"
            "WPA" in c -> "WPA"
            "WEP" in c -> "WEP (weak)"
            c.isBlank() -> "unknown"
            else -> "OPEN (no encryption)"
        }
    }


    private fun classifyWifiRaw(
        ssid: String,
        bssid: String,
        rssi: Int,
        learned: List<Learned>,
    ): Threat? {
        learned.firstOrNull { it.key.equals("wifi:$bssid", ignoreCase = true) }?.let {
            return Threat(it.category, it.label, "Tagged by you · $bssid", Confidence.CONFIRMED, "Wi-Fi", bssid, rssi)
        }
        val s = ssid.trim()
        matchKw(s, BODYCAM)?.let { return Threat(Category.BODYCAM, "Body-worn camera", "SSID “$s”", conf(it.likely), "Wi-Fi", bssid, rssi) }
        matchKw(s, WIFI_CAM)?.let { return Threat(Category.WIFI_CAMERA, "Wi-Fi camera", "SSID “$s”", conf(it.likely), "Wi-Fi", bssid, rssi) }
        matchKw(s, DASHCAM)?.let { return Threat(Category.DASHCAM, "Dash-cam", "SSID “$s”", conf(it.likely), "Wi-Fi", bssid, rssi) }
        matchKw(s, ALPR)?.let { return Threat(Category.ALPR, "ALPR / plate reader", "SSID “$s”", conf(it.likely), "Wi-Fi", bssid, rssi) }
        matchKw(s, EMERGENCY_SSID)?.let { return Threat(Category.EMERGENCY, "Emergency-service SSID", "SSID “$s” (name only — may be a lure)", conf(it.likely), "Wi-Fi", bssid, rssi) }
        return null
    }

    // ---- RF bands (Flipper CC1101 spectrum sweep) ----

    /** [cc1101] = the Flipper's CC1101 can physically tune this range (≈300–348 / 387–464 / 779–928). */
    data class RfBand(
        val id: String,
        val name: String,
        val startHz: Long,
        val stopHz: Long,
        val note: String,
        val cc1101: Boolean,
        val category: Category,
    )

    /**
     * Bands worth a presence check. Airwave (UK emergency TETRA handset-receive) sits in the CC1101's
     * 387–464 MHz window, so the Flipper can measure energy there. The analog-camera / ESN bands are
     * listed for honesty but marked unreachable — the UI shows them as info, never as a sweep result.
     */
    val RF_BANDS = listOf(
        RfBand("airwave", "Airwave (UK emergency TETRA)", 390_000_000, 395_000_000,
            "Police/fire/ambulance handset-receive band. Encrypted — presence only, never content.", true, Category.EMERGENCY),
        RfBand("covert433", "433 MHz SRD", 433_050_000, 434_790_000,
            "Common covert audio/telemetry TX band — but also your own fobs/sensors live here.", true, Category.COVERT_RF),
        RfBand("covert868", "868 MHz SRD", 868_000_000, 868_600_000,
            "EU SRD band used by some covert transmitters and alarm/sensor gear.", true, Category.COVERT_RF),
        RfBand("fpv58", "5.8 GHz analog FPV camera", 5_725_000_000, 5_875_000_000,
            "Analog spy/FPV cameras. Out of CC1101 reach — needs an SDR at 5.8 GHz.", false, Category.WIFI_CAMERA),
        RfBand("fpv12", "1.2 GHz analog camera", 1_080_000_000, 1_300_000_000,
            "Legacy analog wireless cameras. Out of CC1101 reach.", false, Category.WIFI_CAMERA),
        RfBand("esn", "ESN / 4G (UK emergency data)", 1_805_000_000, 1_880_000_000,
            "UK Emergency Services Network rides commercial 4G Band 3 — indistinguishable from normal LTE; not sweepable.", false, Category.EMERGENCY),
    )

    /**
     * Decide whether a band shows activity from a CC1101 spectrum sweep restricted to that band.
     * Heuristic: a peak that clears both an absolute floor and the band's own median by a margin — so
     * a flat noise floor doesn't trip it, only a real carrier does. Returns null when quiet/empty.
     * @param floorDbm absolute gate (CC1101 RSSI is negative dBm; -90 ≈ a clearly-present signal).
     * @param marginDb how far the peak must exceed the band median.
     */
    fun rfThreat(band: RfBand, points: List<SpecPoint>, floorDbm: Int = -92, marginDb: Int = 10): Threat? {
        if (!band.cc1101 || points.isEmpty()) return null
        val inBand = points.filter { it.freqHz.toLong() in band.startHz..band.stopHz }
        if (inBand.isEmpty()) return null
        val peak = inBand.maxByOrNull { it.rssi } ?: return null
        val median = inBand.map { it.rssi }.sorted()[inBand.size / 2]
        if (peak.rssi < floorDbm || peak.rssi - median < marginDb) return null
        val mhz = peak.freqHz / 1_000_000.0
        return Threat(
            band.category,
            if (band.category == Category.EMERGENCY) "Emergency-service RF active" else "Carrier in ${band.name}",
            "Peak %.3f MHz @ %d dBm (band median %d) — %s".format(mhz, peak.rssi, median, band.note),
            Confidence.POSSIBLE, "RF", "${band.id}@${peak.freqHz}", peak.rssi,
            band = "%.0f MHz".format(mhz),
        )
    }

    /** Overall exposure score 0–100 from the live threat set, weighted by confidence × category. */
    fun score(threats: List<Threat>): Int {
        if (threats.isEmpty()) return 0
        var s = 0
        for (t in threats) {
            val base = when (t.category) {
                Category.EMERGENCY -> 22
                Category.BODYCAM, Category.ALPR -> 20
                Category.TRACKER -> 18
                Category.WIFI_CAMERA, Category.DASHCAM -> 12
                Category.COVERT_RF -> 10
                Category.ATTACK -> 24
                Category.LEARNED -> 25
            }
            val w = when (t.confidence) { Confidence.CONFIRMED -> 1.0; Confidence.LIKELY -> 0.7; Confidence.POSSIBLE -> 0.4 }
            s += (base * w).toInt()
        }
        return s.coerceIn(0, 100)
    }

    fun categoryLabel(c: Category): String = when (c) {
        Category.TRACKER -> "Trackers"
        Category.BODYCAM -> "Body-worn cameras"
        Category.DASHCAM -> "Dash-cams"
        Category.WIFI_CAMERA -> "Cameras"
        Category.ALPR -> "Plate readers (ALPR)"
        Category.EMERGENCY -> "Emergency-service"
        Category.COVERT_RF -> "Covert RF"
        Category.ATTACK -> "Active attack"
        Category.LEARNED -> "Tagged devices"
    }
}
