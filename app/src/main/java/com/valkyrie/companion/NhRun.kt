package com.valkyrie.companion

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Generic background runner for one-shot Kali CLI tools (nmap, nikto, hydra, …). Runs the command
 * inside the chroot with output to a per-instance logfile, then polls that logfile so the UI shows
 * LIVE output and the user can stop a long scan. Uses the same detached-launch trick as bettercap
 * (fire-and-forget the launching nh() so a long tool doesn't block on the su stdout pipe), and a
 * sentinel line to detect completion + exit code.
 *
 * `logName` must be unique per tool screen; the process name to pkill is passed per run.
 */
class NhRun(logName: String) {
    var running by mutableStateOf(false); private set
    var done by mutableStateOf(false); private set
    var exit by mutableStateOf<Int?>(null); private set
    var output by mutableStateOf(""); private set
    var label by mutableStateOf(""); private set

    // Logs live under /root/.valkyrie (NOT /tmp or /var/log) so the Storage "Clean /tmp + logs" action
    // can't delete the very logfile+sentinel this poller reads (which would strand it on "running…").
    private val logDir = "/root/.valkyrie"
    private val log = "$logDir/$logName.log"
    private fun hostLog() = NetHunter.chrootPath() + log
    private val SENTINEL = "__VALKYRIE_DONE rc="
    private var job: Job? = null
    private var binName = ""

    /** Run `cmd` in the chroot, streaming its output into [output]. `bin` is pkill'd on stop. */
    fun start(scope: CoroutineScope, bin: String, cmd: String, label: String = "") {
        if (running) return
        binName = bin; this.label = label
        running = true; done = false; exit = null; output = "running…\n"
        job = scope.launch {
            // detached: the launcher nh() blocks until the tool exits, so fire-and-forget it.
            scope.launch(Dispatchers.IO) {
                NetHunter.nh("mkdir -p $logDir; rm -f $log; { $cmd ; echo \"$SENTINEL\$?\" ; } >$log 2>&1")
            }
            while (running && isActive) {
                delay(900)
                val t = NetHunter.su("cat ${hostLog()} 2>/dev/null").out
                if (t.isNotEmpty()) {
                    val sIdx = t.indexOf(SENTINEL)
                    if (sIdx >= 0) {
                        output = t.substring(0, sIdx).trimEnd().ifBlank { "(no output)" }
                        exit = t.substring(sIdx + SENTINEL.length).trim().takeWhile { it.isDigit() || it == '-' }.toIntOrNull()
                        done = true; running = false
                    } else {
                        output = t
                    }
                }
            }
        }
    }

    fun stop(scope: CoroutineScope) {
        running = false; job?.cancel(); job = null
        scope.launch(Dispatchers.IO) { NetHunter.nh("pkill -9 $binName 2>/dev/null; true") }
    }

    fun reset() { if (!running) { output = ""; done = false; exit = null } }
}
