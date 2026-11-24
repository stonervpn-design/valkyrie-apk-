package com.valkyrie.companion

/**
 * Blue-team LAN new-device watch. Pure diff logic — no Android deps, unit-tested. The screen scans
 * the LAN with [LanScan], the user pins the current hosts as the trusted baseline, and this flags any
 * host that appears later but isn't on it (someone joined your network) plus baselined hosts that
 * have gone. Identity is the IPv4 address — stable enough on a home DHCP lease; a reassigned lease can
 * read as a new device, which the UI calls out.
 */
object NetworkGuard {
    data class Device(val ip: String, val name: String?, val ports: List<Int>)

    /** Current devices whose IP isn't in the trusted baseline. */
    fun newDevices(current: List<Device>, baseline: Set<String>): List<Device> =
        current.filter { it.ip !in baseline }

    /** Baseline IPs not present in the latest scan. */
    fun missingIps(currentIps: Set<String>, baseline: Set<String>): List<String> =
        baseline.filter { it !in currentIps }.sortedWith(compareBy({ LanScan.ipToInt(it) ?: 0 }, { it }))

    fun serialize(ips: Set<String>): String =
        ips.sortedWith(compareBy({ LanScan.ipToInt(it) ?: 0 }, { it })).joinToString("\n")

    fun deserialize(s: String): Set<String> =
        s.split("\n").map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    // ---- service/port-change detection (a known host opening a new port) ----

    data class ServiceChange(val ip: String, val newPorts: List<Int>)

    /** ip -> its set of open ports, for a baseline snapshot. */
    fun portSignature(devices: List<Device>): Map<String, Set<Int>> =
        devices.associate { it.ip to it.ports.toSet() }

    /** For hosts already in [baselineSig], ports they now expose that weren't in the baseline. */
    fun newServices(current: List<Device>, baselineSig: Map<String, Set<Int>>): List<ServiceChange> =
        current.mapNotNull { dev ->
            val known = baselineSig[dev.ip] ?: return@mapNotNull null // only track baselined hosts
            val added = dev.ports.filter { it !in known }
            if (added.isEmpty()) null else ServiceChange(dev.ip, added.sorted())
        }

    fun serializeSig(sig: Map<String, Set<Int>>): String =
        sig.entries.sortedWith(compareBy({ LanScan.ipToInt(it.key) ?: 0 }, { it.key }))
            .joinToString("\n") { (ip, ports) -> "$ip=${ports.sorted().joinToString(",")}" }

    fun deserializeSig(s: String): Map<String, Set<Int>> =
        s.split("\n").mapNotNull { ln ->
            val p = ln.split("=")
            if (p.size == 2 && p[0].isNotBlank()) p[0].trim() to p[1].split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
            else null
        }.toMap()
}
