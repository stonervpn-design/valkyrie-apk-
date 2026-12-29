package com.valkyrie.companion

import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.util.Log

/**
 * GPU (OpenCL) backend for the Hitag2 "Hitag2Hell" guess-and-determine recovery.
 *
 * `libvalkyriegpu.so` dlopen()s OpenCL at runtime, so this always loads; [available] reports whether a
 * usable GPU + kernel exist. The search runs one watchdog-safe dispatch at a time (a slice of the
 * layer-0 candidate space) across the 8 bitslice passes; the found states accumulate on the GPU and are
 * cryptographically re-verified on the host by fb_check_state.
 *
 * SAFETY ("run it safely"):
 *  - **No wrong key, ever**: every GPU-emitted state is re-checked against ≥2 captured frames by the
 *    native fb_check_state; a flaky GPU can only MISS. A one-time [selfTest] also confirms the kernel
 *    recovers a known vector before the GPU is trusted.
 *  - **Watchdog-chunked**: each dispatch covers only [CHUNK] candidates to bound per-dispatch time.
 *    MEASURED caveat: this REDUCES but does not eliminate driver kills — the Adreno 830 driver still
 *    os_exit()s the process under sustained load, which is uncatchable; see [ENABLED] for why the path
 *    stays off on current mobile GPUs.
 *  - **Thermal**: between dispatches the device thermal status is read; MODERATE inserts longer cool-down
 *    gaps, SEVERE+ pauses the search and waits for the phone to cool (honouring cancel) rather than
 *    pushing it toward thermal shutdown.
 *  - **Battery**: refuses to start under [BAT_START_MIN]% unless charging, and aborts if it falls below
 *    [BAT_ABORT_MIN]% mid-run.
 *  - **Clean fallback**: any GPU-unusable condition (no OpenCL / build error / self-test fail / CL error)
 *    sets [lastGpuUsable]=false so the caller runs the proven CPU engine instead. A clean GPU *miss*
 *    (exhaustive, self-test already passed) is trusted — the CPU would miss the same capture.
 */
object GpuHitag2 {
    private const val TAG = "ValkyrieGpuHitag2"

    /**
     * GPU-first toggle. Default OFF — measured on real hardware, not assumed:
     *   - Galaxy S22 (Exynos, Xclipse 920): ~20x SLOWER than the CPU bitslice (~2.3 h vs ~6 min).
     *   - Galaxy S25 Ultra (Adreno 830, OpenCL present): kernel self-test PASSES and is correct, but
     *     the full 48-bit scan is still minutes (slower than the 8-core CPU bitslice), AND the Adreno
     *     driver os_exit()s the whole process mid-scan at larger dispatches (logcat:
     *     cl_a8x_cmdbuf_mgr_submit_ibs) — an UNCATCHABLE process kill, so a flipped-on GPU path would
     *     crash the app rather than fall back.
     * Conclusion: on every mobile GPU measured so far the CPU wins AND the GPU is a stability risk, so
     * this stays OFF. The path is fully built + self-test-validated; flip to true only after measuring a
     * net win on the specific device (e.g. a precompiled/cached kernel that actually beats the CPU).
     * Safety is unaffected either way: the host-side fb_check_state re-verifies every GPU-emitted state,
     * so a wrong clone key is impossible — the only risk the GPU adds is a crash/slowdown, never a bad key.
     */
    const val ENABLED = false

    // Candidates per dispatch. The full layer-0 set is ~2^19. MEASURED on the Adreno 830: 8192/dispatch
    // tripped the driver's command-buffer guard and the process was killed (os_exit). A smaller chunk
    // bounds per-dispatch time and survives much longer, but does NOT make the kill impossible — the
    // Adreno driver can still os_exit() under sustained load, and that kill is uncatchable. Kept small as
    // defence-in-depth for any future ENABLED=true device; it is itself a reason the path stays disabled.
    private const val CHUNK = 1024

    private const val BAT_START_MIN = 30   // won't begin below this (unless charging)
    private const val BAT_ABORT_MIN = 15   // aborts mid-run below this (unless charging)

    // Inter-dispatch cool-down (ms) by thermal status — also yields the GPU to the UI.
    private const val GAP_OK = 10L
    private const val GAP_LIGHT = 40L
    private const val GAP_MODERATE = 150L
    private const val PAUSE_POLL = 2000L   // while SEVERE+, re-check temperature this often

    @Volatile private var loaded = false
    @Volatile private var selfTested: Boolean? = null
    /** False only when the GPU was unusable this run (caller should fall back to CPU). */
    @Volatile var lastGpuUsable = true
        private set

    init {
        loaded = try { System.loadLibrary("valkyriegpu"); true }
        catch (t: Throwable) { Log.w(TAG, "loadLibrary(valkyriegpu) failed", t); false }
    }

