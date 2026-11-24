package com.valkyrie.companion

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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Eyebrow
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono

private val TACTIC_ORDER = listOf(
    "Reconnaissance", "Resource Development", "Initial Access", "Discovery",
    "Credential Access", "Collection", "Impact", "Defensive (detect)",
)

/**
 * Purple-team ATT&CK coverage map ([AttackMap]) — shows which MITRE ATT&CK techniques the toolkit
 * performs (red) and which it detects (blue), grouped by tactic along the kill chain.
 */
@Composable
fun AttackMapScreen(onClose: () -> Unit) {
    val byTactic = AttackMap.byTactic()
    val ordered = (TACTIC_ORDER + byTactic.keys).distinct().filter { byTactic.containsKey(it) }
    val offence = AttackMap.techniques.count { !it.tactic.startsWith("Defensive") }
    val defence = AttackMap.techniques.size - offence

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("ATT&CK Coverage", "RED → BLUE MAP", onClose)

        ValkyrieCard {
            Text("$offence offensive technique mappings · $defence defensive detections across ${ordered.size} tactics. MITRE ATT&CK Enterprise IDs.",
                color = Valkyrie.muted, fontSize = 11.5.sp, lineHeight = 16.sp)
        }

        ordered.forEach { tactic ->
            val def = tactic.startsWith("Defensive")
            val accent = if (def) Valkyrie.live else Valkyrie.amber
            ValkyrieCard(border = accent.copy(alpha = 0.4f)) {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Eyebrow(tactic, accent)
                    byTactic[tactic]!!.forEach { t ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                            Text(t.id, color = accent, fontFamily = ValkyrieMono, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(74.dp))
                            Spacer(Modifier.width(6.dp))
                            Column(Modifier.weight(1f)) {
                                Text(t.name, color = Valkyrie.fg, fontSize = 12.sp)
                                Text(t.feature, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
