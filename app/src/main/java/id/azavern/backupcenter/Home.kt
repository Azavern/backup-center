package id.azavern.backupcenter

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

private object HomeSize {
    val wide = 480.dp
    val ring = 88.dp
    val stackedQuota = 320.dp
    val shortcut = 92.dp
    val pictureWidth = 136.dp
    val pictureHeight = 100.dp
    val paperWidth = 56.dp
    val paperHeight = 68.dp
    const val tilt = 14f
}

private val byteUnits = listOf("B", "KB", "MB", "GB", "TB")
private val byteFormatter = ThreadLocal.withInitial {
    NumberFormat.getNumberInstance(Locale.forLanguageTag("id-ID")).apply {
        maximumFractionDigits = 2
    }
}

fun formatBytes(bytes: Long): String {
    var size = bytes.toDouble()
    var unit = 0
    while (size >= 1024 && unit < byteUnits.lastIndex) {
        size /= 1024
        unit++
    }
    val number = checkNotNull(byteFormatter.get()).format(size)
    return "$number ${byteUnits[unit]}"
}

@Composable
fun Home(
    registry: Registry,
    quota: Quota?,
    loading: Boolean,
    error: Int?,
    advice: RetryAdvice?,
    retry: () -> Unit,
    refreshing: Boolean,
    go: (Tab) -> Unit,
    add: () -> Unit,
    history: @Composable () -> Unit,
) {
    val active = registry.profiles.firstOrNull { it.name == registry.active }
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(top = Space.xxs, bottom = Space.lg),
        verticalArrangement = Arrangement.spacedBy(Space.lg),
    ) {
        if (active == null) {
            item { ConnectCard(add) }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(Space.md)) {
                    SectionTitle(R.string.home_start)
                    GuideRow(R.drawable.ic_file, R.string.home_import, R.string.home_import_detail)
                    GuideRow(R.drawable.ic_check, R.string.home_review, R.string.home_review_detail)
                }
            }
        } else {
            item {
                when {
                    loading -> LoadingState()
                    error != null || quota == null -> EmptyState(
                        stringResource(R.string.home_quota_error),
                        serviceMessage(error ?: R.string.account_quota_error, advice),
                        R.drawable.ic_warning, if (refreshing) null else stringResource(R.string.retry), retry,
                    )
                    else -> StorageCard(active, quota)
                }
            }
            item { Shortcuts(go) }
            item { history() }
        }
    }
}

@Composable
private fun SectionTitle(title: Int) {
    Text(
        stringResource(title), Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
    )
}

@Composable
private fun Hero(content: @Composable BoxWithConstraintsScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val gradient = Brush.linearGradient(listOf(colors.primaryContainer, colors.secondaryContainer))
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            .background(gradient, MaterialTheme.shapes.extraLarge)
            .padding(Space.lg),
        content = content,
    )
}

@Composable
private fun ConnectCard(add: () -> Unit) {
    Hero {
        if (maxWidth >= HomeSize.wide * LocalDensity.current.fontScale) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Space.lg),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ConnectCopy(add, Modifier.weight(1f), centered = false)
                BackupIllustration()
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Space.md),
            ) {
                BackupIllustration()
                ConnectCopy(add, Modifier.fillMaxWidth(), centered = true)
            }
        }
    }
}

@Composable
private fun ConnectCopy(add: () -> Unit, modifier: Modifier, centered: Boolean) {
    val colors = MaterialTheme.colorScheme
    val align = if (centered) TextAlign.Center else TextAlign.Start
    Column(
        modifier,
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        Text(
            stringResource(R.string.home_intro_title), color = colors.onPrimaryContainer,
            textAlign = align, style = MaterialTheme.typography.headlineSmall,
        )
        Spacer(Modifier.height(Space.xs))
        Text(
            stringResource(R.string.home_intro_body), color = colors.onSecondaryContainer,
            textAlign = align, style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(Space.md))
        Button(add, Modifier.heightIn(min = Space.minTarget)) {
            Icon(painterResource(R.drawable.ic_plus), contentDescription = null)
            Spacer(Modifier.width(Space.xs))
            Text(stringResource(R.string.add_account))
        }
    }
}

