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
 * Command Deck — playbooks. For the active target, shows each applicable [Playbook] as an ordered
 * chain of steps; tapping a step launches that tool pre-filled from the active target. Progress is
 * the operator's to drive (each tool's own screen confirms success) — the playbook is the map.
 */
@Composable
fun PlaybookScreen(onOpenTarget: (String) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val active = remember { TargetStore(ctx).active }
    val byId = remember { tools.associateBy { it.id } }
    val playbooks = remember(active?.id) { active?.let { Playbooks.forTarget(it.type) } ?: emptyList() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Playbooks", active?.type?.name ?: "no target", onClose)

        if (active == null) {
            Text("Set an active target first.", color = Valkyrie.faint, fontSize = 12.sp)
            return@Column
        }
        if (playbooks.isEmpty()) {
            Text("No playbooks for ${active.type.name} yet.", color = Valkyrie.faint, fontSize = 12.sp)
            return@Column
        }

        playbooks.forEach { pb ->
            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(pb.name, color = Valkyrie.amber, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(pb.desc, color = Valkyrie.muted, fontSize = 11.sp)
                    pb.steps.forEachIndexed { i, id ->
                        val tool = byId[id]
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "${i + 1}", color = Valkyrie.faint, fontFamily = ValkyrieMono,
                                fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp),
                            )
                            SecButton(tool?.name ?: id, Modifier.fillMaxWidth(), accent = i == 0) {
                                onOpenTarget(id)
                            }
                        }
                    }
                }
            }
        }
    }
}
