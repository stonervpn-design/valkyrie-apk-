package com.valkyrie.companion

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context

/**
 * BLE side of the phone Band Analyzer. A phone can't tell which 2.4 GHz channel a BLE advert landed
 * on (the API doesn't expose it), so we report aggregate 2.4 GHz BLE ACTIVITY: how many distinct
 * advertisers are nearby and how loud the strongest is. BLE adverts hop the 3 primary channels
 * (2402 / 2426 / 2480 MHz), i.e. the low, middle and top of the 2.4 GHz band.
 */
class BleBandScanner(context: Context) {
    private val app = context.applicationContext

    data class BleActivity(val devices: Int, val maxRssi: Int, val names: List<String>)

    private val scanner
        get() = try {
            (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter?.bluetoothLeScanner
        } catch (e: Exception) { null }

    /**
     * Start a low-latency scan; pushes a rolling [BleActivity] as adverts arrive. Returns a cleanup
     * lambda. No-op (empty cleanup) if BT is off or the permission is missing.
     */
    @SuppressLint("MissingPermission")
    fun start(onUpdate: (BleActivity) -> Unit): () -> Unit {
        val s = scanner ?: return {}
        val bestRssi = HashMap<String, Int>()
        val names = HashMap<String, String>()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val addr = result.device.address ?: return
                bestRssi[addr] = maxOf(bestRssi[addr] ?: -127, result.rssi)
                result.scanRecord?.deviceName?.let { if (it.isNotBlank()) names[addr] = it }
                onUpdate(
                    BleActivity(
                        devices = bestRssi.size,
                        maxRssi = bestRssi.values.maxOrNull() ?: -127,
                        names = names.values.distinct().sorted().take(6),
                    )
                )
            }
            override fun onScanFailed(errorCode: Int) { /* leave last activity as-is */ }
        }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        return try {
            s.startScan(null, settings, cb)
            val cleanup: () -> Unit = { try { s.stopScan(cb) } catch (e: Exception) {} }
            cleanup
        } catch (e: Exception) {
            val noop: () -> Unit = {}
            noop
        }
    }

    /** One advert, with the signature fields the tracker detector classifies on, plus the full
     *  decodable payload (manufacturer data bytes, TX power) for the enriched detail view. */
    data class RawSighting(
        val addr: String,
        val name: String?,
        val serviceUuids: List<String>,  // 16-bit short form where possible (e.g. "feed")
        val manufacturerIds: List<Int>,  // BLE company IDs (e.g. 0x004C Apple)
        val rssi: Int,
        val mfrData: Map<Int, ByteArray> = emptyMap(), // company ID -> raw manufacturer-specific bytes
        val txPower: Int? = null,                        // advertised TX power (dBm) if present
        val serviceData: Map<String, ByteArray> = emptyMap(), // 16-bit svc uuid (e.g. "feaa") -> bytes
    )

    /**
     * Start a scan that emits a [RawSighting] per advert (name + service UUIDs + manufacturer IDs),
     * for the BLE Tracker Watch. Returns a cleanup lambda; no-op if BT is off / permission missing.
     *
     * @param legacy when false, also report BLE 5 *extended* advertisements (and scan on every PHY).
     * Android's scanner defaults to legacy-only, which silently drops devices that advertise with
     * extended advertising — e.g. Meta Ray-Ban glasses. Legacy devices are still reported either way.
     */
    @SuppressLint("MissingPermission")
    fun startSightings(legacy: Boolean = true, onSighting: (RawSighting) -> Unit): () -> Unit {
        val s = scanner ?: return {}
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val addr = result.device.address ?: return
                val rec = result.scanRecord
                val uuids = rec?.serviceUuids?.map { shortUuid(it.toString()) } ?: emptyList()
                val mfr = ArrayList<Int>()
                val mfrData = HashMap<Int, ByteArray>()
                rec?.manufacturerSpecificData?.let { sa ->
                    for (i in 0 until sa.size()) {
                        val id = sa.keyAt(i)
                        mfr.add(id)
                        sa.valueAt(i)?.let { mfrData[id] = it }
                    }
                }
                val tx = rec?.txPowerLevel?.takeIf { it != Int.MIN_VALUE && it in -127..20 }
                val svcData = HashMap<String, ByteArray>()
                rec?.serviceData?.forEach { (uuid, bytes) -> if (bytes != null) svcData[shortUuid(uuid.toString())] = bytes }
                onSighting(RawSighting(addr, rec?.deviceName?.takeIf { it.isNotBlank() }, uuids, mfr, result.rssi, mfrData, tx, svcData))
            }
            override fun onScanFailed(errorCode: Int) { /* leave as-is */ }
        }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .apply {
                if (!legacy) {
                    // Report legacy AND BLE 5 extended adverts, across all PHYs (API 26+).
                    runCatching {
                        setLegacy(false)
                        setPhy(ScanSettings.PHY_LE_ALL_SUPPORTED)
                        setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
                    }
                }
            }
            .build()
        return try {
            s.startScan(null, settings, cb)
            val cleanup: () -> Unit = { try { s.stopScan(cb) } catch (e: Exception) {} }
            cleanup
        } catch (e: Exception) {
            val noop: () -> Unit = {}
            noop
        }
    }

    /** 0000feed-0000-1000-8000-00805f9b34fb -> "feed"; otherwise the full lowercase UUID. */
    private fun shortUuid(u: String): String {
        val l = u.lowercase()
        return if (l.length == 36 && l.startsWith("0000") && l.endsWith("-0000-1000-8000-00805f9b34fb")) l.substring(4, 8) else l
    }
}
