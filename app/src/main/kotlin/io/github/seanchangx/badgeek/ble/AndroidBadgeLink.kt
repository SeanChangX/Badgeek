package io.github.seanchangx.badgeek.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import io.github.seanchangx.badgeek.protocol.BadgeCommand
import io.github.seanchangx.badgeek.protocol.BadgePolicy
import io.github.seanchangx.badgeek.protocol.DeviceInfo
import io.github.seanchangx.badgeek.protocol.DeviceInfoParser
import io.github.seanchangx.badgeek.protocol.DeviceInfoResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/** Real badge over Android's GATT client. Callers must hold BLUETOOTH_CONNECT. */
@SuppressLint("MissingPermission")
class AndroidBadgeLink(private val context: Context) : BadgeLink {
    private val _state = MutableStateFlow<LinkState>(LinkState.Idle)
    override val state: StateFlow<LinkState> = _state.asStateFlow()

    private val op = Mutex()
    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private var device: BadgeDevice? = null
    private var mtu = 23
    private var info: DeviceInfo? = null

    @Volatile private var pending: CompletableDeferred<Int>? = null
    @Volatile private var lastNotify: ByteArray? = null
    @Volatile private var connected: CompletableDeferred<Boolean>? = null
    @Volatile private var firstInfo: CompletableDeferred<DeviceInfo>? = null

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            Diagnostics.log("gatt", "connection state=$newState status=$status", Diagnostics.Level.Debug)
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                connected?.complete(true)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                connected?.complete(false)
                pending?.completeExceptionally(LinkException(LinkFailure.Disconnected))
                // The badge drops the link by itself after every received file. That, or a drop
                // while idle, is normal; only a drop in the middle of connecting or sending fails.
                _state.value = when (val s = _state.value) {
                    is LinkState.Connecting -> LinkState.Failed(device, LinkFailure.Disconnected)
                    is LinkState.Sending -> if (s.progress >= 1f) LinkState.Idle else LinkState.Failed(device, LinkFailure.Disconnected)
                    is LinkState.Failed -> s
                    else -> LinkState.Idle
                }
                g.close()
                if (gatt === g) gatt = null
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, newMtu: Int, status: Int) {
            Diagnostics.log("gatt", "mtu=$newMtu status=$status", Diagnostics.Level.Debug)
            if (status == BluetoothGatt.GATT_SUCCESS) mtu = newMtu
            pending?.complete(status)
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            pending?.complete(status)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            pending?.complete(status)
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            pending?.complete(status)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            // The badge repeats its status every second; record it only when it changes.
            val changed = !value.contentEquals(lastNotify)
            lastNotify = value
            when (val r = DeviceInfoParser.parse(value)) {
                is DeviceInfoResult.Parsed -> {
                    if (changed) Diagnostics.log("status", Diagnostics.summary(r.info), Diagnostics.Level.Debug)
                    info = r.info
                    firstInfo?.complete(r.info)
                    (_state.value as? LinkState.Ready)?.let { _state.value = it.copy(info = r.info) }
                }
                is DeviceInfoResult.Other -> if (changed) Diagnostics.log("notify", "type ${r.type} not handled: ${Diagnostics.hex(value)}", Diagnostics.Level.Warn)
                is DeviceInfoResult.Malformed -> if (changed) Diagnostics.log("notify", "ignored (${r.reason}): ${Diagnostics.hex(value)}", Diagnostics.Level.Warn)
            }
        }
    }

    private var activatedThisSession = false

    override suspend fun connect(device: BadgeDevice) {
        disconnect()
        this.device = device
        info = null
        mtu = 23
        _state.value = LinkState.Connecting(device)
        try {
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
                ?: throw LinkException(LinkFailure.BluetoothOff)
            if (!adapter.isEnabled) throw LinkException(LinkFailure.BluetoothOff)
            val remote = adapter.getRemoteDevice(device.address)
            val ok = CompletableDeferred<Boolean>().also { connected = it }
            @Suppress("DEPRECATION") // still the documented way to open an LE GATT client
            val g = remote.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
                ?: throw LinkException(LinkFailure.ConnectFailed)
            gatt = g
            if (withTimeoutOrNull(CONNECT_TIMEOUT_MS) { ok.await() } != true) throw LinkException(LinkFailure.ConnectFailed)

            delay(350)
            await("requestMtu", 5_000) { g.requestMtu(BadgePolicy.REQUESTED_MTU) }
            await("discoverServices", 10_000) { g.discoverServices() }
            val service = g.getService(SERVICE) ?: throw LinkException(LinkFailure.ServiceMissing, "service bb00")
            val write = service.getCharacteristic(WRITE) ?: throw LinkException(LinkFailure.ServiceMissing, "characteristic bb01")
            val notify = service.getCharacteristic(NOTIFY) ?: throw LinkException(LinkFailure.ServiceMissing, "characteristic bb02")
            writeChar = write

            val infoWait = CompletableDeferred<DeviceInfo>().also { firstInfo = it }
            g.setCharacteristicNotification(notify, true)
            notify.getDescriptor(CCCD)?.let { cccd ->
                await("enableNotify", 5_000) {
                    startWrite { g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) }
                }
            }
            _state.value = LinkState.Ready(device, mtu, null)
            val received = withTimeoutOrNull(INFO_TIMEOUT_MS) { infoWait.await() }
            Diagnostics.log("link", if (received == null) "no device info within ${INFO_TIMEOUT_MS}ms" else "connected, mtu $mtu · ${Diagnostics.summary(received)}")
            // Like the vendor app: a badge with an empty devname is "activated" once per session
            // by writing a random one. Nothing on the badge shows it.
            if (received != null && received.needsName && !activatedThisSession) {
                activatedThisSession = true
                val name = BadgePolicy.randomName()
                Diagnostics.log("link", "badge reports no devname; activating as $name (vendor format)")
                BadgeSender.sendActivation(writer, mtu, name)
                info = received.copy(name = name)
            }
            _state.value = LinkState.Ready(device, mtu, info)
        } catch (e: LinkException) {
            fail(e.failure, e.message)
            throw e
        } catch (e: SecurityException) {
            fail(LinkFailure.PermissionMissing, e.message)
            throw LinkException(LinkFailure.PermissionMissing, e.message)
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            fail(LinkFailure.Timeout, e.message)
            throw LinkException(LinkFailure.Timeout, e.message)
        }
    }

    override suspend fun send(command: BadgeCommand, bin: ByteArray, onProgress: (Float) -> Unit) {
        val ready = readyOrThrow()
        try {
            BadgeSender.sendFile(writer, ready.mtu, command, bin) { p ->
                _state.value = LinkState.Sending(ready.device, ready.mtu, info, p)
                onProgress(p)
            }
            delay(100)
            if (_state.value is LinkState.Sending) _state.value = LinkState.Ready(ready.device, ready.mtu, info)
        } catch (e: LinkException) {
            fail(e.failure, e.message)
            throw e
        }
    }

    override fun disconnect() {
        gatt?.let(::release)
        gatt = null
        writeChar = null
        pending?.cancel()
        _state.value = LinkState.Idle
    }

    private val writer = PacketWriter { packet ->
        val g = gatt ?: throw LinkException(LinkFailure.Disconnected)
        val c = writeChar ?: throw LinkException(LinkFailure.Disconnected)
        await("write", WRITE_TIMEOUT_MS) {
            startWrite { g.writeCharacteristic(c, packet, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) }
        }
    }

    private fun readyOrThrow(): LinkState.Ready = when (val s = _state.value) {
        is LinkState.Ready -> s
        is LinkState.Sending -> LinkState.Ready(s.device, s.mtu, s.info)
        else -> throw LinkException(LinkFailure.Disconnected)
    }

    /** Starts one GATT operation and waits for its callback. */
    private suspend fun await(name: String, timeoutMs: Long, start: suspend () -> Boolean) = op.withLock {
        val d = CompletableDeferred<Int>().also { pending = it }
        if (!start()) throw LinkException(if (name == "write") LinkFailure.WriteFailed else LinkFailure.ConnectFailed, "$name not started")
        val status = withTimeout(timeoutMs) { d.await() }
        if (status != BluetoothGatt.GATT_SUCCESS) {
            throw LinkException(if (name == "write") LinkFailure.WriteFailed else LinkFailure.ConnectFailed, "$name status $status")
        }
    }

    private fun fail(failure: LinkFailure, detail: String?) {
        Diagnostics.log("link", "failed: $failure ${detail.orEmpty()}".trim(), Diagnostics.Level.Error)
        gatt?.let(::release)
        gatt = null
        _state.value = LinkState.Failed(device, failure, detail)
    }

    private fun release(g: BluetoothGatt) {
        try { g.disconnect() } catch (_: SecurityException) { }
        try { g.close() } catch (_: SecurityException) { }
    }

    /**
     * Starts a write that returns a [BluetoothStatusCodes] value. The stack reports
     * ERROR_GATT_WRITE_REQUEST_BUSY while its queue is full, which is expected when writing
     * without response, so the write is retried briefly before it counts as failed.
     */
    private suspend fun startWrite(start: () -> Int): Boolean {
        repeat(BUSY_RETRIES) {
            when (val code = start()) {
                BluetoothStatusCodes.SUCCESS -> return true
                BluetoothStatusCodes.ERROR_GATT_WRITE_REQUEST_BUSY -> delay(BUSY_RETRY_MS)
                else -> { Diagnostics.log("gatt", "write refused code=$code", Diagnostics.Level.Warn); return false }
            }
        }
        Diagnostics.log("gatt", "write still busy after ${BUSY_RETRIES * BUSY_RETRY_MS} ms", Diagnostics.Level.Warn)
        return false
    }

    companion object {
        val SERVICE: UUID = UUID.fromString("0000bb00-0000-1000-8000-00805f9b34fb")
        val WRITE: UUID = UUID.fromString("0000bb01-0000-1000-8000-00805f9b34fb")
        val NOTIFY: UUID = UUID.fromString("0000bb02-0000-1000-8000-00805f9b34fb")
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private const val CONNECT_TIMEOUT_MS = 15_000L
        private const val INFO_TIMEOUT_MS = 2_500L
        private const val WRITE_TIMEOUT_MS = 15_000L
        private const val BUSY_RETRIES = 200
        private const val BUSY_RETRY_MS = 10L
    }
}

