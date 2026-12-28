package id.azavern.backupcenter

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp

enum class Tab(val title: Int, val outline: Int, val filled: Int) {
    HOME(R.string.tab_home, R.drawable.ic_home, R.drawable.ic_home_filled),
    DRIVE(R.string.tab_drive, R.drawable.ic_drive, R.drawable.ic_drive_filled),
    UPLOAD(R.string.tab_upload, R.drawable.ic_upload, R.drawable.ic_upload_filled),
    TOOLS(R.string.tab_tools, R.drawable.ic_tools, R.drawable.ic_tools_filled),
    ACCOUNTS(R.string.tab_accounts, R.drawable.ic_accounts, R.drawable.ic_accounts_filled),
}

@Composable
fun BottomTabs(selected: Tab, onSelect: (Tab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.extraLarge
    val tabColors = NavigationBarItemDefaults.colors(
        selectedIconColor = colors.onPrimary,
        selectedTextColor = colors.primary,
        indicatorColor = colors.primary,
        unselectedIconColor = colors.onSurfaceVariant,
        unselectedTextColor = colors.onSurfaceVariant,
    )
    Box(
        modifier = Modifier.fillMaxWidth()
            .windowInsetsPadding(NavigationBarDefaults.windowInsets)
            .padding(start = Space.md, end = Space.md, top = Space.xs, bottom = Space.md),
        contentAlignment = Alignment.Center,
    ) {
        NavigationBar(
            modifier = Modifier.widthIn(max = Space.navWidth)
                .shadow(Space.navElevation, shape)
                .border(Dp.Hairline, colors.outlineVariant, shape),
            containerColor = if (isSystemInDarkTheme()) colors.surfaceContainerHigh else colors.surfaceContainerLowest,
            windowInsets = WindowInsets(0, 0, 0, 0),
        ) {
            Tab.entries.forEach { tab ->
                val active = tab == selected
                NavigationBarItem(
                    selected = active,
                    onClick = { onSelect(tab) },
                    icon = {
                        Icon(
                            painterResource(if (active) tab.filled else tab.outline),
                            contentDescription = null,
                        )
                    },
                    label = {
                        Text(
                            stringResource(tab.title),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    colors = tabColors,
                )
            }
        }
    }
}

@Composable
fun EmptyState(
    title: String,
    body: String,
    icon: Int = R.drawable.ic_cloud,
    action: String? = null,
    onClick: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val warning = icon == R.drawable.ic_warning
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = Space.readingWidth)
                .padding(horizontal = Space.md, vertical = Space.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(Space.emblem)
                    .background(if (warning) colors.errorContainer else colors.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(icon), contentDescription = null,
                    modifier = Modifier.size(Space.avatar),
                    tint = if (warning) colors.onErrorContainer else colors.onPrimaryContainer,
                )
            }
            Spacer(Modifier.height(Space.md))
            Text(
                title,
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                color = colors.onSurface,
            )
            Spacer(Modifier.height(Space.xs))
            Text(
                body,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = colors.onSurfaceVariant,
            )
            if (action != null) {
                Spacer(Modifier.height(Space.md))
                Button(onClick = onClick) { Text(action) }
            }
        }
    }
}

@Composable
fun InfoRow(title: String, body: String, icon: Int, onClick: (() -> Unit)? = null) {
    DetailRow(title, body, icon, 2, onClick)
}

@Composable
fun DetailRow(title: String, body: String, icon: Int, lines: Int = Int.MAX_VALUE, onClick: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val interact = if (onClick == null) Modifier else Modifier.clickable(
        role = Role.Button, onClick = onClick,
    )
    Row(
        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
            .background(colors.surfaceContainerLow).then(interact)
            .defaultMinSize(minHeight = Space.minTarget)
            .padding(Space.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.sm),
    ) {
        Box(
            modifier = Modifier.size(Space.avatar)
                .background(colors.secondaryContainer, MaterialTheme.shapes.medium),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = colors.primary)
        }
        Column(Modifier.weight(1f)) {
            Text(
                title, style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface, maxLines = lines, overflow = TextOverflow.Ellipsis,
            )
            if (body.isNotEmpty()) {
                Text(body, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
        if (onClick != null) {
            Icon(painterResource(R.drawable.ic_next), contentDescription = null, tint = colors.onSurfaceVariant)
        }
    }
}

private const val shimmerPeriod = 1200
private const val placeholderCount = 3

@Composable
fun LoadingState() {
    val colors = MaterialTheme.colorScheme
    val shine = rememberInfiniteTransition(label = "shimmer").animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(shimmerPeriod, easing = LinearEasing)),
        label = "phase",
    )
    val loading = stringResource(R.string.loading_content)
    val skeleton = Modifier.clip(MaterialTheme.shapes.small)
        .placeholder(shine, colors.surfaceContainerHighest, colors.surfaceContainerLow)
    Column(
        Modifier.fillMaxWidth().padding(Space.sm).semantics {
            contentDescription = loading
            liveRegion = LiveRegionMode.Polite
        },
        verticalArrangement = Arrangement.spacedBy(Space.lg),
    ) {
        repeat(placeholderCount) { index ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.sm),
            ) {
                Spacer(skeleton.size(Space.avatar))
                Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    Spacer(skeleton.fillMaxWidth(if (index == 1) 0.64f else 0.48f).height(Space.md))
                    Spacer(skeleton.fillMaxWidth(0.84f).height(Space.sm))
                }
            }
        }
    }
}

private fun Modifier.placeholder(phase: State<Float>, base: Color, light: Color) = drawBehind {
    val x = phase.value * size.width
    drawRect(
        Brush.linearGradient(
            listOf(base, light, base),
            start = Offset(x, 0f),
            end = Offset(x + size.width, size.height),
        ),
    )
}
