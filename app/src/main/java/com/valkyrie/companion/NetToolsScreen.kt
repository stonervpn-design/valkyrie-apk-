package com.valkyrie.companion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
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
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.Pill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

// host port -> service name (camera/IoT ports flagged for the counter-surveillance angle)
private val PORTS = listOf(
    21 to "FTP", 22 to "SSH", 23 to "Telnet", 25 to "SMTP", 53 to "DNS", 80 to "HTTP",
    110 to "POP3", 139 to "NetBIOS", 143 to "IMAP", 443 to "HTTPS", 445 to "SMB", 1883 to "MQTT",
    3389 to "RDP", 5000 to "UPnP", 8080 to "HTTP-alt", 8443 to "HTTPS-alt",
    554 to "RTSP (camera)", 8554 to "RTSP-alt (camera)", 37777 to "Dahua cam", 34567 to "DVR/cam", 8000 to "Hik cam",
)

@Composable
fun NetToolsScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val seedHost = remember {
        TargetStore(ctx).active?.takeIf { it.type == TargetType.IPV4 || it.type == TargetType.HOST }?.value ?: ""
    }
    var host by remember { mutableStateOf(seedHost) }
    var busy by remember { mutableStateOf(false) }
    val out = remember { mutableStateListOf<String>() }
    val scope = rememberCoroutineScope()

    fun log(s: String) { out.add(0, s); while (out.size > 80) out.removeAt(out.size - 1) }

    fun ping() = scope.launch {
        if (host.isBlank()) return@launch
        busy = true; log("› ping $host")
        withContext(Dispatchers.IO) {
            try {
                val a = InetAddress.getByName(host); val t0 = System.currentTimeMillis()
                val ok = a.isReachable(2000)
                log(if (ok) "  ${a.hostAddress} reachable (${System.currentTimeMillis() - t0} ms)" else "  no reply (host may block ICMP)")
            } catch (e: Exception) { log("  error: ${e.message}") }
        }; busy = false
    }

    fun dns() = scope.launch {
        if (host.isBlank()) return@launch
        busy = true; log("› dns $host")
        withContext(Dispatchers.IO) {
            try { InetAddress.getAllByName(host).forEach { log("  ${it.hostAddress}  (${it.canonicalHostName})") } }
            catch (e: Exception) { log("  error: ${e.message}") }
        }; busy = false
    }

    fun scan() = scope.launch {
        if (host.isBlank()) return@launch
        busy = true; log("› port scan $host"); var open = 0
        withContext(Dispatchers.IO) {
            val ip = try { InetAddress.getByName(host).hostAddress } catch (e: Exception) { log("  bad host"); return@withContext }
            for ((p, name) in PORTS) {
                try { Socket().use { it.connect(InetSocketAddress(ip, p), 350); log("  :$p OPEN · $name"); open++ } } catch (_: Exception) {}
            }
            log(if (open == 0) "  no common ports open" else "  $open open")
        }; busy = false
    }

    fun sweep() = scope.launch {
        if (host.isBlank()) { log("  enter a host/IP on this subnet first"); return@launch }
        busy = true; log("› /24 sweep")
        withContext(Dispatchers.IO) {
            val base = try { InetAddress.getByName(host).hostAddress!!.substringBeforeLast('.') } catch (e: Exception) { log("  bad host"); return@withContext }
            var live = 0
            coroutineScope {
                (1..254).map { i ->
                    async {
                        val ip = "$base.$i"
                        if (runCatching { InetAddress.getByName(ip).isReachable(600) }.getOrDefault(false)) { live++; "$ip up" } else null
                    }
                }.awaitAll().filterNotNull().sortedBy { it.substringAfterLast('.').substringBefore(' ').toIntOrNull() ?: 0 }.forEach { log("  $it") }
            }
            log(if (live == 0) "  no hosts replied to ICMP (many block it — try port scan)" else "  $live host(s) up on $base.0/24")
        }; busy = false
    }

    fun wol() = scope.launch {
        if (!host.matches(Regex("([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}"))) { log("  WoL needs a MAC like AA:BB:CC:DD:EE:FF in the host box"); return@launch }
        busy = true; log("› wake-on-LAN $host")
        withContext(Dispatchers.IO) {
            try {
                val mac = host.split(":", "-").map { it.toInt(16).toByte() }.toByteArray()
                val pkt = ByteArray(6) { 0xFF.toByte() } + ByteArray(16 * 6) { mac[it % 6] }
                DatagramSocket().use { s -> s.broadcast = true; s.send(DatagramPacket(pkt, pkt.size, InetAddress.getByName("255.255.255.255"), 9)) }
                log("  magic packet sent")
            } catch (e: Exception) { log("  error: ${e.message}") }
        }; busy = false
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Network Toolkit", "PING · DNS · PORTS · WoL", onClose) { if (busy) Pill("working", Valkyrie.amber, Valkyrie.amberDim, dot = true) }
        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(host, { host = it.trim() }, Modifier.fillMaxWidth(), label = { Text("host / IP (or MAC for WoL)", fontSize = 11.sp) }, singleLine = true)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecButton("Ping", Modifier.weight(1f), enabled = !busy) { ping() }
                    SecButton("DNS", Modifier.weight(1f), enabled = !busy) { dns() }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecButton("Port scan", Modifier.weight(1f), accent = true, enabled = !busy) { scan() }
                    SecButton("Sweep /24", Modifier.weight(1f), enabled = !busy) { sweep() }
                }
                SecButton("Wake-on-LAN (MAC in box)", Modifier.fillMaxWidth(), enabled = !busy) { wol() }
            }
        }
        if (out.isNotEmpty()) ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                out.forEach { Text(it, color = if (it.startsWith("›")) Valkyrie.amber else if (it.contains("OPEN") || it.contains("reachable")) Valkyrie.live else Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 10.5.sp, lineHeight = 14.sp) }
            }
        }
        ValkyrieCard { Text("Camera/DVR ports (RTSP 554, Dahua 37777, Hik 8000, 34567) are flagged — an open one on your LAN is a networked camera. Use on networks you own.", color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.sp) }
    }
}
