package com.valkyrie.companion

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.DataOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

/**
 * bettercap control panel for the NetHunter edition. Runs bettercap inside the Kali chroot against
 * the phone's JOINED managed Wi-Fi (wlan0) — no monitor mode needed, so it complements the BFFB's
 * 802.11 L2 attacks with L3 work: LAN recon, ARP-spoof MITM, and live sniffing.
 *
 * bettercap is launched headless with its REST API bound to 127.0.0.1. Because a chroot shares the
 * host network namespace, the Android app reaches that loopback directly over HTTP and drives it:
 *   GET  /api/session        → full state (lan.hosts, modules)
 *   POST /api/session {cmd}   → run a bettercap command
 *   GET  /api/events          → recent events
 */
class NhBettercap {
    data class Host(val ip: String, val mac: String, val name: String, val vendor: String)

    var running by mutableStateOf(false); private set
    var status by mutableStateOf("stopped"); private set
    var iface by mutableStateOf("wlan0"); private set
    var probing by mutableStateOf(false); private set
    var sniffing by mutableStateOf(false); private set
    var mitmTarget by mutableStateOf<String?>(null); private set
    val hosts = mutableStateListOf<Host>()
    val events = mutableStateListOf<String>()

    // REST binds to 127.0.0.1 only (loopback), so a fixed local credential is fine and avoids any
    // chance of a generated password mismatching between the eval script and the auth header.
    private val port = 8081
    private val user = "valkyrie"
    private val pass = "valkyrielocal8081"
    private var poll: Job? = null

    private val auth: String get() = "Basic " + Base64.getEncoder().encodeToString("$user:$pass".toByteArray())

    // ---- HTTP to the local bettercap REST ----

    // Always on IO — HttpURLConnection on the Main thread throws NetworkOnMainThreadException.
    private suspend fun http(method: String, path: String, body: String?): Pair<Int, String> = withContext(Dispatchers.IO) {
        runCatching {
            val c = (URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection).apply {
                requestMethod = method
                setRequestProperty("Authorization", auth)
                connectTimeout = 3000; readTimeout = 5000
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    DataOutputStream(outputStream).use { it.write(body.toByteArray()) }
                }
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            code to text
        }.getOrElse { -1 to (it.message ?: "http error") }
    }

    /** Run a raw bettercap command through the REST API. */
    suspend fun cmd(c: String): String {
        val (code, body) = http("POST", "/api/session", JSONObject().put("cmd", c).toString())
        return if (code in 200..299) "ok: $c" else "err($code): ${body.take(120)}"
    }

    // ---- lifecycle ----

    fun start(scope: CoroutineScope, onIface: String) {
        if (running) return
        iface = onIface
        running = true; status = "launching bettercap on $onIface…"
        hosts.clear(); events.clear()
        poll = scope.launch {
          try {
            // launch headless with REST API on loopback + initial recon
            val evalScript = listOf(
                "set api.rest.address 127.0.0.1",
                "set api.rest.port $port",
                "set api.rest.username $user",
                "set api.rest.password $pass",
                "api.rest on",
                "net.probe on",
            ).joinToString("; ")
            // The backgrounded bettercap keeps the su stdout pipe open, so the launching nh() call
            // never returns (rawSu reads to EOF). So we DON'T await it — fire it as a detached job
            // that blocks harmlessly until bettercap is killed in stop(), and poll the REST directly.
            launch(Dispatchers.IO) {
                NetHunter.nh(
                    "pkill -9 bettercap 2>/dev/null; sleep 1; cd /root && " +
                        "exec bettercap -iface $onIface -no-colors -eval ${NetHunter.shq(evalScript)} " +
                        ">/tmp/bettercap.log 2>&1"
                )
            }
            probing = true
            status = "launched — waiting for REST…"

            // wait for the REST server to come up
            var up = false
            for (i in 0 until 12) {
                delay(1000)
                if (!running) return@launch
                val (code, _) = http("GET", "/api/session", null)
                if (code in 200..299) { up = true; break }
                status = "waiting for bettercap REST… (${i + 1})"
            }
            if (!up) {
                val log = NetHunter.su("tail -5 ${NetHunter.chrootPath()}/tmp/bettercap.log 2>/dev/null").out
                status = "bettercap didn't come up. log:\n${log.take(300)}"
                running = false; return@launch
            }
            status = "running on $onIface — probing LAN"

            // poll session + events
            while (running && isActive) {
                refreshOnce()
                delay(2500)
            }
          } catch (e: kotlinx.coroutines.CancellationException) {
              throw e
          } catch (e: Throwable) {
              status = "error: ${e.message ?: e.javaClass.simpleName}"; running = false
          }
        }
    }

