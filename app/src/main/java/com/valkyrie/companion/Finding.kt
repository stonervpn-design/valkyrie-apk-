package com.valkyrie.companion

/**
 * Command Deck — a result any tool can push into the shared findings store, which the engagement
 * report renders. Pure Kotlin (no Android deps); the SharedPreferences wrapper is [FindingsStore].
 */
enum class Severity { INFO, LOW, MEDIUM, HIGH, CRITICAL }

data class Finding(
    val id: String,
    val tsMs: Long,
    val targetId: String?,
    val source: String,
    val severity: Severity,
    val title: String,
    val detail: String,
)

/** Reversible single-line encoding, same scheme as [TargetCodec]. */
object FindingCodec {
    private const val FS = '\u001e'
    private const val NULL = "\u0000"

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

    fun encode(f: Finding): String = listOf(
        f.id, f.tsMs.toString(), f.targetId ?: NULL, f.source, f.severity.name, f.title, f.detail,
    ).joinToString(FS.toString()) { esc(it) }

    fun decode(s: String): Finding? {
        if (s.isEmpty()) return null
        val p = s.split(FS).map { unesc(it) }
        if (p.size != 7) return null
        val ts = p[1].toLongOrNull() ?: return null
        val sev = Severity.entries.firstOrNull { it.name == p[4] } ?: return null
        return Finding(p[0], ts, p[2].takeIf { it != NULL }, p[3], sev, p[5], p[6])
    }
}
