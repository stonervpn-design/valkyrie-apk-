package com.valkyrie.companion

/**
 * Loot vault — captured material (handshakes, hashes, dumps, creds, files, notes) in one searchable
 * store, each with a crack-queue status. Pure model + codec; [LootStore] is the Android wrapper.
 */
enum class LootKind { HANDSHAKE, HASH, DUMP, CRED, FILE, NOTE }
enum class LootStatus { NEW, QUEUED, CRACKED }

data class Loot(
    val id: String,
    val tsMs: Long,
    val targetId: String?,
    val kind: LootKind,
    val name: String,
    val value: String,
    val status: LootStatus = LootStatus.NEW,
)

object LootCodec {
    private const val FS = '\u001e'
    private const val NULL = "\u0000"

    private fun esc(s: String) = buildString(s.length) {
        for (c in s) when (c) { '\\' -> append("\\\\"); FS -> append("\\F"); else -> append(c) }
    }

    private fun unesc(s: String) = buildString(s.length) {
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) { append(if (s[i + 1] == 'F') FS else s[i + 1]); i += 2 }
            else { append(c); i++ }
        }
    }

    fun encode(l: Loot): String = listOf(
        l.id, l.tsMs.toString(), l.targetId ?: NULL, l.kind.name, l.name, l.value, l.status.name,
    ).joinToString(FS.toString()) { esc(it) }

    fun decode(s: String): Loot? {
        if (s.isEmpty()) return null
        val p = s.split(FS).map { unesc(it) }
        if (p.size != 7) return null
        val ts = p[1].toLongOrNull() ?: return null
        val kind = LootKind.entries.firstOrNull { it.name == p[3] } ?: return null
        val status = LootStatus.entries.firstOrNull { it.name == p[6] } ?: return null
        return Loot(p[0], ts, p[2].takeIf { it != NULL }, kind, p[4], p[5], status)
    }
}
