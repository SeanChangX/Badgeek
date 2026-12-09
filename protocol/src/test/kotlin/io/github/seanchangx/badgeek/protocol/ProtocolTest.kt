package io.github.seanchangx.badgeek.protocol

import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.math.log10
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ProtocolTest {
    private val side = BadgeBin.SCREEN_SIDE

    /** A 360×360 test card with gradients, edges and flat areas. */
    private fun testCard(seed: Int = 0): IntArray = IntArray(side * side) { i ->
        val x = i % side
        val y = i / side
        val r = (x * 255 / side + seed * 17) and 0xFF
        val g = (y * 255 / side) and 0xFF
        val b = if ((x / 30 + y / 30 + seed) % 2 == 0) 230 else 20
        (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun jpeg(seed: Int = 0, quality: Int = 90) = Jpeg444.encode(testCard(seed), side, side, quality)

    private fun send(badge: SimulatedBadge, command: BadgeCommand, bin: ByteArray, mtu: Int = 512) =
        BadgeFraming.frame(BadgeMessages.file(command, bin), command.code, BadgeFraming.payloadSize(mtu)).forEach(badge::write)

    // ---- JPEG ----

    @Test
    fun jpegIs444BaselineAndDecodesFaithfully() {
        val pixels = testCard()
        val bytes = Jpeg444.encode(pixels, side, side, 93)
        assertEquals(listOf(0x11, 0x11, 0x11), Jpeg444.samplingFactors(bytes))
        val img = ImageIO.read(ByteArrayInputStream(bytes))
        assertEquals(side, img.width)
        assertEquals(side, img.height)
        var se = 0.0
        for (y in 0 until side) for (x in 0 until side) {
            val a = pixels[y * side + x]
            val b = img.getRGB(x, y)
            for (shift in intArrayOf(16, 8, 0)) {
                val d = ((a ushr shift) and 0xFF) - ((b ushr shift) and 0xFF)
                se += d * d
            }
        }
        val psnr = 10 * log10(255.0 * 255.0 / (se / (side * side * 3)))
        assertTrue(psnr > 30, "PSNR $psnr dB is too low")
    }

    @Test
    fun jpegHandlesSizesThatAreNotMultiplesOfEight() {
        val bytes = Jpeg444.encode(IntArray(13 * 7) { 0xFF808080.toInt() }, 13, 7, 75)
        val img = ImageIO.read(ByteArrayInputStream(bytes))
        assertEquals(13, img.width)
        assertEquals(7, img.height)
    }

    // ---- framing ----

    @Test
    fun payloadSizeFollowsMtu() {
        assertEquals(496, BadgeFraming.payloadSize(512))
        assertEquals(7, BadgeFraming.payloadSize(23))
        assertEquals(11, BadgeFraming.payloadSize(16))
    }

    @Test
    fun multiPacketHeadersCountDown() {
        val packets = BadgeFraming.frame(ByteArray(1000) { it.toByte() }, 5, 496)
        assertEquals(3, packets.size)
        packets.forEachIndexed { i, p ->
            assertEquals(0xB0, p[0].toInt() and 0xFF)
            assertEquals(3, ((p[2].toInt() and 0xFF) shl 8) or (p[3].toInt() and 0xFF))
            assertEquals(2 - i, ((p[4].toInt() and 0xFF) shl 8) or (p[5].toInt() and 0xFF))
            assertEquals(0, BadgeFraming.checksum(p))
        }
    }

    // ---- messages ----

    @Test
    fun activationMessageMatchesVendorApp() {
        val name = BadgePolicy.randomName(Random(3))
        val text = BadgeMessages.activation(name).decodeToString()
        assertEquals("""{"type":13,"filename":"{"type":13,"bglight":0,"breather":0,"devname":"$name"}"}""", text)
        val badge = SimulatedBadge()
        BadgeFraming.frame(text.encodeToByteArray(), BadgeCommand.Settings.code, BadgeFraming.payloadSize(23)).forEach(badge::write)
        assertTrue(badge.violations.isEmpty(), badge.violations.toString())
        assertEquals(name, badge.name)
    }

    @Test
    fun activationRejectsNamesTheVendorNeverSends() {
        kotlin.test.assertFailsWith<IllegalArgumentException> { BadgeMessages.activation("My \"badge\"") }
    }

    @Test
    fun statusFrameFromSpecIsParsed() {
        val json = """{"type":13,"allspace":16384,"freespace":5624,"devname":"","size":104,"brand":0}"""
        val frame = byteArrayOf(0xA0.toByte(), 0x0D, 0, 0, json.length.toByte()) + json.encodeToByteArray() + byteArrayOf(0xA1.toByte())
        val info = assertIs<DeviceInfoResult.Parsed>(DeviceInfoParser.parse(frame)).info
        assertTrue(info.needsName)
        assertEquals(16384L, info.totalSpaceKb)
        assertEquals(5624L, info.freeSpaceKb)
        assertEquals(104L, info.storedItems)
        assertIs<DeviceInfoResult.Malformed>(DeviceInfoParser.parse(byteArrayOf(0xA0.toByte(), 13, 0)))
    }

    // ---- containers ----

    @Test
    fun aFileCutOffByADroppedLinkIsDiscardedAndTheNextOneArrives() {
        val bin = BadgeBin.image(BadgeBin.Frame(jpeg(), side, side))
        val packets = BadgeFraming.frame(BadgeMessages.file(BadgeCommand.StaticImage, bin), BadgeCommand.StaticImage.code, BadgeFraming.payloadSize(247))
        assertTrue(packets.size > 2)
        val badge = SimulatedBadge()
        packets.take(packets.size / 2).forEach(badge::write)
        badge.linkDropped()
        send(badge, BadgeCommand.StaticImage, bin, mtu = 247)
        assertTrue(badge.violations.isEmpty(), badge.violations.toString())
        assertEquals(1, badge.received.size)
    }

    @Test
    fun staticImageMatchesSpecLayout() {
        val j = jpeg()
        val bin = BadgeBin.image(BadgeBin.Frame(j, side, side))
        assertEquals(36 + j.size, bin.size)
        val badge = SimulatedBadge()
        send(badge, BadgeCommand.StaticImage, bin)
        assertTrue(badge.violations.isEmpty(), badge.violations.toString())
        assertContentEquals(j, assertIs<SimulatedBadge.Received.Picture>(badge.received.single()).jpeg)
        assertEquals(6, BadgeCommand.StaticImage.code)
    }

    @Test
    fun animationHeaderMatchesSpec() {
        val frames = List(12) { BadgeBin.Frame(jpeg(it, 75), side, side) }
        val bin = BadgeBin.animation(frames, 80)
        fun u32(at: Int) = (bin[at].toInt() and 0xFF) or ((bin[at + 1].toInt() and 0xFF) shl 8) or
            ((bin[at + 2].toInt() and 0xFF) shl 16) or ((bin[at + 3].toInt() and 0xFF) shl 24)
        assertEquals(0x12345678, u32(0))
        assertEquals(24, u32(4))
        assertEquals(12, u32(8))
        assertEquals(80, u32(12))
        assertEquals("200m", bin.copyOfRange(16, 20).decodeToString())
        assertEquals(bin.size - 1, u32(20))
        assertEquals("0000", bin.copyOfRange(24, 28).decodeToString())
        assertEquals(0, u32(28))
        assertEquals(32 + 12 * 16 + frames.sumOf { 32 + it.jpeg.size }, bin.size)

        val badge = SimulatedBadge()
        send(badge, BadgeCommand.Animation, bin, mtu = 23)
        assertTrue(badge.violations.isEmpty(), badge.violations.toString())
        val anim = assertIs<SimulatedBadge.Received.Animation>(badge.received.single())
        assertEquals(80, anim.frameTimeMs)
        frames.zip(anim.frames).forEach { (a, b) -> assertContentEquals(a.jpeg, b.jpeg) }
    }

    @Test
    fun unsafeAnimationsAreRefused() {
        val f = BadgeBin.Frame(jpeg(), side, side)
        assertFailsWith<IllegalArgumentException> { BadgeBin.animation(listOf(f, f), 0) }
        assertFailsWith<IllegalArgumentException> { BadgeBin.animation(listOf(f), 100) }
    }

    @Test
    fun badgeRejectsSubsampledJpeg() {
        val j = jpeg()
        val sof = (0 until j.size - 1).first { j[it] == 0xFF.toByte() && j[it + 1] == 0xC0.toByte() }
        val subsampled = j.copyOf().also { it[sof + 11] = 0x22 }
        val badge = SimulatedBadge()
        send(badge, BadgeCommand.StaticImage, BadgeBin.image(BadgeBin.Frame(subsampled, side, side)))
        assertTrue(badge.violations.any { "4:4:4" in it.message }, badge.violations.toString())
        assertTrue(badge.received.isEmpty())
    }

    @Test
    fun badgeRejectsCorruption() {
        val packets = BadgeFraming.frame(BadgeMessages.file(BadgeCommand.StaticImage, BadgeBin.image(BadgeBin.Frame(jpeg(), side, side))), 6, 496)
        packets[1][20] = (packets[1][20] + 1).toByte()
        val badge = SimulatedBadge()
        packets.forEach(badge::write)
        assertTrue(badge.violations.any { it.message == "checksum mismatch" })
    }

    @Test
    fun policyMatchesVendorDefaults() {
        assertEquals(15, BadgePolicy.randomName(Random(7)).length)
        assertEquals(93, BadgePolicy.imageQuality(high = false))
        assertEquals(75, BadgePolicy.animationQuality(10, high = false))
        assertEquals(90, BadgePolicy.animationQuality(9, high = false))
    }
}
