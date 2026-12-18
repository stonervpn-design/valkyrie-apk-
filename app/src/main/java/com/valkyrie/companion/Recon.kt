package com.valkyrie.companion

/**
 * Target recon helpers. The socket work runs on an IO thread in [ReconScreen]; the pure pieces
 * (default port set, summary formatting) live here and are unit-tested.
 */
object Recon {
    val defaultPorts = listOf(21, 22, 23, 53, 80, 110, 139, 143, 443, 445, 3306, 3389, 8080, 8443)
    val httpPorts = setOf(80, 8080, 443, 8443, 8000)

    fun summaryLine(host: String, open: List<Int>): String =
        if (open.isEmpty()) "$host — no common ports open"
        else "$host — ${open.size} open: " + open.joinToString(" ") { "$it/${LanScan.serviceName(it)}" }
}
