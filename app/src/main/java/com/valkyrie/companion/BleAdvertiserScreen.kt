package com.valkyrie.companion

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.valkyrie.companion.ui.Valkyrie
import com.valkyrie.companion.ui.ValkyrieCard
import com.valkyrie.companion.ui.ValkyrieMono
import com.valkyrie.companion.ui.Pill
import java.util.UUID

/**
 * BLE Advertiser — broadcast your own iBeacon or Eddystone-URL from the phone (pairs with the Beacon
 * Decoder). Legit beacon broadcasting, not pairing-spam. Needs the BLUETOOTH_ADVERTISE permission.
 */
@Composable
fun BleAdvertiserScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val advertiser = remember {
        runCatching { (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter?.bluetoothLeAdvertiser }.getOrNull()
    }
    val needAdv = Build.VERSION.SDK_INT >= 31
    fun has() = !needAdv || ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(has()) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = has() }

    var type by remember { mutableStateOf("iBeacon") }
    var uuid by remember { mutableStateOf("f0018b9b-7509-4c31-a905-1a27d39c003c") }
    var url by remember { mutableStateOf("https://valkyrie.dev") }
    var advertising by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(if (advertiser == null) "No BLE advertiser on this phone." else "Pick a beacon, then start.") }
    var cb by remember { mutableStateOf<AdvertiseCallback?>(null) }

    DisposableEffect(Unit) { onDispose { cb?.let { runCatching { advertiser?.stopAdvertising(it) } } } }

    @SuppressLint("MissingPermission")
    fun start() {
        if (!granted) { perm.launch(Manifest.permission.BLUETOOTH_ADVERTISE); return }
        val a = advertiser ?: return
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH).setConnectable(false).build()
        val data = runCatching {
            if (type == "iBeacon") {
                val u = UUID.fromString(uuid.trim())
                val bb = java.nio.ByteBuffer.allocate(23)
                bb.put(0x02).put(0x15)
                bb.putLong(u.mostSignificantBits).putLong(u.leastSignificantBits)
                bb.putShort(1).putShort(1).put(0xC5.toByte())   // major 1, minor 1, tx -59
                AdvertiseData.Builder().addManufacturerData(0x004C, bb.array()).build()
            } else {
                AdvertiseData.Builder().addServiceData(ParcelUuid.fromString("0000FEAA-0000-1000-8000-00805F9B34FB"), eddystoneUrlFrame(url.trim())).build()
            }
        }.getOrElse { status = "Bad input: ${it.message}"; return }
        val callback = object : AdvertiseCallback() {
            override fun onStartSuccess(s: AdvertiseSettings?) { advertising = true; status = "Broadcasting ($type) — scan with another device." }
            override fun onStartFailure(err: Int) { advertising = false; status = "Advertise failed (code $err — payload too big or BT off)." }
        }
        cb = callback
        a.startAdvertising(settings, data, callback)
    }

    @SuppressLint("MissingPermission")
    fun stop() { cb?.let { runCatching { advertiser?.stopAdvertising(it) } }; advertising = false; status = "Stopped." }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SecHeader("BLE Advertiser", "BE A BEACON", onClose) { if (advertising) Pill("broadcasting", Valkyrie.live, Valkyrie.liveDim, dot = true) }
        ValkyrieCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecButton("iBeacon", Modifier.weight(1f), accent = type == "iBeacon") { type = "iBeacon" }
                    SecButton("Eddystone-URL", Modifier.weight(1f), accent = type == "Eddystone") { type = "Eddystone" }
                }
                if (type == "iBeacon") OutlinedTextField(uuid, { uuid = it }, Modifier.fillMaxWidth(), label = { Text("UUID", fontSize = 11.sp) }, singleLine = true)
                else OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text("URL (short)", fontSize = 11.sp) }, singleLine = true)
                SecButton(if (advertising) "■ Stop broadcasting" else "▶ Start broadcasting", Modifier.fillMaxWidth(), accent = !advertising) { if (advertising) stop() else start() }
            }
        }
        ValkyrieCard(border = Valkyrie.amber.copy(alpha = 0.4f)) { Text(status, color = Valkyrie.fg, fontSize = 12.sp) }
    }
}

/** Eddystone-URL service-data frame: 10 <tx> <scheme> <url with .com/ etc shortcodes>. */
private fun eddystoneUrlFrame(url: String): ByteArray {
    val schemes = listOf("https://www." to 1, "http://www." to 0, "https://" to 3, "http://" to 2)
    var scheme = 3; var rest = url
    for ((p, code) in schemes) if (url.startsWith(p)) { scheme = code; rest = url.removePrefix(p); break }
    val body = rest.map { it.code.toByte() }.toByteArray()
    return byteArrayOf(0x10, 0xC5.toByte(), scheme.toByte()) + body
}
