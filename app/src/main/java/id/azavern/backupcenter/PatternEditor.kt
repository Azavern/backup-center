package id.azavern.backupcenter

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType

@Composable
internal fun <T> ToolOptions(title: Int, value: T, vararg choices: Pair<T, Int>,
                              help: (() -> Unit)? = null, choose: (T) -> Unit) {
    Column {
        if (help == null) Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
        else Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            IconButton(help) { Icon(painterResource(R.drawable.ic_profile_info), stringResource(R.string.work_details)) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            for ((option, label) in choices) {
                FilterChip(selected = value == option, onClick = { choose(option) },
                    label = { Text(stringResource(label)) })
            }
        }
    }
}

@Composable
internal fun ToolSwitch(label: Int, selected: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = Space.minTarget).toggleable(selected, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
        Text(stringResource(label), Modifier.weight(1f))
        Switch(selected, onCheckedChange = null)
    }
}

@Composable
private fun NumberField(label: Int, value: String, modifier: Modifier, edit: (String) -> Unit) {
    OutlinedTextField(value, edit, modifier, singleLine = true,
        label = { Text(stringResource(label)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}

@Composable
internal fun PatternEditor(
    pattern: NamePattern, folders: Boolean, allowMatchReplacement: Boolean = false, edit: (NamePattern) -> Unit
) {
    val matching = pattern.position == LabelPosition.MATCH
    val sample = stringResource(if (folders) R.string.naming_folder_sample else R.string.naming_file_sample)
    val original = if (matching) {
        val end = if (folders) sample.length else stemEnd(sample)
        val stem = sample.take(end)
        val titled = when (pattern.matchPosition) {
            MatchPosition.START -> pattern.matchText + stem
            MatchPosition.ANYWHERE, MatchPosition.END -> stem + pattern.matchText
        }
        titled + sample.drop(end)
    } else sample
    val example = pattern.example(original, folders)
    var showHelp by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        val positions = buildList {
            add(LabelPosition.WHOLE to R.string.naming_whole)
            add(LabelPosition.PREFIX to R.string.naming_prefix)
            add(LabelPosition.INFIX to R.string.naming_infix)
            add(LabelPosition.SUFFIX to R.string.naming_suffix)
            if (allowMatchReplacement) add(LabelPosition.MATCH to R.string.naming_match_replace)
        }
        ToolOptions(R.string.naming_position, pattern.position, *positions.toTypedArray(), help = { showHelp = true }) {
            edit(pattern.copy(position = it))
        }
        if (matching) {
            Field(R.string.naming_match_text, pattern.matchText) { edit(pattern.copy(matchText = it)) }
            ToolOptions(R.string.naming_match_where, pattern.matchPosition,
                MatchPosition.END to R.string.naming_match_end,
                MatchPosition.START to R.string.naming_match_start,
                MatchPosition.ANYWHERE to R.string.naming_match_anywhere) {
                edit(pattern.copy(matchPosition = it))
            }
        }
        ToolOptions(R.string.naming_series, pattern.order, LabelOrder.NUMBER to R.string.naming_numbers,
            LabelOrder.LETTER to R.string.naming_letters, LabelOrder.TEXT to R.string.naming_text) {
            edit(pattern.copy(order = it))
        }
        Field(R.string.naming_label, pattern.label) { edit(pattern.copy(label = it)) }
        if (pattern.order != LabelOrder.TEXT) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                NumberField(R.string.naming_start, pattern.start, Modifier.weight(1f)) { edit(pattern.copy(start = it)) }
                NumberField(R.string.naming_width, pattern.width, Modifier.weight(1f)) { edit(pattern.copy(width = it)) }
            }
        }
        if (pattern.position == LabelPosition.INFIX) {
            NumberField(R.string.naming_offset, pattern.offset, Modifier.fillMaxWidth()) { edit(pattern.copy(offset = it)) }
        }
        if (pattern.position != LabelPosition.WHOLE && !matching) {
            Field(R.string.naming_separator, pattern.separator) { edit(pattern.copy(separator = it)) }
        }
        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) {
            Column(Modifier.fillMaxWidth().padding(Space.md), verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
                Text(stringResource(R.string.naming_sample), style = MaterialTheme.typography.labelMedium)
                if (example == null) Text(stringResource(R.string.naming_incomplete), color = MaterialTheme.colorScheme.error)
                else Text(stringResource(R.string.naming_change, original, example), style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary)

            }
        }
    }
    if (showHelp) WorkDetails(stringResource(R.string.naming_pattern), stringResource(R.string.naming_hint)) {
        showHelp = false
    }
}
