package id.azavern.backupcenter

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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

internal enum class Style(val label: Int, val rgb: Int) {
    DEFAULT(R.string.style_default, MINT_RGB),
    MINIMAL(R.string.style_minimal, 0x90ADF0),
    BRUTAL(R.string.style_brutal, 0xFFDC43),
    GLASS(R.string.style_glass, 0x81D6FF),
    NEU(R.string.style_neu, 0x7398FE),
    SKEU(R.string.style_skeu, 0xE8B576)
}

internal enum class Season(val label: Int, val rgb: Int? = null) {
    NONE(R.string.season_none),
    WINTER(R.string.season_winter, 0x91D9FF),
    SPRING(R.string.season_spring, 0xF8A8CA),
    SUMMER(R.string.season_summer, 0x48DDC8),
    FALL(R.string.season_fall, 0xFFA564)
}

internal data class Appearance(
    val style: Style = Style.DEFAULT,
    val season: Season = Season.NONE,
    val custom: Boolean = false,
    val mode: ThemeMode = ThemeMode.DARK,
    val accent: Int = MINT_RGB,
    val dynamic: Boolean = false,
    val shade: Boolean = true,
    val percent: Int = DEFAULT_SHADE,
) {
    val palette get() = if (custom) accent else season.rgb ?: style.rgb
    val opacity get() = if (shade) percent.coerceIn(0, 100) / 100f else 0f
}

internal fun Int.hexLabel(): String = String.format(Locale.ROOT, "#%06X", this)

private val hexPattern = Regex("[0-9A-Fa-f]{6}")

internal fun parseAccent(value: String): Int? =
    value.trim().removePrefix("#").takeIf(hexPattern::matches)?.toInt(16)

internal data class AppearanceState(
    val options: Appearance = Appearance(),
    val hex: String = options.palette.hexLabel(),
    val picture: Bitmap? = null,
    val hasPicture: Boolean = false,
    val loading: Boolean = true,
    val changingPicture: Boolean = false,
    val error: Int? = null,
) {
    val invalidHex get() = parseAccent(hex) == null
}

internal class AppearanceModel(private val repository: AppearanceRepository) : ViewModel() {
    private val mutable = MutableStateFlow(AppearanceState())
    val state = mutable.asStateFlow()
    private val saves = Channel<Appearance>(Channel.CONFLATED)

    init {
        viewModelScope.launch {
            try {
                val options = withContext(Dispatchers.IO) { repository.read() }
                mutable.value = AppearanceState(options, loading = false)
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

    fun edit(options: Appearance, hex: String = if (options.palette != mutable.value.options.palette)
        options.palette.hexLabel() else mutable.value.hex) {
        val previous = mutable.value
        if (previous.loading) return
        mutable.value = previous.copy(options = options, hex = hex)
        if (options != previous.options) saves.trySend(options)
    }

    fun setAccent(rgb: Int) = edit(mutable.value.options.copy(accent = rgb, custom = true), rgb.hexLabel())

    fun typeHex(text: String) {
        val rgb = parseAccent(text)
        val options = mutable.value.options
        edit(if (rgb == null) options else options.copy(accent = rgb, custom = true), text.take(8))
    }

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
        // Compose may still draw the previous frame. Release the reference without recycling its pixels.
        mutable.update { it.copy(picture = null) }
    }
}
