package com.valkyrie.companion

/**
 * Red-team probe-request harvester. Pure parsing — no Android deps, unit-tested. Drives the BFFB's
 * `sniffprobe` and turns each probe-request line into a (client MAC -> SSID) pair: the Preferred
 * Network List a nearby phone/laptop leaks when it actively hunts for networks it has joined before.
 *
 * That PNL is directly actionable — it's exactly the SSID set a Karma / beacon attack would answer —
 * and it also feeds the Blue side (an SSID a device begs for is a name an evil twin would clone).
 *
 * The line format varies across Marauder builds, so [parse] is deliberately tolerant: it takes the
 * FROM address as the client (falling back to the first non-broadcast MAC) and the text after
 * `SSID:` (or a quoted string) as the network. Lines without both a client and a non-empty SSID
 * (wildcard probes) are dropped. The screen also shows the raw console so nothing is hidden if a
 * build prints a shape this doesn't recognise.
 */
object ProbeSniff {
    data class Probe(val clientMac: String, val ssid: String)

    private val MAC = Regex("""[0-9A-Fa-f]{2}(?::[0-9A-Fa-f]{2}){5}""")
    private const val BROADCAST = "ff:ff:ff:ff:ff:ff"

    private fun isBroadcast(mac: String) = mac.equals(BROADCAST, ignoreCase = true)
    private fun isZero(mac: String) = mac.replace(":", "").all { it == '0' }

    fun parse(line: String): Probe? {
        if (line.isBlank()) return null
        val fromIdx = line.indexOf("FROM:", ignoreCase = true)
        val client = if (fromIdx >= 0) MAC.find(line.substring(fromIdx))?.value
        else MAC.findAll(line).map { it.value }.firstOrNull { !isBroadcast(it) }
        if (client == null || isBroadcast(client) || isZero(client)) return null
        val ssid = extractSsid(line)?.takeIf { it.isNotBlank() } ?: return null
        return Probe(client, ssid)
    }

    private val QUOTED = Regex("""['"]([^'"]{1,32})['"]""")

    private fun extractSsid(line: String): String? {
        val k = line.indexOf("SSID:", ignoreCase = true)
        if (k >= 0) {
            var rest = line.substring(k + 5).trim()
            if (rest.length >= 2 && (rest.first() == '\'' || rest.first() == '"')) {
                rest = rest.trim('\'', '"').trim()
            }
            return rest.take(32)
        }
        return QUOTED.find(line)?.groupValues?.get(1)
    }

    /** A tiny OUI table — the main signal is randomised (privacy) MACs, which are flagged directly. */
    private val OUI = mapOf(
        "3C:15:C2" to "Apple", "F0:18:98" to "Apple", "A4:83:E7" to "Apple",
        "FC:FB:FB" to "Cisco", "00:1A:11" to "Google", "DA:A1:19" to "Google",
        "AC:DE:48" to "Intel", "24:0A:C4" to "Espressif", "DC:A6:32" to "Raspberry Pi",
        "00:17:88" to "Philips Hue", "50:C7:BF" to "TP-Link",
    )

    /** Vendor for a MAC: "randomised" for a privacy MAC, a known OUI name, or "" if unknown. */
    fun vendor(mac: String): String {
        val first = mac.take(2).toIntOrNull(16) ?: return ""
        if (first and 0x02 != 0) return "randomised"
        return OUI[mac.take(8).uppercase()] ?: ""
    }

    /** Fold probe lines into client MAC (lowercased) -> the set of SSIDs it probed for. */
    fun fold(lines: List<String>): Map<String, Set<String>> {
        val out = LinkedHashMap<String, MutableSet<String>>()
        for (l in lines) {
            val p = parse(l) ?: continue
            out.getOrPut(p.clientMac.lowercase()) { LinkedHashSet() }.add(p.ssid)
        }
        return out
    }
}
