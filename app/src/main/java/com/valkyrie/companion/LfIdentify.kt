package com.valkyrie.companion

/**
 * Parser + verdict for the ChameleonUltra `DATA_CMD_LF_IDENTIFY` (3049)
 * response (nieldk fork + the Valkyrie lf_fingerprint patch).
 *
 * This is Phase 1 — IDENTIFY ONLY. It names the LF transponder family so the
 * (separate, conditional) clone decision is made against a known chip, not a
 * guess. The verdict is deliberately honest: only Hitag2 is clonable by
 * reading. Hitag-3/AES (ID47 / NCF29A1M — the 2023+ Hyundai/Kia smart-key
 * chip) is AES-class with no public break and is NOT clonable by any read;
 * it needs OBD key programming, which is not the CU.
 *
 * Wire format: [family(1)][confidence(1)][freq_khz(1)][n_iv(1)][iv… 2*n BE].
 */
enum class LfTagFamily(val code: Int, val label: String) {
    NONE(0, "No tag detected"),
    KNOWN_DECODED(1, "Known fixed-code tag"),
    HITAG2(2, "Hitag2"),
    HITAG3_AES(3, "Hitag-3 / AES (ID47 / NCF29A1M)"),
    UNKNOWN_PRESENT(4, "Unrecognised tag present");

    companion object {
        fun from(code: Int): LfTagFamily = entries.firstOrNull { it.code == code } ?: UNKNOWN_PRESENT
    }
}

data class LfIdentifyResult(
    val family: LfTagFamily,
    val confidence: Int,
    val freqKhz: Int,
    val intervals: IntArray,
    val clonable: Boolean,
    val verdict: String,
) {
    /** Raw signature as space-separated Tc values, for the "send me the dump" path. */
    fun signatureHex(): String =
        if (intervals.isEmpty()) "(no edges)"
        else intervals.joinToString(" ") { "%02X".format(it and 0xFF) }

    // data class with an array field: value-compare the array, not its identity.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LfIdentifyResult) return false
        return family == other.family && confidence == other.confidence &&
            freqKhz == other.freqKhz && clonable == other.clonable &&
            verdict == other.verdict && intervals.contentEquals(other.intervals)
    }

    override fun hashCode(): Int {
        var h = family.hashCode()
        h = 31 * h + confidence
        h = 31 * h + freqKhz
        h = 31 * h + clonable.hashCode()
        h = 31 * h + verdict.hashCode()
        h = 31 * h + intervals.contentHashCode()
        return h
    }
}

object LfIdentify {

    private fun verdictFor(fam: LfTagFamily): String = when (fam) {
        LfTagFamily.HITAG2 ->
            "Hitag2 — cipher is publicly broken, so the Fiat-style read/crack/clone path applies."
        LfTagFamily.KNOWN_DECODED ->
            "Standard fixed-code tag — use the normal Read/Clone for its type."
        LfTagFamily.HITAG3_AES ->
            "Hitag-3 / AES (ID47 / NCF29A1M) — AES-class, no public break. NOT clonable by reading; " +
                "a working key needs OBD programming, not the CU."
        LfTagFamily.UNKNOWN_PRESENT ->
            "A tag is present but it is NOT Hitag2. On a 2023+ Hyundai/Kia smart key this is the " +
                "Hitag-AES / ID47 type — not clonable by reading. Confirm from the key's chip/part " +
                "number; the raw signature below lets me identify it by hand."
        LfTagFamily.NONE ->
            "No LF transponder answered (the field was driven). Note: the CU antenna is 125 kHz — a " +
                "134 kHz DST tag, or a silent AES immobiliser that only answers its own authenticated " +
                "command, may not respond. Confirm from the key's part number."
    }

    /** Parse an LF_IDENTIFY response. Tolerant of short/over-claimed buffers:
     *  a malformed reply yields a safe NONE rather than throwing. */
    fun parse(d: ByteArray?): LfIdentifyResult {
        if (d == null || d.size < 4) {
            return LfIdentifyResult(LfTagFamily.NONE, 0, 0, IntArray(0), false, verdictFor(LfTagFamily.NONE))
        }
        val fam = LfTagFamily.from(d[0].toInt() and 0xFF)
        val conf = d[1].toInt() and 0xFF
        val freq = d[2].toInt() and 0xFF
        val claimed = d[3].toInt() and 0xFF
        val available = (d.size - 4) / 2
        val n = if (claimed < available) claimed else available
        val iv = IntArray(n) { i ->
            val hi = d[4 + 2 * i].toInt() and 0xFF
            val lo = d[4 + 2 * i + 1].toInt() and 0xFF
            (hi shl 8) or lo
        }
        return LfIdentifyResult(fam, conf, freq, iv, fam == LfTagFamily.HITAG2, verdictFor(fam))
    }
}
