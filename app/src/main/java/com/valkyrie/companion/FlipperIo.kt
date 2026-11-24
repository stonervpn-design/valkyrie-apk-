package com.valkyrie.companion

import kotlinx.coroutines.delay

/**
 * Driver for the unified **valkyrie_io.fap** resident daemon, which holds the Flipper's CC1101 (SPI) AND
 * the BFFB UART (GPIO) at the same time. With the old split helpers, switching between a CC1101
 * sweep and the Marauder board meant tearing one FAP down and launching the other (seconds of loader
 * thrash, and only one radio alive at a time). With valkyrie_io *both stay live*: the CC1101 keeps
 * sweeping and the board keeps scanning while resident, and the phone just reads/writes command files.
 *
 * The phone→Flipper BLE RPC is a single channel, so callers must still issue these ops serially (don't
 * race a sweep read against a Marauder write) — but the *radios* run concurrently on the Flipper.
 * The Marauder side reuses [MarauderBleLink] unchanged: once valkyrie_io holds the loader, its attempt to
 * launch valkyrie_marauder_io fails ("already running") and it drives the board through the same mar_cmd
 * files valkyrie_io services.
 */
object FlipperIo {
    const val FAP = "/ext/apps/Valkyrie/valkyrie_io.fap"
    private const val DIR = "/ext/apps_data/valkyrie_companion"
    private const val IO_CMD = "$DIR/io_cmd.txt"
    private const val IO_SPEC = "$DIR/io_spec.txt"
    private const val STATUS = "$DIR/io_status.txt"
    private const val IO_STOP = "$DIR/io_stop"

    @Volatile private var daemonUp = false
    @Volatile var lastDiag: String = ""

    val connected: Boolean get() = FlipperTransport.active?.connected == true

    /** Push the app-bundled valkyrie_io.fap to the Flipper SD so it matches this build. Verifies by size. */
    suspend fun deploy(bytes: ByteArray): String {
        val l = FlipperTransport.active ?: return "no link"
        if (bytes.isEmpty()) return "bundled FAP missing"
        l.storageMkdir("/ext/apps")
        l.storageMkdir("/ext/apps/Valkyrie")
        l.storageDelete(FAP)
        if (!l.storageWrite(FAP, bytes)) return "write failed"
        val back = l.storageRead(FAP)
        return if (back != null && back.size == bytes.size) "deployed ${bytes.size} B OK"
        else "verify failed (${back?.size ?: 0}/${bytes.size} B)"
    }

    /** Launch the daemon once per session. Non-empty arg → it runs headless (not the info screen). */
    suspend fun ensureDaemon(): Boolean {
        val l = FlipperTransport.active ?: return false
        if (daemonUp) return true
        l.storageMkdir(DIR)
        l.storageDelete(IO_STOP)
        l.returnToDesktop(); delay(300)   // free the loader (a resident split FAP would block us)
        val launched = l.appStart(FAP, DIR)
        daemonUp = true                    // false usually = already resident; the spec read is the real test
        if (launched) delay(1200)
        return true
    }

    /**
     * One CC1101 sweep pass through the resident daemon (no FAP relaunch): stage an io_cmd, poll the
     * spec file. The daemon keeps relaying the Marauder board between our commands, so the board stays
     * live across this call. Returns the points, or null on failure (see [lastDiag]).
     */
    suspend fun sweepOnce(startHz: Int, stopHz: Int, stepHz: Int, dev: Int): List<SpecPoint>? {
        val l = FlipperTransport.active ?: run { lastDiag = "no link"; return null }
        if (stepHz <= 0 || stopHz < startHz) { lastDiag = "bad range"; return null }
        l.storageDelete(IO_SPEC)
        l.storageDelete(STATUS)
        if (!l.storageWrite(IO_CMD, "SWEEP $startHz $stopHz $stepHz $dev $IO_SPEC 1\n".toByteArray())) {
            lastDiag = "couldn't stage io_cmd"; return null
        }
        val channels = ((stopHz - startHz) / stepHz + 1).coerceIn(1, 4000)
        val budgetMs = channels * 14L + 6000
        var waited = 0L
        var finished = false
        while (waited < budgetMs) {
            delay(250); waited += 250
            val data = l.storageRead(IO_SPEC)
            if (data != null && data.isNotEmpty()) {
                val pts = parseSpectrum(String(data))
                if (pts.isNotEmpty()) { lastDiag = "${pts.size}ch"; return pts }
            }
            val st = l.storageRead(STATUS)
            if (st != null && st.isNotEmpty()) { finished = true; break }
        }
        val data = l.storageRead(IO_SPEC)
        val pts = if (data != null) parseSpectrum(String(data)) else emptyList()
        if (pts.isNotEmpty()) { lastDiag = "${pts.size}ch"; return pts }
        lastDiag = if (finished) "daemon ran, no spectrum — check valkyrie_io.fap / radio" else "no reply — is valkyrie_io.fap on the SD?"
        return null
    }

    /** Ask the daemon to exit (releases the CC1101 + UART) so the normal split FAPs can run again. */
    suspend fun stopDaemon() {
        val l = FlipperTransport.active ?: run { daemonUp = false; return }
        runCatching { l.storageWrite(IO_STOP, byteArrayOf('x'.code.toByte())) }
        daemonUp = false
    }
}
