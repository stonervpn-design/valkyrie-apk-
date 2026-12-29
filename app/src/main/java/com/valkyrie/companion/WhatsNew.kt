package com.valkyrie.companion

import androidx.core.content.edit
import android.content.Context
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Contactless
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Bolt
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieLogo
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.GradientText

/**
 * "What's New" for the firmware/companion release. Shown once automatically per
 * version (tracked in SharedPreferences) and re-openable from Settings.
 * Keep [VERSION] in lockstep with build.gradle versionName and the Valkyrie tag.
 */
object WhatsNew {
    const val VERSION = "2.1"
    private const val PREFS = "valkyrie_prefs"
    private const val KEY = "whatsnew_seen_v"

    fun shouldShow(ctx: Context): Boolean {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return p.getString(KEY, "") != VERSION
    }

    fun markSeen(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(KEY, VERSION) }
    }

    data class Item(val icon: ImageVector, val title: String, val body: String, val tag: String)

    val items = listOf(
        Item(
            Icons.Outlined.Bolt,
            "Red: spam, portals & pixie-dust",
            "Phone-native BLE Spam (Fast Pair / Swift Pair / Apple setup popups), a Captive Portal page " +
                "builder for the Evil Portal, and on-phone WPS Pixie-Dust PIN recovery. Tools → BLE Spam / " +
                "Captive Portal / Pixie-Dust.",
            "RED",
        ),
        Item(
            Icons.Outlined.Shield,
            "Blue: guard your network",
            "Network Guard (baseline your LAN, alert on new devices + new services), WiFi Security Auditor " +
                "(open / WEP / WPS / TKIP), and a Deauth Watch in the Marauder console (spot a deauth flood). " +
                "Tools → Network Guard / WiFi Auditor.",
            "BLUE",
        ),
        Item(
            Icons.Outlined.VerifiedUser,
            "Purple: ATT&CK coverage",
            "An ATT&CK coverage map of every red technique the toolkit performs and every attack the blue " +
                "side detects, laid out along the kill chain. Tools → ATT&CK Map.",
            "PURPLE",
        ),
        Item(
            Icons.Outlined.Map,
            "More red-team recon",
            "Phone-side Wardrive (GPS-tag every AP you pass, export WiGLE CSV / KML), plus a Probe " +
                "Harvester and a curated SSID beacon/Karma attack builder inside the Marauder console. " +
                "Tools → Wardrive / Marauder.",
            "RED",
        ),
        Item(
            Icons.Outlined.Shield,
            "Blue-team defence",
            "Evil-Twin Watch flags a rogue AP cloning your SSID (pin your real BSSID and anything else " +
                "wearing its name is caught); BLE Tracker Watch catches an AirTag-class device following " +
                "you as you move. Both run entirely on the phone. Tools → Evil-Twin Watch / BLE Tracker Watch.",
            "BLUE",
        ),
        Item(
            Icons.Outlined.VerifiedUser,
            "Purple-team Detection Check",
            "Fire a controlled attack at your own kit and confirm the Blue side actually catches it — a " +
                "red→blue coverage score you can re-run. Tools → Detection Check.",
            "PURPLE",
        ),
        Item(
            Icons.Outlined.Wifi,
            "Wi-Fi attack suite",
            "Drive a BFFB v2 (ESP32-C5 Marauder) end to end from the phone — over the Flipper relay or " +
                "USB. Scan 2.4 + 5 GHz, deauth-assisted handshake capture, continuous auto-harvest, and an " +
                "Evil Portal manager with a live captured-cred view. Tools → Marauder.",
            "WIFI",
        ),
        Item(
            Icons.Outlined.Lan,
            "On-phone network recon",
            "New LAN Scanner (finds your subnet, connect-scans every host for common services) and BLE " +
                "Explorer (scan → connect → full GATT tree, read / subscribe / write any characteristic) — " +
                "both run entirely on the phone. Tools → LAN Scanner / BLE Explorer.",
            "RECON",
        ),
        Item(
            Icons.Outlined.Password,
            "WPA handshake cracking",
            "Load a .pcap or hc22000 and crack WPA on the phone — PMKID (WPA*01) and the 4-way EAPOL " +
                "handshake (WPA*02), including 802.11w/PMF (AES-CMAC), on the GPU or CPU. Tools → Handshake Crack.",
            "WIFI",
        ),
        Item(
            Icons.Outlined.GraphicEq,
            "Live Sub-GHz bridge",
            "Decode, Car & Gate Clone and Pandora now capture and transmit live through the " +
                "Flipper's CC1101 (internal / external / auto) over BLE — no SD shuffling. Powered " +
                "by the new valkyrie_subghz_io radio app on the firmware.",
            "RADIO",
        ),
        Item(
            Icons.Outlined.DirectionsCar,
            "Expanded car decoders",
            "The ProtoPirate / MOB decoder set is live in the on-phone ArkeEngine — KIA, VAG, PSA, " +
                "Fiat, Subaru and the gate families decode straight from a Flipper RAW capture.",
            "DECODE",
        ),
        Item(
            Icons.Outlined.Contactless,
            "ChameleonUltra over BLE",
            "Connect a ChameleonUltra from the Tools tab: read HF/LF, browse and write slots, and " +
                "run clone flows — all over Nordic UART BLE.",
            "NFC",
        ),
        Item(
            Icons.Outlined.Key,
            "Hitag2 / Fiat recovery",
            "Guess-and-determine Hitag2 key recovery offloads to the phone when the Flipper streams " +
                "a job — jump straight to the recovery screen and get the clone secret back.",
            "OFFLOAD",
        ),
        Item(
            Icons.Outlined.Memory,
            "PSA TEA offload",
            "When the Flipper's PSA decrypt offloads its ~2²⁵ TEA brute, the phone now cracks it " +
                "(multi-threaded) and sends the plaintext back automatically. Tools → PSA Offload, " +
                "with a built-in self-test.",
            "OFFLOAD",
        ),
        Item(
            Icons.Outlined.Contactless,
            "NFC / RFID Tag Maker",
            "Build a tag (MIFARE, NTAG/Ultralight, NDEF URL/text/contact, EM410x/HID) and emulate it, write " +
                "it to a blank, or clone one — via the Flipper (HF) or ChameleonUltra (HF + EM410x). " +
                "Tools → Tag Maker. (Flipper physical write + the LF protocol long-tail are a follow-up.)",
            "NFC",
        ),
        Item(
            Icons.Outlined.Sensors,
            "Pandora suite (native)",
            "The whole Pandora keyfob suite now runs natively on the phone: emulate the real D-605 / " +
                "MAX (ARM) and DXL-5000 (PIC) firmware, and the code-grabber recovers the unlock code " +
                "— knock-code (ARM) or PIN (PIC) — straight from a dump. D-605/MAX forge + transmit " +
                "live via the Flipper as OOK (the field-proven modulation). Tools → Pandora.",
            "RF",
        ),
    )
}

