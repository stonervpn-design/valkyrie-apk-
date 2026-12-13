package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit tests for the pure SSID-attack command builder (no Android deps). */
class SsidAttackTest {
    @Test fun sanitizeTrimsAndKeepsValidNames() {
        assertEquals("MyNet", SsidAttack.sanitize("  MyNet  "))
        assertEquals("a".repeat(32), SsidAttack.sanitize("a".repeat(32)))
    }

    @Test fun sanitizeRejectsEmptyOversizeOrControl() {
        assertNull(SsidAttack.sanitize(""))
        assertNull(SsidAttack.sanitize("   "))
        assertNull(SsidAttack.sanitize("a".repeat(33)))   // SSID max is 32 bytes
        assertNull(SsidAttack.sanitize("bad\nname"))
    }

    @Test fun beaconListSessionClearsAddsAndLaunches() {
        val cmds = SsidAttack.buildSession(listOf("Alpha", "Bravo"), SsidAttack.Mode.BEACON_LIST)
        assertEquals(
            listOf("stopscan", "clearlist -s", "ssid -a -n \"Alpha\"", "ssid -a -n \"Bravo\"", "attack -t beacon -l"),
            cmds,
        )
    }

    @Test fun invalidNamesDroppedAndDuplicatesCollapsed() {
        val cmds = SsidAttack.buildSession(listOf("Alpha", "Alpha", "", "a".repeat(40)), SsidAttack.Mode.BEACON_LIST)
        assertEquals(listOf("stopscan", "clearlist -s", "ssid -a -n \"Alpha\"", "attack -t beacon -l"), cmds)
    }

    @Test fun listModeWithNoValidNamesProducesNothing() {
        assertTrue(SsidAttack.buildSession(listOf("", "   "), SsidAttack.Mode.BEACON_LIST).isEmpty())
    }

    @Test fun randomModeIgnoresListAndJustLaunches() {
        assertEquals(listOf("stopscan", "attack -t beacon -r"), SsidAttack.buildSession(listOf("Alpha"), SsidAttack.Mode.BEACON_RANDOM))
        assertEquals(listOf("stopscan", "attack -t rickroll"), SsidAttack.buildSession(emptyList(), SsidAttack.Mode.RICKROLL))
    }

    @Test fun probeFloodUsesTheList() {
        assertTrue(SsidAttack.Mode.PROBE_FLOOD.usesList)
        val cmds = SsidAttack.buildSession(listOf("Alpha"), SsidAttack.Mode.PROBE_FLOOD)
        assertEquals(listOf("stopscan", "clearlist -s", "ssid -a -n \"Alpha\"", "attack -t probe"), cmds)
    }

    @Test fun stopIsStopscan() {
        assertEquals("stopscan", SsidAttack.STOP)
    }
}
