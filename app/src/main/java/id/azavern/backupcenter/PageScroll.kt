package id.azavern.backupcenter

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer

@Composable
internal fun PageList(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: LazyListScope.() -> Unit,
) {
    LazyColumn(
        modifier = modifier.scrollEdges(state),
        state = state,
        contentPadding = contentPadding,
        verticalArrangement = verticalArrangement,
        horizontalAlignment = horizontalAlignment,
        content = content,
    )
}

@Composable
internal fun Modifier.pageScroll(): Modifier {
    val state = rememberScrollState()
    return scrollEdges(state).verticalScroll(state)
}

// Only fade content that continues offscreen. Never paint over the wallpaper or fixed controls.
private fun Modifier.scrollEdges(state: ScrollableState): Modifier = graphicsLayer {
    compositingStrategy = if (state.canScrollBackward || state.canScrollForward)
        CompositingStrategy.Offscreen else CompositingStrategy.Auto
}.drawWithCache {
    val height = minOf(Space.lg.toPx(), size.height / 8f)
    val edge = Size(size.width, height)
    val bottom = Offset(0f, size.height - height)
    // DstOut reads only the alpha of the mask.
    val mask = listOf(Color.Black, Color.Transparent)
    val above = Brush.verticalGradient(mask, endY = height)
    val below = Brush.verticalGradient(mask.asReversed(), startY = bottom.y, endY = size.height)
    onDrawWithContent {
        drawContent()
        if (height > 0f && state.canScrollBackward) {
            drawRect(above, size = edge, blendMode = BlendMode.DstOut)
        }
        if (height > 0f && state.canScrollForward) {
            drawRect(below, topLeft = bottom, size = edge, blendMode = BlendMode.DstOut)
        }
    }
}
