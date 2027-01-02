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
import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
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
    PageList(verticalArrangement = Arrangement.spacedBy(Space.md), contentPadding = PaddingValues(bottom = Space.lg)) {
        val running = s.progress?.job?.status == "running"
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
                Text(stringResource(R.string.upload_local), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(Space.xs))
                if (s.selection == null) {
                    Text(stringResource(R.string.upload_choose), style = MaterialTheme.typography.bodyMedium)
                } else {
                    UploadSummary(s.selection, { editing = true }, vm::invertUpload)
                }
                UploadPicker(vm::launchPicker, vm::local)
            }
            item { TargetRow(s.destination) { vm.picker(Pick.UPLOAD) } }
            item {
                ParallelChoice(true, s.selection?.smallFiles ?: 0, s.parallel, s.uploadRate,
                    { parallelDetails = true }, { enabled -> vm.change { it.copy(parallel = enabled) } },
                    vm::setUploadRate)
            }
            item {
                Button(vm::reviewUpload, Modifier.fillMaxWidth(), enabled = s.selection?.ready == true && s.destination != null) {
                    Text(stringResource(R.string.preview))
                }
            }
        }
        item { LatestJob(s.history, s.progress, vm::jobs) }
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

@Composable
fun Review(plan: Plan, approve: () -> Unit, selectRename: (String?) -> Unit,
           allowLargeArchive: (Boolean) -> Unit, controls: @Composable () -> Unit) {
    val context = LocalContext.current
    val notificationRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { approve() }
    val ask = plan is TransferPlan && Build.VERSION.SDK_INT >= 33 &&
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    Column {
        PageList(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            item { Text(stringResource(R.string.review_heading, plan.title), style = MaterialTheme.typography.titleMedium) }
            if (plan is RestorePlan) item { RestoreSummary(plan) }
            if (plan is DrivePlan) item { controls() }
            if (plan is ArchivePlan) item { ArchiveNotice(plan, allowLargeArchive) }
            if (plan is UploadPlan) item {
                Text(if (plan.rate > 1) stringResource(R.string.parallel_enabled, plan.rate)
                     else stringResource(R.string.normal_review),
                    style = MaterialTheme.typography.bodyMedium)
            }
            if (ask) item { Text(stringResource(R.string.post_explain), style = MaterialTheme.typography.bodySmall) }
            if (plan is SyncPlan && plan.candidates.isNotEmpty()) {
                item {
                    Text(stringResource(R.string.sync_candidates_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.sync_candidates_hint), style = MaterialTheme.typography.bodySmall)
                    Candidate(stringResource(R.string.sync_keep_names), plan.selected == null) { selectRename(null) }
                }
                items(plan.candidates, key = { it.id }) { choice ->
                    Candidate(stringResource(R.string.pair_route, choice.from, choice.to), plan.selected == choice.id) {
                        selectRename(choice.id)
                    }
                }
            }
            if (!plan.actionable && plan !is ArchivePlan) item { Text(stringResource(R.string.review_empty)) }
            items(plan.lines.size, key = { it }) { i ->
                val line = plan.lines[i]
                val message = stringResource(line.label) + if (line.note.isEmpty()) "" else " · " + line.note
                val candidate = line.duplicate?.let { stringResource(R.string.duplicates_candidate, it) }
                DetailRow(line.title, listOfNotNull(message, candidate).joinToString("\n"),
                    if (candidate != null) R.drawable.ic_warning
                    else if (line.skipped) R.drawable.ic_more else R.drawable.ic_check)
            }
        }
        Button({
            if (Build.VERSION.SDK_INT >= 33 && ask) notificationRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
            else approve()
        }, Modifier.fillMaxWidth(), enabled = plan.actionable) {
            Text(stringResource(when {
                plan is ConfigPlan && plan.edit == Edit.REMOVE -> R.string.config_remove
                plan is RestorePlan && plan.finishing -> R.string.restore_finish
                else -> R.string.apply
            }))
        }
    }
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
private fun JobEntry.summary(statusOverride: Int? = null): String {
    val timeText = remember(time) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.forLanguageTag("id-ID")).format(Date(time))
    }
    return stringResource(statusOverride ?: statusText) + " · " + timeText + (error?.let { "\n$it" } ?: "")
}

