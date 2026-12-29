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

/** Observable state of the capture-watch service, for the UI toggle (see CaptureSoundScreen). */
object CaptureWatchState {
    var running by mutableStateOf(false)
    var count by mutableIntStateOf(0)
    var last by mutableStateOf<String?>(null)
    val recent = mutableStateListOf<String>() // most-recent-first, capped
    fun push(title: String) {
        last = title; count++
        recent.add(0, title)
        while (recent.size > 30) recent.removeAt(recent.size - 1)
    }
    fun reset() { count = 0; last = null; recent.clear() }
}

/**
 * Foreground service that raises a notification for every Sub-GHz capture the Flipper decodes,
 * even when the app is backgrounded or closed. It runs no scan of its own: the Flipper pushes a
 * capture event over the custom BLE channel (fe66 opcode 0xCA), which arrives on the app-scoped
 * connection (ValkyrieApplication.instance.ble); this service holds a listener on it and keeps the
 * process alive with a persistent "listening" notification (Android's foreground-service rule).
 */
class CaptureWatchService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ONGOING, "Capture watch", NotificationManager.IMPORTANCE_LOW),
            )
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ALERT, "Sub-GHz captures", NotificationManager.IMPORTANCE_HIGH).apply {
                    enableVibration(true); description = "Fires on every Sub-GHz capture the Flipper decodes."
                },
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopNow(); return START_NOT_STICKY }
        CaptureWatchState.running = true
        CaptureWatchState.reset()
        startForegroundCompat(ongoing("0 so far · via Flipper BLE"))
        ValkyrieApplication.instance.ble.captureListener = { s -> onCapture(s) }
        return START_STICKY
    }

    // Message from the firmware is "<title>\t<details>".
    private fun onCapture(s: String) {
        val tab = s.indexOf('\t')
        val title = if (tab > 0) s.substring(0, tab) else "Sub-GHz capture"
        val text = if (tab >= 0 && tab + 1 < s.length) s.substring(tab + 1) else s
        CaptureWatchState.push(title)
        alert(title, text)
        updateOngoing()
    }

    private fun contentPi(): PendingIntent {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun ongoing(text: String): Notification {
        val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL_ONGOING)
        else @Suppress("DEPRECATION") Notification.Builder(this)
        return b.setContentTitle("Listening for captures").setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_view).setOngoing(true).setOnlyAlertOnce(true)
            .setContentIntent(contentPi()).build()
    }

    private fun updateOngoing() {
        getSystemService(NotificationManager::class.java)
            ?.notify(NOTIF_ONGOING, ongoing("${CaptureWatchState.count} so far · via Flipper BLE"))
    }

    private fun alert(title: String, text: String) {
        val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL_ALERT)
        else @Suppress("DEPRECATION") Notification.Builder(this)
            .also { @Suppress("DEPRECATION") it.setPriority(Notification.PRIORITY_HIGH) }
        getSystemService(NotificationManager::class.java)?.notify(
            NOTIF_ALERT_BASE + (CaptureWatchState.count and 0x3FF),
            b.setContentTitle(title).setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setSmallIcon(android.R.drawable.stat_notify_more)
                .setAutoCancel(true).setContentIntent(contentPi()).build(),
        )
    }

    private fun stopNow() {
        runCatching { ValkyrieApplication.instance.ble.captureListener = null }
        CaptureWatchState.running = false
        stopForegroundCompat(); stopSelf()
    }

    override fun onDestroy() {
        runCatching { ValkyrieApplication.instance.ble.captureListener = null }
        CaptureWatchState.running = false
        super.onDestroy()
    }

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
        private const val CHANNEL_ONGOING = "capwatch"
        private const val CHANNEL_ALERT = "capalert"
        private const val NOTIF_ONGOING = 61
        private const val NOTIF_ALERT_BASE = 6100
        const val ACTION_STOP = "com.valkyrie.companion.STOP_CAPTURE_WATCH"

        fun start(ctx: Context) {
            val i = Intent(ctx, CaptureWatchService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, CaptureWatchService::class.java).setAction(ACTION_STOP))
        }
    }
}
