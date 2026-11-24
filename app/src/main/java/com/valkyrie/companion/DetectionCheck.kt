package com.valkyrie.companion

/**
 * Purple-team "does my Blue side actually catch my Red side" logic. Pure — no Android deps,
 * unit-tested. Each [Capability] pairs a Red action you can run against your OWN gear with the Blue
 * detector that should see it and the exact signature to expect. The screen runs the Blue detector
 * live while you fire the Red action, then [verdict] turns "did the signature appear?" into a
 * PASS/FAIL, and [coverage] rolls the run up into a score.
 *
 * Scope is deliberately the two phone-side detectors this app ships (Evil-Twin Watch, BLE Tracker
 * Watch) so a check is self-contained and honest — no claim is made about detectors that live
 * elsewhere.
 */
object DetectionCheck {
    data class Capability(
        val id: String,
        val redAction: String,
        val redHow: String,
        val blueDetector: String,
        val blueSignature: String,
    )

    enum class Result { PASS, FAIL, NOT_RUN }

    data class Outcome(val id: String, val result: Result, val evidence: String)

    val matrix: List<Capability> = listOf(
        Capability(
            "evil_twin",
            "Clone your SSID from the BFFB",
            "Beacon-spam your network's name (SSID Attack → Beacon list) on a second radio",
            "Evil-Twin Watch",
            "a TWIN or IMPOSTOR finding for that SSID",
        ),
        Capability(
            "open_clone",
            "Stand up an OPEN copy of your secured SSID",
            "spoofat / Evil Portal with your SSID, no password",
            "Evil-Twin Watch",
            "an OPEN_CLONE (critical) finding",
        ),
        Capability(
            "ble_tracker",
            "Advertise a tracker signature over BLE",
            "blespam a Find My / Tile advert, or power on a real tag, and walk with the phone",
            "BLE Tracker Watch",
            "the device flagged as a follower / known tracker",
        ),
    )

    fun byId(id: String): Capability? = matrix.firstOrNull { it.id == id }

    /** PASS when the Blue detector observed the expected signature during the window. */
    fun verdict(detected: Boolean): Result = if (detected) Result.PASS else Result.FAIL

    /** @return (passes, runs) — runs excludes NOT_RUN so the score reflects what was actually tested. */
    fun coverage(outcomes: List<Outcome>): Pair<Int, Int> {
        val run = outcomes.filter { it.result != Result.NOT_RUN }
        return run.count { it.result == Result.PASS } to run.size
    }
}
