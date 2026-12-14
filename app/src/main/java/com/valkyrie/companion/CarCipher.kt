package com.valkyrie.companion

/**
 * JNI bridge to the native automotive/access cipher engines (DST40, and — as they land — AUT64,
 * iCLASS legacy, DST80, Jaguar/JLR AES). Each is a faithful C port of the user's proven
 * keeloq-crack/onyx reference, host-KAT'd against published vectors before shipping. Loaded from
 * libvalkyriesolver (same .so as NativeSolver). Call the brute searches off the main thread.
 */
object CarCipher {
    @Volatile private var loaded = false
    val available: Boolean
        get() {
            if (!loaded) { try { System.loadLibrary("valkyriesolver"); loaded = true } catch (_: Throwable) {} }
            return loaded
        }

    // ---- DST40 (TI, 40-bit; first-gen immobilisers / Speedpass) ----

    /** 24-bit DST40 signature for a 40-bit challenge under a 40-bit key. */
    external fun dst40Sign(challenge: Long, key: Long): Long

    /**
     * Brute-force a 40-bit DST40 key from challenge/response pair(s) over [keyStart, keyStart+keyCount).
     * Supply a second pair (has2=true) to pin the key uniquely — one 24-bit response leaves ~2^16
     * candidates. Returns the key, or -1 if none in range matches. Honestly: the full 2^40 space is an
     * overnight-scale run on a phone even across all cores; shard with keyStart/keyCount, or narrow it
     * with a known factory/region key range. Poll [carScanned] for progress; [carCancel] to abort.
     */
    external fun dst40Crack(
        chal: Long, resp: Int, chal2: Long, resp2: Int, has2: Boolean,
        keyStart: Long, keyCount: Long, threads: Int,
    ): Long

    // ---- DST80 (TI 80-bit; Toyota/Lexus etc.) ----

    /** 24-bit DST80 response from the two 40-bit key halves and a 40-bit challenge. Response
     *  generator only (emulation/verification) — the 2^80 key space has no tractable brute. */
    external fun dst80Response(keyl: Long, keyr: Long, challenge: Long): Long

    // ---- AUT64 (64-bit Feistel immobiliser; VAG/Mazda) ----

    /** AUT64-encrypt an 8-byte block under a 16-byte packed key. Null if the key isn't a valid
     *  permutation. The cipher is a direct vendoring of the user's proven C aut64 (Garcia USENIX'16). */
    external fun aut64Encrypt(packedKey: ByteArray, block: ByteArray): ByteArray?

    /** AUT64-decrypt an 8-byte block under a 16-byte packed key. Inverse of [aut64Encrypt]. */
    external fun aut64Decrypt(packedKey: ByteArray, block: ByteArray): ByteArray?

    // ---- HID iClass / Picopass legacy (DES-based key diversification + CHECK MAC) ----

    /** Standard-Security diversified key: hash0(DES_ECB(master_key, csn)). csn/master/out = 8 bytes. */
    external fun iclassDiversify(csn: ByteArray, masterKey: ByteArray): ByteArray?

    /** Elite ("high security") diversified key from an 8-byte dealer custom key (hash2+hash1+diversify). */
    external fun iclassEliteDiversify(csn: ByteArray, customKey: ByteArray): ByteArray?

    /** CHECK-command 4-byte MAC: 12-byte reader challenge||nonce + 8-byte diversified key. */
    external fun iclassDoMac(ccNr: ByteArray, divKey: ByteArray): ByteArray?

    /** Apply odd DES parity to an 8-byte key (needed on the published HID default key before use). */
    external fun iclassWithParity(key8: ByteArray): ByteArray?

    // ---- Jaguar/Land Rover (Ford V1 JLR) AES-Feistel rolling fob ----

    /** Decipher an 8-byte JLR rolling payload under a 16-byte car key -> plaintext (btn||cnt||id). */
    external fun jlrDecipher(key16: ByteArray, payload8: ByteArray): ByteArray?

    /** Encipher an 8-byte plaintext (fob direction) -> rolling payload. */
    external fun jlrEncipher(key16: ByteArray, plain8: ByteArray): ByteArray?

    /**
     * Recover the 32-bit key entropy X (car key = X||~X||~X||X) by brute-forcing the 2^32 space
     * against captured payload(s). `folded` = frame's folded fob id (raw[5..6]); a second payload
     * (has2) pins X uniquely. Returns X (0..2^32-1) or -1. Hardware AES on the 808; the full sweep
     * is minutes across all cores. Shard with xStart/xCount; poll [carScanned]; [carCancel] aborts.
     */
    external fun jlrSweep(
        payload1: ByteArray, folded: Int, payload2: ByteArray, has2: Boolean,
        xStart: Long, xCount: Long, threads: Int,
    ): Long

    /** Keys tried so far by the running brute (progress). */
    external fun carScanned(): Long

    /** Ask the running brute to stop. */
    external fun carCancel()
}
