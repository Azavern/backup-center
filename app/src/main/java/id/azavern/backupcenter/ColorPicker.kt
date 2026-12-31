package id.azavern.backupcenter

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt

private object Picker {
    val wide = 580.dp
    val maxWidth = 660.dp
    val ring = 2.dp
    val stroke = 1.dp
    val light = Color.White
    val dark = Color.Black
    val spectrum = Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f, 1f, 1f) })
    val shading = Brush.verticalGradient(listOf(dark.copy(alpha = 0f), dark))
    const val increment = 0.05f
}

internal data class PickerTone(val hue: Float, val saturation: Float, val value: Float) {
    val rgb get() = Color.hsv(hue, saturation, value).toArgb() and 0xFFFFFF

    fun at(x: Float, y: Float) = copy(saturation = x.coerceIn(0f, 1f), value = 1f - y.coerceIn(0f, 1f))

    companion object {
        // Preserve the selected hue on the neutral axis, where RGB has no defined hue.
        fun from(rgb: Int, priorHue: Float = 0f): PickerTone {
            val r = rgb shr 16 and 255
            val g = rgb shr 8 and 255
            val b = rgb and 255
            val highest = maxOf(r, g, b)
            val delta = (highest - minOf(r, g, b)).toFloat()
            if (delta == 0f) return PickerTone(priorHue, 0f, highest / 255f)
            val sector = when (highest) {
                r -> (g - b) / delta
                g -> (b - r) / delta + 2f
                else -> (r - g) / delta + 4f
            }
            return PickerTone((if (sector < 0) sector + 6f else sector) * 60f, delta / highest, highest / 255f)
        }
    }
}

private val toneSaver = listSaver<PickerTone, Float>(
    save = { listOf(it.hue, it.saturation, it.value) },
    restore = { PickerTone(it[0], it[1], it[2]) }
)

@Composable
internal fun CustomColorButton(selected: Int, choose: (Int) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    OutlinedButton({ open = true }, Modifier.fillMaxWidth().heightIn(min = Space.minTarget)) {
        Spacer(Modifier.size(Space.icon).background(selected.accentColor(), CircleShape)
            .border(Picker.stroke, MaterialTheme.colorScheme.outline, CircleShape))
        Spacer(Modifier.width(Space.xs))
        Text(stringResource(R.string.picker_custom))
    }
    if (open) ColorPickerDialog(selected, { open = false }) {
        open = false
        choose(it)
    }
}

