package com.valkyrie.companion

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono

/**
 * MITM proxy — a forward HTTP proxy for authorised traffic inspection. Set the target device's proxy
 * to this phone's LAN IP + port. HTTP is logged in full; HTTPS is tunnelled (host only, no TLS break).
 */
@Composable
fun MitmScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val proxy = remember { HttpProxy() }
    val myIp = remember { localIpv4(ctx)?.first ?: "?" }
    var port by remember { mutableStateOf("8081") }
    var running by remember { mutableStateOf(false) }
    val log = remember { mutableStateListOf<String>() }
    val main = remember { Handler(Looper.getMainLooper()) }

    DisposableEffect(Unit) { onDispose { proxy.stop() } }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("MITM Proxy", if (running) "listening" else "stopped", onClose)

        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(port, { port = it.filter(Char::isDigit) }, Modifier.fillMaxWidth(), label = { Text("Listen port", fontSize = 11.sp) }, singleLine = true)
                if (running) {
                    Text("Set device proxy → $myIp:${port}", color = Valkyrie.live, fontFamily = ValkyrieMono, fontSize = 11.sp)
                    SecButton("Stop", Modifier.fillMaxWidth()) { proxy.stop(); running = false }
                } else {
                    SecButton("Start proxy", Modifier.fillMaxWidth(), accent = true, enabled = (port.toIntOrNull() ?: 0) in 1..65535) {
                        val p = port.toInt()
                        if (proxy.start(p) { line -> main.post { log.add(0, line); if (log.size > 200) log.removeAt(log.size - 1) } }) running = true
                    }
                }
                Text("HTTP logged in full; HTTPS tunnelled (host only — no TLS interception).", color = Valkyrie.faint, fontSize = 10.sp)
            }
        }

        if (log.isNotEmpty()) ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                log.forEach { Text(it, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 10.5.sp) }
            }
        }
    }
}
