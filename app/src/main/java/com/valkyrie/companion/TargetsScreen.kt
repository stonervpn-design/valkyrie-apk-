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
 * Command Deck — the targets registry. Enter a target once (typed + validated), reuse it everywhere.
 * The active target is what the Command Deck and wired tools pre-fill from.
 */
@Composable
fun TargetsScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { TargetStore(ctx) }
    var tick by remember { mutableIntStateOf(0) }
    val targets = remember(tick) { store.all() }
    val activeId = remember(tick) { store.active?.id }

    var type by remember { mutableStateOf(TargetType.IPV4) }
    var value by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Targets", "${targets.size} saved", onClose)

        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("TYPE", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TargetType.entries.forEach { t ->
                        TypeChip(t.name, t == type) { type = t; error = null }
                    }
                }
                OutlinedTextField(
                    value, { value = it; error = null }, Modifier.fillMaxWidth(),
                    label = { Text(hintFor(type), fontSize = 11.sp) }, singleLine = true,
                )
                OutlinedTextField(
                    label, { label = it }, Modifier.fillMaxWidth(),
                    label = { Text("Label (optional)", fontSize = 11.sp) }, singleLine = true,
                )
                error?.let { Text(it, color = Valkyrie.crit, fontSize = 11.sp) }
                SecButton("Add target", Modifier.fillMaxWidth(), accent = true) {
                    val norm = TargetValidator.normalize(type, value)
                    if (norm == null) {
                        error = "Invalid ${type.name} value"
                    } else {
                        store.upsert(Target(store.newId(), label.ifBlank { norm }, type, norm))
                        value = ""; label = ""; error = null; tick++
                    }
                }
            }
        }

        if (targets.isEmpty()) {
            Text("No targets yet. Add one above, then open the Command Deck.", color = Valkyrie.faint, fontSize = 12.sp)
        } else {
            targets.forEach { t ->
                val isActive = t.id == activeId
                ValkyrieCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth()) {
                            Text(
                                t.label.ifBlank { t.value },
                                color = if (isActive) Valkyrie.amber else Valkyrie.fg,
                                fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                                modifier = Modifier.fillMaxWidth(0.7f),
                            )
                            Text(t.type.name, color = Valkyrie.info, fontFamily = ValkyrieMono, fontSize = 10.sp)
                        }
                        Text(t.value, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SecButton(
                                if (isActive) "★ Active" else "Set active",
                                Modifier.fillMaxWidth(0.5f), accent = isActive,
                            ) { store.setActive(t.id); tick++ }
                            SecButton("Delete", Modifier.fillMaxWidth()) { store.delete(t.id); tick++ }
                        }
                    }
                }
            }
        }
    }
}

private fun hintFor(t: TargetType): String = when (t) {
    TargetType.IPV4 -> "IPv4 e.g. 10.0.0.5"
    TargetType.CIDR -> "CIDR e.g. 192.168.1.0/24"
    TargetType.HOST -> "hostname e.g. box.local"
    TargetType.URL -> "URL e.g. http://10.0.0.5"
    TargetType.WIFI -> "SSID"
    TargetType.BLE_MAC -> "BLE MAC AA:BB:CC:DD:EE:FF"
    TargetType.NFC_UID -> "UID hex e.g. 04 A2 2E"
    TargetType.SUBGHZ -> "freq MHz e.g. 433.92"
    TargetType.CAR -> "make/model"
}

@Composable
private fun TypeChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(9.dp)
    Text(
        text,
        color = if (selected) Valkyrie.amberInk else Valkyrie.muted,
        fontFamily = ValkyrieMono, fontSize = 10.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        modifier = Modifier.clip(shape)
            .background(if (selected) Valkyrie.amber else Valkyrie.surface2)
            .border(1.dp, Valkyrie.line, shape)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}
