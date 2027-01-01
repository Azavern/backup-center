package id.azavern.backupcenter

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class SeasonScheduleTest {
    @Test fun everyDateInCommonAndLeapYearsSelectsExactlyOneSeason() {
        for (year in listOf(2027, 2028)) {
            val start = LocalDate.of(year, 1, 1)
            for (offset in 0 until start.lengthOfYear()) {
                val date = start.plusDays(offset.toLong())
                val expected = when {
                    date < LocalDate.of(year, 3, 1) -> Season.WINTER
                    date < LocalDate.of(year, 6, 1) -> Season.SPRING
                    date < LocalDate.of(year, 9, 1) -> Season.SUMMER
                    date < LocalDate.of(year, 12, 1) -> Season.FALL
                    else -> Season.WINTER
                }
                assertEquals(date.toString(), expected, SeasonSchedule.CLIMATE.season(date))
                val quarter = (date.monthValue - 1) / 3
                val order = listOf(Season.WINTER, Season.SPRING, Season.SUMMER, Season.FALL)
                assertEquals(date.toString(), order[quarter], SeasonSchedule.INDUSTRY.season(date))
            }
        }
    }

    @Test fun changingScheduleDoesNotOverwriteManualTheme() {
        val date = LocalDate.of(2028, 3, 1)
        val original = Appearance(choice = Style.GLASS, animated = true, custom = true, music = MusicMode.SEASONAL)
        val auto = original.copy(automatic = true)
        assertEquals(Season.SPRING, auto.effective(date).season)
        assertEquals(Style.DEFAULT, auto.effective(date).style)
        assertEquals(ThemeTrack.SPRING, auto.effective(date).track)
        assertEquals(ThemeTrack.WINTER, auto.copy(schedule = SeasonSchedule.INDUSTRY).effective(date).track)
        assertEquals(original, auto.copy(automatic = false).effective(date))
        assertEquals(original.copy(choice = Season.SUMMER), auto.manual(Season.SUMMER).effective(date))
        assertEquals(original, auto.manual(Style.GLASS).effective(date))
        assertTrue(auto.effective(date).animated)
        assertTrue(auto.effective(date).custom)
    }

    @Test fun volumeIsIndependentOfThemeTrackAndShade() {
        val defaults = Appearance()
        assertEquals(25, defaults.musicVolume)
        assertEquals(0.25f, musicGain(defaults.musicVolume), 0f)
        for (v in 0..100) assertEquals(v / 100f, musicGain(v), 0f)
        assertEquals(0f, musicGain(-5), 0f)
        assertEquals(1f, musicGain(120), 0f)
        val seasonal = defaults.copy(musicVolume = 67, music = MusicMode.SEASONAL, automatic = true)
        assertEquals(67, seasonal.effective(LocalDate.of(2028, 3, 1)).musicVolume)
        assertEquals(67, seasonal.copy(music = MusicMode.GENERAL, percent = 18).musicVolume)
        assertEquals(67, seasonal.copy(music = MusicMode.OFF).musicVolume)
        assertEquals(DEFAULT_SHADE, seasonal.percent)
    }

    @Test fun musicFollowsOnlyTheEffectiveSeasonOrTheNeutralOverride() {
        val expected = mapOf(Season.SPRING to ThemeTrack.SPRING, Season.SUMMER to ThemeTrack.SUMMER,
            Season.FALL to ThemeTrack.FALL, Season.WINTER to ThemeTrack.WINTER)
        assertFalse(Appearance().automatic)
        assertNull(Appearance().track)
        for (choice in Style.entries + Season.entries) {
            val options = Appearance(choice = choice)
            assertNull(options.track)
            assertEquals(ThemeTrack.GENERAL, options.copy(music = MusicMode.GENERAL).track)
            val seasonal = options.copy(music = MusicMode.SEASONAL)
            assertEquals(if (choice is Season) expected.getValue(choice) else ThemeTrack.GENERAL, seasonal.track)
            assertEquals(seasonal.track, seasonal.copy(animated = true).track)
        }
    }
}
