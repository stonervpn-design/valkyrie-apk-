package com.valkyrie.companion

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun presetIdx(p: String) = when (p) {
    "AM270" -> FlipperRf.AM270
    "FM238" -> FlipperRf.FM238
    "FM476" -> FlipperRf.FM476
    else -> FlipperRf.AM650
}

/**
 * Tap a decoded sub → work the fob. Per-button pad + a live counter; where we hold the cipher
 * we forge a fresh valid frame per press (Route A phone-rendered, or Route B via ProtoPirate)
 * and the Flipper TXes it on the CC1101. Decode-only protocols fall back to a clearly-labelled
 * replay of the capture.
 */
@Composable
fun FobScreen(item: DecodeFeed.Item, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val f = item.frame
    var fob by remember { mutableStateOf<FobInfo?>(null) }
    var loadErr by remember { mutableStateOf(false) }
    var counter by remember { mutableLongStateOf(fobNextCounter(f.cnt)) }
    var devIdx by remember { mutableIntStateOf(FlipperRf.DEV_AUTO) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }

    LaunchedEffect(item) {
        val fi = withContext(Dispatchers.Default) { ArkeEngine.fobInfo(f.make) }
        fob = fi
        loadErr = fi == null
    }

    val canForge = fob?.hasCipher == true && fob?.route != "replay" && f.serialHex != null

    fun send(code: Int) {
        val fi = fob ?: return
        if (busy) return
        scope.launch {
            busy = true
            status = "forging…"
            if (!canForge) {
                // replay the captured .sub (carries its own freq+preset; FAP honors it)
                val r = FlipperRf.tx(item.subText, fi.freqHz, devIdx)
                status = "replay: ${r.label}"
                busy = false
                return@launch
            }
            val res = withContext(Dispatchers.Default) {
                ArkeEngine.forge(f.make, f.serialHex ?: "0", counter, code)
            }
            when (res) {
                is ForgeResult.Raw -> {
                    val r = FlipperRf.tx(res.sub, fi.freqHz, devIdx, presetIdx(fi.preset))
                    status = r.label
                    if (r is TxResult.Ok) counter += 1 // advance only on a CONFIRMED TX (not Launched)
                }
                is ForgeResult.Protocol -> {
                    // Route B parks a .sub for ProtoPirate (no TX from here) — don't auto-advance
                    val r = FlipperRf.txProtocol(res.sub)
                    status = r.label
                }
                is ForgeResult.Err -> status = "forge: ${res.msg}"
            }
            busy = false
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(9.dp)).pressable { onBack() }.padding(vertical = 4.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("‹", color = Valkyrie.amber, fontFamily = ValkyrieMono, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(6.dp))
            Text("Back", color = Valkyrie.amber, fontFamily = ValkyrieMono, fontSize = 13.sp)
        }
        Text(f.make, color = Valkyrie.fg, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            f.serialHex?.let { Text("serial 0x$it", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp) }
            fob?.let { Pill(routeLabel(it, canForge)) }
        }

        when {
            loadErr -> Text("Fob engine unavailable.", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 11.sp)
            fob == null -> Text("loading…", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 11.sp)
            else -> {
                // CC1101 selector
                ValkyrieCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Eyebrow("CC1101")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Int" to FlipperRf.DEV_INT, "Ext" to FlipperRf.DEV_EXT, "Auto" to FlipperRf.DEV_AUTO)
                                .forEach { (lbl, d) -> Chip(lbl, d == devIdx, Modifier.weight(1f)) { devIdx = d } }
                        }
                    }
                }

                if (canForge) {
                    // live counter + manual bump (re-sync if the car rolled ahead)
                    ValkyrieCard {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Eyebrow("Counter")
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("0x%X".format(counter), color = Valkyrie.phos, fontFamily = ValkyrieMono, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.weight(1f))
                                Chip("−1", false) { if (counter > 0) counter -= 1 }
                                Chip("+1", false) { counter += 1 }
                            }
                        }
                    }
                    Eyebrow("Buttons — forge next valid code & TX")
                    fob!!.buttons.chunked(2).forEach { rowBtns ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowBtns.forEach { b ->
                                PadButton(b.label, Modifier.weight(1f), enabled = !busy) { send(b.code) }
                            }
                            if (rowBtns.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                } else {
                    Text(
                        "Replay only — this protocol's cipher isn't on the phone, so a re-sent capture " +
                            "won't open a rolling receiver (fixed-code gates/old fobs still work).",
                        color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 11.sp,
                    )
                    PadButton(if (busy) "sending…" else "Replay capture", Modifier.fillMaxWidth(), enabled = !busy) { send(0) }
                }
                if (status.isNotEmpty()) Text(status, color = Valkyrie.live, fontFamily = ValkyrieMono, fontSize = 11.sp)
                if (!FlipperRf.connected) {
                    Text("Flipper not connected — TX will report 'not connected'.",
                        color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.sp)
                }
            }
        }
    }
}

private fun routeLabel(fi: FobInfo, canForge: Boolean): String = when {
    !canForge -> "REPLAY"
    fi.route == "B" -> "FORGE · via ProtoPirate"
    else -> "FORGE"
}

@Composable
private fun Pill(text: String) {
    Box(
        Modifier.clip(RoundedCornerShape(8.dp)).background(Valkyrie.amberDim)
            .border(1.dp, Valkyrie.amber.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) { Text(text, color = Valkyrie.amber, fontFamily = ValkyrieMono, fontSize = 9.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp) }
}

@Composable
private fun Eyebrow(text: String) =
    Text(text.uppercase(), color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.SemiBold)

@Composable
private fun Chip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(9.dp)
    val fill = if (selected) Modifier.background(Valkyrie.gradient()) else Modifier.background(Valkyrie.surface2)
    Box(
        modifier.clip(shape).then(fill)
            .border(1.dp, if (selected) Color.Transparent else Valkyrie.line2, shape)
            .pressable { onClick() }.padding(vertical = 9.dp, horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (selected) Valkyrie.amberInk else Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun PadButton(label: String, modifier: Modifier = Modifier, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val fill = if (enabled) Modifier.background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFFFFB45E), Valkyrie.amber)))
    else Modifier.background(Valkyrie.surface2)
    Box(
        modifier.height(54.dp).clip(shape).then(fill)
            .drawBehind {
                if (enabled) {
                    drawLine(Color(0x66FFFFFF), Offset(16.dp.toPx(), 1.6f), Offset(size.width - 16.dp.toPx(), 1.6f), 1.6f)
                    drawLine(Color(0x33000000), Offset(16.dp.toPx(), size.height - 1.6f), Offset(size.width - 16.dp.toPx(), size.height - 1.6f), 1.6f)
                }
            }
            .pressable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (enabled) Valkyrie.amberInk else Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 14.sp,
            fontWeight = FontWeight.Bold)
    }
}
