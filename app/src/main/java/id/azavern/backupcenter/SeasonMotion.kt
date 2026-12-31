package id.azavern.backupcenter

import kotlin.math.sin

private const val TAU = 6.2831855f

// Each lap is an integer subdivision of the same loop. Wrapping happens beyond
// both edges so a snowflake, leaf or cloud never jumps inside the visible area.
internal fun seasonTravel(phase: Float, offset: Float, laps: Int, extent: Float, margin: Float): Float =
    ((phase % 1f * laps + offset) % 1f) * (extent + margin * 2f) - margin

internal fun seasonSway(phase: Float, offset: Float, laps: Int): Float =
    sin(TAU * (phase % 1f * laps + offset))

/** Deterministic positions survive resizing without an allocation or random draw per frame. */
internal class FallingItem(index: Int) {
    private val lane = (index * 0.618034f + 0.021f) % 1f
    private val start = (index * 0.414214f + 0.092f) % 1f
    private val depth = (index * 0.732051f + 0.32f) % 1f
    private val speed = 1 + (depth * 3f).toInt()
    private val direction = if (index % 2 == 0) 1f else -1f
    val scale = 0.52f + depth * 0.48f

    fun y(phase: Float, height: Float) = seasonTravel(phase, start, speed, height, 24f)

    fun x(phase: Float, width: Float, wind: Float) = lane * width + wind * scale * (
        seasonSway(phase, start, 2) + 0.3f * seasonSway(phase, lane, 3 + speed)
    )

    fun angle(phase: Float) = 360f * (lane + direction * speed * phase) +
        36f * seasonSway(phase, start, 3 + speed)

    fun tilt(phase: Float) = 0.72f + 0.28f * seasonSway(phase, lane, 4 + speed)
}
