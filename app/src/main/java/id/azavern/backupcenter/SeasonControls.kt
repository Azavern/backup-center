package id.azavern.backupcenter

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState

private const val SCHEDULE_HOLD_MS = 2_000L

@Composable
internal fun AutomaticSeason(options: Appearance, edit: (Appearance) -> Unit) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    val base = LocalViewConfiguration.current
    val hold = remember(base) {
        object : ViewConfiguration by base {
            override val longPressTimeoutMillis = SCHEDULE_HOLD_MS
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides hold) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = Space.minTarget)
                .semantics { toggleableState = ToggleableState(options.automatic) }
                .combinedClickable(
                    role = Role.Switch,
                    onLongClickLabel = stringResource(R.string.schedule_choose),
                    onLongClick = { choosing = true },
                    onClick = { edit(options.copy(automatic = !options.automatic)) },
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.sm),
        ) {
            Text(stringResource(R.string.automatic_season), Modifier.weight(1f))
            Switch(options.automatic, onCheckedChange = null)
        }
    }
    if (choosing) {
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text(stringResource(R.string.schedule_choose)) },
            text = {
                Column(Modifier.selectableGroup().pageScroll(), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                    Text(stringResource(R.string.schedule_order), style = MaterialTheme.typography.bodySmall)
                    for (schedule in SeasonSchedule.entries) {
                        val selected = options.schedule == schedule
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = Space.minTarget)
                                .selectable(selected, role = Role.RadioButton) {
                                    choosing = false
                                    edit(options.copy(schedule = schedule))
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Space.sm),
                        ) {
                            RadioButton(selected, onClick = null)
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(schedule.label), style = MaterialTheme.typography.titleSmall)
                                Text(stringResource(schedule.months), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ choosing = false }) { Text(stringResource(R.string.close)) } },
        )
    }
}

@Composable
internal fun MusicPicker(mode: MusicMode, track: ThemeTrack?, select: (MusicMode) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        MusicMode.entries.forEachIndexed { index, option ->
            SegmentedButton(
                selected = mode == option,
                onClick = { select(option) },
                shape = SegmentedButtonDefaults.itemShape(index, MusicMode.entries.size),
                modifier = Modifier.heightIn(min = Space.minTarget),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.primary,
                    activeContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                icon = {},
            ) { Text(stringResource(option.label)) }
        }
    }
    if (track != null) {
        Text(stringResource(track.title), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
