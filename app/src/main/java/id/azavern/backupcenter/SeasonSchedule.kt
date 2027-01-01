package id.azavern.backupcenter

import java.time.LocalDate

internal enum class SeasonSchedule(val label: Int, val months: Int) {
    CLIMATE(R.string.schedule_climate, R.string.schedule_climate_months),
    INDUSTRY(R.string.schedule_industry, R.string.schedule_industry_months);

    fun season(date: LocalDate): Season {
        val month = date.monthValue
        return when (this) {
            CLIMATE -> when (month) {
                in 3..5 -> Season.SPRING
                in 6..8 -> Season.SUMMER
                in 9..11 -> Season.FALL
                else -> Season.WINTER
            }
            INDUSTRY -> when (month) {
                in 1..3 -> Season.WINTER
                in 4..6 -> Season.SPRING
                in 7..9 -> Season.SUMMER
                else -> Season.FALL
            }
        }
    }
}

internal const val DEFAULT_MUSIC_VOLUME = 25
internal fun musicGain(percent: Int): Float = percent.coerceIn(0, 100) / 100f

internal enum class MusicMode(val label: Int) {
    OFF(R.string.music_off), SEASONAL(R.string.music_seasonal), GENERAL(R.string.music_general);

    fun track(season: Season?): ThemeTrack? = when (this) {
        OFF -> null
        GENERAL -> ThemeTrack.GENERAL
        SEASONAL -> when (season) {
            Season.WINTER -> ThemeTrack.WINTER
            Season.SPRING -> ThemeTrack.SPRING
            Season.SUMMER -> ThemeTrack.SUMMER
            Season.FALL -> ThemeTrack.FALL
            null -> ThemeTrack.GENERAL
        }
    }
}

internal enum class ThemeTrack(val resource: Int, val title: Int) {
    GENERAL(R.raw.music_general, R.string.track_general),
    WINTER(R.raw.music_winter, R.string.track_winter),
    SPRING(R.raw.music_spring, R.string.track_spring),
    SUMMER(R.raw.music_summer, R.string.track_summer),
    FALL(R.raw.music_autumn, R.string.track_autumn)
}
