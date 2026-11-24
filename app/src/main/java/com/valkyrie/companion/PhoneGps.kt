package com.valkyrie.companion

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper

/**
 * Thin [LocationManager] wrapper for GPS-tagging scans (Wardrive, BLE Tracker Watch). ACCESS_FINE_
 * LOCATION is already held (WiFi scans need it). Seeds with the last known fix, then streams updates
 * from GPS + network providers. Android glue, not unit-tested — like [WifiBandScanner] / [BleBandScanner].
 */
class PhoneGps(context: Context) {
    private val app = context.applicationContext
    private val lm = app.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    @Volatile
    var last: Location? = null
        private set

    fun available(): Boolean = try {
        lm?.let { it.isProviderEnabled(LocationManager.GPS_PROVIDER) || it.isProviderEnabled(LocationManager.NETWORK_PROVIDER) } ?: false
    } catch (e: Exception) { false }

    /** Start location updates; pushes each fix to [onFix]. Returns a cleanup lambda. No-op if unavailable. */
    @SuppressLint("MissingPermission")
    fun start(onFix: (Location) -> Unit): () -> Unit {
        val l = lm ?: return {}
        val listener = LocationListener { loc -> last = loc; onFix(loc) }
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        return try {
            for (p in providers) {
                try { if (l.isProviderEnabled(p)) l.getLastKnownLocation(p)?.let { if (last == null) last = it } } catch (e: Exception) {}
            }
            last?.let(onFix)
            for (p in providers) {
                try { if (l.isProviderEnabled(p)) l.requestLocationUpdates(p, 1000L, 0f, listener, Looper.getMainLooper()) } catch (e: Exception) {}
            }
            val cleanup: () -> Unit = { try { l.removeUpdates(listener) } catch (e: Exception) {} }
            cleanup
        } catch (e: Exception) {
            val noop: () -> Unit = {}
            noop
        }
    }
}
