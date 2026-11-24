package com.valkyrie.companion

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Eyebrow
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.Pill

/**
 * Red-team Handshake Manager. Aggregates WPA handshakes (paste hc22000, or import a .hc22000 file),
 * parses + de-dupes them via [HandshakeInbox], and sends a chosen one to the Handshake Crack screen
 * (via [CrackInbox]). Export the collected set back out as hc22000. Authorised testing only.
 */
@Composable
fun HandshakeMgrScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val entries = remember { mutableStateListOf<HandshakeInbox.Entry>() }
    var paste by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }

    fun addLines(text: String) {
        val folded = HandshakeInbox.fold(entries.map { it.raw } + text.split("\n"))
        entries.clear(); entries.addAll(folded)
        status = "${entries.size} handshake(s) loaded."
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val text = runCatching { ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
            if (text != null) addLines(text) else status = "Couldn't read that file."
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Handshake Manager", "WPA CAPTURES", onClose) {
            if (entries.isNotEmpty()) Pill("${entries.size}", Valkyrie.live, Valkyrie.liveDim)
        }

        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Aggregate WPA handshakes, then send one to Handshake Crack. Paste hc22000 lines or import a file; auto-harvested captures from the Marauder also feed the cracker.",
                    color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.sp)
                OutlinedTextField(
                    value = paste, onValueChange = { paste = it },
                    placeholder = { Text("paste WPA*01/02 hc22000 lines", fontSize = 10.sp) },
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = TextStyle(fontFamily = ValkyrieMono, fontSize = 10.sp),
                    maxLines = 4,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecButton("Add pasted", Modifier.weight(1f), accent = true, enabled = paste.isNotBlank()) { addLines(paste); paste = "" }
                    SecButton("Import .hc22000", Modifier.weight(1f)) { runCatching { picker.launch("*/*") } }
                }
                Text("Sent to cracker this session: ${CrackInbox.count}", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.5.sp)
                if (entries.isNotEmpty()) {
                    SecButton("Export all (.hc22000)", Modifier.fillMaxWidth()) {
                        Sharing.share(ctx, "handshakes.hc22000", entries.joinToString("\n") { it.raw }, "text/plain")
                    }
                }
                status?.let { Text(it, color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.sp) }
            }
        }

        entries.forEach { e ->
            val col = if (e.type == HandshakeInbox.Type.PMKID) Valkyrie.violet else Valkyrie.live
            ValkyrieCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(e.type.name, color = col, fontFamily = ValkyrieMono, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                            Spacer(Modifier.width(8.dp))
                            Text(e.essid.ifBlank { "<hidden>" }, color = Valkyrie.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                        Text("${e.apMac}  ·  ${e.staMac}", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 9.5.sp)
                    }
                    SecButton("→ Crack", accent = true) {
                        CrackInbox.offer(e.raw)
                        status = "Sent “${e.essid.ifBlank { e.apMac }}” to Handshake Crack — open that tool to crack it."
                    }
                }
            }
        }
    }
}
