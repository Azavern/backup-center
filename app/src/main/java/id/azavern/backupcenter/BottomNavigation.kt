package id.azavern.backupcenter

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.innerShadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

enum class Tab(val title: Int, val outline: Int, val navLabel: Int = title) {
    HOME(R.string.tab_home, R.drawable.ic_home),
    DRIVE(R.string.tab_drive, R.drawable.ic_drive),
    UPLOAD(R.string.tab_upload, R.drawable.ic_upload, R.string.nav_upload),
    TOOLS(R.string.tab_tools, R.drawable.ic_tools, R.string.nav_tools),
    ACCOUNTS(R.string.tab_accounts, R.drawable.ic_accounts);

    val hasSettingsShortcut get() = this == DRIVE || this == UPLOAD || this == ACCOUNTS
}

private object Nav {
    val line = 1.dp
    val shape = RoundedCornerShape(24.dp)
    val maxWidth = 420.dp
    val margin = 12.dp
    val inset = 8.dp
    val height = 62.dp
    val iconTop = 11.dp
    val labelGap = 4.dp
    val bubble = 48.dp
    val ring = 5.dp
    val overhang = 18.dp
    val lift = 17.dp
    val focusShape = RoundedCornerShape(16.dp)
    val focusInset = 4.dp
    val focusLine = 2.dp
    const val swapMillis = 210
    const val pressedScale = 0.88f
    const val viewport = 24f
    val label = TextStyle(
        fontSize = 11.5.sp, fontWeight = FontWeight.Medium,
        lineHeight = 14.sp, letterSpacing = 0.01.em,
    )
    val barShadow = Shadow(32.dp, Color.Black.copy(alpha = 0.5f), offset = DpOffset(0.dp, 12.dp))
    val highlight = Shadow(0.dp, Color.White.copy(alpha = 0.04f), offset = DpOffset(0.dp, line))
    fun glow(accent: Color) = Shadow(18.dp, accent.copy(alpha = 0.3f), offset = DpOffset(0.dp, 8.dp))
    val motion = tween<Float>(420, easing = CubicBezierEasing(0.34f, 1.35f, 0.64f, 1f))
    val tint = tween<Float>(250, easing = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f))
    val normal = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val selected = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
}

private data class Slot(val label: Int, val path: String)

private val mainBar = Tab.entries.map { Slot(it.navLabel, it.iconPath()) }
private val settingsBar = listOf(
    Slot(R.string.cache, "M4 6a8 3 0 1 0 16 0a8 3 0 1 0 -16 0M4 6v12a8 3 0 0 0 16 0V6M4 12a8 3 0 0 0 16 0"),
    mainBar[Tab.HOME.ordinal],
    Slot(R.string.theme, "M12 3a9 9 0 0 0 0 18h1a2 2 0 0 0 1.4-3.4 1.8 1.8 0 0 1 1.3-3.1H18a3 3 0 0 0 3-3A9 9 0 0 0 12 3Z " +
        "M7.5 11h.25M10.5 7.5h.25M15 8h.25")
)

@Composable
fun BottomTabs(tab: Tab, settings: Boolean, theme: Boolean, onSelect: (Tab) -> Unit, onTheme: (Boolean) -> Unit) {
    AnimatedContent(
        targetState = settings,
        transitionSpec = {
            slideInVertically(tween(Nav.swapMillis, delayMillis = Nav.swapMillis)) { it } togetherWith
                slideOutVertically(tween(Nav.swapMillis)) { it }
        },
        label = "Ganti bilah navigasi"
    ) { preferences ->
        if (preferences) {
            NavigationRow(settingsBar, if (theme) 2 else 0) { index ->
                if (settings) when (index) {
                    0 -> onTheme(false)
                    1 -> onSelect(Tab.HOME)
                    2 -> onTheme(true)
                }
            }
        } else {
            NavigationRow(mainBar, tab.ordinal) { index ->
                if (!settings) onSelect(Tab.entries[index])
            }
        }
    }
}

@Composable
private fun NavigationRow(items: List<Slot>, selected: Int, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val transition = updateTransition(selected, label = "Navigasi")
    val position = transition.animateFloat({ Nav.motion }, label = "Posisi") { it.toFloat() }
    val focus = remember { List(items.size) { FocusRequester() } }
    val haptics = LocalHapticFeedback.current

    Box(
        Modifier.fillMaxWidth().windowInsetsPadding(NavigationBarDefaults.windowInsets),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            Modifier.widthIn(max = Nav.maxWidth).fillMaxWidth()
                .padding(
                    start = Nav.margin, end = Nav.margin, bottom = Nav.margin,
                    top = Nav.overhang + Nav.ring,
                ),
        ) {
            Spacer(
                Modifier.matchParentSize()
                    .dropShadow(Nav.shape, Nav.barShadow)
                    .background(colors.surfaceContainerLow, Nav.shape)
                    .innerShadow(Nav.shape, Nav.highlight)
                    .border(Nav.line, colors.outlineVariant, Nav.shape),
            )
            // Simpan posisi dalam satuan tab agar perubahan lebar langsung mengikuti tata letak.
            val gutter = Nav.inset + Nav.line
            val slot = (maxWidth - gutter * 2) / items.size
            Spacer(
                Modifier.offset {
                    val center = gutter.toPx() + (position.value + 0.5f) * slot.toPx()
                    IntOffset((center - Nav.bubble.toPx() / 2).roundToInt(), (Nav.line - Nav.overhang).roundToPx())
                }.size(Nav.bubble)
                    .dropShadow(CircleShape, Nav.glow(colors.primary))
                    .drawBehind {
                        drawCircle(colors.surfaceContainerLow, size.minDimension / 2 + Nav.ring.toPx())
                        drawCircle(colors.primary)
                    },
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = gutter, vertical = Nav.line).selectableGroup()) {
                items.forEachIndexed { index, item ->
                    val active = index == selected
                    NavItem(
                        item, index, active, transition,
                        Modifier.weight(1f).focusRequester(focus[index])
                            .onPreviewKeyEvent { event -> moveFocus(event, index, focus) },
                    ) {
                        if (!active) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        if (!active || item.label == R.string.tab_drive || item.label == R.string.tab_accounts) onSelect(index)
                    }
                }
            }
        }
    }
}

