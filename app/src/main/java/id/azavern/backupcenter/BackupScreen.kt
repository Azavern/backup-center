package id.azavern.backupcenter

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
    var help by rememberSaveable(form.type) { mutableStateOf(false) }
    PageList(verticalArrangement = Arrangement.spacedBy(Space.sm), contentPadding = PaddingValues(bottom = Space.lg)) {
        if (form.type == Backup.QUARTERLY) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.archive_period), Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium)
                    IconButton({ help = true }) {
                        Icon(painterResource(R.drawable.ic_profile_info), stringResource(R.string.work_backup_help))
                    }
                }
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
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.config_pairs), Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium)
                    IconButton({ help = true }) {
                        Icon(painterResource(R.drawable.ic_profile_info), stringResource(R.string.work_backup_help))
                    }
                }
            }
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
    if (help) WorkDetails(stringResource(form.type.title), stringResource(form.type.hint)) { help = false }
}

@Composable
internal fun ArchiveNotice(plan: ArchivePlan, allowLarge: (Boolean) -> Unit) {
    var details by rememberSaveable(plan.account, plan.title) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    WorkSummary(archiveSizeLabel(plan.size.zip), stringResource(R.string.work_archive_title), R.drawable.ic_archive,
        warning = plan.issue != null) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.lg),
            verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            WorkMetric(stringResource(R.string.work_archive_device), archiveSizeLabel(plan.space.device))
            WorkMetric(stringResource(R.string.work_archive_drive),
                plan.space.drive?.let(::archiveSizeLabel) ?: stringResource(R.string.work_unknown))
        }
        when {
            plan.issue != null -> Text(stringResource(plan.issue), style = MaterialTheme.typography.titleSmall,
                color = colors.error)
            plan.requiresOverride -> {
                Text(stringResource(R.string.archive_large_warning), style = MaterialTheme.typography.bodyMedium,
                    color = colors.error)
                Row(Modifier.fillMaxWidth().toggleable(plan.allowLarge, role = Role.Checkbox,
                    onValueChange = allowLarge).heightIn(min = Space.minTarget),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                    Checkbox(plan.allowLarge, onCheckedChange = null)
                    Text(stringResource(R.string.archive_allow_large), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        TextButton({ details = true }) { Text(stringResource(R.string.work_details)) }
    }
    if (details) {
        val facts = buildList {
            add(stringResource(R.string.archive_total, plan.size.zip, archiveSizeLabel(plan.size.contents)))
            add(stringResource(R.string.archive_limits))
            if (plan.space.drive == null) add(stringResource(R.string.archive_drive_unknown))
        }
        WorkDetails(stringResource(R.string.work_archive_title), facts.joinToString("\n\n")) { details = false }
    }
}
