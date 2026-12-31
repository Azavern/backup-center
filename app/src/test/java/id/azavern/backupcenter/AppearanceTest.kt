package id.azavern.backupcenter

import org.junit.Assert.*
import org.junit.Test

class AppearanceTest {
    @Test fun defaultAndSeasonalPaletteKeepExplicitChoices() {
        val original = Appearance()
        assertEquals(ThemeMode.DARK, original.mode)
        assertEquals(Style.DEFAULT, original.style)
        assertNull(original.season)
        assertFalse(original.animated)
        assertEquals(MINT_RGB, original.palette)
        assertEquals(0.30f, original.opacity, 0.001f)
        assertEquals(0f, original.copy(shade = false).opacity, 0f)
        assertEquals(1f, original.copy(percent = 123).opacity, 0f)
        assertEquals(6, Style.entries.size)
        assertEquals(4, Season.entries.size)
        for (choice in Style.entries + Season.entries) {
            val options = original.copy(choice = choice, animated = true)
            assertEquals(choice.rgb, options.palette)
            assertEquals(0xABCDE0, options.copy(custom = true, accent = 0xABCDE0).palette)
            assertEquals(choice, restoreChoice(options.style.name, options.season?.name))
        }
    }

    @Test fun seasonsAndStylesAreExclusiveAndMigrateWithoutChangingOtherOptions() {
        assertEquals(Style.DEFAULT, restoreChoice("unknown", "unknown"))
        val base = Appearance(animated = true, custom = true, accent = 0x5FA09C, shade = false, percent = 25)
        for (style in Style.entries) {
            assertEquals(style, restoreChoice(style.name, "NONE"))
            for (season in Season.entries) {
                val migrated = base.copy(choice = restoreChoice(style.name, season.name))
                assertEquals(Style.DEFAULT, migrated.style)
                assertEquals(season, migrated.season)
                val switched = migrated.copy(choice = style)
                assertNull(switched.season)
                assertEquals(base.copy(choice = style), switched)
                assertEquals(migrated, switched.copy(choice = season))
            }
        }
    }

    @Test fun validHexPreservesLeadingZeros() {
        assertEquals(0x000abc, parseAccent(" #000abc "))
        assertEquals("#000ABC", 0xABC.hexLabel())
        assertEquals(0, parseAccent("000000"))
        assertEquals(0xFFFFFF, parseAccent("#FFFFFF"))
        for (bad in listOf("", "#FFFF", "#FFFFFF00", "#-11234", "ZZ1122")) assertNull(parseAccent(bad))
    }

    @Test fun wallpaperSizeLimitsMemoryWithoutUpscaling() {
        assertEquals(800 to 600, wallpaperSize(800, 600))
        assertEquals(1080 to 1920, wallpaperSize(2160, 3840))
        assertEquals(1440 to 1440, wallpaperSize(3000, 3000))
        assertEquals(1920 to 1, wallpaperSize(16000, 1))
        assertThrows(IllegalArgumentException::class.java) { wallpaperSize(0, 12) }
        assertThrows(IllegalArgumentException::class.java) { wallpaperSize(1, 16400) }
    }
}
