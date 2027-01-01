package id.azavern.backupcenter

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val MAX_IMAGE_BYTES = 16 * 1024 * 1024
private const val MAX_SOURCE_SIDE = 16_384
private const val MAX_RESULT_SIDE = 1_920
private const val MAX_RESULT_PIXELS = 2_073_600

internal fun wallpaperSize(width: Int, height: Int): Pair<Int, Int> {
    require(width in 1..MAX_SOURCE_SIDE && height in 1..MAX_SOURCE_SIDE)
    val scale = minOf(
        1.0,
        MAX_RESULT_SIDE.toDouble() / maxOf(width, height),
        sqrt(MAX_RESULT_PIXELS.toDouble() / (width * height)),
    )
    return (width * scale).roundToInt().coerceAtLeast(1) to
        (height * scale).roundToInt().coerceAtLeast(1)
}

internal class AppearanceRepository(context: Context) {
    private val app = context.applicationContext
    private val preferences by lazy { app.getSharedPreferences("appearance", Context.MODE_PRIVATE) }
    private val wallpaper by lazy { File(app.noBackupFilesDir, "wallpaper.webp") }

    fun read(): Appearance {
        val mode = preferences.getString("mode", null)
        val style = preferences.getString("style", null)
        val season = preferences.getString("season", null)
        return Appearance(
            choice = restoreChoice(style, season),
            animated = preferences.getBoolean("animated", false),
            automatic = preferences.getBoolean("automatic", false),
            schedule = SeasonSchedule.entries.firstOrNull { it.name == preferences.getString("schedule", null) }
                ?: SeasonSchedule.CLIMATE,
            music = MusicMode.entries.firstOrNull { it.name == preferences.getString("music", null) }
                ?: MusicMode.OFF,
            musicVolume = preferences.getInt("musicVolume", DEFAULT_MUSIC_VOLUME).coerceIn(0, 100),
            custom = preferences.getBoolean("custom", false),
            mode = ThemeMode.entries.firstOrNull { it.key == mode } ?: ThemeMode.DARK,
            accent = preferences.getInt("accent", MINT_RGB).takeIf { it in 0..0xFFFFFF } ?: MINT_RGB,
            dynamic = preferences.getBoolean("dynamic", false),
            shade = preferences.getBoolean("shade", true),
            percent = preferences.getInt("percent", DEFAULT_SHADE).coerceIn(0, 100),
        )
    }

    fun save(options: Appearance) {
        check(preferences.edit()
            .putString("style", options.style.name)
            .putString("season", options.season?.name)
            .putBoolean("animated", options.animated)
            .putBoolean("automatic", options.automatic)
            .putString("schedule", options.schedule.name)
            .putString("music", options.music.name)
            .putInt("musicVolume", options.musicVolume)
            .putBoolean("custom", options.custom)
            .putString("mode", options.mode.key)
            .putInt("accent", options.accent)
            .putBoolean("dynamic", options.dynamic)
            .putBoolean("shade", options.shade)
            .putInt("percent", options.percent)
            .commit())
    }

    fun hasPicture() = wallpaper.isFile

    fun picture(): Bitmap? = if (hasPicture()) decode(ImageDecoder.createSource(wallpaper)) else null

    fun replace(uri: Uri): Bitmap {
        require(uri.scheme == ContentResolver.SCHEME_CONTENT)
        val bytes = checkNotNull(app.contentResolver.openInputStream(uri)).use { it.boundedImageBytes(MAX_IMAGE_BYTES) }
        val bitmap = decode(ImageDecoder.createSource(ByteBuffer.wrap(bytes)))
        try {
            // Only publish a complete local copy. The selected document is always read-only.
            val staged = File.createTempFile("wallpaper-", ".tmp", app.noBackupFilesDir)
            try {
                staged.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 90, it)) }
                check(staged.renameTo(wallpaper))
            } finally {
                if (staged.exists()) staged.delete()
            }
            return bitmap
        } catch (_: Exception) {
            bitmap.recycle()
            throw Problem(R.string.appearance_write_error)
        }
    }

    fun remove() {
        if (hasPicture() && !wallpaper.delete()) throw Problem(R.string.appearance_remove_error)
    }

    private fun decode(source: ImageDecoder.Source): Bitmap =
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val (width, height) = wallpaperSize(info.size.width, info.size.height)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            decoder.setTargetSize(width, height)
        }
}