@Composable
fun WhatsNewSheet(onDismiss: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.radialGradient(listOf(Color(0xFF1B1522), Valkyrie.page), radius = 1600f))
            .clickable(enabled = false) {},
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ValkyrieLogo(72.dp)
            GradientText("WHAT'S NEW", fontSize = 24)
            Text(
                "Valkyrie ${WhatsNew.VERSION} · companion",
                color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp,
            )
            Spacer(Modifier.height(2.dp))

            WhatsNew.items.forEach { item ->
                ValkyrieCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.Top) {
                        Box(
                            Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(Valkyrie.surface2),
                            contentAlignment = Alignment.Center,
                        ) { Icon(item.icon, null, tint = Valkyrie.violet, modifier = Modifier.size(19.dp)) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    item.title, color = Valkyrie.fg, fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                                )
                                Text(
                                    item.tag, color = Valkyrie.amber, fontFamily = ValkyrieMono,
                                    fontSize = 9.sp, letterSpacing = 1.sp,
                                )
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(item.body, color = Valkyrie.muted, fontSize = 12.sp, lineHeight = 17.sp)
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Valkyrie.gradient())
                    .clickable { onDismiss() }
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Got it", color = Color(0xFF14101B), fontSize = 14.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp,
                )
            }
        }
    }
}
