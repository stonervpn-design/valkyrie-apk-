package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit tests for the pure BLE tracker-follower detector (no Android deps). */
class BleTrackerTest {
    private val MIN = 5 * 60_000L // 5 min persistence
    private val MOVE = 150.0      // metres

    private fun s(
        addr: String, tMs: Long, rssi: Int = -60, name: String? = null,
        uuids: List<String> = emptyList(), mfr: List<Int> = emptyList(),
        lat: Double? = null, lon: Double? = null,
    ) = BleTracker.Sighting(addr, name, uuids, mfr, rssi, tMs, lat, lon)

    @Test fun classifiesKnownTrackers() {
        assertEquals(BleTracker.TrackerType.APPLE_FINDMY, BleTracker.classify(s("a", 0, mfr = listOf(0x004C))))
        assertEquals(BleTracker.TrackerType.TILE, BleTracker.classify(s("a", 0, uuids = listOf("feed"))))
        assertEquals(BleTracker.TrackerType.SMARTTAG, BleTracker.classify(s("a", 0, mfr = listOf(0x0075))))
        assertEquals(BleTracker.TrackerType.NONE, BleTracker.classify(s("a", 0, mfr = listOf(0x00E0))))
    }

    @Test fun haversineKnownDistance() {
        // 0.001 deg of latitude is ~111.32 m anywhere.
        assertEquals(111.32, BleTracker.haversineMeters(0.0, 0.0, 0.001, 0.0), 1.0)
        assertEquals(0.0, BleTracker.haversineMeters(51.5, -0.1, 51.5, -0.1), 0.001)
    }

    @Test fun unknownDeviceThatMovesWithYouIsFollower() {
        val f = BleTracker.followers(
            listOf(
                s("AA", 0, lat = 51.5000, lon = -0.1000),
                s("AA", MIN + 1, lat = 51.5030, lon = -0.1000), // ~333 m later
            ),
            MIN, MOVE,
        )
        assertEquals(1, f.size)
        assertEquals("AA", f[0].addr)
        assertTrue(f[0].movedMeters >= MOVE)
        assertFalse(f[0].known)
    }

    @Test fun oneOffSightingIsNotFollower() {
        val f = BleTracker.followers(listOf(s("AA", 0, lat = 51.5, lon = -0.1)), MIN, MOVE)
        assertTrue(f.isEmpty())
    }

    @Test fun stationaryUnknownDeviceIsNotFollower() {
        val f = BleTracker.followers(
            listOf(s("AA", 0, lat = 51.5, lon = -0.1), s("AA", MIN + 1, lat = 51.5, lon = -0.1)),
            MIN, MOVE,
        )
        assertTrue(f.isEmpty())
    }

    @Test fun knownTrackerPersistingIsFollowerEvenIfStationary() {
        val f = BleTracker.followers(
            listOf(
                s("TT", 0, uuids = listOf("feed")),
                s("TT", MIN + 1, uuids = listOf("feed")),
            ),
            MIN, MOVE,
        )
        assertEquals(1, f.size)
        assertEquals(BleTracker.TrackerType.TILE, f[0].type)
        assertTrue(f[0].known)
    }

    @Test fun knownSortedBeforeUnknown() {
        val f = BleTracker.followers(
            listOf(
                // unknown follower (moves)
                s("AA", 0, lat = 51.5000, lon = -0.1), s("AA", MIN + 1, lat = 51.5030, lon = -0.1),
                // known tracker (persists)
                s("TT", 0, uuids = listOf("feed")), s("TT", MIN + 1, uuids = listOf("feed")),
            ),
            MIN, MOVE,
        )
        assertEquals(2, f.size)
        assertTrue(f[0].known)
        assertFalse(f[1].known)
    }
}
