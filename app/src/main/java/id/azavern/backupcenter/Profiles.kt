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
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import androidx.activity.result.contract.ActivityResultContracts

@Composable
fun ImportForm(
    draft: ImportDraft, email: String?, authorized: (String) -> Unit, error: (Int) -> Unit,
    edit: (ImportDraft) -> Unit, save: () -> Unit
) {
    val google = (LocalContext.current.applicationContext as BackupApp).google
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            try {
                authorized(google.result(data))
            } catch (e: Problem) {
                error(e.messageId)
            }
        } else if (result.resultCode != Activity.RESULT_CANCELED) error(R.string.google_unavailable)
    }
    val client = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) edit(draft.copy(client = it.toString()))
    }
    val token = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) edit(draft.copy(token = it.toString()))
    }
    val types = arrayOf("*/*")
    LazyColumn(verticalArrangement = Arrangement.spacedBy(Space.md)) {
        if (draft.reconnect == null) item {
            val methods = listOf(R.string.google_method, R.string.import_method)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                methods.forEachIndexed { index, title ->
                    SegmentedButton(selected = draft.manual == (index == 1), enabled = !loading,
                        onClick = { edit(draft.copy(manual = index == 1)) },
                        shape = SegmentedButtonDefaults.itemShape(index, methods.size)) {
                        Text(stringResource(title))
                    }
                }
            }
        }
        if (!draft.manual) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                    Text(email ?: stringResource(R.string.google_intro), style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.google_explain), style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(R.string.google_visible), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    PrivacyLink(error)
                }
            }
            if (draft.reconnect == null) item { PrimaryChoice(draft, edit) }
            item {
                Button({
                    loading = true
                    scope.launch {
                        try {
                            val result = runInterruptible(Dispatchers.IO) { google.request(email) }
                            if (result.hasResolution()) {
                                val intent = result.pendingIntent ?: throw Problem(R.string.google_unavailable)
                                consent.launch(IntentSenderRequest.Builder(intent.intentSender).build())
                            } else authorized(google.token(result))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error(if (e is Problem) e.messageId else R.string.google_unavailable)
                        } finally {
                            loading = false
                        }
                    }
                }, Modifier.fillMaxWidth(), enabled = !loading) {
                    Text(stringResource(if (loading) R.string.google_wait else R.string.google_start))
                }
            }
            return@LazyColumn
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                Text(stringResource(R.string.private_import), style = MaterialTheme.typography.bodyMedium)
                PrivacyLink(error)
            }
        }
        item {
            OutlinedTextField(
                draft.name, { edit(draft.copy(name = it)) }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.account_name)) },
                supportingText = { Text(stringResource(R.string.account_help)) }, singleLine = true
            )
        }
        item {
            FileChoice(R.string.select_client, draft.client != null) { client.launch(types) }
        }
        item {
            FileChoice(R.string.select_token, draft.token != null) { token.launch(types) }
        }
        item { PrimaryChoice(draft, edit) }
        item {
            Button(save, Modifier.fillMaxWidth(), enabled = draft.ready) { Text(stringResource(R.string.add_account)) }
        }
    }
}

@Composable
private fun PrivacyLink(error: (Int) -> Unit) {
    val handler = LocalUriHandler.current
    val url = stringResource(R.string.privacy_url)
    TextButton(onClick = {
        try {
            handler.openUri(url)
        } catch (_: IllegalArgumentException) {
            error(R.string.privacy_unavailable)
        } catch (_: SecurityException) {
            error(R.string.privacy_unavailable)
        }
    }) { Text(stringResource(R.string.privacy_link)) }
}

@Composable
private fun PrimaryChoice(draft: ImportDraft, edit: (ImportDraft) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.as_default), Modifier.weight(1f))
        Switch(draft.primary, { edit(draft.copy(primary = it)) })
    }
}

@Composable
private fun FileChoice(label: Int, ready: Boolean, action: () -> Unit) {
    InfoRow(
        stringResource(label), stringResource(if (ready) R.string.picked else R.string.unpicked),
        if (ready) R.drawable.ic_check else R.drawable.ic_file, action
    )
}

@Composable
fun Profiles(registry: Registry, add: () -> Unit, select: (String) -> Unit, primary: (String) -> Unit, reconnect: (String) -> Unit, remove: (String) -> Unit) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(Space.md)) {
        if (registry.profiles.isEmpty()) {
            item {
                EmptyState(stringResource(R.string.connect), stringResource(R.string.connect_desc),
                    action = stringResource(R.string.add_account), onClick = add)
            }
        } else {
            items(registry.profiles, key = { it.name }) { profile ->
                val active = registry.active == profile.name
                val main = registry.primary == profile.name
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(
                    containerColor = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
                )) {
                    Column(Modifier.padding(Space.md), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                        Text(profile.name, style = MaterialTheme.typography.titleLarge)
                        Text(profile.email)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                            if (active) Text(stringResource(R.string.selected_account), style = MaterialTheme.typography.labelLarge)
                            if (main) Text(stringResource(R.string.default_account), style = MaterialTheme.typography.labelLarge)
                        }
                        Text(stringResource(if (profile.google) R.string.google_method else R.string.import_method),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!profile.google) Text(
                            stringResource(if (profile.expiresAt > System.currentTimeMillis()) R.string.token_ok else R.string.token_pending),
                            style = MaterialTheme.typography.bodySmall)
                        FlowRow {
                            if (!active) TextButton({ select(profile.name) }) { Text(stringResource(R.string.select_account)) }
                            if (!main) TextButton({ primary(profile.name) }) { Text(stringResource(R.string.as_default)) }
                            if (profile.google) TextButton({ reconnect(profile.name) }) { Text(stringResource(R.string.google_again)) }
                            TextButton({ remove(profile.name) }) {
                                Text(stringResource(R.string.remove_account), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
            item { Button(add, Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_account)) } }
        }
    }
}

@Composable
fun Confirm(title: String, body: String, confirm: Int, dismiss: () -> Unit, accept: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(title) }, text = { Text(body) },
        confirmButton = { TextButton(accept) { Text(stringResource(confirm)) } },
        dismissButton = { TextButton(dismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
