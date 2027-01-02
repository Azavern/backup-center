package id.azavern.backupcenter

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow

@Composable
internal fun WorkSummary(
    title: String, caption: String, icon: Int, warning: Boolean = false,
    details: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    Panel(Modifier.fillMaxWidth(), outline = true) {
        Column(Modifier.fillMaxWidth().padding(Space.md), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                Surface(shape = MaterialTheme.shapes.medium,
                    color = if (warning) colors.errorContainer else colors.secondaryContainer) {
                    Box(Modifier.size(Space.avatar), contentAlignment = Alignment.Center) {
                        Icon(painterResource(icon), null, Modifier.size(Space.icon),
                            tint = if (warning) colors.onErrorContainer else colors.onSecondaryContainer)
                    }
                }
                Column(Modifier.weight(1f)) {
                    if (caption.isNotBlank()) {
                        Text(caption, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                    }
                    Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 2,
                        overflow = TextOverflow.Ellipsis)
                }
                if (details != null) IconButton(details) {
                    Icon(painterResource(R.drawable.ic_profile_info), stringResource(R.string.work_details))
                }
            }
            content()
        }
    }
}

@Composable
internal fun WorkBadge(text: String, warning: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.medium,
        color = if (warning) colors.errorContainer else colors.secondaryContainer) {
        Text(text, Modifier.padding(horizontal = Space.sm, vertical = Space.xs), style = MaterialTheme.typography.labelMedium,
            color = if (warning) colors.onErrorContainer else colors.onSecondaryContainer)
    }
}

@Composable
internal fun WorkRow(
    title: String, subtitle: String, icon: Int, warning: Boolean = false, open: (() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val click = if (open == null) Modifier else Modifier.clickable(role = Role.Button, onClick = open)
    Column {
        ListItem(
            modifier = Modifier.then(click).heightIn(min = Space.minTarget),
            headlineContent = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            supportingContent = {
                if (subtitle.isNotEmpty()) Text(subtitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
            },
            leadingContent = {
                Icon(painterResource(icon), null, Modifier.size(Space.icon),
                    tint = if (warning) colors.error else colors.onSurfaceVariant)
            },
            colors = ListItemDefaults.colors(containerColor = colors.surface.copy(alpha = 0f))
        )
        HorizontalDivider(color = colors.outlineVariant)
    }
}

@Composable
internal fun WorkDetails(title: String, body: String, close: () -> Unit) {
    AlertDialog(
        onDismissRequest = close,
        title = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = { Text(body, Modifier.verticalScroll(rememberScrollState())) },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        confirmButton = { TextButton(close) { Text(stringResource(R.string.close)) } }
    )
}

@Composable
internal fun WorkMetric(label: String, value: String) {
    Column {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium)
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    }
}