    private external fun nativeHitagAvailable(): Int
    private external fun nativeHitagSelfTest(): Int
    private external fun nativeHitagPrepare(ks: Int): Int
    private external fun nativeHitagScanChunk(passIdx: Int, start: Int, count: Int): Int
    private external fun nativeHitagRecover(uid: Int, btn: IntArray, ctrl: IntArray, hop: LongArray): ByteArray?
    private external fun nativeHitagRelease()

    val available: Boolean
        get() = loaded && runCatching { nativeHitagAvailable() == 0 }.getOrDefault(false)

    @Synchronized
    private fun selfTest(): Boolean {
        selfTested?.let { return it }
        val ok = runCatching { loaded && nativeHitagAvailable() == 0 && nativeHitagSelfTest() == 0 }
            .getOrDefault(false)
        selfTested = ok
        Log.i(TAG, "GPU Hitag2 ${if (ok) "self-test PASS — using GPU" else "unavailable — CPU fallback"}")
        return ok
    }

    private data class Power(val pct: Int, val charging: Boolean, val thermal: Int)

    private fun power(ctx: Context): Power {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        val charging = bm?.isCharging ?: false
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm != null)
            runCatching { pm.currentThermalStatus }.getOrDefault(PowerManager.THERMAL_STATUS_NONE)
        else PowerManager.THERMAL_STATUS_NONE
        return Power(pct, charging, thermal)
    }

    /**
     * Run the Hitag2Hell search on the GPU. Returns the 6-byte clone secret {k4,k5,clone[31..0]} on a
     * confirmed hit, or null (miss / cancelled / GPU-unusable — distinguish via [lastGpuUsable]).
     * Blocking: call off the main thread. [onProgress] is (candidatesScanned, ratePerSec).
     */
    fun recover(
        uid: Int, btn: IntArray, ctrl: IntArray, hop: LongArray,
        cancel: () -> Boolean, onProgress: ((Long, Long) -> Unit)?,
    ): ByteArray? {
        lastGpuUsable = true
        if (!loaded || !selfTest()) { lastGpuUsable = false; return null }

        val ctx = ValkyrieApplication.instance
        power(ctx).let { if (!it.charging && it.pct in 1 until BAT_START_MIN) {
            Log.i(TAG, "battery ${it.pct}% and not charging — not starting GPU crack")
            return null   // lastGpuUsable stays true: a deliberate hold, not a GPU failure
        } }

        val n = runCatching { nativeHitagPrepare(hop[0].toInt()) }.getOrDefault(-1)
        if (n < 0) { lastGpuUsable = false; nativeSafeRelease(); return null }
        if (n == 0) { nativeSafeRelease(); return null }   // no layer-0 candidates: clean miss

        try {
            val t0 = System.nanoTime()
            val chunksPerPass = (n + CHUNK - 1) / CHUNK
            var doneDispatch = 0L
            for (pass in 0 until 8) {
                var start = 0
                while (start < n) {
                    if (cancel()) return null
                    val p = power(ctx)
                    if (!p.charging && p.pct in 1..BAT_ABORT_MIN) {
                        Log.i(TAG, "battery ${p.pct}% — aborting GPU crack"); return null
                    }
                    // Thermal: pause-and-wait while SEVERE+, extra cool-down gaps while warm.
                    if (p.thermal >= PowerManager.THERMAL_STATUS_SEVERE) {
                        while (!cancel()) {
                            Thread.sleep(PAUSE_POLL)
                            if (power(ctx).thermal < PowerManager.THERMAL_STATUS_SEVERE) break
                        }
                        if (cancel()) return null
                    }
                    val count = minOf(CHUNK, n - start)
                    val cnt = runCatching { nativeHitagScanChunk(pass, start, count) }.getOrDefault(-1)
                    if (cnt < 0) { lastGpuUsable = false; return null }   // CL error -> CPU fallback
                    start += count
                    doneDispatch++
                    onProgress?.let {
                        val scanned = doneDispatch * CHUNK.toLong()
                        val dt = (System.nanoTime() - t0) / 1e9
                        it(scanned, if (dt > 0) (scanned / dt).toLong() else 0L)
                    }
                    val gap = when {
                        p.thermal >= PowerManager.THERMAL_STATUS_MODERATE -> GAP_MODERATE
                        p.thermal >= PowerManager.THERMAL_STATUS_LIGHT -> GAP_LIGHT
                        else -> GAP_OK
                    }
                    Thread.sleep(gap)
                }
                @Suppress("UNUSED_EXPRESSION") chunksPerPass  // documents the dispatch count
            }
            return runCatching { nativeHitagRecover(uid, btn, ctrl, hop) }.getOrNull()
        } catch (t: Throwable) {
            Log.w(TAG, "GPU Hitag2 errored mid-run — CPU fallback", t)
            lastGpuUsable = false
            return null
        } finally {
            nativeSafeRelease()
        }
    }

    private fun nativeSafeRelease() { runCatching { nativeHitagRelease() } }
}
