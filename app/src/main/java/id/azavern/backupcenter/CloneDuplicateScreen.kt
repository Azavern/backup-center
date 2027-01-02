package id.azavern.backupcenter

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog

@Composable
fun CloneDuplicateDialog(
    choice: CloneDuplicateChoice, close: () -> Unit, select: (CloneDuplicateMode) -> Unit
) {
    Dialog(onDismissRequest = close) {
        Panel(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
            fill = MaterialTheme.colorScheme.surfaceContainerHigh, outline = true) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(Space.md),
                verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_copy), null, tint = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.clone_duplicate_title), style = MaterialTheme.typography.titleLarge)
                }
                Text(stringResource(R.string.clone_duplicate_groups, choice.groups.size),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                for (group in choice.groups.take(3)) {
                    Text(stringResource(R.string.clone_duplicate_group, group.path, group.count),
                        style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (choice.groups.size > 3) Text(stringResource(R.string.clone_duplicate_others, choice.groups.size - 3),
                    style = MaterialTheme.typography.bodySmall)
                Button({ select(CloneDuplicateMode.INCLUDE) }, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.clone_duplicate_include))
                }
                Text(stringResource(R.string.clone_duplicate_include_hint), style = MaterialTheme.typography.bodySmall)
                OutlinedButton({ select(CloneDuplicateMode.EXCLUDE) }, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.clone_duplicate_exclude))
                }
                Text(stringResource(R.string.clone_duplicate_exclude_hint), style = MaterialTheme.typography.bodySmall)
                TextButton(close, Modifier.align(Alignment.End)) { Text(stringResource(R.string.cancel)) }
            }
        }
    }
}
