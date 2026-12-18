package com.valkyrie.companion

/**
 * Command Deck — the typed target a tool acts on. Pure Kotlin (no Android deps) so the codec and
 * validation are unit-tested; the SharedPreferences wrapper lives in [TargetStore].
 */
enum class TargetType { IPV4, CIDR, HOST, URL, WIFI, BLE_MAC, NFC_UID, SUBGHZ, CAR }

data class Target(
    val id: String,
    val label: String,
    val type: TargetType,
    val value: String,
    val meta: Map<String, String> = emptyMap(),
)

/**
 * Reversible single-line encoding for SharedPreferences string sets. One field separator (FS),
 * backslash-escaped so any character — delimiters, newlines, unicode — round-trips intact.
 */
object TargetCodec {
    private const val FS = '\u001e'

    private fun esc(s: String): String = buildString(s.length) {
        for (c in s) when (c) {
            '\\' -> append("\\\\")
            FS -> append("\\F")
            else -> append(c)
        }
    }

    private fun unesc(s: String): String = buildString(s.length) {
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                append(if (s[i + 1] == 'F') FS else s[i + 1]); i += 2
            } else {
                append(c); i++
            }
        }
    }

    fun encode(t: Target): String {
        val parts = mutableListOf(t.id, t.label, t.type.name, t.value, t.meta.size.toString())
        t.meta.forEach { (k, v) -> parts.add(k); parts.add(v) }
        return parts.joinToString(FS.toString()) { esc(it) }
    }

    fun decode(s: String): Target? {
        if (s.isEmpty()) return null
        val parts = s.split(FS).map { unesc(it) }
        if (parts.size < 5) return null
        val type = TargetType.entries.firstOrNull { it.name == parts[2] } ?: return null
        val mc = parts[4].toIntOrNull() ?: return null
        if (mc < 0 || parts.size != 5 + mc * 2) return null
        val meta = buildMap { for (i in 0 until mc) put(parts[5 + i * 2], parts[6 + i * 2]) }
        return Target(parts[0], parts[1], type, parts[3], meta)
    }
}

/** Per-type normalization + validation. Returns the canonical value, or null if invalid. */
object TargetValidator {
    private fun isIpv4(s: String): Boolean {
        val o = s.split(".")
        if (o.size != 4) return false
        return o.all { p -> p.isNotEmpty() && p.all(Char::isDigit) && (p.toIntOrNull() ?: -1) in 0..255 }
    }

    fun normalize(type: TargetType, raw: String): String? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        return when (type) {
            TargetType.IPV4 -> if (isIpv4(s)) s else null
            TargetType.CIDR -> {
                val parts = s.split("/")
                if (parts.size != 2) return null
                val prefix = parts[1].toIntOrNull() ?: return null
                if (prefix !in 0..32 || !isIpv4(parts[0])) null else s
            }
            TargetType.HOST, TargetType.WIFI, TargetType.CAR -> s
            TargetType.URL -> if (s.startsWith("http://") || s.startsWith("https://")) s else "http://$s"
            TargetType.BLE_MAC -> {
                val up = s.uppercase()
                if (Regex("^([0-9A-F]{2}:){5}[0-9A-F]{2}$").matches(up)) up else null
            }
            TargetType.NFC_UID -> {
                val h = s.replace(" ", "").replace(":", "").uppercase()
                if (h.isNotEmpty() && h.length % 2 == 0 && h.all { it in '0'..'9' || it in 'A'..'F' }) h else null
            }
            TargetType.SUBGHZ -> if (s.toDoubleOrNull() != null) s else null
        }
    }
}
