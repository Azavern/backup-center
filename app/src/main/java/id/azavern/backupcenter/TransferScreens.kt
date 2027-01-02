package id.azavern.backupcenter

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import android.app.NotificationManager
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChooseRemote(s: UiState, vm: AppModel) {
    val b = s.choosing
    val canSelect = !b.requiresResourceKey
    Column {
        Box(Modifier.weight(1f)) {
            BrowserScreen(b, vm::choosePath, { q -> vm.change { it.copy(choosing = it.choosing.copy(query = q)) } },
                if (canSelect && (s.picker == Pick.ITEM || s.picker == Pick.RESTORE && s.restore?.mode == RestoreMode.MANUAL)) vm::choose else null,
                refresh = vm::refreshPicker, refreshing = s.refreshing)
        }
        if (!canSelect) Text(stringResource(R.string.shortcut_read_only))
        Button({ b.folder?.let(vm::choose) }, Modifier.fillMaxWidth(), enabled = canSelect && !b.loading && b.error == null && b.folder != null &&
            !s.needsSubfolder) {
            Text(stringResource(when {
                s.picker == Pick.RESTORE && !s.needsSubfolder -> R.string.restore_folder
                !s.needsSubfolder -> R.string.use_here
                s.picker == Pick.ITEM || s.picker == Pick.RESTORE && s.restore?.mode == RestoreMode.MANUAL -> R.string.tool_choose_item
                else -> R.string.rename_enter_folder
            }))
        }
    }
}

@Composable
fun LocalFolderPicker(launchPicker: (() -> Unit) -> Unit, pick: (String, Boolean) -> Unit) {
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { pick(it.toString(), true) }
    }
    OutlinedButton({ launchPicker { folder.launch(null) } }) { Text(stringResource(R.string.pick_folder)) }
}

@Composable
private fun UploadPicker(launchPicker: (() -> Unit) -> Unit, pick: (List<String>, Boolean) -> Unit) {
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) pick(uris.map { it.toString() }, false)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
        OutlinedButton({ launchPicker { files.launch(arrayOf("*/*")) } }) {
            Text(stringResource(R.string.pick_file))
        }
        LocalFolderPicker(launchPicker) { uri, tree -> pick(listOf(uri), tree) }
    }
}

@Composable
fun TargetRow(target: Remote?, label: Int = R.string.upload_target, action: () -> Unit) {
    InfoRow(stringResource(label), target?.name ?: stringResource(R.string.choose_target),
        R.drawable.ic_drive, action)
}

@Composable
internal fun UploadScreen(s: UploadPageState, vm: AppModel) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var parallelDetails by rememberSaveable { mutableStateOf(false) }
    var pickHelp by rememberSaveable { mutableStateOf(false) }
    val running = s.progress?.job?.status == "running"
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        PageList(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.sm),
            contentPadding = PaddingValues(bottom = Space.sm)) {
            s.progress?.let { p ->
                item { ProgressCard(p, vm::setPaused, { vm.change { it.copy(askCancel = true) } }, vm::dismissProgress) }
            }
            if (!running) {
                if (s.pending.isNotEmpty()) {
                    item { Text(stringResource(R.string.pending_heading), style = MaterialTheme.typography.titleMedium) }
                    items(s.pending, key = { it.id }) { row ->
                        PendingRow(row, { vm.recover(row) }, { vm.change { it.copy(discardRequest = row) } })
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.upload_local), Modifier.weight(1f),
                                style = MaterialTheme.typography.titleMedium)
                            IconButton({ pickHelp = true }) {
                                Icon(painterResource(R.drawable.ic_profile_info), stringResource(R.string.work_choose_source))
                            }
                            IconButton({ vm.openDuplicateSettings(DuplicateFeature.UPLOAD) }) {
                                Icon(painterResource(R.drawable.ic_copy), stringResource(R.string.duplicates_title))
                            }
                        }
                        s.selection?.let { UploadSummary(it, { editing = true }, vm::invertUpload) }
                        UploadPicker(vm::launchPicker, vm::local)
                    }
                }
                item { TargetRow(s.destination) { vm.picker(Pick.UPLOAD) } }
                if (s.selection != null) item {
                    ParallelChoice(true, s.selection.smallFiles, s.parallel, s.uploadRate,
                        { parallelDetails = true }, { enabled -> vm.change { it.copy(parallel = enabled) } },
                        vm::setUploadRate)
                }
            }
            item {
                InfoRow(stringResource(R.string.job_history), stringResource(R.string.work_history_count, s.history.entries.size),
                    R.drawable.ic_history, vm::jobs)
            }
        }
        if (!running) Button(vm::reviewUpload,
            Modifier.fillMaxWidth().heightIn(min = Space.minTarget),
            enabled = s.selection?.ready == true && s.destination != null) {
            Text(stringResource(R.string.preview))
        }
    }
    if (pickHelp) WorkDetails(stringResource(R.string.work_choose_source), stringResource(R.string.upload_choose)) {
        pickHelp = false
    }
    if (parallelDetails) ParallelDetails { parallelDetails = false }
    if (editing && s.selection != null) {
        UploadSelectionEditor(s.selection, vm::selectUpload) { editing = false }
    }
    s.discardRequest?.let { DiscardWarning(it, vm::back, vm::discardPending) }
    if (s.askCancel) Confirm(stringResource(R.string.job_cancel_title),
        stringResource(when (s.progress?.job?.kind) {
            "restore" -> R.string.restore_cancel
            "upload" -> R.string.pending_cancel
            else -> R.string.job_cancel_body
        }),
        R.string.job_cancel, vm::back, vm::cancel)
}

