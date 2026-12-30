package com.example.kmpios

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReleaseChecklistTest {
    @Test
    fun defaultChecklistStartsWithThreeOfSixReady() {
        val state = defaultChecklist()
        assertEquals(6, state.totalCount)
        assertEquals(3, state.completedCount)
        assertEquals(50, state.progressPercent)
    }

    @Test
    fun togglingItemUpdatesCountsAndProgress() {
        val initial = defaultChecklist()
        val afterSideload = initial.toggle("sideload")
        assertEquals(4, afterSideload.completedCount)
        assertTrue(afterSideload.items.first { it.id == "sideload" }.done)

        val unchecked = afterSideload.toggle("pipeline")
        assertEquals(3, unchecked.completedCount)
        assertFalse(unchecked.items.first { it.id == "pipeline" }.done)
    }

    @Test
    fun resetRestoresDefaultState() {
        val modified = defaultChecklist().toggle("sideload").toggle("compose-ui")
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
