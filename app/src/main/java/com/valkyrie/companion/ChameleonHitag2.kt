package com.valkyrie.companion

/**
 * Hitag2 (125 kHz crypto immobiliser) operations over the ChameleonUltra, using the firmware's
 * `lf hitag2` command set (nieldk fork, main — not in any tagged release < this build).
 *
 * Two recovery paths the firmware supports, both surfaced here:
 *  - **On-device malleability crack** ([hitag2Crack]): replay one captured 8-byte {nR}{aR}, the device
 *    brute-forces the encrypted read and dumps all 8 pages. No key recovery, no PC needed.
 *  - **Nonce capture → key recovery** ([hitag2EmulateForCapture] + [hitag2ReadNonces]): the Chameleon
 *    emulates a Hitag2 tag, real readers authenticate against it, the {nR}{aR} pairs accumulate on the
 *    device; pull them here and feed to the GPU/CPU cracker ([GpuHitag2] / CrackService) for the key.
 *
 * Caveat carried from the firmware docs: the reader-side ([hitag2ReadPassword]/[hitag2CryptoRead]) RF/32
 * bit-timing is first-cut (not yet tuned from a real capture), so live tag reads may be flaky; emulation
 * + nonce capture is the dependable path. [hitag2RawCapture] exists to grab a real trace for tuning.
 */

private const val HITAG2_RW_TIMEOUT = 12_000L
private const val HITAG2_CRACK_TIMEOUT = 30_000L

/** UID (page0) as a 32-bit big-endian value. */
fun hitag2UidFromPages(pages: Array<ByteArray>): Long {
    if (pages.isEmpty() || pages[0].size < 4) return 0L
    val p = pages[0]
    return ((p[0].toLong() and 0xFF) shl 24) or ((p[1].toLong() and 0xFF) shl 16) or
        ((p[2].toLong() and 0xFF) shl 8) or (p[3].toLong() and 0xFF)
}

/**
 * Candidate 48-bit Hitag2 key from a page dump: page4 (KEYLOW, 4 bytes) ++ page5[0..1]
 * (KEYHIGH, 2 bytes). Returns null if there are <6 pages or the key pages read back
 * protected (all 0x00 or all 0xFF) — i.e. not actually recoverable from a dump.
 * Byte order is the documented default; it (and KeyConvert) are UNVERIFIED until a
 * real-fob round-trip.
 */
fun hitag2KeyFromPages(pages: Array<ByteArray>): ByteArray? {
    if (pages.size < 6 || pages[4].size < 4 || pages[5].size < 2) return null
    val key = byteArrayOf(
        pages[4][0], pages[4][1], pages[4][2], pages[4][3], pages[5][0], pages[5][1],
    )
    if (key.all { it.toInt() == 0 } || key.all { it.toInt() and 0xFF == 0xFF }) return null
    return key
}

private fun hex(b: ByteArray) = ChameleonProto.hex(b)

private suspend fun tagMode(c: ChameleonBle) {
    c.cmd(ChameleonProto.CHANGE_DEVICE_MODE, byteArrayOf(ChameleonProto.MODE_TAG.toByte()))
}

private suspend fun activeSlotId(c: ChameleonBle): Int {
    val (st, d) = c.cmd(ChameleonProto.GET_ACTIVE_SLOT)
    return if (st == ChameleonProto.STATUS_SUCCESS && d != null && d.isNotEmpty()) d[0].toInt() and 0xFF else 0
}

private fun printPages(pages: Array<ByteArray>, onLine: (String) -> Unit, save: String? = null) {
    pages.forEachIndexed { i, p -> onLine("page$i  ${hex(p)}") }
    // page0 = UID, page3 = config + tag password (useful call-outs)
    onLine("UID ${hex(pages[0])} · config/pwd ${hex(pages[3])}")
    if (save != null) exportText(save, buildString {
        appendLine("# Hitag2 dump  UID ${hex(pages[0])}")
        pages.forEachIndexed { i, p -> appendLine("page%d %s".format(i, hex(p))) }
    })
}

/** Password-mode read: send the reader password, dump all 8 pages if the tag accepts it. */
suspend fun hitag2ReadPassword(c: ChameleonBle, password4: ByteArray, onLine: (String) -> Unit, onStatus: (String) -> Unit, onDone: () -> Unit, onPages: (Array<ByteArray>) -> Unit = {}) {
    readerMode(c)
    onStatus("Hitag2 password read…")
    val (st, d) = c.cmd(ChameleonProto.LF_HITAG2_READ, ChameleonProto.hitag2Read(password4), HITAG2_RW_TIMEOUT)
    if (st == ChameleonProto.STATUS_LF_OK && d != null) {
        val pages = ChameleonProto.parseHitag2Pages(d)
        if (pages != null) { printPages(pages, onLine, "hitag2_dump.txt"); onPages(pages); onStatus("Read OK — 8 pages dumped (saved).") }
        else onStatus("Read OK but short payload (${d.size}B).")
    } else {
        val f = d?.let { ChameleonProto.parseHitag2ReadFail(it) }
        onStatus(if (f != null) "No read — stage ${f.stage} (1=no START_AUTH,2=pwd rejected,3=page read), UID ${hex(f.uid)}"
                 else "No Hitag2 tag / no answer (status ${"%02X".format(st)}).")
    }
    onDone()
}

