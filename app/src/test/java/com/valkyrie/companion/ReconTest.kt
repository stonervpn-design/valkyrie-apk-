package com.valkyrie.companion

import org.junit.Assert.assertTrue
import org.junit.Test

class ReconTest {
    @Test fun summaryEmpty() {
        assertTrue(Recon.summaryLine("10.0.0.5", emptyList()).contains("no common ports"))
    }

    @Test fun summaryListsPortsAndServices() {
        val s = Recon.summaryLine("10.0.0.5", listOf(22, 80))
        assertTrue(s.contains("2 open"))
        assertTrue(s.contains("22/"))
        assertTrue(s.contains("80/"))
    }
}
