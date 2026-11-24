package com.valkyrie.companion

import java.io.ByteArrayOutputStream

/**
 * Recon service discovery. Pure parsing + packet building — no Android deps, unit-tested. Two
 * protocols that enumerate what's on a LAN without a port sweep:
 *   - SSDP (UPnP/DLNA): M-SEARCH to 239.255.255.250:1900, parse the HTTP-like replies.
 *   - mDNS / DNS-SD (Bonjour): query service types at 224.0.0.251:5353, parse PTR/SRV/TXT/A records.
 *
 * The screen does the (Android) socket I/O; these parsers are the tested core. DNS name compression
 * is handled, so SRV targets and PTR instances resolve correctly.
 */
object ServiceDiscovery {
    // ---- SSDP ----
    const val SSDP_MSEARCH =
        "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: ssdp:all\r\n\r\n"

    data class SsdpDevice(val location: String, val server: String, val st: String, val usn: String)

    fun parseSsdp(text: String): SsdpDevice? {
        val h = HashMap<String, String>()
        for (line in text.split("\r\n", "\n")) {
            val i = line.indexOf(':')
            if (i > 0) h[line.substring(0, i).trim().uppercase()] = line.substring(i + 1).trim()
        }
        val loc = h["LOCATION"] ?: return null
        return SsdpDevice(loc, h["SERVER"] ?: "", h["ST"] ?: h["NT"] ?: "", h["USN"] ?: "")
    }

    // ---- mDNS / DNS-SD ----
    /** Common DNS-SD service types worth querying. */
    val MDNS_SERVICES = listOf(
        "_services._dns-sd._udp.local", "_http._tcp.local", "_googlecast._tcp.local", "_ipp._tcp.local",
        "_printer._tcp.local", "_airplay._tcp.local", "_raop._tcp.local", "_hap._tcp.local",
        "_spotify-connect._tcp.local", "_workstation._tcp.local", "_smb._tcp.local", "_ssh._tcp.local",
    )

    data class DnsRecord(val name: String, val type: Int, val data: String)

    private fun u16(b: ByteArray, p: Int) = ((b[p].toInt() and 0xff) shl 8) or (b[p + 1].toInt() and 0xff)

    /** Read a (possibly compressed) DNS name starting at [start]; returns the name and the offset
     *  immediately after the name in the sequential stream. */
    private fun readName(b: ByteArray, start: Int): Pair<String, Int> {
        val labels = ArrayList<String>()
        var p = start
        var jumped = false
        var after = start
        var guard = 0
        while (p < b.size && guard++ < 128) {
            val len = b[p].toInt() and 0xff
            if (len == 0) { if (!jumped) after = p + 1; break }
            if (len and 0xC0 == 0xC0) {
                if (p + 1 >= b.size) break
                val ptr = ((len and 0x3F) shl 8) or (b[p + 1].toInt() and 0xff)
                if (!jumped) after = p + 2
                p = ptr; jumped = true
                continue
            }
            if (p + 1 + len > b.size) break
            labels.add(String(b, p + 1, len, Charsets.UTF_8))
            p += 1 + len
        }
        return labels.joinToString(".") to after
    }

    private fun parseTxt(b: ByteArray, start: Int, len: Int): String {
        val out = ArrayList<String>()
        var p = start; val end = start + len
        while (p < end) {
            val l = b[p].toInt() and 0xff
            if (l == 0 || p + 1 + l > end) break
            out.add(String(b, p + 1, l, Charsets.UTF_8))
            p += 1 + l
        }
        return out.joinToString("; ")
    }

    /** Parse a DNS response into its answer/authority/additional records (readable data per type). */
    fun parseDns(b: ByteArray): List<DnsRecord> {
        if (b.size < 12) return emptyList()
        val qd = u16(b, 4); val an = u16(b, 6); val ns = u16(b, 8); val ar = u16(b, 10)
        var p = 12
        repeat(qd) { val (_, np) = readName(b, p); p = np + 4 }
        val out = ArrayList<DnsRecord>()
        repeat(an + ns + ar) {
            if (p + 1 > b.size) return out
            val (name, np) = readName(b, p); p = np
            if (p + 10 > b.size) return out
            val type = u16(b, p); val rdlen = u16(b, p + 8); val rdata = p + 10
            if (rdata + rdlen > b.size) return out
            val data = when (type) {
                12 -> readName(b, rdata).first // PTR
                33 -> "${readName(b, rdata + 6).first}:${u16(b, rdata + 4)}" // SRV target:port
                16 -> parseTxt(b, rdata, rdlen) // TXT
                1 -> if (rdlen == 4) "${b[rdata].toInt() and 0xff}.${b[rdata + 1].toInt() and 0xff}.${b[rdata + 2].toInt() and 0xff}.${b[rdata + 3].toInt() and 0xff}" else ""
                else -> ""
            }
            out.add(DnsRecord(name, type, data))
            p = rdata + rdlen
        }
        return out
    }

    /** Build an mDNS query packet for [name] / [qtype] (12 = PTR). */
    fun buildMdnsQuery(name: String, qtype: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0)) // id, flags, QD=1
        for (label in name.trim('.').split('.')) {
            val by = label.toByteArray(Charsets.US_ASCII)
            out.write(by.size); out.write(by)
        }
        out.write(0)
        out.write((qtype ushr 8) and 0xff); out.write(qtype and 0xff)
        out.write(0x00); out.write(0x01) // QCLASS IN
        return out.toByteArray()
    }
}
