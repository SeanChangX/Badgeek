package io.github.seanchangx.badgeek

import io.github.seanchangx.badgeek.ble.BadgeScanner
import io.github.seanchangx.badgeek.ble.BadgeSender
import io.github.seanchangx.badgeek.ble.PacketWriter
import io.github.seanchangx.badgeek.protocol.BadgeBin
import io.github.seanchangx.badgeek.protocol.BadgeCommand
import io.github.seanchangx.badgeek.protocol.Jpeg444
import io.github.seanchangx.badgeek.protocol.SimulatedBadge
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class BadgeSenderTest {
    private val jpeg = Jpeg444.encode(IntArray(360 * 360) { 0xFF000000.toInt() or (it * 37) }, 360, 360, 90)

    @Test
    fun fileIsPacedAndReportsProgress() = runTest {
        val badge = SimulatedBadge()
        val bin = BadgeBin.image(BadgeBin.Frame(jpeg, 360, 360))
        val progress = mutableListOf<Float>()
        BadgeSender.sendFile(PacketWriter(badge::write), 512, BadgeCommand.StaticImage, bin) { progress += it }
        assertTrue(badge.violations.isEmpty(), badge.violations.toString())
        assertIs<SimulatedBadge.Received.Picture>(badge.received.single())
        val packets = progress.size - 1
        assertEquals(packets * 50L, currentTime, "50 ms before every packet")
        assertEquals(0f, progress.first())
        assertEquals(1f, progress.last())
    }

    @Test
    fun activationIsSentWithoutDelay() = runTest {
        val badge = SimulatedBadge()
        val name = io.github.seanchangx.badgeek.protocol.BadgePolicy.randomName()
        BadgeSender.sendActivation(PacketWriter(badge::write), 23, name)
        assertEquals(0L, currentTime)
        assertEquals(name, badge.name)
    }

    @Test
    fun scannerMatchesAdvertisedName() {
        assertTrue(BadgeScanner.matches("E-Badge"))
        assertTrue(BadgeScanner.matches("e-badge 2"))
        assertFalse(BadgeScanner.matches("Other"))
    }
}
