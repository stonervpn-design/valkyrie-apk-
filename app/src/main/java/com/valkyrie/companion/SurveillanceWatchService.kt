package com.valkyrie.companion

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.util.Collections

/**
 * Live state of the background counter-surveillance watch, observed by [SurvSweepScreen] so the UI
 * reflects the service without binding to it.
 */
object SurvWatchState {
    var running by mutableStateOf(false)
    var devicesSeen by mutableIntStateOf(0)
    var lastAlert by mutableStateOf<String?>(null)
    val alerts = mutableStateListOf<String>()   // most-recent-first, capped
    fun pushAlert(s: String) {
        lastAlert = s
        alerts.add(0, s)
        while (alerts.size > 30) alerts.removeAt(alerts.size - 1)
    }
}

/**
 * Keeps watching for watchers while the app is backgrounded or the screen is off: a foreground
 * service that runs the phone's BLE scan continuously and the phone's Wi-Fi scan periodically,
 * classifies each hit via [Surveillance] (+ user-tagged signatures), and fires a high-priority
 * notification the first time a new surveillance device or a tail appears.
 *
 * HONEST SCOPE: background = BLE + Wi-Fi ONLY. The Flipper CC1101 RF sweep (Airwave / 433 / 868)
 * is NOT run here — it needs the Flipper linked over BLE and exclusive loader access, which isn't
 * dependable headless. RF bands stay in the on-screen sweep. Android may also throttle long BLE
 * scans with the screen off (OEM-dependent); this surfaces what it can, it is not a guarantee.
 */
class SurveillanceWatchService : Service() {

