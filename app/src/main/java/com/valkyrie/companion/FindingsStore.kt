package com.valkyrie.companion

import androidx.core.content.edit
import android.content.Context

/**
 * SharedPreferences-backed store for Command Deck [Finding]s. Any wired tool pushes results here;
 * [EngagementReport.buildFromFindings] renders them. Encoding is covered by [FindingCodec] tests.
 */
class FindingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("deck_findings", Context.MODE_PRIVATE)

    fun add(f: Finding) {
        val set = (prefs.getStringSet(KEY, emptySet()) ?: emptySet()).toMutableSet()
        set.add(FindingCodec.encode(f))
        prefs.edit { putStringSet(KEY, set) }
    }

    fun all(): List<Finding> =
        (prefs.getStringSet(KEY, emptySet()) ?: emptySet())
            .mapNotNull { FindingCodec.decode(it) }
            .sortedByDescending { it.tsMs }

    fun clear() = prefs.edit { remove(KEY) }

    fun newId(): String = "f" + System.currentTimeMillis().toString(36) + (0..0xFFFF).random().toString(36)

    private companion object {
        const val KEY = "findings"
    }
}
