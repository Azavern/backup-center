package id.azavern.backupcenter

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource

@Composable
fun SettingsEntry(open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(
        onClick = open,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = colors.primaryContainer),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(Space.md),
            horizontalArrangement = Arrangement.spacedBy(Space.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(painterResource(R.drawable.ic_settings), null)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
                Text(stringResource(R.string.settings), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.settings_hint), style = MaterialTheme.typography.bodySmall)
            }
            Icon(painterResource(R.drawable.ic_next), null)
        }
    }
}

@Composable
fun CacheScreen(summary: CacheSummary, clear: () -> Unit, uploads: () -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = Space.sm),
        verticalArrangement = Arrangement.spacedBy(Space.md)
    ) {
        Card(
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer),
        ) {
            Column(Modifier.padding(Space.md), verticalArrangement = Arrangement.spacedBy(Space.md)) {
                Text(stringResource(R.string.cache_session), color = colors.primary,
                    style = MaterialTheme.typography.titleLarge)
                Count(R.string.cache_quotas, summary.quotas)
                HorizontalDivider(color = colors.outlineVariant)
                Count(R.string.cache_folders, summary.folders)
                HorizontalDivider(color = colors.outlineVariant)
                Count(R.string.cache_entries, summary.entries)
                Button(
                    onClick = {
                        clear()
                        Toast.makeText(context, R.string.cache_cleared, Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = Space.minTarget),
                    enabled = !summary.empty,
                ) {
                    Text(stringResource(if (summary.empty) R.string.cache_empty else R.string.cache_clear))
                }
            }
        }
        Text(stringResource(R.string.cache_note), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.cache_clear_note), color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium)
        InfoRow(stringResource(R.string.pending_heading), stringResource(R.string.pending_settings),
            R.drawable.ic_upload, uploads)
    }
}

@Composable
private fun Count(label: Int, count: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(count.toString(), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun RefreshButton(loading: Boolean, waiting: Boolean, refresh: () -> Unit) {
    IconButton(refresh, enabled = !loading && !waiting) {
        Icon(painterResource(R.drawable.ic_sync),
            stringResource(if (waiting) R.string.refresh_wait else R.string.refresh))
    }
}