@Composable
private fun ColorPickerDialog(selected: Int, dismiss: () -> Unit, choose: (Int) -> Unit) {
    var tone by rememberSaveable(stateSaver = toneSaver) { mutableStateOf(PickerTone.from(selected)) }
    var hex by rememberSaveable { mutableStateOf(selected.hexLabel()) }
    var editing by rememberSaveable { mutableStateOf(false) }
    val rgb = parseAccent(hex)
    fun update(next: PickerTone) {
        tone = next
        hex = next.rgb.hexLabel()
    }
    Dialog(onDismissRequest = { if (rgb != null) dismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.widthIn(max = Picker.maxWidth).safeDrawingPadding().padding(Space.sm),
            contentAlignment = Alignment.Center) {
            val wide = maxWidth >= Picker.wide * LocalDensity.current.fontScale.coerceAtLeast(1f)
            Surface(Modifier.widthIn(max = if (wide) Picker.maxWidth else Space.readingWidth),
                shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(Space.md),
                    verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                    Text(stringResource(R.string.picker_title), Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleLarge)
                    val controls: @Composable () -> Unit = {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                            Sample(selected, R.string.picker_before)
                            Sample(tone.rgb, R.string.picker_after)
                        }
                        if (!editing) {
                            TextButton({ editing = true }, Modifier.heightIn(min = Space.minTarget)) {
                                Text(stringResource(R.string.picker_hex))
                            }
                        } else {
                            OutlinedTextField(hex, { input ->
                                hex = input.take(8)
                                parseAccent(hex)?.let { tone = PickerTone.from(it, tone.hue) }
                            }, Modifier.fillMaxWidth(), singleLine = true, isError = rgb == null,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters,
                                    autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
                                label = { Text(stringResource(R.string.appearance_hex)) },
                                supportingText = if (rgb == null) {
                                    { Text(stringResource(R.string.appearance_invalid_hex)) }
                                } else null)
                        }
                        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.xs, Alignment.End)) {
                            TextButton(dismiss, Modifier.heightIn(min = Space.minTarget)) { Text(stringResource(R.string.cancel)) }
                            Button({ if (rgb != null) choose(rgb) }, Modifier.heightIn(min = Space.minTarget),
                                enabled = rgb != null) { Text(stringResource(R.string.apply)) }
                        }
                    }
                    if (wide) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.lg)) {
                            ColorField(tone, ::update, Modifier.weight(1f))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xs)) { controls() }
                        }
                    } else {
                        ColorField(tone, ::update, Modifier.fillMaxWidth())
                        controls()
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.Sample(rgb: Int, label: Int) {
    val swatch = rgb.accentColor()
    val code = rgb.hexLabel()
    Box(Modifier.weight(1f).heightIn(min = Space.minTarget).background(swatch, MaterialTheme.shapes.medium)
        .semantics { stateDescription = code }.padding(Space.xs), contentAlignment = Alignment.Center) {
        Text(stringResource(label), color = swatch.readableInk(), style = MaterialTheme.typography.labelLarge)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColorField(tone: PickerTone, edit: (PickerTone) -> Unit, modifier: Modifier) {
    val pure = Color.hsv(tone.hue, 1f, 1f)
    val ramp = remember(pure) { Brush.horizontalGradient(listOf(Picker.light, pure)) }
    val onTouch by rememberUpdatedState<(Float, Float) -> Unit> { x, y -> edit(tone.at(x, y)) }
    val hueLabel = stringResource(R.string.picker_hue)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        val shape = MaterialTheme.shapes.medium
        Box(Modifier.fillMaxWidth().aspectRatio(1.8f)
            .background(ramp, shape).background(Picker.shading, shape)
            .border(Picker.stroke, MaterialTheme.colorScheme.outlineVariant, shape)
            .toneActions(tone, edit)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    onTouch(down.position.x / size.width, down.position.y / size.height)
                    drag(down.id) {
                        it.consume()
                        onTouch(it.position.x / size.width, it.position.y / size.height)
                    }
                }
            }) {
            Canvas(Modifier.matchParentSize()) {
                val center = Offset(size.width * tone.saturation, size.height * (1f - tone.value))
                val radius = Space.xs.toPx()
                drawCircle(Picker.dark, radius, center, style = Stroke(Space.xxs.toPx()))
                drawCircle(Picker.light, radius, center, style = Stroke(Picker.ring.toPx()))
            }
        }
        Slider(value = tone.hue, onValueChange = { edit(tone.copy(hue = it)) }, valueRange = 0f..360f,
            modifier = Modifier.fillMaxWidth().heightIn(min = Space.minTarget).semantics { contentDescription = hueLabel },
            thumb = {
                Spacer(Modifier.size(Space.icon).background(pure, CircleShape)
                    .border(Picker.stroke, Picker.dark, CircleShape).padding(Picker.stroke)
                    .border(Picker.ring, Picker.light, CircleShape))
            },
            track = { Spacer(Modifier.fillMaxWidth().height(Space.md).background(Picker.spectrum, CircleShape)) })
    }
}

@Composable
private fun Modifier.toneActions(tone: PickerTone, edit: (PickerTone) -> Unit): Modifier {
    fun adjust(dx: Int = 0, dy: Int = 0): Boolean {
        val next = tone.at(tone.saturation + dx * Picker.increment, 1f - tone.value + dy * Picker.increment)
        if (next == tone) return false
        edit(next)
        return true
    }
    val label = stringResource(R.string.picker_tone)
    val description = stringResource(R.string.picker_tone_value,
        (tone.saturation * 100).roundToInt(), (tone.value * 100).roundToInt())
    val actions = listOf(
        CustomAccessibilityAction(stringResource(R.string.picker_more_saturated)) { adjust(dx = 1) },
        CustomAccessibilityAction(stringResource(R.string.picker_less_saturated)) { adjust(dx = -1) },
        CustomAccessibilityAction(stringResource(R.string.picker_brighter)) { adjust(dy = -1) },
        CustomAccessibilityAction(stringResource(R.string.picker_darker)) { adjust(dy = 1) },
    )
    return semantics {
        contentDescription = label
        stateDescription = description
        customActions = actions
    }.onKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) false
        else when (event.key) {
            Key.DirectionLeft -> adjust(dx = -1)
            Key.DirectionRight -> adjust(dx = 1)
            Key.DirectionUp -> adjust(dy = -1)
            Key.DirectionDown -> adjust(dy = 1)
            else -> false
        }
    }.focusable()
}
