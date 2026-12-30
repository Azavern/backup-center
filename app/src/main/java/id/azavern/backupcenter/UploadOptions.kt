package id.azavern.backupcenter

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ParallelChoice(
    upload: Boolean, eligible: Int, enabled: Boolean, rate: Int,
    showInfo: () -> Unit, toggle: (Boolean) -> Unit, setRate: (Int) -> Unit
) {
    val available = eligible >= MIN_PARALLEL_FILES
    val checked = available && enabled
    val colors = MaterialTheme.colorScheme
    Panel(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(horizontal = Space.sm, vertical = Space.xs)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(showInfo) {
                    Icon(painterResource(R.drawable.ic_profile_info), stringResource(
                        if (upload) R.string.parallel_about else R.string.parallel_choice))
                }
                Row(Modifier.weight(1f).heightIn(min = Space.minTarget).toggleable(checked, enabled = available, role = Role.Switch, onValueChange = toggle),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(if (upload) R.string.parallel_title else R.string.parallel_tools),
                            style = MaterialTheme.typography.titleMedium)
                        val hint = if (available) stringResource(R.string.parallel_selected, eligible)
                            else stringResource(if (upload) R.string.parallel_min_small else R.string.parallel_min,
                                MIN_PARALLEL_FILES)
                        Text(hint, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked, onCheckedChange = null, enabled = available)
                }
            }
            if (checked) {
                var expanded by remember { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.xs),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.parallel_choice), Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium)
                    Box {
                        FilledTonalButton({ expanded = true }) {
                            Text(stringResource(R.string.parallel_speed, rate))
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded)
                        }
                        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                            for (value in parallelRates) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.parallel_speed, value)) },
                                    trailingIcon = {
                                        if (rate == value) Icon(painterResource(R.drawable.ic_check), null)
                                    }, onClick = { setRate(value); expanded = false })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ParallelDetails(upload: Boolean = true, close: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = {
        Text(stringResource(if (upload) R.string.parallel_about else R.string.parallel_choice))
    }, text = {
        Text(stringResource(if (upload) R.string.parallel_detail else R.string.parallel_explain),
            Modifier.verticalScroll(rememberScrollState()))
    }, confirmButton = { TextButton(close) { Text(stringResource(R.string.google_understood)) } })
}

@Composable
internal fun PendingRow(row: PendingUpload, review: () -> Unit, forget: () -> Unit) {
    val started = remember(row.started) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.forLanguageTag("id-ID"))
            .format(Date(row.started))
    }
    Panel(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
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
    AlertDialog(onDismissRequest = {},
        icon = { Icon(painterResource(R.drawable.ic_warning), null, tint = danger) },
        title = { Text(stringResource(R.string.pending_warning_title), color = danger) },
        text = { Text(stringResource(R.string.pending_warning, row.targetName, row.completed, row.total)) },
        dismissButton = { TextButton(dismiss) { Text(stringResource(R.string.cancel)) } },
        confirmButton = {
            Button(discard, colors = ButtonDefaults.buttonColors(containerColor = danger,
                contentColor = MaterialTheme.colorScheme.onError)) { Text(stringResource(R.string.pending_confirm)) }
        })
}
