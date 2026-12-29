package com.valkyrie.companion

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/** App-scoped singletons so the foreground service and the UI share one BLE link + crack state. */
class ValkyrieApplication : Application() {
    val ble: FlipperBle by lazy { FlipperBle(this) }
    val chameleon: ChameleonBle by lazy { ChameleonBle(this) }

    companion object {
        lateinit var instance: ValkyrieApplication
            private set
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        FlipperTransport.ble = ble // register the BLE link; USB registers on attach (C3)
        // Chaquopy Python runtime (arke automotive/gate decode engine): warm up OFF the main
        // thread so the ~300ms–1s runtime init doesn't stall cold-start / first frame. Consumers
        // call PythonRuntime.ensureStarted() at point of use, so a feature tapped before warm-up
        // finishes still works.
        PythonRuntime.warmUp()
    }
}

/**
 * Shared, observable state of the Hitag2 recovery. Lives outside any composable/service so the
 * job keeps running (in CrackService) while the user navigates away, locks the screen, or switches
 * apps — and the UI re-binds to it whenever the screen is shown again.
 */
object CrackState {
    var running by mutableStateOf(false)
    var states by mutableLongStateOf(0L)
    var elapsed by mutableIntStateOf(0)
    var done by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var result by mutableStateOf<ByteArray?>(null)
    var predicted by mutableStateOf<Long?>(null)

    // how the key was found + what kind of key it is
    var method by mutableStateOf("")          // "dictionary" | "bitslice"
    var absoluteKey by mutableStateOf(false)   // true = result is the absolute 48-bit key (dict hit)
    var epoch by mutableIntStateOf(0)             // epoch for an absolute-key prediction
    var phaseDict by mutableStateOf(false)     // true while the (fast) dictionary pass is running
    @Volatile var phaseGpu = false             // true while the GPU owns progress (poller must not clobber states)
    var predictedCodes by mutableStateOf<List<Pair<Int, Long>>?>(null) // next codes: (ctrl, hop)
    var verify by mutableStateOf("")           // e.g. "6/6 frames reproduced exactly"

    // job identity, so the UI shows the capture set that is actually being worked
    var jobUid by mutableLongStateOf(0L)
    var f0btn = 0
    var f0ctrl = 0

    @Volatile var cancelRequested = false

    fun begin(uid: Long, f0b: Int, f0c: Int) {
        running = true; done = false; failed = false; result = null; predicted = null
        states = 0; elapsed = 0; jobUid = uid; f0btn = f0b; f0ctrl = f0c; cancelRequested = false
        method = ""; absoluteKey = false; epoch = 0; phaseDict = true; phaseGpu = false; predictedCodes = null; verify = ""
    }
}
