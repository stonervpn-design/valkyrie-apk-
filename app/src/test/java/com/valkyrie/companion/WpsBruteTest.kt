package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WpsBruteTest {
    @Test fun knownDefaultsAreValid() {
        WpsBrute.KNOWN_DEFAULTS.forEach { pin ->
            assertTrue("$pin should be checksum-valid", Pixiewps.pinValid(pin))
        }
    }

    @Test fun totalAttemptsIs11k() {
        assertEquals(11_000, WpsBrute.TOTAL_ATTEMPTS)
    }

    @Test fun reaverCmdContainsBssidAndChannel() {
        val t = WpsBrute.Target("AA:BB:CC:DD:EE:FF", "TestNet", 6, -55)
        val cmd = WpsBrute.reaverCmd(t, "12345670")
        assertTrue(cmd.contains("-b AA:BB:CC:DD:EE:FF"))
        assertTrue(cmd.contains("-c 6"))
        assertTrue(cmd.contains("-p 12345670"))
        assertTrue(cmd.contains("-vv"))
    }

    @Test fun reaverCmdNoPinOmitsFlag() {
        val t = WpsBrute.Target("AA:BB:CC:DD:EE:FF", "TestNet", 6, -55)
        val cmd = WpsBrute.reaverCmd(t)
        assertTrue(!cmd.contains("-p "))
    }

    @Test fun bullyCmd() {
        val t = WpsBrute.Target("11:22:33:44:55:66", "X", 11, -70)
        val cmd = WpsBrute.bullyCmd(t)
        assertTrue(cmd.contains("-b 11:22:33:44:55:66"))
        assertTrue(cmd.contains("-c 11"))
    }

    @Test fun parseProgressLine() {
        val p = WpsBrute.parseProgress("[+] Trying pin 12345670 (attempt 42/11000, 0.38%)")
        assertNotNull(p)
        assertEquals("12345670", p!!.pin)
        assertEquals(42, p.attempt)
        assertEquals(11000, p.total)
        assertTrue(p.percent > 0.3f)
    }

    @Test fun parseProgressReturnsNullOnJunk() {
        assertNull(WpsBrute.parseProgress("[*] Waiting for beacon"))
    }

    @Test fun parseSuccessPin() {
        val r = WpsBrute.parseSuccess("[+] WPS PIN: '46264848'")
        assertNotNull(r)
        assertEquals("46264848", r!!.first)
    }

    @Test fun parseSuccessPsk() {
        val r = WpsBrute.parseSuccess("[+] WPA PSK: 'MyPassword123'")
        assertNotNull(r)
        assertEquals("MyPassword123", r!!.second)
    }

    @Test fun parseLockDetection() {
        val s = WpsBrute.parseLock("[!] WPS locked, waiting 60s before retrying")
        assertEquals(60, s)
    }

    @Test fun parseLockNull() {
        assertNull(WpsBrute.parseLock("[+] Sending EAPOL"))
    }

    @Test fun estimateTime() {
        val e = WpsBrute.estimateTime(1000, 3f)
        assertTrue(e.contains("50m") || e.contains("49m"))
    }

    @Test fun monitorCmds() {
        val cmds = WpsBrute.monitorCmds()
        assertEquals(2, cmds.size)
        assertTrue(cmds[0].contains("check kill"))
        assertTrue(cmds[1].contains("start"))
    }

    @Test fun sessionCreation() {
        val t = WpsBrute.Target("AA:BB:CC:DD:EE:FF", "Net", 1, -50)
        val s = WpsBrute.createSession(t)
        assertEquals(0, s.tried)
        assertNull(s.found)
        assertEquals(11000, s.remaining)
        assertEquals("12345670", s.currentPin)
    }
}
