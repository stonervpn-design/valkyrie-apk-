package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit tests for the pure Meta-glasses BLE classifier (no Android). */
class MetaGlassesTest {

    @Test fun luxotticaPlusServiceIsHighConfidenceGlasses() {
        val m = MetaGlasses.classify("Ray-Ban Meta", listOf("fd5f"), listOf(MetaGlasses.CID_LUXOTTICA))
        assertNotNull(m)
        assertEquals(MetaGlasses.Confidence.HIGH, m!!.confidence)
        assertTrue(m.cameraGlasses)
    }

    @Test fun serviceUuidAloneIsHighConfidence() {
        val m = MetaGlasses.classify(null, listOf("fd5f"), emptyList())
        assertNotNull(m)
        assertEquals(MetaGlasses.Confidence.HIGH, m!!.confidence)
        assertTrue(m.cameraGlasses)
    }

    @Test fun full128BitServiceUuidMatches() {
        val m = MetaGlasses.classify(null, listOf("0000fd5f-0000-1000-8000-00805f9b34fb"), emptyList())
        assertNotNull(m)
        assertTrue(m!!.cameraGlasses)
    }

    @Test fun luxotticaCidAloneIsMediumGlasses() {
        val m = MetaGlasses.classify(null, emptyList(), listOf(MetaGlasses.CID_LUXOTTICA))
        assertNotNull(m)
        assertEquals(MetaGlasses.Confidence.MEDIUM, m!!.confidence)
        assertTrue(m.cameraGlasses)
    }

    @Test fun metaTechIdAloneIsLowAndNotAssertedCameraGlasses() {
        // 0x058E is also emitted by Quest headsets — must not be claimed as camera glasses.
        val m = MetaGlasses.classify(null, emptyList(), listOf(MetaGlasses.CID_META_TECH))
        assertNotNull(m)
        assertEquals(MetaGlasses.Confidence.LOW, m!!.confidence)
        assertFalse(m.cameraGlasses)
    }

    @Test fun nameHintIsLowConfidenceGlasses() {
        val m = MetaGlasses.classify("Oakley Meta HSTN", emptyList(), emptyList())
        assertNotNull(m)
        assertEquals(MetaGlasses.Confidence.LOW, m!!.confidence)
        assertTrue(m.cameraGlasses)
    }

    @Test fun strongerSignalWinsOverName() {
        // A device with both a name hint and the Luxottica CID should report the stronger (CID) tier.
        val m = MetaGlasses.classify("Ray-Ban", emptyList(), listOf(MetaGlasses.CID_LUXOTTICA))
        assertEquals(MetaGlasses.Confidence.MEDIUM, m!!.confidence)
    }

    @Test fun unrelatedDeviceIsNull() {
        assertNull(MetaGlasses.classify("AirPods", listOf("feed"), listOf(0x004C)))
        assertFalse(MetaGlasses.isMeta("Galaxy Buds", emptyList(), listOf(0x0075)))
    }

    // ---- BFFB board output parsing (`sniffbt -t meta` → "Meta Device: <rssi> <name-or-MAC>") ----

    @Test fun parsesBoardMetaLineWithName() {
        val h = MarauderSurv.parseMeta("Meta Device: -67 Ray-Ban Meta")
        assertNotNull(h)
        assertEquals(-67, h!!.rssi)
        assertEquals("Ray-Ban Meta", h.id)
    }

    @Test fun parsesBoardMetaLineWithMac() {
        val h = MarauderSurv.parseMeta("Meta Device: -72 AA:BB:CC:DD:EE:FF")
        assertNotNull(h)
        assertEquals(-72, h!!.rssi)
        assertEquals("AA:BB:CC:DD:EE:FF", h.id)
    }

    @Test fun ignoresNonMetaBoardLines() {
        assertNull(MarauderSurv.parseMeta("Bluetooth scan started"))
        assertNull(MarauderSurv.parseMeta(""))
    }
}
