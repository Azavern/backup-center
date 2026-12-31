package id.azavern.backupcenter

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser

private data class SeasonInk(
    val frost: Color,
    val blossom: Color,
    val sunlight: Color,
    val ocean: Color,
    val maple: Color,
    val russet: Color,
    val cloud: Color,
)

private val nightInk = SeasonInk(
    frost = Color(0x43A4DAFF), blossom = Color(0x43FF9AC3), sunlight = Color(0x45FFCA73),
    ocean = Color(0x3C53DACC), maple = Color(0x55EC6342), russet = Color(0x76D88752),
    cloud = Color(0x2EFFF5DB),
)
private val dayInk = SeasonInk(
    frost = Color(0x42146DAA), blossom = Color(0x44E84685), sunlight = Color(0x58FF9900),
    ocean = Color(0x38008EB3), maple = Color(0x60B43B21), russet = Color(0x65954C28),
    cloud = Color(0xCCFFFFFF),
)

private const val shortEdge = 360f
private const val haloRadius = 170f
private val fineLine = Stroke(1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val snow = Color(0x9CFFFFFF)
private val petalRim = Color(0x69FFA0BF)
private val foamInk = Color(0x80FFFFFF)
private typealias Scene = DrawScope.(width: Float, height: Float, phase: Float) -> Unit

@Composable
internal fun SeasonArt(season: Season, dark: Boolean, modifier: Modifier, phase: State<Float>?) {
    val ink = if (dark) nightInk else dayInk
    val still = remember(season, ink) {
        when (season) {
            Season.WINTER -> ink.winter()
            Season.SPRING -> ink.spring()
            Season.SUMMER -> ink.summer()
            Season.FALL -> ink.fall()
        }
    }
    val weather = remember(season, ink) {
        if (season == Season.SUMMER) ink.seaside() else ink.falling(season)
    }
    Box(modifier) {
        Canvas(Modifier.matchParentSize()) { paintSeason(still, 0f) }
        // Isolate the changing layer so the still artwork and screen content
        // don't have to be recorded again on each frame.
        Canvas(Modifier.matchParentSize().graphicsLayer {}) {
            paintSeason(weather, phase?.value ?: 0f)
        }
    }
}

private fun DrawScope.paintSeason(scene: Scene, phase: Float) {
    val unit = size.minDimension / shortEdge
    if (unit <= 0f) return
    clipRect {
        scale(unit, pivot = Offset.Zero) { scene(size.width / unit, size.height / unit, phase) }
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
    return { w, h, _ ->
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
    return { w, h, _ ->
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
    }
}

private fun SeasonInk.summer(): Scene {
    val glow = sunlight.halo()
    val gull = outline("M-17 -4Q-7 -6 0 3Q5 -6 16 -7")
    return { w, h, _ ->
        place(w - 43f, h * 0.18f) {
            drawCircle(glow, haloRadius, Offset.Zero)
            drawCircle(sunlight, 42f, Offset.Zero)
            drawCircle(sunlight, 52f, Offset.Zero, style = fineLine)
            drawCircle(sunlight, 65f, Offset.Zero, alpha = 0.48f, style = fineLine)
        }
        place(w - 134f, h * 0.18f, -6f) { drawPath(gull, ocean, style = fineLine) }
        place(w - 112f, h * 0.25f, 8f, 0.69f) { drawPath(gull, ocean, style = fineLine) }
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
    return { w, h, _ ->
        fun mapleLeaf(x: Float, y: Float, turn: Float, zoom: Float, color: Color) = place(x, y, turn, zoom) {
            drawPath(leaf, color)
            drawPath(veins, color, style = fineLine)
        }
        place(w, h * 0.17f) { drawCircle(glow, haloRadius, Offset.Zero) }
        place(0f, h * 0.76f) { drawCircle(glow, haloRadius, Offset.Zero) }
        mapleLeaf(w - 29f, h * 0.17f, -34f, 1.3f, maple)
        mapleLeaf(w - 109f, h * 0.09f, 47f, 0.54f, russet)
        mapleLeaf(25f, h * 0.76f, 21f, 1.14f, maple)
        mapleLeaf(91f, h * 0.83f, -67f, 0.5f, russet)
    }
}

private fun SeasonInk.falling(season: Season): Scene {
    val winter = season == Season.WINTER
    val spring = season == Season.SPRING
    val items = Array(if (winter) 48 else 21) { FallingItem(it) }
    val wind = if (winter) 11f else 24f
    val shape = when {
        winter -> outline("M0 -7V7M-6 -3.46L6 3.46M-6 3.46L6 -3.46")
        spring -> outline("M0 10C-5 6 -9 -8 -2 -10L0 -7L2 -10C9 -8 5 6 0 10Z")
        else -> outline("M0 11Q-9 6 -7 -5L-5 -3Q-4 -10 0 -14Q6 -8 5 -2L8 -4Q9 7 0 11Z")
    }
    val vein = if (spring) outline("M0 10Q7 2 3 -9Q3 2 0 10Z")
        else outline("M-2 15Q3 5 0 -10M1 4L-4 -1M1 1L5 -2")
    return { w, h, phase ->
        items.forEachIndexed { i, item ->
            val x = item.x(phase, w, wind)
            val y = item.y(phase, h)
            if (winter && i % 6 != 0) {
                val point = Offset(x, y)
                drawCircle(frost, item.scale * 3.3f, point)
                drawCircle(snow, item.scale * 2.1f, point, alpha = item.scale)
            } else {
                place(x, y, item.angle(phase), item.scale) {
                    if (winter) {
                        drawCircle(frost, 7f, Offset.Zero, alpha = 0.48f)
                        drawPath(shape, snow, style = fineLine)
                    } else {
                        val ink = if (spring) blossom else if (i % 2 == 0) russet else maple
                        scale(item.tilt(phase), 1f, Offset.Zero) {
                            drawPath(shape, ink)
                            if (spring) drawPath(vein, petalRim)
                            else drawPath(vein, russet, style = fineLine)
                        }
                    }
                }
            }
        }
    }
}

// A repeating crest with matching positions and tangents at either end.
// Extra periods extend beyond both edges as the current travels horizontally.
private fun surf(period: Float, amplitude: Float) = Path().apply {
    moveTo(-period, 0f)
    repeat(6) { i ->
        val x = (i - 1) * period
        cubicTo(x + period / 6, -amplitude, x + period / 3, -amplitude, x + period / 2, 0f)
        cubicTo(x + 2 * period / 3, amplitude, x + 5 * period / 6, amplitude, x + period, 0f)
    }
    lineTo(5 * period, 160f)
    lineTo(-period, 160f)
    close()
}

private fun SeasonInk.seaside(): Scene {
    val puff = outline("M-53 7C-56 -5 -44 -11 -35 -9C-32 -31 -5 -37 6 -18" +
        "C19 -24 29 -16 31 -7C42 -10 55 -4 53 7Q0 13 -53 7Z")
    val distant = surf(180f, 15f)
    val near = surf(120f, 10f)
    return { w, h, phase ->
        fun cloudBank(start: Float, altitude: Float, scale: Float, laps: Int) {
            val x = seasonTravel(phase, start, laps, w, 70f)
            val y = altitude * h + 4f * seasonSway(phase, start, 2)
            place(x, y, factor = scale) {
                drawPath(puff, ocean, alpha = 0.38f)
                place(0f, -3f) { drawPath(puff, cloud) }
            }
        }
        cloudBank(0.22f, 0.12f, 0.72f, 1)
        cloudBank(0.84f, 0.22f, 1.18f, 2)
        cloudBank(0.11f, 0.34f, 0.93f, 1)
        withTransform({
            translate(top = h * 0.77f)
            scale(w / shortEdge, h * 0.23f / 110f, Offset.Zero)
        }) {
            place(-180f * ((phase * 3) % 1f), 4f * seasonSway(phase, 0f, 4)) {
                drawPath(distant, ocean, alpha = 0.62f)
                drawPath(distant, foamInk, alpha = 0.4f, style = fineLine)
            }
            place(-120f * ((phase * 5) % 1f), 17f + 6f * seasonSway(phase, 0.3f, 4)) {
                drawPath(near, ocean, alpha = 0.75f)
                drawPath(near, foamInk, style = fineLine)
                place(0f, 5f) { drawPath(near, foamInk, alpha = 0.42f, style = fineLine) }
            }
        }
    }
}
