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
    Column {
        Box(Modifier.weight(1f)) {
            BrowserScreen(b, vm::choosePath, { q -> vm.change { it.copy(choosing = it.choosing.copy(query = q)) } },
                if (s.picker == Pick.ITEM) vm::choose else null)
        }
        Button({ b.folder?.let(vm::choose) }, Modifier.fillMaxWidth(), enabled = !b.loading && b.error == null && b.folder != null &&
            (s.picker != Pick.ITEM || b.nested)) {
            Text(stringResource(R.string.use_here))
        }
    }
}

@Composable
fun LocalPicker(folderOnly: Boolean, pick: (String, Boolean) -> Unit) {
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { pick(it.toString(), false) }
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { pick(it.toString(), true) }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
        if (!folderOnly) OutlinedButton({ file.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.pick_file)) }
        OutlinedButton({ folder.launch(null) }) { Text(stringResource(R.string.pick_folder)) }
    }
}

@Composable
fun TargetRow(target: Remote?, label: Int = R.string.upload_target, action: () -> Unit) {
    InfoRow(stringResource(label), target?.name ?: stringResource(R.string.choose_target),
        R.drawable.ic_drive, action)
}

@Composable
fun UploadScreen(s: UiState, vm: AppModel) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(Space.md), contentPadding = PaddingValues(bottom = Space.lg)) {
        val running = s.progress?.job?.status == "running"
        s.progress?.let { p ->
            item { ProgressCard(p, { vm.change { it.copy(askCancel = true) } }, vm::dismissProgress) }
        }
        if (!running) {
            item {
                Text(stringResource(R.string.upload_local), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(Space.xs))
                if (s.source == null) {
                    Text(stringResource(R.string.upload_choose), style = MaterialTheme.typography.bodyMedium)
                } else {
                    InfoRow(s.source.name, if (s.source.folder) stringResource(R.string.folder_kind) else formatBytes(s.source.size),
                        if (s.source.folder) R.drawable.ic_folder else R.drawable.ic_file)
                }
                LocalPicker(false, vm::local)
            }
            item { TargetRow(s.destination) { vm.picker(Pick.UPLOAD) } }
            item {
                Button(vm::reviewUpload, Modifier.fillMaxWidth(), enabled = s.source != null && s.destination != null) {
                    Text(stringResource(R.string.preview))
                }
            }
        }
        item { LatestJob(s, vm::jobs) }
    }
    if (s.askCancel) Confirm(stringResource(R.string.job_cancel_title), stringResource(R.string.job_cancel_body),
        R.string.job_cancel, vm::back, vm::cancel)
}

@Composable
fun Review(plan: Plan, approve: () -> Unit, selectRename: (String?) -> Unit) {
    val context = LocalContext.current
    val notificationRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { approve() }
    val ask = plan is TransferPlan && Build.VERSION.SDK_INT >= 33 &&
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    Column {
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            item { Text(stringResource(R.string.review_heading, plan.title), style = MaterialTheme.typography.titleMedium) }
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
            if (!plan.actionable) item { Text(stringResource(R.string.review_empty)) }
            items(plan.lines.size, key = { it }) { i ->
                val line = plan.lines[i]
                val message = stringResource(line.label) + if (line.note.isEmpty()) "" else " · " + line.note
                DetailRow(line.title, message, if (line.skipped) R.drawable.ic_more else R.drawable.ic_check)
            }
        }
        Button({
            if (Build.VERSION.SDK_INT >= 33 && ask) notificationRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
            else approve()
        }, Modifier.fillMaxWidth(), enabled = plan.actionable) {
            Text(stringResource(if (plan is ConfigPlan && plan.edit == Edit.REMOVE)
                R.string.config_remove else R.string.apply))
        }
    }
}

private val JobEntry.label get() = when (kind) {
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
private fun JobEntry.summary(): String {
    val timeText = remember(time) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.forLanguageTag("id-ID")).format(Date(time))
    }
    return stringResource(statusText) + " · " + timeText + (error?.let { "\n$it" } ?: "")
}

@Composable
fun LatestJob(s: UiState, open: () -> Unit) {
    val job = s.progress?.job ?: s.history.firstOrNull()
    InfoRow(stringResource(R.string.job_history), if (job == null) stringResource(R.string.job_empty)
        else stringResource(job.label) + " · " + job.summary(), R.drawable.ic_history, open)
}

@Composable
fun Jobs(s: UiState, open: () -> Unit) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        if (s.progress?.job?.status == "running") item {
            InfoRow(stringResource(s.progress.job.label), stringResource(R.string.job_running), R.drawable.ic_upload, open)
        }
        val list = s.history.filterNot { it.status == "running" }
        if (list.isEmpty() && s.progress == null) item {
            EmptyState(stringResource(R.string.job_empty), stringResource(R.string.job_empty_body), R.drawable.ic_history)
        }
        items(list) { job -> InfoRow(stringResource(job.label), job.summary(), R.drawable.ic_history) }
    }
}

@Composable
private fun ProgressCard(p: Progress, cancel: () -> Unit, dismiss: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        enabled = context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true
        onPauseOrDispose { }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Space.md), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            Text(stringResource(p.job.label), style = MaterialTheme.typography.titleLarge)
            Text(if (p.waiting) stringResource(R.string.job_waiting) else p.job.summary())
            if (p.job.status == "running") {
                if (p.file.isNotEmpty()) Gauge(p.file, p.sent, p.size)
                Gauge(stringResource(R.string.job_total), p.totalSent, p.total)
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
                OutlinedButton(cancel) { Text(stringResource(R.string.job_cancel)) }
            } else TextButton(dismiss) { Text(stringResource(R.string.close)) }
        }
    }
}

@Composable
private fun Gauge(label: String, sent: Long, size: Long) {
    Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (size > 0) {
        LinearProgressIndicator(progress = { (sent.toFloat() / size).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        Text(stringResource(R.string.job_bytes, formatBytes(sent), formatBytes(size)), style = MaterialTheme.typography.bodySmall)
    } else LinearProgressIndicator(Modifier.fillMaxWidth())
}
