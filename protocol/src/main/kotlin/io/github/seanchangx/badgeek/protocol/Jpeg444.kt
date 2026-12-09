package io.github.seanchangx.badgeek.protocol

import java.io.ByteArrayOutputStream
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Baseline JPEG encoder that always writes 4:4:4 (no chroma subsampling).
 *
 * The badge firmware only displays 4:4:4 JPEGs. A 4:2:0 file, which is what Android's
 * `Bitmap.compress` and browsers produce, is stored by the badge but never shown.
 * Tables are the standard ones from ITU-T T.81 Annex K with IJG quality scaling.
 */
object Jpeg444 {
    /** Encodes [argb] pixels (row-major, `width * height`) at [quality] 1–100. */
    fun encode(argb: IntArray, width: Int, height: Int, quality: Int): ByteArray {
        require(width in 1..0xFFFF && height in 1..0xFFFF) { "size out of range: ${width}x$height" }
        require(argb.size >= width * height) { "pixel array too small" }
        val q = quality.coerceIn(1, 100)
        val lumaQ = scaledTable(LUMA_Q, q)
        val chromaQ = scaledTable(CHROMA_Q, q)
        val out = ByteArrayOutputStream(width * height / 2 + 1024)
        writeHeaders(out, width, height, lumaQ, chromaQ)

        val bits = BitWriter(out)
        val yBlock = FloatArray(64)
        val cbBlock = FloatArray(64)
        val crBlock = FloatArray(64)
        var dcY = 0
        var dcCb = 0
        var dcCr = 0
        val lumaDiv = divisors(lumaQ)
        val chromaDiv = divisors(chromaQ)
        for (by in 0 until (height + 7) / 8) {
            for (bx in 0 until (width + 7) / 8) {
                for (i in 0 until 64) {
                    val x = minOf(bx * 8 + (i and 7), width - 1)
                    val y = minOf(by * 8 + (i ushr 3), height - 1)
                    val p = argb[y * width + x]
                    val r = (p ushr 16) and 0xFF
                    val g = (p ushr 8) and 0xFF
                    val b = p and 0xFF
                    yBlock[i] = 0.299f * r + 0.587f * g + 0.114f * b - 128f
                    cbBlock[i] = -0.168736f * r - 0.331264f * g + 0.5f * b
                    crBlock[i] = 0.5f * r - 0.418688f * g - 0.081312f * b
                }
                dcY = encodeBlock(bits, yBlock, lumaDiv, dcY, DC_LUMA, AC_LUMA)
                dcCb = encodeBlock(bits, cbBlock, chromaDiv, dcCb, DC_CHROMA, AC_CHROMA)
                dcCr = encodeBlock(bits, crBlock, chromaDiv, dcCr, DC_CHROMA, AC_CHROMA)
            }
        }
        bits.flush()
        out.write(0xFF); out.write(0xD9)
        return out.toByteArray()
    }

    /** Returns the sampling byte of each component in the first SOF0 marker, or null if absent. */
    fun samplingFactors(jpeg: ByteArray): List<Int>? {
        var i = 2
        while (i + 4 <= jpeg.size) {
            if (jpeg[i] != 0xFF.toByte()) return null
            val marker = jpeg[i + 1].toInt() and 0xFF
            val len = ((jpeg[i + 2].toInt() and 0xFF) shl 8) or (jpeg[i + 3].toInt() and 0xFF)
            if (marker == 0xC0) {
                val comps = jpeg[i + 9].toInt() and 0xFF
                return List(comps) { c -> jpeg[i + 11 + c * 3].toInt() and 0xFF }
            }
            if (marker == 0xDA) return null
            i += 2 + len
        }
        return null
    }

    // ---- encoding internals ----

    private class Huffman(bits: IntArray, values: IntArray) {
        val code = IntArray(256)
        val size = IntArray(256)
        val bitsSpec = bits
        val valuesSpec = values

        init {
            var c = 0
            var k = 0
            for (len in 1..16) {
                repeat(bits[len - 1]) {
                    val v = values[k++]
                    code[v] = c
                    size[v] = len
                    c++
                }
                c = c shl 1
            }
        }
    }

