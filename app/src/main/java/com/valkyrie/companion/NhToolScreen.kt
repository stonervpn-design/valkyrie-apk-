package com.valkyrie.companion

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import com.valkyrie.companion.ui.pressable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Eyebrow
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.Pill

/** One input field shown above the action buttons (e.g. a target host or URL). */
data class NhField(val key: String, val label: String, val default: String = "")

/**
 * A preset action — a labeled button. [build] turns the current field values into the shell command
 * to run in the chroot; [bin] is the process to pkill on stop; [danger] tints it red + confirms.
 */
data class NhAction(
    val label: String,
    val bin: String,
    val danger: Boolean = false,
    val build: (Map<String, String>) -> String,
)

/**
 * Generic preset-driven tool screen: fields on top, a grid of action BUTTONS (no command typing),
 * live output below with a Stop. Every NetHunter CLI tile is just a spec of fields + actions.
 */
@Composable
fun NhToolScreen(
    title: String,
    subtitle: String,
    logName: String,
    fields: List<NhField>,
    actions: List<NhAction>,
    note: String? = null,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val run = remember { NhRun(logName) }
    val vals = remember { mutableStateMapOf<String, String>().apply { fields.forEach { put(it.key, it.default) } } }
    var confirm by remember { mutableStateOf<NhAction?>(null) }

    fun fire(a: NhAction) {
        val cmd = a.build(vals.toMap())
        run.reset(); run.start(scope, a.bin, cmd, a.label)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader(title, subtitle, onClose) {
            if (run.running) Pill("RUNNING", Valkyrie.live, Valkyrie.liveDim, dot = true)
            else Pill("NetHunter", Valkyrie.violet, Valkyrie.violetDim, dot = true)
        }

        if (note != null) ValkyrieCard(border = Valkyrie.violet.copy(alpha = 0.4f)) {
            Text(note, color = Valkyrie.muted, fontSize = 10.5.sp, lineHeight = 14.5.sp)
        }

        // input fields
        if (fields.isNotEmpty()) ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                fields.forEach { f ->
                    OutlinedTextField(
                        value = vals[f.key] ?: "", onValueChange = { vals[f.key] = it },
                        label = { Text(f.label, fontSize = 11.sp) },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        textStyle = TextStyle(fontFamily = ValkyrieMono, fontSize = 13.sp),
                    )
                }
            }
        }

        // action buttons (2 per row)
        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Eyebrow("ACTIONS")
                actions.chunked(2).forEach { rowA ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowA.forEach { a ->
                            ActionButton(a.label, Modifier.weight(1f), danger = a.danger, enabled = !run.running) {
                                if (a.danger) confirm = a else fire(a)
                            }
                        }
                        if (rowA.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                if (run.running) SecButton("■ Stop", Modifier.fillMaxWidth()) { run.stop(scope) }
            }
        }

        // output
        if (run.output.isNotEmpty() || run.running) ValkyrieCard(border = if (run.done) Valkyrie.live.copy(alpha = 0.4f) else Valkyrie.line) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Eyebrow(if (run.label.isNotBlank()) "OUTPUT · ${run.label}" else "OUTPUT")
                    Spacer(Modifier.weight(1f))
                    if (run.done) Text(if (run.exit == 0) "✓ exit 0" else "exit ${run.exit}",
                        color = if (run.exit == 0) Valkyrie.live else Valkyrie.warn, fontFamily = ValkyrieMono, fontSize = 10.sp)
                }
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().heightIn(min = 80.dp, max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text(run.output, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 9.5.sp, lineHeight = 13.sp)
                }
            }
        }
    }

    confirm?.let { a ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Run ${a.label}?", color = Valkyrie.crit) },
            text = {
                Text("This is an active/intrusive action against the target. Only run where you own or are " +
                    "explicitly authorized to test.", color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 12.sp)
            },
            confirmButton = { TextButton(onClick = { confirm = null; fire(a) }) { Text("Run", color = Valkyrie.crit) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel", color = Valkyrie.muted) } },
            containerColor = Valkyrie.surface,
        )
    }
}

@Composable
private fun ActionButton(label: String, modifier: Modifier = Modifier, danger: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    val bg = if (!enabled) Valkyrie.surface2 else if (danger) Valkyrie.crit.copy(alpha = 0.14f) else Valkyrie.surface2
    val border = if (!enabled) Valkyrie.line else if (danger) Valkyrie.crit.copy(alpha = 0.6f) else Valkyrie.amber.copy(alpha = 0.5f)
    Box(
        modifier.clip(shape).background(bg).border(1.dp, border, shape)
            .then(if (enabled) Modifier.pressable { onClick() } else Modifier)
            .padding(vertical = 11.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (!enabled) Valkyrie.faint else if (danger) Valkyrie.crit else Valkyrie.fg,
            fontFamily = ValkyrieMono, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
    }
}
