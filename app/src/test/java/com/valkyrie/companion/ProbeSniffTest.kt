package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit tests for the pure probe-request (PNL leak) parser (no Android deps). */
class ProbeSniffTest {
    @Test fun parsesFromToSsidLine() {
        val p = ProbeSniff.parse("RSSI: -43 CH: 1 FROM: aa:bb:cc:dd:ee:ff TO: ff:ff:ff:ff:ff:ff SSID: HomeWiFi")!!
        assertEquals("aa:bb:cc:dd:ee:ff", p.clientMac)
        assertEquals("HomeWiFi", p.ssid)
    }

    @Test fun stripsQuotesAroundSsid() {
        val p = ProbeSniff.parse("FROM: aa:bb:cc:dd:ee:ff SSID: 'My Home 5G'")!!
        assertEquals("My Home 5G", p.ssid)
    }

    @Test fun broadcastIsNotTheClient() {
        // The TO is broadcast; the client must be the FROM address.
        val p = ProbeSniff.parse("FROM: 12:34:56:78:9a:bc TO: ff:ff:ff:ff:ff:ff SSID: Net")!!
        assertEquals("12:34:56:78:9a:bc", p.clientMac)
    }

    @Test fun wildcardProbeWithNoSsidIsIgnored() {
        assertNull(ProbeSniff.parse("RSSI: -50 CH: 6 FROM: 12:34:56:78:9a:bc TO: ff:ff:ff:ff:ff:ff SSID: "))
    }

    @Test fun nonProbeLineIgnored() {
        assertNull(ProbeSniff.parse("Sniffing probes started"))
        assertNull(ProbeSniff.parse(""))
    }

    @Test fun vendorDetectsRandomisedMac() {
        // 0x7A has the locally-administered bit (0x02) set -> a privacy/randomised MAC.
        assertEquals("randomised", ProbeSniff.vendor("7a:11:22:33:44:55"))
    }

    @Test fun vendorLooksUpUniversalOui() {
        // 0x3C is universally administered; 3C:15:C2 is Apple.
        assertEquals("Apple", ProbeSniff.vendor("3C:15:C2:00:11:22"))
    }

    @Test fun foldGroupsSsidsPerClientAndDedups() {
        val m = ProbeSniff.fold(
            listOf(
                "FROM: aa:bb:cc:dd:ee:ff SSID: HomeWiFi",
                "FROM: aa:bb:cc:dd:ee:ff SSID: Starbucks",
                "FROM: aa:bb:cc:dd:ee:ff SSID: HomeWiFi", // dup
                "FROM: 11:22:33:44:55:66 SSID: OfficeNet",
                "garbage line",
            ),
        )
        assertEquals(2, m.size)
        assertEquals(setOf("HomeWiFi", "Starbucks"), m["aa:bb:cc:dd:ee:ff"])
        assertEquals(setOf("OfficeNet"), m["11:22:33:44:55:66"])
    }

    @Test fun ssidListIsAttackReady() {
        // The PNL a client leaks is exactly the SSID list a Karma/beacon attack would answer.
        val m = ProbeSniff.fold(listOf("FROM: aa:bb:cc:dd:ee:ff SSID: HomeWiFi"))
        assertTrue(m.values.flatten().contains("HomeWiFi"))
    }
}
