package com.valkyrie.companion

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono

/**
 * Payload generator + LAN host. Build a reverse-shell / fetch-exec one-liner (LHOST pre-filled from
 * the active IPv4 target or the phone's own address) and, for served types, host it on the LAN.
 */
@Composable
fun PayloadScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val server = remember { PayloadServer() }
    val seedHost = remember {
        TargetStore(ctx).active?.takeIf { it.type == TargetType.IPV4 }?.value ?: (localIpv4(ctx)?.first ?: "")
    }

    var type by remember { mutableStateOf(PayloadType.BASH_TCP) }
    var lhost by remember { mutableStateOf(seedHost) }
    var lport by remember { mutableStateOf("4444") }
    var serving by remember { mutableStateOf(false) }
    var hits by remember { mutableIntStateOf(0) }
    val main = remember { Handler(Looper.getMainLooper()) }

    DisposableEffect(Unit) { onDispose { server.stop() } }

    val port = lport.toIntOrNull() ?: 0
    val payload = if (lhost.isNotBlank() && port in 1..65535) PayloadGen.generate(type, lhost, port) else "set LHOST + LPORT"

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Payloads", "reverse shell · fetch-exec", onClose)

        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PayloadType.entries.forEach { t -> Chip(t.label, t == type) { type = t } }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(lhost, { lhost = it.trim() }, Modifier.fillMaxWidth(0.6f), label = { Text("LHOST", fontSize = 11.sp) }, singleLine = true)
                    OutlinedTextField(lport, { lport = it.filter(Char::isDigit) }, Modifier.fillMaxWidth(), label = { Text("LPORT", fontSize = 11.sp) }, singleLine = true)
                }
            }
        }

        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("PAYLOAD", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp)
                Text(payload, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 11.sp)
                SecButton("Copy", Modifier.fillMaxWidth(), accent = true) { copyToClip(ctx, payload) }
            }
        }

        if (type.servePath != null) {
            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (serving) "Serving ${type.servePath} on :$port · $hits hit(s)" else "Host the staged reverse shell on this phone's LAN.",
                        color = if (serving) Valkyrie.live else Valkyrie.muted, fontSize = 11.sp,
                    )
                    if (!serving) {
                        SecButton("Serve on :$port", Modifier.fillMaxWidth(), accent = true, enabled = lhost.isNotBlank() && port in 1..65535) {
                            if (server.start(port, PayloadGen.servedBody(lhost, port)) { main.post { hits = server.hits } }) serving = true
                        }
                    } else {
                        SecButton("Stop serving", Modifier.fillMaxWidth()) { server.stop(); serving = false }
                    }
                }
            }
        }
    }
}

private fun copyToClip(ctx: Context, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("payload", text))
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(9.dp)
    Text(
        text, color = if (selected) Valkyrie.amberInk else Valkyrie.muted,
        fontFamily = ValkyrieMono, fontSize = 10.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        modifier = Modifier.clip(shape).background(if (selected) Valkyrie.amber else Valkyrie.surface2)
            .border(1.dp, Valkyrie.line, shape).clickable { onClick() }.padding(horizontal = 10.dp, vertical = 6.dp),
    )
}
