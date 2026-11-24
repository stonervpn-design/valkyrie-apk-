package com.valkyrie.companion

/**
 * ValkyrieWPS ESP32 serial protocol — command strings and output parsers. The board runs at 115200 8N1
 * and requires CRLF line endings. Responses are pipe-delimited: `TAG|field|field|…`.
 */
object ValkyrieWps {

    data class Ap(
        val ssid: String,
        val bssid: String,
        val channel: Int,
        val rssi: Int,
        val auth: String,
        val wps: Boolean,
    )

    data class Probe(val mac: String, val ssid: String, val rssi: Int, val channel: Int)

    /** Parse an `AP|ssid|bssid|ch|rssi|auth|WPS` line from a SCAN response. */
    fun parseAp(line: String): Ap? {
        if (!line.startsWith("AP|")) return null
        val p = line.split("|")
        if (p.size < 6) return null
        return Ap(
            ssid = p[1],
            bssid = p[2],
            channel = p[3].toIntOrNull() ?: return null,
            rssi = p[4].toIntOrNull() ?: return null,
            auth = p[5],
            wps = p.getOrNull(6) == "WPS",
        )
    }

    /** Parse a `PROBE|mac|ssid|rssi|ch` line. */
    fun parseProbe(line: String): Probe? {
        if (!line.startsWith("PROBE|")) return null
        val p = line.split("|")
        if (p.size < 5) return null
        return Probe(p[1], p[2], p[3].toIntOrNull() ?: return null, p[4].toIntOrNull() ?: return null)
    }

    fun parseDeauthProg(line: String): Int? {
        if (!line.startsWith("DEAUTH_PROG|")) return null
        return line.substringAfter("DEAUTH_PROG|").toIntOrNull()
    }

    fun parseScanDone(line: String): Int? {
        if (!line.startsWith("SCAN_DONE|")) return null
        return line.substringAfter("SCAN_DONE|").toIntOrNull()
    }

    // Commands (all need CRLF, handled by the link)
    const val SCAN = "SCAN"
    const val STOP = "STOP"
    const val INFO = "INFO"
    const val HELP = "HELP"
    const val WPS_PBC = "WPS_PBC"
    const val BEACON_CLEAR = "BEACON_CLEAR"
    fun deauth(bssid: String, ch: Int, n: Int = 200) = "DEAUTH $bssid $ch $n"
    fun probe(ch: Int = 0, sec: Int = 30) = if (ch > 0) "PROBE $ch $sec" else "PROBE"
    fun beaconAdd(ssid: String) = "BEACON_ADD $ssid"
    fun beaconGo(ch: Int = 1, sec: Int = 30) = "BEACON_GO $ch $sec"
}
