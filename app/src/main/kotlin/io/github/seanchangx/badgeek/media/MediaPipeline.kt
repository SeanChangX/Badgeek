package io.github.seanchangx.badgeek.media

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.bumptech.glide.gifdecoder.GifDecoder
import com.bumptech.glide.gifdecoder.StandardGifDecoder
import io.github.seanchangx.badgeek.protocol.BadgeBin
import io.github.seanchangx.badgeek.protocol.BadgeCommand
import io.github.seanchangx.badgeek.protocol.BadgePolicy
import io.github.seanchangx.badgeek.protocol.Jpeg444
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** What the user picked, decoded into bitmaps ready for cropping. */
sealed interface SourceMedia {
    val preview: Bitmap

    data class Still(override val preview: Bitmap) : SourceMedia

    /**
     * A GIF or video and the part of it that will be sent: [clip] chooses the time window and
     * speed, [frames] are that window sampled for the badge and shown [frameTimeMs] each, and
     * [timeline] is a strip of small frames across the whole source for the trim bar.
     */
    data class Motion(
        val kind: Kind,
        val durationMs: Long,
        val clip: Clip,
        val frames: List<Bitmap>,
        val frameTimeMs: Int,
        val timeline: List<Bitmap>,
        internal val source: MotionSource,
    ) : SourceMedia {
        override val preview: Bitmap get() = frames.first()
        enum class Kind { Gif, Video }
    }
}

/**
 * How the picture sits in the square screen. zoom ≥ 1 (1 = cover); pan is in fractions of the
 * screen; rotation is clockwise, in quarter turns.
 */
data class Crop(
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val rotation: Int = 0,
    /** Colour filter and stickers ride along with the framing so every path renders them. */
    val filter: Filter = Filter.None,
    val stickers: List<Sticker> = emptyList(),
) {
    fun rotated(): Crop = copy(rotation = (rotation + 90) % 360, panX = 0f, panY = 0f)

    /** Back to the default framing; the filter and stickers stay. */
    fun reframed(): Crop = copy(zoom = 1f, panX = 0f, panY = 0f, rotation = 0)
}

/** A window of the source, played at [speed]. The badge plays at most [BadgeBin.MAX_ANIMATION_MS]. */
data class Clip(val startMs: Long, val endMs: Long, val speed: Float = 1f) {
    val spanMs: Long get() = endMs - startMs
    val playMs: Long get() = (spanMs / speed).toLong()

    companion object {
        const val FPS = 8
        const val MAX_FRAMES = 48
        const val MIN_SPAN_MS = 300L
        val SPEEDS = listOf(0.5f, 1f, 1.5f, 2f)

        /** Longest window that still plays within the badge limit at [speed]. */
        fun maxSpanMs(speed: Float): Long = (BadgeBin.MAX_ANIMATION_MS * speed).toLong()

        /** Keeps [c] inside [durationMs] and the badge's playing time, moving the end first. */
        fun fit(c: Clip, durationMs: Long): Clip {
            val start = c.startMs.coerceIn(0L, maxOf(0L, durationMs - MIN_SPAN_MS))
            val end = c.endMs.coerceIn(start + MIN_SPAN_MS, minOf(durationMs, start + maxSpanMs(c.speed)))
            return Clip(start, maxOf(end, minOf(durationMs, start + MIN_SPAN_MS)), c.speed)
        }

        /** How many frames to send for [c]: [FPS] of playing time, between 2 and [MAX_FRAMES]. */
        fun frameCount(c: Clip): Int = (c.playMs * FPS / 1000f).roundToInt().coerceIn(2, MAX_FRAMES)
    }
}

/** Where a motion's frames come from, so a new trim can be sampled again. */
sealed interface MotionSource {
    class Gif(val frames: List<Bitmap>, val startsMs: LongArray) : MotionSource
    class Video(val uri: Uri) : MotionSource
}

/** Encoded result, ready to send. */
class EncodedMedia(val command: BadgeCommand, val bin: ByteArray, val frameCount: Int, val thumbnail: Bitmap)

class MediaPipeline(private val context: Context) {
    private val resolver: ContentResolver get() = context.contentResolver

    suspend fun load(uri: Uri): SourceMedia = withContext(Dispatchers.IO) {
        val type = resolver.getType(uri).orEmpty()
        when {
            type == "image/gif" -> loadGif(uri)
            type.startsWith("video/") -> loadVideo(uri)
            else -> SourceMedia.Still(decodeStill(uri))
        }
    }

