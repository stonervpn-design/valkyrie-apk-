package com.valkyrie.companion

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * BadUSB / HID keystroke injection for the NetHunter edition. NetHunter exposes a USB keyboard
 * gadget at /dev/hidg0 when the phone is in HID mode; we parse a DuckyScript subset and stream
 * 8-byte USB HID keyboard reports to it as root.
 *
 * Report layout: [modifier, reserved(0), key1, key2, key3, key4, key5, key6]. We send one key at
 * a time followed by a release (all-zero) report, which is what every DuckyScript runner does.
 *
 * This only fires when the user explicitly runs a script against a target they're plugged into.
 */
object NhHid {
    const val GADGET = "/dev/hidg0"

    // modifier bits
    private const val L_CTRL = 0x01
    private const val L_SHIFT = 0x02
    private const val L_ALT = 0x04
    private const val L_GUI = 0x08

    /** US-layout: char -> (usage, needsShift). Covers printable ASCII. */
    private val CHAR: Map<Char, Pair<Int, Boolean>> = buildMap {
        fun row(s: String, base: Int) = s.forEachIndexed { i, c -> put(c, (base + i) to false) }
        // a-z = 0x04..0x1d
        ('a'..'z').forEachIndexed { i, c -> put(c, (0x04 + i) to false) }
        ('A'..'Z').forEachIndexed { i, c -> put(c, (0x04 + i) to true) }
        // 1-9,0 = 0x1e..0x27
        "1234567890".forEachIndexed { i, c -> put(c, (0x1e + i) to false) }
        val shiftNums = mapOf('!' to 0x1e, '@' to 0x1f, '#' to 0x20, '$' to 0x21, '%' to 0x22,
            '^' to 0x23, '&' to 0x24, '*' to 0x25, '(' to 0x26, ')' to 0x27)
        shiftNums.forEach { (c, u) -> put(c, u to true) }
        put(' ', 0x2c to false)
        put('-', 0x2d to false); put('_', 0x2d to true)
        put('=', 0x2e to false); put('+', 0x2e to true)
        put('[', 0x2f to false); put('{', 0x2f to true)
        put(']', 0x30 to false); put('}', 0x30 to true)
        put('\\', 0x31 to false); put('|', 0x31 to true)
        put(';', 0x33 to false); put(':', 0x33 to true)
        put('\'', 0x34 to false); put('"', 0x34 to true)
        put('`', 0x35 to false); put('~', 0x35 to true)
        put(',', 0x36 to false); put('<', 0x36 to true)
        put('.', 0x37 to false); put('>', 0x37 to true)
        put('/', 0x38 to false); put('?', 0x38 to true)
    }

    /** Named keys usable bare or in combos. */
    private val NAMED: Map<String, Int> = mapOf(
        "ENTER" to 0x28, "RETURN" to 0x28, "ESC" to 0x29, "ESCAPE" to 0x29,
        "BACKSPACE" to 0x2a, "TAB" to 0x2b, "SPACE" to 0x2c, "CAPSLOCK" to 0x39,
        "DELETE" to 0x4c, "DEL" to 0x4c, "INSERT" to 0x49, "HOME" to 0x4a, "END" to 0x4d,
        "PAGEUP" to 0x4b, "PAGEDOWN" to 0x4e,
        "UP" to 0x52, "DOWN" to 0x51, "LEFT" to 0x50, "RIGHT" to 0x4f,
        "F1" to 0x3a, "F2" to 0x3b, "F3" to 0x3c, "F4" to 0x3d, "F5" to 0x3e, "F6" to 0x3f,
        "F7" to 0x40, "F8" to 0x41, "F9" to 0x42, "F10" to 0x43, "F11" to 0x44, "F12" to 0x45,
    )

    private val MOD: Map<String, Int> = mapOf(
        "CTRL" to L_CTRL, "CONTROL" to L_CTRL, "SHIFT" to L_SHIFT, "ALT" to L_ALT,
        "GUI" to L_GUI, "WINDOWS" to L_GUI, "WIN" to L_GUI, "COMMAND" to L_GUI, "META" to L_GUI,
    )

    data class Progress(val line: Int, val total: Int, val text: String)

    /** True if the HID keyboard gadget exists (phone is in a NetHunter HID mode). */
    suspend fun gadgetReady(): Boolean = withContext(Dispatchers.IO) {
        NetHunter.su("test -e $GADGET && echo y").out.trim() == "y"
    }

    /**
     * Run a DuckyScript. Streams reports into [GADGET] via a single root `printf | dd` per key.
     * Calls [onStep] per script line. Returns a human status.
     */
    suspend fun run(script: String, onStep: (Progress) -> Unit): String = withContext(Dispatchers.IO) {
        if (!gadgetReady())
            return@withContext "No $GADGET — put the phone in NetHunter HID / BadUSB mode first."
        val lines = script.split('\n').map { it.trimEnd() }
        var defaultDelay = 0L
        var lastCmd: String? = null
        lines.forEachIndexed { i, raw ->
            val line = raw.trim()
            onStep(Progress(i + 1, lines.size, line))
            if (line.isEmpty() || line.startsWith("REM")) return@forEachIndexed
            val sp = line.indexOf(' ')
            val cmd = if (sp == -1) line else line.substring(0, sp)
            val arg = if (sp == -1) "" else line.substring(sp + 1)
            when (cmd) {
                "DELAY" -> delay(arg.trim().toLongOrNull() ?: 0)
                "DEFAULTDELAY", "DEFAULT_DELAY" -> defaultDelay = arg.trim().toLongOrNull() ?: 0
                "STRING" -> typeString(arg)
                "STRINGLN" -> { typeString(arg); tap(0, 0x28) }
                "REPEAT" -> {
                    val n = arg.trim().toIntOrNull() ?: 0
                    lastCmd?.let { repeat(n) { _ -> runLine(it) } }
                }
                else -> runLine(line)
            }
            if (cmd != "REPEAT") lastCmd = line
            if (defaultDelay > 0) delay(defaultDelay)
        }
        // final release
        release()
        "Done — ${lines.size} lines."
    }

    /** Execute a combo / single named-or-char line like "GUI r" or "CTRL ALT DELETE" or "ENTER". */
    private suspend fun runLine(line: String) {
        val toks = line.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (toks.isEmpty()) return
        var mod = 0
        var key = 0
        for (t in toks) {
            val up = t.uppercase()
            when {
                MOD.containsKey(up) -> mod = mod or MOD[up]!!
                NAMED.containsKey(up) -> key = NAMED[up]!!
                t.length == 1 -> CHAR[t[0]]?.let { (u, sh) -> key = u; if (sh) mod = mod or L_SHIFT }
            }
        }
        tap(mod, key)
    }

    private suspend fun typeString(s: String) {
        for (c in s) {
            val (u, sh) = CHAR[c] ?: continue
            tap(if (sh) L_SHIFT else 0, u)
        }
    }

    private suspend fun tap(mod: Int, key: Int) {
        report(mod, key)
        report(0, 0)   // release
    }

    private suspend fun release() = report(0, 0)

    /** Write one 8-byte HID report to the gadget as root. */
    private suspend fun report(mod: Int, key: Int) {
        val bytes = intArrayOf(mod, 0, key, 0, 0, 0, 0, 0)
        val octal = bytes.joinToString("") { "\\" + Integer.toOctalString(it).padStart(3, '0') }
        NetHunter.su("printf '$octal' > $GADGET")
    }
}
