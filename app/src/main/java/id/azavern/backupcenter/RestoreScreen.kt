package id.azavern.backupcenter

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri

@Composable
internal fun RestoreScreen(form: RestoreForm, model: AppModel) {
    var discard by rememberSaveable { mutableStateOf<String?>(null) }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        model.pickerReturned()
        if (uri != null) model.restoreTarget(uri.toString())
    }
    val paired = form.mode == RestoreMode.PAIR
    val scroll = rememberLazyListState()
    LaunchedEffect(form.resumeId) {
        if (form.resumeId != null) scroll.scrollToItem(0)
    }
    PageList(state = scroll, verticalArrangement = Arrangement.spacedBy(Space.sm), contentPadding = PaddingValues(bottom = Space.lg)) {
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                RestoreMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(form.mode == mode, {
                        if (mode != form.mode) model.editRestore(RestoreForm(form.pairs, form.pending, mode))
                    }, shape = SegmentedButtonDefaults.itemShape(index, RestoreMode.entries.size),
                        modifier = Modifier.heightIn(min = Space.minTarget)) { Text(stringResource(mode.title)) }
                }
            }
            Text(stringResource(form.mode.hint), style = MaterialTheme.typography.bodyMedium)
        }
        if (paired) {
            if (form.pairs.isEmpty()) item { Text(stringResource(R.string.restore_none)) }
            items(form.pairs, key = { "pair-" + it.key }) { pair ->
                Candidate(pair.key + " · " + stringResource(R.string.pair_route, pair.target.name, pair.local.name),
                    form.pair == pair) {
                    model.editRestore(form.copy(pair = pair, sources = listOf(pair.target), target = null, resumeId = null))
                }
            }
        } else {
            item {
                OutlinedButton({ model.picker(Pick.RESTORE) }, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.restore_source))
                }
            }
            items(form.sources, key = { "source-" + it.id }) { source ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(if (source.folder) R.drawable.ic_folder else R.drawable.ic_file), null)
                    Text(source.name, Modifier.weight(1f).padding(horizontal = Space.sm))
                    IconButton({ model.editRestore(form.copy(sources = form.sources - source, resumeId = null)) }) {
                        Icon(painterResource(R.drawable.ic_profile_delete), stringResource(R.string.restore_remove))
                    }
                }
            }
        }
        if (!paired || form.pair != null) item {
            val label = if (paired && form.target == null) stringResource(R.string.restore_authorize,
                checkNotNull(form.pair).local.name) else stringResource(R.string.restore_target)
            InfoRow(label, form.target?.name.orEmpty(), R.drawable.ic_folder) {
                model.launchPicker { folder.launch((form.pair?.local ?: form.target)?.uri?.toUri()) }
            }
        }
        if (form.resumeId != null) item { Text(stringResource(R.string.restore_temp)) }
        item {
            Button(model::previewRestore, Modifier.fillMaxWidth(), enabled = form.ready) {
                Text(stringResource(R.string.preview))
            }
        }
        if (form.pending.isNotEmpty()) item {
            Text(stringResource(R.string.restore_pending), style = MaterialTheme.typography.titleMedium)
        }
        items(form.pending, key = { "pending-" + it.id }) { job ->
            Text(stringResource(R.string.pair_route, job.sources.joinToString { it.name }, job.target.name))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                OutlinedButton({ model.resumeRestore(job) }) { Text(stringResource(R.string.restore_resume)) }
                TextButton({ discard = job.id }) { Text(stringResource(R.string.restore_discard)) }
            }
        }
    }
    discard?.let { id ->
        Confirm(stringResource(R.string.restore_discard), stringResource(R.string.restore_discard_body),
            R.string.restore_discard, { discard = null }) {
            discard = null
            model.discardRestore(id)
        }
    }
}

@Composable
internal fun RestoreSummary(plan: RestorePlan) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Text(stringResource(R.string.restore_hint), color = MaterialTheme.colorScheme.primary)
        Text(plan.request.sources.joinToString { it.name })
        Text(stringResource(R.string.restore_amount, plan.downloads, plan.created, formatBytes(plan.bytes)))
        Text(stringResource(R.string.restore_counts, plan.identical, plan.skipped))
        Text(stringResource(R.string.restore_keep), style = MaterialTheme.typography.bodySmall)
    }
}