@Composable
fun LatestJob(history: History, progress: Progress?, open: () -> Unit) {
    val job = progress?.job ?: history.entries.firstOrNull()
    InfoRow(stringResource(R.string.job_history), if (job == null) stringResource(R.string.job_empty)
        else stringResource(job.label) + " · " + job.summary(progress?.statusOverride), R.drawable.ic_history, open)
}

@Composable
private fun retentionLabel(policy: Retention) = if (policy == Retention.OFF)
    stringResource(R.string.history_off) else pluralStringResource(R.plurals.history_after, policy.days, policy.days)

@Composable
fun Jobs(s: UiState, setRetention: (Retention) -> Unit, clear: () -> Unit, open: () -> Unit) {
    val account = s.registry.active ?: return
    var choosing by rememberSaveable(account) { mutableStateOf(false) }
    var clearing by rememberSaveable(account) { mutableStateOf(false) }
    val running = s.progress?.takeIf { it.job.status == "running" }
    val list = s.history.entries.filterNot { it.status == "running" }
    PageList(verticalArrangement = Arrangement.spacedBy(Space.xs), contentPadding = PaddingValues(bottom = Space.md)) {
        item {
            if (running == null) {
                InfoRow(stringResource(R.string.history_auto), retentionLabel(s.history.retention),
                    R.drawable.ic_history) { choosing = true }
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(pluralStringResource(R.plurals.history_limit, History.LIMIT, History.LIMIT), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton({ clearing = true }, enabled = list.isNotEmpty(),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                        Text(stringResource(R.string.history_now))
                    }
                }
            } else {
                InfoRow(stringResource(running.job.label), stringResource(running.statusOverride ?: R.string.job_running),
                    R.drawable.ic_upload, open)
                Text(stringResource(R.string.history_locked), style = MaterialTheme.typography.bodySmall)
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
            InfoRow(stringResource(job.label), job.summary(), icon)
        }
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
                    Text(stringResource(R.string.history_policy_hint))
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
    var enabled by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        enabled = context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true
        onPauseOrDispose { }
    }
    Panel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Space.md), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            Text(stringResource(p.job.label), style = MaterialTheme.typography.titleLarge)
            Text(p.job.summary(p.statusOverride))
            if (p.job.status == "running") {
                if (p.file.isNotEmpty()) Gauge(p.file, p.sent, p.size, p.paused)
                if (p.total > 0 && p.totalSent >= p.total && !p.waiting && !p.paused) {
                    Text(stringResource(R.string.job_finishing), style = MaterialTheme.typography.titleMedium)
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(stringResource(R.string.job_finish_hint), style = MaterialTheme.typography.bodySmall)
                } else Gauge(stringResource(R.string.job_total), p.totalSent, p.total, p.paused)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                    Button({ setPaused(!p.paused) }, Modifier.heightIn(min = Space.minTarget)) {
                        Icon(painterResource(if (p.paused) R.drawable.ic_resume else R.drawable.ic_pause), null)
                        Spacer(Modifier.width(Space.xs))
                        Text(stringResource(p.pauseAction))
                    }
                    OutlinedButton(cancel, Modifier.heightIn(min = Space.minTarget)) {
                        Text(stringResource(R.string.job_cancel))
                    }
                }
                if (!enabled) {
                    Text(stringResource(R.string.post_denied), style = MaterialTheme.typography.bodySmall)
                    TextButton({
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        try {
                            context.startActivity(intent)
                        } catch (_: android.content.ActivityNotFoundException) {
                            context.startActivity(Intent(Settings.ACTION_SETTINGS))
                        }
                    }) { Text(stringResource(R.string.post_settings)) }
                }
            } else TextButton(dismiss) { Text(stringResource(R.string.close)) }
        }
    }
}

@Composable
private fun Gauge(label: String, sent: Long, size: Long, paused: Boolean) {
    Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (size > 0) {
        LinearProgressIndicator(progress = { (sent.toFloat() / size).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        Text(stringResource(R.string.job_bytes, formatBytes(sent), formatBytes(size)), style = MaterialTheme.typography.bodySmall)
    } else if (paused) LinearProgressIndicator(progress = { 0f }, modifier = Modifier.fillMaxWidth())
    else LinearProgressIndicator(Modifier.fillMaxWidth())
}
