package com.valkyrie.companion

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Contactless
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.automirrored.outlined.BluetoothSearching
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valkyrie.companion.ui.Eyebrow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.material.icons.filled.ChevronRight
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.pressable
import com.valkyrie.companion.ui.GradientBar
import com.valkyrie.companion.ui.GradientText
import com.valkyrie.companion.ui.Pill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Tool(val id: String, val name: String, val desc: String, val icon: ImageVector)

internal val tools = listOf(
    Tool("deck", "Command Deck", "target → attacks, one tap", Icons.Outlined.Dashboard),
    Tool("targets", "Targets", "define once · reuse everywhere", Icons.Outlined.GpsFixed),
    Tool("loot", "Loot Vault", "handshakes · hashes · dumps · creds", Icons.Outlined.Inventory2),
    Tool("payload", "Payloads", "reverse shell · fetch-exec · LAN host", Icons.Outlined.Terminal),
    Tool("recon", "Target Recon", "rDNS · ports · HTTP banner", Icons.Outlined.TravelExplore),
    Tool("badusb", "BadUSB", "DuckyScript editor · lint · library", Icons.Outlined.Keyboard),
    Tool("mitm", "MITM Proxy", "HTTP intercept · HTTPS tunnel", Icons.Outlined.SwapHoriz),
    Tool("qr", "QR Payloads", "Wi-Fi join · URL · data strings", Icons.Outlined.QrCode2),
    Tool("keeloq", "KeeLoq Crack", "204-key store", Icons.Outlined.Lock),
    Tool("hitag2", "Hitag2 Recover", "SAT offload", Icons.Outlined.Key),
    Tool("cipherlab", "Car Cipher Lab", "DST40/80 · AUT64 · iClass · JLR", Icons.Outlined.Lock),
    Tool("renault", "Renault Seed", "seed → clone", Icons.Outlined.Bolt),
    Tool("siggen", "Signal Gen", "replay / TX", Icons.Outlined.GraphicEq),
    Tool("freq", "Freq Analyzer", "sweep 300–928M", Icons.Outlined.Radar),
    Tool("subghzviewer", "SubGHz Viewer", "waveform · trim .sub", Icons.Outlined.Timeline),
    Tool("band", "Band Analyzer", "2.4/5 GHz · phone WiFi+BLE", Icons.Outlined.Wifi),
    Tool("wificrack", "Handshake Crack", "WPA PMKID · on-phone", Icons.Outlined.NetworkCheck),
    Tool("handmgr", "Handshake Mgr", "WPA captures → crack", Icons.Outlined.Fingerprint),
    Tool("lanscan", "LAN Scanner", "find hosts · on-phone", Icons.Outlined.Lan),
    Tool("bleexplore", "BLE Explorer", "GATT · scan · read", Icons.Outlined.Bluetooth),
    Tool("marauder", "Marauder", "BFFB v2 · drive it all", Icons.Outlined.Router),
    Tool("glitch", "Glitch", "valkyriefire pwnagotchi", Icons.Outlined.Pets),
    Tool("valkyriewps", "ValkyrieWPS", "ESP32 OTG · scan+deauth+WPS", Icons.Outlined.Usb),
    Tool("wardrive", "Wardrive", "GPS wifi survey · export", Icons.Outlined.Map),
    Tool("survsweep", "Counter-Surveillance", "who's watching you", Icons.Outlined.Radar),
    Tool("tetra", "TETRA Watch", "emergency-services RF", Icons.Outlined.Campaign),
    Tool("eviltwin", "Evil-Twin Watch", "rogue AP detector", Icons.Outlined.Shield),
    Tool("bletrack", "BLE Tracker Watch", "spot a follower", Icons.AutoMirrored.Outlined.BluetoothSearching),
    Tool("metaglasses", "Meta Glasses Hunt", "find camera glasses", Icons.Outlined.Visibility),
    Tool("magfind", "Magnetic Finder", "metal / magnet detector", Icons.Outlined.Sensors),
    Tool("ultrasonic", "Ultrasonic Watch", "cross-device tracking tones", Icons.Outlined.GraphicEq),
    Tool("detcheck", "Detection Check", "red → blue coverage", Icons.Outlined.VerifiedUser),
    Tool("netguard", "Network Guard", "new-device watch", Icons.Outlined.Dns),
    Tool("wifiaudit", "WiFi Auditor", "weak-network scan", Icons.Outlined.NetworkCheck),
    Tool("blespam", "BLE Spam", "pairing-popup flood", Icons.Outlined.Campaign),
    Tool("portal", "Captive Portal", "evil-portal builder", Icons.Outlined.Public),
    Tool("pixiewps", "Pixie-Dust", "WPS PIN recovery", Icons.Outlined.Bolt),
    Tool("wpsbrute", "WPS Brute", "online PIN brute", Icons.Outlined.Password),
    Tool("attackmap", "ATT&CK Map", "technique coverage", Icons.Outlined.Hub),
    Tool("report", "Report", "assessment → share", Icons.Outlined.Description),
    Tool("services", "Services", "mDNS + SSDP discovery", Icons.Outlined.Cast),
    Tool("nettools", "Network Toolkit", "ping · DNS · ports · WoL", Icons.Outlined.NetworkCheck),
    Tool("beacon", "Beacon Decoder", "iBeacon · Eddystone", Icons.AutoMirrored.Outlined.BluetoothSearching),
    Tool("wifianalyze", "WiFi Analyzer", "channels · signal · security", Icons.Outlined.Wifi),
    Tool("gps", "GPS Tools", "location · fix · share", Icons.Outlined.Map),
    Tool("bleadv", "BLE Advertiser", "broadcast a beacon", Icons.Outlined.Campaign),
    Tool("hashtool", "Hash & Encode", "MD5/SHA · Base64 · Hex", Icons.Outlined.Password),
    Tool("http", "HTTP Client", "GET/POST · poke IoT", Icons.Outlined.Public),
    Tool("totp", "Authenticator", "TOTP 2FA · offline", Icons.Outlined.Key),
    Tool("subnet", "Subnet Calc", "IPv4 · CIDR", Icons.Outlined.Lan),
    Tool("pwgen", "Password Gen", "secure random · entropy", Icons.Outlined.Bolt),
    Tool("aes", "AES Crypto", "AES-256-GCM · passphrase", Icons.Outlined.Lock),
    Tool("pandora", "Pandora Clone", "D-605 + MAX fob", Icons.Outlined.Sensors),
    Tool("carclone", "Car & Gate Clone", "VAG · KIA · PSA · gates", Icons.Outlined.DirectionsCar),
    Tool("remote", "Remote Screen", "mirror + control", Icons.Outlined.Screenshot),
    Tool("hue", "Hue Lights", "CYD proxy · dim & colour", Icons.Outlined.Lightbulb),
    Tool("capsound", "Capture Sound", "your audio → capture chirp", Icons.Outlined.GraphicEq),
    Tool("chameleon", "ChameleonUltra", "NFC over BLE", Icons.Outlined.Contactless),
    Tool("tagid", "Tag Identify", "tap a tracker / NFC tag", Icons.Outlined.Fingerprint),
    Tool("nfcwrite", "Phone NFC", "write & emulate tags", Icons.Outlined.Contactless),
    Tool("mifare", "MIFARE Reader", "phone · dictionary dump", Icons.Outlined.Key),
    Tool("emv", "EMV Reader", "contactless card · read-only", Icons.Outlined.Password),
    Tool("desfire", "DESFire Explorer", "apps & files · read-only", Icons.Outlined.Lock),
    Tool("ntagclone", "NTAG Cloner", "duplicate NTAG/Ultralight", Icons.Outlined.Inventory2),
    Tool("felica", "FeliCa Reader", "Suica / transit balance", Icons.Outlined.Contactless),
    Tool("nfcv", "NFC-V Reader", "ISO 15693 · read+write", Icons.Outlined.Sensors),
    Tool("nfclog", "NFC Monitor", "log every tap", Icons.Outlined.History),
    Tool("apdu", "APDU Console", "raw ISO-DEP smartcard", Icons.Outlined.Hub),
    Tool("ntagtools", "NTAG Tools", "model · memory · lock", Icons.Outlined.Memory),
    Tool("epassport", "ePassport Reader", "your passport MRZ · BAC", Icons.Outlined.VerifiedUser),
    Tool("evilrelay", "Evil Relay", "NFC relay · card side", Icons.Outlined.Contactless),
    Tool("psa", "PSA Offload", "TEA brute · BLE", Icons.Outlined.Memory),
    Tool("tagmaker", "Tag Maker", "NFC/RFID · make & emulate", Icons.Outlined.Contactless),
    Tool("launcher", "App Launcher", "open any Flipper feature", Icons.Outlined.GridView),
    Tool("files", "File Manager", "browse · pull · push SD", Icons.Outlined.Folder),
    Tool("backup", "Backup & Restore", "SD + device /int", Icons.Outlined.Backup),
    Tool("inventory", "SD Inventory", "what’s on your SD", Icons.Outlined.Inventory2),
    Tool("history", "History", "decodes · cracks · share", Icons.Outlined.History),
    Tool("fwupdate", "Firmware Update", "install a .tgz", Icons.Outlined.SystemUpdate),
    Tool("diag", "Diagnostics", "on-device self-test", Icons.Outlined.Memory),
    // NetHunter edition — only shown on the rooted N5X w/ Kali chroot (see NetHunter.available).
    // A full pentest suite running out of the Kali chroot, plus the root-only tools the BFFB can't do.
    Tool("nhnmap", "nmap", "host discovery · ports · svc", Icons.Outlined.Radar),
    Tool("nhsmb", "SMB / AD Enum", "shares · users · vulns", Icons.Outlined.Dns),
    Tool("nhdns", "DNS Recon", "records · zone · subdomains", Icons.Outlined.Public),
    Tool("nhbcap", "bettercap", "L3 MITM · sniff · LAN recon", Icons.Outlined.Lan),
    Tool("nhweb", "Web Scan", "whatweb · nikto · TLS", Icons.Outlined.Public),
    Tool("nhdirb", "Dir Brute", "gobuster · ffuf · ferox", Icons.Outlined.Folder),
    Tool("nhsqlmap", "sqlmap", "SQL injection", Icons.Outlined.Memory),
    Tool("nhwpscan", "WPScan", "WordPress", Icons.Outlined.Public),
    Tool("nhresponder", "Responder", "LLMNR/NBT poison · hashes", Icons.Outlined.Campaign),
    Tool("nhhydra", "Brute Force", "hydra · online login", Icons.Outlined.Password),
    Tool("nhmsfvenom", "msfvenom", "payload generator", Icons.Outlined.Bolt),
    Tool("nhsploit", "searchsploit", "exploit-db search", Icons.Outlined.Description),
    Tool("nhmsf", "Metasploit", "one-shot module run", Icons.Outlined.Hub),
    Tool("nhlisten", "Listener", "catch reverse shells", Icons.Outlined.Sensors),
    Tool("nhhttp", "HTTP Server", "deliver payloads/files", Icons.Outlined.Public),
    Tool("nhjohn", "Hash Crack", "john · on-device", Icons.Outlined.Key),
    Tool("nhnxc", "NetExec", "auth SMB/AD · exec · dump", Icons.Outlined.Lan),
    Tool("nhbh", "BloodHound", "AD graph collection", Icons.Outlined.Hub),
    Tool("nhnuclei", "nuclei", "templated vuln scan", Icons.Outlined.Radar),
    Tool("nhmitm", "mitmproxy", "HTTP(S) intercept", Icons.Outlined.Shield),
    Tool("nhsnmp", "SNMP Recon", "community brute · walk", Icons.Outlined.Router),
    Tool("nhpivot", "Pivot", "chisel tunnel · SOCKS", Icons.Outlined.Hub),
    Tool("nhpcap", "Packet Capture", "tcpdump → pcap", Icons.Outlined.NetworkCheck),
    Tool("nhloot", "Loot", "captured files · pull to PC", Icons.Outlined.Backup),
    Tool("nhdisk", "Storage", "disk usage · cleanup", Icons.Outlined.Memory),
    Tool("nhwl", "Wordlists", "rockyou · SecLists · prep", Icons.Outlined.Inventory2),
    Tool("nhconsole", "Kali Console", "chroot · run Kali tools", Icons.Outlined.Memory),
    Tool("nhhid", "BadUSB / HID", "DuckyScript · keystroke inject", Icons.Outlined.Usb),
)

