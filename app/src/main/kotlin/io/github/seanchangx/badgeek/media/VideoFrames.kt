package io.github.seanchangx.badgeek.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Frames of a video at given times, decoded in one forward pass, the way video editors do it.
 *
 * Asking [MediaMetadataRetriever] for each frame separately makes it seek back to the previous
 * key frame and decode forward every time, so a 9-second clip from a phone video (key frames
 * about a second apart) costs hundreds of decodes. Here the decoder starts once at the key frame
 * before the first time and runs to the last, keeping only the frames that are needed.
 */
internal object VideoFrames {
    private const val TIMEOUT_US = 10_000L

    /**
     * Frames for [timesMs] (ascending), longest side [maxSide] px, upright. Returns null when this
     * video can't be decoded this way (for example 10-bit HDR output); the caller then falls back
     * to [MediaMetadataRetriever]. [active] is polled so a newer request can stop this one.
     */
    fun decode(context: Context, uri: Uri, timesMs: LongArray, maxSide: Int, active: () -> Boolean): List<Bitmap>? {
        if (timesMs.isEmpty()) return emptyList()
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: return null
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            val rotation = rotationOf(context, uri, format)
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }
            extractor.seekTo(timesMs.first() * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            val out = ArrayList<Bitmap>(timesMs.size)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var last: Bitmap? = null
            while (out.size < timesMs.size) {
                if (!active()) return null
                if (!inputDone) {
                    val i = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (i >= 0) {
                        val size = extractor.readSampleData(codec.getInputBuffer(i)!!, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(i, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                if (o < 0) continue
                val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                val ptsMs = info.presentationTimeUs / 1000
                // Each wanted time takes the first frame at or after it.
                if (info.size > 0 && ptsMs >= timesMs[out.size]) {
                    val image = codec.getOutputImage(o) ?: return null
                    val frame = image.use { toBitmap(it, maxSide, rotation) } ?: return null
                    while (out.size < timesMs.size && ptsMs >= timesMs[out.size]) out += frame
                    last = frame
                }
                codec.releaseOutputBuffer(o, false)
                if (eos) {
                    // Times past the last frame repeat it, as a player would hold the last frame.
                    val hold = last ?: return null
                    while (out.size < timesMs.size) out += hold
                }
            }
            return out
        } catch (e: Exception) {
            return null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    private fun rotationOf(context: Context, uri: Uri, format: MediaFormat): Int {
        if (format.containsKey(MediaFormat.KEY_ROTATION)) return format.getInteger(MediaFormat.KEY_ROTATION)
        return runCatching {
            MediaMetadataRetriever().use { mmr ->
                mmr.setDataSource(context, uri)
                mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            }
        }.getOrDefault(0)
    }

    /**
     * 8-bit YUV 4:2:0 to ARGB, sampled straight down to the output size (nearest neighbour; the
     * frame is resampled again when it is framed for the badge). BT.709 for HD video, BT.601 below,
     * limited range as phone cameras record.
     */
    private fun toBitmap(image: Image, maxSide: Int, rotation: Int): Bitmap? {
        if (image.format != ImageFormat.YUV_420_888) return null
        val crop = image.cropRect
        val w = crop.width()
        val h = crop.height()
        val scale = minOf(1f, maxSide.toFloat() / max(w, h))
        val ow = max(1, (w * scale).roundToInt())
        val oh = max(1, (h * scale).roundToInt())
        val (yP, uP, vP) = image.planes
        val y = yP.buffer; val u = uP.buffer; val v = vP.buffer
        val yRow = yP.rowStride; val yPix = yP.pixelStride
        val uRow = uP.rowStride; val uPix = uP.pixelStride
        val vRow = vP.rowStride; val vPix = vP.pixelStride
        val hd = h >= 720 || w >= 1280
        val pixels = IntArray(ow * oh)
        for (oy in 0 until oh) {
            val sy = crop.top + oy * h / oh
            val cy = sy / 2
            for (ox in 0 until ow) {
                val sx = crop.left + ox * w / ow
                val cx = sx / 2
                val c = (y.get(sy * yRow + sx * yPix).toInt() and 0xFF) - 16
                val d = (u.get(cy * uRow + cx * uPix).toInt() and 0xFF) - 128
                val e = (v.get(cy * vRow + cx * vPix).toInt() and 0xFF) - 128
                val r: Int; val g: Int; val b: Int
                if (hd) {
                    r = (298 * c + 459 * e + 128) shr 8
                    g = (298 * c - 55 * d - 136 * e + 128) shr 8
                    b = (298 * c + 541 * d + 128) shr 8
                } else {
                    r = (298 * c + 409 * e + 128) shr 8
                    g = (298 * c - 100 * d - 208 * e + 128) shr 8
                    b = (298 * c + 516 * d + 128) shr 8
                }
                pixels[oy * ow + ox] = (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
            }
        }
        val bmp = Bitmap.createBitmap(pixels, ow, oh, Bitmap.Config.ARGB_8888)
        if (rotation % 360 == 0) return bmp
        return Bitmap.createBitmap(bmp, 0, 0, ow, oh, Matrix().apply { postRotate(rotation.toFloat()) }, true)
    }

    private inline fun <T> Image.use(block: (Image) -> T): T = try { block(this) } finally { close() }
}
