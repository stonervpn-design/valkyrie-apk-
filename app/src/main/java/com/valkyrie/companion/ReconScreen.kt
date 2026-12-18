package com.valkyrie.companion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Target recon — reverse DNS, a connect-scan of common ports with HTTP banner grabs, over the active
 * HOST/IPv4/URL target. Results persist as a Finding so they roll into the Deck findings report.
 */
@Composable
fun ReconScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val active = remember { TargetStore(ctx).active }
    val findings = remember { FindingsStore(ctx) }
    val seed = remember {
        active?.let {
            when (it.type) {
                TargetType.IPV4, TargetType.HOST -> it.value
                TargetType.URL -> it.value.substringAfter("://").substringBefore("/").substringBefore(":")
                else -> null
            }
        } ?: ""
    }

    var host by remember { mutableStateOf(seed) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(if (seed.isBlank()) "Enter a host or set an IPv4/host/URL target." else "Ready.") }
    val lines = remember { androidx.compose.runtime.mutableStateListOf<String>() }

    fun run() {
        val h = host.trim()
        if (h.isBlank() || busy) return
        busy = true; lines.clear(); status = "Reconning $h…"
        scope.launch {
            val open = mutableListOf<Int>()
            withContext(Dispatchers.IO) {
                runCatching {
                    val rdns = InetAddress.getByName(h).canonicalHostName
                    scope.launch { lines.add("rDNS: $rdns") }
                }
                for (p in Recon.defaultPorts) {
                    val ok = runCatching {
                        Socket().use { it.connect(InetSocketAddress(h, p), 450); true }
                    }.getOrDefault(false)
                    if (ok) {
                        open.add(p)
                        var extra = ""
                        if (p in Recon.httpPorts) extra = httpBanner(h, p)
                        scope.launch { lines.add("$p/${LanScan.serviceName(p)} open$extra") }
                    }
                }
            }
            status = Recon.summaryLine(h, open)
            findings.add(
                Finding(
                    findings.newId(), System.currentTimeMillis(), active?.id, "recon",
                    if (open.isEmpty()) Severity.INFO else Severity.LOW,
                    "Recon $h", status,
                ),
            )
            busy = false
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Target Recon", if (busy) "scanning" else "idle", onClose)
        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(host, { host = it.trim() }, Modifier.fillMaxWidth(), label = { Text("host / IP", fontSize = 11.sp) }, singleLine = true)
                SecButton(if (busy) "Reconning…" else "Recon", Modifier.fillMaxWidth(), accent = true, enabled = !busy) { run() }
            }
        }
        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(status, color = Valkyrie.info, fontFamily = ValkyrieMono, fontSize = 11.sp)
                lines.forEach { Text(it, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 11.sp) }
            }
        }
    }
}

private fun httpBanner(host: String, port: Int): String = runCatching {
    Socket().use { s ->
        s.connect(InetSocketAddress(host, port), 450)
        s.soTimeout = 600
        s.getOutputStream().write("HEAD / HTTP/1.0\r\nHost: $host\r\n\r\n".toByteArray())
        s.getInputStream().bufferedReader().useLines { seq ->
            val server = seq.firstOrNull { it.startsWith("Server:", true) }
            if (server != null) " · ${server.trim()}" else ""
        }
    }
}.getOrDefault("")
