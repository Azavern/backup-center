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

@Composable
fun ToolList(open: (Tool) -> Unit, backup: (Backup) -> Unit, settings: () -> Unit,
             connected: Boolean, add: () -> Unit) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(Space.sm), contentPadding = PaddingValues(bottom = Space.md)) {
        item { SettingsEntry(settings) }
        if (!connected) {
            item {
                EmptyState(stringResource(R.string.connect), stringResource(R.string.connect_desc),
                    action = stringResource(R.string.add_account), onClick = add)
            }
            return@LazyColumn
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
fun Field(label: Int, value: String, edit: (String) -> Unit) {
    OutlinedTextField(value, edit, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(stringResource(label)) })
}

@Composable
fun ToolScreen(form: ToolForm, vm: AppModel) {
    val rename = form.type == Tool.RENAME
    val pickFile = rename && !form.recursive
    fun update(value: ToolForm) = vm.change { it.copy(tool = value) }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(Space.sm), contentPadding = PaddingValues(bottom = Space.lg)) {
        item { Text(stringResource(form.type.subtitle), style = MaterialTheme.typography.bodyMedium) }
        if (rename) item {
            val options = listOf(R.string.tool_one, R.string.tool_many)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                options.forEachIndexed { i, title ->
                    SegmentedButton(form.recursive == (i == 1), {
                        if (form.recursive != (i == 1)) update(ToolForm(Tool.RENAME, recursive = i == 1))
                    }, shape = SegmentedButtonDefaults.itemShape(i, options.size)) { Text(stringResource(title)) }
                }
            }
        }
        item {
            InfoRow(stringResource(R.string.tool_src), form.source?.name ?:
                stringResource(if (pickFile) R.string.tool_choose else R.string.choose_target),
                if (form.source?.folder == false) R.drawable.ic_file else R.drawable.ic_folder
            ) { vm.picker(if (pickFile) Pick.ITEM else Pick.SOURCE) }
        }
        if (rename) {
            if (form.recursive) {
                item { Field(R.string.tool_find, form.find) { update(form.copy(find = it)) } }
                item { Field(R.string.tool_replacement, form.replacement) { update(form.copy(replacement = it)) } }
            } else item { Field(R.string.tool_input, form.name) { update(form.copy(name = it)) } }
        } else {
            item { TargetRow(form.target) { vm.picker(Pick.TARGET) } }
        }
        if (form.type == Tool.ANIME) {
            item { Field(R.string.tool_threshold, form.threshold) { update(form.copy(threshold = it)) } }
            item { Text(stringResource(R.string.tool_threshold_hint), style = MaterialTheme.typography.bodySmall) }
            item { Field(R.string.tool_movie, form.movie) { update(form.copy(movie = it)) } }
            item { Field(R.string.tool_films, form.group) { update(form.copy(group = it)) } }
            item { Field(R.string.tool_numbers, form.digits) { update(form.copy(digits = it)) } }
        }
        item {
            Button(vm::reviewTool, Modifier.fillMaxWidth(), enabled = form.ready) { Text(stringResource(R.string.preview)) }
        }
    }
}

@Composable
fun ResultScreen(result: Outcome, back: () -> Unit) {
    val skips = remember(result) { result.plan.lines.filter { it.skipped } }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        item { Text(result.plan.title, style = MaterialTheme.typography.titleMedium) }
        item { Text(stringResource(R.string.tool_outcome, result.count), style = MaterialTheme.typography.headlineSmall) }
        result.error?.let { error ->
            item { Text(stringResource(R.string.tool_stopped, serviceMessage(error, result.advice)), color = MaterialTheme.colorScheme.error) }
        }
        item { Button(back, Modifier.fillMaxWidth()) { Text(stringResource(R.string.tool_done)) } }
        if (skips.isNotEmpty()) {
            item { Text(stringResource(R.string.tool_skips, skips.size)) }
            items(skips) { line ->
                DetailRow(line.title, stringResource(line.label) + " " + line.note, R.drawable.ic_more)
            }
        }
    }
}