    private suspend fun refreshOnce() = withContext(Dispatchers.IO) {
        http("GET", "/api/session", null).let { (code, body) ->
            if (code in 200..299) runCatching {
                val o = JSONObject(body)
                // modules → running flags
                o.optJSONArray("modules")?.let { mods ->
                    for (i in 0 until mods.length()) {
                        val m = mods.getJSONObject(i)
                        when (m.optString("name")) {
                            "net.sniff" -> sniffing = m.optBoolean("running")
                            "net.probe" -> probing = m.optBoolean("running")
                            "arp.spoof" -> if (!m.optBoolean("running")) mitmTarget = null
                        }
                    }
                }
                val lan = o.optJSONObject("lan")?.optJSONArray("hosts")
                if (lan != null) {
                    val parsed = ArrayList<Host>(lan.length())
                    for (i in 0 until lan.length()) {
                        val h = lan.getJSONObject(i)
                        parsed += Host(
                            h.optString("ipv4", h.optString("ip")),
                            h.optString("mac"),
                            h.optString("hostname").ifBlank { h.optString("alias") }.ifBlank { h.optString("name") },
                            h.optString("vendor"),
                        )
                    }
                    hosts.clear(); hosts.addAll(parsed)
                }
            }
        }
        http("GET", "/api/events", null).let { (code, body) ->
            if (code in 200..299) runCatching {
                val arr = org.json.JSONArray(body)
                val lines = ArrayList<String>()
                for (i in maxOf(0, arr.length() - 40) until arr.length()) {
                    val e = arr.getJSONObject(i)
                    val tag = e.optString("tag")
                    val time = e.optString("time").substringAfter('T').take(8)   // HH:MM:SS
                    // bettercap events carry structured `data`, not a message string — build a readable line.
                    val d = e.opt("data")
                    val detail = when {
                        d is JSONObject && d.has("message") -> d.optString("message")
                        d is JSONObject && d.has("ipv4") ->
                            "${d.optString("ipv4")}${d.optString("vendor").let { if (it.isNotBlank()) " ($it)" else "" }}"
                        d is JSONObject && d.has("Host") -> d.optString("Host")
                        d is String -> d
                        else -> d?.toString() ?: ""
                    }
                    lines += "$time [$tag] $detail".take(160)
                }
                events.clear(); events.addAll(lines)
            }
        }
    }

    // ---- actions ----

    fun toggleProbe(scope: CoroutineScope) { scope.launch { cmd(if (probing) "net.probe off" else "net.probe on"); probing = !probing } }
    fun toggleSniff(scope: CoroutineScope) { scope.launch { cmd(if (sniffing) "net.sniff off" else "net.sniff on"); sniffing = !sniffing } }

    /** Start a full-duplex ARP-spoof MITM against one host (and the gateway). */
    fun mitm(scope: CoroutineScope, host: Host) {
        scope.launch {
            cmd("set arp.spoof.fullduplex true")
            cmd("set arp.spoof.targets ${host.ip}")
            cmd("arp.spoof on")
            cmd("net.sniff on")
            mitmTarget = host.ip; sniffing = true
            status = "MITM + sniff on ${host.ip}"
        }
    }

    fun stopMitm(scope: CoroutineScope) { scope.launch { cmd("arp.spoof off"); mitmTarget = null; status = "MITM stopped" } }

    fun refresh(scope: CoroutineScope) { scope.launch { refreshOnce() } }

    fun stop(scope: CoroutineScope) {
        running = false; poll?.cancel(); poll = null
        probing = false; sniffing = false; mitmTarget = null
        status = "stopping…"
        scope.launch {
            runCatching { cmd("arp.spoof off"); cmd("net.sniff off") }
            NetHunter.nh("pkill -9 bettercap 2>/dev/null; true")
            status = "stopped"
        }
    }
}
