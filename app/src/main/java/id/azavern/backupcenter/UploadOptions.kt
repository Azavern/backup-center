package id.azavern.backupcenter

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun ParallelChoice(checked: Boolean, toggle: (Boolean) -> Unit) {
    val details = androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = Space.sm),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton({ details.value = true }) {
                Icon(painterResource(R.drawable.ic_profile_info), stringResource(R.string.parallel_about))
            }
            Row(Modifier.weight(1f).toggleable(checked, role = Role.Switch, onValueChange = toggle),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.parallel_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(if (checked) R.string.parallel_hint else R.string.normal_review),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked, onCheckedChange = null)
            }
        }
    }
    if (details.value) {
        val close = { details.value = false }
        AlertDialog(onDismissRequest = close, title = { Text(stringResource(R.string.parallel_about)) },
            text = { Text(stringResource(R.string.parallel_detail), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(close) { Text(stringResource(R.string.google_understood)) } })
    }
}

@Composable
internal fun PendingRow(row: PendingUpload, review: () -> Unit, forget: () -> Unit) {
    val started = remember(row.started) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.forLanguageTag("id-ID"))
            .format(Date(row.started))
    }
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(Space.md), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            Text(stringResource(R.string.review_heading, row.targetName), style = MaterialTheme.typography.titleMedium)
            Text(started, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.pending_count, row.completed, row.total), style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                Button(review) { Text(stringResource(R.string.pending_resume)) }
                TextButton(forget, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Text(stringResource(R.string.pending_forget))
                }
            }
        }
    }
}

@Composable
internal fun DiscardWarning(row: PendingUpload, dismiss: () -> Unit, discard: () -> Unit) {
    val danger = MaterialTheme.colorScheme.error
    AlertDialog(onDismissRequest = dismiss,
        icon = { Icon(painterResource(R.drawable.ic_warning), null, tint = danger) },
        title = { Text(stringResource(R.string.pending_warning_title), color = danger) },
        text = { Text(stringResource(R.string.pending_warning, row.targetName, row.completed, row.total)) },
        dismissButton = { TextButton(dismiss) { Text(stringResource(R.string.cancel)) } },
        confirmButton = {
            Button(discard, colors = ButtonDefaults.buttonColors(containerColor = danger,
                contentColor = MaterialTheme.colorScheme.onError)) { Text(stringResource(R.string.pending_confirm)) }
        })
}
