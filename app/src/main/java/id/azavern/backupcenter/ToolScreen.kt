package id.azavern.backupcenter

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource

@Composable
fun ToolList(open: (Tool) -> Unit, backup: (Backup) -> Unit, settings: () -> Unit, restore: () -> Unit,
             connected: Boolean, add: () -> Unit) {
    PageList(verticalArrangement = Arrangement.spacedBy(Space.sm), contentPadding = PaddingValues(bottom = Space.md)) {
        item { SettingsEntry(settings) }
        if (!connected) {
            item {
                EmptyState(stringResource(R.string.connect), stringResource(R.string.connect_desc),
                    action = stringResource(R.string.add_account), onClick = add)
            }
            return@PageList
        }
        item {
            InfoRow(stringResource(R.string.restore_title), stringResource(R.string.restore_hint), R.drawable.ic_restore, restore)
        }
        items(Tool.entries, key = { it.name }) { tool ->
            InfoRow(stringResource(tool.title), stringResource(tool.subtitle), tool.icon) { open(tool) }
        }
        items(Backup.entries, key = { it.name }) { item ->
            InfoRow(stringResource(item.title), stringResource(item.hint), item.icon) { backup(item) }
        }
    }
}

@Composable
fun Field(label: Int, value: String, hint: Int? = null, edit: (String) -> Unit) {
    OutlinedTextField(value, edit, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(stringResource(label)) },
        supportingText = if (hint == null) null else { { Text(stringResource(hint)) } })
}

@Composable
fun ToolScreen(form: ToolForm, vm: AppModel) {
    val rename = form.type == Tool.RENAME
    val pickFile = rename && form.renameMode == RenameMode.ONE
    fun update(value: ToolForm) = vm.change { it.copy(tool = value) }
    var guidance by rememberSaveable(form.type) { mutableStateOf(false) }
    if (form.type == Tool.CLONE) SharedFolderDialog(form, vm)
    PageList(verticalArrangement = Arrangement.spacedBy(Space.sm), contentPadding = PaddingValues(bottom = Space.lg)) {
        if (rename) item {
            ToolOptions(R.string.naming_method, form.renameMode, RenameMode.ONE to R.string.tool_one,
                RenameMode.REPLACE to R.string.tool_many, RenameMode.PATTERN to R.string.naming_pattern) {
                update(form.withRenameMode(it))
            }
        }
        if (form.type == Tool.ANIME) item {
            ToolOptions(R.string.organize_by, form.grouping, Grouping.TYPE to R.string.organize_type,
                Grouping.EXTENSION to R.string.organize_extension, Grouping.ANIME to R.string.organize_anime,
                help = { guidance = true }) {
                update(form.copy(grouping = it))
            }
        }
        item {
            InfoRow(stringResource(R.string.tool_src), form.source?.name ?:
                stringResource(if (pickFile) R.string.tool_choose else R.string.choose_target),
                if (form.source?.folder == false) R.drawable.ic_file else R.drawable.ic_folder
            ) { vm.picker(if (pickFile) Pick.ITEM else Pick.SOURCE) }
        }
        if (rename) {
            if (!pickFile) {
                item {
                    ToolOptions(R.string.naming_scope, form.scope, RenameScope.FILES to R.string.naming_files,
                        RenameScope.FOLDERS to R.string.naming_folders, RenameScope.BOTH to R.string.naming_both) {
                        update(form.copy(scope = it))
                    }
                }
                item { ToolSwitch(R.string.naming_deep, form.recursive) { update(form.copy(recursive = it)) } }
            }
            if (form.renameMode == RenameMode.REPLACE) {
                item { Field(R.string.tool_find, form.find) { update(form.copy(find = it)) } }
                item { Field(R.string.tool_replacement, form.replacement, R.string.work_empty_replacement) { update(form.copy(replacement = it)) } }
            } else if (pickFile) item { Field(R.string.tool_input, form.name) { update(form.copy(name = it)) } }
        } else {
            item { TargetRow(form.target) { vm.picker(Pick.TARGET) } }
        }
        if (form.type == Tool.CLONE) item { SharedFolderFields(form, vm) }
        if (form.type == Tool.ANIME && form.grouping == Grouping.ANIME) {
            item { Field(R.string.tool_threshold, form.threshold) { update(form.copy(threshold = it)) } }
            item { Field(R.string.tool_movie, form.movie) { update(form.copy(movie = it)) } }
            item { Field(R.string.tool_films, form.group) { update(form.copy(group = it)) } }
            item { Field(R.string.tool_numbers, form.digits) { update(form.copy(digits = it)) } }
        }
        if (form.type == Tool.ANIME) item {
            ToolSwitch(R.string.organize_rename, form.renameOnMove) { update(form.copy(renameOnMove = it)) }
        }
        if ((rename && form.renameMode == RenameMode.PATTERN) || (form.type == Tool.ANIME && form.renameOnMove)) {
            item {
                PatternEditor(form.pattern, rename && form.scope == RenameScope.FOLDERS, allowMatchReplacement = rename) {
                    update(form.copy(pattern = it))
                }
            }
        }
        item {
            Button(vm::reviewTool, Modifier.fillMaxWidth(), enabled = form.ready) { Text(stringResource(R.string.preview)) }
        }
    }
    if (guidance) {
        val message = when (form.grouping) {
            Grouping.TYPE -> stringResource(R.string.organize_type_hint)
            Grouping.EXTENSION -> stringResource(R.string.organize_extension_hint)
            Grouping.ANIME -> stringResource(R.string.organize_anime_hint) + "\n\n" + stringResource(R.string.tool_threshold_hint)
        }
        WorkDetails(stringResource(R.string.tool_anime), message) { guidance = false }
    }
}

