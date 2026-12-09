package io.github.seanchangx.badgeek.protocol

/**
 * Writers for the two `.bin` containers the badge plays. All integers are little-endian.
 * Both containers wrap baseline JPEG frames; encoding the JPEG is the caller's job.
 */
object BadgeBin {
    /** Edge length of the badge screen in pixels. */
    const val SCREEN_SIDE: Int = 360

    private const val RECORD_HEADER = 32
    private const val IMB_SELF_OFFSET = 4
    private const val ANIMATION_HEADER = 32
    private const val TABLE_ENTRY = 16
    private const val TABLE_NAME = 12
    private const val FRAME_MARKER = 0x0B
    private const val ANIMATION_MAGIC = 0x12345678
    private const val ANIMATION_TAG = "200ms"
    private const val DECLARED_HEADER = 24

    /** Longest animation the badge plays. */
    const val MAX_ANIMATION_MS: Int = 9_000

    /** A JPEG frame with the pixel size it was encoded at. */
    class Frame(val jpeg: ByteArray, val width: Int, val height: Int) {
        init {
            require(width in 1..0xFFFF && height in 1..0xFFFF) { "frame size out of range: ${width}x$height" }
        }
    }

    /** Static picture container (`IMB\0`), sent with command 6. */
    fun image(frame: Frame): ByteArray {
        val out = ByteArray(IMB_SELF_OFFSET + RECORD_HEADER + frame.jpeg.size)
        out[0] = 'I'.code.toByte(); out[1] = 'M'.code.toByte(); out[2] = 'B'.code.toByte(); out[3] = 0
        writeRecord(out, IMB_SELF_OFFSET, frame, next = frame.jpeg.size + RECORD_HEADER)
        return out
    }

    /**
     * Animation container: a 32-byte header, a table of 16-byte entries, then one record per frame.
     * Each record links to the next one and the last links back to the first.
     *
     * Header: magic, the constant 24 the vendor app writes (its header is really 32 bytes),
     * frame count, per-frame delay, then `"200m"`, total length − 1 and `"0000"`, then 0.
     *
     * @param frameTimeMs per-frame delay. Zero makes the firmware hang, so it is rejected.
     */
    fun animation(frames: List<Frame>, frameTimeMs: Int): ByteArray {
        require(frames.size >= 2) { "an animation needs at least two frames; send one frame as a picture" }
        require(frameTimeMs > 0) { "frameTimeMs must be positive; 0 hangs the badge" }
        val n = frames.size
        val firstRecord = ANIMATION_HEADER + n * TABLE_ENTRY
        val offsets = IntArray(n)
        var cursor = firstRecord
        for (k in 0 until n) {
            offsets[k] = cursor
            cursor += RECORD_HEADER + frames[k].jpeg.size
        }
        val out = ByteArray(cursor)
        out.putU32le(0, ANIMATION_MAGIC)
        out.putU32le(4, DECLARED_HEADER)
        out.putU32le(8, n)
        out.putU32le(12, frameTimeMs)
        ANIMATION_TAG.padEnd(TABLE_NAME, '0').encodeToByteArray().copyInto(out, 16)
        out.putU32le(20, out.size - 1)
        out.putU32le(28, 0)
        for (k in 0 until n) {
            val entry = ANIMATION_HEADER + k * TABLE_ENTRY
            frameName(k).encodeToByteArray().copyInto(out, entry)
            out.putU32le(entry + TABLE_NAME, offsets[k])
            writeRecord(out, offsets[k], frames[k], next = offsets[(k + 1) % n])
        }
        return out
    }

    /** Table name of frame [index]: `0000.jpg` padded to 12 characters with `0`. */
    fun frameName(index: Int): String = (index.toString().padStart(4, '0') + ".jpg").padEnd(TABLE_NAME, '0').take(TABLE_NAME)

    private fun writeRecord(out: ByteArray, offset: Int, frame: Frame, next: Int) {
        out.putU32le(offset, offset)
        out.putU32le(offset + 4, next)
        out[offset + 8] = FRAME_MARKER.toByte()
        out[offset + 9] = 0
        out.putU16le(offset + 10, 0)
        out.putU16le(offset + 12, frame.width)
        out.putU16le(offset + 14, frame.height)
        out.putU32le(offset + 16, offset + RECORD_HEADER)
        out.putU32le(offset + 20, frame.jpeg.size)
        out.putU32le(offset + 24, 0)
        out.putU32le(offset + 28, 0)
        frame.jpeg.copyInto(out, offset + RECORD_HEADER)
    }

    private fun ByteArray.putU16le(at: Int, v: Int) {
        this[at] = v.toByte(); this[at + 1] = (v ushr 8).toByte()
    }

    private fun ByteArray.putU32le(at: Int, v: Int) {
        this[at] = v.toByte(); this[at + 1] = (v ushr 8).toByte()
        this[at + 2] = (v ushr 16).toByte(); this[at + 3] = (v ushr 24).toByte()
    }
}
