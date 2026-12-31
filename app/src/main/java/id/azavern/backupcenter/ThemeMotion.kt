package id.azavern.backupcenter

import android.animation.ValueAnimator
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlin.math.cos
import kotlin.math.sin

private const val CYCLE_MS = 30_000
private const val TAU = 6.2831855f
private val Lilac = Color(0xFFB086FF)
private val Brass = Color(0xFFDEA266)

@Composable
internal fun rememberThemePhase(enabled: Boolean): State<Float>? {
    if (!enabled) return null
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (lifecycle != Lifecycle.State.RESUMED || !ValueAnimator.areAnimatorsEnabled()) return null
    return rememberInfiniteTransition(label = "background").animateFloat(
        0f, 1f, infiniteRepeatable(tween(CYCLE_MS, easing = LinearEasing)), label = "phase"
    )
}

/** Only this layer observes frame changes. Text, controls and wallpaper remain still. */
@Composable
internal fun StyleLight(style: Style, phase: State<Float>?, modifier: Modifier) {
    if (phase == null && style != Style.GLASS) return
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.tertiary
    Spacer(modifier.graphicsLayer {}.drawWithCache {
        val edge = size.minDimension
        val radius = (edge * 0.64f).coerceAtLeast(1f)
        fun glow(color: Color) = Brush.radialGradient(
            listOf(color, color.copy(alpha = 0f)), Offset.Zero, radius
        )
        val key = glow(primary)
        val fill = glow(if (style == Style.GLASS) Lilac else secondary)
        val reflection = glow(if (style == Style.SKEU) Brass else Color.White)
        val stroke = Stroke(edge * 0.007f)
        onDrawBehind {
            val t = (phase?.value ?: 0f) * TAU
            val drift = sin(t)
            val rise = cos(t)
            fun light(brush: Brush, x: Float, y: Float, opacity: Float) {
                translate(size.width * x, size.height * y) {
                    drawCircle(brush, radius, Offset.Zero, alpha = opacity)
                }
            }
            when (style) {
                Style.GLASS -> {
                    light(key, 0.68f + 0.22f * rise, 0.32f + 0.24f * sin(t * 2f), 0.28f)
                    light(fill, 0.27f - 0.2f * rise, 0.65f + 0.26f * drift, 0.28f)
                    light(key, 0.5f + 0.35f * drift, 1f - 0.14f * rise, 0.16f)
                }
                Style.BRUTAL -> {
                    // Sharp, offset shapes track the outer margins.
                    repeat(3) { i ->
                        val r = edge * (0.09f + i * 0.05f)
                        drawCircle(primary, r, Offset(size.width, size.height * (0.26f + 0.16f * drift)),
                            alpha = 0.19f, style = stroke)
                        drawCircle(secondary, r, Offset(0f, size.height * (0.71f + 0.18f * rise)),
                            alpha = 0.14f, style = stroke)
                    }
                }
                Style.NEU -> {
                    light(reflection, 0.21f + drift * 0.27f, 0.25f + rise * 0.22f, 0.09f)
                    light(key, 0.81f - drift * 0.26f, 0.7f - rise * 0.26f, 0.14f)
                }
                Style.SKEU -> {
                    light(reflection, 0.5f + 0.66f * drift, 0.5f + 0.48f * rise, 0.19f)
                    light(key, 0.5f - 0.5f * drift, 0.5f - 0.48f * rise, 0.1f)
                }
                Style.MINIMAL -> light(key, 0.5f + 0.55f * drift, 0.5f + 0.48f * rise, 0.09f)
                Style.DEFAULT -> {
                    light(key, 0.5f + drift * 0.45f, 0.35f + 0.3f * rise, 0.13f)
                    light(fill, 0.5f - drift * 0.48f, 0.76f - 0.21f * rise, 0.1f)
                }
            }
        }
    })
}
