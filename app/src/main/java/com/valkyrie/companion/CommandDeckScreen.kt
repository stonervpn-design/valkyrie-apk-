package com.valkyrie.companion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono

/**
 * Command Deck — the hub. Pick a target (in [TargetsScreen]); this shows only the tools valid for
 * its type as clickable buttons. Tapping launches the tool, which pre-fills from the active target.
 */
@Composable
fun CommandDeckScreen(onOpenTarget: (String) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { TargetStore(ctx) }
    val findings = remember { FindingsStore(ctx) }
    val active = remember { store.active }
    val applicable = remember(active?.id) { active?.let { ToolTargeting.toolsForTarget(it.type) } ?: emptyList() }
    val hasPlaybooks = remember(active?.id) { active?.let { Playbooks.forTarget(it.type).isNotEmpty() } ?: false }
    val findingCount = remember { findings.all().size }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Command Deck", if (active != null) "target locked" else "no target", onClose)

        if (active == null) {
            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("No active target.", color = Valkyrie.fg, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text(
                        "Add a target and set it active — the Deck then shows the attacks valid for it as one-tap buttons.",
                        color = Valkyrie.muted, fontSize = 12.sp,
                    )
                    SecButton("Manage targets", Modifier.fillMaxWidth(), accent = true) { onOpenTarget("targets") }
                }
            }
            return@Column
        }

        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        active.label.ifBlank { active.value }, color = Valkyrie.amber,
                        fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.fillMaxWidth(0.7f),
                    )
                    Text(active.type.name, color = Valkyrie.info, fontFamily = ValkyrieMono, fontSize = 10.sp)
                }
                Text(active.value, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp)
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecButton("Change target", Modifier.fillMaxWidth(0.5f)) { onOpenTarget("targets") }
            SecButton("Findings ($findingCount)", Modifier.fillMaxWidth()) { onOpenTarget("deckreport") }
        }

        Text("ATTACKS FOR THIS TARGET", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp)
        if (applicable.isEmpty()) {
            Text("No tools mapped to ${active.type.name} yet.", color = Valkyrie.faint, fontSize = 12.sp)
        } else {
            applicable.forEach { tool ->
                ValkyrieCard {
                    Column(
                        Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        SecButton(tool.name, Modifier.fillMaxWidth(), accent = true) { onOpenTarget(tool.id) }
                        Text(tool.desc, color = Valkyrie.muted, fontSize = 10.5.sp)
                    }
                }
            }
        }

        SecButton("Playbooks", Modifier.fillMaxWidth(), enabled = hasPlaybooks) { onOpenTarget("playbooks") }
    }
}
