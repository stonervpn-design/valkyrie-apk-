package com.valkyrie.companion

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
 * QR payload builder — produces the data string a QR encodes (Wi-Fi join, URL, etc.). Copy it into
 * any QR generator, or serve it. On-device matrix rendering is omitted to keep the build dep-free.
 */
@Composable
fun QrScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    var kind by remember { mutableStateOf(QrPayload.Kind.WIFI) }
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }

    val payload = when (kind) {
        QrPayload.Kind.WIFI -> QrPayload.wifi(a, b)
        QrPayload.Kind.URL -> QrPayload.url(a)
        QrPayload.Kind.MAILTO -> QrPayload.mailto(a, b)
        QrPayload.Kind.TEL -> QrPayload.tel(a)
        QrPayload.Kind.SMS -> QrPayload.sms(a, b)
        QrPayload.Kind.TEXT -> a
    }
    val (labelA, labelB) = when (kind) {
        QrPayload.Kind.WIFI -> "SSID" to "Password"
        QrPayload.Kind.URL -> "URL" to null
        QrPayload.Kind.MAILTO -> "Address" to "Subject"
        QrPayload.Kind.TEL -> "Number" to null
        QrPayload.Kind.SMS -> "Number" to "Message"
        QrPayload.Kind.TEXT -> "Text" to null
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("QR Payloads", "data string builder", onClose)

        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    QrPayload.Kind.entries.forEach { k -> Chip(k.name, k == kind) { kind = k; a = ""; b = "" } }
                }
                OutlinedTextField(a, { a = it }, Modifier.fillMaxWidth(), label = { Text(labelA, fontSize = 11.sp) }, singleLine = kind != QrPayload.Kind.TEXT)
                if (labelB != null) OutlinedTextField(b, { b = it }, Modifier.fillMaxWidth(), label = { Text(labelB, fontSize = 11.sp) }, singleLine = true)
            }
        }

        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("QR DATA", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp)
                Text(payload, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 12.sp)
                SecButton("Copy", Modifier.fillMaxWidth(), accent = true) { copyQr(ctx, payload) }
                Text("Paste into any QR generator to render the code.", color = Valkyrie.faint, fontSize = 10.sp)
            }
        }
    }
}

private fun copyQr(ctx: Context, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("qr", text))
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
