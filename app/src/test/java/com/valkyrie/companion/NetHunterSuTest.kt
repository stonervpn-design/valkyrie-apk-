package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Root acquisition must survive ROMs where `su` is NOT on the app process PATH (common on
 * Magisk/KernelSU installs). [NetHunter.pickSuBinary] walks a candidate list and returns the
 * first binary that a probe confirms grants uid 0, so the app finds root wherever the superuser
 * manager dropped it instead of giving up when the bare `su` exec fails.
 */
class NetHunterSuTest {

    @Test fun picksFirstCandidateThatGrantsRoot() {
        val tried = ArrayList<String>()
        val pick = NetHunter.pickSuBinary(listOf("su", "/system/bin/su", "/sbin/su")) { p ->
            tried.add(p); p == "/system/bin/su" // bare `su` not on PATH; absolute one works
        }
        assertEquals("/system/bin/su", pick)
        // stops at the first match — never probes candidates after the winner
        assertEquals(listOf("su", "/system/bin/su"), tried)
    }

    @Test fun prefersEarlierCandidateWhenSeveralWork() {
        val pick = NetHunter.pickSuBinary(listOf("su", "/sbin/su")) { true }
        assertEquals("su", pick) // list order is the priority order
    }

    @Test fun returnsNullWhenNoCandidateGrantsRoot() {
        val pick = NetHunter.pickSuBinary(listOf("su", "/system/bin/su")) { false }
        assertNull(pick)
    }

    @Test fun defaultCandidatesCoverCommonRootLocationsInPriorityOrder() {
        val c = NetHunter.SU_CANDIDATES
        assertEquals("su", c.first()) // PATH lookup is tried first (works on most Magisk setups)
        // the absolute fallbacks a superuser manager may use must be present
        listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/debug_ramdisk/su").forEach {
            assertTrue("candidates include $it", c.contains(it))
        }
    }
}
