package id.azavern.backupcenter

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource

@Composable
fun Review(
    plan: Plan, approve: () -> Unit, selectRename: (String?) -> Unit,
    allowLargeArchive: (Boolean) -> Unit, controls: @Composable () -> Unit
) {
    val context = LocalContext.current
    val notificationRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { approve() }
    val ask = plan is TransferPlan && Build.VERSION.SDK_INT >= 33 &&
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    val (skipped, actions) = remember(plan.lines) { plan.lines.partition(PreviewLine::skipped) }
    var showSkipped by rememberSaveable(plan.account, plan.title) { mutableStateOf(false) }
    val hasBoth = actions.isNotEmpty() && skipped.isNotEmpty()
    val warnings = remember(plan.lines) { plan.lines.count { it.needsReview } }
    val visible = if (!hasBoth) plan.lines else if (showSkipped) skipped else actions
    var detail by remember(plan) { mutableStateOf<PreviewLine?>(null) }
    var showSuggestions by rememberSaveable(plan.account, plan.title) { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        PageList(Modifier.weight(1f), contentPadding = PaddingValues(bottom = Space.sm)) {
            item {
                ReviewSummary(plan, actions.size.takeUnless { hasBoth }, skipped.size, warnings, ask)
                Spacer(Modifier.height(Space.sm))
            }
            if (plan is ArchivePlan) item {
                ArchiveNotice(plan, allowLargeArchive)
                Spacer(Modifier.height(Space.sm))
            }
            if (plan is DrivePlan) item { controls() }
            if (plan is SyncPlan && plan.candidates.isNotEmpty()) {
                item {
                    val selected = plan.candidates.singleOrNull { it.id == plan.selected }
                    InfoRow(stringResource(R.string.sync_candidates_title),
                        selected?.let { stringResource(R.string.pair_route, it.from, it.to) }
                            ?: stringResource(R.string.work_suggestions, plan.candidates.size), R.drawable.ic_rename) {
                        showSuggestions = !showSuggestions
                    }
                }
                if (showSuggestions) {
                    item {
                        Text(stringResource(R.string.sync_candidates_hint), style = MaterialTheme.typography.bodySmall)
                        Candidate(stringResource(R.string.sync_keep_names), plan.selected == null) { selectRename(null) }
                    }
                    items(plan.candidates, key = { "candidate-" + it.id }) { choice ->
                        Candidate(stringResource(R.string.pair_route, choice.from, choice.to), plan.selected == choice.id) {
                            selectRename(choice.id)
                        }
                    }
                }
            }
            if (hasBoth) item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                    FilterChip(!showSkipped, { showSkipped = false },
                        label = { Text(stringResource(R.string.work_review_changes, actions.size)) })
                    FilterChip(showSkipped, { showSkipped = true },
                        label = { Text(stringResource(R.string.work_review_skipped, skipped.size)) })
                }
            }
            items(visible) { line -> PlanRow(line) { detail = line } }
        }
        Button({
            if (ask) notificationRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
            else approve()
        }, Modifier.fillMaxWidth().heightIn(min = Space.minTarget), enabled = plan.actionable) {
            Text(stringResource(when {
                plan is ConfigPlan && plan.edit == Edit.REMOVE -> R.string.config_remove
                plan is RestorePlan && plan.finishing -> R.string.restore_finish
                else -> R.string.apply
            }))
        }
    }
    detail?.let { PlanLineDetails(it) { detail = null } }
}

@Composable
private fun ReviewSummary(plan: Plan, actions: Int?, skipped: Int, warnings: Int, ask: Boolean) {
    var info by rememberSaveable(plan.account, plan.title) { mutableStateOf(false) }
    val icon = when (plan) {
        is RestorePlan -> R.drawable.ic_restore
        is UploadPlan -> R.drawable.ic_upload
        is ArchivePlan -> R.drawable.ic_archive
        else -> R.drawable.ic_folder
    }
    val caption = if (plan is RestorePlan) R.string.restore_target else R.string.work_destination
    WorkSummary(plan.title, stringResource(caption), icon) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs),
            verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            if (plan is RestorePlan) {
                WorkBadge(stringResource(R.string.restore_amount, plan.downloads, plan.created, formatBytes(plan.bytes)))
                if (plan.identical > 0 || plan.skipped > 0) {
                    WorkBadge(stringResource(R.string.restore_counts, plan.identical, plan.skipped))
                }
            } else if (actions != null) {
                if (actions > 0) WorkBadge(stringResource(R.string.work_review_changes, actions))
                if (skipped > 0) WorkBadge(stringResource(R.string.work_review_skipped, skipped))
            }
            if (warnings > 0) WorkBadge(stringResource(R.string.work_review_warnings, warnings), warning = true)
            if (plan is UploadPlan) WorkBadge(
                if (plan.rate > 1) stringResource(R.string.parallel_enabled, plan.rate)
                else stringResource(R.string.normal_review)
            )
        }
        if (!plan.actionable && plan !is ArchivePlan) Text(stringResource(R.string.review_empty),
            style = MaterialTheme.typography.bodyMedium)
        if (ask || plan is RestorePlan) TextButton({ info = true }) {
            Text(stringResource(if (ask && plan !is RestorePlan) R.string.work_notifications else R.string.work_details))
        }
    }
    if (info) {
        val messages = buildList {
            if (plan is RestorePlan) {
                add(stringResource(R.string.work_restore_source, plan.request.sources.joinToString { it.name }))
                add(stringResource(R.string.restore_keep))
            }
            if (ask) add(stringResource(R.string.post_explain))
        }
        WorkDetails(stringResource(R.string.preview), messages.joinToString("\n\n")) { info = false }
    }
}

@Composable
internal fun PlanRow(line: PreviewLine, open: () -> Unit) {
    val status = stringResource(line.label)
    val action = if (line.note.isBlank()) status else stringResource(R.string.work_status_note, status, line.note)
    val subtitle = if (line.duplicate == null) action else action + "\n" + stringResource(R.string.work_review_possible)
    WorkRow(line.title, subtitle, when {
        line.needsReview -> R.drawable.ic_warning
        line.skipped -> R.drawable.ic_more
        else -> R.drawable.ic_check
    }, warning = line.needsReview, open = open)
}

@Composable
internal fun PlanLineDetails(line: PreviewLine, close: () -> Unit) {
    val body = buildList {
        add(line.title)
        add(stringResource(line.label))
        if (line.note.isNotBlank()) add(line.note)
        line.duplicate?.let { add(stringResource(R.string.duplicates_candidate, it)) }
    }
    WorkDetails(stringResource(R.string.work_item_details), body.joinToString("\n\n"), close)
}

private val PreviewLine.needsReview get() = duplicate != null || when (label) {
    R.string.clone_different_content, R.string.clone_unknown_content, R.string.clone_prior_unverified,
    R.string.local_type_conflict,
    R.string.restore_plan_conflict, R.string.restore_plan_different, R.string.anime_plan_duplicate -> true
    else -> false
}