/** Tools grouped into labeled sections for the grid. Every tool id appears in exactly one group. */
data class ToolGroup(val name: String, val ids: List<String>)

private val toolById = tools.associateBy { it.id }

internal val groups = listOf(
    ToolGroup("⌘ Command Deck", listOf("deck", "targets", "loot")),
    ToolGroup("⚡ Offense", listOf("payload", "recon", "badusb", "mitm", "qr")),
    ToolGroup("Sub-GHz · Crack", listOf("keeloq", "hitag2", "renault", "psa", "cipherlab")),
    ToolGroup("Car & Fobs", listOf("carclone", "pandora", "siggen", "freq")),
    ToolGroup("Wi-Fi · Attack", listOf("marauder", "glitch", "valkyriewps", "blespam", "portal")),
    ToolGroup("Wi-Fi · WPS & WPA", listOf("pixiewps", "wpsbrute", "wificrack", "handmgr", "wardrive")),
    ToolGroup("Counter-Surveillance", listOf("survsweep", "tetra", "bletrack", "metaglasses", "eviltwin", "magfind", "ultrasonic")),
    ToolGroup("Wi-Fi · Defense", listOf("netguard", "wifiaudit")),
    ToolGroup("Assessment", listOf("detcheck", "attackmap", "report")),
    ToolGroup("Recon & Analysis", listOf("band", "subghzviewer", "wifianalyze", "lanscan", "bleexplore", "beacon", "services", "nettools", "gps", "bleadv")),
    ToolGroup("NFC · Read Cards & Tags", listOf("tagid", "mifare", "emv", "desfire", "felica", "epassport", "ntagtools", "nfclog", "apdu")),
    ToolGroup("NFC · Write / Clone / Emulate", listOf("nfcwrite", "ntagclone", "nfcv", "tagmaker", "chameleon", "evilrelay")),
    ToolGroup("Utilities", listOf("hashtool", "http", "totp", "subnet", "pwgen", "aes")),
    ToolGroup("Flipper Control", listOf("remote", "launcher", "hue", "capsound")),
    ToolGroup("Files & Device", listOf("files", "backup", "inventory", "history", "fwupdate", "diag")),
    // Hidden unless running on a NetHunter phone (rooted + Kali chroot). See NhGroupIds.
    ToolGroup("NetHunter · Recon", listOf("nhnmap", "nhsmb", "nhdns", "nhsnmp", "nhbcap")),
    ToolGroup("NetHunter · Web", listOf("nhweb", "nhdirb", "nhsqlmap", "nhwpscan", "nhnuclei", "nhmitm")),
    ToolGroup("NetHunter · Creds & AD", listOf("nhresponder", "nhhydra", "nhnxc", "nhbh", "nhjohn")),
    ToolGroup("NetHunter · Exploit", listOf("nhmsfvenom", "nhsploit", "nhmsf", "nhlisten", "nhhttp")),
    ToolGroup("NetHunter · Pivot & Capture", listOf("nhpivot", "nhpcap")),
    ToolGroup("NetHunter · System", listOf("nhloot", "nhdisk", "nhwl", "nhconsole", "nhhid")),
)