private fun moveFocus(event: KeyEvent, index: Int, focus: List<FocusRequester>): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val next = when (event.key) {
        Key.DirectionLeft -> (index + focus.lastIndex) % focus.size
        Key.DirectionRight -> (index + 1) % focus.size
        Key.MoveHome -> 0
        Key.MoveEnd -> focus.lastIndex
        else -> return false
    }
    return focus[next].requestFocus()
}

@Composable
private fun NavItem(
    item: Slot,
    index: Int,
    active: Boolean,
    transition: Transition<Int>,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val focused by interactions.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (pressed) Nav.pressedScale else 1f, Nav.motion, label = "Tekan")
    val lift by transition.animateFloat({ Nav.motion }, label = "Angkat ikon") {
        if (it == index) 1f else 0f
    }
    val tint by transition.animateFloat({ Nav.tint }, label = "Warna") {
        if (it == index) 1f else 0f
    }
    val path = remember(item) { PathParser().parsePathString(item.path).toPath() }

    Box(
        modifier.selectable(
            selected = active, interactionSource = interactions, indication = null,
            role = Role.Tab, onClick = onClick,
        ),
    ) {
        if (focused) {
            Spacer(Modifier.matchParentSize().padding(Nav.focusInset)
                .border(Nav.focusLine, colors.primary, Nav.focusShape))
        }
        Column(
            Modifier.fillMaxWidth().heightIn(min = Nav.height).padding(top = Nav.iconTop),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Nav.labelGap),
        ) {
            Canvas(Modifier.size(Space.icon).graphicsLayer {
                translationY = -Nav.lift.toPx() * lift
                scaleX = scale
                scaleY = scale
            }) {
                scale(size.width / Nav.viewport, pivot = Offset.Zero) {
                    drawPath(
                        path, lerp(colors.onSurfaceVariant, colors.onPrimary, tint),
                        style = if (active) Nav.selected else Nav.normal,
                    )
                }
            }
            BasicText(
                text = stringResource(item.label),
                style = Nav.label,
                color = ColorProducer { lerp(colors.onSurfaceVariant, colors.primary, tint) },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// Bentuk ikon khusus bilah navigasi pada bidang 24 × 24 sesuai SVG acuan.
private fun Tab.iconPath() = when (this) {
    Tab.HOME -> "M4 10.5 12 4l8 6.5V19a1 1 0 0 1-1 1h-4.5v-5.5h-5V20H5a1 1 0 0 1-1-1z"
    Tab.DRIVE -> "M3.5 7.5A1.5 1.5 0 0 1 5 6h4l2 2.2h8a1.5 1.5 0 0 1 1.5 1.5v8.3a1.5 1.5 0 0 1-1.5 1.5H5a1.5 1.5 0 0 1-1.5-1.5z"
    Tab.UPLOAD -> "M12 16V5m0 0L8 9m4-4 4 4M5 15v3a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-3"
    Tab.TOOLS -> "M5.5 4h3.5a1.5 1.5 0 0 1 1.5 1.5V9a1.5 1.5 0 0 1-1.5 1.5H5.5A1.5 1.5 0 0 1 4 9V5.5A1.5 1.5 0 0 1 5.5 4Z " +
        "M5.5 13.5H9a1.5 1.5 0 0 1 1.5 1.5v3.5A1.5 1.5 0 0 1 9 20H5.5A1.5 1.5 0 0 1 4 18.5V15a1.5 1.5 0 0 1 1.5-1.5Z " +
        "M15 13.5h3.5A1.5 1.5 0 0 1 20 15v3.5a1.5 1.5 0 0 1-1.5 1.5H15a1.5 1.5 0 0 1-1.5-1.5V15a1.5 1.5 0 0 1 1.5-1.5Z " +
        "M16.75 3.5l3.25 3.25-3.25 3.25-3.25-3.25z"
    Tab.ACCOUNTS -> "M15.5 8.5a3.5 3.5 0 1 1-7 0a3.5 3.5 0 1 1 7 0ZM5 19.5c.8-3.4 3.6-5 7-5s6.2 1.6 7 5"
}