    /** Samples [motion] again for a new trim or speed. */
    suspend fun reclip(motion: SourceMedia.Motion, clip: Clip): SourceMedia.Motion = withContext(Dispatchers.IO) {
        val c = Clip.fit(clip, motion.durationMs)
        val (frames, frameTime) = sample(motion.source, c)
        motion.copy(clip = c, frames = frames, frameTimeMs = frameTime)
    }

    /** A strip of small frames between [startMs] and [endMs], for a zoomed trim bar. */
    suspend fun timeline(motion: SourceMedia.Motion, startMs: Long, endMs: Long): List<Bitmap> = withContext(Dispatchers.IO) {
        val times = (0 until TIMELINE_THUMBS).map { startMs + (endMs - startMs) * it / TIMELINE_THUMBS }
        when (val s = motion.source) {
            is MotionSource.Gif -> times.map { t -> s.frames[s.startsMs.indexOfLast { it <= t }.coerceAtLeast(0)] }
            is MotionSource.Video -> {
                val mmr = MediaMetadataRetriever()
                try {
                    mmr.setDataSource(context, s.uri)
                    times.mapNotNull { t ->
                        coroutineContext.ensureActive()
                        mmr.getScaledFrameAtTime(t * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, THUMB, THUMB)
                    }
                } finally {
                    mmr.release()
                }
            }
        }
    }

    /** Frames for [c] and how long each is shown. */
    private suspend fun sample(source: MotionSource, c: Clip): Pair<List<Bitmap>, Int> {
        val n = Clip.frameCount(c)
        val times = LongArray(n) { c.startMs + c.spanMs * it / n }
        val frames = when (source) {
            is MotionSource.Gif -> times.map { t ->
                val i = source.startsMs.indexOfLast { it <= t }.coerceAtLeast(0)
                source.frames[i]
            }
            is MotionSource.Video -> {
                val started = System.currentTimeMillis()
                val ctx = coroutineContext
                // One forward decoding pass; per-frame seeking only when the decoder can't be used.
                val fast = VideoFrames.decode(context, source.uri, times, VIDEO_FRAME) { ctx.isActive }
                coroutineContext.ensureActive()
                val frames = fast ?: run {
                    val mmr = MediaMetadataRetriever()
                    try {
                        mmr.setDataSource(context, source.uri)
                        times.toList().mapNotNull { t ->
                            coroutineContext.ensureActive()
                            mmr.getScaledFrameAtTime(t * 1000, MediaMetadataRetriever.OPTION_CLOSEST, VIDEO_FRAME, VIDEO_FRAME)
                        }
                    } finally {
                        mmr.release()
                    }
                }
                io.github.seanchangx.badgeek.ble.Diagnostics.log(
                    "editor", "clip ${n} frames in ${System.currentTimeMillis() - started} ms (${if (fast != null) "decoder" else "retriever"})",
                    io.github.seanchangx.badgeek.ble.Diagnostics.Level.Debug,
                )
                frames
            }
        }
        check(frames.isNotEmpty()) { "no frames decoded" }
        return frames to max(20, (c.playMs / frames.size).toInt())
    }

    /** Renders and encodes [source] with [crop]. */
    suspend fun encode(source: SourceMedia, crop: Crop, highQuality: Boolean): EncodedMedia = withContext(Dispatchers.Default) {
        when (source) {
            is SourceMedia.Still -> {
                val frame = render(source.preview, crop)
                val jpeg = jpeg(frame, BadgePolicy.imageQuality(highQuality))
                EncodedMedia(BadgeCommand.StaticImage, BadgeBin.image(BadgeBin.Frame(jpeg, SIDE, SIDE)), 1, frame)
            }
            is SourceMedia.Motion -> {
                val quality = BadgePolicy.animationQuality(source.frames.size, highQuality)
                val frames = source.frames.map { bmp ->
                    coroutineContext.ensureActive()
                    val f = render(bmp, crop)
                    BadgeBin.Frame(jpeg(f, quality), SIDE, SIDE).also { if (f !== bmp) f.recycle() }
                }
                val thumb = render(source.preview, crop)
                if (frames.size == 1) {
                    EncodedMedia(BadgeCommand.StaticImage, BadgeBin.image(frames.single()), 1, thumb)
                } else {
                    EncodedMedia(BadgeCommand.Animation, BadgeBin.animation(frames, source.frameTimeMs), frames.size, thumb)
                }
            }
        }
    }

