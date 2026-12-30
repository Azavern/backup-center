package id.azavern.backupcenter

import androidx.compose.foundation.layout.*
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
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Row(Modifier.toggleable(checked, role = Role.Switch, onValueChange = toggle).padding(Space.md),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
                Text(stringResource(R.string.parallel_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(if (checked) R.string.parallel_hint else R.string.normal_review),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked, onCheckedChange = null)
        }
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
