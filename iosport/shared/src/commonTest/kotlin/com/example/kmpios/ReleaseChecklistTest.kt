package com.example.kmpios

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReleaseChecklistTest {
    @Test
    fun defaultChecklistStartsWithThreeOfFourReady() {
        val state = defaultChecklist()
        assertEquals(4, state.totalCount)
        assertEquals(3, state.completedCount)
        assertEquals(75, state.progressPercent)
    }

    @Test
    fun togglingItemUpdatesCountsAndProgress() {
        val initial = defaultChecklist()
        val allDone = initial.toggle("testflight")
        assertEquals(4, allDone.completedCount)
        assertEquals(100, allDone.progressPercent)

        val unchecked = allDone.toggle("shared-code")
        assertEquals(3, unchecked.completedCount)
        assertFalse(unchecked.items.first { it.id == "shared-code" }.done)
    }

    @Test
    fun resetRestoresDefaultState() {
        val modified = defaultChecklist().toggle("testflight").toggle("compose-ui")
        val reset = modified.reset()
        assertEquals(defaultChecklist(), reset)
    }

    @Test
    fun currentPlatformReportsOsAndRuntime() {
        val info = currentPlatform()
        assertTrue(info.osName.isNotBlank(), "Expected non-blank OS name")
        assertTrue(info.runtime.isNotBlank(), "Expected non-blank runtime name")
        assertTrue(info.badgeText().contains("|"))
    }
}
