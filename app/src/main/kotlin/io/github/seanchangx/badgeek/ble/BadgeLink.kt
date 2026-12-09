package io.github.seanchangx.badgeek.ble

import io.github.seanchangx.badgeek.protocol.BadgeCommand
import io.github.seanchangx.badgeek.protocol.BadgeFraming
import io.github.seanchangx.badgeek.protocol.BadgeMessages
import io.github.seanchangx.badgeek.protocol.BadgePolicy
import io.github.seanchangx.badgeek.protocol.DeviceInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/** A badge seen while scanning. */
data class BadgeDevice(val address: String, val name: String, val rssi: Int?, val demo: Boolean = false)

/** Why a connection or a send stopped. Each maps to one plain-language message in the UI. */
enum class LinkFailure {
    BluetoothOff, PermissionMissing, NotFound, ConnectFailed, ServiceMissing, Disconnected, WriteFailed, Timeout, NoSpace,
}

sealed interface LinkState {
    data object Idle : LinkState
    data class Connecting(val device: BadgeDevice) : LinkState
    data class Ready(val device: BadgeDevice, val mtu: Int, val info: DeviceInfo?) : LinkState
    data class Sending(val device: BadgeDevice, val mtu: Int, val info: DeviceInfo?, val progress: Float) : LinkState
    data class Failed(val device: BadgeDevice?, val failure: LinkFailure, val detail: String? = null) : LinkState
}

class LinkException(val failure: LinkFailure, detail: String? = null) : Exception(detail ?: failure.name)

/** One connected badge. Implementations only move bytes; message building lives in [BadgeSender]. */
interface BadgeLink {
    val state: StateFlow<LinkState>

    /** Connects, negotiates MTU, subscribes to notifications and waits briefly for device info. */
    suspend fun connect(device: BadgeDevice)


    /** Sends one `.bin` container. Throws [LinkException] on failure. */
    suspend fun send(command: BadgeCommand, bin: ByteArray, onProgress: (Float) -> Unit = {})

    fun disconnect()
}

/** Writes already-framed packets to the badge. */
fun interface PacketWriter {
    suspend fun write(packet: ByteArray)
}

/** Builds, frames and paces messages the same way for every [BadgeLink]. */
object BadgeSender {
    suspend fun sendActivation(writer: PacketWriter, mtu: Int, devname: String) {
        val packets = BadgeFraming.frame(BadgeMessages.activation(devname), BadgeCommand.Settings.code, BadgeFraming.payloadSize(mtu))
        for (p in packets) writer.write(p)
    }

    suspend fun sendFile(writer: PacketWriter, mtu: Int, command: BadgeCommand, bin: ByteArray, onProgress: (Float) -> Unit) {
        val packets = BadgeFraming.frame(BadgeMessages.file(command, bin), command.code, BadgeFraming.payloadSize(mtu))
        onProgress(0f)
        packets.forEachIndexed { i, p ->
            delay(BadgePolicy.FILE_PACKET_DELAY_MS)
            writer.write(p)
            onProgress((i + 1).toFloat() / packets.size)
        }
    }
}
