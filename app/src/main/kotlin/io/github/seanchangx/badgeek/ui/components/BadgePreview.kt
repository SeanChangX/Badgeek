package io.github.seanchangx.badgeek.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import io.github.seanchangx.badgeek.media.Crop
import io.github.seanchangx.badgeek.media.MediaPipeline
import kotlinx.coroutines.delay

/**
 * Preview of what the round badge screen will show. Frames are drawn with the same matrix the encoder
 * uses, so the preview and the result cannot disagree. Drag to move, pinch to zoom; a gesture
 * that starts on a sticker moves, resizes and rotates the sticker instead.
 */
@Composable
fun BadgePreview(
    frames: List<Bitmap>,
    frameTimeMs: Int,
    crop: Crop,
    onCropChange: ((Crop) -> Unit)?,
    description: String,
    modifier: Modifier = Modifier,
) {
    var index by remember(frames) { mutableIntStateOf(0) }
    if (frames.size > 1) {
        LaunchedEffect(frames, frameTimeMs) {
            while (true) {
                delay(frameTimeMs.coerceAtLeast(20).toLong())
                index = (index + 1) % frames.size
            }
        }
    }
    val currentCrop by rememberUpdatedState(crop)
    // Selected sticker: shows a remove button at its upper right. A tap on a sticker selects it, a tap
    // elsewhere clears the selection.
    var selected by remember { androidx.compose.runtime.mutableLongStateOf(-1L) }
    if (crop.stickers.none { it.id == selected }) selected = -1L
    val gestures = if (onCropChange == null) Modifier else Modifier.pointerInput(frames) {
        // Like Instagram's editor: a gesture that starts on a sticker moves, pinches and rotates
        // that sticker (the second finger can land anywhere); any other gesture moves and zooms
        // the photo.
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val side = size.width.toFloat()
            val hit = currentCrop.stickers.lastOrNull { st ->
                (Offset(st.x * side, st.y * side) - down.position).getDistance() < st.radius * side
            }
            if (hit != null) selected = hit.id
            var moved = 0f
            var transformed = false
            do {
                val event = awaitPointerEvent()
                val pan = event.calculatePan()
                val zoom = event.calculateZoom()
                val rotation = event.calculateRotation()
                moved += pan.getDistance()
                if (moved > viewConfiguration.touchSlop || zoom != 1f || rotation != 0f) {
                    if (pan != Offset.Zero || zoom != 1f || rotation != 0f) {
                        transformed = true
                        val c = currentCrop
                        if (hit != null) {
                            onCropChange(c.copy(stickers = c.stickers.map {
                                if (it.id != hit.id) it else it.copy(
                                    x = (it.x + pan.x / side).coerceIn(0f, 1f),
                                    y = (it.y + pan.y / side).coerceIn(0f, 1f),
                                    size = (it.size * zoom).coerceIn(0.08f, 0.9f),
                                    rotation = (it.rotation + rotation) % 360f,
                                )
                            }))
                        } else {
                            val bmp = frames.first()
                            onCropChange(MediaPipeline.clamp(bmp.width, bmp.height, c.copy(
                                zoom = (c.zoom * zoom).coerceIn(1f, 6f),
                                panX = c.panX + pan.x / side,
                                panY = c.panY + pan.y / side,
                            )))
                        }
                    }
                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            } while (event.changes.any { it.pressed })
            if (!transformed && hit == null) selected = -1L
        }
    }
    Box(
        modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(20.dp))
            .semantics { contentDescription = description }
            .then(gestures),
    ) {
        Canvas(Modifier.matchParentSize()) {
            val bmp = frames[index.coerceIn(0, frames.lastIndex)]
            val side = size.width
            drawRect(Color.Black)
            drawIntoCanvas { canvas ->
                val m = MediaPipeline.matrixFor(bmp.width, bmp.height, crop, side)
                canvas.nativeCanvas.drawBitmap(bmp, m, crop.filter.paint())
                // Stickers are drawn by the encoder's own painter, so the preview matches the badge.
                io.github.seanchangx.badgeek.media.StickerPainter.draw(canvas.nativeCanvas, crop.stickers, side)
            }
            val scrim = Color.Black.copy(alpha = 0.55f)
            val circle = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset.Zero, Size(side, side))) }
            clipPath(circle, clipOp = ClipOp.Difference) { drawRect(scrim) }
            drawCircle(Color.White.copy(alpha = 0.7f), radius = side / 2 - 1.5f, style = Stroke(3f))
        }
        if (onCropChange != null) {
            crop.stickers.firstOrNull { it.id == selected }?.let { st ->
                // The remove button sits at the sticker's upper right, kept inside the preview.
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.matchParentSize()) {
                    val side = constraints.maxWidth.toFloat()
                    val r = st.radius * side
                    val half = with(androidx.compose.ui.platform.LocalDensity.current) { 14.dp.toPx() }
                    val cx = (st.x * side + r * 0.7071f).coerceIn(half, side - half)
                    val cy = (st.y * side - r * 0.7071f).coerceIn(half, side - half)
                    androidx.compose.material3.FilledIconButton(
                        onClick = { selected = -1L; onCropChange(crop.copy(stickers = crop.stickers.filterNot { it.id == st.id })) },
                        colors = androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xE6202124), contentColor = Color.White),
                        modifier = Modifier
                            .offset { androidx.compose.ui.unit.IntOffset((cx - half).toInt(), (cy - half).toInt()) }
                            .size(28.dp),
                    ) { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Close, androidx.compose.ui.res.stringResource(io.github.seanchangx.badgeek.R.string.editor_sticker_remove), Modifier.size(16.dp)) }
                }
            }
        }
    }
}