    private class BitWriter(private val out: ByteArrayOutputStream) {
        private var acc = 0
        private var count = 0

        fun write(value: Int, length: Int) {
            for (i in length - 1 downTo 0) {
                acc = (acc shl 1) or ((value ushr i) and 1)
                if (++count == 8) emit()
            }
        }

        private fun emit() {
            out.write(acc)
            if (acc == 0xFF) out.write(0)
            acc = 0
            count = 0
        }

        fun flush() {
            if (count > 0) write((1 shl (8 - count)) - 1, 8 - count)
        }
    }

    private fun encodeBlock(bits: BitWriter, block: FloatArray, div: FloatArray, prevDc: Int, dc: Huffman, ac: Huffman): Int {
        val coef = fdct(block)
        val zz = IntArray(64)
        for (i in 0 until 64) zz[i] = (coef[ZIGZAG[i]] / div[ZIGZAG[i]]).roundToInt()
        val diff = zz[0] - prevDc
        val dcCat = category(diff)
        bits.write(dc.code[dcCat], dc.size[dcCat])
        if (dcCat > 0) bits.write(amplitude(diff, dcCat), dcCat)
        var run = 0
        for (i in 1 until 64) {
            val v = zz[i]
            if (v == 0) { run++; continue }
            while (run > 15) { bits.write(ac.code[0xF0], ac.size[0xF0]); run -= 16 }
            val cat = category(v)
            val sym = (run shl 4) or cat
            bits.write(ac.code[sym], ac.size[sym])
            bits.write(amplitude(v, cat), cat)
            run = 0
        }
        if (run > 0) bits.write(ac.code[0x00], ac.size[0x00])
        return zz[0]
    }

    private fun category(v: Int): Int {
        var a = if (v < 0) -v else v
        var n = 0
        while (a > 0) { a = a ushr 1; n++ }
        return n
    }

    private fun amplitude(v: Int, cat: Int): Int = if (v >= 0) v else v + (1 shl cat) - 1

    /** Separable 2-D DCT-II with JPEG normalisation. Index = row * 8 + column. */
    private fun fdct(block: FloatArray): FloatArray {
        val tmp = FloatArray(64)
        val out = FloatArray(64)
        for (r in 0 until 8) for (u in 0 until 8) {
            var s = 0f
            for (x in 0 until 8) s += block[r * 8 + x] * COS[x * 8 + u]
            tmp[r * 8 + u] = s * C[u] / 2f
        }
        for (u in 0 until 8) for (v in 0 until 8) {
            var s = 0f
            for (y in 0 until 8) s += tmp[y * 8 + u] * COS[y * 8 + v]
            out[v * 8 + u] = s * C[v] / 2f
        }
        return out
    }

    private fun scaledTable(base: IntArray, quality: Int): IntArray {
        val scale = if (quality < 50) 5000 / quality else 200 - quality * 2
        return IntArray(64) { ((base[it] * scale + 50) / 100).coerceIn(1, 255) }
    }

    private fun divisors(table: IntArray) = FloatArray(64) { table[it].toFloat() }

