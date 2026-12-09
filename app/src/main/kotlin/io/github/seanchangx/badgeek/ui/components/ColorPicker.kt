package io.github.seanchangx.badgeek.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.seanchangx.badgeek.R

/** Parses "RRGGBB" or "#RRGGBB" into an opaque ARGB value; null when it isn't one. */
fun parseHexColor(text: String): Long? {
    val t = text.trim().removePrefix("#")
    if (t.length != 6 || !t.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
    return 0xFF000000L or t.toLong(16)
}

fun hexOf(argb: Long): String = "#%06X".format(argb and 0xFFFFFF)

/**
 * Custom theme colour: hex entry plus hue, saturation and brightness bars, all kept in step.
 * Same idea as the colour pickers in Telegram and Google's Material Theme Builder.
 */
@Composable
fun ColorPickerDialog(initial: Long, onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    val hsv0 = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(initial.toInt(), it) } }
    var h by remember { mutableFloatStateOf(hsv0[0]) }
    var s by remember { mutableFloatStateOf(hsv0[1]) }
    var v by remember { mutableFloatStateOf(hsv0[2]) }
    var hex by remember { mutableStateOf(hexOf(initial).drop(1)) }
    fun current(): Long = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)).toLong() and 0xFFFFFFFFL
    fun fromBars() { hex = hexOf(current()).drop(1) }
    val parsed = parseHexColor(hex)
    val color = Color(parsed ?: current())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.color_custom_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 12.dp)) {
                    Box(Modifier.size(56.dp).clip(CircleShape).background(color).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape))
                    Spacer(Modifier.width(16.dp))
                    OutlinedTextField(
                        value = hex,
                        onValueChange = { t ->
                            hex = t.removePrefix("#").filter { it.isLetterOrDigit() }.take(6).uppercase()
                            parseHexColor(hex)?.let { c ->
                                val hsv = FloatArray(3); android.graphics.Color.colorToHSV(c.toInt(), hsv)
                                h = hsv[0]; s = hsv[1]; v = hsv[2]
                            }
                        },
                        prefix = { Text("#") },
                        label = { Text(stringResource(R.string.color_hex)) },
                        isError = parsed == null,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done, autoCorrectEnabled = false),
                        keyboardActions = KeyboardActions(onDone = { parsed?.let(onPick) }),
                        modifier = Modifier.weight(1f),
                    )
                }
                GradientBar(
                    stringResource(R.string.color_hue), h / 360f,
                    Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f % 360f, 1f, 1f) }),
                    Color.hsv(h, 1f, 1f),
                ) { h = it * 360f; fromBars() }
                GradientBar(
                    stringResource(R.string.color_saturation), s,
                    Brush.horizontalGradient(listOf(Color.hsv(h, 0f, v), Color.hsv(h, 1f, v))),
                    color,
                ) { s = it; fromBars() }
                GradientBar(
                    stringResource(R.string.color_brightness), v,
                    Brush.horizontalGradient(listOf(Color.Black, Color.hsv(h, s, 1f))),
                    color,
                ) { v = it; fromBars() }
            }
        },
        confirmButton = { TextButton(onClick = { parsed?.let(onPick) }, enabled = parsed != null) { Text(stringResource(R.string.color_apply)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** A track painted with [brush] and a round thumb filled with [thumb]; [value] is 0..1. */
@Composable
private fun GradientBar(label: String, value: Float, brush: Brush, thumb: Color, onChange: (Float) -> Unit) {
    val thumbSize = 26.dp
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(32.dp)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
                setProgress { onChange(it.coerceIn(0f, 1f)); true }
            },
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        val thumbPx = with(LocalDensity.current) { thumbSize.toPx() }
        fun at(x: Float) = ((x - thumbPx / 2) / (widthPx - thumbPx)).coerceIn(0f, 1f)
        Box(
            Modifier.fillMaxWidth().height(32.dp)
                .pointerInput(widthPx) { detectTapGestures { onChange(at(it.x)) } }
                .pointerInput(widthPx) { detectHorizontalDragGestures { change, _ -> onChange(at(change.position.x)) } },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp).height(14.dp).clip(RoundedCornerShape(7.dp)).background(brush))
            val x = with(LocalDensity.current) { ((widthPx - thumbPx) * value).toDp() }
            Box(
                Modifier.offset(x = x).size(thumbSize).shadow(2.dp, CircleShape).background(Color.White, CircleShape)
                    .padding(3.dp).background(thumb, CircleShape),
            )
        }
    }
}

/** The "custom" swatch: a hue wheel until a colour is chosen, then that colour with an edit cue. */
@Composable
fun CustomSwatchFill(color: Long?, modifier: Modifier = Modifier) {
    if (color == null) {
        Box(modifier.background(Brush.sweepGradient((0..6).map { Color.hsv(it * 60f % 360f, 0.85f, 0.95f) }), CircleShape))
    } else {
        Box(modifier.background(Color(color), CircleShape))
    }
}

@Suppress("unused")
private fun Color.argbLong(): Long = toArgb().toLong() and 0xFFFFFFFFL
