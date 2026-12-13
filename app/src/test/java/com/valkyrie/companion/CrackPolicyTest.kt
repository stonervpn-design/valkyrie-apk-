package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * How many same-UID frames a Hitag2 crack needs to START. The bitslice search needs two nonces to
 * disambiguate, but if we already hold a recovered key for this car we only need ONE fresh frame to
 * confirm it reproduces and apply it instantly.
 */
class CrackPolicyTest {
    @Test fun needsTwoFramesWithoutAStoredKey() {
        assertEquals(2, CrackPolicy.minFrames(cachedKeyPresent = false))
        assertFalse(CrackPolicy.canStart(1, cachedKeyPresent = false))
        assertTrue(CrackPolicy.canStart(2, cachedKeyPresent = false))
    }

    @Test fun oneFrameIsEnoughWithAStoredKey() {
        assertEquals(1, CrackPolicy.minFrames(cachedKeyPresent = true))
        assertTrue(CrackPolicy.canStart(1, cachedKeyPresent = true))
        assertTrue(CrackPolicy.canStart(2, cachedKeyPresent = true))
    }

    @Test fun zeroFramesNeverStarts() {
        assertFalse(CrackPolicy.canStart(0, cachedKeyPresent = true))
        assertFalse(CrackPolicy.canStart(0, cachedKeyPresent = false))
    }
}
