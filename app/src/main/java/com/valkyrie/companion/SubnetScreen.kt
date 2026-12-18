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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono

/** IPv4 subnet / CIDR calculator — network, broadcast, host range, mask, count. Offline. */
@Composable
fun SubnetScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val seedCidr = remember {
        TargetStore(ctx).active?.let {
            when (it.type) {
                TargetType.CIDR -> it.value
                TargetType.IPV4 -> "${it.value}/24"
                else -> null
            }
        } ?: "192.168.1.10/24"
    }
    var cidr by remember { mutableStateOf(seedCidr) }
    var out by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }

    fun calc() {
        out = runCatching {
            val (ipStr, prefStr) = cidr.trim().split("/").let { it[0] to (it.getOrNull(1) ?: "24") }
            val pref = prefStr.toInt().coerceIn(0, 32)
            val ip = ipToInt(ipStr)
            val mask = if (pref == 0) 0 else (-1 shl (32 - pref))
            val net = ip and mask
            val bcast = net or mask.inv()
            val hosts = if (pref >= 31) (1L shl (32 - pref)) else (1L shl (32 - pref)) - 2
            val first = if (pref >= 31) net else net + 1
            val last = if (pref >= 31) bcast else bcast - 1
            listOf(
                "CIDR" to "${intToIp(net)}/$pref",
                "Netmask" to intToIp(mask),
                "Wildcard" to intToIp(mask.inv()),
                "Network" to intToIp(net),
                "Broadcast" to intToIp(bcast),
                "First host" to intToIp(first),
                "Last host" to intToIp(last),
                "Usable hosts" to "$hosts",
                "Your IP" to intToIp(ip),
                "Class" to ipClass(ip),
            )
        }.getOrElse { listOf("error" to (it.message ?: "bad input")) }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Subnet Calc", "IPv4 · CIDR", onClose)
        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(cidr, { cidr = it }, Modifier.fillMaxWidth(), label = { Text("IP/prefix (e.g. 10.0.0.5/22)", fontSize = 11.sp) }, singleLine = true)
                SecButton("Calculate", Modifier.fillMaxWidth(), accent = true) { calc() }
            }
        }
        if (out.isNotEmpty()) ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                out.forEach { (k, v) ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(k, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp, modifier = Modifier.fillMaxWidth(0.4f))
                        Text(v, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

private fun ipToInt(s: String): Int {
    val p = s.trim().split("."); require(p.size == 4)
    return (p[0].toInt() shl 24) or (p[1].toInt() shl 16) or (p[2].toInt() shl 8) or p[3].toInt()
}
private fun intToIp(v: Int): String = "${(v ushr 24) and 0xFF}.${(v ushr 16) and 0xFF}.${(v ushr 8) and 0xFF}.${v and 0xFF}"
private fun ipClass(v: Int): String = when ((v ushr 24) and 0xFF) {
    in 0..127 -> "A"; in 128..191 -> "B"; in 192..223 -> "C"; in 224..239 -> "D (multicast)"; else -> "E"
}