    private val sightings = Collections.synchronizedList(ArrayList<BleTracker.Sighting>())
    private val alerted = Collections.synchronizedSet(HashSet<String>())
    @Volatile private var stopScan: (() -> Unit)? = null
    @Volatile private var worker: Thread? = null
    @Volatile private var alive = false
    private val gps by lazy { PhoneGps(this) }
    private var stopGps: (() -> Unit)? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ONGOING, "Surveillance watch", NotificationManager.IMPORTANCE_LOW))
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ALERT, "Surveillance alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                    enableVibration(true); description = "Fires when a new watcher or tail is detected."
                },
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopNow(); return START_NOT_STICKY }
        if (worker != null) return START_STICKY

        alive = true
        SurvWatchState.running = true
        SurvWatchState.alerts.clear(); SurvWatchState.lastAlert = null
        startForegroundCompat(ongoing("Watching — 0 devices", "BLE + Wi-Fi · passive"))

        val ble = BleBandScanner(this)
        val wifi = runCatching { WifiBandScanner(this) }.getOrNull()
        stopGps = runCatching { gps.start { } }.getOrNull()
        stopScan = runCatching {
            ble.startSightings { raw ->
                val loc = gps.last
                sightings.add(BleTracker.Sighting(raw.addr, raw.name, raw.serviceUuids, raw.manufacturerIds, raw.rssi,
                    System.currentTimeMillis(), loc?.latitude, loc?.longitude))
                if (sightings.size > 8000) synchronized(sightings) { while (sightings.size > 8000) sightings.removeAt(0) }
                Surveillance.classifyBle(raw.name, raw.serviceUuids, raw.manufacturerIds, raw.addr, raw.rssi, LearnedStore(this).all(), raw.mfrData, raw.txPower)
                    ?.let { onThreat(it) }
            }
        }.getOrNull()

        worker = Thread {
            while (alive) {
                try {
                    wifi?.requestScan()
                    sleepSteps(6)                                   // let the Wi-Fi scan land
                    val learned = LearnedStore(this).all()
                    wifi?.auditRows()?.forEach { row ->
                        Surveillance.classifyWifi(row.ssid, row.bssid, row.rssi, learned, row.freqMhz, row.capabilities)?.let { onThreat(it) }
                    }
                    val snap = synchronized(sightings) { ArrayList(sightings) }
                    SurvWatchState.devicesSeen = snap.distinctBy { it.addr }.size
                    BleTracker.followers(snap, 90_000L, 70.0).forEach { f ->
                        val key = "tail:${f.addr}"
                        if (alerted.add(key)) {
                            val what = if (f.known) BleTracker.typeName(f.type) else "An unknown device"
                            alert("$what is following you", "${f.addr} · moved %.0f m over %d min".format(f.movedMeters, f.persistMs / 60_000))
                        }
                    }
                    updateOngoing()
                    sleepSteps(24)                                  // ~30s between Wi-Fi/tail passes
                } catch (_: Throwable) { sleepSteps(10) }
            }
        }.also { it.start() }

        return START_STICKY
    }

    private fun onThreat(t: Surveillance.Threat) {
        val emergency = t.category == Surveillance.Category.EMERGENCY
        // only alert on LIKELY/CONFIRMED to keep background noise down; POSSIBLE shows in the on-screen
        // sweep — EXCEPT emergency-services hits, which always alert no matter the confidence.
        if (!emergency && t.confidence == Surveillance.Confidence.POSSIBLE) return
        if (!alerted.add("sig:${t.id}")) return
        val prefix = if (emergency) "🚨 " else ""
        alert("$prefix${t.label} nearby", "${Surveillance.categoryLabel(t.category)} · ${t.confidence.name.lowercase()} · ${t.source}")
    }

    private fun sleepSteps(halfSeconds: Int) {
        var i = 0
        while (alive && i < halfSeconds) { try { Thread.sleep(500) } catch (_: InterruptedException) { return }; i++ }
    }

    private fun contentPi(): PendingIntent {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun ongoing(title: String, text: String): Notification {
        val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL_ONGOING)
        else @Suppress("DEPRECATION") Notification.Builder(this)
        return b.setContentTitle(title).setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_view).setOngoing(true).setOnlyAlertOnce(true)
            .setContentIntent(contentPi()).build()
    }

    private fun updateOngoing() {
        getSystemService(NotificationManager::class.java)
            ?.notify(NOTIF_ONGOING, ongoing("Watching — ${SurvWatchState.devicesSeen} devices", "BLE + Wi-Fi · ${SurvWatchState.alerts.size} alert(s)"))
    }

    private fun alert(title: String, text: String) {
        SurvWatchState.pushAlert(title)
        val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL_ALERT)
        else @Suppress("DEPRECATION") Notification.Builder(this).also { @Suppress("DEPRECATION") it.setPriority(Notification.PRIORITY_HIGH) }
        getSystemService(NotificationManager::class.java)?.notify(
            NOTIF_ALERT_BASE + (alerted.size and 0x3FF),
            b.setContentTitle("⚠ $title").setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setAutoCancel(true).setContentIntent(contentPi()).build(),
        )
        updateOngoing()
    }

    private fun stopNow() {
        alive = false
        SurvWatchState.running = false
        runCatching { stopScan?.invoke() }; stopScan = null
        runCatching { stopGps?.invoke() }; stopGps = null
        worker = null
        stopForegroundCompat(); stopSelf()
    }

    override fun onDestroy() { alive = false; SurvWatchState.running = false; runCatching { stopScan?.invoke() }; runCatching { stopGps?.invoke() }; super.onDestroy() }

    private fun startForegroundCompat(n: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            startForeground(NOTIF_ONGOING, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(NOTIF_ONGOING, n)
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_REMOVE)
        else @Suppress("DEPRECATION") stopForeground(true)
    }

    companion object {
        private const val CHANNEL_ONGOING = "survwatch"
        private const val CHANNEL_ALERT = "survalert"
        private const val NOTIF_ONGOING = 51
        private const val NOTIF_ALERT_BASE = 5200
        const val ACTION_STOP = "com.valkyrie.companion.STOP_SURV_WATCH"

        fun start(ctx: Context) {
            val i = Intent(ctx, SurveillanceWatchService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, SurveillanceWatchService::class.java).setAction(ACTION_STOP))
        }
    }
}
