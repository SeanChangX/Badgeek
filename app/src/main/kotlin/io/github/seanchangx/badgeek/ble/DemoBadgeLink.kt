package io.github.seanchangx.badgeek.ble

import io.github.seanchangx.badgeek.protocol.BadgeCommand
import io.github.seanchangx.badgeek.protocol.DeviceInfoParser
import io.github.seanchangx.badgeek.protocol.DeviceInfoResult
import io.github.seanchangx.badgeek.protocol.SimulatedBadge
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A badge that lives inside the app, for trying the app without hardware. It runs the same
 * [BadgeSender] code as the real link and validates every packet with [SimulatedBadge].
 */
class DemoBadgeLink(val badge: SimulatedBadge = SimulatedBadge(name = "Demo badge")) : BadgeLink {
    private val _state = MutableStateFlow<LinkState>(LinkState.Idle)
    override val state: StateFlow<LinkState> = _state.asStateFlow()
    private val mtu = 247

    /** Packets reach the simulated badge with a delay similar to a real connection interval. */
    private val writer = PacketWriter { packet ->
        delay(4)
        val before = badge.violations.size
        badge.write(packet)
        if (badge.violations.size > before) throw LinkException(LinkFailure.WriteFailed, badge.violations.last().message)
    }

    override suspend fun connect(device: BadgeDevice) {
        _state.value = LinkState.Connecting(device)
        badge.linkDropped()
        delay(600)
        val info = (DeviceInfoParser.parse(badge.statusNotification()) as DeviceInfoResult.Parsed).info
        Diagnostics.log("demo", "connected · ${Diagnostics.summary(info)}")
        _state.value = LinkState.Ready(device, mtu, info)
    }

    override suspend fun send(command: BadgeCommand, bin: ByteArray, onProgress: (Float) -> Unit) {
        val ready = _state.value as? LinkState.Ready ?: throw LinkException(LinkFailure.Disconnected)
        try {
            BadgeSender.sendFile(writer, mtu, command, bin) { p ->
                _state.value = LinkState.Sending(ready.device, mtu, ready.info, p)
                onProgress(p)
            }
        } catch (e: LinkException) {
            badge.linkDropped()
            _state.value = LinkState.Failed(ready.device, e.failure, e.message)
            throw e
        }
        // Like the real badge, drop the link after every received file.
        delay(100)
        _state.value = LinkState.Idle
    }

    override fun disconnect() {
        badge.linkDropped()
        _state.value = LinkState.Idle
    }

    companion object {
        val DEVICE = BadgeDevice(address = "demo", name = "E-Badge (demo)", rssi = null, demo = true)
    }
}
