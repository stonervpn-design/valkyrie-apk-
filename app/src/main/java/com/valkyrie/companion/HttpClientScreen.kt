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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Mini HTTP client — GET/POST any URL, see the status, headers and body. Good for poking IP cameras,
 *  IoT boxes and APIs on your LAN (pairs with the Network Toolkit's port scan). */
@Composable
fun HttpClientScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val activeTarget = remember { TargetStore(ctx).active }
    val findings = remember { FindingsStore(ctx) }
    val seedUrl = remember {
        activeTarget?.let {
            when (it.type) {
                TargetType.URL -> it.value
                TargetType.HOST, TargetType.IPV4 -> "http://${it.value}"
                else -> null
            }
        } ?: "http://"
    }
    var url by remember { mutableStateOf(seedUrl) }
    var method by remember { mutableStateOf("GET") }
    var header by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var headers by remember { mutableStateOf("") }
    var respBody by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun send() = scope.launch {
        if (!url.startsWith("http")) { status = "URL must start with http:// or https://"; return@launch }
        busy = true; status = "…"; headers = ""; respBody = ""
        withContext(Dispatchers.IO) {
            try {
                val c = (URL(url.trim()).openConnection() as HttpURLConnection)
                c.requestMethod = method; c.connectTimeout = 5000; c.readTimeout = 7000; c.instanceFollowRedirects = true
                if (header.contains(":")) c.setRequestProperty(header.substringBefore(":").trim(), header.substringAfter(":").trim())
                if (method == "POST") { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
                val code = c.responseCode
                status = "$code ${c.responseMessage ?: ""}"
                findings.add(
                    Finding(
                        findings.newId(), System.currentTimeMillis(), activeTarget?.id, "http",
                        if (code in 200..399) Severity.INFO else Severity.LOW,
                        "HTTP $code $method", url.trim(),
                    ),
                )
                headers = c.headerFields.entries.filter { it.key != null }.joinToString("\n") { "${it.key}: ${it.value.joinToString(", ")}" }
                val stream = if (code in 200..399) c.inputStream else c.errorStream
                respBody = stream?.bufferedReader()?.use { it.readText() }?.take(8000) ?: ""
                c.disconnect()
            } catch (e: Exception) { status = "error: ${e.message}" }
        }; busy = false
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("HTTP Client", "GET / POST · HEADERS · BODY", onClose) { if (busy) Pill("sending", Valkyrie.amber, Valkyrie.amberDim, dot = true) }
        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(url, { url = it.trim() }, Modifier.fillMaxWidth(), label = { Text("URL", fontSize = 11.sp) }, singleLine = true)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecButton("GET", Modifier.weight(1f), accent = method == "GET") { method = "GET" }
                    SecButton("POST", Modifier.weight(1f), accent = method == "POST") { method = "POST" }
                }
                OutlinedTextField(header, { header = it }, Modifier.fillMaxWidth(), label = { Text("header (Key: Value) — e.g. Authorization: Basic …", fontSize = 11.sp) }, singleLine = true)
                if (method == "POST") OutlinedTextField(body, { body = it }, Modifier.fillMaxWidth(), label = { Text("body", fontSize = 11.sp) })
                SecButton(if (busy) "Sending…" else "▶ Send", Modifier.fillMaxWidth(), accent = true, enabled = !busy) { send() }
            }
        }
        status?.let { ValkyrieCard(border = if (it.startsWith("2")) Valkyrie.live.copy(alpha = 0.5f) else Valkyrie.amber.copy(alpha = 0.5f)) {
            Text(it, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) } }
        if (headers.isNotBlank()) ValkyrieCard { Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Headers", color = Valkyrie.info, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text(headers, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 9.5.sp, lineHeight = 13.sp) } }
        if (respBody.isNotBlank()) ValkyrieCard { Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Body (${respBody.length} chars)", color = Valkyrie.info, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text(respBody, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 9.5.sp, lineHeight = 13.sp) } }
    }
}
