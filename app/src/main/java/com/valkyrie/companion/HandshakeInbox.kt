package com.valkyrie.companion

/**
 * Red-team handshake inbox. Pure hc22000 parsing — no Android deps, unit-tested. Turns the WPA
 * handshakes the app collects (auto-shipped from the Marauder captures, or imported from a .hc22000
 * file) into a structured, de-duplicated list (type + AP/STA MAC + SSID) for the crack queue.
 *
 * hc22000 line: `WPA*TYPE*HASH*MAC_AP*MAC_STA*ESSID_hex*...`  (TYPE 01 = PMKID, 02 = EAPOL).
 */
object HandshakeInbox {
    enum class Type { PMKID, EAPOL, UNKNOWN }

    data class Entry(val type: Type, val apMac: String, val staMac: String, val essid: String, val raw: String)

    fun hexToAscii(hex: String): String {
        val clean = hex.filter { it in "0123456789abcdefABCDEF" }
        if (clean.isEmpty() || clean.length % 2 != 0) return ""
        return try {
            String(clean.chunked(2).map { it.toInt(16).toByte() }.toByteArray(), Charsets.UTF_8)
        } catch (e: Exception) {
            ""
        }
    }

    private fun fmtMac(h: String): String {
        val c = h.lowercase().filter { it in "0123456789abcdef" }
        return if (c.length == 12) c.chunked(2).joinToString(":") else h
    }

    fun parse(line: String): Entry? {
        val p = line.trim().split("*")
        if (p.size < 6 || !p[0].equals("WPA", ignoreCase = true)) return null
        val type = when (p[1]) { "01" -> Type.PMKID; "02" -> Type.EAPOL; else -> Type.UNKNOWN }
        return Entry(type, fmtMac(p[3]), fmtMac(p[4]), hexToAscii(p[5]), line.trim())
    }

    /** Parse + de-dupe by (type, AP, STA); insertion order preserved. */
    fun fold(lines: List<String>): List<Entry> {
        val out = LinkedHashMap<String, Entry>()
        for (ln in lines) {
            val e = parse(ln) ?: continue
            out[e.type.name + "|" + e.apMac + "|" + e.staMac] = e
        }
        return out.values.toList()
    }
}
