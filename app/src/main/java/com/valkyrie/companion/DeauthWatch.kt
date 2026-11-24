package com.valkyrie.companion

/**
 * Blue-team deauth-flood detector. Pure parsing — no Android deps, unit-tested. A phone can't sniff
 * 802.11 management frames (no monitor mode), so this rides the BFFB's `sniffdeauth` (a Marauder
 * section): each reported deauth/disassoc frame folds into a count per attacker, and a burst over the
 * threshold raises a "you're being deauthed" alert. The line format varies across builds, so the
 * parser is tolerant — a deauth/disassoc keyword plus a MAC, not the command echo or help text.
 */
object DeauthWatch {
    private val MAC = Regex("""[0-9A-Fa-f]{2}(?::[0-9A-Fa-f]{2}){5}""")

    data class DeauthFrame(val src: String?, val dst: String?)

    fun isDeauthLine(line: String): Boolean {
        val l = line.trim()
        if (l.isEmpty() || l.startsWith("›") || l.startsWith("#") || l.startsWith("[relay]")) return false
        val lo = l.lowercase()
        if ("deauth" !in lo && "disassoc" !in lo) return false
        return MAC.containsMatchIn(l)
    }

    fun parse(line: String): DeauthFrame? {
        if (!isDeauthLine(line)) return null
        val macs = MAC.findAll(line).map { it.value }.toList()
        return DeauthFrame(macs.getOrNull(0), macs.getOrNull(1))
    }

    data class Summary(val total: Int, val bySrc: Map<String, Int>, val flood: Boolean)

    fun summarize(lines: List<String>, floodThreshold: Int): Summary {
        val frames = lines.mapNotNull(::parse)
        val bySrc = frames.mapNotNull { it.src?.lowercase() }.groupingBy { it }.eachCount()
        return Summary(frames.size, bySrc, frames.size >= floodThreshold)
    }
}
