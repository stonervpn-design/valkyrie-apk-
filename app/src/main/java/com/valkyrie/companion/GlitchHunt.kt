package com.valkyrie.companion

import android.content.Context
import android.net.wifi.WifiManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The actual pwnagotchi brain for Glitch. When woken it drives the BFFB (over USB-OTG if the board is
 * plugged into the phone, else relayed through a connected Flipper) ON ITS OWN — continuously:
 *   scan both bands → pick the juiciest target (most clients, else strongest) → deauth-assisted capture
 *   window (sniffpmkid -c <ch> -d) → detect the handshake → eat it (level up) → move on.
 * It exposes live, observable state so the valkyrie emotes + the stats tick in real time. No user driving.
 */
class GlitchHunt(private val appCtx: Context) {
    enum class Phase { OFFLINE, CONNECTING, SCANNING, STALKING, STRIKING, LOSING, RESTING }

    companion object { private val CREATURES = arrayOf("slime", "skel", "goblin") }

    var running by mutableStateOf(false); private set
    var phase by mutableStateOf(Phase.OFFLINE); private set
    var status by mutableStateOf("asleep — tap WAKE to hunt"); private set
    var transport by mutableStateOf(""); private set
    var net by mutableIntStateOf(0); private set
    var clients by mutableIntStateOf(0); private set
    var pwndSession by mutableIntStateOf(0); private set
    var targetName by mutableStateOf<String?>(null); private set
    var targetCh by mutableIntStateOf(0); private set
    var enemyKind by mutableStateOf("slime"); private set   // creature skin for the current target
    var enemyTier by mutableIntStateOf(1); private set         // 0 weak..2 boss, by how hard the net is to crack
    var lastHit by mutableStateOf<String?>(null); private set
    var strikeMs by mutableLongStateOf(0L); private set         // when the last handshake was eaten (win burst)
    var loseMs by mutableLongStateOf(0L); private set           // when she was beaten back by an uncrackable net
    var startMs by mutableLongStateOf(0L); private set
    var homeSsid by mutableStateOf<String?>(null); private set   // the network WE are on — NEVER a target (both bands)
    var savedSession by mutableIntStateOf(0); private set           // .pcap files actually pulled to the phone this run

    private var link: MarauderLink? = null
    private var job: Job? = null
    private val aps = LinkedHashMap<String, Marauder.Ap>()
    private val staCount = HashMap<Int, Int>()
    private var curSta = -1
    private var hits = 0
    private var lastCapLabel = ""
    // ---- pcap auto-pull (readfile) state. Written on the serial-reader thread, read by the hunt loop. ----
    @Volatile private var pcapPath: String? = null   // newest .pcap filename Marauder printed (Buffer::createFile)
    @Volatile private var rfActive = false           // between [RF-BEGIN] and [RF-END]
    @Volatile private var rfDone = false
    @Volatile private var rfErr: String? = null
    @Volatile private var rfName: String? = null
    @Volatile private var rfSize = 0L
    @Volatile private var rfCrc: String? = null
    private val rfData = StringBuilder()
    // Channels the home router is currently using. sniffpmkid -c <ch> -d deauths the WHOLE channel, so we
    // must never run it on a channel our own AP sits on — on EITHER band — even when aimed at another SSID.
    private val protectedChannels = HashSet<Int>()

    /** Read the Wi-Fi we're connected to so Glitch never bites the hand that feeds it. Matching by SSID
     *  covers BOTH the 2.4GHz and 5GHz radios of the router (they share one SSID, different BSSIDs); the
     *  live frequency pins the exact channel of the band we're on, and co-SSID scan hits add the other. */
    @Suppress("DEPRECATION")
    private fun readHomeNetwork() {
        homeSsid = null; protectedChannels.clear()
        runCatching {
            val wifi = appCtx.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
            val info = wifi.connectionInfo ?: return
            val ssid = info.ssid?.trim()?.removeSurrounding("\"")?.takeIf {
                it.isNotBlank() && it != "<unknown ssid>" && it != "0x"
            }
            homeSsid = ssid
            freqToChannel(info.frequency)?.let { protectedChannels.add(it) }   // the band we're actively on
        }
    }

