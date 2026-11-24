package com.valkyrie.companion

/**
 * Purple-team MITRE ATT&CK coverage map. Pure static data — no Android deps, unit-tested. Maps each
 * of the app's red capabilities to the ATT&CK technique it exercises, and groups the blue detectors
 * under a defensive tactic, so a user can see at a glance which stages of an attack the toolkit both
 * performs and catches.
 *
 * Technique IDs are MITRE ATT&CK Enterprise; "tactic" is the ATT&CK tactic (plus "Defensive (detect)"
 * for the blue side, which ATT&CK itself doesn't enumerate).
 */
object AttackMap {
    data class Technique(val id: String, val name: String, val tactic: String, val feature: String)

    val techniques: List<Technique> = listOf(
        // --- offence ---
        Technique("T1590", "Gather Victim Network Info", "Reconnaissance", "Wardrive"),
        Technique("T1040", "Network Sniffing", "Reconnaissance", "Probe Harvester"),
        Technique("T1040", "Network Sniffing", "Discovery", "LAN Scanner"),
        Technique("T1557", "Adversary-in-the-Middle", "Credential Access", "Evil Portal / Captive Portal"),
        Technique("T1557.004", "Evil Twin", "Credential Access", "SSID Attack (beacon/karma)"),
        Technique("T1056.003", "Web Portal Capture", "Collection", "Captive Portal Builder"),
        Technique("T1110.002", "Password Cracking", "Credential Access", "Handshake Crack"),
        Technique("T1498", "Network Denial of Service", "Impact", "Deauth"),
        Technique("T1476", "Deliver Malicious App via BLE", "Initial Access", "BLE Spam"),
        Technique("T1200", "Hardware Additions", "Initial Access", "Marauder / BFFB v2"),
        // --- defence (blue detectors) ---
        Technique("T1557.004", "Evil Twin — detect", "Defensive (detect)", "Evil-Twin Watch"),
        Technique("T1498", "Deauth flood — detect", "Defensive (detect)", "Deauth Watch"),
        Technique("T1200", "Rogue device — detect", "Defensive (detect)", "BLE Tracker Watch"),
        Technique("T1046", "New host / service — detect", "Defensive (detect)", "Network Guard"),
        Technique("T1595", "Weak-config audit", "Defensive (detect)", "WiFi Security Auditor"),
    )

    fun tactics(): List<String> = techniques.map { it.tactic }.distinct()

    fun byTactic(): Map<String, List<Technique>> = techniques.groupBy { it.tactic }
}