    private fun writeHeaders(out: ByteArrayOutputStream, w: Int, h: Int, lumaQ: IntArray, chromaQ: IntArray) {
        fun u16(v: Int) { out.write(v ushr 8); out.write(v and 0xFF) }
        out.write(0xFF); out.write(0xD8)
        // APP0 JFIF 1.01, no thumbnail
        out.write(0xFF); out.write(0xE0); u16(16)
        out.write("JFIF".toByteArray()); out.write(0); out.write(1); out.write(1); out.write(0); u16(1); u16(1); out.write(0); out.write(0)
        // DQT: two 8-bit tables in zigzag order
        out.write(0xFF); out.write(0xDB); u16(2 + 2 * 65)
        out.write(0); for (i in 0 until 64) out.write(lumaQ[ZIGZAG[i]])
        out.write(1); for (i in 0 until 64) out.write(chromaQ[ZIGZAG[i]])
        // SOF0: three components, all sampled 1x1 (4:4:4)
        out.write(0xFF); out.write(0xC0); u16(17); out.write(8); u16(h); u16(w); out.write(3)
        out.write(1); out.write(0x11); out.write(0)
        out.write(2); out.write(0x11); out.write(1)
        out.write(3); out.write(0x11); out.write(1)
        // DHT: standard tables
        val tables = listOf(0x00 to DC_LUMA, 0x10 to AC_LUMA, 0x01 to DC_CHROMA, 0x11 to AC_CHROMA)
        out.write(0xFF); out.write(0xC4); u16(2 + tables.sumOf { 17 + it.second.valuesSpec.size })
        for ((id, t) in tables) { out.write(id); t.bitsSpec.forEach(out::write); t.valuesSpec.forEach(out::write) }
        // SOS
        out.write(0xFF); out.write(0xDA); u16(12); out.write(3)
        out.write(1); out.write(0x00); out.write(2); out.write(0x11); out.write(3); out.write(0x11)
        out.write(0); out.write(63); out.write(0)
    }

    private val C = FloatArray(8) { if (it == 0) (1 / sqrt(2.0)).toFloat() else 1f }
    private val COS = FloatArray(64) { i -> cos((2 * (i / 8) + 1) * (i % 8) * Math.PI / 16).toFloat() }

    private val ZIGZAG = intArrayOf(
        0, 1, 8, 16, 9, 2, 3, 10, 17, 24, 32, 25, 18, 11, 4, 5,
        12, 19, 26, 33, 40, 48, 41, 34, 27, 20, 13, 6, 7, 14, 21, 28,
        35, 42, 49, 56, 57, 50, 43, 36, 29, 22, 15, 23, 30, 37, 44, 51,
        58, 59, 52, 45, 38, 31, 39, 46, 53, 60, 61, 54, 47, 55, 62, 63,
    )

    private val LUMA_Q = intArrayOf(
        16, 11, 10, 16, 24, 40, 51, 61, 12, 12, 14, 19, 26, 58, 60, 55,
        14, 13, 16, 24, 40, 57, 69, 56, 14, 17, 22, 29, 51, 87, 80, 62,
        18, 22, 37, 56, 68, 109, 103, 77, 24, 35, 55, 64, 81, 104, 113, 92,
        49, 64, 78, 87, 103, 121, 120, 101, 72, 92, 95, 98, 112, 100, 103, 99,
    )
    private val CHROMA_Q = intArrayOf(
        17, 18, 24, 47, 99, 99, 99, 99, 18, 21, 26, 66, 99, 99, 99, 99,
        24, 26, 56, 99, 99, 99, 99, 99, 47, 66, 99, 99, 99, 99, 99, 99,
        99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99,
        99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99, 99,
    )

