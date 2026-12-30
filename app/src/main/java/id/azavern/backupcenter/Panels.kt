package id.azavern.backupcenter

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.innerShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

internal val LocalStyle = staticCompositionLocalOf { Style.DEFAULT }

private object Relief {
    val fine = 1.dp
    val bold = 2.dp
    val square = RoundedCornerShape(3.dp)
    val offset = DpOffset(Space.xxs, Space.xxs)
    val gleam = DpOffset(-Space.xxs, -Space.xxs)
    val depth = DpOffset(0.dp, 3.dp)
    val metal = Color(0xFF8C785C)
    val steel = Color(0xFF596D94)
    val lilac = Color(0xFFB086FF)
}

internal fun Shapes.styled(style: Style): Shapes = when (style) {
    Style.BRUTAL -> Shapes(Relief.square, Relief.square, Relief.square, Relief.square, Relief.square)
    Style.MINIMAL -> copy(medium = small, large = small, extraLarge = medium)
    Style.NEU -> copy(medium = large, large = extraLarge, extraLarge = RoundedCornerShape(Space.xl))
    Style.SKEU -> copy(extraLarge = large)
    else -> this
}

@Composable
internal fun GlassLight(modifier: Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    Spacer(modifier.drawBehind {
        fun light(x: Float, y: Float, color: Color) {
            val center = Offset(size.width * x, size.height * y)
            val radius = size.minDimension * 0.64f
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.28f), Color.Transparent),
                center, radius), radius, center)
        }
        light(0.9f, 0.14f, primary)
        light(0.07f, 0.65f, Relief.lilac)
    })
}

@Composable
internal fun Modifier.styledPanel(shape: Shape, fill: Color): Modifier {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.4f
    val light = Color.White
    val shade = Color.Black
    return when (LocalStyle.current) {
        Style.DEFAULT -> background(fill, shape)
        Style.MINIMAL -> background(fill, shape).border(Relief.fine, colors.outlineVariant, shape)
        Style.BRUTAL -> dropShadow(shape, Shadow(0.dp, colors.onSurface, offset = Relief.offset))
            .background(fill, shape).border(Relief.bold, colors.onSurface, shape)
        Style.GLASS -> background(Brush.linearGradient(listOf(
            fill.copy(alpha = 0.88f), fill.copy(alpha = 0.52f), fill.copy(alpha = 0.76f))), shape)
            .background(Brush.linearGradient(listOf(light.copy(alpha = if (dark) 0.08f else 0.34f),
                Color.Transparent, colors.primary.copy(alpha = 0.05f))), shape)
            .border(Relief.fine, Brush.linearGradient(listOf(light.copy(alpha = 0.52f),
                colors.outlineVariant.copy(alpha = 0.38f), colors.primary.copy(alpha = 0.36f))), shape)
        Style.NEU -> dropShadow(shape, Shadow(Space.xs, light.copy(alpha = if (dark) 0.08f else 0.96f),
            offset = Relief.gleam))
            .dropShadow(shape, Shadow(Space.xs, if (dark) shade.copy(alpha = 0.5f) else Relief.steel.copy(alpha = 0.32f),
                offset = Relief.offset))
            .background(fill, shape)
        Style.SKEU -> dropShadow(shape, Shadow(Space.xxs, shade.copy(alpha = 0.42f), offset = Relief.depth))
            .background(fill, shape)
            .background(Brush.verticalGradient(listOf(light.copy(alpha = 0.13f),
                Relief.metal.copy(alpha = 0.08f), Color.Transparent, shade.copy(alpha = 0.1f))), shape)
            .border(Relief.fine, Relief.metal.copy(alpha = 0.55f), shape)
            .innerShadow(shape, Shadow(Relief.bold, light.copy(alpha = 0.36f), offset = Relief.depth))
            .innerShadow(shape, Shadow(Space.xxs, shade.copy(alpha = 0.26f), offset = DpOffset(0.dp, -Relief.depth.y)))
    }.clip(shape)
}

@Composable
internal fun Panel(
    modifier: Modifier = Modifier, shape: Shape = MaterialTheme.shapes.large,
    fill: Color = MaterialTheme.colorScheme.surfaceContainer,
    outline: Boolean = false, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit
) {
    val frame = if (outline && LocalStyle.current == Style.DEFAULT)
        Modifier.border(androidx.compose.ui.unit.Dp.Hairline, MaterialTheme.colorScheme.outlineVariant, shape)
    else Modifier
    val interact = if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick)
    androidx.compose.runtime.CompositionLocalProvider(LocalContentColor provides contentColorFor(fill)) {
        Column(modifier.styledPanel(shape, fill).then(frame).then(interact), content = content)
    }
}
