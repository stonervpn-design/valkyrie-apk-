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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono

/**
 * Command Deck — the findings report. Renders [EngagementReport.buildFromFindings] over everything
 * the wired tools have pushed into [FindingsStore], across all saved [Target]s. This is the render
 * end of the findings pipeline that the Deck's "Report" button opens.
 */
@Composable
fun DeckReportScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { FindingsStore(ctx) }
    val targets = remember { TargetStore(ctx) }
    var tick by remember { mutableIntStateOf(0) }
    val findings = remember(tick) { store.all() }
    val markdown = remember(tick) {
        EngagementReport.buildFromFindings(
            "Deck Findings", System.currentTimeMillis(), targets.all(), findings,
        )
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Deck Findings", "${findings.size} recorded", onClose)

        ValkyrieCard {
            Text(markdown, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 11.sp)
        }

        if (findings.isNotEmpty()) {
            Row(Modifier.fillMaxWidth()) {
                SecButton("Clear findings", Modifier.fillMaxWidth()) { store.clear(); tick++ }
            }
        }
    }
}
