package io.github.seanchangx.badgeek.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import io.github.seanchangx.badgeek.protocol.BadgeBin
import kotlin.math.roundToInt

/**
 * Scrolling text for the round screen, like the vendor app's "文字跑马灯": text, scrolling
 * style, text and background colours, font size and scroll period. The badge only plays pictures
 * and animations, so the text is rendered into frames here and sent as an animation.
 */
data class TextSpec(
    val text: String = "",
    val style: Style = Style.Left,
    val textColor: Long = 0xFFFFFFFF,
    val background: Long = 0xFF000000,
    /** Font size in screen pixels (the screen is 360 px across). */
    val size: Int = 96,
    /** Milliseconds for one full pass (one blink cycle for Blink). */
    val periodMs: Int = 4000,
    val font: Font = Font.Sans,
    /** A font file the user added (absolute path); overrides [font] when set. */
    val fontFile: String? = null,
) {
    enum class Style { Left, Up, Blink, Still }

    /**
     * Typefaces every Android phone ships (no downloads). Chinese and other scripts the family
     * lacks fall back to the system font, as everywhere else on the phone.
     */
    enum class Font(val family: String, val bold: Boolean) {
        Sans("sans-serif", true), Serif("serif", true), Mono("monospace", true),
        Condensed("sans-serif-condensed", true), Script("cursive", false);

        fun typeface(): Typeface = Typeface.create(Typeface.create(family, Typeface.NORMAL), if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    companion object {
        val SIZES = 48..160
        /** One pass from 1 to 10 s, in half-second steps. */
        val PERIOD_MS = 1000..10_000
        const val PERIOD_STEP_MS = 500
        /** Same palette as the vendor's colour chips, plus black and white. */
        val COLORS = listOf(
            0xFFFFFFFF, 0xFF000000, 0xFFDE272C, 0xFFFF8A00, 0xFFFFD400,
            0xFF2FA84F, 0xFF00B8D4, 0xFF1E6FD9, 0xFF7C4DFF, 0xFFFF4FA3,
        )
    }
}

object TextMarquee {
    private const val SIDE = BadgeBin.SCREEN_SIDE
    private const val FPS = 8

    /** Frames for [spec] and how long each is shown. One frame for Still. */
    fun render(spec: TextSpec): Pair<List<Bitmap>, Int> {
        val text = spec.text.ifBlank { " " }
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = spec.textColor.toInt()
            textSize = spec.size.toFloat()
            typeface = spec.fontFile?.let(::fileTypeface) ?: spec.font.typeface()
        }
        return when (spec.style) {
            TextSpec.Style.Still -> listOf(frame(spec) { c -> drawWrapped(c, text, paint, 0f) }) to 1000
            TextSpec.Style.Blink -> listOf(
                frame(spec) { c -> drawWrapped(c, text, paint, 0f) },
                frame(spec) { },
            ) to (spec.periodMs / 2).coerceAtLeast(200)
            TextSpec.Style.Left -> {
                val oneLine = text.replace('\n', ' ')
                val w = paint.measureText(oneLine)
                val n = frameCount(spec)
                val travel = SIDE + w
                val y = SIDE / 2f - (paint.ascent() + paint.descent()) / 2f
                (0 until n).map { i ->
                    val x = SIDE - travel * i / n
                    frame(spec) { c -> c.drawText(oneLine, x, y, paint) }
                } to spec.periodMs / n
            }
            TextSpec.Style.Up -> {
                val layout = layout(text, paint, SIDE - 48)
                val n = frameCount(spec)
                val travel = SIDE + layout.height
                (0 until n).map { i ->
                    val top = SIDE - travel * i.toFloat() / n
                    frame(spec) { c -> c.withTranslation(24f, top) { layout.draw(this) } }
                } to spec.periodMs / n
            }
        }
    }

    private fun frameCount(spec: TextSpec) = (spec.periodMs * FPS / 1000).coerceIn(8, Clip.MAX_FRAMES)

    private val fileFonts = java.util.concurrent.ConcurrentHashMap<String, Typeface>()

    /** A user font, loaded once; null when the file is gone or unreadable. */
    fun fileTypeface(path: String): Typeface? = fileFonts[path] ?: runCatching {
        Typeface.Builder(java.io.File(path)).build()
    }.getOrNull()?.also { fileFonts[path] = it }

    /** Still picture of [spec] for thumbnails and sharing: the whole text, centred. */
    fun poster(spec: TextSpec): Bitmap = render(spec.copy(style = TextSpec.Style.Still)).first.first()

    private fun frame(spec: TextSpec, draw: (Canvas) -> Unit): Bitmap = createBitmap(SIDE, SIDE).also { b ->
        val c = Canvas(b)
        c.drawColor(spec.background.toInt())
        draw(c)
    }

    private fun layout(text: String, paint: TextPaint, width: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width).setAlignment(Layout.Alignment.ALIGN_CENTER).build()

    /** Centred, wrapped to fit inside the circle's middle band. */
    private fun drawWrapped(c: Canvas, text: String, paint: TextPaint, dy: Float) {
        val width = (SIDE * 0.8f).roundToInt()
        // Shrink rather than split a word across lines ("Hello" / "!"). Chinese and Japanese
        // wrap between any two characters, so only space-separated words count.
        val longest = text.split(Regex("\\s+"))
            .filter { w -> w.none { Character.isIdeographic(it.code) } }
            .maxOfOrNull { paint.measureText(it) } ?: 0f
        val fitted = if (longest > width) TextPaint(paint).apply { textSize = paint.textSize * width / longest } else paint
        val l = layout(text, fitted, width)
        c.withTranslation(SIDE * 0.1f, (SIDE - l.height) / 2f + dy) { l.draw(this) }
    }
}
