package id.azavern.backupcenter

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
private fun Local.sizeLabel() = if (size < 0) stringResource(R.string.upload_unknown_size) else formatBytes(size)

@Composable
internal fun UploadSummary(selection: UploadSelection, edit: () -> Unit, invert: () -> Unit) {
    val item = selection.single
    if (item != null && item.children.isEmpty()) {
        InfoRow(item.name, if (item.folder) stringResource(R.string.folder_kind) else item.sizeLabel(),
            if (item.folder) R.drawable.ic_folder else R.drawable.ic_file)
        return
    }
    InfoRow(item?.name ?: stringResource(R.string.upload_multiple),
        pluralStringResource(R.plurals.upload_count, selection.count, selection.count, selection.total),
        if (item?.folder == true) R.drawable.ic_folder else R.drawable.ic_file, edit)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
        TextButton(edit) { Text(stringResource(R.string.upload_edit)) }
        if (selection.count in 1 until selection.total) {
            TextButton(invert) {
                Text(stringResource(R.string.upload_others, selection.total - selection.count))
            }
        }
    }
    if (!selection.ready) {
        Text(stringResource(R.string.upload_none), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error)
    } else if (selection.count < selection.total) {
        Text(stringResource(R.string.upload_others_hint), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun UploadSelectionEditor(
    selection: UploadSelection,
    update: ((UploadSelection) -> UploadSelection) -> Unit,
    done: () -> Unit
) {
    Dialog(onDismissRequest = done, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.widthIn(max = Space.pageWidth).fillMaxSize().padding(Space.sm),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(Modifier.padding(horizontal = Space.md, vertical = Space.sm)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.upload_edit), Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge)
                    val all = selection.count == selection.total
                    TextButton({ update { it.all(!all) } }) {
                        Text(stringResource(if (all) R.string.upload_clear else R.string.upload_all))
                    }
                }
                LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(vertical = Space.xs)) {
                    item {
                        Text(stringResource(R.string.upload_edit_hint), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(Space.sm))
                    }
                    items(selection.rows, key = { it.item.uri }) { row ->
                        val checked = when {
                            selection.complete(row) -> ToggleableState.On
                            selection.included(row) -> ToggleableState.Indeterminate
                            else -> ToggleableState.Off
                        }
                        UploadChoice(row, checked) { update { it.toggle(row) } }
                    }
                }
                Button(onClick = done, modifier = Modifier.fillMaxWidth()) {
                    Text(pluralStringResource(R.plurals.upload_done, selection.count, selection.count, selection.total))
                }
            }
        }
    }
}

@Composable
private fun UploadChoice(row: UploadRow, checked: ToggleableState, toggle: () -> Unit) {
    val item = row.item
    Row(
        Modifier.fillMaxWidth().triStateToggleable(checked, role = Role.Checkbox, onClick = toggle)
            .heightIn(min = Space.minTarget)
            .padding(start = Space.sm * row.depth.coerceAtMost(3), top = Space.xs, bottom = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.sm)
    ) {
        TriStateCheckbox(checked, onClick = null)
        if (item.folder) {
            Icon(painterResource(R.drawable.ic_folder), contentDescription = null,
                tint = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f)) {
            Text(item.name, style = if (item.folder) MaterialTheme.typography.titleMedium
                else MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val detail = when {
                !item.folder -> item.sizeLabel()
                item.children.isEmpty() -> stringResource(R.string.upload_empty_folder)
                else -> stringResource(R.string.folder_kind)
            }
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
