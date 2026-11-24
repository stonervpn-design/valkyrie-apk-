package com.valkyrie.companion

/**
 * Meta smart-glasses detector — pure, Android-free, unit-testable (mirrors [BleTracker] / [Surveillance]).
 * Recognises Ray-Ban Meta / Oakley Meta camera glasses (and, at lower confidence, other Meta BLE
 * wearables) from the public BLE fields they advertise, so the fox-hunt screen can walk one down by RSSI.
 *
 * Signatures are the publicly assigned Bluetooth SIG company IDs and the Meta Gen-2 glasses 16-bit
 * service UUID — fields that stay put even as the MAC randomises. Confidence is explicit and honest,
 * in the project's no-placeholder style:
 *  - Luxottica's frame-maker company ID (0x0D53) or the glasses service UUID (0xFD5F) is a STRONG
 *    camera-glasses signal.
 *  - The generic "Meta Platforms Technologies" ID (0x058E) is ALSO emitted by Quest VR headsets, so it
 *    is only a weak "a Meta radio is nearby" hint — never asserted to be camera glasses.
 *
 * Tiering follows the public open-source detectors (duderayuh/oui-spy GlassHunter, yjeanrenaud/
 * nearbyglasses); the constants here are public BLE assigned numbers, not copied code.
 */
object MetaGlasses {
    enum class Confidence { HIGH, MEDIUM, LOW }

    /** Bluetooth SIG company identifiers (public assigned numbers). */
    const val CID_LUXOTTICA = 0x0D53   // Luxottica Group — maker of Ray-Ban Meta / Oakley Meta frames
    const val CID_META = 0x01AB        // Meta Platforms, Inc.
    const val CID_META_TECH = 0x058E   // Meta Platforms Technologies — shared across Meta wearables incl. Quest

    /** 16-bit service UUID the Gen-2 glasses advertise (full form 0000fd5f-0000-1000-8000-00805f9b34fb). */
    const val SVC_GLASSES = "fd5f"

    /** Lower-cased advertised-name substrings seen on Meta / Ray-Ban glasses + their HeyCyan companion SDK. */
    private val NAMES = listOf(
        "ray-ban", "rayban", "ray ban", "wayfarer", "headliner", "skyler",
        "oakley meta", "oakley hstn", "meta glasses", "meta view", "heycyan",
    )

    data class Match(
        val label: String,
        val confidence: Confidence,
        /** true = signature specific to camera glasses; false = a Meta radio that MIGHT be a Quest headset. */
        val cameraGlasses: Boolean,
        val reason: String,
    )

    /**
     * Classify one BLE advert. Returns null when nothing Meta-ish is present; most-specific signal wins.
     * [serviceUuids] may be 16-bit short form ("fd5f") or full 128-bit — both are accepted.
     */
    fun classify(name: String?, serviceUuids: List<String>, manufacturerIds: List<Int>): Match? {
        val hasSvc = serviceUuids.any { raw ->
            val u = raw.lowercase()
            u == SVC_GLASSES || (u.length >= 8 && u.substring(4, 8) == SVC_GLASSES)
        }
        val lux = CID_LUXOTTICA in manufacturerIds
        val metaInc = CID_META in manufacturerIds
        val metaTech = CID_META_TECH in manufacturerIds
        val nm = name?.lowercase()?.takeIf { it.isNotBlank() }
        val nameHit = nm != null && NAMES.any { it in nm }
        return when {
            lux && hasSvc -> Match("Ray-Ban / Oakley Meta glasses", Confidence.HIGH, true,
                "Luxottica company ID 0x0D53 + Meta glasses service 0xFD5F")
            hasSvc -> Match("Meta glasses", Confidence.HIGH, true,
                "Meta glasses service UUID 0xFD5F")
            lux -> Match("Ray-Ban / Oakley Meta glasses", Confidence.MEDIUM, true,
                "Luxottica company ID 0x0D53 (Ray-Ban / Oakley Meta frame maker)")
            metaInc -> Match("Meta glasses (likely)", Confidence.MEDIUM, true,
                "Meta Platforms company ID 0x01AB")
            nameHit -> Match("Meta glasses (name match)", Confidence.LOW, true,
                "advertised name “$nm”")
            metaTech -> Match("Meta wearable", Confidence.LOW, false,
                "Meta Platforms Technologies ID 0x058E — also used by Quest VR headsets")
            else -> null
        }
    }

    fun isMeta(name: String?, serviceUuids: List<String>, manufacturerIds: List<Int>): Boolean =
        classify(name, serviceUuids, manufacturerIds) != null

    fun confidenceLabel(c: Confidence): String = when (c) {
        Confidence.HIGH -> "high"
        Confidence.MEDIUM -> "likely"
        Confidence.LOW -> "possible"
    }
}
