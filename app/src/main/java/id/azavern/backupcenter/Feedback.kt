package id.azavern.backupcenter

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay

private const val ENTER_MS = 120
private const val HOLD_MS = 500L
private const val EXIT_MS = 100

@Composable
internal fun ActionFeedback(notice: Notice?, loading: Boolean, consume: (Notice) -> Unit) {
    var shown by remember { mutableStateOf<Notice?>(null) }
    LaunchedEffect(notice) {
        if (notice == null) return@LaunchedEffect
        shown = notice
        delay(ENTER_MS + HOLD_MS)
        consume(notice)
    }
    AnimatedVisibility(loading || notice != null, enter = fadeIn(tween(ENTER_MS)), exit = fadeOut(tween(EXIT_MS))) {
        val label = if (loading) R.string.action_updating else notice?.label ?: shown?.label ?: return@AnimatedVisibility
        Surface(Modifier.padding(Space.sm).semantics { liveRegion = LiveRegionMode.Polite },
            shape = CircleShape, color = MaterialTheme.colorScheme.primary, shadowElevation = Space.xs) {
            Row(Modifier.padding(horizontal = Space.md, vertical = Space.sm),
                horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalAlignment = Alignment.CenterVertically) {
                if (loading) CircularProgressIndicator(Modifier.size(Space.icon), color = LocalContentColor.current)
                else Icon(painterResource(R.drawable.ic_check), null, Modifier.size(Space.icon))
                Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
internal fun ProgressFeedback(task: ActiveTask) {
    Dialog(onDismissRequest = {}) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(Space.lg),
                verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                    Text(stringResource(task.title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    val seconds by produceState(0L, task.started) {
                        while (true) {
                            val elapsed = SystemClock.elapsedRealtime() - task.started
                            value = elapsed / 1000
                            delay(1000 - elapsed % 1000)
                        }
                    }
                    Text(stringResource(R.string.action_clock, seconds / 60, seconds % 60),
                        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"))
                }
                if (task.completed == 0) LinearProgressIndicator(Modifier.fillMaxWidth())
                else LinearProgressIndicator(progress = { task.completed.toFloat() / task.total.coerceAtLeast(1) },
                    modifier = Modifier.fillMaxWidth())
                if (task.total > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                        Text(stringResource(R.string.action_completed, task.completed, task.total),
                            Modifier.weight(1f), style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"))
                        if (task.rate > 1) Text(stringResource(R.string.parallel_speed, task.rate),
                            color = MaterialTheme.colorScheme.primary)
                    }
                    Text(stringResource(if (task.completed == 0) R.string.action_checking else R.string.action_last),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (task.lastName.isNotBlank()) Text(task.lastName, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
