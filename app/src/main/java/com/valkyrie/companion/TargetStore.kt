package com.valkyrie.companion

import androidx.core.content.edit
import android.content.Context

/**
 * SharedPreferences-backed store for Command Deck [Target]s. Encoding correctness is covered by
 * [TargetCodec] unit tests; this class is the thin Android wrapper (CRUD + active selection).
 */
class TargetStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("deck_targets", Context.MODE_PRIVATE)

    fun all(): List<Target> =
        (prefs.getStringSet(KEY, emptySet()) ?: emptySet())
            .mapNotNull { TargetCodec.decode(it) }
            .sortedBy { it.label.lowercase() }

    fun upsert(t: Target) = save(all().filterNot { it.id == t.id } + t)

    fun delete(id: String) {
        save(all().filterNot { it.id == id })
        if (prefs.getString(ACTIVE, null) == id) setActive(null)
    }

    /** The currently selected target, or null. Read defensively — may be null when none is set or
     * the active one was deleted. */
    val active: Target?
        get() {
            val id = prefs.getString(ACTIVE, null) ?: return null
            return all().firstOrNull { it.id == id }
        }

    fun setActive(id: String?) = prefs.edit {
        if (id == null) remove(ACTIVE) else putString(ACTIVE, id)
    }

    fun newId(): String = "t" + System.currentTimeMillis().toString(36) + (0..0xFFFF).random().toString(36)

    private fun save(list: List<Target>) =
        prefs.edit { putStringSet(KEY, list.map { TargetCodec.encode(it) }.toSet()) }

    private companion object {
        const val KEY = "targets"
        const val ACTIVE = "active_id"
    }
}
