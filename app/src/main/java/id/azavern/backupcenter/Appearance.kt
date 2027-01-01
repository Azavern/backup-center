package id.azavern.backupcenter

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val MINT_RGB = 0x6CE0BD
internal const val DEFAULT_SHADE = 30

internal enum class ThemeMode(val key: String, val label: Int) {
    SYSTEM("system", R.string.appearance_system),
    LIGHT("light", R.string.appearance_light),
    DARK("dark", R.string.appearance_dark),
    AMOLED("amoled", R.string.appearance_amoled);

    fun dark(systemDark: Boolean) = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK, AMOLED -> true
    }
}

internal sealed interface ThemeChoice {
    val label: Int
    val rgb: Int
}

internal enum class Style(override val label: Int, override val rgb: Int) : ThemeChoice {
    DEFAULT(R.string.style_default, MINT_RGB),
    MINIMAL(R.string.style_minimal, 0x90ADF0),
    BRUTAL(R.string.style_brutal, 0xFFDC43),
    GLASS(R.string.style_glass, 0x81D6FF),
    NEU(R.string.style_neu, 0x7398FE),
    SKEU(R.string.style_skeu, 0xE8B576)
}

internal enum class Season(override val label: Int, override val rgb: Int) : ThemeChoice {
    WINTER(R.string.season_winter, 0x91D9FF),
    SPRING(R.string.season_spring, 0xF8A8CA),
    SUMMER(R.string.season_summer, 0x48DDC8),
    FALL(R.string.season_fall, 0xFFA564)
}

// Code 8 allowed two selections. Keep the season that already determined its palette.
internal fun restoreChoice(style: String?, season: String?): ThemeChoice =
    Season.entries.firstOrNull { it.name == season } ?:
    Style.entries.firstOrNull { it.name == style } ?: Style.DEFAULT

internal data class Appearance(
    val choice: ThemeChoice = Style.DEFAULT,
    val animated: Boolean = false,
    val automatic: Boolean = false,
    val schedule: SeasonSchedule = SeasonSchedule.CLIMATE,
    val music: MusicMode = MusicMode.OFF,
    val musicVolume: Int = DEFAULT_MUSIC_VOLUME,
    val custom: Boolean = false,
    val mode: ThemeMode = ThemeMode.DARK,
    val accent: Int = MINT_RGB,
    val dynamic: Boolean = false,
    val shade: Boolean = true,
    val percent: Int = DEFAULT_SHADE,
) {
    fun manual(choice: ThemeChoice) = copy(choice = choice, automatic = false)
    fun effective(date: LocalDate) = if (automatic) copy(choice = schedule.season(date)) else this
    val track get() = music.track(season)
    val style get() = choice as? Style ?: Style.DEFAULT
    val season get() = choice as? Season
    val palette get() = if (custom) accent else choice.rgb
    val opacity get() = if (shade) percent.coerceIn(0, 100) / 100f else 0f
}

internal fun Int.hexLabel(): String = String.format(Locale.ROOT, "#%06X", this)

private val hexPattern = Regex("[0-9A-Fa-f]{6}")

internal fun parseAccent(value: String): Int? =
    value.trim().removePrefix("#").takeIf(hexPattern::matches)?.toInt(16)

internal data class AppearanceState(
    val options: Appearance = Appearance(),
    val picture: Bitmap? = null,
    val hasPicture: Boolean = false,
    val loading: Boolean = true,
    val changingPicture: Boolean = false,
    val error: Int? = null,
    val date: LocalDate = LocalDate.now(),
) {
    val effective get() = options.effective(date)
}

internal class AppearanceModel(
    private val repository: AppearanceRepository,
    private val player: ThemePlayer,
) : ViewModel() {
    private var active = false
    private val mutable = MutableStateFlow(AppearanceState())
    val state = mutable.asStateFlow()
    private val saves = Channel<Appearance>(Channel.CONFLATED)

    init {
        viewModelScope.launch {
            try {
                val options = withContext(Dispatchers.IO) { repository.read() }
                mutable.update { it.copy(options = options, loading = false) }
                syncMusic()
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                mutable.update { it.copy(loading = false, error = R.string.appearance_read_error) }
            }
            changePicture { repository.picture() }
        }
        viewModelScope.launch {
            for (options in saves) {
                try {
                    withContext(Dispatchers.IO) { repository.save(options) }
                } catch (failure: Exception) {
                    if (failure is CancellationException) throw failure
                    mutable.update { it.copy(error = R.string.appearance_write_error) }
                }
            }
        }
    }

    fun edit(options: Appearance) {
        val previous = mutable.value
        if (previous.loading) return
        mutable.value = previous.copy(options = options)
        if (options != previous.options) {
            saves.trySend(options)
            syncMusic()
        }
    }

    fun refreshDate() {
        mutable.update { it.copy(date = LocalDate.now()) }
        syncMusic()
    }

    fun setActive(value: Boolean) {
        active = value
        if (active) refreshDate() else syncMusic()
    }

    private fun syncMusic() {
        val options = mutable.value.effective
        player.select(if (active) options.track else null, options.musicVolume) {
            mutable.update { it.copy(error = R.string.music_error) }
        }
    }

    fun setAccent(rgb: Int) = edit(mutable.value.options.copy(accent = rgb, custom = true))

    fun setPicture(uri: Uri) = changePicture { repository.replace(uri) }

    fun clearPicture() = changePicture {
        repository.remove()
        null
    }

    private fun changePicture(action: () -> Bitmap?) {
        if (mutable.value.changingPicture) return
        mutable.update { it.copy(changingPicture = true) }
        viewModelScope.launch {
            try {
                val picture = withContext(Dispatchers.IO) { action() }
                mutable.update { it.copy(picture = picture, hasPicture = picture != null, changingPicture = false) }
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                val message = (failure as? Problem)?.messageId ?: R.string.appearance_picture_error
                val exists = withContext(Dispatchers.IO) { repository.hasPicture() }
                mutable.update { it.copy(changingPicture = false, hasPicture = exists, error = message) }
            }
        }
    }

    fun dismissError() = mutable.update { it.copy(error = null) }

    override fun onCleared() {
        player.close()
        // Compose may still draw the previous frame. Release the reference without recycling its pixels.
        mutable.update { it.copy(picture = null) }
    }
}
