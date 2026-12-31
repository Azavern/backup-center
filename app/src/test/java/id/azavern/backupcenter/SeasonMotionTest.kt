package id.azavern.backupcenter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeasonMotionTest {
    @Test fun loopClosesAtSamePositionSizeAndRotation() {
        repeat(48) { i ->
            val item = FallingItem(i)
            assertEquals(item.x(0f, 360f, 24f), item.x(1f, 360f, 24f), 0.001f)
            assertEquals(item.y(0f, 800f), item.y(1f, 800f), 0.001f)
            assertEquals(item.tilt(0f), item.tilt(1f), 0.001f)
            val turns = (item.angle(1f) - item.angle(0f)) / 360f
            assertEquals(kotlin.math.round(turns), turns, 0.001f)
        }
    }

    @Test fun flakesPetalsAndLeavesWrapOutsideBothOrientations() {
        for (height in listOf(360f, 800f)) repeat(48) { i ->
            val item = FallingItem(i)
            var previous = item.y(0f, height)
            var wraps = 0
            for (step in 1..900) {
                val next = item.y(step / 900f, height)
                if (next < previous) {
                    assertTrue(previous > height + 16f)
                    assertTrue(next < -16f)
                    wraps++
                }
                previous = next
            }
            assertTrue(wraps in 1..3)
        }
    }

    @Test fun cloudsTravelLeftToRightAndReenterBeyondTheEdge() {
        for (width in listOf(360f, 800f)) for (laps in 1..2) {
            val first = seasonTravel(0f, 0.84f, laps, width, 70f)
            var previous = first
            var wraps = 0
            for (step in 1..900) {
                val next = seasonTravel(step / 900f, 0.84f, laps, width, 70f)
                if (next < previous) {
                    assertTrue(previous > width + 64f)
                    assertTrue(next < -64f)
                    wraps++
                }
                previous = next
            }
            assertEquals(laps, wraps)
            assertEquals(first, previous, 0.001f)
        }
    }
}