    private val DC_LUMA = Huffman(
        intArrayOf(0, 1, 5, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0, 0, 0),
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11),
    )
    private val DC_CHROMA = Huffman(
        intArrayOf(0, 3, 1, 1, 1, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0),
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11),
    )
    private val AC_LUMA = Huffman(
        intArrayOf(0, 2, 1, 3, 3, 2, 4, 3, 5, 5, 4, 4, 0, 0, 1, 0x7d),
        intArrayOf(
            0x01, 0x02, 0x03, 0x00, 0x04, 0x11, 0x05, 0x12, 0x21, 0x31, 0x41, 0x06, 0x13, 0x51, 0x61, 0x07,
            0x22, 0x71, 0x14, 0x32, 0x81, 0x91, 0xa1, 0x08, 0x23, 0x42, 0xb1, 0xc1, 0x15, 0x52, 0xd1, 0xf0,
            0x24, 0x33, 0x62, 0x72, 0x82, 0x09, 0x0a, 0x16, 0x17, 0x18, 0x19, 0x1a, 0x25, 0x26, 0x27, 0x28,
            0x29, 0x2a, 0x34, 0x35, 0x36, 0x37, 0x38, 0x39, 0x3a, 0x43, 0x44, 0x45, 0x46, 0x47, 0x48, 0x49,
            0x4a, 0x53, 0x54, 0x55, 0x56, 0x57, 0x58, 0x59, 0x5a, 0x63, 0x64, 0x65, 0x66, 0x67, 0x68, 0x69,
            0x6a, 0x73, 0x74, 0x75, 0x76, 0x77, 0x78, 0x79, 0x7a, 0x83, 0x84, 0x85, 0x86, 0x87, 0x88, 0x89,
            0x8a, 0x92, 0x93, 0x94, 0x95, 0x96, 0x97, 0x98, 0x99, 0x9a, 0xa2, 0xa3, 0xa4, 0xa5, 0xa6, 0xa7,
            0xa8, 0xa9, 0xaa, 0xb2, 0xb3, 0xb4, 0xb5, 0xb6, 0xb7, 0xb8, 0xb9, 0xba, 0xc2, 0xc3, 0xc4, 0xc5,
            0xc6, 0xc7, 0xc8, 0xc9, 0xca, 0xd2, 0xd3, 0xd4, 0xd5, 0xd6, 0xd7, 0xd8, 0xd9, 0xda, 0xe1, 0xe2,
            0xe3, 0xe4, 0xe5, 0xe6, 0xe7, 0xe8, 0xe9, 0xea, 0xf1, 0xf2, 0xf3, 0xf4, 0xf5, 0xf6, 0xf7, 0xf8,
            0xf9, 0xfa,
        ),
    )
    private val AC_CHROMA = Huffman(
        intArrayOf(0, 2, 1, 2, 4, 4, 3, 4, 7, 5, 4, 4, 0, 1, 2, 0x77),
        intArrayOf(
            0x00, 0x01, 0x02, 0x03, 0x11, 0x04, 0x05, 0x21, 0x31, 0x06, 0x12, 0x41, 0x51, 0x07, 0x61, 0x71,
            0x13, 0x22, 0x32, 0x81, 0x08, 0x14, 0x42, 0x91, 0xa1, 0xb1, 0xc1, 0x09, 0x23, 0x33, 0x52, 0xf0,
            0x15, 0x62, 0x72, 0xd1, 0x0a, 0x16, 0x24, 0x34, 0xe1, 0x25, 0xf1, 0x17, 0x18, 0x19, 0x1a, 0x26,
            0x27, 0x28, 0x29, 0x2a, 0x35, 0x36, 0x37, 0x38, 0x39, 0x3a, 0x43, 0x44, 0x45, 0x46, 0x47, 0x48,
            0x49, 0x4a, 0x53, 0x54, 0x55, 0x56, 0x57, 0x58, 0x59, 0x5a, 0x63, 0x64, 0x65, 0x66, 0x67, 0x68,
            0x69, 0x6a, 0x73, 0x74, 0x75, 0x76, 0x77, 0x78, 0x79, 0x7a, 0x82, 0x83, 0x84, 0x85, 0x86, 0x87,
            0x88, 0x89, 0x8a, 0x92, 0x93, 0x94, 0x95, 0x96, 0x97, 0x98, 0x99, 0x9a, 0xa2, 0xa3, 0xa4, 0xa5,
            0xa6, 0xa7, 0xa8, 0xa9, 0xaa, 0xb2, 0xb3, 0xb4, 0xb5, 0xb6, 0xb7, 0xb8, 0xb9, 0xba, 0xc2, 0xc3,
            0xc4, 0xc5, 0xc6, 0xc7, 0xc8, 0xc9, 0xca, 0xd2, 0xd3, 0xd4, 0xd5, 0xd6, 0xd7, 0xd8, 0xd9, 0xda,
            0xe2, 0xe3, 0xe4, 0xe5, 0xe6, 0xe7, 0xe8, 0xe9, 0xea, 0xf2, 0xf3, 0xf4, 0xf5, 0xf6, 0xf7, 0xf8,
            0xf9, 0xfa,
        ),
    )
}
