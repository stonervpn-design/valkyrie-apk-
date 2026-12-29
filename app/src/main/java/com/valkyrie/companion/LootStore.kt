package com.valkyrie.companion

import androidx.core.content.edit
import android.content.Context

/**
 * SharedPreferences-backed loot vault. Encoding is covered by [LootCodec] tests; this is the Android
 * wrapper (add / list / search / update status / delete / export).
 */
class LootStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("deck_loot", Context.MODE_PRIVATE)

    fun add(l: Loot) {
        val set = (prefs.getStringSet(KEY, emptySet()) ?: emptySet()).toMutableSet()
        set.add(LootCodec.encode(l))
        prefs.edit { putStringSet(KEY, set) }
    }

    fun all(): List<Loot> =
        (prefs.getStringSet(KEY, emptySet()) ?: emptySet())
            .mapNotNull { LootCodec.decode(it) }
            .sortedByDescending { it.tsMs }

    fun setStatus(id: String, status: LootStatus) {
        val updated = all().map { if (it.id == id) it.copy(status = status) else it }
        save(updated)
    }

    fun delete(id: String) = save(all().filterNot { it.id == id })

    fun clear() = prefs.edit { remove(KEY) }

    fun newId(): String = "l" + System.currentTimeMillis().toString(36) + (0..0xFFFF).random().toString(36)

    fun export(): String = buildString {
        append("# Valkyrie loot export\n\n")
        all().forEach {
            append("## [").append(it.kind.name).append("] ").append(it.name)
                .append(" (").append(it.status.name).append(")\n")
            append(it.value).append("\n\n")
        }
    }

    private fun save(list: List<Loot>) =
        prefs.edit { putStringSet(KEY, list.map { LootCodec.encode(it) }.toSet()) }

    private companion object {
        const val KEY = "loot"
    }
}
