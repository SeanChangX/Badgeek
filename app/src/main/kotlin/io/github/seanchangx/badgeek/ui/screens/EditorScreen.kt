package io.github.seanchangx.badgeek.ui.screens

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Rotate90DegreesCw
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.horizontalScroll
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.drag
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.material3.SegmentedButton
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.seanchangx.badgeek.EditorState
import io.github.seanchangx.badgeek.R
import io.github.seanchangx.badgeek.ble.LinkState
import io.github.seanchangx.badgeek.media.Crop
import io.github.seanchangx.badgeek.media.Clip
import io.github.seanchangx.badgeek.media.SourceMedia
import io.github.seanchangx.badgeek.ui.components.BadgePreview
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    state: EditorState,
    link: LinkState,
    remembered: Boolean,
    highQuality: Boolean,
    wide: Boolean,
    onCrop: (Crop) -> Unit,
    onClip: (Clip) -> Unit,
    onTimeline: suspend (Long, Long) -> List<Bitmap>,
    onHighQuality: (Boolean) -> Unit,
    onSend: () -> Unit,
    onCancelSend: () -> Unit,
    onConnect: () -> Unit,
    onClose: () -> Unit,
) {
    val sending = link is LinkState.Sending || link is LinkState.Connecting
    var confirmStop by remember { androidx.compose.runtime.mutableStateOf(false) }
    // Leaving while a send runs asks first, instead of silently stopping or carrying on.
    androidx.activity.compose.BackHandler(enabled = sending) { confirmStop = true }
    if (confirmStop) StopSendingDialog(onStop = { confirmStop = false; onCancelSend() }, onKeep = { confirmStop = false })
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.editor_title)) },
                navigationIcon = { IconButton(onClick = { if (sending) confirmStop = true else onClose() }) { Icon(Icons.Rounded.Close, stringResource(R.string.action_close)) } },
                actions = {
                    // Like Google Photos' editor: Reset sits at the top, away from the tools.
                    val editing = state as? EditorState.Editing
                    if (editing != null && editing.crop != editing.crop.reframed() && !sending) {
                        TextButton(onClick = { onCrop(editing.crop.reframed()) }) { Text(stringResource(R.string.editor_reset)) }
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (state) {
                EditorState.Empty, EditorState.Loading -> Column(
                    Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.editor_loading), style = MaterialTheme.typography.bodyMedium)
                }
                is EditorState.Failed -> Column(
                    Modifier.align(Alignment.Center).padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stringResource(R.string.editor_failed), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.editor_failed_hint), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = onClose) { Text(stringResource(R.string.action_close)) }
                }
                is EditorState.Editing -> EditorContent(state, link, remembered, highQuality, wide, onCrop, onClip, onTimeline, onHighQuality, onSend, onCancelSend, onConnect)
            }
        }
    }
}