/** Stable per-tool accent: every tool inherits its category's colour, so a tile keeps the same
 *  colour whether it's shown in its group page or in search results. */
val toolAccentById: Map<String, Color> = buildMap {
    groups.forEachIndexed { i, g -> g.ids.forEach { put(it, Valkyrie.accent(i)) } }
}

/** Tool ids that only make sense on a NetHunter phone — the groups hide without root+chroot. */
val NhGroupIds = setOf(
    "nhnmap", "nhsmb", "nhdns", "nhsnmp", "nhbcap", "nhweb", "nhdirb", "nhsqlmap", "nhwpscan",
    "nhnuclei", "nhmitm", "nhresponder", "nhhydra", "nhnxc", "nhbh", "nhjohn",
    "nhmsfvenom", "nhsploit", "nhmsf", "nhlisten", "nhhttp", "nhpivot", "nhpcap",
    "nhloot", "nhdisk", "nhwl", "nhconsole", "nhhid",
)

@Composable
fun ToolsScreen(fle: FlipperBle, openTarget: String?, onOpenTarget: (String) -> Unit, onClose: () -> Unit) {
    // System back closes an open tool sub-screen instead of exiting the app.
    BackHandler(enabled = openTarget != null) { onClose() }
    if (openTarget == "deck") {
        CommandDeckScreen(onOpenTarget, onClose); return
    }
    if (openTarget == "targets") {
        TargetsScreen(onClose); return
    }
    if (openTarget == "deckreport") {
        DeckReportScreen(onClose); return
    }
    if (openTarget == "playbooks") {
        PlaybookScreen(onOpenTarget, onClose); return
    }
    if (openTarget == "loot") {
        LootScreen(onClose); return
    }
    if (openTarget == "payload") {
        PayloadScreen(onClose); return
    }
    if (openTarget == "recon") {
        ReconScreen(onClose); return
    }
    if (openTarget == "badusb") {
        BadUsbScreen(onClose); return
    }
    if (openTarget == "mitm") {
        MitmScreen(onClose); return
    }
    if (openTarget == "qr") {
        QrScreen(onClose); return
    }
    if (openTarget == "hitag2") {
        Hitag2OffloadScreen(fle, onClose); return
    }
    if (openTarget == "renault") {
        RenaultSeedScreen(onClose); return
    }
    if (openTarget == "keeloq") {
        KeeLoqCrackScreen(onClose); return
    }
    if (openTarget == "cipherlab") {
        CipherLabScreen(onClose); return
    }
    if (openTarget == "siggen") {
        SignalGenScreen(onClose); return
    }
    if (openTarget == "freq") {
        FreqAnalyzerScreen(onClose); return
    }
    if (openTarget == "capsound") {
        CaptureSoundScreen(fle, onClose); return
    }
    if (openTarget == "band") {
        BandAnalyzerScreen(onClose); return
    }
    if (openTarget == "wificrack") {
        WifiCrackScreen(onClose); return
    }
    if (openTarget == "handmgr") {
        HandshakeMgrScreen(onClose); return
    }
    if (openTarget == "lanscan") {
        LanScanScreen(onClose); return
    }
    if (openTarget == "bleexplore") {
        BleGattScreen(onClose); return
    }
    if (openTarget == "marauder") {
        MarauderScreen(onClose); return
    }
    if (openTarget == "glitch") {
        PwnagotchiScreen(onClose); return
    }
    if (openTarget == "valkyriewps") {
        ValkyrieWpsScreen(onClose); return
    }
    if (openTarget == "wardrive") {
        WardriveScreen(onClose); return
    }
    if (openTarget == "eviltwin") {
        EvilTwinScreen(onClose); return
    }
    if (openTarget == "survsweep") {
        SurvSweepScreen(onClose); return
    }
    if (openTarget == "tetra") {
        TetraWatchScreen(onClose); return
    }
    if (openTarget == "magfind") {
        MagFinderScreen(onClose); return
    }
    if (openTarget == "nettools") {
        NetToolsScreen(onClose); return
    }
    if (openTarget == "beacon") {
        BeaconScreen(onClose); return
    }
    if (openTarget == "wifianalyze") {
        WifiAnalyzerScreen(onClose); return
    }
    if (openTarget == "gps") {
        GpsScreen(onClose); return
    }
    if (openTarget == "bleadv") {
        BleAdvertiserScreen(onClose); return
    }
    if (openTarget == "hashtool") {
        HashToolScreen(onClose); return
    }
    if (openTarget == "http") {
        HttpClientScreen(onClose); return
    }
    if (openTarget == "totp") {
        TotpScreen(onClose); return
    }
    if (openTarget == "subnet") {
        SubnetScreen(onClose); return
    }
    if (openTarget == "pwgen") {
        PasswordGenScreen(onClose); return
    }
    if (openTarget == "aes") {
        AesCryptoScreen(onClose); return
    }
    if (openTarget == "ultrasonic") {
        UltrasonicScreen(onClose); return
    }
    if (openTarget == "tagid") {
        TagIdentifyScreen(onClose); return
    }
    if (openTarget == "nfcwrite") {
        NfcWriteScreen(onClose); return
    }
    if (openTarget == "mifare") {
        MifareScreen(onClose); return
    }
    if (openTarget == "emv") {
        EmvScreen(onClose); return
    }
    if (openTarget == "desfire") {
        DesfireScreen(onClose); return
    }
    if (openTarget == "ntagclone") {
        NtagCloneScreen(onClose); return
    }
    if (openTarget == "felica") {
        FelicaScreen(onClose); return
    }
    if (openTarget == "nfcv") {
        NfcVScreen(onClose); return
    }
    if (openTarget == "nfclog") {
        NfcLogScreen(onClose); return
    }
    if (openTarget == "apdu") {
        ApduConsoleScreen(onClose); return
    }
    if (openTarget == "evilrelay") {
        EvilRelayScreen(onClose); return
    }
    if (openTarget == "ntagtools") {
        NtagToolsScreen(onClose); return
    }
    if (openTarget == "epassport") {
        EpassportScreen(onClose); return
    }
    if (openTarget == "bletrack") {
        BleTrackerScreen(onClose); return
    }
    if (openTarget == "metaglasses") {
        MetaGlassesScreen(onClose); return
    }
    if (openTarget == "detcheck") {
        DetectionCheckScreen(onClose); return
    }
    if (openTarget == "netguard") {
        NetworkGuardScreen(onClose); return
    }
    if (openTarget == "wifiaudit") {
        WifiAuditScreen(onClose); return
    }
    if (openTarget == "blespam") {
        BleSpamScreen(onClose); return
    }
    if (openTarget == "portal") {
        CaptivePortalScreen(onClose); return
    }
    if (openTarget == "pixiewps") {
        PixiewpsScreen(onClose); return
    }
    if (openTarget == "wpsbrute") {
        WpsBruteScreen(onClose); return
    }
    if (openTarget == "attackmap") {
        AttackMapScreen(onClose); return
    }
    if (openTarget == "report") {
        EngagementReportScreen(onClose); return
    }
    if (openTarget == "services") {
        ServiceScreen(onClose); return
    }
    if (openTarget == "remote") {
        RemoteScreen(fle, onClose); return
    }
    if (openTarget == "subghzviewer") {
        SubGhzViewerScreen(fle, onClose); return
    }
    if (openTarget == "hue" && BuildConfig.PRIVATE_BUILD) {
        HueScreen(onClose); return
    }
    if (openTarget == "chameleon") {
        ChameleonScreen(onClose); return
    }
    if (openTarget == "pandora") {
        PandoraScreen(onClose); return
    }
    if (openTarget == "carclone") {
        CarCloneScreen(onClose); return
    }
    if (openTarget == "psa") {
        PsaScreen(onClose); return
    }
    if (openTarget == "tagmaker") {
        TagMakerScreen(onClose); return
    }
    if (openTarget == "launcher") {
        FlipperLauncherScreen(onClose); return
    }
    if (openTarget == "fwupdate") {
        FwUpdateScreen(onClose); return
    }
    if (openTarget == "history") {
        HistoryScreen(onClose); return
    }
    if (openTarget == "inventory") {
        InventoryScreen(onClose); return
    }
    if (openTarget == "backup") {
        BackupScreen(onClose); return
    }
    if (openTarget == "files") {
        FileManagerScreen(onClose); return
    }
    if (openTarget == "diag") {
        DiagnosticsScreen(onClose); return
    }
    if (openTarget == "nhbcap") {
        NhBettercapScreen(onClose); return
    }
    if (openTarget == "nhconsole") {
        NhConsoleScreen(onClose); return
    }
    if (openTarget == "nhhid") {
        NhHidScreen(onClose); return
    }
    if (openTarget == "nhnmap") { NhNmapScreen(onClose); return }
    if (openTarget == "nhsmb") { NhSmbScreen(onClose); return }
    if (openTarget == "nhdns") { NhDnsScreen(onClose); return }
    if (openTarget == "nhweb") { NhWebScreen(onClose); return }
    if (openTarget == "nhdirb") { NhDirbScreen(onClose); return }
    if (openTarget == "nhsqlmap") { NhSqlmapScreen(onClose); return }
    if (openTarget == "nhwpscan") { NhWpscanScreen(onClose); return }
    if (openTarget == "nhresponder") { NhResponderScreen(onClose); return }
    if (openTarget == "nhhydra") { NhHydraScreen(onClose); return }
    if (openTarget == "nhmsfvenom") { NhMsfvenomScreen(onClose); return }
    if (openTarget == "nhsploit") { NhSploitScreen(onClose); return }
    if (openTarget == "nhmsf") { NhMsfScreen(onClose); return }
    if (openTarget == "nhlisten") { NhListenScreen(onClose); return }
    if (openTarget == "nhhttp") { NhHttpSrvScreen(onClose); return }
    if (openTarget == "nhjohn") { NhJohnScreen(onClose); return }
    if (openTarget == "nhnxc") { NhNxcScreen(onClose); return }
    if (openTarget == "nhbh") { NhBloodhoundScreen(onClose); return }
    if (openTarget == "nhnuclei") { NhNucleiScreen(onClose); return }
    if (openTarget == "nhmitm") { NhMitmScreen(onClose); return }
    if (openTarget == "nhsnmp") { NhSnmpScreen(onClose); return }
    if (openTarget == "nhpivot") { NhPivotScreen(onClose); return }
    if (openTarget == "nhpcap") { NhPcapScreen(onClose); return }
    if (openTarget == "nhloot") { NhLootScreen(onClose); return }
    if (openTarget == "nhdisk") { NhDiskScreen(onClose); return }
    if (openTarget == "nhwl") { NhWordlistsScreen(onClose); return }

    // NetHunter group visibility: probing root/chroot shells out, so do it off the main thread
    // once and gate the group on the result (plus PRIVATE_BUILD — never in a release APK).
    var nhOk by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (BuildConfig.PRIVATE_BUILD) nhOk = withContext(Dispatchers.IO) { NetHunter.rootable() }
    }
    var query by remember { mutableStateOf("") }
    val q = query.trim().lowercase()

    // Groups that actually have visible tiles in this build (Hue etc. hidden in the public build).
    val visGroups = remember(nhOk) {
        groups.mapNotNull { g ->
            // NetHunter tools only appear on a detected NetHunter phone.
            if (g.ids.any { it in NhGroupIds } && !nhOk) return@mapNotNull null
            val gt = g.ids.mapNotNull { toolById[it] }.filter { it.id != "hue" || BuildConfig.PRIVATE_BUILD }
            if (gt.isEmpty()) null else g to gt
        }
    }

    Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 2.dp)) {
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            placeholder = { Text("Search tools", fontSize = 12.sp) },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            textStyle = TextStyle(fontFamily = ValkyrieMono, fontSize = 13.sp),
        )
        Spacer(Modifier.height(12.dp))
        if (q.isEmpty()) {
            // One swipeable PAGE per category: swipe left/right to change page, or tap a chip in the
            // category strip. Each page scrolls its own 2-col grid independently.
            val pagerState = androidx.compose.foundation.pager.rememberPagerState { visGroups.size }
            val tabScope = rememberCoroutineScope()

            // Category strip — horizontally scrollable, current page highlighted, auto-centres on swipe.
            val stripScroll = rememberScrollState()
            LaunchedEffect(pagerState.currentPage) {
                // nudge the selected chip into view as you swipe
                stripScroll.animateScrollTo((pagerState.currentPage * 112).coerceAtMost(stripScroll.maxValue))
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(stripScroll), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                visGroups.forEachIndexed { i, (g, _) ->
                    val sel = i == pagerState.currentPage
                    Box(
                        Modifier.clip(RoundedCornerShape(9.dp))
                            .background(if (sel) Valkyrie.amberDim else Valkyrie.surface2)
                            .border(1.dp, if (sel) Valkyrie.amber else Valkyrie.line, RoundedCornerShape(9.dp))
                            .clickable { tabScope.launch { pagerState.animateScrollToPage(i) } }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Text(g.name, color = if (sel) Valkyrie.amber else Valkyrie.muted,
                            fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            // page dots
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Text("${pagerState.currentPage + 1} / ${visGroups.size}", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.sp)
            }
            Spacer(Modifier.height(8.dp))
            androidx.compose.foundation.pager.HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxWidth().weight(1f),
                pageSpacing = 16.dp,
                verticalAlignment = Alignment.Top,
            ) { page ->
                val (g, gt) = visGroups[page]
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    Eyebrow(g.name.uppercase())
                    gt.chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                            row.forEach { t -> ToolCard(t, Modifier.weight(1f), toolAccentById[t.id] ?: Valkyrie.amber) { onOpenTarget(t.id) } }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        } else {
            val hits = tools.filter {
                (it.id != "hue" || BuildConfig.PRIVATE_BUILD) && (it.id !in NhGroupIds || nhOk) &&
                    (q in it.name.lowercase() || q in it.desc.lowercase())
            }
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                if (hits.isEmpty()) Text("No tools match “$query”.", color = Valkyrie.muted, fontSize = 12.sp)
                hits.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                        row.forEach { t -> ToolCard(t, Modifier.weight(1f), toolAccentById[t.id] ?: Valkyrie.amber) { onOpenTarget(t.id) } }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolCard(t: Tool, modifier: Modifier = Modifier, accent: Color = Valkyrie.amber, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier.clip(shape)
            .background(Brush.verticalGradient(listOf(Valkyrie.surface2, Valkyrie.surface)))
            .drawBehind {
                // raised top-edge light + a per-category accent tab, matching ValkyrieCard
                val r = 16.dp.toPx()
                drawLine(Valkyrie.edgeHi, Offset(r, 0.6f), Offset(size.width - r, 0.6f), 1.2f)
                drawLine(Valkyrie.edgeLo, Offset(r, size.height - 0.6f), Offset(size.width - r, size.height - 0.6f), 1.2f)
                drawLine(accent, Offset(14.dp.toPx(), 0.9f), Offset(40.dp.toPx(), 0.9f), 2.4f)
            }
            .border(1.dp, Valkyrie.line, shape)
            .pressable { onClick() }
    ) {
        Column(Modifier.padding(14.dp).heightIn(min = 118.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // recessed, screen-dark icon chip rimmed in the category accent — reads like a panel key
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(9.dp))
                    .background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.14f), Valkyrie.screen)))
                    .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(9.dp)),
                    contentAlignment = Alignment.Center) {
                    Icon(t.icon, null, tint = accent, modifier = Modifier.size(19.dp))
                }
                Spacer(Modifier.weight(1f))
                Icon(androidx.compose.material.icons.Icons.Filled.ChevronRight, null,
                    tint = Valkyrie.faint, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.weight(1f))
            Text(t.name, color = Valkyrie.fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(t.desc, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp)
        }
    }
}

