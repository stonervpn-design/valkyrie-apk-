package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit tests for the pure counter-surveillance classifier (no Android). */
class SurveillanceTest {

    @Test fun knownTrackerIsFlagged() {
        val t = Surveillance.classifyBle("AirTag", emptyList(), listOf(0x004C), "AA:BB:CC:DD:EE:FF", -60)
        assertNotNull(t)
        assertEquals(Surveillance.Category.TRACKER, t!!.category)
    }

    @Test fun axonNameIsBodycamLikely() {
        val t = Surveillance.classifyBle("AXON-BODY-3", emptyList(), emptyList(), "11:22:33:44:55:66", -50)
        assertNotNull(t)
        assertEquals(Surveillance.Category.BODYCAM, t!!.category)
        assertEquals(Surveillance.Confidence.LIKELY, t.confidence)
    }

    @Test fun wifiCameraSsidHeuristic() {
        val t = Surveillance.classifyWifi("Reolink-CAM-02", "de:ad:be:ef:00:01", -70)
        assertNotNull(t)
        assertEquals(Surveillance.Category.WIFI_CAMERA, t!!.category)
    }

    @Test fun plainSsidIsNotFlagged() {
        assertNull(Surveillance.classifyWifi("MyHomeWiFi", "de:ad:be:ef:00:02", -40))
    }

    @Test fun learnedDeviceIsConfirmed() {
        val learned = listOf(Surveillance.Learned("ble:AA:BB:CC:00:00:01", Surveillance.Category.LEARNED, "Tagged: that van"))
        val t = Surveillance.classifyBle("whatever", emptyList(), emptyList(), "AA:BB:CC:00:00:01", -55, learned)
        assertNotNull(t)
        assertEquals(Surveillance.Confidence.CONFIRMED, t!!.confidence)
    }

    @Test fun airwaveBandIsReachableOthersHonest() {
        val airwave = Surveillance.RF_BANDS.first { it.id == "airwave" }
        assertTrue(airwave.cc1101)
        assertTrue(airwave.startHz >= 387_000_000 && airwave.stopHz <= 464_000_000) // in CC1101 window
        assertTrue(Surveillance.RF_BANDS.first { it.id == "fpv58" }.cc1101.not())     // 5.8 GHz honestly unreachable
    }

    @Test fun rfPeakAboveFloorAndMedianFlags() {
        val band = Surveillance.RF_BANDS.first { it.id == "airwave" }
        // flat -105 noise with one -80 carrier spike
        val pts = (0..60).map { SpecPoint((band.startHz + it * 80_000L).toInt(), if (it == 30) -80 else -105) }
        val t = Surveillance.rfThreat(band, pts)
        assertNotNull(t)
        assertEquals(Surveillance.Category.EMERGENCY, t!!.category)
    }

    @Test fun rfFlatNoiseDoesNotFlag() {
        val band = Surveillance.RF_BANDS.first { it.id == "airwave" }
        val pts = (0..60).map { SpecPoint((band.startHz + it * 80_000L).toInt(), -106) }
        assertNull(Surveillance.rfThreat(band, pts))
    }

    @Test fun unreachableBandNeverSweeps() {
        val fpv = Surveillance.RF_BANDS.first { it.id == "fpv58" }
        val pts = (0..10).map { SpecPoint((fpv.startHz + it).toInt(), -40) } // strong, but band isn't CC1101-reachable
        assertNull(Surveillance.rfThreat(fpv, pts))
    }
}
