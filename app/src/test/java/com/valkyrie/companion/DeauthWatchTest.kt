package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit tests for the pure deauth-flood detector (no Android deps). */
class DeauthWatchTest {
    @Test fun recognisesADeauthFrameLine() {
        assertTrue(DeauthWatch.isDeauthLine("Deauth: aa:bb:cc:dd:ee:ff -> 11:22:33:44:55:66 reason 7"))
        assertTrue(DeauthWatch.isDeauthLine("RSSI -40 CH 6 disassoc from 12:34:56:78:9a:bc"))
    }

    @Test fun ignoresCommandEchoAndChatterAndMaclessText() {
        assertFalse(DeauthWatch.isDeauthLine("› sniffdeauth"))
        assertFalse(DeauthWatch.isDeauthLine("Scanning started"))
        assertFalse(DeauthWatch.isDeauthLine("deauth attack help")) // keyword but no MAC
        assertFalse(DeauthWatch.isDeauthLine(""))
    }

    @Test fun parseExtractsSrcAndDst() {
        val f = DeauthWatch.parse("Deauth: aa:bb:cc:dd:ee:ff -> 11:22:33:44:55:66 reason 7")!!
        assertEquals("aa:bb:cc:dd:ee:ff", f.src)
        assertEquals("11:22:33:44:55:66", f.dst)
    }

    @Test fun parseReturnsNullForNonDeauth() {
        assertNull(DeauthWatch.parse("Scanning started"))
    }

    @Test fun summarizeCountsAndFlagsFlood() {
        val lines = listOf(
            "Deauth: aa:bb:cc:dd:ee:ff -> 11:22:33:44:55:66 reason 7",
            "Deauth: aa:bb:cc:dd:ee:ff -> 11:22:33:44:55:66 reason 7",
            "disassoc from aa:bb:cc:dd:ee:ff to 99:88:77:66:55:44",
            "› sniffdeauth",
            "Scanning...",
        )
        val s = DeauthWatch.summarize(lines, floodThreshold = 3)
        assertEquals(3, s.total)
        assertEquals(3, s.bySrc["aa:bb:cc:dd:ee:ff"])
        assertTrue(s.flood)
        assertFalse(DeauthWatch.summarize(lines, floodThreshold = 5).flood)
    }
}
