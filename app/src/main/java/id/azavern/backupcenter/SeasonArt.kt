package id.azavern.backupcenter

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser

private data class SeasonInk(
    val frost: Color,
    val blossom: Color,
    val sunlight: Color,
    val ocean: Color,
    val maple: Color,
)

private val nightInk = SeasonInk(
    frost = Color(0x43A4DAFF), blossom = Color(0x43FF9AC3), sunlight = Color(0x45FFCA73),
    ocean = Color(0x3C53DACC), maple = Color(0x50FF7752),
)
private val dayInk = SeasonInk(
    frost = Color(0x42146DAA), blossom = Color(0x44E84685), sunlight = Color(0x58FF9900),
    ocean = Color(0x38008EB3), maple = Color(0x48D44819),
)

private const val shortEdge = 360f
private const val haloRadius = 170f
private val fineLine = Stroke(1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private typealias Scene = DrawScope.(width: Float, height: Float) -> Unit

@Composable
internal fun SeasonArt(season: Season, dark: Boolean, modifier: Modifier) {
    val scene = remember(season, dark) {
        val ink = if (dark) nightInk else dayInk
        when (season) {
            Season.NONE -> null
            Season.WINTER -> ink.winter()
            Season.SPRING -> ink.spring()
            Season.SUMMER -> ink.summer()
            Season.FALL -> ink.fall()
        }
    } ?: return
    Canvas(modifier) {
        val unit = size.minDimension / shortEdge
        if (unit <= 0f) return@Canvas
        // Skala seragam menjaga siluet saat diputar, termasuk di pratinjau tema.
        clipRect {
            scale(unit, pivot = Offset.Zero) { scene(size.width / unit, size.height / unit) }
        }
    }
}

private fun outline(data: String) = PathParser().parsePathString(data).toPath()

private fun Color.halo() = Brush.radialGradient(
    listOf(copy(alpha = alpha * 0.48f), copy(alpha = 0f)), center = Offset.Zero, radius = haloRadius,
)

private inline fun DrawScope.place(
    x: Float, y: Float, angle: Float = 0f, factor: Float = 1f, draw: DrawScope.() -> Unit,
) = withTransform({
    translate(x, y)
    rotate(angle, Offset.Zero)
    scale(factor, factor, Offset.Zero)
}, draw)

private fun SeasonInk.winter(): Scene {
    val glow = frost.halo()
    val branch = outline("M0 -7V-48 M-9 -44L0 -35 9 -44 M-14 -33L0 -19 14 -33 M0 -12L10.39 -6")
    val sparkle = outline("M0 -9 Q1 -1 7 0 Q1 1 0 9 Q-1 1 -7 0 Q-1 -1 0 -9Z")
    return { w, h ->
        fun flake(x: Float, y: Float, turn: Float, zoom: Float) = place(x, y, turn, zoom) {
            repeat(6) {
                rotate(it * 60f, Offset.Zero) { drawPath(branch, frost, style = fineLine) }
            }
        }
        place(w, h * 0.16f) { drawCircle(glow, haloRadius, Offset.Zero) }
        place(0f, h * 0.76f) { drawCircle(glow, haloRadius, Offset.Zero) }
        flake(w - 28f, h * 0.16f, 13f, 1.22f)
        flake(w - 113f, h * 0.1f, -6f, 0.47f)
        flake(8f, h * 0.32f, 22f, 0.61f)
        flake(w - 11f, h * 0.54f, -11f, 0.68f)
        flake(35f, h * 0.76f, -17f, 1.06f)
        flake(104f, h * 0.88f, 7f, 0.42f)
        place(w - 84f, h * 0.29f) { drawPath(sparkle, frost) }
        place(17f, h * 0.59f) { drawPath(sparkle, frost) }
        place(w - 25f, h * 0.81f) { drawPath(sparkle, frost) }
    }
}

private fun SeasonInk.spring(): Scene {
    val glow = blossom.halo()
    val petal = outline("M0 0C-11 -11 -19 -34 -4 -40L0 -35L4 -40C19 -34 11 -11 0 0Z")
    val filament = outline("M0 -4L-3 -15M0 -4L3 -12")
    return { w, h ->
        fun flower(x: Float, y: Float, turn: Float, zoom: Float) = place(x, y, turn, zoom) {
            repeat(5) {
                rotate(it * 72f, Offset.Zero) {
                    drawPath(petal, blossom)
                    drawPath(filament, blossom, style = fineLine)
                    drawCircle(sunlight, 1.8f, Offset(-3f, -15f))
                }
            }
            drawCircle(sunlight, 4f, Offset.Zero)
        }
        place(w, h * 0.15f) { drawCircle(glow, haloRadius, Offset.Zero) }
        place(0f, h * 0.79f) { drawCircle(glow, haloRadius, Offset.Zero) }
        flower(w - 17f, h * 0.16f, -16f, 1.45f)
        flower(w - 89f, h * 0.09f, 7f, 0.7f)
        flower(18f, h * 0.77f, 15f, 1.2f)
        flower(81f, h * 0.84f, -8f, 0.6f)
        place(w - 87f, h * 0.25f, 58f, 0.57f) { drawPath(petal, blossom) }
        place(w - 33f, h * 0.39f, 126f, 0.43f) { drawPath(petal, blossom) }
        place(7f, h * 0.32f, 72f, 0.56f) { drawPath(petal, blossom) }
        place(22f, h * 0.58f, -36f, 0.64f) { drawPath(petal, blossom) }
        place(w - 6f, h * 0.73f, -59f, 0.81f) { drawPath(petal, blossom) }
    }
}

private fun SeasonInk.summer(): Scene {
    val glow = sunlight.halo()
    val gull = outline("M-17 -4Q-7 -6 0 3Q5 -6 16 -7")
    val tide = outline("M0 14C100 -19 193 103 360 31V160H0Z")
    val swell = outline("M0 59C135 118 211 -4 360 64V160H0Z")
    val foam = outline("M0 49C135 108 211 -14 360 54M0 33Q35 23 81 39")
    return { w, h ->
        place(w - 43f, h * 0.18f) {
            drawCircle(glow, haloRadius, Offset.Zero)
            drawCircle(sunlight, 42f, Offset.Zero)
            drawCircle(sunlight, 52f, Offset.Zero, style = fineLine)
            drawCircle(sunlight, 65f, Offset.Zero, alpha = 0.48f, style = fineLine)
        }
        place(w - 134f, h * 0.18f, -6f) { drawPath(gull, ocean, style = fineLine) }
        place(w - 112f, h * 0.25f, 8f, 0.69f) { drawPath(gull, ocean, style = fineLine) }
        withTransform({
            translate(top = h * 0.69f)
            scale(w / shortEdge, h * 0.31f / 160f, Offset.Zero)
        }) {
            drawPath(tide, ocean, alpha = 0.46f)
            drawPath(swell, ocean, alpha = 0.59f)
            drawPath(foam, ocean, alpha = 0.7f, style = fineLine)
        }
    }
}

private fun SeasonInk.fall(): Scene {
    val glow = maple.halo()
    val leaf = outline(
        "M0 -46L6 -28L12 -32L9 -9L26 -26L26 -19L42 -23L31 -10L38 -9L16 4L42 6L35 12L40 19" +
            "L18 17L18 23L0 14L-18 23L-18 17L-40 19L-35 12L-42 6L-16 4L-38 -9L-31 -10" +
            "L-42 -23L-26 -19L-26 -26L-9 -9L-12 -32L-6 -28Z"
    )
    val veins = outline("M-6 42Q1 32 0 7V-30M-27 -13L0 7L27 -13M-26 12L0 7L26 12")
    return { w, h ->
        fun mapleLeaf(x: Float, y: Float, turn: Float, zoom: Float, color: Color) = place(x, y, turn, zoom) {
            drawPath(leaf, color)
            drawPath(veins, color, style = fineLine)
        }
        place(w, h * 0.17f) { drawCircle(glow, haloRadius, Offset.Zero) }
        place(0f, h * 0.76f) { drawCircle(glow, haloRadius, Offset.Zero) }
        mapleLeaf(w - 29f, h * 0.17f, -34f, 1.3f, maple)
        mapleLeaf(w - 109f, h * 0.09f, 47f, 0.54f, sunlight)
        mapleLeaf(8f, h * 0.31f, 32f, 0.62f, sunlight)
        mapleLeaf(w - 13f, h * 0.52f, 126f, 0.74f, maple)
        mapleLeaf(25f, h * 0.76f, 21f, 1.14f, maple)
        mapleLeaf(91f, h * 0.83f, -67f, 0.5f, sunlight)
        mapleLeaf(w - 27f, h * 0.88f, -15f, 0.44f, sunlight)
    }
}
