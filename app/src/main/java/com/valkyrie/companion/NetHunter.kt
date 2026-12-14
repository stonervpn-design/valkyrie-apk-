package com.valkyrie.companion

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.DataOutputStream
import java.io.File
import java.io.InputStreamReader

/**
 * NetHunter integration layer. This only lights up on a rooted phone that actually has a Kali
 * NetHunter chroot installed (the N5X). On any other device [available] is false and the whole
 * NetHunter tool group stays hidden — nothing here ever runs on a stock Android build.
 *
 * Two execution surfaces:
 *   - [su]  : run a command as root in the Android userland (ip/iw/mount/etc.)
 *   - [nh]  : run a command INSIDE the Kali chroot (aircrack-ng, hcxtools, bettercap, nmap…)
 *
 * Everything is a plain blocking shell exec wrapped for a coroutine (call from Dispatchers.IO).
 * It is deliberately dumb and synchronous: NetHunter tooling is line-oriented and we parse stdout.
 */
object NetHunter {

    /** Result of a shell command: exit code + combined stdout/stderr lines. */
    data class Sh(val code: Int, val out: String) {
        val ok get() = code == 0
        val lines get() = out.split('\n').map { it.trimEnd('\r') }
    }

    // ---- capability detection (computed once, cached) ----

    @Volatile private var rootCache: Boolean? = null
    @Volatile private var chrootCache: String? = null       // path to the kali rootfs, or "" if none
    @Volatile private var nhWrapperCache: String? = null    // path to the `nh`/chroot launcher, or ""
    @Volatile private var suPathCache: String? = null       // resolved su binary (null until probed)

    /**
     * Candidate `su` binaries, in priority order. `ProcessBuilder("su")` only works when `su` is on
     * the app process PATH — true on most Magisk installs, but NOT on every ROM/KernelSU setup, where
     * root exists yet the bare exec fails. We try PATH first, then the absolute locations a superuser
     * manager may drop su, so a rooted phone is actually usable instead of reporting "su denied".
     */
    val SU_CANDIDATES = listOf(
        "su",
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/sbin/bin/su",
        "/su/bin/su",
        "/magisk/.core/bin/su",
        "/debug_ramdisk/su",
        "/data/adb/magisk/su",
        "/data/local/xbin/su",
        "/data/local/bin/su",
        "/system/bin/failsafe/su",
    )

    /**
     * First candidate for which [probe] confirms root (uid 0), or null if none grant it. Pure so it
     * is unit-tested; the live probe actually execs each candidate (a non-existent path throws and is
     * skipped without a prompt; the first real su triggers the superuser grant dialog exactly once).
     */
    fun pickSuBinary(candidates: List<String>, probe: (String) -> Boolean): String? =
        candidates.firstOrNull { runCatching { probe(it) }.getOrDefault(false) }

    /** Known locations NetHunter drops the Kali arm64 rootfs. */
    private val ROOTFS_CANDIDATES = listOf(
        "/data/local/nhsystem/kali-arm64",
        "/data/local/nhsystem/kalifs",
        "/data/local/nhsystem/kali-armhf",
    )

    /** Known launcher wrappers the NetHunter app installs. */
    private val NH_CANDIDATES = listOf("/system/bin/nh", "/system/xbin/nh", "/data/local/nhsystem/nh")

    /**
     * True if `su` grants root. Caches the result (positive OR negative) so passive callers never
     * re-trigger the superuser prompt on every status check — a once-denied app would otherwise get
     * prompt-spammed into a hard Magisk DENY. Use [requestRoot] (the Grant button) to force a fresh
     * check after the user changes the policy; that is the only thing that re-prompts.
     */
    fun hasRoot(): Boolean {
        rootCache?.let { return it }
        val r = runCatching { rawSu("id -u").out.trim().endsWith("0") }.getOrDefault(false)
        rootCache = r
        return r
    }

