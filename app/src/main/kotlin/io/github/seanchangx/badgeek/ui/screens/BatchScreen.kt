package io.github.seanchangx.badgeek.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.rounded.Check
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Rotate90DegreesCw
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.seanchangx.badgeek.BatchItem
import io.github.seanchangx.badgeek.BatchState
import io.github.seanchangx.badgeek.R
import io.github.seanchangx.badgeek.ble.LinkState
import io.github.seanchangx.badgeek.media.Crop
import io.github.seanchangx.badgeek.ui.components.BadgePreview

/** Several photos picked at once: adjust each if needed, then send them one after another. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchScreen(
    state: BatchState,
    link: LinkState,
    remembered: Boolean,
    onCrop: (Int, Crop) -> Unit,
    onRemove: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onSlideshow: (Boolean) -> Unit,
    onInterval: (Int) -> Unit,
    onSend: () -> Unit,
    onCancelSend: () -> Unit,
    onConnect: () -> Unit,
    onClose: () -> Unit,
) {
    var editing by remember { mutableStateOf<Int?>(null) }
    val ready = state as? BatchState.Ready
    val busy = (ready?.sending ?: 0) > 0
    var confirmStop by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = busy) { confirmStop = true }
    if (confirmStop) StopSendingDialog(onStop = { confirmStop = false; onCancelSend() }, onKeep = { confirmStop = false })
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when (state) {
                            is BatchState.Ready -> pluralStringResource(R.plurals.batch_title, state.items.size, state.items.size)
                            is BatchState.Loading -> stringResource(R.string.editor_loading)
                            BatchState.Empty -> ""
                        },
                    )
                },
                navigationIcon = { IconButton(onClick = { if (busy) confirmStop = true else onClose() }) { Icon(Icons.Rounded.Close, stringResource(R.string.action_close)) } },
            )
        },
        bottomBar = {
            if (ready != null) Surface(color = MaterialTheme.colorScheme.background) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    when {
                        busy -> {
                            val progress = (link as? LinkState.Sending)?.progress ?: 0f
                            val parts = if (ready.slideshow) 1 else ready.items.size
                            LinearProgressIndicator(
                                progress = { ((ready.sending - 1) + progress) / parts },
                                modifier = Modifier.fillMaxWidth().height(6.dp), gapSize = 0.dp, drawStopIndicator = {},
                            )
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                                Text(
                                    if (ready.slideshow) stringResource(R.string.badge_sending, (progress * 100).toInt())
                                    else stringResource(R.string.batch_sending, ready.sending, ready.items.size),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = onCancelSend) { Text(stringResource(R.string.action_cancel)) }
                            }
                        }
                        link is LinkState.Ready || remembered -> Button(onClick = onSend, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                            Icon(Icons.AutoMirrored.Rounded.Send, null, Modifier.size(18.dp))
                            Text(
                                if (ready.slideshow) stringResource(R.string.batch_send_slideshow)
                                else pluralStringResource(R.plurals.batch_send, ready.items.size, ready.items.size),
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                        else -> Button(onClick = onConnect, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(stringResource(R.string.badge_connect)) }
                    }
                    if (!busy && ready.sent > 0) Text(
                        stringResource(R.string.batch_stopped, ready.sent, ready.items.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        },
    ) { pad ->
        when (state) {
            is BatchState.Ready -> LazyVerticalGrid(
                columns = GridCells.Adaptive(140.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    Text(
                        stringResource(R.string.batch_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    SendModeCard(state, enabled = !busy, onSlideshow, onInterval)
                }
                items(state.items, key = { it.id }) { item ->
                    val index = state.items.indexOf(item) + 1
                    BatchTile(
                        item, index,
                        sent = busy && !state.slideshow && index < state.sending,
                        current = busy && !state.slideshow && index == state.sending,
                        enabled = !busy,
                        canMoveEarlier = index > 1, canMoveLater = index < state.items.size,
                        onEdit = { editing = item.id }, onRemove = { onRemove(item.id) },
                        onMove = { onMove(item.id, it) },
                    )
                }
            }
            is BatchState.Loading -> Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            BatchState.Empty -> Unit
        }
    }

    val item = ready?.items?.firstOrNull { it.id == editing }
    if (item != null) {
        ModalBottomSheet(onDismissRequest = { editing = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
                BadgePreview(
                    frames = listOf(item.source.preview),
                    frameTimeMs = 0,
                    crop = item.crop,
                    onCropChange = { onCrop(item.id, it) },
                    description = stringResource(R.string.editor_preview_description),
                    modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp).align(Alignment.CenterHorizontally),
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
                    Text(stringResource(R.string.editor_gesture_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    IconButton(onClick = { onCrop(item.id, item.crop.rotated()) }) { Icon(Icons.Rounded.Rotate90DegreesCw, stringResource(R.string.editor_rotate)) }
                }
                Row(Modifier.align(Alignment.End)) {
                    TextButton(onClick = { onCrop(item.id, item.crop.reframed()) }, enabled = item.crop != item.crop.reframed()) { Text(stringResource(R.string.editor_reset)) }
                    TextButton(onClick = { editing = null }) { Text(stringResource(R.string.action_done)) }
                }
            }
        }
    }
}

@Composable
private fun BatchTile(
    item: BatchItem, index: Int, sent: Boolean, current: Boolean, enabled: Boolean,
    canMoveEarlier: Boolean, canMoveLater: Boolean,
    onEdit: () -> Unit, onRemove: () -> Unit, onMove: (Int) -> Unit,
) {
    Box {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(CircleShape).then(if (enabled) Modifier.clickable(onClick = onEdit) else Modifier)) {
            BadgePreview(
                frames = listOf(item.source.preview),
                frameTimeMs = 0,
                crop = item.crop,
                onCropChange = null,
                description = stringResource(R.string.batch_item, index),
                modifier = Modifier.fillMaxSize(),
            )
            if (sent || current) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                if (current) CircularProgressIndicator(Modifier.size(36.dp), color = androidx.compose.ui.graphics.Color.White)
                else Icon(Icons.Rounded.Check, null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(40.dp))
            }
        }
        if (enabled) FilledTonalIconButton(onClick = onRemove, modifier = Modifier.align(Alignment.TopEnd).size(32.dp)) {
            Icon(Icons.Rounded.Close, stringResource(R.string.batch_remove), Modifier.size(18.dp))
        }
        // Order is the send order and the slideshow order (the vendor's 前移 / 后移).
        if (enabled) Row(Modifier.align(Alignment.BottomCenter), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            FilledTonalIconButton(onClick = { onMove(-1) }, enabled = canMoveEarlier, modifier = Modifier.size(32.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.batch_move_earlier), Modifier.size(18.dp))
            }
            FilledTonalIconButton(onClick = { onMove(1) }, enabled = canMoveLater, modifier = Modifier.size(32.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, stringResource(R.string.batch_move_later), Modifier.size(18.dp))
            }
        }
    }
}

/** One picture after another, or all of them as a slideshow (the vendor app's "多图轮播"). */
@Composable
private fun SendModeCard(state: BatchState.Ready, enabled: Boolean, onSlideshow: (Boolean) -> Unit, onInterval: (Int) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            androidx.compose.material3.SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = !state.slideshow, onClick = { onSlideshow(false) }, enabled = enabled, icon = {},
                    shape = androidx.compose.material3.SegmentedButtonDefaults.itemShape(0, 2),
                ) { Text(stringResource(R.string.batch_mode_each)) }
                SegmentedButton(
                    selected = state.slideshow, onClick = { onSlideshow(true) }, enabled = enabled && state.canSlideshow, icon = {},
                    shape = androidx.compose.material3.SegmentedButtonDefaults.itemShape(1, 2),
                ) { Text(stringResource(R.string.batch_mode_slideshow)) }
            }
            if (state.slideshow) {
                Text(stringResource(R.string.batch_interval), style = MaterialTheme.typography.labelLarge)
                androidx.compose.material3.SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val options = io.github.seanchangx.badgeek.media.MediaPipeline.SLIDESHOW_SECONDS
                    options.forEachIndexed { i, sec ->
                        SegmentedButton(
                            selected = state.intervalSec == sec, onClick = { onInterval(sec) }, enabled = enabled, icon = {},
                            shape = androidx.compose.material3.SegmentedButtonDefaults.itemShape(i, options.size),
                        ) { Text(stringResource(R.string.batch_interval_seconds, sec)) }
                    }
                }
            }
            Text(
                stringResource(
                    when {
                        !state.canSlideshow -> R.string.batch_slideshow_limit
                        state.slideshow -> R.string.batch_slideshow_hint
                        else -> R.string.batch_each_hint
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
