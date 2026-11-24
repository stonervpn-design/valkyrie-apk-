package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit tests for the pure LAN new-device watch (no Android deps). */
class NetworkGuardTest {
    private fun d(ip: String, vararg ports: Int) = NetworkGuard.Device(ip, null, ports.toList())

    @Test fun everythingIsNewAgainstEmptyBaseline() {
        val n = NetworkGuard.newDevices(listOf(d("192.168.1.2"), d("192.168.1.3")), emptySet())
        assertEquals(2, n.size)
    }

    @Test fun onlyUnbaselinedDevicesAreNew() {
        val n = NetworkGuard.newDevices(
            listOf(d("192.168.1.2"), d("192.168.1.9")),
            setOf("192.168.1.2", "192.168.1.3"),
        )
        assertEquals(1, n.size)
        assertEquals("192.168.1.9", n[0].ip)
    }

    @Test fun missingIpsAreThoseInBaselineNotSeen() {
        val m = NetworkGuard.missingIps(setOf("192.168.1.2"), setOf("192.168.1.2", "192.168.1.3"))
        assertEquals(listOf("192.168.1.3"), m)
    }

    @Test fun baselineSerializeRoundTrips() {
        val ips = setOf("192.168.1.5", "192.168.1.2", "192.168.1.9")
        val round = NetworkGuard.deserialize(NetworkGuard.serialize(ips))
        assertEquals(ips, round)
    }

    @Test fun deserializeIgnoresBlankLines() {
        assertTrue(NetworkGuard.deserialize("\n  \n").isEmpty())
    }

    @Test fun newServiceOnKnownHostIsFlagged() {
        val baseline = NetworkGuard.portSignature(listOf(d("192.168.1.2", 80)))
        val changes = NetworkGuard.newServices(listOf(d("192.168.1.2", 80, 22)), baseline)
        assertEquals(1, changes.size)
        assertEquals(listOf(22), changes[0].newPorts)
    }

    @Test fun unknownHostIsNotAServiceChange() {
        val baseline = NetworkGuard.portSignature(listOf(d("192.168.1.2", 80)))
        assertTrue(NetworkGuard.newServices(listOf(d("192.168.1.9", 22)), baseline).isEmpty())
    }

    @Test fun noChangeWhenPortsUnchanged() {
        val baseline = NetworkGuard.portSignature(listOf(d("192.168.1.2", 80, 443)))
        assertTrue(NetworkGuard.newServices(listOf(d("192.168.1.2", 443, 80)), baseline).isEmpty())
    }

    @Test fun portSignatureSerializeRoundTrips() {
        val sig = NetworkGuard.portSignature(listOf(d("192.168.1.2", 80, 22), d("192.168.1.3", 443)))
        assertEquals(sig, NetworkGuard.deserializeSig(NetworkGuard.serializeSig(sig)))
    }
}