    /** Path to the Kali rootfs, or "" if none is present. Requires root to stat under /data/local. */
    fun chrootPath(): String {
        chrootCache?.takeIf { it.isNotEmpty() }?.let { return it }
        if (!hasRoot()) return ""   // don't cache a miss caused by a (retry-able) root denial
        val found = ROOTFS_CANDIDATES.firstOrNull {
            runCatching { rawSu("test -d $it/bin && echo y").out.trim().endsWith("y") }.getOrDefault(false)
        } ?: ""
        if (found.isNotEmpty()) chrootCache = found
        return found
    }

    private fun nhWrapper(): String {
        nhWrapperCache?.let { return it }
        val found = if (!hasRoot()) "" else NH_CANDIDATES.firstOrNull {
            runCatching { rawSu("test -x $it && echo y").out.trim() == "y" }.getOrDefault(false)
        } ?: ""
        nhWrapperCache = found
        return found
    }

    /** The one gate the UI checks: rooted AND a Kali chroot present. */
    val available: Boolean
        get() = hasRoot() && chrootPath().isNotEmpty()

    /**
     * True if an su binary is physically present on disk (no exec, no prompt). Used to REVEAL the
     * NetHunter group — and its Grant Superuser button — on a rooted phone even before root has been
     * granted (or after a denied prompt), so the grant path is never hidden behind a gate that itself
     * needs root. Only checks the absolute candidates; the bare "su" PATH entry can't be stat'd here.
     */
    fun suBinaryPresent(): Boolean =
        SU_CANDIDATES.any { it.startsWith("/") && runCatching { File(it).exists() }.getOrDefault(false) }

    /**
     * Menu-visibility gate: show the NetHunter group if an su binary exists on disk (checked first —
     * no exec, no prompt) or root is already usable. Disk-first so merely opening the tool menu never
     * triggers a superuser prompt; the prompt happens only on real root use or the Grant button.
     */
    fun rootable(): Boolean = suBinaryPresent() || available

    /** Human one-liner for the status card. */
    fun describe(): String = when {
        !hasRoot() -> "no root — tap Grant Superuser (or approve the su prompt)"
        chrootPath().isEmpty() -> "root OK (su ${suPathCache ?: "su"}), but no Kali chroot found"
        else -> "root + Kali chroot @ ${chrootPath()}"
    }

    fun resetCache() { rootCache = null; chrootCache = null; nhWrapperCache = null; suPathCache = null }

    /**
     * Proactively acquire superuser: drop the cached state and re-probe, which fires the superuser
     * manager's grant dialog (if it hasn't registered this app yet) and re-detects the chroot once
     * granted. Returns true if root is now held. Call from a "grant" button on a rooted phone.
     */
    suspend fun requestRoot(): Boolean = withContext(Dispatchers.IO) {
        resetCache()
        hasRoot().also { if (it) chrootPath() }   // warm the chroot probe too, now that su works
    }

    /**
     * The resolved su binary (first across [SU_CANDIDATES] that responds). Probed with `su -V`, which
     * every su manager answers WITHOUT a grant prompt — so resolution is silent and only the actual
     * root call ([hasRoot]) ever fires the superuser dialog, exactly once. Falls back to bare "su".
     */
    private fun resolveSu(): String {
        suPathCache?.let { return it }
        val found = pickSuBinary(SU_CANDIDATES) { suResponds(it) }
        if (found != null) suPathCache = found
        return found ?: "su"
    }

    /** True if `suBin -V` runs and prints a version — identifies a present su binary with no prompt. */
    private fun suResponds(suBin: String): Boolean = runCatching {
        val p = ProcessBuilder(suBin, "-V").redirectErrorStream(true).start()
        val out = BufferedReader(InputStreamReader(p.inputStream)).use { it.readText() }.trim()
        val code = p.waitFor()
        code == 0 && out.isNotEmpty()
    }.getOrDefault(false)

    // ---- execution ----

    /** Run a command as root in Android userland. Blocking — call off the main thread. */
    suspend fun su(cmd: String): Sh = withContext(Dispatchers.IO) { rawSu(cmd) }

