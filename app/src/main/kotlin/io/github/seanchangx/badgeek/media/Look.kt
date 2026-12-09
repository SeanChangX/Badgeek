package io.github.seanchangx.badgeek.media

import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import androidx.core.graphics.withRotation

/** Colour filters for the editor (the vendor app's "特效"). */
enum class Filter {
    None, Vivid, Warm, Cool, Mono, Sepia, Fade;

    /** 4×5 colour matrix, or null for no change. Shared by the preview and the encoder. */
    fun matrix(): FloatArray? = when (this) {
        None -> null
        Vivid -> ColorMatrix().apply { setSaturation(1.45f) }.array
        Warm -> scale(1.08f, 1.0f, 0.88f)
        Cool -> scale(0.9f, 1.0f, 1.1f)
        Mono -> ColorMatrix().apply { setSaturation(0f) }.array
        Sepia -> ColorMatrix().apply {
            setSaturation(0f)
            postConcat(ColorMatrix().apply { setScale(1.07f, 0.94f, 0.78f, 1f) })
        }.array
        Fade -> floatArrayOf(
            0.85f, 0f, 0f, 0f, 28f,
            0f, 0.85f, 0f, 0f, 28f,
            0f, 0f, 0.85f, 0f, 30f,
            0f, 0f, 0f, 1f, 0f,
        )
    }

    private fun scale(r: Float, g: Float, b: Float) = ColorMatrix().apply { setScale(r, g, b, 1f) }.array

    fun paint(): Paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).also { p ->
        matrix()?.let { p.colorFilter = ColorMatrixColorFilter(it) }
    }
}

/**
 * An emoji placed on the picture (the vendor app's "创意贴纸"). Position and size are fractions
 * of the screen, so the preview and the 360 px render agree.
 */
data class Sticker(
    val id: Long,
    val emoji: String,
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val size: Float = 0.22f,
    /** Clockwise degrees around the sticker's centre. */
    val rotation: Float = 0f,
) {
    /** Touch radius as a fraction of the screen. */
    val radius: Float get() = size * 0.62f

    companion object {
        val CHOICES = listOf(
            "❤️", "💖", "✨", "⭐", "🌟", "🔥", "🎉", "🎂", "🎵", "🌸",
            "🌈", "☀️", "🌙", "⚡", "💯", "👍", "👏", "🙌", "😀", "😂",
            "🥰", "😎", "🤩", "😭", "🥺", "😺", "🐶", "🐰", "🐻", "🐼",
            "🍓", "🍰", "☕", "🧋", "🎮", "📷", "🚀", "👑", "💎", "🎀",
        )
    }
}

object StickerPainter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    /** Draws [stickers] on a square canvas of [side] px. */
    fun draw(canvas: Canvas, stickers: List<Sticker>, side: Float) {
        for (s in stickers) {
            paint.textSize = s.size * side
            val cx = s.x * side
            val cy = s.y * side
            canvas.withRotation(s.rotation, cx, cy) {
                drawText(s.emoji, cx, cy - (paint.ascent() + paint.descent()) / 2f, paint)
            }
        }
    }
}
