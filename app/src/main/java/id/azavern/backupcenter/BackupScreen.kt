package id.azavern.backupcenter

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role

@Composable
fun Candidate(text: String, selected: Boolean, select: () -> Unit) {
    Row(Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = select)
        .heightIn(min = Space.minTarget), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
        RadioButton(selected, onClick = null)
        Text(text)
    }
}

@Composable
private fun Scopes(scope: String, all: Boolean, update: (String) -> Unit) {
    val options = buildList {
        add("main" to R.string.scope_main)
        add("other" to R.string.scope_other)
        if (all) add("all" to R.string.scope_all)
    }
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (key, label) ->
            SegmentedButton(scope == key, { update(key) }, modifier = Modifier.heightIn(min = Space.minTarget),
                shape = SegmentedButtonDefaults.itemShape(index, options.size)) { Text(stringResource(label)) }
        }
    }
}

@Composable
fun BackupScreen(form: BackupForm, vm: AppModel) {
    val sync = form.type == Backup.SYNC
    val config = form.type == Backup.CONFIG
    val list = config && !form.editing
    LazyColumn(verticalArrangement = Arrangement.spacedBy(Space.sm), contentPadding = PaddingValues(bottom = Space.lg)) {
        item { Text(stringResource(form.type.hint), style = MaterialTheme.typography.bodyMedium) }
        if (form.type == Backup.QUARTERLY) {
            item {
                Text(stringResource(R.string.archive_period), style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                    ArchivePeriod.entries.forEach { period ->
                        FilterChip(selected = form.period == period, onClick = { vm.editBackup(form.copy(period = period)) },
                            label = { Text(stringResource(period.label)) })
                    }
                }
            }
        }
        if (list) {
            item { TargetRow(form.settings.quarterly, R.string.config_archive) { vm.picker(Pick.ARCHIVE) } }
            item {
                Button({ vm.editBackup(form.copy(editing = true, target = null)) }, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.config_new))
                }
            }
        }
        if (form.editing) item {
            Field(R.string.config_key, form.key) { vm.editBackup(form.copy(key = it)) }
        }
        if (sync || form.editing) item {
            Scopes(form.scope, sync) { vm.editBackup(form.copy(scope = it)) }
        }
        if (list || sync) {
            item { Text(stringResource(R.string.config_pairs), style = MaterialTheme.typography.titleMedium) }
            val rows = form.settings.entries.filter { list || form.scope == "all" || form.scope == it.scope }
            if (rows.isEmpty()) item {
                Text(stringResource(R.string.config_empty))
                if (sync) OutlinedButton({ vm.openBackup(Backup.CONFIG) }) { Text(stringResource(R.string.config_title)) }
            }
            items(rows, key = { it.key }) { row ->
                Column {
                    val group = stringResource(if (row.scope == "main") R.string.scope_main else R.string.scope_other)
                    InfoRow(row.key + " · " + group, stringResource(R.string.pair_route, row.local.name, row.target.name),
                        R.drawable.ic_sync)
                    if (list) FlowRow {
                        TextButton({ vm.reviewConfig(Edit.MOVE, row) }) {
                            Text(stringResource(if (row.scope == "main") R.string.config_move_other else R.string.config_move_main))
                        }
                        TextButton({ vm.reviewConfig(Edit.REMOVE, row) }) {
                            Text(stringResource(R.string.config_remove), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        } else {
            item {
                Text(stringResource(R.string.upload_local), style = MaterialTheme.typography.titleMedium)
                form.local?.let { InfoRow(it.name, stringResource(R.string.folder_kind), R.drawable.ic_folder) }
                LocalFolderPicker(vm::launchPicker, vm::backupRoot)
            }
            item { TargetRow(form.target) { vm.picker(Pick.BACKUP) } }
        }
        if (!list) item {
            Button(vm::reviewBackup, Modifier.fillMaxWidth(), enabled = form.ready) { Text(stringResource(R.string.preview)) }
        }
    }
}

@Composable
internal fun ArchiveNotice(plan: ArchivePlan, allowLarge: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Panel(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(Space.md), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            Text(stringResource(R.string.archive_estimate, archiveSizeLabel(plan.size.zip)),
                style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.archive_total, plan.size.zip, archiveSizeLabel(plan.size.contents)),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            HorizontalDivider(color = colors.outlineVariant)
            Text(stringResource(R.string.archive_device_free, archiveSizeLabel(plan.space.device)),
                style = MaterialTheme.typography.bodyMedium)
            Text(plan.space.drive?.let { stringResource(R.string.archive_drive_free, archiveSizeLabel(it)) }
                ?: stringResource(R.string.archive_drive_unknown), style = MaterialTheme.typography.bodyMedium)
            when {
                plan.issue != null -> Text(stringResource(plan.issue), style = MaterialTheme.typography.titleSmall,
                    color = colors.error)
                plan.requiresOverride -> {
                    Text(stringResource(R.string.archive_large_warning), style = MaterialTheme.typography.titleSmall,
                        color = colors.error)
                    Row(Modifier.fillMaxWidth().toggleable(plan.allowLarge, role = Role.Checkbox,
                        onValueChange = allowLarge).heightIn(min = Space.minTarget),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                        Checkbox(plan.allowLarge, onCheckedChange = null)
                        Text(stringResource(R.string.archive_allow_large), style = MaterialTheme.typography.labelLarge)
                    }
                }
                else -> Text(stringResource(R.string.archive_limits), style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant)
            }
        }
    }
}
