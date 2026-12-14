package com.valkyrie.companion

/** JNI bridge to the vendored onyx MIFARE-Classic crypto (crapto1 + darkside + mfkey32_lowmem). */
object ChamCrypto {
    @Volatile private var loaded = false
    val available: Boolean
        get() {
            if (!loaded) try { System.loadLibrary("chamcrypto"); loaded = true } catch (_: Throwable) {}
            return loaded
        }

    /** mfkey32: two reader auths on the same key -> 48-bit key, or -1. Blocking (~1-2 min); off-thread. */
    external fun mfkey32(uid: Int, nt0: Int, nr0: Int, ar0: Int, nt1: Int, nr1: Int, ar1: Int): Long

    /**
     * darkside: recover candidate 48-bit keys from acquire rounds. par/ks are nrounds*8 bytes
     * (round r, nt_diff d at r*8+d). Returns candidate keys (validate each against the card).
     */
    external fun darkside(uid: IntArray, nt: IntArray, nr: IntArray, ar: IntArray,
                          par: ByteArray, ks: ByteArray, nrounds: Int): LongArray?

    /**
     * nested (plain, PRNG_WEAK): recover candidate 48-bit target-sector keys from >=2 acquire
     * samples. nt1/nt2 are per-sample reference/encrypted nonces; par holds 3 parity bits each
     * (bits 0..2). dist = nominal PRNG distance (from DETECT_NT_DIST). Validate each key by auth.
     * Fast (ms-seconds); still run off the main thread.
     */
    external fun nested(uid: Int, dist: Int, nt1: IntArray, nt2: IntArray, par: ByteArray, nsets: Int): LongArray?

    /**
     * static-nested (PRNG_STATIC): recover candidate 48-bit target keys from acquire samples.
     * nt1 = the card's fixed static nonce, nt2 = encrypted target nonce. keyType is the target
     * key's MIFARE auth byte (0x60 = KEY_A, 0x61 = KEY_B). Validate each key by auth. Fast.
     */
    external fun staticNested(uid: Int, keyType: Int, nt1: IntArray, nt2: IntArray, nsets: Int): LongArray?
}
