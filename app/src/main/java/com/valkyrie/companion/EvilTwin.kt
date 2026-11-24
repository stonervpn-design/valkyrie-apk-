package com.valkyrie.companion

/**
 * Blue-team evil-twin / rogue-AP detection. Pure logic over WiFi observations — no Android deps,
 * unit-tested. The phone's own WiFi scan ([WifiBandScanner]) feeds [Observation]s; the user pins the
 * real BSSID(s) of the networks they trust, and [analyze] flags the classic rogue-AP signatures:
 *
 *   - IMPOSTOR   : a trusted SSID is broadcast by a BSSID that isn't on its trusted list — someone
 *                  has stood up an AP with your network's name on their own radio.
 *   - OPEN_CLONE : a trusted, *secured* SSID is ALSO seen wide open — the downgrade/captive-portal
 *                  bait an evil twin uses to get you to associate without the password.
 *   - TWIN       : an *untrusted* SSID on 2+ distinct BSSIDs — could be a legit mesh/extender, so
 *                  it's informational until you pin which BSSID is the real one.
 *
 * Security (open vs. secured) comes from the Android scan's capabilities string, mapped to a plain
 * [Observation.secure] boolean by the screen so this core stays testable.
 */
object EvilTwin {
    enum class Severity { INFO, WARN, CRITICAL }
    enum class Kind { IMPOSTOR, OPEN_CLONE, TWIN }

    /** One AP seen in a scan. [secure] = the capabilities advertised any of WPA/WPA2/WPA3/WEP. */
    data class Observation(
        val ssid: String,
        val bssid: String,
        val freqMhz: Int,
        val rssi: Int,
        val secure: Boolean,
    )

    data class Finding(
        val kind: Kind,
        val severity: Severity,
        val ssid: String,
        val bssids: List<String>, // the suspicious BSSID(s)
        val detail: String,
    )

    private fun norm(b: String) = b.trim().lowercase()

    /**
     * @param obs      current scan observations.
     * @param trusted  SSID -> the set of BSSIDs the user has pinned as the real AP(s) for it.
     * @return findings, most-severe first (stable within a severity).
     */
    fun analyze(obs: List<Observation>, trusted: Map<String, Set<String>>): List<Finding> {
        val out = ArrayList<Finding>()
        val trustedNorm = trusted.mapValues { (_, v) -> v.map(::norm).toSet() }
        val bySsid = obs.filter { it.ssid.isNotBlank() }.groupBy { it.ssid }
        for ((ssid, group) in bySsid) {
            val distinct = group.distinctBy { norm(it.bssid) } // one physical AP counted once
            val trust = trustedNorm[ssid]
            if (trust != null) {
                val rogue = distinct.filter { norm(it.bssid) !in trust }
                if (rogue.isNotEmpty()) {
                    val openRogue = rogue.filter { !it.secure }
                    val trustedIsSecured = distinct.any { norm(it.bssid) in trust && it.secure }
                    if (openRogue.isNotEmpty() && trustedIsSecured) {
                        out.add(
                            Finding(
                                Kind.OPEN_CLONE, Severity.CRITICAL, ssid, openRogue.map { it.bssid },
                                "Your secured “$ssid” is also being broadcast WIDE OPEN — classic captive-portal bait.",
                            ),
                        )
                    }
                    out.add(
                        Finding(
                            Kind.IMPOSTOR, Severity.CRITICAL, ssid, rogue.map { it.bssid },
                            "“$ssid” is on ${rogue.size} BSSID(s) you haven’t trusted — someone may be cloning it.",
                        ),
                    )
                }
            } else if (distinct.size >= 2) {
                out.add(
                    Finding(
                        Kind.TWIN, Severity.WARN, ssid, distinct.map { it.bssid },
                        "“$ssid” appears on ${distinct.size} BSSIDs — mesh/extender, or a twin. Pin the real one to be sure.",
                    ),
                )
            }
        }
        return out.sortedByDescending { it.severity.ordinal }
    }

    /** True when any finding is CRITICAL — drives the detector's alert banner. */
    fun hasCritical(findings: List<Finding>) = findings.any { it.severity == Severity.CRITICAL }

    /** Map an Android scan capabilities string to [Observation.secure]. */
    fun capabilitiesAreSecure(capabilities: String?): Boolean {
        val c = capabilities?.uppercase() ?: return false
        return "WPA" in c || "RSN" in c || "WEP" in c || "PSK" in c || "SAE" in c
    }
}
