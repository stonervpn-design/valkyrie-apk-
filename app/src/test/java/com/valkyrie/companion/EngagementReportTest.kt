package com.valkyrie.companion

import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit tests for the pure engagement-report builder (no Android deps). */
class EngagementReportTest {
    private val wifi = listOf(
        WifiAudit.Finding("OpenNet", "aa:aa:aa:aa:aa:aa", WifiAudit.Risk.OPEN, "no encryption", -40),
        WifiAudit.Finding("Home", "bb:bb:bb:bb:bb:bb", WifiAudit.Risk.WPS, "WPS on", -50),
    )
    private val twins = listOf(
        EvilTwin.Finding(EvilTwin.Kind.IMPOSTOR, EvilTwin.Severity.CRITICAL, "Home", listOf("cc:cc:cc:cc:cc:cc"), "cloned"),
    )
    private val hosts = listOf(LanScan.Host("192.168.1.10", listOf(80, 443), "router.local"))

    private fun report() = EngagementReport.build("Test Assessment", 0L, 12, "192.168.1.0/24", wifi, twins, hosts)

    @Test fun hasTitleAndSections() {
        val r = report()
        assertTrue(r.contains("# Test Assessment"))
        assertTrue(r.contains("## Summary"))
        assertTrue(r.contains("WiFi Security"))
        assertTrue(r.contains("Rogue AP"))
        assertTrue(r.contains("LAN Hosts"))
    }

    @Test fun summaryCountsFindings() {
        val r = report()
        assertTrue(r.contains("1 critical")) // one OPEN wifi finding is critical
        assertTrue(r.contains("1 rogue-AP"))
        assertTrue(r.contains("1 LAN host"))
    }

    @Test fun includesFindingDetails() {
        val r = report()
        assertTrue(r.contains("OpenNet"))
        assertTrue(r.contains("aa:aa:aa:aa:aa:aa"))
        assertTrue(r.contains("192.168.1.10"))
        assertTrue(r.contains("cc:cc:cc:cc:cc:cc"))
    }

    @Test fun cleanAssessmentStillValid() {
        val r = EngagementReport.build("Clean", 0L, 5, null, emptyList(), emptyList(), emptyList())
        assertTrue(r.contains("# Clean"))
        assertTrue(r.contains("No weak networks") || r.contains("0 weak"))
    }
}
