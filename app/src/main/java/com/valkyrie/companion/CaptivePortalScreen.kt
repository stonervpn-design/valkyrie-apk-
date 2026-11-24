package com.valkyrie.companion

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Eyebrow
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono

/**
 * Red-team Captive Portal builder. Generates an Evil-Portal login page ([CaptivePortal]) you can
 * share/push to the BFFB SD, then set with the Marauder Evil Portal manager. Authorised testing only.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CaptivePortalScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    var template by remember { mutableStateOf(CaptivePortal.Template.WIFI) }
    var ssid by remember { mutableStateOf("") }
    val html = CaptivePortal.html(template, ssid.ifBlank { "Free WiFi" })

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("Captive Portal", "EVIL PORTAL PAGE BUILDER", onClose)

        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Build a login page, then push it to the BFFB SD and set it in Marauder → Evil Portal. Submitted creds stream back to the Evil Portal manager. Authorised testing only.",
                    color = Valkyrie.faint, fontSize = 10.5.sp, lineHeight = 14.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CaptivePortal.templates.forEach { t ->
                        val sel = template == t
                        Box(
                            Modifier.clip(RoundedCornerShape(8.dp)).background(if (sel) Valkyrie.amberDim else Valkyrie.surface2)
                                .border(1.dp, if (sel) Valkyrie.amber else Valkyrie.line, RoundedCornerShape(8.dp))
                                .clickable { template = t }.padding(horizontal = 11.dp, vertical = 7.dp),
                        ) { Text(t.label, color = if (sel) Valkyrie.amber else Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp) }
                    }
                }
                OutlinedTextField(
                    value = ssid, onValueChange = { ssid = it },
                    placeholder = { Text("SSID shown on the page (e.g. Free WiFi)", fontSize = 11.sp) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    textStyle = TextStyle(fontFamily = ValkyrieMono, fontSize = 12.sp),
                )
                SecButton("Export HTML (share → SD)", Modifier.fillMaxWidth(), accent = true) {
                    Sharing.share(ctx, "portal_${template.name.lowercase()}.html", html, "text/html")
                }
                Text("Then: copy to the board SD /ext/apps_data/evil_portal/ap/, and Marauder → Evil Portal → set the page file.",
                    color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 9.5.sp, lineHeight = 13.sp)
            }
        }

        ValkyrieCard {
            Column {
                Eyebrow("PREVIEW (HTML)")
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Valkyrie.screen).padding(10.dp)) {
                    Text(html.take(1100), color = Valkyrie.phos, fontFamily = ValkyrieMono, fontSize = 9.sp, lineHeight = 12.sp)
                }
            }
        }
    }
}
