package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit tests for the pure WiFi security auditor (no Android deps). */
class WifiAuditTest {
    private fun row(caps: String, ssid: String = "Net", bssid: String = "AA:BB:CC:DD:EE:FF") =
        WifiAudit.ScanRow(ssid, bssid, caps, 2412, -50)

    @Test fun openNetworkIsFlaggedOpen() {
        assertEquals(WifiAudit.Risk.OPEN, WifiAudit.classify(row("[ESS]")).risk)
    }

    @Test fun wepIsFlaggedWep() {
        assertEquals(WifiAudit.Risk.WEP, WifiAudit.classify(row("[WEP][ESS]")).risk)
    }

    @Test fun wpsOnSecuredNetworkIsFlaggedWps() {
        assertEquals(WifiAudit.Risk.WPS, WifiAudit.classify(row("[WPA2-PSK-CCMP][WPS][ESS]")).risk)
    }

    @Test fun wpaTkipOnlyIsFlaggedTkip() {
        assertEquals(WifiAudit.Risk.WPA_TKIP, WifiAudit.classify(row("[WPA-PSK-TKIP][ESS]")).risk)
    }

    @Test fun wpa2IsOk() {
        assertEquals(WifiAudit.Risk.OK, WifiAudit.classify(row("[WPA2-PSK-CCMP][ESS]")).risk)
    }

    @Test fun wpa3SaeIsOk() {
        assertEquals(WifiAudit.Risk.OK, WifiAudit.classify(row("[RSN-SAE-CCMP][ESS]")).risk)
    }

    @Test fun auditSortsWorstFirstAndExcludesOkByDefault() {
        val findings = WifiAudit.audit(
            listOf(
                row("[WPA2-PSK-CCMP][ESS]", ssid = "Fine", bssid = "11:11:11:11:11:11"),   // OK
                row("[WEP][ESS]", ssid = "OldRouter", bssid = "22:22:22:22:22:22"),          // WEP (crit)
                row("[WPA2-PSK-CCMP][WPS][ESS]", ssid = "HasWps", bssid = "33:33:33:33:33:33"), // WPS (warn)
            ),
        )
        assertEquals(2, findings.size) // OK excluded
        assertEquals(WifiAudit.Risk.WEP, findings[0].risk) // worst first
        assertEquals(WifiAudit.Risk.WPS, findings[1].risk)
    }

    @Test fun severeCountsCritAndWarn() {
        val findings = WifiAudit.audit(listOf(row("[ESS]"), row("[WPA2-PSK-CCMP][WPS][ESS]", bssid = "22:22:22:22:22:22")))
        assertEquals(1, findings.count { WifiAudit.isCritical(it.risk) })
        assertTrue(findings.any { !WifiAudit.isCritical(it.risk) })
    }
}