@Composable
private fun BackupIllustration() {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(HomeSize.pictureWidth, HomeSize.pictureHeight)) {
        Icon(
            painterResource(R.drawable.ic_file), contentDescription = null, tint = colors.primary,
            modifier = Modifier.align(Alignment.TopStart).offset(x = Space.sm, y = Space.xs)
                .rotate(-HomeSize.tilt).size(HomeSize.paperWidth, HomeSize.paperHeight)
                .background(colors.surfaceBright, MaterialTheme.shapes.medium).padding(Space.sm),
        )
        Icon(
            painterResource(R.drawable.ic_drive_filled), contentDescription = null, tint = colors.secondary,
            modifier = Modifier.align(Alignment.TopEnd).rotate(HomeSize.tilt).size(Space.emblem),
        )
        Icon(
            painterResource(R.drawable.ic_cloud), contentDescription = null, tint = colors.onPrimary,
            modifier = Modifier.align(Alignment.BottomCenter).size(HomeSize.paperHeight)
                .background(colors.primary, CircleShape).padding(Space.sm),
        )
    }
}

@Composable
private fun GuideRow(icon: Int, title: Int, detail: Int) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
        Icon(
            painterResource(icon), contentDescription = null, tint = colors.primary,
            modifier = Modifier.size(Space.avatar)
                .background(colors.surfaceContainerHigh, MaterialTheme.shapes.medium).padding(Space.xs),
        )
        Column(verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(detail), color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun StorageCard(profile: Profile, quota: Quota) {
    val colors = MaterialTheme.colorScheme
    Hero {
        val narrow = maxWidth < HomeSize.stackedQuota * LocalDensity.current.fontScale
        Column(verticalArrangement = Arrangement.spacedBy(Space.md)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.xs),
            ) {
                Icon(painterResource(R.drawable.ic_cloud), null, tint = colors.onPrimaryContainer)
                Text(
                    stringResource(R.string.home_storage),
                    color = colors.onPrimaryContainer,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            val limit = quota.limit
            if (limit != null && limit > 0) {
                val ratio = (quota.used.toDouble() / limit).toFloat().coerceIn(0f, 1f)
                if (narrow) {
                    Column(
                        Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Space.sm),
                    ) {
                        StorageRing(ratio)
                        StorageFigures(quota, centered = true)
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Space.md),
                    ) {
                        Box(Modifier.weight(1f)) { StorageFigures(quota) }
                        StorageRing(ratio)
                    }
                }
            } else {
                StorageFigures(quota)
            }
            Text(
                profile.email, color = colors.onSecondaryContainer,
                style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StorageFigures(quota: Quota, centered: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Column(horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
        Text(
            formatBytes(quota.used), color = colors.onPrimaryContainer,
            style = MaterialTheme.typography.headlineLarge,
        )
        Text(
            quota.limit?.let { stringResource(R.string.home_total, formatBytes(it)) }
                ?: stringResource(R.string.home_no_limit),
            color = colors.onSecondaryContainer,
            textAlign = if (centered) TextAlign.Center else TextAlign.Start,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun StorageRing(ratio: Float) {
    val colors = MaterialTheme.colorScheme
    val ring = HomeSize.ring * LocalDensity.current.fontScale.coerceAtLeast(1f)
    Box(contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            progress = { ratio },
            modifier = Modifier.size(ring).clearAndSetSemantics {},
            color = colors.primary, trackColor = colors.primary.copy(alpha = 0.14f), strokeWidth = Space.xs,
        )
        Text(
            stringResource(R.string.home_percent, (ratio * 100).roundToInt()),
            color = colors.onPrimaryContainer, style = MaterialTheme.typography.titleMedium,
        )
    }
}

private val shortcuts = listOf(
    Tab.DRIVE to R.string.home_browse,
    Tab.UPLOAD to R.string.home_upload,
    Tab.TOOLS to R.string.home_tools,
)

@Composable
private fun Shortcuts(go: (Tab) -> Unit) {
    val choices = shortcuts
    Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        SectionTitle(R.string.home_shortcuts)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val scale = LocalDensity.current.fontScale
            val stacked = maxWidth < HomeSize.shortcut * choices.size * scale
            val wide = maxWidth >= HomeSize.wide * scale
            if (stacked) {
                Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    choices.forEach { (tab, title) ->
                        InfoRow(stringResource(title), "", tab.outline) { go(tab) }
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                    choices.forEach { (tab, title) ->
                        Card(
                            onClick = { go(tab) }, modifier = Modifier.weight(1f),
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            ),
                        ) {
                            if (wide || choices.size == 1) {
                                Row(
                                    Modifier.fillMaxWidth().padding(Space.md),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(Space.sm, Alignment.CenterHorizontally),
                                ) {
                                    ShortcutIcon(tab)
                                    Text(stringResource(title), style = MaterialTheme.typography.labelLarge)
                                }
                            } else {
                                Column(
                                    Modifier.fillMaxWidth().padding(vertical = Space.md, horizontal = Space.xxs),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(Space.xs),
                                ) {
                                    ShortcutIcon(tab)
                                    Text(stringResource(title), style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShortcutIcon(tab: Tab) {
    Icon(
        painterResource(tab.outline), contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
    )
}
