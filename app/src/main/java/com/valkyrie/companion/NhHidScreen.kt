package com.valkyrie.companion

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Eyebrow
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.Pill
import kotlinx.coroutines.launch

private const val SAMPLE = """REM demo — opens a terminal and echoes a line (edit me)
DELAY 500
GUI r
DELAY 300
STRING notepad
ENTER
DELAY 600
STRING Hello from Valkyrie NetHunter HID
"""

/**
 * NetHunter · BadUSB / HID. Edit a DuckyScript and inject it over the phone's USB keyboard gadget
 * ([NhHid]). Only works when the phone is in a NetHunter HID mode (so /dev/hidg0 exists) and is
 * plugged into the target. Behind the NetHunter capability gate.
 */
@Composable
fun NhHidScreen(onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var script by remember { mutableStateOf(SAMPLE) }
    var running by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }

    fun fire() {
        running = true; status = ""; progress = ""
        scope.launch {
            status = NhHid.run(script) { p -> progress = "line ${p.line}/${p.total}: ${p.text}" }
            running = false
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("BadUSB / HID", "DUCKYSCRIPT · /dev/hidg0", onClose) {
            Pill("NetHunter", Valkyrie.violet, Valkyrie.violetDim, dot = true)
        }

        ValkyrieCard(border = Valkyrie.violet.copy(alpha = 0.4f)) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Eyebrow("HOW IT WORKS")
                Text("Put the phone in NetHunter's HID / BadUSB USB mode, plug it into the target, then run. " +
                    "Keystrokes are injected as a real USB keyboard. Supports STRING, STRINGLN, DELAY, " +
                    "DEFAULTDELAY, ENTER/TAB/ESC/arrows/F-keys, GUI/CTRL/ALT/SHIFT combos, REPEAT, REM.",
                    color = Valkyrie.muted, fontSize = 10.5.sp, lineHeight = 14.5.sp)
            }
        }

        OutlinedTextField(
            value = script, onValueChange = { script = it },
            modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp),
            textStyle = TextStyle(fontFamily = ValkyrieMono, fontSize = 12.sp),
            label = { Text("DuckyScript", fontSize = 11.sp) },
        )

        SecButton(if (running) "injecting…" else "⚡ Run payload", Modifier.fillMaxWidth(),
            accent = true, enabled = !running) { confirm = true }

        if (progress.isNotEmpty()) ValkyrieCard {
            Text(progress, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 11.sp)
        }
        if (status.isNotEmpty()) ValkyrieCard(border = Valkyrie.live.copy(alpha = 0.4f)) {
            Text(status, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 11.sp, lineHeight = 15.sp)
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Inject keystrokes?", color = Valkyrie.crit) },
            text = {
                Text("This types the script into whatever the phone is plugged into, as a USB keyboard. " +
                    "Only run against a device you own or are authorized to test.",
                    color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 12.sp)
            },
            confirmButton = { TextButton(onClick = { confirm = false; fire() }) { Text("Inject", color = Valkyrie.crit) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel", color = Valkyrie.muted) } },
            containerColor = Valkyrie.surface,
        )
    }
}
