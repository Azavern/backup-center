package id.azavern.backupcenter

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt

private object ThemeSize {
    val ring = 2.dp
    const val badgeTint = 0.12f
    const val previewRatio = 2.2f
    const val maxPercent = 100f
}

private val accents = listOf(
    MINT_RGB to R.string.appearance_mint,
    0x73B7FF to R.string.appearance_blue,
    0xC3A0FF to R.string.appearance_purple,
    0xFF91B9 to R.string.appearance_pink,
    0xFFAB72 to R.string.appearance_orange,
    0xF3D36C to R.string.appearance_yellow,
)

@Composable
internal fun ThemeScreen(model: AppearanceModel, launchPicker: (() -> Unit) -> Unit, pickerReturned: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pickerReturned()
        if (uri != null) model.setPicture(uri)
    }
    if (state.loading) {
        LoadingState()
        return
    }
    val options = state.options
    Column(
        Modifier.fillMaxWidth().pageScroll().padding(vertical = Space.sm),
        verticalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        ThemeSection(R.string.appearance_choice) {
            StyleMenu(state.effective.choice) { model.edit(options.manual(it)) }
            AutomaticSeason(options, model::edit)
            ToolSwitch(R.string.appearance_motion, options.animated) { model.edit(options.copy(animated = it)) }
        }
        ThemeSection(R.string.music_section) {
            MusicPicker(options.music, state.effective.track) { model.edit(options.copy(music = it)) }
            PercentSlider(R.string.music_volume, options.musicVolume) {
                model.edit(options.copy(musicVolume = it))
            }
        }
        ThemeSection(R.string.appearance_mode) {
            ModePicker(options.mode) { model.edit(options.copy(mode = it)) }
        }
        ThemeSection(R.string.appearance_accent) {
            ToolSwitch(R.string.appearance_dynamic, options.dynamic) { model.edit(options.copy(dynamic = it)) }
            if (!options.dynamic) {
                AccentPicker(options.palette, model::setAccent)
                CustomColorButton(options.palette, model::setAccent)
                if (options.custom) {
                    TextButton({ model.edit(options.copy(custom = false)) }) {
                        Text(stringResource(R.string.appearance_reset))
                    }
                }
            }
        }
        ThemeSection(R.string.appearance_picture) {
            PicturePicker(
                state,
                pick = { launchPicker { picker.launch(arrayOf("image/*")) } },
                remove = model::clearPicture,
                edit = { model.edit(it) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StyleMenu(selected: ThemeChoice, choose: (ThemeChoice) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ expanded = true }, Modifier.fillMaxWidth().heightIn(min = Space.minTarget),
            shape = MaterialTheme.shapes.medium) {
            ThemeIcon(selected)
            Spacer(Modifier.width(Space.sm))
            Text(stringResource(selected.label), Modifier.weight(1f))
            ExposedDropdownMenuDefaults.TrailingIcon(expanded)
        }
        DropdownMenu(expanded, { expanded = false }) {
            ThemeGroup(R.string.appearance_style, Style.entries, selected) { expanded = false; choose(it) }
            HorizontalDivider()
            ThemeGroup(R.string.appearance_season, Season.entries, selected) { expanded = false; choose(it) }
        }
    }
}

@Composable
private fun ThemeIcon(choice: ThemeChoice) {
    val resource = when (choice) {
        Style.DEFAULT -> R.drawable.ic_theme_default
        Style.MINIMAL -> R.drawable.ic_theme_minimal
        Style.BRUTAL -> R.drawable.ic_theme_brutal
        Style.GLASS -> R.drawable.ic_theme_glass
        Style.NEU -> R.drawable.ic_theme_neu
        Style.SKEU -> R.drawable.ic_theme_skeu
        Season.WINTER -> R.drawable.ic_theme_winter
        Season.SPRING -> R.drawable.ic_theme_spring
        Season.SUMMER -> R.drawable.ic_theme_summer
        Season.FALL -> R.drawable.ic_theme_fall
    }
    val color = choice.rgb.accentColor()
    val background = color.copy(alpha = ThemeSize.badgeTint).compositeOver(MaterialTheme.colorScheme.surface)
    val ink = remember(background, color) {
        color.readableAgainst(background, dark = background.readableInk() == Color.White)
    }
    Box(Modifier.size(Space.xl).background(background, MaterialTheme.shapes.small),
        contentAlignment = Alignment.Center) {
        Icon(painterResource(resource), contentDescription = null, modifier = Modifier.size(Space.icon), tint = ink)
    }
}

@Composable
private fun ThemeGroup(title: Int, choices: List<ThemeChoice>, selected: ThemeChoice, choose: (ThemeChoice) -> Unit) {
    Text(stringResource(title), Modifier.padding(horizontal = Space.md, vertical = Space.xs)
        .semantics { heading() }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    for (item in choices) {
        DropdownMenuItem(text = { Text(stringResource(item.label)) },
            leadingIcon = { ThemeIcon(item) },
            trailingIcon = { if (item == selected) Icon(painterResource(R.drawable.ic_check), null) },
            onClick = { choose(item) })
    }
}

@Composable
private fun ThemeSection(title: Int, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Panel(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.fillMaxWidth().padding(Space.md), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            Text(stringResource(title), Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium, color = colors.primary)
            content()
        }
    }
}

@Composable
private fun ModePicker(selected: ThemeMode, choose: (ThemeMode) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = when {
            maxWidth >= Space.readingWidth * LocalDensity.current.fontScale -> 4
            maxWidth >= Space.readingWidth / 2 * LocalDensity.current.fontScale -> 2
            else -> 1
        }
        Column(verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
            for (row in ThemeMode.entries.chunked(columns)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    row.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = selected == mode,
                            onClick = { choose(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index, row.size),
                            modifier = Modifier.heightIn(min = Space.minTarget),
                        ) { Text(stringResource(mode.label)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccentPicker(selected: Int, choose: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        FlowRow(
            Modifier.fillMaxWidth().selectableGroup(),
            maxItemsInEachRow = if (maxWidth < Space.minTarget * accents.size) accents.size / 2 else accents.size,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            for ((rgb, label) in accents) {
                val name = stringResource(label)
                val swatch = rgb.accentColor()
                val active = selected == rgb
                Box(
                    Modifier.size(Space.minTarget).clip(CircleShape)
                        .selectable(active, role = Role.RadioButton, onClick = { choose(rgb) })
                        .semantics { contentDescription = name }
                        .border(ThemeSize.ring, if (active) colors.primary else Color.Transparent, CircleShape)
                        .padding(Space.xxs).background(swatch, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (active) Icon(painterResource(R.drawable.ic_check), null, tint = swatch.readableInk())
                }
            }
        }
    }
}

@Composable
private fun PicturePicker(state: AppearanceState, pick: () -> Unit, remove: () -> Unit, edit: (Appearance) -> Unit) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    val options = state.options
    val picture = state.picture
    if (state.changingPicture) {
        LoadingState()
    } else {
        if (picture != null) {
            Wallpaper(picture, options.opacity,
                Modifier.fillMaxWidth().aspectRatio(ThemeSize.previewRatio).clip(MaterialTheme.shapes.medium))
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            OutlinedButton(pick, Modifier.weight(1f).heightIn(min = Space.minTarget)) {
                Text(stringResource(if (state.hasPicture) R.string.appearance_replace else R.string.appearance_pick))
            }
            if (state.hasPicture) {
                TextButton({ confirming = true }, Modifier.heightIn(min = Space.minTarget),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Text(stringResource(R.string.remove))
                }
            }
        }
        if (picture != null) {
            ToolSwitch(R.string.appearance_overlay, options.shade) { edit(options.copy(shade = it)) }
            if (options.shade) {
                PercentSlider(R.string.appearance_strength, options.percent) { edit(options.copy(percent = it)) }
            }
        }
    }
    if (confirming) {
        Confirm(stringResource(R.string.appearance_remove), stringResource(R.string.appearance_original),
            R.string.remove, { confirming = false }) {
            confirming = false
            remove()
        }
    }
}

@Composable
private fun PercentSlider(title: Int, value: Int, change: (Int) -> Unit) {
    val label = stringResource(title)
    val percent = stringResource(R.string.appearance_percent, value)
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(percent, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value.toFloat(),
            valueRange = 0f..ThemeSize.maxPercent,
            onValueChange = { change(it.roundToInt()) },
            modifier = Modifier.semantics { contentDescription = label; stateDescription = percent },
        )
    }
}
