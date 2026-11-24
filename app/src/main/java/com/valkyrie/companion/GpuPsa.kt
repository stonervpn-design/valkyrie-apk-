package com.valkyrie.companion

import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean

/**
 * GPU (OpenCL) backend for the PSA GROUP (TEA) full 32-bit seed crack. `libvalkyriegpu.so` dlopen()s
 * OpenCL at runtime, so this always loads and [available] reports whether a usable GPU exists.
 *
 * SAFETY: before trusting the GPU it SELF-VALIDATES once — it cracks a known tiny-seed vector on the
 * GPU and only proceeds if the kernel returns the exact seed/plaintext. Any failure (no OpenCL, build
 * error, wrong result) leaves the GPU untrusted and [crack] returns null so PsaCrack falls back to the
 * native CPU engine. The crack itself never produces a wrong key: every GPU "hit" already passed the
 * same validity gate the firmware uses, and the recovered seed re-encrypts to the captured frame.
 */
object GpuPsa {
    private const val TAG = "ValkyrieGpuPsa"
    private const val BATCH = 1 shl 22        // candidates per enqueue (~tens of ms; cancel granularity)
    private const val SPACE = 0x1_0000_0000L  // full 2^32 seed space

    // Known BF1 validation vector (generated from psa_seed.c): seed 0x123 -> w0/w1.
    private const val V_W0 = 0x03DD7C65.toInt()
    private const val V_W1 = 0x22461425
    private const val V_SEED = 0x00000123
    private const val V_D0 = 0x00012320
    private const val V_D1 = 0x00ABCDBC.toInt()

    @Volatile private var loaded = false
    @Volatile private var validated: Boolean? = null

    init {
        loaded = try { System.loadLibrary("valkyriegpu"); true }
        catch (t: Throwable) { Log.w(TAG, "loadLibrary(valkyriegpu) failed", t); false }
    }

    private external fun nativeAvailable(): Int
    private external fun nativeScanChunk(w0: Int, w1: Int, base: Int, count: Int, bf1: Int): LongArray?

    @Synchronized
    private fun validate(): Boolean {
        validated?.let { return it }
        val ok = try {
            loaded && nativeAvailable() == 0 && run {
                // The validation seed (0x123) lives in the first BF1 chunk.
                val r = nativeScanChunk(V_W0, V_W1, 0, BATCH, 1)
                r != null && r.size >= 3 &&
                    r[0].toInt() == V_SEED && r[1].toInt() == V_D0 && r[2].toInt() == V_D1
            }
        } catch (t: Throwable) { Log.w(TAG, "validate failed", t); false }
        validated = ok
        Log.i(TAG, "GPU PSA ${if (ok) "validated" else "unavailable"} — ${if (ok) "using GPU" else "CPU fallback"}")
        return ok
    }

    /**
     * Full-space GPU crack. Returns a FOUND result, a genuine NOT-FOUND result (both derivations
     * exhausted on a validated GPU), or null if the GPU can't be trusted / errored mid-run — in which
     * case the caller must fall back to the native CPU engine.
     */
    fun crack(
        w0: Int, w1: Int, cancel: AtomicBoolean, onProgress: ((Long, Long) -> Unit)?,
    ): PsaCrack.Result? {
        if (!validate()) return null
        val t0 = System.nanoTime()
        var scanned = 0L
        try {
            for (bf1 in intArrayOf(1, 0)) {
                var base = 0L
                while (base < SPACE) {
                    if (cancel.get()) return PsaCrack.Result(false, 0, 0, 0)
                    val count = minOf(BATCH.toLong(), SPACE - base).toInt()
                    val hit = nativeScanChunk(w0, w1, base.toInt(), count, bf1)
                    if (hit != null && hit.size >= 3) {
                        return PsaCrack.Result(true, hit[0].toInt(), hit[1].toInt(), hit[2].toInt(),
                            if (bf1 == 1) 1 else 2)
                    }
                    scanned += count
                    base += count
                    if (onProgress != null) {
                        val dt = (System.nanoTime() - t0) / 1e9
                        onProgress(scanned, if (dt > 0) (scanned / dt).toLong() else 0L)
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "GPU crack errored mid-run — falling back", t)
            return null
        }
        return PsaCrack.Result(false, 0, 0, 0)
    }
}
