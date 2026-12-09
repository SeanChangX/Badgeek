package io.github.seanchangx.badgeek.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import io.github.seanchangx.badgeek.protocol.BadgePolicy
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Scans for badges. The badge advertises as "E-Badge"; matching is case-insensitive and allows suffixes. */
class BadgeScanner(private val context: Context) {
    fun isBluetoothOn(): Boolean = context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true

    /** Emits the growing list of badges found, strongest signal first. Requires BLUETOOTH_SCAN. */
    @SuppressLint("MissingPermission")
    fun scan(): Flow<List<BadgeDevice>> = callbackFlow {
        val scanner = context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner
        if (scanner == null) {
            close(LinkException(LinkFailure.BluetoothOff))
            return@callbackFlow
        }
        val found = LinkedHashMap<String, BadgeDevice>()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = result.scanRecord?.deviceName ?: runCatching { result.device.name }.getOrNull() ?: return
                if (!matches(name)) return
                found[result.device.address] = BadgeDevice(result.device.address, name, result.rssi)
                trySend(found.values.sortedByDescending { it.rssi ?: Int.MIN_VALUE })
            }

            override fun onScanFailed(errorCode: Int) {
                Diagnostics.log("scan", "failed code=$errorCode", Diagnostics.Level.Error)
                close(LinkException(LinkFailure.NotFound, "scan error $errorCode"))
            }
        }
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(null, settings, cb)
        trySend(emptyList())
        awaitClose { try { scanner.stopScan(cb) } catch (_: SecurityException) { } }
    }

    companion object {
        fun matches(name: String): Boolean = name.trim().lowercase().startsWith(BadgePolicy.ADVERTISED_NAME.lowercase())
    }
}