    private fun freqToChannel(mhz: Int): Int? = when {
        mhz <= 0 -> null
        mhz == 2484 -> 14
        mhz in 2412..2472 -> (mhz - 2407) / 5
        mhz in 5160..5885 -> (mhz - 5000) / 5
        mhz in 5955..7115 -> (mhz - 5950) / 5   // Wi-Fi 6E, just in case
        else -> null
    }

    /** True if this AP is our own network, on either band, or shares a channel with it (channel-wide deauth). */
    private fun isProtected(ap: Marauder.Ap): Boolean =
        (homeSsid != null && ap.essid == homeSsid) || ap.channel in protectedChannels

    private fun onLine(line: String) {
        val t = line.trim()
        // ---- readfile transfer framing (must run FIRST so base64 payload never hits the AP parser) ----
        when {
            t.startsWith("[RF-BEGIN ") -> {
                val inner = t.removePrefix("[RF-BEGIN ").removeSuffix("]")
                val sp = inner.lastIndexOf(' ')
                rfName = if (sp > 0) inner.substring(0, sp) else inner
                rfSize = inner.substringAfterLast(' ').toLongOrNull() ?: 0L
                rfData.setLength(0); rfCrc = null; rfErr = null; rfDone = false; rfActive = true
                return
            }
            t.startsWith("[RF-END ") -> { rfCrc = t.removePrefix("[RF-END ").removeSuffix("]").trim(); rfActive = false; rfDone = true; return }
            t.startsWith("[RF-ERR") -> { rfErr = t.removePrefix("[RF-ERR").removeSuffix("]").trim(); rfActive = false; rfDone = true; return }
            rfActive -> { rfData.append(t); return }   // base64 payload line
        }
        // Marauder prints the full capture filename (Buffer::createFile) when it opens a .pcap — remember it.
        if (t.startsWith("/") && t.endsWith(".pcap")) { pcapPath = t; return }

        Marauder.parseAp(line)?.let { ap -> aps[ap.essid + "|" + ap.channel] = ap; net = aps.size }
        val h = Marauder.parseStationHeader(line)
        if (h != null) { curSta = h; staCount[h] = 0 }
        else if (Marauder.isStationRow(line) && curSta >= 0) staCount[curSta] = (staCount[curSta] ?: 0) + 1
        clients = staCount.values.sum()
        Marauder.captureEvent(line)?.let { ev ->
            if (ev != lastCapLabel) {
                lastCapLabel = ev; hits++; pwndSession++; lastHit = ev
                PetState.addPwnd(appCtx) // a REAL handshake feeds Glitch — it levels up live
                phase = Phase.STRIKING; strikeMs = System.currentTimeMillis()
                // Durable, phone-side record of the catch (survives restart, shown in History). The actual
                // .pcap is pulled to the phone right after (pullPcap, over the `readfile` serial command) when
                // the board runs readfile-capable firmware; this metadata row lands immediately regardless.
                val band = if (targetCh >= 15) "5 GHz" else "2.4 GHz"
                HistoryStore.log(
                    kind = "capture",
                    title = "${targetName ?: "nearby AP"} — $ev",
                    summary = "Glitch pwnagotchi · $band · ch $targetCh · via ${transport.ifBlank { "radio" }}",
                )
                HandshakeNotifier.notifyCapture(appCtx, "⚡ Glitch caught one", "$ev — ${targetName ?: "nearby AP"}")
            }
        }
    }

    private suspend fun send(l: MarauderLink, c: String) {
        if (l is MarauderBleLink) l.sendCapturing(c, if (c.startsWith("list") || c.startsWith("scan")) 2600 else 1000)
        else l.send(c)
    }

    /** After a catch, pull the capture file off the board (readfile → framed base64) and save it to the
     *  phone as .pcap + a crackable .22000. Returns the saved basename, or null if the board doesn't
     *  support readfile / the transfer failed. Safe on old firmware: unknown cmd just never emits RF-END. */
    private suspend fun pullPcap(l: MarauderLink, path: String): String? {
        rfDone = false; rfErr = null; rfActive = false; rfData.setLength(0); rfName = null; rfSize = 0L; rfCrc = null
        val cmd = "readfile $path"
        if (l is MarauderBleLink) l.sendCapturing(cmd, 30_000) else l.send(cmd)
        val tEnd = System.currentTimeMillis() + 30_000
        while (running && !rfDone && System.currentTimeMillis() < tEnd) delay(120)
        if (!rfDone || rfErr != null) return null
        return saveCapture(rfName ?: path, rfData.toString(), rfSize, rfCrc)
    }