private val JobEntry.label get() = when (kind) {
    "restore" -> R.string.restore_job
    "quarterly" -> R.string.job_archive
    "sync" -> R.string.job_sync
    else -> R.string.job_upload
}

private val JobEntry.statusText get() = when (status) {
    "success" -> R.string.job_done
    "running" -> R.string.job_running
    "cancelled" -> R.string.job_cancelled
    else -> R.string.job_failed
}

@Composable
private fun JobEntry.timeLabel(): String = remember(time) {
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.forLanguageTag("id-ID")).format(Date(time))
}

@Composable
fun LatestJob(history: History, progress: Progress?, open: () -> Unit) {
    val job = progress?.job ?: history.entries.firstOrNull()
    val summary = if (job == null) stringResource(R.string.job_empty)
        else stringResource(R.string.work_status_note, stringResource(job.label),
            stringResource(progress?.statusOverride ?: job.statusText))
    InfoRow(stringResource(R.string.job_history), summary, R.drawable.ic_history, open)
}

@Composable
private fun retentionLabel(policy: Retention) = if (policy == Retention.OFF)
    stringResource(R.string.history_off) else pluralStringResource(R.plurals.history_after, policy.days, policy.days)

@Composable
fun Jobs(s: UiState, setRetention: (Retention) -> Unit, clear: () -> Unit, open: () -> Unit) {
    val account = s.registry.active ?: return
    var choosing by rememberSaveable(account) { mutableStateOf(false) }
    var clearing by rememberSaveable(account) { mutableStateOf(false) }
    var detail by remember(account) { mutableStateOf<JobEntry?>(null) }
    val running = s.progress?.takeIf { it.job.status == "running" }
    val list = s.history.entries.filterNot { it.status == "running" }
    PageList(verticalArrangement = Arrangement.spacedBy(Space.xs), contentPadding = PaddingValues(bottom = Space.md)) {
        item {
            if (running == null) {
                InfoRow(stringResource(R.string.history_auto), retentionLabel(s.history.retention),
                    R.drawable.ic_history) { choosing = true }
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.work_history_count, list.size), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton({ clearing = true }, enabled = list.isNotEmpty(),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                        Text(stringResource(R.string.history_now))
                    }
                }
            } else {
                InfoRow(stringResource(running.job.label), stringResource(running.statusOverride ?: R.string.job_running),
                    R.drawable.ic_upload, open)
            }
        }
        if (list.isEmpty() && running == null) item {
            EmptyState(stringResource(R.string.job_empty), stringResource(R.string.job_empty_body), R.drawable.ic_history)
        }
        items(list) { job ->
            val icon = when (job.status) {
                "failed" -> R.drawable.ic_warning
                "success" -> R.drawable.ic_check
                else -> R.drawable.ic_history
            }
            val status = stringResource(job.statusText)
            WorkRow(stringResource(job.label), stringResource(R.string.work_status_note, status, job.timeLabel()),
                icon, warning = job.status == "failed") { detail = job }
        }
    }
    detail?.let { job ->
        val facts = listOfNotNull(stringResource(job.statusText), job.timeLabel(), job.error)
        WorkDetails(stringResource(job.label), facts.joinToString("\n\n")) { detail = null }
    }
    if (running == null && clearing) {
        Confirm(stringResource(R.string.history_clear_title, s.registry.display(account)), stringResource(R.string.history_clear_body),
            R.string.remove, { clearing = false }) { clearing = false; clear() }
    }
    if (running == null && choosing) {
        var selected by rememberSaveable { mutableStateOf(s.history.retention) }
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text(stringResource(R.string.history_auto)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.history_policy_hint), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(Space.xs))
                    Retention.entries.forEach { option ->
                        Candidate(retentionLabel(option), selected == option) { selected = option }
                    }
                }
            },
            confirmButton = {
                TextButton({ choosing = false; setRetention(selected) }, enabled = selected != s.history.retention) {
                    Text(stringResource(R.string.history_save))
                }
            },
            dismissButton = { TextButton({ choosing = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
private fun ProgressCard(p: Progress, setPaused: (Boolean) -> Unit, cancel: () -> Unit, dismiss: () -> Unit) {
    val context = LocalContext.current
    var notify by remember { mutableStateOf(true) }
    var details by rememberSaveable(p.account, p.job.time) { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        notify = context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true
        onPauseOrDispose { }
    }
    val running = p.job.status == "running"
    val finishing = running && p.total > 0 && p.totalSent >= p.total && !p.waiting && !p.paused
    val status = stringResource(if (finishing) R.string.job_finishing else p.statusOverride ?: p.job.statusText)
    val icon = when {
        running && p.paused -> R.drawable.ic_pause
        running && p.job.kind == "restore" -> R.drawable.ic_restore
        running -> R.drawable.ic_upload
        p.job.status == "success" -> R.drawable.ic_check
        p.job.status == "failed" -> R.drawable.ic_warning
        else -> R.drawable.ic_history
    }

    WorkSummary(stringResource(p.job.label), status, icon, warning = p.job.status == "failed") {
        if (running) {
            val max = if (p.total > 0) p.total else p.size
            val sent = if (p.total > 0) p.totalSent else p.sent
            Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                if (finishing || max <= 0 && !p.paused && !p.waiting) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(progress = {
                        if (max <= 0) 0f else (sent.toFloat() / max).coerceIn(0f, 1f)
                    }, modifier = Modifier.fillMaxWidth())
                }
                if (max > 0) Text(stringResource(R.string.job_bytes, formatBytes(sent), formatBytes(max)),
                    style = MaterialTheme.typography.labelLarge)
                if (p.file.isNotBlank() && !finishing) {
                    Text(p.file, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs),
                verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                Button({ setPaused(!p.paused) }, Modifier.heightIn(min = Space.minTarget)) {
                    Icon(painterResource(if (p.paused) R.drawable.ic_resume else R.drawable.ic_pause), null)
                    Spacer(Modifier.width(Space.xs))
                    Text(stringResource(p.pauseAction))
                }
                OutlinedButton(cancel, Modifier.heightIn(min = Space.minTarget)) { Text(stringResource(R.string.cancel)) }
                IconButton({ details = true }) {
                    Icon(painterResource(R.drawable.ic_profile_info), stringResource(R.string.work_transfer_details))
                }
            }
            if (!notify) TextButton({ context.openNotificationSettings() }) { Text(stringResource(R.string.post_settings)) }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                OutlinedButton(dismiss) { Text(stringResource(R.string.close)) }
                TextButton({ details = true }) {
                    Text(stringResource(if (p.job.error != null) R.string.work_result_error else R.string.work_details))
                }
            }
        }
    }
    if (details) {
        val facts = buildList {
            add(status)
            add(p.job.timeLabel())
            if (p.file.isNotBlank()) {
                add(p.file)
                if (p.size > 0) add(stringResource(R.string.job_bytes, formatBytes(p.sent), formatBytes(p.size)))
            }
            if (finishing) add(stringResource(R.string.job_finish_hint))
            if (running && !notify) add(stringResource(R.string.post_denied))
            p.job.error?.let(::add)
        }
        WorkDetails(stringResource(R.string.work_transfer_details), facts.joinToString("\n\n")) { details = false }
    }
}

private fun android.content.Context.openNotificationSettings() {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    try {
        startActivity(intent)
    } catch (_: android.content.ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}
