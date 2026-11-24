package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit tests for the pure evil-twin / rogue-AP detector (no Android deps). */
class EvilTwinTest {
    private fun ob(ssid: String, bssid: String, secure: Boolean = true, rssi: Int = -50, freq: Int = 2412) =
        EvilTwin.Observation(ssid, bssid, freq, rssi, secure)

    @Test fun noFindingsForCleanScan() {
        val f = EvilTwin.analyze(
            listOf(ob("Home", "AA:AA:AA:AA:AA:AA"), ob("Cafe", "BB:BB:BB:BB:BB:BB")),
            emptyMap(),
        )
        assertTrue(f.isEmpty())
    }

    @Test fun trustedSsidOnTrustedBssidIsClean() {
        val f = EvilTwin.analyze(
            listOf(ob("Home", "AA:AA:AA:AA:AA:AA")),
            mapOf("Home" to setOf("AA:AA:AA:AA:AA:AA")),
        )
        assertTrue(f.isEmpty())
    }

    @Test fun impostorWhenTrustedSsidOnUntrustedBssid() {
        val f = EvilTwin.analyze(
            listOf(ob("Home", "CC:CC:CC:CC:CC:CC")),
            mapOf("Home" to setOf("AA:AA:AA:AA:AA:AA")),
        )
        assertEquals(1, f.size)
        assertEquals(EvilTwin.Kind.IMPOSTOR, f[0].kind)
        assertEquals(EvilTwin.Severity.CRITICAL, f[0].severity)
        assertEquals(listOf("CC:CC:CC:CC:CC:CC"), f[0].bssids)
    }

    @Test fun bssidMatchIsCaseInsensitive() {
        val f = EvilTwin.analyze(
            listOf(ob("Home", "aa:aa:aa:aa:aa:aa")),
            mapOf("Home" to setOf("AA:AA:AA:AA:AA:AA")),
        )
        assertTrue(f.isEmpty())
    }

    @Test fun openCloneOfSecuredTrustedNetworkIsCritical() {
        val f = EvilTwin.analyze(
            listOf(
                ob("Home", "AA:AA:AA:AA:AA:AA", secure = true),
                ob("Home", "DD:DD:DD:DD:DD:DD", secure = false),
            ),
            mapOf("Home" to setOf("AA:AA:AA:AA:AA:AA")),
        )
        assertTrue(f.any { it.kind == EvilTwin.Kind.OPEN_CLONE && it.severity == EvilTwin.Severity.CRITICAL })
    }

    @Test fun twinForUntrustedSsidOnTwoBssidsIsWarn() {
        val f = EvilTwin.analyze(
            listOf(ob("Cafe", "11:11:11:11:11:11"), ob("Cafe", "22:22:22:22:22:22")),
            emptyMap(),
        )
        assertEquals(1, f.size)
        assertEquals(EvilTwin.Kind.TWIN, f[0].kind)
        assertEquals(EvilTwin.Severity.WARN, f[0].severity)
        assertEquals(2, f[0].bssids.size)
    }

    @Test fun duplicateBssidForSameSsidIsNotATwin() {
        // One physical AP reported twice (e.g. two bands folded in) is not a twin.
        val f = EvilTwin.analyze(
            listOf(ob("Cafe", "11:11:11:11:11:11", freq = 2412), ob("Cafe", "11:11:11:11:11:11", freq = 5180)),
            emptyMap(),
        )
        assertTrue(f.isEmpty())
    }

    @Test fun blankSsidIgnored() {
        val f = EvilTwin.analyze(
            listOf(ob("", "11:11:11:11:11:11"), ob("", "22:22:22:22:22:22")),
            emptyMap(),
        )
        assertTrue(f.isEmpty())
    }

    @Test fun criticalSortedBeforeWarn() {
        val f = EvilTwin.analyze(
            listOf(
                ob("Cafe", "11:11:11:11:11:11"), ob("Cafe", "22:22:22:22:22:22"), // twin -> warn
                ob("Home", "CC:CC:CC:CC:CC:CC"),                                   // impostor -> critical
            ),
            mapOf("Home" to setOf("AA:AA:AA:AA:AA:AA")),
        )
        assertEquals(EvilTwin.Severity.CRITICAL, f.first().severity)
        assertTrue(EvilTwin.hasCritical(f))
    }
}
