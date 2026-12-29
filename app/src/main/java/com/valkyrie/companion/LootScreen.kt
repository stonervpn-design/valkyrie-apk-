package com.valkyrie.companion

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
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
 * Loot vault — searchable store of captured material with a crack-queue status. Tools add loot as
 * they are wired; here you search, re-stage for cracking, export or purge. Manual add works now.
 */
@Composable
fun LootScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { LootStore(ctx) }
    var tick by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    val all = remember(tick) { store.all() }
    val shown = remember(tick, query) {
        if (query.isBlank()) all
        else all.filter { it.name.contains(query, true) || it.value.contains(query, true) || it.kind.name.contains(query, true) }
    }

    var addKind by remember { mutableStateOf(LootKind.NOTE) }
    var addName by remember { mutableStateOf("") }
    var addValue by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Loot Vault", "${all.size} item(s)", onClose)

        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Search", fontSize = 11.sp) }, singleLine = true)
            }
        }

        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ADD LOOT", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LootKind.entries.forEach { k -> Chip(k.name, k == addKind) { addKind = k } }
                }
                OutlinedTextField(addName, { addName = it }, Modifier.fillMaxWidth(), label = { Text("Name", fontSize = 11.sp) }, singleLine = true)
                OutlinedTextField(addValue, { addValue = it }, Modifier.fillMaxWidth(), label = { Text("Value", fontSize = 11.sp) })
                SecButton("Add", Modifier.fillMaxWidth(), accent = true) {
                    if (addName.isNotBlank() || addValue.isNotBlank()) {
                        store.add(Loot(store.newId(), System.currentTimeMillis(), TargetStore(ctx).active?.id, addKind, addName.ifBlank { addKind.name }, addValue))
                        addName = ""; addValue = ""; tick++
                    }
                }
            }
        }

        if (all.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecButton("Clear vault", Modifier.fillMaxWidth()) { store.clear(); tick++ }
            }
        }

        shown.forEach { loot ->
            ValkyrieCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(loot.name, color = Valkyrie.fg, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.fillMaxWidth(0.6f))
                        Text("${loot.kind.name} · ${loot.status.name}", color = statusColor(loot.status), fontFamily = ValkyrieMono, fontSize = 10.sp)
                    }
                    if (loot.value.isNotBlank()) Text(loot.value.take(200), color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val next = when (loot.status) { LootStatus.NEW -> LootStatus.QUEUED; LootStatus.QUEUED -> LootStatus.CRACKED; LootStatus.CRACKED -> LootStatus.NEW }
                        SecButton("→ ${next.name}", Modifier.fillMaxWidth(0.5f)) { store.setStatus(loot.id, next); tick++ }
                        SecButton("Delete", Modifier.fillMaxWidth()) { store.delete(loot.id); tick++ }
                    }
                }
            }
        }
    }
}

private fun statusColor(s: LootStatus) = when (s) {
    LootStatus.NEW -> Valkyrie.info; LootStatus.QUEUED -> Valkyrie.warn; LootStatus.CRACKED -> Valkyrie.live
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
