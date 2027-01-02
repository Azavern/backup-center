package id.azavern.backupcenter

import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Base64

@Composable
fun Profiles(
    registry: Registry, add: () -> Unit, select: (String) -> Unit, primary: (String) -> Unit,
    reconnect: (String) -> Unit, remove: (String) -> Unit, disconnected: Set<String>, edit: (String) -> Unit,
    scrollRequest: Int = 0
) {
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // Rotasi dan kunjungan ulang mempertahankan posisi tanpa mengulang ketukan tab lama.
    var handled by remember { mutableIntStateOf(scrollRequest) }
    LaunchedEffect(scrollRequest) {
        if (handled != scrollRequest) {
            handled = scrollRequest
            list.animateScrollToItem(0)
        }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.xs),
            verticalAlignment = Alignment.CenterVertically) {
            Button(add, Modifier.weight(1f).heightIn(min = Space.minTarget)) {
                ActionLabel(R.drawable.ic_plus, R.string.add_account)
            }
            if (registry.profiles.isNotEmpty()) {
                FilledTonalIconButton(
                    onClick = { scope.launch { list.animateScrollToItem(0) } },
                    enabled = list.canScrollBackward,
                    modifier = Modifier.size(Space.minTarget)
                ) {
                    Icon(painterResource(R.drawable.ic_scroll_top), stringResource(R.string.profile_scroll_top))
                }
            }
        }
        PageList(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(Space.md),
            contentPadding = PaddingValues(bottom = Space.lg)) {
            if (registry.profiles.isEmpty()) item {
                EmptyState(stringResource(R.string.connect), stringResource(R.string.connect_desc))
            }
            items(registry.profiles, key = { it.name }) { profile ->
                val offline = profile.google && profile.name in disconnected
                val active = registry.active == profile.name
                val favorite = registry.primary == profile.name
                val colors = MaterialTheme.colorScheme
                Panel(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, outline = true) {
                    Column(Modifier.padding(Space.md), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                        ProfileHeader(profile, offline) { remove(profile.name) }
                        HorizontalDivider(Modifier.padding(vertical = Space.xs), color = colors.outlineVariant)
                        val shape = MaterialTheme.shapes.medium
                        val button = Modifier.fillMaxWidth().heightIn(min = Space.minTarget)
                        Button({ select(profile.name) }, button, enabled = !active && !offline, shape = shape,
                            colors = ButtonDefaults.buttonColors(
                                disabledContainerColor = if (active) colors.primaryContainer else colors.surfaceContainerHigh,
                                disabledContentColor = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant
                            )) {
                            ActionLabel(R.drawable.ic_profile_check,
                                if (active) R.string.selected_account else R.string.select_account)
                        }
                        OutlinedButton({ primary(profile.name) }, button, enabled = !favorite, shape = shape,
                            colors = ButtonDefaults.outlinedButtonColors(
                                disabledContentColor = colors.onPrimaryContainer,
                                disabledContainerColor = colors.primaryContainer
                            )) {
                            ActionLabel(R.drawable.ic_profile_star,
                                if (favorite) R.string.profile_is_favorite else R.string.profile_favorite)
                        }
                        OutlinedButton({ if (offline) reconnect(profile.name) else edit(profile.name) },
                            button, shape = shape) {
                            if (offline) ActionLabel(R.drawable.ic_sync, R.string.google_again)
                            else ActionLabel(R.drawable.ic_profile_edit, R.string.profile_edit)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.ActionLabel(icon: Int, label: Int) {
    Icon(painterResource(icon), null, Modifier.size(Space.icon))
    Spacer(Modifier.width(Space.xs))
    Text(stringResource(label))
}

@Composable
private fun ProfileHeader(profile: Profile, disconnected: Boolean, remove: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
        Avatar(profile.photo, profile.displayName, Space.avatar)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
            Text(profile.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
            Text(profile.email, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(stringResource(if (profile.google) R.string.google_method else R.string.import_method),
                style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            if (disconnected) {
                Text(stringResource(R.string.profile_disconnected),
                    style = MaterialTheme.typography.bodySmall, color = colors.error)
            } else if (!profile.google) {
                Text(stringResource(if (profile.expiresAt > System.currentTimeMillis())
                    R.string.token_ok else R.string.token_pending), style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant)
            }
        }
        Surface(onClick = remove, modifier = Modifier.size(Space.minTarget), shape = MaterialTheme.shapes.medium,
            color = colors.errorContainer, contentColor = colors.onErrorContainer) {
            Box(contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_profile_delete),
                    stringResource(R.string.profile_delete, profile.displayName))
            }
        }
    }
}

@Composable
private fun Avatar(photo: String?, name: String, size: Dp) {
    val colors = MaterialTheme.colorScheme
    val image by key(photo) {
        produceState<ImageBitmap?>(null) {
            if (photo != null) value = withContext(Dispatchers.Default) {
                try {
                    val bytes = Base64.getDecoder().decode(photo)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
        }
    }
    Box(Modifier.size(size).clip(CircleShape).background(colors.primaryContainer),
        contentAlignment = Alignment.Center) {
        val bitmap = image
        if (bitmap == null) {
            Text(name.trim().take(1).uppercase(), color = colors.onPrimaryContainer,
                style = MaterialTheme.typography.titleMedium)
        } else {
            Image(bitmap, contentDescription = null, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
fun ProfileEditor(
    profile: Profile, save: (ProfileChanges) -> Unit, refresh: () -> Unit, dismiss: () -> Unit,
    photo: String?, pick: (String?) -> Unit
) {
    var label by rememberSaveable(profile.name) { mutableStateOf(profile.displayName) }
    var reset by rememberSaveable(profile.name) { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pick(uri.toString())
    }
    val selected = photo ?: if (reset) profile.defaultPhoto else profile.photo
    val changed = label.trim() != profile.displayName || selected != profile.photo
    val valid = label.trim().validProfileLabel()
    val colors = MaterialTheme.colorScheme
    PageList(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.md),
        contentPadding = PaddingValues(vertical = Space.md)) {
        item { Avatar(selected, label, Space.emblem) }
        item {
            OutlinedButton({ picker.launch(arrayOf("image/*")) }, Modifier.heightIn(min = Space.minTarget)) {
                ActionLabel(R.drawable.ic_profile_edit, R.string.profile_pick)
            }
        }
        item {
            Text(profile.email, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        item {
            OutlinedTextField(label, { label = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.profile_name)) }, isError = !valid,
                supportingText = { Text(stringResource(if (valid) R.string.profile_local else R.string.profile_bad_name)) })
        }
        item {
            TextButton({
                label = profile.defaultName
                reset = true
                pick(null)
            }, enabled = label != profile.defaultName || selected != profile.defaultPhoto) {
                Text(stringResource(R.string.profile_reset))
            }
        }
        item {
            Button({ save(ProfileChanges(label, selected)) }, Modifier.fillMaxWidth().heightIn(min = Space.minTarget),
                enabled = changed && valid) {
                Text(stringResource(R.string.profile_save))
            }
        }
        if (profile.google) {
            item { HorizontalDivider(color = colors.outlineVariant) }
            item { RefreshDefaults(profile.refreshAtElapsed, !changed, refresh) }
        }
        item { TextButton(dismiss) { Text(stringResource(R.string.cancel)) } }
    }
}

@Composable
private fun RefreshDefaults(deadline: Long?, unchanged: Boolean, refresh: () -> Unit) {
    val remain by produceState(initialValue = timeLeft(deadline), deadline) {
        while (true) {
            val left = timeLeft(deadline)
            value = left
            if (left <= 0) break
            delay(minOf(60_000L, left))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Text(stringResource(R.string.profile_update_note), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        when {
            deadline == null -> Text(stringResource(R.string.profile_time_error),
                style = MaterialTheme.typography.bodySmall)
            remain > 0 -> {
                val minutes = (remain + 59_999L) / 60_000L
                Text(pluralStringResource(R.plurals.profile_remaining, (minutes / 60).toInt(), minutes / 60, minutes % 60),
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        OutlinedButton(refresh, Modifier.fillMaxWidth().heightIn(min = Space.minTarget),
            enabled = unchanged && deadline != null && remain <= 0L) {
            ActionLabel(R.drawable.ic_sync, R.string.profile_update)
        }
    }
}

private fun timeLeft(deadline: Long?) = if (deadline == null) 0L else deadline - SystemClock.elapsedRealtime()

@Composable
fun Confirm(title: String, body: String, confirm: Int, dismiss: () -> Unit, accept: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(title) }, text = { Text(body) },
        confirmButton = { TextButton(accept) { Text(stringResource(confirm)) } },
        dismissButton = { TextButton(dismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
