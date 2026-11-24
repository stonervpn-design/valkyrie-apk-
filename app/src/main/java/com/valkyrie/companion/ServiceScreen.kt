package com.valkyrie.companion

import android.content.Context
import android.net.wifi.WifiManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Eyebrow
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.Pill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.SocketAddress

/**
 * Recon Service Discovery. Enumerates LAN services without a port sweep: SSDP (UPnP/DLNA — Chromecast,
 * smart TVs, IoT) and mDNS/DNS-SD (Bonjour — printers, AirPlay, Spotify Connect). Parsing is
 * [ServiceDiscovery] (unit-tested); this does the multicast socket I/O. mDNS on Android can be flaky,
 * so SSDP usually finds the most.
 */
@Composable
fun ServiceScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Scan to discover UPnP/DLNA (SSDP) + Bonjour (mDNS) services on your WiFi.") }
    val ssdp = remember { mutableStateListOf<ServiceDiscovery.SsdpDevice>() }
    val mdns = remember { mutableStateListOf<String>() }

    fun scan() {
        if (busy) return
        ssdp.clear(); mdns.clear(); busy = true; status = "Scanning…"
        scope.launch {
            val wifiMgr = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val lock = runCatching { wifiMgr?.createMulticastLock("valkyrie-svc")?.apply { setReferenceCounted(false); acquire() } }.getOrNull()
            try {
                withContext(Dispatchers.IO) {
                    // --- SSDP ---
                    runCatching {
                        DatagramSocket().use { s ->
                            s.soTimeout = 500
                            val data = ServiceDiscovery.SSDP_MSEARCH.toByteArray()
                            val addr = InetAddress.getByName("239.255.255.250")
                            repeat(2) { runCatching { s.send(DatagramPacket(data, data.size, addr, 1900)) } }
                            val buf = ByteArray(2048)
                            val deadline = System.currentTimeMillis() + 3500
                            while (System.currentTimeMillis() < deadline) {
                                val pkt = DatagramPacket(buf, buf.size)
                                try { s.receive(pkt) } catch (e: Exception) { continue }
                                val txt = String(buf, 0, pkt.length, Charsets.ISO_8859_1)
                                ServiceDiscovery.parseSsdp(txt)?.let { d ->
                                    scope.launch { if (ssdp.none { it.location == d.location }) ssdp.add(d) }
                                }
                            }
                        }
                    }
                    // --- mDNS / DNS-SD ---
                    runCatching {
                        val ms = MulticastSocket(null as SocketAddress?)
                        ms.reuseAddress = true
                        ms.bind(InetSocketAddress(5353))
                        val grp = InetAddress.getByName("224.0.0.251")
                        runCatching { ms.joinGroup(grp) }
                        try {
                            ServiceDiscovery.MDNS_SERVICES.forEach { svc ->
                                val q = ServiceDiscovery.buildMdnsQuery(svc, 12)
                                runCatching { ms.send(DatagramPacket(q, q.size, grp, 5353)) }
                            }
                            ms.soTimeout = 400
                            val buf = ByteArray(4096)
                            val deadline = System.currentTimeMillis() + 3500
                            while (System.currentTimeMillis() < deadline) {
                                val pkt = DatagramPacket(buf, buf.size)
                                try { ms.receive(pkt) } catch (e: Exception) { continue }
                                ServiceDiscovery.parseDns(buf.copyOf(pkt.length)).forEach { r ->
                                    val line = when (r.type) {
                                        12 -> r.data.takeIf { it.isNotBlank() && !it.startsWith("_") } // PTR instance
                                        33 -> "${r.name.substringBefore('.')} → ${r.data}" // SRV
                                        1 -> "${r.name} = ${r.data}" // A
                                        else -> null
                                    }
                                    if (!line.isNullOrBlank()) scope.launch { if (!mdns.contains(line)) mdns.add(line) }
                                }
                            }
                        } finally { runCatching { ms.leaveGroup(grp) }; runCatching { ms.close() } }
                    }
                }
                status = "Found ${ssdp.size} UPnP device(s) + ${mdns.size} mDNS record(s)."
            } finally {
                runCatching { lock?.release() }
                busy = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Service Discovery", "mDNS + SSDP", onClose) {
            if (busy) Pill("scanning", Valkyrie.amber, Valkyrie.amberDim, dot = true)
        }

        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Finds services other devices advertise — Chromecast / smart TVs / IoT (SSDP) and printers / AirPlay / Spotify (Bonjour) — without scanning ports.",
                    color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.sp)
                SecButton(if (busy) "Scanning…" else "⚡ Scan network", Modifier.fillMaxWidth(), accent = !busy, enabled = !busy) { scan() }
                Text(status, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.5.sp, lineHeight = 14.sp)
            }
        }

        if (ssdp.isNotEmpty()) {
            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Eyebrow("UPNP / DLNA (SSDP)")
                    ssdp.forEach { d ->
                        Column {
                            Text(d.server.ifBlank { "device" }, color = Valkyrie.fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(d.location, color = Valkyrie.live, fontFamily = ValkyrieMono, fontSize = 9.5.sp, maxLines = 1)
                            if (d.st.isNotBlank()) Text(d.st, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 9.sp, maxLines = 1)
                        }
                    }
                }
            }
        }

        if (mdns.isNotEmpty()) {
            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Eyebrow("BONJOUR (mDNS)")
                    mdns.forEach { Text(it, color = Valkyrie.violet, fontFamily = ValkyrieMono, fontSize = 10.sp, maxLines = 1) }
                }
            }
        }
    }
}