    private fun saveCapture(name: String, b64: String, size: Long, crcHex: String?): String? = runCatching {
        val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT or android.util.Base64.NO_WRAP)
        if (bytes.isEmpty()) return null
        if (size > 0 && bytes.size.toLong() != size) return null            // truncated transfer
        if (crcHex != null) {                                               // integrity check
            val c = java.util.zip.CRC32(); c.update(bytes)
            if (!c.value.toString(16).padStart(8, '0').equals(crcHex, ignoreCase = true)) return null
        }
        val base = name.substringAfterLast('/').ifBlank { "handshake_${System.currentTimeMillis()}.pcap" }
        val dir = java.io.File(appCtx.getExternalFilesDir(null), "handshakes").apply { mkdirs() }
        val pcapFile = java.io.File(dir, base); pcapFile.writeBytes(bytes)
        val hc = runCatching { Pcap.toHc22000(bytes) }.getOrDefault(emptyList())
        if (hc.isNotEmpty()) java.io.File(dir, base.removeSuffix(".pcap") + ".22000").writeText(hc.joinToString("\n"))
        savedSession++
        HistoryStore.log(
            kind = "capture",
            title = "💾 $base",
            summary = "Pulled to phone · ${bytes.size} B · ${hc.size} crackable hash line(s) · ${pcapFile.absolutePath}",
            payload = hc.joinToString("\n").ifBlank { null }, ext = "22000",
        )
        base
    }.getOrNull()

    private suspend fun connect(): Boolean {
        phase = Phase.CONNECTING; status = "waking the valkyrie…"
        MarauderUsbLink.find(appCtx)?.let { dev ->
            val usb = MarauderUsbLink(appCtx); usb.onLine(::onLine)
            if (usb.ensurePermission(dev)) {
                val r = usb.connect(dev)
                if (usb.connected) { link = usb; transport = "USB"; return true }
                status = r
            } else status = "USB permission denied."
        }
        if (FlipperTransport.active?.connected == true) {
            val ble = MarauderBleLink(); ble.onLine(::onLine)
            link = ble; transport = "Flipper relay"; return true
        }
        if (status.startsWith("waking")) status = "No BFFB — plug it into the phone, or connect the Flipper."
        return false
    }

    fun start(scope: CoroutineScope) {
        if (running) return
        running = true; startMs = System.currentTimeMillis(); pwndSession = 0; hits = 0; savedSession = 0
        aps.clear(); staCount.clear(); net = 0; clients = 0; curSta = -1; lastCapLabel = ""; pcapPath = null
        readHomeNetwork()   // lock in the network we're on so it's never a target (both bands)
        job = scope.launch {
            if (!connect()) { running = false; phase = Phase.OFFLINE; return@launch }
            val l = link!!
            phase = Phase.SCANNING; status = "sniffing the air…"
            send(l, "scanall"); delay(2600)
            var dry = 0
            while (running && isActive) {
                send(l, "list -a"); delay(900); curSta = -1; send(l, "list -s"); delay(900)
                // Our own router shows up on BOTH bands under one SSID — add every channel it occupies to the
                // no-fly list, then never target it or anything sharing its channel (channel-wide deauth).
                homeSsid?.let { hs -> aps.values.forEach { if (it.essid == hs) protectedChannels.add(it.channel) } }
                val huntable = aps.values.filterNot { isProtected(it) }
                val tgt = huntable.filter { (staCount[it.index] ?: 0) > 0 }.maxByOrNull { staCount[it.index] ?: 0 }
                    ?: huntable.maxByOrNull { it.rssi }
                if (tgt == null) {
                    phase = Phase.SCANNING
                    status = if (homeSsid != null) "no targets (shielding ${homeSsid}) — sniffing…" else "no networks yet — sniffing…"
                    delay(1500); continue
                }
                targetName = tgt.essid; targetCh = tgt.channel
                enemyKind = CREATURES[(tgt.essid.hashCode() and 0x7fffffff) % CREATURES.size]
                // enemy by REAL security when the firmware reports it (OPEN→imp, WPA2→beast, WPA3→boss);
                // else fall back to the crackability proxy (5GHz / no clients = harder handshake)
                enemyTier = if (tgt.security.isNotEmpty()) tgt.crackTier
                            else ((if (tgt.channel >= 15) 1 else 0) + (if ((staCount[tgt.index] ?: 0) == 0) 1 else 0)).coerceIn(0, 2)
                phase = Phase.STALKING
                val cls = staCount[tgt.index] ?: 0
                status = "stalking ${tgt.essid} · ch ${tgt.channel}${if (cls > 0) " · $cls client(s)" else ""}"
                // 802.11w PMF-required: the AP ignores plain deauth, so no handshake can EVER be forced.
                // Don't waste 18s blasting futile (and pointless) deauth frames — she meets an unbeatable
                // foe and is repelled on sight. This is the true "she loses the fight" case.
                if (tgt.pmf) {
                    delay(900)
                    dry++; phase = Phase.LOSING; loseMs = System.currentTimeMillis()
                    status = "🛡 ${tgt.essid} is protected (802.11w PMF) — undefeatable, beaten back!"
                    delay(1600)
                    if (dry >= 4) { phase = Phase.RESTING; status = "quiet out here… (zzz)"; delay(1600) }
                    delay(400); continue
                }
                val cmd = "sniffpmkid -c ${tgt.channel} -d"   // channel-pinned deauth + listen (starts on C5 v1.20.0)
                val before = hits
                pcapPath = null   // only pull a file Marauder opens DURING this sniff (not a stale one)
                if (l is MarauderBleLink) {
                    l.sendCapturing(cmd, 18_000); l.sendCapturing(Marauder.STOP, 800)
                } else {
                    l.send(cmd)
                    val tEnd = System.currentTimeMillis() + 18_000
                    while (running && isActive && System.currentTimeMillis() < tEnd) {
                        status = if (hits > before) "⚡ GOT ONE on ${tgt.essid}!"
                                 else "deauthing ${tgt.essid} · listening ch ${tgt.channel}…"
                        delay(500)
                    }
                    l.send(Marauder.STOP); delay(300)
                }
                if (hits > before) {
                    phase = Phase.STRIKING; status = "⚡ handshake off ${tgt.essid}!"
                    // pull the freshly-written .pcap to the phone (readfile); harmless no-op on old firmware
                    val pth = pcapPath
                    if (pth != null) {
                        status = "💾 saving ${pth.substringAfterLast('/')} to phone…"
                        val saved = pullPcap(l, pth)
                        status = if (saved != null) "💾 saved $saved to phone (+ .22000)"
                                 else "⚡ got ${tgt.essid} — .pcap on BFFB SD (phone pull unavailable)"
                    }
                    delay(1300); dry = 0
                }
                else {
                    // couldn't crack it (PMF/WPA3/no clients) → the network beats her back. She LOSES this one.
                    dry++; phase = Phase.LOSING; loseMs = System.currentTimeMillis()
                    status = "⚠ ${tgt.essid} is too strong — beaten back!"
                    delay(1500)
                }
                if (dry >= 4) { phase = Phase.RESTING; status = "quiet out here… (zzz)"; delay(1600) }
                delay(400)
            }
            runCatching { send(l, Marauder.STOP) }
        }
    }

    fun stop(scope: CoroutineScope) {
        running = false; job?.cancel(); job = null
        phase = Phase.OFFLINE; status = "hunt stopped"
        val l = link; link = null
        scope.launch {
            runCatching {
                if (l is MarauderBleLink) l.stopDaemon()
                else (l as? MarauderUsbLink)?.disconnect()
            }
        }
    }

    /** Sprite pose for the current phase. */
    fun pose(): String = when (phase) {
        Phase.STRIKING, Phase.STALKING -> "pounce"
        Phase.SCANNING, Phase.CONNECTING -> "walk"
        Phase.LOSING -> "hurt"
        Phase.RESTING -> "sleep"
        Phase.OFFLINE -> if (running) "sleep" else "sit"
    }

    /** Pwnagotchi-style mood face. */
    fun face(): String = when (phase) {
        Phase.OFFLINE -> "(´-   -`) zzz"
        Phase.CONNECTING -> "(・・;) …"
        Phase.SCANNING -> "(◉ ◡ ◉) sniff sniff"
        Phase.STALKING -> "(⌐■_■) target locked"
        Phase.STRIKING -> "(≧▽≦) GOTCHA!"
        Phase.LOSING -> "(✖╭╮✖) beaten back…"
        Phase.RESTING -> "(=_=) …zzz"
    }
}