    /**
     * Run a command inside the Kali chroot. Prefers the NetHunter `nh` wrapper (sets up
     * /proc, /sys, /dev, dns, loopback mounts); falls back to a manual chroot with the
     * essential bind mounts if no wrapper is installed.
     */
    suspend fun nh(cmd: String): Sh = withContext(Dispatchers.IO) {
        val wrapper = nhWrapper()
        if (wrapper.isNotEmpty()) {
            // `nh` reads the command from args on most builds; -c is the portable form.
            rawSu("$wrapper -c ${shq(cmd)}")
        } else {
            val root = chrootPath()
            if (root.isEmpty()) return@withContext Sh(127, "no chroot")
            rawSu(manualChroot(root, cmd))
        }
    }

    /** Build a manual chroot invocation with the mounts aircrack/hcxtools need. Idempotent mounts. */
    private fun manualChroot(root: String, cmd: String): String = buildString {
        append("busybox mount -o bind /dev $root/dev 2>/dev/null; ")
        append("busybox mount -o bind /dev/pts $root/dev/pts 2>/dev/null; ")
        append("busybox mount -t proc proc $root/proc 2>/dev/null; ")
        append("busybox mount -t sysfs sysfs $root/sys 2>/dev/null; ")
        // NOTE: must be /usr/bin/bash, not /bin/bash — toybox `chroot` does not follow the
        // rootfs /bin -> usr/bin symlink at execve, so /bin/bash resolves to ENOENT.
        append("chroot $root /usr/bin/bash -c ${shq("export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin; export HOME=/root; $cmd")}")
    }

    // ---- low-level su exec (combined stdout+stderr) ----

    private fun rawSu(cmd: String): Sh = suExec(resolveSu(), cmd)

    /** Run `cmd` through a specific su binary (combined stdout+stderr). A missing binary throws → 127. */
    private fun suExec(suBin: String, cmd: String): Sh {
        return runCatching {
            val p = ProcessBuilder(suBin)
                .redirectErrorStream(true)
                .start()
            DataOutputStream(p.outputStream).use { os ->
                os.writeBytes("$cmd\n")
                os.writeBytes("exit $?\n")   // propagate the command's exit code out of the su shell
                os.flush()
            }
            val out = BufferedReader(InputStreamReader(p.inputStream)).use { it.readText() }
            val code = p.waitFor()
            Sh(code, out.trimEnd('\n'))
        }.getOrElse { Sh(127, it.message ?: "su failed") }
    }

    /** POSIX single-quote a string for safe embedding in a shell command. */
    fun shq(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    // ---- convenience probes used by the NetHunter screens ----

    data class WifiIface(val name: String, val driver: String, val supportsMonitor: Boolean, val up: Boolean)

    /**
     * Enumerate wlan interfaces and whether each can do monitor mode. On the N5X, wlan0 is the
     * internal QCA6174 (recon only) and the external OTG adapter shows up as wlan1/wlan2.
     */
    suspend fun wifiInterfaces(): List<WifiIface> = withContext(Dispatchers.IO) {
        val links = rawSu("ip -o link show 2>/dev/null").lines
        val result = mutableListOf<WifiIface>()
        for (l in links) {
            val m = Regex("""^\d+:\s+(wlan\w+|mon\w+|wlx\w+):.*""").find(l) ?: continue
            val name = m.groupValues[1]
            val up = l.contains("state UP") || l.contains("LOWER_UP")
            val driver = runCatching {
                File("/sys/class/net/$name/device/driver").canonicalFile.name
            }.getOrDefault("?")
            // iw can report supported interface modes; parse for "monitor"
            val phy = rawSu("iw dev $name info 2>/dev/null | grep -o 'wiphy [0-9]*' | awk '{print \$2}'").out.trim()
            val mon = if (phy.isNotEmpty())
                rawSu("iw phy phy$phy info 2>/dev/null").out.contains("* monitor")
            else false
            result += WifiIface(name, driver, mon, up)
        }
        result
    }
}
