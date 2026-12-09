package io.github.seanchangx.badgeek.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Add
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.seanchangx.badgeek.ui.components.ColorPickerDialog
import io.github.seanchangx.badgeek.ui.components.CustomSwatchFill
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.seanchangx.badgeek.R
import io.github.seanchangx.badgeek.ble.LinkState
import io.github.seanchangx.badgeek.media.Crop
import io.github.seanchangx.badgeek.media.TextSpec
import io.github.seanchangx.badgeek.ui.components.BadgePreview
import io.github.seanchangx.badgeek.ui.components.hexOf
import io.github.seanchangx.badgeek.ui.theme.onColorFor

/** Scrolling text (the vendor app's "文字跑马灯"), previewed exactly as the badge will play it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextScreen(
    spec: TextSpec,
    frames: Pair<List<Bitmap>, Int>?,
    link: LinkState,
    remembered: Boolean,
    onChange: (TextSpec) -> Unit,
    onSend: () -> Unit,
    onCancelSend: () -> Unit,
    onConnect: () -> Unit,
    onClose: () -> Unit,
    fonts: List<java.io.File> = emptyList(),
    onAddFont: () -> Unit = {},
    onRemoveFont: (java.io.File) -> Unit = {},
) {
    val sample = stringResource(R.string.text_sample)
    LaunchedEffect(Unit) { onChange(if (spec.text.isEmpty()) spec.copy(text = sample) else spec) }
    val locked = link is LinkState.Sending || link is LinkState.Connecting
    var confirmStop by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = locked) { confirmStop = true }
    if (confirmStop) StopSendingDialog(onStop = { confirmStop = false; onCancelSend() }, onKeep = { confirmStop = false })
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.text_title)) },
                navigationIcon = { IconButton(onClick = { if (locked) confirmStop = true else onClose() }) { Icon(Icons.Rounded.Close, stringResource(R.string.action_close)) } },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth().widthIn(max = 480.dp).align(Alignment.CenterHorizontally)) {
                val (list, ms) = frames ?: (emptyList<Bitmap>() to 0)
                if (list.isNotEmpty()) BadgePreview(list, ms, Crop(), null, stringResource(R.string.editor_preview_description), Modifier.fillMaxWidth())
            }
            OutlinedTextField(
                value = spec.text,
                onValueChange = { onChange(spec.copy(text = it.take(200))) },
                label = { Text(stringResource(R.string.text_input)) },
                enabled = !locked,
                modifier = Modifier.fillMaxWidth(),
            )
            Label(stringResource(R.string.text_style))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                val styles = listOf(
                    TextSpec.Style.Left to R.string.text_style_left, TextSpec.Style.Up to R.string.text_style_up,
                    TextSpec.Style.Blink to R.string.text_style_blink, TextSpec.Style.Still to R.string.text_style_still,
                )
                styles.forEachIndexed { i, (s, label) ->
                    SegmentedButton(
                        selected = spec.style == s, onClick = { onChange(spec.copy(style = s)) }, enabled = !locked, icon = {},
                        shape = SegmentedButtonDefaults.itemShape(i, styles.size),
                    ) { Text(stringResource(label), maxLines = 1) }
                }
            }
            Label(stringResource(R.string.text_font))
            FontChips(spec, fonts, !locked, onChange, onAddFont, onRemoveFont)
            Label(stringResource(R.string.text_color))
            ColorRow(spec.textColor, !locked) { onChange(spec.copy(textColor = it)) }
            Label(stringResource(R.string.text_background))
            ColorRow(spec.background, !locked) { onChange(spec.copy(background = it)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label(stringResource(R.string.text_size), Modifier.widthIn(min = 72.dp))
                val size = remember { SliderState(spec.size.toFloat(), 0, TextSpec.SIZES.first.toFloat()..TextSpec.SIZES.last.toFloat()) }
                Slider(
                    size,
                    onValueChange = { size.value = it; onChange(spec.copy(size = it.toInt())) },
                    enabled = !locked,
                    modifier = Modifier.weight(1f),
                    track = { SliderDefaults.Track(sliderState = it, drawStopIndicator = null, thumbTrackGapSize = 0.dp) },
                )
            }
            if (spec.style != TextSpec.Style.Still) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label(stringResource(R.string.text_period), Modifier.weight(1f))
                    Text(
                        stringResource(R.string.text_period_value, spec.periodMs / 1000f),
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    )
                }
                val range = TextSpec.PERIOD_MS
                val period = remember {
                    SliderState(spec.periodMs.toFloat(), (range.last - range.first) / TextSpec.PERIOD_STEP_MS - 1, range.first.toFloat()..range.last.toFloat())
                }
                Slider(
                    period,
                    onValueChange = { period.value = it; onChange(spec.copy(periodMs = it.toInt())) },
                    enabled = !locked,
                    modifier = Modifier.fillMaxWidth(),
                    // Half-second steps without a row of tick dots.
                    track = { SliderDefaults.Track(sliderState = it, drawStopIndicator = null, drawTick = { _, _ -> }, thumbTrackGapSize = 0.dp) },
                )
            }
            frames?.let { (list, _) ->
                Text(
                    if (list.size > 1) pluralStringResource(R.plurals.frames, list.size, list.size) else stringResource(R.string.history_item_picture),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            when {
                link is LinkState.Connecting || link is LinkState.Sending -> SendProgress(link, onCancelSend)
                link is LinkState.Ready || remembered -> Button(onClick = onSend, enabled = frames != null && spec.text.isNotBlank(), modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.Send, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.editor_send), modifier = Modifier.padding(start = 8.dp))
                }
                else -> Button(onClick = onConnect, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(stringResource(R.string.badge_connect)) }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelLarge, modifier = modifier)
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ColorRow(selected: Long, enabled: Boolean, onPick: (Long) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val custom = selected !in TextSpec.COLORS
    // Wraps instead of scrolling sideways, so every colour and the custom one are in view.
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TextSpec.COLORS.forEach { c -> Swatch(c, c == selected, enabled, hexOf(c)) { onPick(c) } }
        val label = stringResource(R.string.text_color_custom)
        Box(
            Modifier.size(40.dp).alpha(if (enabled) 1f else 0.38f).clip(CircleShape)
                .border(if (custom) 3.dp else 1.dp, if (custom) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                .selectable(custom, enabled = enabled, role = Role.RadioButton) { picking = true }
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            CustomSwatchFill(if (custom) selected else null, Modifier.fillMaxSize())
            Icon(
                if (custom) Icons.Rounded.Check else Icons.Rounded.Edit, null,
                tint = if (custom) onColorFor(Color(selected)) else Color.White, modifier = Modifier.size(18.dp),
            )
        }
    }
    if (picking) ColorPickerDialog(initial = selected, onDismiss = { picking = false }, onPick = { onPick(it); picking = false })
}

@Composable
private fun Swatch(c: Long, on: Boolean, enabled: Boolean, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).alpha(if (enabled) 1f else 0.38f).clip(CircleShape).background(Color(c))
            .border(if (on) 3.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
            .selectable(on, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { if (on) Icon(Icons.Rounded.Check, null, tint = onColorFor(Color(c)), modifier = Modifier.size(20.dp)) }
}

private fun fontName(f: TextSpec.Font) = when (f) {
    TextSpec.Font.Sans -> R.string.text_font_sans
    TextSpec.Font.Serif -> R.string.text_font_serif
    TextSpec.Font.Mono -> R.string.text_font_mono
    TextSpec.Font.Condensed -> R.string.text_font_condensed
    TextSpec.Font.Script -> R.string.text_font_script
}

/**
 * The built-in typefaces, fonts the user added (each written in itself), and "Add font". Android
 * doesn't let apps list fonts installed through a phone maker's theme store, so a font file
 * (.ttf / .otf) is added the way design apps do it. Long-press an added font to remove it.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FontChips(
    spec: TextSpec,
    fonts: List<java.io.File>,
    enabled: Boolean,
    onChange: (TextSpec) -> Unit,
    onAddFont: () -> Unit,
    onRemoveFont: (java.io.File) -> Unit,
) {
    var removing by remember { mutableStateOf<java.io.File?>(null) }
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        TextSpec.Font.entries.forEach { f ->
            androidx.compose.material3.FilterChip(
                selected = spec.fontFile == null && spec.font == f,
                onClick = { onChange(spec.copy(font = f, fontFile = null)) },
                enabled = enabled,
                label = { Text(stringResource(fontName(f)), fontFamily = androidx.compose.ui.text.font.FontFamily(f.typeface())) },
            )
        }
        fonts.forEach { file ->
            val face = remember(file) { io.github.seanchangx.badgeek.media.TextMarquee.fileTypeface(file.path) }
            val on = spec.fontFile == file.path
            // A filter chip that also takes a long press (the stock chip has no long-click).
            androidx.compose.material3.Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                contentColor = if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                border = if (on) null else androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.height(32.dp).alpha(if (enabled) 1f else 0.38f).clip(RoundedCornerShape(8.dp))
                    .combinedClickable(enabled = enabled, role = Role.RadioButton, onLongClick = { removing = file }) { onChange(spec.copy(fontFile = file.path)) },
            ) {
                Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (on) Icon(Icons.Rounded.Check, null, Modifier.padding(end = 6.dp).size(18.dp))
                    Text(
                        file.nameWithoutExtension, maxLines = 1, style = MaterialTheme.typography.labelLarge,
                        fontFamily = face?.let { androidx.compose.ui.text.font.FontFamily(it) },
                    )
                }
            }
        }
        androidx.compose.material3.AssistChip(
            onClick = onAddFont,
            enabled = enabled,
            label = { Text(stringResource(R.string.text_font_add)) },
            leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) },
        )
    }
    if (fonts.isNotEmpty()) {
        Text(stringResource(R.string.text_font_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    removing?.let { file ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.text_font_remove_title, file.nameWithoutExtension)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { removing = null; onRemoveFont(file) }) {
                    Text(stringResource(R.string.text_font_remove), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { removing = null }) { Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant) } },
        )
    }
}