@Composable
private fun EditorContent(
    state: EditorState.Editing,
    link: LinkState,
    remembered: Boolean,
    highQuality: Boolean,
    wide: Boolean,
    onCrop: (Crop) -> Unit,
    onClip: (Clip) -> Unit,
    onTimeline: suspend (Long, Long) -> List<Bitmap>,
    onHighQuality: (Boolean) -> Unit,
    onSend: () -> Unit,
    onCancelSend: () -> Unit,
    onConnect: () -> Unit,
) {
    val source = state.source
    val frames = when (source) {
        is SourceMedia.Still -> listOf(source.preview)
        is SourceMedia.Motion -> source.frames
    }
    val frameTime = (source as? SourceMedia.Motion)?.frameTimeMs ?: 0
    // Once Send is pressed (reconnecting or sending) the picture and every setting are locked,
    // so what arrives on the badge is exactly what was on screen.
    val locked = link is LinkState.Sending || link is LinkState.Connecting
    val preview = @Composable { mod: Modifier ->
        Box(mod) {
            BadgePreview(
                frames = frames,
                frameTimeMs = frameTime,
                crop = state.crop,
                onCropChange = if (locked) null else onCrop,
                description = stringResource(R.string.editor_preview_description),
                modifier = Modifier.fillMaxWidth(),
            )
            // A new trim is being decoded: say so on the picture until it plays from its start.
            if (state.busy) {
                androidx.compose.material3.Surface(
                    shape = CircleShape,
                    color = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.6f),
                    modifier = Modifier.align(Alignment.Center).size(56.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(28.dp), color = androidx.compose.ui.graphics.Color.White, strokeWidth = 3.dp)
                    }
                }
            }
        }
    }
    val controls = @Composable { mod: Modifier ->
        Column(mod, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                stringResource(R.string.editor_gesture_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.editor_zoom), style = MaterialTheme.typography.labelLarge, modifier = Modifier.widthIn(min = 72.dp))
                val crop by rememberUpdatedState(state.crop)
                val zoom = remember { SliderState(state.crop.zoom, 0, 1f..6f) }
                // Pinch gestures change the zoom too; keep the slider in step with them.
                LaunchedEffect(state.crop.zoom) { if (zoom.value != state.crop.zoom) zoom.value = state.crop.zoom }
                Slider(
                    zoom,
                    onValueChange = { zoom.value = it; onCrop(crop.copy(zoom = it)) },
                    modifier = Modifier.weight(1f),
                    enabled = !locked,
                    track = { SliderDefaults.Track(sliderState = it, drawStopIndicator = null, thumbTrackGapSize = 0.dp) },
                )
                IconButton(onClick = { onCrop(state.crop.rotated()) }, enabled = !locked) { Icon(Icons.Rounded.Rotate90DegreesCw, stringResource(R.string.editor_rotate)) }
            }
            LookControls(frames.first(), state.crop, locked, onCrop)
            if (source is SourceMedia.Motion) MotionControls(source, state.busy, locked, onClip, onTimeline)
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.settings_high_quality), style = MaterialTheme.typography.titleSmall)
                            Text(
                                stringResource(R.string.settings_high_quality_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = highQuality, onCheckedChange = onHighQuality, enabled = !locked)
                    }
                    Spacer(Modifier.height(12.dp))
                    EstimateLine(state)
                }
            }
            SendButton(link, remembered, state.estimate != null && !state.busy, onSend, onCancelSend, onConnect)
        }
    }
    if (wide) {
        Row(Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.Center) { preview(Modifier.widthIn(max = 520.dp)) }
            controls(Modifier.weight(1f).verticalScroll(rememberScrollState()))
        }
    } else {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding(),
        ) {
            Spacer(Modifier.height(8.dp))
            preview(Modifier.fillMaxWidth().widthIn(max = 480.dp).align(Alignment.CenterHorizontally))
            Spacer(Modifier.height(16.dp))
            controls(Modifier.fillMaxWidth())
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun EstimateLine(state: EditorState.Editing) {
    val e = state.estimate
    if (e == null) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.editor_preparing), style = MaterialTheme.typography.bodySmall)
        return
    }
    val ctx = LocalContext.current
    val size = Formatter.formatShortFileSize(ctx, e.bytes.toLong())
    val seconds = (e.millis / 1000f).roundToInt().coerceAtLeast(1)
    val frames = if (e.frames > 1) pluralStringResource(R.plurals.frames, e.frames, e.frames) else stringResource(R.string.history_item_picture)
    Text(
        stringResource(R.string.editor_estimate, frames, size, seconds),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SendButton(link: LinkState, remembered: Boolean, ready: Boolean, onSend: () -> Unit, onCancel: () -> Unit, onConnect: () -> Unit) {
    when {
        link is LinkState.Connecting || link is LinkState.Sending -> SendProgress(link, onCancel)
        link is LinkState.Ready || remembered -> Button(onClick = onSend, enabled = ready, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Icon(Icons.AutoMirrored.Rounded.Send, null, Modifier.size(18.dp))
            Text(stringResource(R.string.editor_send), modifier = Modifier.padding(start = 8.dp))
        }
        else -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Button(onClick = onConnect, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(stringResource(R.string.badge_connect)) }
            Text(
                stringResource(R.string.editor_connect_first),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/** Progress of a send in place of the Send button, with a way to stop it. Shared by every sending screen. */
@Composable
fun SendProgress(link: LinkState, onCancel: () -> Unit, label: String? = null) {
    val p = (link as? LinkState.Sending)?.progress
    Column(Modifier.fillMaxWidth()) {
        if (p != null) LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().height(6.dp), gapSize = 0.dp, drawStopIndicator = {})
        else LinearProgressIndicator(Modifier.fillMaxWidth().height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            Text(
                label ?: if (p != null) stringResource(R.string.badge_sending, (p * 100).toInt()) else stringResource(R.string.badge_connecting),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
        }
    }
}

/** Asked when leaving a screen while it is sending. */
@Composable
fun StopSendingDialog(onStop: () -> Unit, onKeep: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onKeep,
        title = { Text(stringResource(R.string.send_stop_title)) },
        text = { Text(stringResource(R.string.send_stop_body)) },
        confirmButton = { TextButton(onClick = onStop) { Text(stringResource(R.string.send_stop_action), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onKeep) { Text(stringResource(R.string.send_keep_action)) } },
    )
}

/**
 * Trimmer as in Google Photos, iOS Photos or Instagram: a filmstrip with a framed selection. Drag
 * either end to trim, drag inside the frame to move it. A video longer than [VIEW_MAX_MS] shows a
 * [VIEW_MAX_MS] stretch at a time; drag the strip outside the frame to scroll it (the bar below
 * shows where you are), and moving the frame past the edge scrolls along.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun MotionControls(m: SourceMedia.Motion, busy: Boolean, locked: Boolean, onClip: (Clip) -> Unit, onTimeline: suspend (Long, Long) -> List<Bitmap>) {
    val duration = m.durationMs
    var speed by remember(duration) { androidx.compose.runtime.mutableFloatStateOf(m.clip.speed) }
    var sel by remember(duration) { androidx.compose.runtime.mutableStateOf(m.clip) }
    val viewSpan = remember(duration) { minOf(duration, VIEW_MAX_MS) }
    val scrollable = duration > viewSpan
    var viewStart by remember(duration) {
        androidx.compose.runtime.mutableLongStateOf(((m.clip.startMs + m.clip.endMs) / 2 - viewSpan / 2).coerceIn(0L, duration - viewSpan))
    }
    // Frames for the visible stretch: the whole-video strip stretched over it right away, then a
    // sharper strip once scrolling pauses.
    val coarse = remember(viewStart, m.timeline) {
        if (m.timeline.isEmpty()) emptyList()
        else List(m.timeline.size) { i ->
            val t = viewStart + viewSpan * (2 * i + 1) / (2 * m.timeline.size)
            m.timeline[(t * m.timeline.size / duration.coerceAtLeast(1)).toInt().coerceIn(0, m.timeline.lastIndex)]
        }
    }
    val sharp by androidx.compose.runtime.produceState<Pair<Long, List<Bitmap>>?>(null, viewStart) {
        if (!scrollable) return@produceState
        kotlinx.coroutines.delay(250)
        value = viewStart to onTimeline(viewStart, viewStart + viewSpan)
    }
    val strip = when {
        !scrollable -> m.timeline
        sharp?.first == viewStart && !sharp?.second.isNullOrEmpty() -> sharp!!.second
        else -> coarse
    }
    val images = remember(strip) { strip.map { it.asImageBitmap() } }
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val track = MaterialTheme.colorScheme.surfaceContainerHighest

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.editor_trim), style = MaterialTheme.typography.labelLarge)
            if (busy) CircularProgressIndicator(Modifier.padding(start = 8.dp).size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.weight(1f))
            Text(
                stringResource(R.string.editor_trim_range, clock(sel.startMs), clock(sel.endMs), seconds(sel.spanMs / speed)),
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            )
        }
        androidx.compose.foundation.Canvas(
            Modifier.fillMaxWidth().height(60.dp).pointerInput(duration, viewSpan, locked) {
                if (locked) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    // The strip is inset by one handle width so the handles fit at either end.
                    val pad = 14.dp.toPx()
                    val w = size.width - 2 * pad
                    val msPerPx = viewSpan / w
                    val sx = pad + (sel.startMs - viewStart) / msPerPx
                    val ex = pad + (sel.endMs - viewStart) / msPerPx
                    val grab = 28.dp.toPx()
                    val x = down.position.x
                    val mode = when {
                        kotlin.math.abs(x - sx) < grab && (x < (sx + ex) / 2 || kotlin.math.abs(x - ex) >= grab) -> 0 // start handle
                        kotlin.math.abs(x - ex) < grab -> 1                                                        // end handle
                        x in sx..ex -> 2                                                                           // move
                        scrollable -> 3                                                                            // scroll
                        else -> 4                                                                                  // jump
                    }
                    var start = sel.startMs.toFloat()
                    var end = sel.endMs.toFloat()
                    var vs = viewStart.toFloat()
                    fun follow() {
                        // Keep the frame in view while it is dragged past the edges.
                        if (start < vs) vs = start
                        if (end > vs + viewSpan) vs = end - viewSpan
                        vs = vs.coerceIn(0f, (duration - viewSpan).toFloat())
                    }
                    if (mode == 4) {
                        val span = end - start
                        start = (vs + (x - pad) * msPerPx - span / 2).coerceIn(0f, duration - span); end = start + span
                        sel = Clip(start.toLong(), end.toLong(), speed)
                    }
                    drag(down.id) { change ->
                        val dms = change.positionChange().x * msPerPx
                        val max = Clip.maxSpanMs(speed).toFloat()
                        when (mode) {
                            0 -> { start = (start + dms).coerceIn(maxOf(0f, end - max), end - Clip.MIN_SPAN_MS); follow() }
                            1 -> { end = (end + dms).coerceIn(start + Clip.MIN_SPAN_MS, minOf(duration.toFloat(), start + max)); follow() }
                            2 -> { val span = end - start; start = (start + dms).coerceIn(0f, duration - span); end = start + span; follow() }
                            3 -> vs = (vs - dms).coerceIn(0f, (duration - viewSpan).toFloat())
                        }
                        sel = Clip(start.toLong(), end.toLong(), speed)
                        viewStart = vs.toLong()
                        change.consume()
                    }
                    if (mode != 3) onClip(sel)
                }
            },
        ) {
            val handle = 14.dp.toPx()
            val w = size.width - 2 * handle
            val stripTop = 6.dp.toPx()
            val stripH = size.height - 2 * stripTop
            val corner = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx())
            // Filmstrip, each frame centre-cropped into its cell.
            val clip = androidx.compose.ui.graphics.Path().apply {
                addRoundRect(androidx.compose.ui.geometry.RoundRect(handle, stripTop, handle + w, stripTop + stripH, corner))
            }
            clipPath(clip) {
                drawRect(track, topLeft = androidx.compose.ui.geometry.Offset(handle, stripTop), size = androidx.compose.ui.geometry.Size(w, stripH))
                if (images.isNotEmpty()) {
                    val cell = w / images.size
                    images.forEachIndexed { i, img ->
                        val srcAspect = img.width.toFloat() / img.height
                        val dstAspect = cell / stripH
                        val (sw, sh) = if (srcAspect > dstAspect) (img.height * dstAspect).toInt() to img.height else img.width to (img.width / dstAspect).toInt()
                        drawImage(
                            img,
                            srcOffset = androidx.compose.ui.unit.IntOffset((img.width - sw) / 2, (img.height - sh) / 2),
                            srcSize = androidx.compose.ui.unit.IntSize(sw, sh),
                            dstOffset = androidx.compose.ui.unit.IntOffset((handle + i * cell).toInt(), stripTop.toInt()),
                            dstSize = androidx.compose.ui.unit.IntSize(kotlin.math.ceil(cell).toInt() + 1, stripH.toInt()),
                        )
                    }
                }
                val dim = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.6f)
                val a = handle + w * (sel.startMs - viewStart) / viewSpan
                val b = handle + w * (sel.endMs - viewStart) / viewSpan
                drawRect(dim, topLeft = androidx.compose.ui.geometry.Offset(handle, stripTop), size = androidx.compose.ui.geometry.Size((a - handle).coerceAtLeast(0f), stripH))
                drawRect(dim, topLeft = androidx.compose.ui.geometry.Offset(b, stripTop), size = androidx.compose.ui.geometry.Size((handle + w - b).coerceAtLeast(0f), stripH))
            }
            // Selection frame: thick handles at both ends joined by top and bottom borders.
            val a = handle + w * (sel.startMs - viewStart) / viewSpan
            val b = handle + w * (sel.endMs - viewStart) / viewSpan
            val border = 3.dp.toPx()
            val left = a - handle
            val frame = androidx.compose.ui.geometry.RoundRect(left, 0f, b + handle, size.height, androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()))
            val inner = androidx.compose.ui.geometry.RoundRect(a, border, b, size.height - border, androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
            val ring = androidx.compose.ui.graphics.Path().apply {
                fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                addRoundRect(frame); addRoundRect(inner)
            }
            drawPath(ring, accent)
            val grip = androidx.compose.ui.geometry.Size(2.5.dp.toPx(), size.height * 0.36f)
            listOf(a - handle / 2, b + handle / 2).forEach { cx ->
                drawRoundRect(onAccent, topLeft = androidx.compose.ui.geometry.Offset(cx - grip.width / 2, (size.height - grip.height) / 2), size = grip, cornerRadius = androidx.compose.ui.geometry.CornerRadius(grip.width))
            }
        }
        if (scrollable) {
            // Where the visible stretch sits in the whole video, like a scrollbar.
            androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                val r = androidx.compose.ui.geometry.CornerRadius(size.height)
                drawRoundRect(track, cornerRadius = r)
                drawRoundRect(
                    accent.copy(alpha = 0.7f),
                    topLeft = androidx.compose.ui.geometry.Offset(size.width * viewStart / duration, 0f),
                    size = androidx.compose.ui.geometry.Size((size.width * viewSpan / duration).coerceAtLeast(size.height * 2), size.height),
                    cornerRadius = r,
                )
            }
        }
        Text(
            stringResource(if (scrollable) R.string.editor_trim_hint_scroll else R.string.editor_trim_hint, seconds(Clip.maxSpanMs(1f).toFloat())),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(stringResource(R.string.editor_speed), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
        androidx.compose.material3.SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Clip.SPEEDS.forEachIndexed { i, v ->
                SegmentedButton(
                    selected = speed == v,
                    enabled = !locked,
                    onClick = {
                        speed = v
                        val fitted = Clip.fit(Clip(sel.startMs, sel.endMs, v), duration)
                        sel = fitted
                        if (fitted.startMs < viewStart || fitted.endMs > viewStart + viewSpan) {
                            viewStart = ((fitted.startMs + fitted.endMs) / 2 - viewSpan / 2).coerceIn(0L, duration - viewSpan)
                        }
                        onClip(fitted)
                    },
                    shape = androidx.compose.material3.SegmentedButtonDefaults.itemShape(i, Clip.SPEEDS.size),
                    icon = {},
                ) { Text(speedLabel(v)) }
            }
        }
    }
}

/** Longest stretch of video shown across the trim bar at once. */
private const val VIEW_MAX_MS = 30_000L

private fun clock(ms: Long): String = "%d:%04.1f".format(ms / 60_000, (ms % 60_000) / 1000f)
private fun seconds(ms: Float): String = "%.1f".format(ms / 1000f)
private fun speedLabel(v: Float): String = (if (v % 1f == 0f) "%.0f×" else "%.1f×").format(v)

/** Filters as live thumbnails (like Google Photos' editor) and an emoji sticker picker. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun LookControls(sample: Bitmap, crop: Crop, locked: Boolean, onCrop: (Crop) -> Unit) {
    var picking by remember { androidx.compose.runtime.mutableStateOf(false) }
    val thumb = remember(sample) { sample.asImageBitmap() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.editor_filters), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            androidx.compose.material3.FilledTonalButton(onClick = { picking = true }, enabled = !locked) {
                Icon(Icons.Rounded.EmojiEmotions, null, Modifier.size(18.dp))
                Text(stringResource(R.string.editor_stickers), modifier = Modifier.padding(start = 8.dp))
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            io.github.seanchangx.badgeek.media.Filter.entries.forEach { f ->
                val on = crop.filter == f
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp))
                        .selectable(on, enabled = !locked, role = androidx.compose.ui.semantics.Role.RadioButton) { onCrop(crop.copy(filter = f)) }
                        .padding(4.dp),
                ) {
                    androidx.compose.foundation.Image(
                        thumb, null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        colorFilter = f.matrix()?.let { androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(it)) },
                        modifier = Modifier.size(56.dp).clip(CircleShape)
                            .border(if (on) 2.5.dp else 0.dp, if (on) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent, CircleShape),
                    )
                    Text(
                        stringResource(filterName(f)), style = MaterialTheme.typography.labelSmall, maxLines = 1,
                        color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        if (crop.stickers.isNotEmpty()) Text(stringResource(R.string.editor_sticker_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (picking) {
        androidx.compose.material3.ModalBottomSheet(onDismissRequest = { picking = false }, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Text(stringResource(R.string.editor_stickers), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp))
            androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                columns = androidx.compose.foundation.lazy.grid.GridCells.Adaptive(52.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                modifier = Modifier.navigationBarsPadding(),
            ) {
                items(io.github.seanchangx.badgeek.media.Sticker.CHOICES.size) { i ->
                    val e = io.github.seanchangx.badgeek.media.Sticker.CHOICES[i]
                    Box(
                        Modifier.size(52.dp).clip(CircleShape).clickable {
                            picking = false
                            // The first sticker lands in the middle; later ones step around it so
                            // several don't stack exactly.
                            val spots = listOf(0f to 0f, 0.14f to -0.14f, -0.14f to 0.14f, 0.14f to 0.14f, -0.14f to -0.14f)
                            val (dx, dy) = spots[crop.stickers.size % spots.size]
                            onCrop(crop.copy(stickers = crop.stickers + io.github.seanchangx.badgeek.media.Sticker(System.nanoTime(), e, x = 0.5f + dx, y = 0.5f + dy)))
                        },
                        contentAlignment = Alignment.Center,
                    ) { Text(e, style = MaterialTheme.typography.headlineMedium) }
                }
            }
        }
    }
}

private fun filterName(f: io.github.seanchangx.badgeek.media.Filter) = when (f) {
    io.github.seanchangx.badgeek.media.Filter.None -> R.string.filter_none
    io.github.seanchangx.badgeek.media.Filter.Vivid -> R.string.filter_vivid
    io.github.seanchangx.badgeek.media.Filter.Warm -> R.string.filter_warm
    io.github.seanchangx.badgeek.media.Filter.Cool -> R.string.filter_cool
    io.github.seanchangx.badgeek.media.Filter.Mono -> R.string.filter_mono
    io.github.seanchangx.badgeek.media.Filter.Sepia -> R.string.filter_sepia
    io.github.seanchangx.badgeek.media.Filter.Fade -> R.string.filter_fade
}
