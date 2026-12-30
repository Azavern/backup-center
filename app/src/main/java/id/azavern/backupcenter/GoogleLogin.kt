package id.azavern.backupcenter

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

private object LoginSize {
    val emblem = 104.dp
    val cloud = 52.dp
    val short = 440.dp
    val wide = 560.dp
    val action = 56.dp
}

@Composable
fun ImportForm(
    draft: ImportDraft, email: String?, authorized: (String) -> Unit, error: (Int) -> Unit,
    edit: (ImportDraft) -> Unit, save: () -> Unit
) {
    if (draft.manual) {
        ImportDocuments(draft, edit, error, save)
        return
    }
    val google = (LocalContext.current.applicationContext as BackupApp).google
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var developer by rememberSaveable { mutableStateOf(false) }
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
    val connect: () -> Unit = {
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
    }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val compact = maxHeight < LoginSize.short && maxWidth >= LoginSize.wide
        val height = maxHeight
        val content = Modifier.verticalScroll(rememberScrollState()).heightIn(min = height)
            .padding(vertical = Space.sm)
        val actions: @Composable () -> Unit = {
            LoginActions(draft, edit, error, loading, connect) { developer = true }
        }
        if (compact) {
            Row(content, verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.lg)) {
                Box(Modifier.weight(1f)) { LoginHero(email) }
                Box(Modifier.weight(1f)) { actions() }
            }
        } else {
            Column(content.widthIn(max = Space.readingWidth).fillMaxWidth(),
                verticalArrangement = Arrangement.SpaceBetween) {
                Spacer(Modifier.height(Space.sm))
                LoginHero(email)
                actions()
            }
        }
    }
    if (developer) DeveloperDialog({ developer = false }) {
        developer = false
        edit(draft.copy(manual = true))
    }
}

@Composable
private fun LoginHero(email: String?) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(vertical = Space.lg),
        verticalArrangement = Arrangement.spacedBy(Space.md), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(LoginSize.emblem).background(colors.primaryContainer, MaterialTheme.shapes.extraLarge),
            contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_profile_cloud), null,
                modifier = Modifier.size(LoginSize.cloud), tint = colors.primary)
        }
        Text(stringResource(R.string.google_intro), style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center)
        Text(email ?: stringResource(R.string.google_summary), color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
}

@Composable
private fun LoginActions(
    draft: ImportDraft, edit: (ImportDraft) -> Unit, error: (Int) -> Unit,
    loading: Boolean, connect: () -> Unit, developer: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        if (draft.reconnect == null) PrimaryChoice(draft, edit)
        Button(connect, Modifier.fillMaxWidth().heightIn(min = LoginSize.action), enabled = !loading) {
            Text(stringResource(if (loading) R.string.google_wait else R.string.google_start))
        }
        Text(stringResource(R.string.google_notice), Modifier.fillMaxWidth(), color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            PrivacyLink(error)
            if (draft.reconnect == null) OutlinedIconButton(
                developer, modifier = Modifier.size(LoginSize.action), shape = CircleShape,
                colors = IconButtonDefaults.outlinedIconButtonColors(
                    contentColor = colors.onSurfaceVariant, containerColor = colors.surfaceContainer
                ), enabled = !loading
            ) {
                Icon(painterResource(R.drawable.ic_profile_developer), stringResource(R.string.google_developer))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DriveInfoButton(error: (Int) -> Unit) {
    var visible by rememberSaveable { mutableStateOf(false) }
    IconButton({ visible = true }) {
        Icon(painterResource(R.drawable.ic_profile_info), stringResource(R.string.google_about))
    }
    if (!visible) return
    ModalBottomSheet(
        onDismissRequest = { visible = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Space.lg)
            .padding(bottom = Space.lg), verticalArrangement = Arrangement.spacedBy(Space.md)) {
            Text(stringResource(R.string.google_about), style = MaterialTheme.typography.titleLarge)
            AccessDetail(R.string.google_requested, R.string.google_explain)
            AccessDetail(R.string.google_use, R.string.google_use_detail)
            AccessDetail(R.string.google_backup, R.string.google_visible)
            PrivacyLink(error)
            Button({ visible = false }, Modifier.fillMaxWidth().heightIn(min = Space.minTarget)) {
                Text(stringResource(R.string.google_understood))
            }
        }
    }
}

@Composable
private fun AccessDetail(title: Int, text: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
        Text(stringResource(title), style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary)
        Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun DeveloperDialog(dismiss: () -> Unit, open: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = { Text(stringResource(R.string.google_developer), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Space.md)) {
                Text(stringResource(R.string.google_dev_hint))
                Text(stringResource(R.string.google_dev_files),
                    modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLowest,
                        MaterialTheme.shapes.medium).padding(Space.md),
                    fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface)
                Text(stringResource(R.string.google_dev_alternative))
            }
        },
        confirmButton = { Button(open) { Text(stringResource(R.string.import_method)) } },
        dismissButton = { TextButton(dismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun ImportDocuments(
    draft: ImportDraft, edit: (ImportDraft) -> Unit, error: (Int) -> Unit, save: () -> Unit
) {
    val client = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) edit(draft.copy(client = it.toString()))
    }
    val token = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) edit(draft.copy(token = it.toString()))
    }
    val types = arrayOf("*/*")
    LazyColumn(verticalArrangement = Arrangement.spacedBy(Space.md),
        contentPadding = PaddingValues(bottom = Space.lg)) {
        item { Text(stringResource(R.string.private_import), style = MaterialTheme.typography.bodyMedium) }
        item {
            OutlinedTextField(
                draft.name, { edit(draft.copy(name = it)) }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.account_name)) },
                supportingText = { Text(stringResource(R.string.account_help)) }, singleLine = true
            )
        }
        item { FileChoice(R.string.select_client, draft.client != null) { client.launch(types) } }
        item { FileChoice(R.string.select_token, draft.token != null) { token.launch(types) } }
        item { PrimaryChoice(draft, edit) }
        item {
            Button(save, Modifier.fillMaxWidth(), enabled = draft.ready) { Text(stringResource(R.string.add_account)) }
        }
        item { TextButton({ edit(draft.copy(manual = false)) }) { Text(stringResource(R.string.google_goto)) } }
        item { PrivacyLink(error) }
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
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.large) {
        Row(Modifier.toggleable(draft.primary, role = Role.Switch) { edit(draft.copy(primary = it)) }
            .heightIn(min = LoginSize.action).padding(horizontal = Space.md, vertical = Space.xs),
            verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.as_default), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Switch(draft.primary, onCheckedChange = null)
        }
    }
}

@Composable
private fun FileChoice(label: Int, ready: Boolean, action: () -> Unit) {
    InfoRow(
        stringResource(label), stringResource(if (ready) R.string.picked else R.string.unpicked),
        if (ready) R.drawable.ic_check else R.drawable.ic_file, action
    )
}
