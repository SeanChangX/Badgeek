package io.github.seanchangx.badgeek.protocol

/**
 * Wire framing for messages written to the badge's write characteristic (`bb01`).
 *
 * Every message is split into packets of the form
 * `B0 | cmd | total(u16 BE) | remaining(u16 BE) | len(u16 BE) | data | checksum`,
 * where `total` is 0 for a single-packet message, `remaining` counts down to 0 and
 * `checksum` makes the byte sum of the whole packet 0 mod 256.
 */
object BadgeFraming {
    const val MAGIC: Int = 0xB0
    const val HEADER_SIZE: Int = 8
    const val OVERHEAD: Int = HEADER_SIZE + 1

    private const val ATT_HEADER = 3
    private const val SAFETY_MARGIN = 4
    private const val FALLBACK_PAYLOAD = 11

    /** Data bytes carried by one packet for a negotiated ATT MTU. */
    fun payloadSize(mtu: Int): Int {
        val payload = mtu - ATT_HEADER - OVERHEAD - SAFETY_MARGIN
        return if (payload > 0) payload else FALLBACK_PAYLOAD
    }

    /** Splits [message] into ready-to-write packets for command byte [cmd]. */
    fun frame(message: ByteArray, cmd: Int, payloadSize: Int): List<ByteArray> {
        require(cmd in 0..0xFF) { "cmd must fit in one byte: $cmd" }
        require(payloadSize > 0) { "payloadSize must be positive: $payloadSize" }
        val count = if (message.size > payloadSize) (message.size + payloadSize - 1) / payloadSize else 1
        require(count <= 0xFFFF) { "message needs $count packets; the header allows at most 65535" }
        val totalField = if (count >= 2) count else 0
        return List(count) { i ->
            val from = i * payloadSize
            val to = minOf(from + payloadSize, message.size)
            packet(cmd, totalField, count - i - 1, message, from, to)
        }
    }

    private fun packet(cmd: Int, total: Int, remaining: Int, src: ByteArray, from: Int, to: Int): ByteArray {
        val len = to - from
        val out = ByteArray(HEADER_SIZE + len + 1)
        out[0] = MAGIC.toByte()
        out[1] = cmd.toByte()
        out.putU16be(2, total)
        out.putU16be(4, remaining)
        out.putU16be(6, len)
        src.copyInto(out, HEADER_SIZE, from, to)
        out[out.size - 1] = checksum(out, out.size - 1).toByte()
        return out
    }

    /** Two's-complement of the byte sum of `bytes[0 until length]`. */
    fun checksum(bytes: ByteArray, length: Int = bytes.size): Int {
        var sum = 0
        for (i in 0 until length) sum += bytes[i].toInt() and 0xFF
        return (-sum) and 0xFF
    }

    private fun ByteArray.putU16be(offset: Int, value: Int) {
        this[offset] = (value ushr 8).toByte()
        this[offset + 1] = value.toByte()
    }
}
