package com.valkyrie.companion

/**
 * Parses the first line of a forward-proxy HTTP request. Pure/testable; the socket pumping lives in
 * [HttpProxy]. HTTPS (`CONNECT`) is tunnelled blind (host only); plain HTTP is logged in full.
 */
object MitmParser {
    data class Req(val method: String, val hostPort: String, val path: String, val isConnect: Boolean)

    fun parse(requestLine: String): Req? {
        val parts = requestLine.trim().split(Regex("\\s+"))
        if (parts.size < 2) return null
        val method = parts[0].uppercase()
        val target = parts[1]
        if (method == "CONNECT") {
            if (target.isBlank()) return null
            return Req("CONNECT", target, "", true)
        }
        // absolute-form: http://host[:port]/path
        if (target.startsWith("http://", true)) {
            val rest = target.substring("http://".length)
            val hostPort = rest.substringBefore('/')
            val path = "/" + rest.substringAfter('/', "")
            if (hostPort.isBlank()) return null
            val hp = if (hostPort.contains(':')) hostPort else "$hostPort:80"
            return Req(method, hp, path, false)
        }
        return null
    }

    /** host:port → Pair(host, port); port defaults to [default] when absent. */
    fun splitHostPort(hostPort: String, default: Int): Pair<String, Int> {
        val h = hostPort.substringBeforeLast(':')
        val p = hostPort.substringAfterLast(':', "").toIntOrNull() ?: default
        return (if (h.isBlank()) hostPort else h) to p
    }

    private val HOP_BY_HOP = setOf("connection", "proxy-connection", "keep-alive", "proxy-authenticate", "proxy-authorization", "te", "trailer", "transfer-encoding", "upgrade")

    /** Request body length from the header lines (0 when absent/invalid). */
    fun contentLength(headers: List<String>): Int =
        headers.firstOrNull { it.substringBefore(':').trim().equals("Content-Length", true) }
            ?.substringAfter(':')?.trim()?.toIntOrNull()?.coerceAtLeast(0) ?: 0

    /** Drop hop-by-hop headers before forwarding upstream. */
    fun stripHopByHop(headers: List<String>): List<String> =
        headers.filterNot { it.substringBefore(':').trim().lowercase() in HOP_BY_HOP }
}