/* ---------------- Hitag2 guess-and-determine offload (the feature) ---------------- */
private enum class Phase { IDLE, SOLVE, DONE, FAILED }

data class SatTrace(val name: String, val btn: Int, val ctrl: Int, val hop: Long)

@Composable
private fun Hitag2OffloadScreen(fle: FlipperBle, onClose: () -> Unit) {
    // Frame source, in priority: (1) saved Fiat V1 .subs the user loaded + picked a fob from,
    // (2) a live BLE offload job, (3) a baked-in SAMPLE set so the engine can be exercised standalone.
    val scope = rememberCoroutineScope()
    val job = fle.incoming
    var loaded by remember { mutableStateOf<List<FiatCaptures.Frame>?>(null) } // all parsed saved frames
    var chosenUid by remember { mutableStateOf<Long?>(null) }                  // the fob (UID) the user picked
    var loadStatus by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var syncStatus by remember { mutableStateOf<String?>(null) }
    var syncing by remember { mutableStateOf(false) }
    var exportStatus by remember { mutableStateOf<String?>(null) }
    var crackingAll by remember { mutableStateOf(false) }
    var crackAllStatus by remember { mutableStateOf<String?>(null) }
    // Bumped on delete to re-read the saved-keys list from disk.
    var savedRefresh by remember { mutableIntStateOf(0) }
    val groups = loaded?.groupBy { it.uid } ?: emptyMap()

    val demoTraces = remember {
        listOf(
            SatTrace("Great_kot", 2, 345, 0xE1371615L),
            SatTrace("Big_sidorovich", 4, 347, 0xE0F4918EL),
            SatTrace("Liquid_juzyk", 1, 346, 0xE3F649B1L),
            SatTrace("Ooo", 2, 343, 0xE1E3A735L),
        )
    }
    val traces = remember(chosenUid, job, loaded) {
        when {
            chosenUid != null -> (loaded?.filter { it.uid == chosenUid } ?: emptyList())
                .map { SatTrace(it.name, it.btn, it.ctrl, it.hop) }
            loaded != null -> emptyList() // loaded several fobs — waiting for the user to pick one above
            job != null -> List(job.btn.size) { i ->
                SatTrace("frame ${i + 1}", job.btn[i], job.ctrl[i], job.hop[i] and 0xFFFFFFFFL)
            }
            else -> demoTraces
        }
    }
    val uid = chosenUid ?: job?.uid ?: 0x75E1D628L
    val isDemo = chosenUid == null && job == null && loaded == null
    // The user must PICK which captured frames go into the crack — no blind auto-crack.
    val picked = remember(traces) { androidx.compose.runtime.mutableStateListOf<Int>() }
    fun toggle(i: Int) { if (i in picked) picked.remove(i) else picked.add(i) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // A car already in the recovered-key store needs only ONE fresh frame (confirm + apply),
    // not two. Recomputed when the result changes so a just-recovered key enables 1-frame re-runs.
    val cachedKeyPresent = remember(uid, CrackState.done) {
        RecoveredKeyStore.find(RecoveredKeyStore.load(ctx), uid) != null
    }

    fun loadSaved() {
        if (fle.conn != Conn.CONNECTED) { loadStatus = "Connect the Flipper first."; return }
        loading = true; chosenUid = null; loaded = null; loadStatus = "Scanning the SD (/ext/subghz + subfolders)…"
        // clear a stale finished-crack result so a reload can't render a DONE card against new/empty traces
        if (!CrackState.running) { CrackState.done = false; CrackState.failed = false; CrackState.result = null }
        scope.launch {
            val frames = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                FlipperRf.loadFiatCaptures { scanned, found -> loadStatus = "Scanning SD… $scanned files, $found Fiat so far" }
            }
            loading = false
            when {
                frames == null -> loadStatus = "Couldn't read the Flipper SD (is it connected?)."
                frames.isEmpty() -> loadStatus = "No decoded Fiat V1 captures found on the SD (/ext/subghz + subfolders). On the Flipper, read + Save a Fiat fob first."
                else -> {
                    loaded = frames
                    val g = frames.groupBy { it.uid }
                    loadStatus = "Found ${frames.size} frame(s) across ${g.size} fob(s)."
                    if (g.size == 1) chosenUid = g.keys.first() // one fob → select it
                }
            }
        }
    }
    // Crack EVERY fob in the loaded captures and store each key for instant recovery.
    fun crackAllFobs() {
        val frames = loaded
        if (frames.isNullOrEmpty()) { crackAllStatus = "Load captures first."; return }
        if (crackingAll || CrackState.running) return
        crackingAll = true
        crackAllStatus = "Cracking all fobs…"
        val cores = Runtime.getRuntime().availableProcessors()
        scope.launch {
            val res = FiatBatchCrack.crackAll(
                ctx, frames, cores,
                cancel = { false },
                onFob = { i, total, u, st -> crackAllStatus = "[%d/%d] 0x%08X: %s".format(i, total, u and 0xFFFFFFFFL, st) },
            )
            crackingAll = false
            savedRefresh++
            crackAllStatus = "✓ Recovered ${res.recovered}/${res.total} fob(s) — stored for instant recovery."
        }
    }
    // Push the phone's recovered keys into the Flipper's on-SD Hitag2 dictionary. Read-merge-write
    // mirrors the firmware's per-UID upsert so device-found keys are preserved, not clobbered.
    fun syncKeys() {
        if (fle.conn != Conn.CONNECTED) { syncStatus = "Connect the Flipper first."; return }
        val phoneAbs = RecoveredKeyStore.load(ctx).count { it.absolute && it.key.size == 6 }
        syncing = true; syncStatus = "Syncing keys with the Flipper SD…"
        scope.launch {
            // Two-way: pull device-only keys into the phone store, then push the unified set back.
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val existing = fle.storageRead(RecoveredKeyStore.FIRMWARE_DICT_PATH)?.let { String(it, Charsets.US_ASCII) } ?: ""
                val device = RecoveredKeyStore.importFirmwareDict(existing)
                val before = RecoveredKeyStore.load(ctx)
                val unified = RecoveredKeyStore.addMissing(before, device)
                val pulled = unified.size - before.size
                if (pulled > 0) RecoveredKeyStore.save(ctx, unified)
                val merged = RecoveredKeyStore.mergeFirmwareDict(existing, unified)
                val ok = fle.storageWrite(RecoveredKeyStore.FIRMWARE_DICT_PATH, merged.toByteArray(Charsets.US_ASCII))
                ok to pulled
            }
            syncing = false
            val (ok, pulled) = res
            syncStatus = if (ok) "✓ Synced — pushed $phoneAbs key(s), pulled $pulled new from the device."
                else "Push failed — is the SD writable?"
        }
    }
    // Export the phone's recovered keys as a Proxmark3 .dic (flat key list) for `lf hitag` on a pm3.
    fun exportProxmark() {
        val recs = RecoveredKeyStore.load(ctx)
        val dict = RecoveredKeyStore.exportProxmarkDict(recs)
        val n = dict.lineSequence().count { it.isNotBlank() && !it.startsWith("#") }
        if (n == 0) { exportStatus = "No absolute keys recovered yet — crack a fob first."; return }
        exportBytes("valkyrie_hitag2.dic", dict.toByteArray(Charsets.US_ASCII))
        exportStatus = "✓ Exported $n key(s) → chameleon/valkyrie_hitag2.dic (Proxmark3 lf hitag)."
    }
    // Phase is derived from the shared CrackState, which lives in the foreground service — so the
    // crack keeps running (and this screen re-binds to it) across navigation, lock, and app switch.
    val phase = when {
        CrackState.running -> Phase.SOLVE
        CrackState.done -> Phase.DONE
        CrackState.failed -> Phase.FAILED
        else -> Phase.IDLE
    }
    val statesScanned = CrackState.states
    val elapsed = CrackState.elapsed
    val result = CrackState.result

    fun startCrack() {
        val sel = traces.filterIndexed { i, _ -> i in picked }
        if (!CrackPolicy.canStart(sel.size, cachedKeyPresent)) return
        CrackService.start(
            ctx, uid,
            sel.map { it.btn }.toIntArray(),
            sel.map { it.ctrl }.toIntArray(),
            sel.map { it.hop }.toLongArray(),
        )
    }
    fun clearResult() { CrackState.done = false; CrackState.failed = false; CrackState.result = null }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Valkyrie.fg, modifier = Modifier.size(22.dp).clickable { fle.incoming = null; onClose() })
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Hitag2 Recover", color = Valkyrie.fg, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("GUESS-AND-DETERMINE · PHONE OFFLOAD", color = Valkyrie.muted, fontFamily = ValkyrieMono,
                    fontSize = 10.sp, letterSpacing = 1.sp)
            }
        }

        // Load decoded Fiat V1 captures from the Flipper SD and pick which fob to crack.
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .border(1.dp, Valkyrie.line2, RoundedCornerShape(14.dp))
                .clickable(enabled = !loading) { loadSaved() }.padding(vertical = 13.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(if (loading) "SCANNING…" else "LOAD SAVED CAPTURES (/ext/subghz)", color = Valkyrie.fg,
                fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 1.sp)
        }
        loadStatus?.let {
            Text(it, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp, lineHeight = 15.sp)
        }
        // Crack every loaded fob at once and store each recovered key (instant recovery thereafter).
        val canCrackAll = (loaded?.isNotEmpty() == true) && !crackingAll && !CrackState.running
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .border(1.dp, if (canCrackAll) Valkyrie.amber else Valkyrie.line2, RoundedCornerShape(14.dp))
                .clickable(enabled = canCrackAll) { crackAllFobs() }.padding(vertical = 13.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (crackingAll) "CRACKING ALL FOBS…" else "CRACK ALL FOBS → STORE",
                color = if (canCrackAll) Valkyrie.amber else Valkyrie.muted,
                fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 1.sp,
            )
        }
        crackAllStatus?.let {
            Text(it, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp, lineHeight = 15.sp)
        }
        // Push phone-recovered keys back to the Flipper's on-SD dictionary (merges, never clobbers).
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .border(1.dp, Valkyrie.line2, RoundedCornerShape(14.dp))
                .clickable(enabled = !syncing) { syncKeys() }.padding(vertical = 13.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(if (syncing) "SYNCING…" else "SYNC KEYS ↔ FLIPPER SD", color = Valkyrie.fg,
                fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 1.sp)
        }
        syncStatus?.let {
            Text(it, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp, lineHeight = 15.sp)
        }
        // Export recovered keys as a Proxmark3 .dic for `lf hitag` on a pm3 (phone-local, no connection).
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .border(1.dp, Valkyrie.line2, RoundedCornerShape(14.dp))
                .clickable { exportProxmark() }.padding(vertical = 13.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("EXPORT PROXMARK3 .dic", color = Valkyrie.fg,
                fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 1.sp)
        }
        exportStatus?.let {
            Text(it, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp, lineHeight = 15.sp)
        }
        // Saved keys on this phone — view what's cached and forget any entry (e.g. a test fob).
        val savedKeys = remember(savedRefresh) { RecoveredKeyStore.load(ctx) }
        if (savedKeys.isNotEmpty()) {
            ValkyrieCard {
                Column {
                    Eyebrow("Saved keys (${savedKeys.size})")
                    Spacer(Modifier.height(8.dp))
                    savedKeys.forEachIndexed { i, r ->
                        val keyHex = r.key.joinToString("") { "%02X".format(it) }
                        val kind = if (r.absolute) "absolute · epoch ${r.epoch}" else "clone · btn ${r.f0btn} cnt ${r.f0ctrl}"
                        val age = when {
                            r.ts <= 0L -> ""
                            else -> {
                                val d = (System.currentTimeMillis() - r.ts).coerceAtLeast(0L)
                                val h = d / 3_600_000L
                                " · " + when {
                                    h >= 48 -> "${h / 24}d ago"
                                    h >= 1 -> "${h}h ago"
                                    else -> "${d / 60_000L}m ago"
                                }
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 7.dp, horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("0x%08X".format(r.uid and 0xFFFFFFFFL), color = Valkyrie.fg,
                                    fontFamily = ValkyrieMono, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("$keyHex · $kind$age", color = Valkyrie.muted,
                                    fontFamily = ValkyrieMono, fontSize = 10.sp, lineHeight = 14.sp)
                            }
                            Text("FORGET", color = Valkyrie.amber, fontFamily = ValkyrieMono,
                                fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp))
                                    .clickable { RecoveredKeyStore.forget(ctx, r.uid); savedRefresh++ }
                                    .padding(horizontal = 10.dp, vertical = 6.dp))
                        }
                        if (i < savedKeys.lastIndex)
                            Box(Modifier.fillMaxWidth().height(1.dp).background(Valkyrie.line2))
                    }
                }
            }
        }
        if (groups.size > 1) {
            ValkyrieCard {
                Column {
                    Eyebrow("Pick a fob")
                    Spacer(Modifier.height(8.dp))
                    groups.forEach { (u, fr) ->
                        val sel = u == chosenUid
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { chosenUid = u }
                                .padding(vertical = 9.dp, horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("0x%08X".format(u), color = if (sel) Valkyrie.amber else Valkyrie.fg, fontFamily = ValkyrieMono,
                                fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text("${fr.size} frames", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp)
                            if (sel) { Spacer(Modifier.width(8.dp)); Text("✓", color = Valkyrie.amber, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
        }

        ValkyrieCard {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Eyebrow("Capture set")
                    Spacer(Modifier.weight(1f))
                    if (isDemo) Text("SAMPLE", color = Valkyrie.violet, fontFamily = ValkyrieMono, fontSize = 9.sp, letterSpacing = 1.sp)
                }
                Spacer(Modifier.height(6.dp))
                Text("Tap to pick which frames to crack — need at least 2.", color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.sp)
                Spacer(Modifier.height(10.dp))
                Row {
                    Text("UID", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 12.sp)
                    Spacer(Modifier.width(10.dp))
                    Text("0x%08X".format(uid), color = Valkyrie.amber, fontFamily = ValkyrieMono, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text("${picked.size}/${traces.size} picked", color = if (CrackPolicy.canStart(picked.size, cachedKeyPresent)) Valkyrie.live else Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 12.sp)
                }
                Spacer(Modifier.height(8.dp))
                traces.forEachIndexed { i, tr ->
                    val sel = i in picked
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { toggle(i) }
                            .padding(vertical = 8.dp, horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(18.dp).clip(RoundedCornerShape(5.dp))
                                .background(if (sel) Valkyrie.amber else Valkyrie.surface2)
                                .border(1.dp, if (sel) Valkyrie.amber else Valkyrie.line2, RoundedCornerShape(5.dp)),
                            contentAlignment = Alignment.Center,
                        ) { if (sel) Text("✓", color = Valkyrie.amberInk, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                        Spacer(Modifier.width(10.dp))
                        Text(tr.name, color = Valkyrie.fg, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1)
                        Text("btn %d · ctrl %d · %08X".format(tr.btn, tr.ctrl, tr.hop),
                            color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp)
                    }
                }
            }
        }

        when (phase) {
            Phase.DONE -> traces.getOrNull(0)?.let { t ->
                ResultCard(uid, result, t, elapsed) {
                    if (fle.conn == Conn.CONNECTED) fle.sendResult(true, result)
                }
            }
            Phase.FAILED -> ValkyrieCard(border = Valkyrie.crit.copy(alpha = 0.5f)) {
                Column {
                    Text("No key found", color = Valkyrie.crit, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (NativeSolver.available) "The captures may have bit errors, or they aren’t all from one fob. Need ≥2 clean same-UID frames."
                        else "Native solver unavailable on this device.",
                        color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    CrackButton("TRY AGAIN") { clearResult(); startCrack() }
                }
            }
            Phase.SOLVE -> {
                SolveCard(statesScanned, elapsed)
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .border(1.dp, Valkyrie.line2, RoundedCornerShape(14.dp))
                        .clickable { CrackService.cancel(ctx) }.padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("CANCEL", color = Valkyrie.muted, fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 1.sp) }
                Text(
                    "Runs in the background — you can leave this screen, lock the phone, or use other apps.",
                    color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 11.sp,
                )
            }
            else -> {
                val ready = CrackPolicy.canStart(picked.size, cachedKeyPresent)
                val label = when {
                    !ready -> "PICK AT LEAST ${CrackPolicy.minFrames(cachedKeyPresent)} FRAME" + if (CrackPolicy.minFrames(cachedKeyPresent) > 1) "S" else ""
                    cachedKeyPresent && picked.size == 1 -> "CONFIRM STORED KEY · 1 FRAME"
                    else -> "CRACK ${picked.size} FRAMES ON PHONE"
                }
                CrackButton(label, enabled = ready) {
                    clearResult(); startCrack()
                }
            }
        }
    }
}

@Composable
private fun SolveCard(states: Long, elapsed: Int) {
    val t = rememberInfiniteTransition(label = "solve")
    val f by t.animateFloat(0.14f, 0.92f, infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "bar")
    val dictPhase = CrackState.phaseDict
    ValkyrieCard(border = Valkyrie.violet.copy(alpha = 0.42f)) {
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Cracking on phone…", color = Valkyrie.fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Pill(if (dictPhase) "Dict" else "Solve", Valkyrie.violet, Valkyrie.violetDim, dot = true)
            }
            Spacer(Modifier.height(12.dp))
            GradientBar(f)
            Spacer(Modifier.height(9.dp))
            Row(Modifier.fillMaxWidth()) {
                Text((if (dictPhase) "dictionary · " else "state recovery · ") + "${elapsed}s",
                    color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp)
                Spacer(Modifier.weight(1f))
                Text((if (dictPhase) "%,d keys×epochs" else "%,d states").format(states),
                    color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun CrackButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val base = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
    val shaped = if (enabled) base.background(Valkyrie.gradient()).clickable { onClick() } else base.background(Valkyrie.surface2)
    Box(shaped.padding(vertical = 15.dp), contentAlignment = Alignment.Center) {
        Text(label, color = if (enabled) Valkyrie.amberInk else Valkyrie.muted, fontWeight = FontWeight.Bold, fontSize = 14.sp, letterSpacing = 1.sp)
    }
}

@Composable
private fun ResultCard(uid: Long, key: ByteArray?, f0: SatTrace, elapsed: Int, onSend: () -> Unit) {
    val absolute = CrackState.absoluteKey
    val method = CrackState.method
    val verify = CrackState.verify
    val codes = CrackState.predictedCodes
    val k4 = key?.getOrNull(0)?.toInt()?.and(0xFF) ?: 0
    val k5 = key?.getOrNull(1)?.toInt()?.and(0xFF) ?: 0
    val cloneHi = ((key?.getOrNull(2)?.toInt()?.and(0xFF) ?: 0) shl 8) or (key?.getOrNull(3)?.toInt()?.and(0xFF) ?: 0)
    val cloneLo = ((key?.getOrNull(4)?.toInt()?.and(0xFF) ?: 0) shl 8) or (key?.getOrNull(5)?.toInt()?.and(0xFF) ?: 0)
    val txScope = rememberCoroutineScope()
    val txConnected = FlipperRf.connected
    var fiatVariant by remember { mutableStateOf("B") }
    var fiatPreset by remember { mutableIntStateOf(FlipperRf.AM650) }
    var txBusy by remember { mutableStateOf(false) }
    var txStatus by remember { mutableStateOf("") }
    fun txFiat(c: Int, h: Long) {
        if (!txConnected) { txStatus = "Connect the Flipper (Device tab) to transmit."; return }
        txBusy = true; txStatus = "Rendering & transmitting ctrl $c…"
        txScope.launch {
            val pstr = when (fiatPreset) {
                FlipperRf.AM270 -> "FuriHalSubGhzPresetOok270Async"
                FlipperRf.FM238 -> "FuriHalSubGhzPreset2FSKDev238Async"
                FlipperRf.FM476 -> "FuriHalSubGhzPreset2FSKDev476Async"
                else -> "FuriHalSubGhzPresetOok650Async"
            }
            val sub = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                ArkeEngine.Fiat.renderSub(uid.toInt(), f0.btn, c, h, fiatVariant, 433920000, pstr)
            }
            if (sub == null) { txStatus = "Render failed."; txBusy = false; return@launch }
            val r = FlipperRf.tx(sub, 433920000, FlipperRf.txDevice, fiatPreset)
            txStatus = if (r.ok) "⚡ Sent ctrl $c (TE-$fiatVariant). No response? try TE-A / AM270." else "TX failed: ${r.label}"
            txBusy = false
        }
    }
    ValkyrieCard(border = Valkyrie.live.copy(alpha = 0.5f)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Shield, null, tint = Valkyrie.live, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(if (absolute) "Absolute key recovered" else "Clone secret recovered",
                    color = Valkyrie.fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Text("${elapsed}s", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 11.sp)
            }
            Spacer(Modifier.height(12.dp))
            KeyRow("UID", "0x%08X".format(uid))
            if (absolute) {
                KeyRow("key (48-bit)", "%02X %02X %02X %02X %02X %02X".format(
                    k4, k5,
                    key?.getOrNull(2)?.toInt()?.and(0xFF) ?: 0, key?.getOrNull(3)?.toInt()?.and(0xFF) ?: 0,
                    key?.getOrNull(4)?.toInt()?.and(0xFF) ?: 0, key?.getOrNull(5)?.toInt()?.and(0xFF) ?: 0))
                KeyRow("epoch", "${CrackState.epoch}")
            } else {
                KeyRow("key high (k4 k5)", "%02X %02X".format(k4, k5))
                KeyRow("clone-low", "%04X %04X".format(cloneHi, cloneLo))
            }
            if (method.isNotEmpty()) KeyRow("method", if (absolute) "dictionary" else "hitag2 bitslice")
            if (verify.isNotEmpty()) KeyRow("verify", verify)
            if (!codes.isNullOrEmpty()) {
                Spacer(Modifier.height(10.dp))
                Eyebrow("Next codes · btn ${f0.btn} · tap TX", Valkyrie.live)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FiatChip("TE-B", fiatVariant == "B") { fiatVariant = "B" }
                    FiatChip("TE-A", fiatVariant == "A") { fiatVariant = "A" }
                    FiatChip("AM650", fiatPreset == FlipperRf.AM650) { fiatPreset = FlipperRf.AM650 }
                    FiatChip("AM270", fiatPreset == FlipperRf.AM270) { fiatPreset = FlipperRf.AM270 }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FiatChip("Int", FlipperRf.txDevice == FlipperRf.DEV_INT) { FlipperRf.txDevice = FlipperRf.DEV_INT }
                    FiatChip("Ext", FlipperRf.txDevice == FlipperRf.DEV_EXT) { FlipperRf.txDevice = FlipperRf.DEV_EXT }
                    FiatChip("Auto", FlipperRf.txDevice == FlipperRf.DEV_AUTO) { FlipperRf.txDevice = FlipperRf.DEV_AUTO }
                }
                Spacer(Modifier.height(6.dp))
                codes.forEach { (c, h) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("ctrl $c", color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text("%08X".format(h), color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.width(10.dp))
                        Text(if (txConnected && !txBusy) "TX →" else "—", color = if (txConnected && !txBusy) Valkyrie.amber else Valkyrie.faint,
                            fontFamily = ValkyrieMono, fontSize = 11.sp, modifier = Modifier.clickable(enabled = txConnected && !txBusy) { txFiat(c, h) })
                    }
                }
                if (txStatus.isNotEmpty()) { Spacer(Modifier.height(6.dp)); Text(txStatus, color = Valkyrie.faint, fontFamily = ValkyrieMono, fontSize = 10.sp, lineHeight = 13.sp) }
            }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Valkyrie.gradient())
                .clickable { onSend() }.padding(vertical = 13.dp), contentAlignment = Alignment.Center) {
                Text("SEND KEY TO VALKYRIE ONE", color = Valkyrie.amberInk, fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 1.sp)
            }
        }
    }
}

@Composable
private fun KeyRow(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(k, color = Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(v, color = Valkyrie.fg, fontFamily = ValkyrieMono, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun FiatChip(label: String, sel: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(8.dp)).background(if (sel) Valkyrie.amber else Valkyrie.surface2)
            .border(1.dp, if (sel) Valkyrie.amber else Valkyrie.line, RoundedCornerShape(8.dp))
            .clickable { onClick() }.padding(horizontal = 10.dp, vertical = 6.dp),
    ) { Text(label, color = if (sel) Valkyrie.amberInk else Valkyrie.muted, fontFamily = ValkyrieMono, fontSize = 10.sp, fontWeight = FontWeight.SemiBold) }
}
