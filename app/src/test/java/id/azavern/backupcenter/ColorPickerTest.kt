package id.azavern.backupcenter

import org.junit.Assert.assertEquals
import org.junit.Test

class ColorPickerTest {
    @Test fun movingAcrossTheSpectrumAndNeutralAxisKeepsTheExactRgb() {
        val channels = listOf(0, 1, 17, 64, 127, 128, 200, 254, 255)
        for (r in channels) for (g in channels) for (b in channels) {
            val rgb = (r shl 16) or (g shl 8) or b
            val tone = PickerTone.from(rgb)
            assertEquals(rgb, tone.rgb)
            assertEquals(rgb, parseAccent(tone.rgb.hexLabel()))
        }
        assertEquals(MINT_RGB, PickerTone.from(MINT_RGB).rgb)
    }

    @Test fun coordinatesClampAtFieldEdgesAndInvertTheVerticalAxis() {
        val green = PickerTone.from(0x00FF00)
        assertEquals(120f, green.hue, 0f)
        assertEquals(0xFFFFFF, green.at(-1f, -1f).rgb)
        assertEquals(0x00FF00, green.at(1.8f, 0f).rgb)
        assertEquals(0x000000, green.at(1f, 2f).rgb)
        assertEquals(0x008000, green.at(1f, 0.5f).rgb)
        assertEquals(0xFF0000, green.copy(hue = 360f).rgb)
    }

    @Test fun neutralHexValuesRetainHueWhenResaturating() {
        for (neutral in listOf(0, 0x868686, 0xFFFFFF)) {
            val gray = PickerTone.from(neutral, priorHue = 240f)
            assertEquals(neutral, gray.rgb)
            assertEquals(0x0000FF, gray.at(1f, 0f).rgb)
        }
    }
}
