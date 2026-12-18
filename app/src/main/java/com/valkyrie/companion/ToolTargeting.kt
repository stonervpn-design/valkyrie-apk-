package com.valkyrie.companion

/**
 * Command Deck adapter: which existing tools apply to a given [TargetType]. This is the entire
 * "clickable buttons filtered by target" rule — pure and unit-tested. Adding a tool to the Deck is
 * one line here; no screen is rewritten. Every id must exist in [tools] (guarded by a unit test).
 */
object ToolTargeting {
    val map: Map<String, Set<TargetType>> = buildMap {
        fun add(id: String, vararg t: TargetType) {
            put(id, (get(id) ?: emptySet()) + t.toSet())
        }
        // Network / web
        add("lanscan", TargetType.CIDR, TargetType.IPV4)
        add("subnet", TargetType.CIDR, TargetType.IPV4)
        add("nettools", TargetType.IPV4, TargetType.HOST)
        add("services", TargetType.CIDR, TargetType.IPV4, TargetType.HOST)
        add("http", TargetType.URL, TargetType.HOST, TargetType.IPV4)
        add("netguard", TargetType.CIDR)
        // Wi-Fi
        add("wifiaudit", TargetType.WIFI)
        add("valkyriewps", TargetType.WIFI)
        add("wpsbrute", TargetType.WIFI)
        add("pixiewps", TargetType.WIFI)
        add("wificrack", TargetType.WIFI)
        add("handmgr", TargetType.WIFI)
        add("marauder", TargetType.WIFI)
        add("eviltwin", TargetType.WIFI)
        add("wifianalyze", TargetType.WIFI)
        // BLE
        add("bleexplore", TargetType.BLE_MAC)
        add("bletrack", TargetType.BLE_MAC)
        add("blespam", TargetType.BLE_MAC)
        add("bleadv", TargetType.BLE_MAC)
        add("beacon", TargetType.BLE_MAC)
        // NFC
        add("tagid", TargetType.NFC_UID)
        add("mifare", TargetType.NFC_UID)
        add("emv", TargetType.NFC_UID)
        add("desfire", TargetType.NFC_UID)
        add("felica", TargetType.NFC_UID)
        add("epassport", TargetType.NFC_UID)
        add("ntagtools", TargetType.NFC_UID)
        add("nfcwrite", TargetType.NFC_UID)
        add("ntagclone", TargetType.NFC_UID)
        add("chameleon", TargetType.NFC_UID)
        // Sub-GHz
        add("subghzviewer", TargetType.SUBGHZ)
        add("siggen", TargetType.SUBGHZ)
        add("freq", TargetType.SUBGHZ)
        add("band", TargetType.SUBGHZ)
        // Car & fobs
        add("carclone", TargetType.CAR)
        add("pandora", TargetType.CAR)
        add("renault", TargetType.CAR)
        add("keeloq", TargetType.CAR)
        add("hitag2", TargetType.CAR)
        add("cipherlab", TargetType.CAR)
    }

    /** Pure, testable: the registry entries whose mapping includes [type], in registry order. */
    fun toolsFor(type: TargetType, m: Map<String, Set<TargetType>>, registry: List<Tool>): List<Tool> =
        registry.filter { m[it.id]?.contains(type) == true }

    fun toolsForTarget(type: TargetType): List<Tool> = toolsFor(type, map, tools)
}
