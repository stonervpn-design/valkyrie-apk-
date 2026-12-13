package com.valkyrie.companion

/**
 * Decides how many same-UID frames a Hitag2 crack needs before it can START. The native bitslice
 * search needs two nonces; but when a key for this car is already in [RecoveredKeyStore], a single
 * fresh frame is enough to verify and apply it. Shared by the launch UI and [CrackService] so both
 * gate identically.
 */
object CrackPolicy {
    fun minFrames(cachedKeyPresent: Boolean): Int = if (cachedKeyPresent) 1 else 2
    fun canStart(frameCount: Int, cachedKeyPresent: Boolean): Boolean =
        frameCount >= 1 && frameCount >= minFrames(cachedKeyPresent)
}
