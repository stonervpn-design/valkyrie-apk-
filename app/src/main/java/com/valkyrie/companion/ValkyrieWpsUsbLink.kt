package com.valkyrie.companion

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * USB-OTG link to a ValkyrieWPS ESP32 board (CH340 bridge, VID 0x1A86). Same USB logic as MarauderUsbLink
 * but sends CRLF line endings (the ValkyrieWPS firmware requires `\r\n`). Incoming lines are split on
 * newline and delivered via [onLine].
 */
class ValkyrieWpsUsbLink(private val appCtx: Context) {

    companion object {
        private const val ACTION_PERM = "com.valkyrie.companion.USB_PERM_VALKYRIEWPS"
        private val BRIDGE_VIDS = setOf(0x1A86, 0x10C4, 0x0403, 0x303A)

        fun find(ctx: Context): UsbDevice? {
            val m = ctx.getSystemService(Context.USB_SERVICE) as UsbManager
            return m.deviceList.values.firstOrNull { cdcData(it) != null }
                ?: m.deviceList.values.firstOrNull { it.vendorId in BRIDGE_VIDS }
        }

        private fun cdcData(d: UsbDevice): UsbInterface? {
            for (i in 0 until d.interfaceCount) {
                val intf = d.getInterface(i)
                if (intf.interfaceClass == UsbConstants.USB_CLASS_CDC_DATA) return intf
            }
            return null
        }

        private fun bulkEps(intf: UsbInterface): Pair<UsbEndpoint?, UsbEndpoint?> {
            var din: UsbEndpoint? = null; var dout: UsbEndpoint? = null
            for (i in 0 until intf.endpointCount) {
                val e = intf.getEndpoint(i)
                if (e.type != UsbConstants.USB_ENDPOINT_XFER_BULK) continue
                if (e.direction == UsbConstants.USB_DIR_IN) din = e else dout = e
            }
            return din to dout
        }
    }

    @Volatile private var conn: UsbDeviceConnection? = null
    @Volatile private var epIn: UsbEndpoint? = null
    @Volatile private var epOut: UsbEndpoint? = null
    private val running = AtomicBoolean(false)
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var lineCb: ((String) -> Unit)? = null

    val connected: Boolean get() = conn != null && running.get()

    fun onLine(cb: (String) -> Unit) { lineCb = cb }

    suspend fun ensurePermission(device: UsbDevice): Boolean {
        val m = appCtx.getSystemService(Context.USB_SERVICE) as UsbManager
        if (m.hasPermission(device)) return true
        return suspendCancellableCoroutine { cont ->
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    if (i.action != ACTION_PERM) return
                    appCtx.unregisterReceiver(this)
                    if (cont.isActive) cont.resume(i.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false))
                }
            }
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val pi = PendingIntent.getBroadcast(appCtx, 0, Intent(ACTION_PERM).setPackage(appCtx.packageName), flags)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                appCtx.registerReceiver(receiver, IntentFilter(ACTION_PERM), Context.RECEIVER_NOT_EXPORTED)
            else
                @Suppress("UnspecifiedRegisterReceiverFlag") appCtx.registerReceiver(receiver, IntentFilter(ACTION_PERM))
            cont.invokeOnCancellation { runCatching { appCtx.unregisterReceiver(receiver) } }
            m.requestPermission(device, pi)
        }
    }

    suspend fun connect(device: UsbDevice): String = withContext(Dispatchers.IO) {
        val m = appCtx.getSystemService(Context.USB_SERVICE) as UsbManager
        val c = m.openDevice(device) ?: return@withContext "Couldn't open USB device."
        val dataIf = cdcData(device)
        val eps: Pair<UsbEndpoint, UsbEndpoint> = if (dataIf != null) {
            var commIf: UsbInterface? = null
            for (i in 0 until device.interfaceCount) {
                val intf = device.getInterface(i)
                if (intf.interfaceClass == UsbConstants.USB_CLASS_COMM) { commIf = intf; break }
            }
            commIf?.let { c.claimInterface(it, true) }
            if (!c.claimInterface(dataIf, true)) { c.close(); return@withContext "Couldn't claim serial interface." }
            val (din, dout) = bulkEps(dataIf)
            if (din == null || dout == null) { c.close(); return@withContext "No bulk endpoints." }
            val ctrlIf = commIf ?: dataIf
            c.controlTransfer(0x21, 0x20, 0, ctrlIf.id,
                byteArrayOf(0x00, 0xC2.toByte(), 0x01, 0x00, 0, 0, 8), 7, 500)
            c.controlTransfer(0x21, 0x22, 0x03, ctrlIf.id, null, 0, 500)
            din to dout
        } else if (device.vendorId == 0x10C4) {
            val intf = device.getInterface(0)
            if (!c.claimInterface(intf, true)) { c.close(); return@withContext "Couldn't claim CP210x." }
            val (din, dout) = bulkEps(intf)
            if (din == null || dout == null) { c.close(); return@withContext "No bulk endpoints on CP210x." }
            c.controlTransfer(0x41, 0x00, 0x0001, intf.id, null, 0, 500)
            c.controlTransfer(0x41, 0x1E, 0, intf.id, byteArrayOf(0x00, 0xC2.toByte(), 0x01, 0x00), 4, 500)
            c.controlTransfer(0x41, 0x03, 0x0800, intf.id, null, 0, 500)
            c.controlTransfer(0x41, 0x07, 0x0303, intf.id, null, 0, 500)
            din to dout
        } else {
            c.close(); return@withContext "Unknown bridge chip."
        }

        conn = c; epIn = eps.first; epOut = eps.second; running.set(true)
        startReader()
        "Connected to ${device.productName ?: "ValkyrieWPS"} over USB."
    }

    private fun startReader() {
        io.launch {
            val c = conn ?: return@launch
            val ep = epIn ?: return@launch
            val buf = ByteArray(ep.maxPacketSize.coerceAtLeast(64))
            val sb = StringBuilder()
            while (running.get()) {
                val n = try { c.bulkTransfer(ep, buf, buf.size, 200) } catch (_: Throwable) { -1 }
                if (n > 0) {
                    for (i in 0 until n) {
                        val ch = buf[i].toInt().toChar()
                        if (ch == '\n') { lineCb?.invoke(sb.toString().trimEnd('\r')); sb.setLength(0) }
                        else sb.append(ch)
                    }
                }
            }
        }
    }

    suspend fun send(command: String) {
        val c = conn ?: return; val ep = epOut ?: return
        val bytes = ("$command\r\n").toByteArray(Charsets.UTF_8)
        withContext(Dispatchers.IO) { c.bulkTransfer(ep, bytes, bytes.size, 1000) }
    }

    suspend fun disconnect() {
        running.set(false)
        withContext(Dispatchers.IO) { runCatching { conn?.close() } }
        conn = null; epIn = null; epOut = null
    }
}