/** Crypto-mode read with a KNOWN 6-byte key (no key recovery). */
suspend fun hitag2CryptoRead(c: ChameleonBle, key6: ByteArray, onLine: (String) -> Unit, onStatus: (String) -> Unit, onDone: () -> Unit, onPages: (Array<ByteArray>) -> Unit = {}) {
    readerMode(c)
    onStatus("Hitag2 crypto read (known key)…")
    val (st, d) = c.cmd(ChameleonProto.LF_HITAG2_CRYPTO_READ, ChameleonProto.hitag2CryptoRead(key6), HITAG2_RW_TIMEOUT)
    if (st == ChameleonProto.STATUS_LF_OK && d != null) {
        val pages = ChameleonProto.parseHitag2Pages(d)
        if (pages != null) { printPages(pages, onLine, "hitag2_dump.txt"); onPages(pages); onStatus("Crypto read OK — 8 pages dumped (saved).") }
        else onStatus("Read OK but short payload (${d.size}B).")
    } else {
        val f = d?.let { ChameleonProto.parseHitag2ReadFail(it) }
        onStatus(if (f != null) "No read — stage ${f.stage} (2=challenge rejected: wrong key/not crypto), UID ${hex(f.uid)}"
                 else "No Hitag2 tag / no answer (status ${"%02X".format(st)}).")
    }
    onDone()
}

/**
 * On-device malleability crack ("Gone in 360 Seconds" §5.1): replay one captured 8-byte {nR}{aR}
 * against the (unknown-key, crypto-mode) tag on the antenna and dump all 8 pages.
 */
suspend fun hitag2Crack(c: ChameleonBle, nrar8: ByteArray, onLine: (String) -> Unit, onStatus: (String) -> Unit, onDone: () -> Unit, onPages: (Array<ByteArray>) -> Unit = {}) {
    if (nrar8.size != 8) { onStatus("Need an 8-byte {nR}{aR} pair."); onDone(); return }
    readerMode(c)
    onStatus("Hitag2 malleability crack (replaying {nR}{aR})…")
    val (st, d) = c.cmd(ChameleonProto.LF_HITAG2_CRACK, ChameleonProto.hitag2Crack(nrar8), HITAG2_CRACK_TIMEOUT)
    if (st == ChameleonProto.STATUS_LF_OK && d != null) {
        val pages = ChameleonProto.parseHitag2Pages(d)
        if (pages != null) { printPages(pages, onLine, "hitag2_crack.txt"); onPages(pages); onStatus("Crack OK — pages recovered (incl. tag password in page3, saved).") }
        else onStatus("Crack OK but short payload (${d.size}B).")
    } else {
        val f = d?.let { ChameleonProto.parseHitag2CrackFail(it) }
        onStatus(if (f != null) "Crack failed — status ${f.status} (1=no UID,2=e-cmd not answered: not crypto/bad {nR}{aR},3=no page0), UID ${hex(f.uid)}"
                 else "Crack failed / no tag (status ${"%02X".format(st)}).")
    }
    onDone()
}

/**
 * Arm the Chameleon to emulate a Hitag2 tag so readers' {nR}{aR} get captured for key recovery.
 * @param pages32 the 8 emulated pages (32 bytes): page0 UID, page1 reader pwd, page3 config+pwd, rest data.
 */
suspend fun hitag2EmulateForCapture(c: ChameleonBle, pages32: ByteArray, onStatus: (String) -> Unit, onDone: () -> Unit) {
    if (pages32.size != 32) { onStatus("Hitag2 emulation needs 32 bytes (8 pages)."); onDone(); return }
    val slot = activeSlotId(c)
    c.cmd(ChameleonProto.SET_SLOT_TAG_TYPE, ChameleonProto.setSlotTagType(slot, ChameleonProto.TT_HITAG2))
    c.cmd(ChameleonProto.SET_SLOT_ENABLE, ChameleonProto.setSlotEnable(slot, ChameleonProto.SENSE_LF, true))
    val (sst, _) = c.cmd(ChameleonProto.HITAG2_SET_EMU_ID, ChameleonProto.hitag2SetEmuId(pages32))
    c.cmd(ChameleonProto.SLOT_DATA_CONFIG_SAVE)
    c.cmd(ChameleonProto.HITAG2_CLEAR_NONCES)
    tagMode(c)
    // ht2crack5 header: it needs the UID (page0) plus the {nR}{aR} lines Collect appends.
    exportText("hitag2_nonces.txt", "# Hitag2 {nR}{aR} capture  UID ${hex(pages32.copyOf(4))}  (feed to proxmark3 ht2crack5)\n")
    onStatus(if (sst == ChameleonProto.STATUS_SUCCESS)
                 "Emulating Hitag2 on slot $slot — present to readers, then read captured nonces."
             else "Set emu pages failed (status ${"%02X".format(sst)}).")
    onDone()
}