    /**
     * Several pictures as one animation that shows each for [intervalMs], like the vendor app's
     * "multi-image slideshow" (up to [SLIDESHOW_MAX] pictures, 1 to 5 s each).
     */
    suspend fun encodeSlideshow(items: List<Pair<SourceMedia.Still, Crop>>, intervalMs: Int, highQuality: Boolean): EncodedMedia = withContext(Dispatchers.Default) {
        require(items.size in 2..SLIDESHOW_MAX)
        val quality = BadgePolicy.animationQuality(items.size, highQuality)
        val frames = items.map { (still, crop) ->
            coroutineContext.ensureActive()
            val f = render(still.preview, crop)
            BadgeBin.Frame(jpeg(f, quality), SIDE, SIDE).also { f.recycle() }
        }
        EncodedMedia(BadgeCommand.Animation, BadgeBin.animation(frames, intervalMs), frames.size, render(items.first().first.preview, items.first().second))
    }

    /** Encodes ready-made 360×360 frames: one is a picture, more are an animation. */
    suspend fun encodeFrames(frames: List<Bitmap>, frameTimeMs: Int, highQuality: Boolean, thumbnail: Bitmap? = null): EncodedMedia = withContext(Dispatchers.Default) {
        if (frames.size == 1) {
            val f = frames.single()
            return@withContext EncodedMedia(BadgeCommand.StaticImage, BadgeBin.image(BadgeBin.Frame(jpeg(f, BadgePolicy.imageQuality(highQuality)), SIDE, SIDE)), 1, thumbnail ?: f)
        }
        val quality = BadgePolicy.animationQuality(frames.size, highQuality)
        val encoded = frames.map { coroutineContext.ensureActive(); BadgeBin.Frame(jpeg(it, quality), SIDE, SIDE) }
        EncodedMedia(BadgeCommand.Animation, BadgeBin.animation(encoded, frameTimeMs), frames.size, thumbnail ?: frames[frames.size / 2])
    }

    /** Draws [src] into the 360×360 screen: cover-scale, then the user's zoom and pan. */
    fun render(src: Bitmap, crop: Crop): Bitmap {
        val out = createBitmap(SIDE, SIDE)
        val canvas = Canvas(out)
        canvas.drawColor(Color.BLACK)
        canvas.drawBitmap(src, matrixFor(src.width, src.height, crop, SIDE.toFloat()), crop.filter.paint())
        StickerPainter.draw(canvas, crop.stickers, SIDE.toFloat())
        return out
    }

    /** The badge only shows 4:4:4 JPEGs; `Bitmap.compress` writes 4:2:0, so encode it ourselves. */
    private fun jpeg(bmp: Bitmap, quality: Int): ByteArray {
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        return Jpeg444.encode(px, bmp.width, bmp.height, quality)
    }

    private fun decodeStill(uri: Uri): Bitmap {
        val source = ImageDecoder.createSource(resolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = max(info.size.width, info.size.height)
            if (longest > MAX_DECODE) {
                val s = MAX_DECODE.toFloat() / longest
                decoder.setTargetSize((info.size.width * s).roundToInt(), (info.size.height * s).roundToInt())
            }
        }
    }

