package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit tests for the pure Target model, codec and validator (no Android deps). */
class TargetTest {

    @Test fun codecRoundTripsTrickyChars() {
        val t = Target(
            id = "t1",
            label = "Client A \u0001 gateway",
            type = TargetType.IPV4,
            value = "10.0.0.1",
            meta = mapOf("note" to "line1\nline2", "k\u001f" to "v"),
        )
        val back = TargetCodec.decode(TargetCodec.encode(t))
        assertEquals(t, back)
    }

    @Test fun decodeOfCorruptReturnsNull() {
        assertNull(TargetCodec.decode("not a real encoded target"))
        assertNull(TargetCodec.decode(""))
    }

    @Test fun ipv4Validation() {
        assertEquals("10.0.0.1", TargetValidator.normalize(TargetType.IPV4, " 10.0.0.1 "))
        assertNull(TargetValidator.normalize(TargetType.IPV4, "999.1.1.1"))
        assertNull(TargetValidator.normalize(TargetType.IPV4, "10.0.0"))
    }

    @Test fun cidrValidation() {
        assertEquals("192.168.0.0/24", TargetValidator.normalize(TargetType.CIDR, "192.168.0.0/24"))
        assertNull(TargetValidator.normalize(TargetType.CIDR, "192.168.0.0/33"))
        assertNull(TargetValidator.normalize(TargetType.CIDR, "192.168.0.0"))
    }

    @Test fun bleMacNormalizesUpper() {
        assertEquals("AA:BB:CC:DD:EE:FF", TargetValidator.normalize(TargetType.BLE_MAC, "aa:bb:cc:dd:ee:ff"))
        assertNull(TargetValidator.normalize(TargetType.BLE_MAC, "aa:bb:cc"))
    }

    @Test fun nfcUidStripsSpacesUpper() {
        assertEquals("04A22E", TargetValidator.normalize(TargetType.NFC_UID, "04 a2 2e"))
        assertNull(TargetValidator.normalize(TargetType.NFC_UID, "zz"))
    }

    @Test fun urlGetsScheme() {
        assertEquals("http://example.com", TargetValidator.normalize(TargetType.URL, "example.com"))
        assertEquals("https://x.io/p", TargetValidator.normalize(TargetType.URL, "https://x.io/p"))
        assertNull(TargetValidator.normalize(TargetType.URL, ""))
    }

    @Test fun emptyIsInvalidAcrossTypes() {
        assertNull(TargetValidator.normalize(TargetType.HOST, "   "))
        assertTrue(TargetValidator.normalize(TargetType.HOST, "box.local") == "box.local")
    }
}
