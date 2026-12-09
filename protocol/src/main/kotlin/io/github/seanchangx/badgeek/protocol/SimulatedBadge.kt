package io.github.seanchangx.badgeek.protocol

/**
 * A badge model that consumes the packets an app writes and checks them the way the firmware
 * must: magic, checksum, length, countdown and message reassembly, then the `.bin` container and
 * the JPEG inside it (the firmware only displays 360×360 4:4:4 baseline JPEGs).
 *
 * It exists for tests and for the in-app demo badge. Rules come from `docs/protocol.md`; anything
 * it cannot validate is reported as a [Violation] rather than guessed.
 */
class SimulatedBadge(
    var name: String = "",
    val totalSpaceKb: Long = 16_384,
    var freeSpaceKb: Long = 16_384,
) {
    data class Violation(val message: String)

    sealed interface Received {
        data class Settings(val deviceName: String, val rawText: String) : Received
        data class Picture(val width: Int, val height: Int, val jpeg: ByteArray) : Received
        data class Animation(val frameTimeMs: Int, val frames: List<Picture>) : Received
    }

    val received = mutableListOf<Received>()
    val violations = mutableListOf<Violation>()
    private var storedItems = 0

    private var pendingCmd = -1
    private var pendingTotal = 0
    private var expectedRemaining = -1
    private val buffer = java.io.ByteArrayOutputStream()

    /** The status frame the badge pushes about once a second: `A0 | 0D | 00 | LEN(BE) | JSON | A1`. */
    fun statusNotification(): ByteArray {
        val json = ("{\"type\":13,\"allspace\":$totalSpaceKb,\"freespace\":$freeSpaceKb," +
            "\"devname\":\"$name\",\"size\":$storedItems,\"brand\":0}").encodeToByteArray()
        return byteArrayOf(0xA0.toByte(), 0x0D, 0, (json.size ushr 8).toByte(), json.size.toByte()) +
            json + byteArrayOf(0xA1.toByte())
    }

    /** The link dropped: a message still arriving is thrown away, as the badge does with a cut-off file. */
    fun linkDropped() {
        expectedRemaining = -1
        buffer.reset()
    }

    fun write(packet: ByteArray) {
        if (packet.size < BadgeFraming.OVERHEAD) return fail("packet shorter than header")
        if ((packet[0].toInt() and 0xFF) != BadgeFraming.MAGIC) return fail("bad magic")
        if (BadgeFraming.checksum(packet) != 0) return fail("checksum mismatch")
        val cmd = packet[1].toInt() and 0xFF
        val total = u16be(packet, 2)
        val remaining = u16be(packet, 4)
        val len = u16be(packet, 6)
        if (BadgeFraming.HEADER_SIZE + len + 1 != packet.size) return fail("length field $len does not match packet")
        if (expectedRemaining < 0) {
            pendingCmd = cmd; pendingTotal = total; buffer.reset()
            if (total == 1) return fail("single-packet message must send total=0")
            val expectedFirst = if (total == 0) 0 else total - 1
            if (remaining != expectedFirst) return fail("first packet remaining=$remaining, expected $expectedFirst")
        } else if (cmd != pendingCmd || total != pendingTotal || remaining != expectedRemaining) {
            return fail("out-of-order packet (cmd=$cmd remaining=$remaining)")
        }
        buffer.write(packet, BadgeFraming.HEADER_SIZE, len)
        if (remaining == 0) {
            expectedRemaining = -1
            complete(cmd, buffer.toByteArray())
        } else {
            expectedRemaining = remaining - 1
        }
    }

    private fun complete(cmd: Int, message: ByteArray) {
        when (cmd) {
            BadgeCommand.Settings.code -> settings(message.decodeToString())
            BadgeCommand.StaticImage.code, BadgeCommand.Animation.code -> {
                val head = "{\"type\":$cmd,\"data\":".encodeToByteArray()
                if (message.size < head.size + 1 || !message.copyOfRange(0, head.size).contentEquals(head) ||
                    message.last() != '}'.code.toByte()
                ) return fail("file message envelope is wrong")
                val bin = message.copyOfRange(head.size, message.size - 1)
                val parsed = if (cmd == BadgeCommand.Animation.code) parseAnimation(bin) else parseImage(bin)
                parsed?.let {
                    received += it
                    storedItems++
                    freeSpaceKb = (freeSpaceKb - (bin.size + 1023) / 1024).coerceAtLeast(0)
                }
            }
            else -> fail("unknown command $cmd")
        }
    }

    private fun settings(text: String) {
        val m = ACTIVATION.matchEntire(text) ?: return fail("settings message is not the vendor activation format: $text")
        val devname = m.groupValues[1]
        name = devname
        received += Received.Settings(devname, text)
    }

    private companion object {
        val ACTIVATION = Regex("""\{"type":13,"filename":"\{"type":13,"bglight":0,"breather":0,"devname":"([^"]*)"\}"\}""")
    }

    private fun parseImage(bin: ByteArray): Received.Picture? {
        if (bin.size < 36 || bin[0] != 'I'.code.toByte() || bin[1] != 'M'.code.toByte() || bin[2] != 'B'.code.toByte() || bin[3] != 0.toByte()) {
            fail("IMB magic missing"); return null
        }
        if (u32(bin, 4) != 4 || u32(bin, 20) != 36) { fail("IMB header fields wrong"); return null }
        return parseRecord(bin, 4)
    }

    private fun parseAnimation(bin: ByteArray): Received.Animation? {
        if (bin.size < 32 || u32(bin, 0) != 0x12345678) { fail("animation magic missing"); return null }
        val n = u32(bin, 8)
        val delay = u32(bin, 12)
        when {
            n < 2 -> { fail("animation needs at least two frames"); return null }
            u32(bin, 4) != 24 -> { fail("animation declared header must be 24"); return null }
            delay <= 0 -> { fail("frame delay 0 hangs the badge"); return null }
            bin.copyOfRange(16, 20).decodeToString() != "200m" -> { fail("interval tag wrong"); return null }
            u32(bin, 20) != bin.size - 1 -> { fail("length field wrong"); return null }
            bin.copyOfRange(24, 28).decodeToString() != "0000" -> { fail("interval padding wrong"); return null }
            u32(bin, 28) != 0 -> { fail("reserved header word not zero"); return null }
        }
        val first = 32 + n * 16
        val frames = ArrayList<Received.Picture>(n)
        var expected = first
        for (k in 0 until n) {
            val entry = 32 + k * 16
            if (bin.copyOfRange(entry, entry + 12).decodeToString() != BadgeBin.frameName(k)) { fail("frame name $k wrong"); return null }
            val at = u32(bin, entry + 12)
            if (at != expected) { fail("frame $k offset $at, expected $expected"); return null }
            val record = parseRecord(bin, at) ?: return null
            frames += record
            expected = at + 32 + record.jpeg.size
            val link = if (k == n - 1) first else expected
            if (u32(bin, at + 4) != link) { fail("frame $k links to ${u32(bin, at + 4)}, expected $link"); return null }
        }
        if (expected != bin.size) { fail("trailing bytes after last frame"); return null }
        return Received.Animation(delay, frames)
    }

    private fun parseRecord(bin: ByteArray, at: Int): Received.Picture? {
        if (at + 32 > bin.size || u32(bin, at) != at || bin[at + 8].toInt() != 0x0B || u32(bin, at + 16) != at + 32) {
            fail("frame record at $at malformed"); return null
        }
        val len = u32(bin, at + 20)
        if (at + 32 + len > bin.size) { fail("frame at $at overruns file"); return null }
        val jpeg = bin.copyOfRange(at + 32, at + 32 + len)
        if (len < 4 || jpeg[0] != 0xFF.toByte() || jpeg[1] != 0xD8.toByte()) { fail("frame at $at is not a JPEG"); return null }
        val sampling = Jpeg444.samplingFactors(jpeg)
        if (sampling == null || sampling.any { it != 0x11 }) {
            fail("frame at $at is not a baseline 4:4:4 JPEG (sampling $sampling); the badge stores it but shows nothing")
            return null
        }
        val w = u16le(bin, at + 12)
        val h = u16le(bin, at + 14)
        if (w != BadgeBin.SCREEN_SIDE || h != BadgeBin.SCREEN_SIDE) { fail("frame at $at is ${w}x$h; the badge shows only 360x360"); return null }
        return Received.Picture(w, h, jpeg)
    }

    private fun fail(message: String) {
        violations += Violation(message)
        expectedRemaining = -1
    }

    private fun u16be(b: ByteArray, at: Int) = ((b[at].toInt() and 0xFF) shl 8) or (b[at + 1].toInt() and 0xFF)
    private fun u16le(b: ByteArray, at: Int) = (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8)
    private fun u32(b: ByteArray, at: Int) =
        (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8) or
            ((b[at + 2].toInt() and 0xFF) shl 16) or ((b[at + 3].toInt() and 0xFF) shl 24)
}
