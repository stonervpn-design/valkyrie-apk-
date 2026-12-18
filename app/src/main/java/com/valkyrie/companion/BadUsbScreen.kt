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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
 * BadUSB — a DuckyScript editor with live lint and a sample library. Copy/save the payload; run it
 * from an attached HID device (ESP32 OTG / NetHunter). Authoring tool, not an auto-injector.
 */
@Composable
fun BadUsbScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val loot = remember { LootStore(ctx) }
    var script by remember { mutableStateOf(DuckyScript.samples.values.first()) }
    val issues = remember(script) { DuckyScript.lint(script) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("BadUSB", if (issues.isEmpty()) "lint: clean" else "lint: ${issues.size} issue(s)", onClose)

        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("SAMPLES", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DuckyScript.samples.forEach { (name, body) -> Chip(name) { script = body } }
                }
            }
        }

        OutlinedTextField(
            script, { script = it }, Modifier.fillMaxWidth().heightIn(min = 180.dp),
            label = { Text("DuckyScript", fontSize = 11.sp) },
        )

        if (issues.isNotEmpty()) {
            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    issues.forEach { Text("line ${it.line}: ${it.message}", color = Valkyrie.crit, fontFamily = ValkyrieMono, fontSize = 11.sp) }
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecButton("Copy", Modifier.fillMaxWidth(0.5f), accent = true) { copyClip(ctx, script) }
            SecButton("Save to vault", Modifier.fillMaxWidth()) {
                loot.add(Loot(loot.newId(), System.currentTimeMillis(), TargetStore(ctx).active?.id, LootKind.FILE, "ducky.txt", script))
            }
        }
        Text(
            "Execution needs an attached HID device (ESP32 OTG or NetHunter). This authors, lints and exports the payload.",
            color = Valkyrie.faint, fontSize = 10.5.sp,
        )
    }
}

private fun copyClip(ctx: Context, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("ducky", text))
}

@Composable
private fun Chip(text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(9.dp)
    Text(
        text, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(shape).background(Valkyrie.surface2).border(1.dp, Valkyrie.line, shape)
            .clickable { onClick() }.padding(horizontal = 10.dp, vertical = 6.dp),
    )
}
