package com.valkyrie.companion

/**
 * Red-team SSID-attack session builder. Pure command-string logic — no Android deps, unit-tested.
 * The screen lets the user curate a list of target SSIDs (typed, or imported from a scan / the Probe
 * Harvester); this turns that list + a chosen [Mode] into the exact Marauder command sequence.
 *
 * Marauder-syntax gotchas this builder handles (verified against ESP32 Marauder CommandLine.cpp):
 *  - `ssid -a -n <name>` reads only ONE token → multi-word names truncate. We QUOTE the name.
 *  - names can't contain `"`/`'` (they break the tokenizer) → stripped in [sanitize].
 *  - the SSID list is cleared with `clearlist -s` (NOT `-c`, which clears stations).
 *  - `attack ...` is silently IGNORED while a scan is running → we `stopscan` first.
 *  - the board can't beacon ~1000 SSIDs at once and floods its UART → push is capped to [MAX_PUSH].
 */
object SsidAttack {
    enum class Mode(val label: String, val launch: String, val usesList: Boolean) {
        BEACON_LIST("Beacon spam (list)", "attack -t beacon -l", true),
        PROBE_FLOOD("Probe flood", "attack -t probe", true),
        BEACON_RANDOM("Beacon spam (random)", "attack -t beacon -r", false),
        RICKROLL("Rickroll beacons", "attack -t rickroll", false),
    }

    const val CLEAR = "clearlist -s"   // -s = clear the SSID list (-c would clear STATIONS)
    const val STOP = "stopscan"
    const val MAX_PUSH = 100           // Marauder-safe cap — it can't beacon ~1000 at once

    /** Return a valid SSID (trimmed, quotes stripped) or null if empty / >32 bytes / control chars. */
    fun sanitize(name: String): String? {
        // quotes break Marauder's parseCommand tokenizer even inside a quoted arg — strip them
        val n = name.trim().replace("\"", "").replace("'", "").trim()
        if (n.isEmpty()) return null
        if (n.toByteArray(Charsets.UTF_8).size > 32) return null
        if (n.any { it.isISOControl() }) return null
        return n
    }

    /** `ssid -a -n "<name>"` — quoted so a multi-word name isn't truncated to its first token. */
    fun addCmd(name: String): String = "ssid -a -n \"$name\""

    /**
     * The full command sequence for a session. Always `stopscan` first (attack is ignored while a
     * scan runs). List modes: stop + clear + one add per sanitised name (capped) + launch. Non-list
     * modes: stop + launch.
     */
    fun buildSession(names: List<String>, mode: Mode): List<String> {
        if (!mode.usesList) return listOf(STOP, mode.launch)
        val clean = names.mapNotNull(::sanitize).distinct().take(MAX_PUSH)
        if (clean.isEmpty()) return emptyList()
        return buildList {
            add(STOP)
            add(CLEAR)
            clean.forEach { add(addCmd(it)) }
            add(mode.launch)
        }
    }
}
