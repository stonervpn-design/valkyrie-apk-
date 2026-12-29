package com.valkyrie.companion

import androidx.core.content.edit
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * Persistent state for Glitch, the valkyriefire pwnagotchi. One real number: pwnd = how many Wi-Fi
 * handshakes the BFFB has actually captured. Glitch EVOLVES with it through the ONYX forms —
 * kit → valkyrie → blaze (sword warrior) → shadow (the glitch endgame). Stored in SharedPreferences so
 * progress survives restarts; mirrored into a Compose state so the pet screen updates live when a
 * capture lands (MarauderScreen bumps it on every new handshake).
 */
object PetState {
    private const val PREF = "valkyrie_pet"
    private const val K_PWND = "pwnd"

    /** Real captured-handshake tally (−1 until first loaded from prefs). */
    var pwnd by mutableIntStateOf(-1); private set

    val forms = arrayOf("kit", "valkyrie", "blaze", "shadow")
    val formTitles = arrayOf("Kit", "Valkyrie", "Blaze", "Glitch")

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun ensureLoaded(ctx: Context) { if (pwnd < 0) pwnd = prefs(ctx).getInt(K_PWND, 0) }

    /** Record [n] freshly captured handshakes. */
    fun addPwnd(ctx: Context, n: Int = 1) {
        ensureLoaded(ctx)
        pwnd = (pwnd + n).coerceAtLeast(0)
        prefs(ctx).edit { putInt(K_PWND, pwnd) }
    }

    fun level(p: Int = pwnd.coerceAtLeast(0)): Int = 1 + p
    fun formIdx(level: Int): Int = when { level >= 10 -> 3; level >= 7 -> 2; level >= 4 -> 1; else -> 0 }

    /** pwnd needed to reach the next form (0 if already shadow/glitch). */
    fun toNextForm(p: Int = pwnd.coerceAtLeast(0)): Int {
        val lvl = level(p)
        val next = when { lvl < 4 -> 4; lvl < 7 -> 7; lvl < 10 -> 10; else -> return 0 }
        return (next - lvl).coerceAtLeast(0)
    }
}
