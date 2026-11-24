package com.valkyrie.companion

import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform

/**
 * Central gate for the Chaquopy Python runtime.
 *
 * The CPython runtime extraction + init that [Python.start] performs is a 300ms–1s+ one-shot
 * cost on cold start. Doing it synchronously in [ValkyrieApplication.onCreate] stalls the main
 * thread and delays first frame. Instead we [warmUp] on a background thread at app start, and any
 * Python consumer calls [ensureStarted] (idempotent, thread-safe, blocking) immediately before it
 * touches a module — so a feature tapped during the brief warm-up window still works, started on
 * the (off-main) calling thread exactly as it was before.
 *
 * [isReady] is a non-blocking status read, safe to call from composables on the main thread for
 * gating UI; it never triggers a start itself.
 */
object PythonRuntime {
    @Volatile private var started = false

    /** Non-blocking: kick the runtime start on a background thread if it isn't up yet. */
    fun warmUp() {
        if (started) return
        Thread({ ensureStarted() }, "py-warmup").start()
    }

    /**
     * Idempotent, thread-safe, blocking. Starts the runtime if needed and returns whether it is
     * usable. Call from a background thread (coroutine dispatcher) right before using a module.
     */
    fun ensureStarted(): Boolean {
        if (started) return true
        synchronized(this) {
            if (started) return true
            return try {
                if (!Python.isStarted()) Python.start(AndroidPlatform(ValkyrieApplication.instance))
                started = true
                true
            } catch (_: Throwable) {
                started = try { Python.isStarted() } catch (_: Throwable) { false }
                started
            }
        }
    }

    /** Non-blocking status for UI gating — never starts the runtime. */
    val isReady: Boolean
        get() = started || (try { Python.isStarted() } catch (_: Throwable) { false })

    /** Fetch a module, guaranteeing the runtime is up first (blocking; off-main callers only). */
    fun module(name: String) = run { ensureStarted(); Python.getInstance().getModule(name) }
}
