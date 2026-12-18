package com.valkyrie.companion

/**
 * DuckyScript authoring support — a linter and a small sample library for BadUSB payloads. Pure and
 * unit-tested. Execution needs an attached HID device (ESP32 OTG / NetHunter); this screen authors,
 * lints and exports the script.
 */
object DuckyScript {
    private val fKeys = (1..12).map { "F$it" }.toSet()
    val commands: Set<String> = setOf(
        "REM", "STRING", "STRINGLN", "DELAY", "DEFAULT_DELAY", "DEFAULTDELAY", "REPEAT",
        "ENTER", "GUI", "WINDOWS", "CTRL", "CONTROL", "ALT", "SHIFT", "TAB", "ESC", "ESCAPE",
        "DEL", "DELETE", "BACKSPACE", "UP", "DOWN", "LEFT", "RIGHT", "SPACE", "CAPSLOCK",
        "PAGEUP", "PAGEDOWN", "HOME", "END", "INSERT", "MENU", "APP", "PRINTSCREEN", "PAUSE",
    ) + fKeys

    data class LintIssue(val line: Int, val message: String)

    /** Returns problems (1-indexed line numbers); empty list = clean. */
    fun lint(text: String): List<LintIssue> {
        val issues = mutableListOf<LintIssue>()
        text.lines().forEachIndexed { i, raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@forEachIndexed
            val first = line.substringBefore(' ').uppercase()
            if (first !in commands) {
                issues.add(LintIssue(i + 1, "unknown command '${line.substringBefore(' ')}'"))
                return@forEachIndexed
            }
            if (first == "DELAY" || first == "DEFAULT_DELAY" || first == "DEFAULTDELAY") {
                val arg = line.substringAfter(' ', "").trim()
                if (arg.toIntOrNull() == null) issues.add(LintIssue(i + 1, "$first needs a numeric milliseconds argument"))
            }
        }
        return issues
    }

    val samples: Map<String, String> = linkedMapOf(
        "Hello (type a line)" to "REM authorised test payload\nDELAY 500\nSTRING hello from valkyrie\nENTER",
        "Win+R run" to "DELAY 500\nGUI r\nDELAY 300\nSTRING notepad\nENTER",
        "macOS Spotlight" to "DELAY 500\nGUI SPACE\nDELAY 300\nSTRING Terminal\nENTER",
    )
}
