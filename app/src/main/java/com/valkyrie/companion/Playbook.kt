package com.valkyrie.companion

/**
 * A playbook is a named, ordered chain of existing tools for a target type — the Phase-2 seam the
 * Command Deck exposed. Pure/testable; steps are tool ids and must apply to the playbook's type.
 */
data class Playbook(
    val id: String,
    val name: String,
    val desc: String,
    val forTypes: Set<TargetType>,
    val steps: List<String>,
)

object Playbooks {
    val all: List<Playbook> = listOf(
        Playbook("wifi-audit", "Wi-Fi full audit", "scan → WPS → brute → crack",
            setOf(TargetType.WIFI), listOf("wifiaudit", "valkyriewps", "wpsbrute", "wificrack")),
        Playbook("lan-sweep", "LAN sweep", "hosts → services",
            setOf(TargetType.CIDR), listOf("lanscan", "services")),
        Playbook("host-probe", "Host probe", "ports → services → HTTP",
            setOf(TargetType.IPV4, TargetType.HOST), listOf("nettools", "services", "http")),
        Playbook("nfc-triage", "NFC triage", "identify → Mifare → DESFire",
            setOf(TargetType.NFC_UID), listOf("tagid", "mifare", "desfire")),
        Playbook("ble-recon", "BLE recon", "GATT explore → track",
            setOf(TargetType.BLE_MAC), listOf("bleexplore", "bletrack")),
        Playbook("subghz-cap", "Sub-GHz capture", "freq → view → replay",
            setOf(TargetType.SUBGHZ), listOf("freq", "subghzviewer", "siggen")),
        Playbook("car-fob", "Car fob", "clone → KeeLoq → Renault",
            setOf(TargetType.CAR), listOf("carclone", "keeloq", "renault")),
    )

    /** Pure/testable filter. */
    fun forType(type: TargetType, list: List<Playbook>): List<Playbook> =
        list.filter { type in it.forTypes }

    fun forTarget(type: TargetType): List<Playbook> = forType(type, all)
}