    private suspend fun loadGif(uri: Uri): SourceMedia {
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: error("cannot read $uri")
        val decoder = StandardGifDecoder(SimpleBitmapProvider)
        decoder.read(bytes)
        val count = decoder.frameCount
        if (count <= 1) return SourceMedia.Still(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
        val frames = ArrayList<Bitmap>(count)
        val starts = ArrayList<Long>(count)
        var t = 0L
        for (i in 0 until count) {
            coroutineContext.ensureActive()
            decoder.advance()
            val delay = decoder.nextDelay.coerceAtLeast(20)
            val frame = decoder.nextFrame ?: continue
            frames += shrink(frame.copy(Bitmap.Config.ARGB_8888, false), GIF_FRAME)
            starts += t
            t += delay
            if (t >= MAX_SOURCE_MS || frames.size >= MAX_GIF_FRAMES) break
        }
        decoder.clear()
        val source = MotionSource.Gif(frames, starts.toLongArray())
        return motion(SourceMedia.Motion.Kind.Gif, t, source) { at -> frames[starts.indexOfLast { it <= at }.coerceAtLeast(0)] }
    }

    private suspend fun loadVideo(uri: Uri): SourceMedia {
        val mmr = MediaMetadataRetriever()
        val durationMs: Long
        val thumbs: List<Bitmap>
        try {
            mmr.setDataSource(context, uri)
            durationMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            thumbs = (0 until TIMELINE_THUMBS).mapNotNull { i ->
                coroutineContext.ensureActive()
                mmr.getScaledFrameAtTime(durationMs * 1000 * i / TIMELINE_THUMBS, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, THUMB, THUMB)
            }
        } finally {
            mmr.release()
        }
        check(thumbs.isNotEmpty()) { "no frames decoded" }
        if (durationMs < Clip.MIN_SPAN_MS) return SourceMedia.Still(thumbs.first())
        val list = thumbs
        return motion(SourceMedia.Motion.Kind.Video, durationMs, MotionSource.Video(uri)) { at -> list[(at * list.size / durationMs).toInt().coerceIn(0, list.lastIndex)] }
    }

    /** A motion with the default clip: the first [DEFAULT_SPAN_MS] at normal speed. */
    private suspend fun motion(kind: SourceMedia.Motion.Kind, durationMs: Long, source: MotionSource, frameAt: (Long) -> Bitmap): SourceMedia.Motion {
        val clip = Clip.fit(Clip(0, minOf(durationMs, DEFAULT_SPAN_MS)), durationMs)
        val timeline = (0 until TIMELINE_THUMBS).map { frameAt(durationMs * it / TIMELINE_THUMBS) }
        val (frames, frameTime) = sample(source, clip)
        return SourceMedia.Motion(kind, durationMs, clip, frames, frameTime, timeline, source)
    }

    private fun shrink(b: Bitmap, side: Int): Bitmap {
        val longest = max(b.width, b.height)
        if (longest <= side) return b
        val s = side.toFloat() / longest
        return b.scale((b.width * s).roundToInt(), (b.height * s).roundToInt()).also { if (it !== b) b.recycle() }
    }

    private object SimpleBitmapProvider : GifDecoder.BitmapProvider {
        override fun obtain(width: Int, height: Int, config: Bitmap.Config): Bitmap = createBitmap(width, height, config)
        override fun release(bitmap: Bitmap) = bitmap.recycle()
        override fun obtainByteArray(size: Int) = ByteArray(size)
        override fun release(bytes: ByteArray) = Unit
        override fun obtainIntArray(size: Int) = IntArray(size)
        override fun release(array: IntArray) = Unit
    }

    companion object {
        const val SIDE = BadgeBin.SCREEN_SIDE
        /** The vendor app's slideshow limits. */
        const val SLIDESHOW_MAX = 9
        val SLIDESHOW_SECONDS = listOf(1, 2, 3, 4, 5)
        private const val MAX_DECODE = 2048
        private const val VIDEO_FRAME = 720
        private const val GIF_FRAME = 720
        private const val THUMB = 160
        private const val TIMELINE_THUMBS = 8
        private const val MAX_GIF_FRAMES = 400
        private const val MAX_SOURCE_MS = 60_000L
        private const val DEFAULT_SPAN_MS = 4_000L

        /** Maps a w×h source into a square of [side] px for [crop]. Shared by preview and encoder. */
        fun matrixFor(w: Int, h: Int, crop: Crop, side: Float): Matrix {
            val cover = side / min(w, h)
            val s = cover * crop.zoom
            val c = clamp(w, h, crop, side)
            return Matrix().apply {
                postTranslate(-w / 2f, -h / 2f)
                postRotate(crop.rotation.toFloat())
                postScale(s, s)
                postTranslate(side / 2f + c.panX * side, side / 2f + c.panY * side)
            }
        }

        /** Keeps the picture covering the whole screen. */
        fun clamp(w0: Int, h0: Int, crop: Crop, side: Float = 1f): Crop {
            val quarter = crop.rotation % 180 != 0
            val w = if (quarter) h0 else w0
            val h = if (quarter) w0 else h0
            val s = side / min(w, h) * crop.zoom
            val maxX = max(0f, (w * s - side) / 2f) / side
            val maxY = max(0f, (h * s - side) / 2f) / side
            return crop.copy(panX = crop.panX.coerceIn(-maxX, maxX), panY = crop.panY.coerceIn(-maxY, maxY))
        }
    }
}
