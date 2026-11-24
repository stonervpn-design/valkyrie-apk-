package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** JVM unit tests for the pure BLE-spam advert builders (no Android deps). */
class BleSpamTest {
    private val rnd = Random(42)

    @Test fun appleProximityIsAppleManufacturerPairingType() {
        val a = BleSpam.appleProximity(0x0E20, rnd)
        assertEquals(0x004C, a.manufacturerId)
        assertEquals(0x07, a.manufacturerData!![0].toInt() and 0xFF) // proximity-pairing continuity type
        assertEquals(0x19, a.manufacturerData!![1].toInt() and 0xFF) // continuity length
        // the model id bytes are carried in the payload
        val bytes = a.manufacturerData!!.map { it.toInt() and 0xFF }
        assertTrue(bytes.contains(0x0E) && bytes.contains(0x20))
    }

    @Test fun appleActionCarriesActionCode() {
        val a = BleSpam.appleAction(0x27, rnd) // AppleTV setup
        assertEquals(0x004C, a.manufacturerId)
        assertEquals(0x0F, a.manufacturerData!![0].toInt() and 0xFF) // nearby-action type
        assertEquals(0xC1, a.manufacturerData!![2].toInt() and 0xFF) // flags
        assertEquals(0x27, a.manufacturerData!![3].toInt() and 0xFF) // action
    }

    @Test fun fastPairIsServiceData() {
        val a = BleSpam.fastPair(0x123456)
        assertEquals(0xFE2C, a.serviceUuid16)
        assertEquals(listOf(0x12, 0x34, 0x56), a.serviceData!!.map { it.toInt() and 0xFF })
    }

    @Test fun swiftPairIsMicrosoftWithName() {
        val a = BleSpam.swiftPair("Valkyrie")
        assertEquals(0x0006, a.manufacturerId)
        val b = a.manufacturerData!!.map { it.toInt() and 0xFF }
        assertEquals(listOf(0x03, 0x00, 0x80), b.take(3))
        assertTrue(b.containsAll("Valkyrie".toByteArray().map { it.toInt() and 0xFF }))
    }

    @Test fun catalogsAreNonEmpty() {
        assertTrue(BleSpam.appleModels.isNotEmpty())
        assertTrue(BleSpam.appleActions.isNotEmpty())
        assertTrue(BleSpam.fastPairModels.isNotEmpty())
    }

    @Test fun randomProducesAValidAdvertPerKind() {
        BleSpam.Kind.values().forEach { k ->
            val a = BleSpam.random(k, rnd)
            assertTrue(a.manufacturerData != null || a.serviceData != null)
        }
    }
}