@Composable
fun ResultScreen(result: Outcome, back: () -> Unit) {
    val skips = remember(result) { result.plan.lines.filter(PreviewLine::skipped) }
    var expanded by rememberSaveable(result.plan.account, result.plan.title) { mutableStateOf(false) }
    var detail by remember(result) { mutableStateOf<PreviewLine?>(null) }
    var failure by rememberSaveable(result.plan.account, result.plan.title) { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        PageList(Modifier.weight(1f), contentPadding = PaddingValues(bottom = Space.sm)) {
            item {
                WorkSummary(
                    title = stringResource(when {
                        result.error != null -> R.string.work_result_partial
                        result.count == 0 -> R.string.review_empty
                        else -> R.string.job_done
                    }),
                    caption = result.plan.title,
                    icon = if (result.error == null) R.drawable.ic_check else R.drawable.ic_warning,
                    warning = result.error != null
                ) {
                    if (result.count > 0 || result.error != null) {
                        WorkBadge(pluralStringResource(R.plurals.work_result_changed, result.count, result.count))
                    }
                    if (result.error != null) TextButton({ failure = true }) {
                        Text(stringResource(R.string.work_result_error))
                    }
                }
                Spacer(Modifier.height(Space.sm))
            }
            if (skips.isNotEmpty()) {
                item {
                    InfoRow(stringResource(R.string.work_review_skipped, skips.size),
                        stringResource(if (expanded) R.string.work_hide_details else R.string.work_details),
                        R.drawable.ic_more) { expanded = !expanded }
                }
                if (expanded) items(skips) { line -> PlanRow(line) { detail = line } }
            }
        }
        Button(back, Modifier.fillMaxWidth().heightIn(min = Space.minTarget)) {
            Text(stringResource(R.string.tool_done))
        }
    }
    detail?.let { PlanLineDetails(it) { detail = null } }
    result.error?.takeIf { failure }?.let { error ->
        WorkDetails(stringResource(R.string.work_result_partial), serviceMessage(error, result.advice)) { failure = false }
    }
}