/** Pull the {nR}{aR} pairs captured while emulating. Returns them raw for the cracker, and streams hex. */
suspend fun hitag2ReadNonces(c: ChameleonBle, onLine: (String) -> Unit, onStatus: (String) -> Unit): List<ByteArray> {
    val (st, d) = c.cmd(ChameleonProto.HITAG2_GET_NONCES)
    if (st != ChameleonProto.STATUS_SUCCESS || d == null) { onStatus("Could not read nonces (status ${"%02X".format(st)})."); return emptyList() }
    val pairs = ChameleonProto.parseHitag2Nonces(d)
    pairs.forEachIndexed { i, p -> onLine("{nR}{aR} #$i  ${hex(p)}") }
    // Append each pair as "nR aR" (8 hex bytes) for PC ht2crack5.
    pairs.forEach { p -> exportText("hitag2_nonces.txt", hex(p).replace(" ", "") + "\n") }
    onStatus("${pairs.size} nonce pair(s) captured (saved hitag2_nonces.txt). Need ≥2 distinct for ht2crack5 key recovery.")
    return pairs
}

/** Clear the captured {nR}{aR} log. */
suspend fun hitag2ClearNonces(c: ChameleonBle): Boolean =
    c.cmd(ChameleonProto.HITAG2_CLEAR_NONCES).first == ChameleonProto.STATUS_SUCCESS

/**
 * Bench helper (needs the key): make the emulated tag run `count` crypto auths with distinct reader
 * nonces, so another emulating Chameleon captures distinct {nR}{aR} (firmware §5.3). Count 1..32.
 */
suspend fun hitag2GenNonces(c: ChameleonBle, key6: ByteArray, count: Int, onStatus: (String) -> Unit, onDone: () -> Unit) {
    readerMode(c)
    val (st, d) = c.cmd(ChameleonProto.LF_HITAG2_GEN_NONCES, ChameleonProto.hitag2GenNonces(key6, count.coerceIn(1, 32)), HITAG2_CRACK_TIMEOUT)
    val answered = if (d != null && d.isNotEmpty()) d[0].toInt() and 0xFF else 0
    onStatus(if (st == ChameleonProto.STATUS_LF_OK) "Generated $answered/$count auth(s)." else "gen-nonces failed (status ${"%02X".format(st)}).")
    onDone()
}

/**
 * Debug: raw GPIOTE edge-interval capture after START_AUTH, for tuning the reader-side RF/32 timing
 * when live read/cread fail. Returns (rx-arm gap µs, hfclk-was-crystal, interval list).
 */
suspend fun hitag2RawCapture(c: ChameleonBle, bothEdges: Boolean, onLine: (String) -> Unit, onStatus: (String) -> Unit, onDone: () -> Unit) {
    readerMode(c)
    val (st, d) = c.cmd(ChameleonProto.LF_HITAG2_RAW_CAPTURE, ChameleonProto.hitag2RawCapture(bothEdges))
    if (st == ChameleonProto.STATUS_LF_OK && d != null && d.size >= 6) {
        val gapTicks = (d[0].toInt() and 0xFF) or ((d[1].toInt() and 0xFF) shl 8) or ((d[2].toInt() and 0xFF) shl 16) or ((d[3].toInt() and 0xFF) shl 24)
        val rxArmGapUs = Math.round(gapTicks.toLong() * 1_000_000.0 / 16384.0)
        val hfclk = d[4].toInt() != 0
        val n = d[5].toInt() and 0xFF
        val intervals = (0 until n).map { d[6 + it].toInt() and 0xFF }
        onLine("rx-arm gap ${rxArmGapUs}µs · hfclk=${if (hfclk) "crystal" else "RC"} · $n edges")
        if (intervals.isNotEmpty()) onLine(intervals.joinToString(" "))
        onStatus("Raw capture: $n edge intervals.")
    } else onStatus("Raw capture failed / no edges (status ${"%02X".format(st)}).")
    onDone()
}

/**
 * Identify-only: fingerprint whatever LF transponder is on the antenna and
 * return the family + honest clone verdict ([LfIdentify]). Does NOT read,
 * clone, or recover any key — it exists so the clone decision is made against
 * a known chip. Returns null if the device didn't answer the command.
 */
suspend fun lfIdentify(c: ChameleonBle, onStatus: (String) -> Unit): LfIdentifyResult? {
    readerMode(c)
    onStatus("Identifying LF tag…")
    val (st, d) = c.cmd(ChameleonProto.LF_IDENTIFY, ByteArray(0), HITAG2_RW_TIMEOUT)
    if (st != ChameleonProto.STATUS_SUCCESS) {
        onStatus("Identify failed (status ${"%02X".format(st)}).")
        return null
    }
    val r = LfIdentify.parse(d)
    onStatus("${r.family.label} · ${r.confidence}% · ${r.freqKhz} kHz")
    return r
}
