package com.valkyrie.companion

/**
 * Blue-team WiFi security auditor. Pure capability-string classification — no Android deps,
 * unit-tested. The screen feeds the visible APs (from WifiManager, with their raw capabilities) and
 * this grades each: OPEN and WEP are critical (no / broken encryption), WPS and WPA-TKIP are warnings
 * (pixie-dust-attackable / deprecated cipher), modern WPA2-CCMP / WPA3-SAE are OK.
 *
 * Audits the networks AROUND you (your own + neighbours'); it's read-only — nothing is transmitted.
 */
object WifiAudit {
    enum class Risk { OPEN, WEP, WPS, WPA_TKIP, OK }

    data class ScanRow(val ssid: String, val bssid: String, val capabilities: String, val freqMhz: Int, val rssi: Int)

    data class Finding(val ssid: String, val bssid: String, val risk: Risk, val detail: String, val rssi: Int)

    fun isCritical(r: Risk) = r == Risk.OPEN || r == Risk.WEP

    fun classify(row: ScanRow): Finding {
        val c = row.capabilities.uppercase()
        val hasRsn = "RSN" in c || "WPA2" in c || "SAE" in c || "WPA3" in c
        val hasWpa1 = "WPA-" in c || ("WPA" in c && !hasRsn)
        val risk = when {
            "WEP" in c -> Risk.WEP
            !hasRsn && !hasWpa1 -> Risk.OPEN // no encryption advertised at all
            "WPS" in c -> Risk.WPS
            hasWpa1 && !hasRsn -> Risk.WPA_TKIP
            else -> Risk.OK
        }
        val detail = when (risk) {
            Risk.OPEN -> "Open network — no encryption; anyone can read the traffic."
            Risk.WEP -> "WEP — broken; crackable in minutes. Treat as open."
            Risk.WPS -> "WPS is on — vulnerable to pixie-dust / PIN brute. Turn WPS off."
            Risk.WPA_TKIP -> "WPA/TKIP only — deprecated cipher. Move to WPA2-CCMP or WPA3."
            Risk.OK -> "WPA2/WPA3 — modern encryption."
        }
        return Finding(row.ssid.ifBlank { "<hidden>" }, row.bssid, risk, detail, row.rssi)
    }

    /** Audit all rows; findings worst-first, OK excluded. */
    fun audit(aps: List<ScanRow>): List<Finding> =
        aps.map(::classify).filter { it.risk != Risk.OK }.sortedWith(
            compareBy<Finding> { it.risk.ordinal }.thenByDescending { it.rssi },
        )
}
