package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit tests for the pure wardrive aggregation + export (no Android deps). */
class WardriveTest {
    private fun fresh() = LinkedHashMap<String, Wardrive.Spot>()

    @Test fun mergeAddsNewSpot() {
        val m = fresh()
        Wardrive.merge(m, "AA:BB:CC:DD:EE:FF", "Home", 6, BandScan.Band.GHZ24, -55, 51.5, -0.1, 1000L)
        assertEquals(1, m.size)
        val s = m["aa:bb:cc:dd:ee:ff"]!!
        assertEquals(1, s.count)
        assertEquals(-55, s.bestRssi)
        assertEquals("Home", s.ssid)
    }

    @Test fun strongerSightingUpdatesLocationAndRssi() {
        val m = fresh()
        Wardrive.merge(m, "AA:BB:CC:DD:EE:FF", "Home", 6, BandScan.Band.GHZ24, -70, 51.5000, -0.1, 1000L)
        Wardrive.merge(m, "AA:BB:CC:DD:EE:FF", "Home", 6, BandScan.Band.GHZ24, -45, 51.5100, -0.1, 2000L)
        val s = m["aa:bb:cc:dd:ee:ff"]!!
        assertEquals(2, s.count)
        assertEquals(-45, s.bestRssi)
        assertEquals(51.5100, s.lat, 1e-9) // kept the closer (strongest) fix
        assertEquals(1000L, s.firstMs)
        assertEquals(2000L, s.lastMs)
    }

    @Test fun weakerSightingKeepsBestLocation() {
        val m = fresh()
        Wardrive.merge(m, "AA:BB:CC:DD:EE:FF", "Home", 6, BandScan.Band.GHZ24, -45, 51.5100, -0.1, 1000L)
        Wardrive.merge(m, "AA:BB:CC:DD:EE:FF", "Home", 6, BandScan.Band.GHZ24, -80, 51.9999, -0.1, 2000L)
        val s = m["aa:bb:cc:dd:ee:ff"]!!
        assertEquals(-45, s.bestRssi)
        assertEquals(51.5100, s.lat, 1e-9)
    }

    @Test fun fmtTimeIsUtcAndStable() {
        assertEquals("1970-01-01 00:00:00", Wardrive.fmtTime(0L))
    }

    @Test fun wigleCsvHasHeadersAndOneRowPerSpot() {
        val m = fresh()
        Wardrive.merge(m, "AA:BB:CC:DD:EE:FF", "Home", 6, BandScan.Band.GHZ24, -55, 51.5, -0.1, 0L)
        Wardrive.merge(m, "11:22:33:44:55:66", "Cafe", 36, BandScan.Band.GHZ5, -60, 51.6, -0.2, 0L)
        val csv = Wardrive.wigleCsv(m.values, "2.1")
        val lines = csv.trim().split("\n")
        assertTrue(lines[0].startsWith("WigleWifi-1.4"))
        assertTrue(lines[1].startsWith("MAC,SSID,AuthMode,FirstSeen,Channel,RSSI"))
        assertEquals(4, lines.size) // 2 header + 2 rows
        assertTrue(lines.any { it.startsWith("AA:BB:CC:DD:EE:FF,Home,") && it.endsWith(",WIFI") })
    }

    @Test fun ssidWithCommaIsCsvQuoted() {
        val m = fresh()
        Wardrive.merge(m, "AA:BB:CC:DD:EE:FF", "a,b", 6, BandScan.Band.GHZ24, -55, 51.5, -0.1, 0L)
        val csv = Wardrive.wigleCsv(m.values, "2.1")
        assertTrue(csv.contains("\"a,b\""))
    }

    @Test fun kmlContainsCoordinates() {
        val m = fresh()
        Wardrive.merge(m, "AA:BB:CC:DD:EE:FF", "Home", 6, BandScan.Band.GHZ24, -55, 51.5, -0.1, 0L)
        val kml = Wardrive.kml(m.values)
        assertTrue(kml.contains("<kml"))
        assertTrue(kml.contains("-0.1,51.5")) // lon,lat order
    }
}
