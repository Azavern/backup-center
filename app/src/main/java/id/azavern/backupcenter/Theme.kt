package id.azavern.backupcenter

import android.graphics.Bitmap
import android.view.WindowInsetsController
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

object Space {
    val xxs = 4.dp
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 24.dp
    val xl = 32.dp
    val pageWidth = 760.dp
    val minTarget = 48.dp
    val icon = 24.dp
    val avatar = 40.dp
    val emblem = 80.dp
    val readingWidth = 400.dp
}

private val night = darkColorScheme(
    primary = Color(0xFF6CE0BD),
    onPrimary = Color(0xFF00382C),
    primaryContainer = Color(0xFF114C40),
    onPrimaryContainer = Color(0xFFA2F7D8),
    inversePrimary = Color(0xFF006B54),
    secondary = Color(0xFFACCFC4),
    onSecondary = Color(0xFF12362D),
    secondaryContainer = Color(0xFF234A40),
    onSecondaryContainer = Color(0xFFCCF0E4),
    tertiary = Color(0xFFB6CCC7),
    onTertiary = Color(0xFF203733),
    tertiaryContainer = Color(0xFF344C46),
    onTertiaryContainer = Color(0xFFD2E8E2),
    background = Color(0xFF0E1413),
    onBackground = Color(0xFFECF4F0),
    surface = Color(0xFF0E1413),
    onSurface = Color(0xFFECF4F0),
    surfaceVariant = Color(0xFF2E3B37),
    onSurfaceVariant = Color(0xFFB3C3BD),
    surfaceTint = Color(0xFF6CE0BD),
    surfaceContainerLowest = Color(0xFF090E0D),
    surfaceContainerLow = Color(0xFF151D1B),
    surfaceContainer = Color(0xFF1A2321),
    surfaceContainerHigh = Color(0xFF222D2A),
    surfaceContainerHighest = Color(0xFF2D3835),
    surfaceDim = Color(0xFF0E1413),
    surfaceBright = Color(0xFF333F3B),
    inverseSurface = Color(0xFFE3EFEA),
    inverseOnSurface = Color(0xFF162420),
    outline = Color(0xFF84958F),
    outlineVariant = Color(0xFF35433F),
)

private val day = lightColorScheme(
    primary = Color(0xFF006951),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC6F4E3),
    onPrimaryContainer = Color(0xFF004635),
    inversePrimary = Color(0xFF6CE0BD),
    secondary = Color(0xFF3E6257),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCEFE7),
    onSecondaryContainer = Color(0xFF133D32),
    tertiary = Color(0xFF45645C),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD9EDE8),
    onTertiaryContainer = Color(0xFF1D3A33),
    background = Color(0xFFF5F9F7),
    onBackground = Color(0xFF14231F),
    surface = Color(0xFFF5F9F7),
    onSurface = Color(0xFF14231F),
    surfaceVariant = Color(0xFFE4EDE9),
    onSurfaceVariant = Color(0xFF4A5E57),
    surfaceTint = Color(0xFF006951),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF0F6F3),
    surfaceContainer = Color(0xFFEBF2EF),
    surfaceContainerHigh = Color(0xFFE5EDE9),
    surfaceContainerHighest = Color(0xFFDCE7E2),
    surfaceDim = Color(0xFFD7E2DD),
    surfaceBright = Color(0xFFF9FCFA),
    inverseSurface = Color(0xFF21332D),
    inverseOnSurface = Color(0xFFECF4F0),
    outline = Color(0xFF6B7C76),
    outlineVariant = Color(0xFFCBD9D3),
)

private val typography = Typography().let {
    it.copy(
        headlineLarge = it.headlineLarge.copy(fontWeight = FontWeight.Bold),
        headlineMedium = it.headlineMedium.copy(fontWeight = FontWeight.Bold),
        headlineSmall = it.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = it.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = it.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = it.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(Space.xxs),
    small = RoundedCornerShape(Space.xs),
    medium = RoundedCornerShape(Space.sm),
    large = RoundedCornerShape(Space.md),
    extraLarge = RoundedCornerShape(Space.lg),
)

internal fun Int.accentColor() = Color(this or 0xFF000000.toInt())

internal fun Color.readableInk() = if (luminance() > 0.179f) Color.Black else Color.White

private fun Color.tint(base: Color, amount: Float) = copy(alpha = amount).compositeOver(base)

// Keep the chosen hue as close as possible while meeting 4.5:1 even on the least
// contrasting background behind small text. Compare after conversion to sRGB.
private fun Color.readableAgainst(background: Color, dark: Boolean): Color {
    val ink = if (dark) Color.White else Color.Black
    val reference = background.luminance() + 0.05f
    fun fits(color: Color): Boolean {
        val value = color.luminance() + 0.05f
        return if (dark) value / reference >= 4.5f else reference / value >= 4.5f
    }
    if (fits(this)) return this
    var low = 0f
    var high = 1f
    repeat(9) {
        val fraction = (low + high) / 2f
        if (fits(ink.tint(this, fraction))) high = fraction else low = fraction
    }
    return ink.tint(this, high)
}

private fun ColorScheme.withAccent(rgb: Int, dark: Boolean): ColorScheme {
    if (rgb == MINT_RGB) return this
    val chosen = rgb.accentColor()
    val target = if (dark) Color.White else Color.Black
    val base = if (dark) Color(0xFF101010) else Color(0xFFFAFAFA)
    fun tone(amount: Float) = chosen.tint(target.tint(base, amount), 0.05f)
    val accent = chosen.readableAgainst(tone(0.14f), dark)
    val strong = accent.tint(base, if (dark) 0.20f else 0.13f)
    val subtle = accent.tint(base, 0.09f)
    val secondaryInk = accent.tint(target, 0.35f)
    return copy(
        primary = accent, onPrimary = accent.readableInk(), surfaceTint = accent,
        primaryContainer = strong, onPrimaryContainer = secondaryInk,
        inversePrimary = chosen.readableAgainst(inverseSurface, !dark),
        secondary = accent.tint(target, 0.72f), onSecondary = base,
        secondaryContainer = subtle, onSecondaryContainer = secondaryInk,
        tertiary = secondaryInk, onTertiary = base,
        tertiaryContainer = subtle, onTertiaryContainer = secondaryInk,
        background = tone(0f), surface = tone(0f), onBackground = accent.tint(target, 0.07f),
        onSurface = accent.tint(target, 0.07f), onSurfaceVariant = target.tint(base, 0.76f),
        surfaceVariant = tone(0.12f), surfaceContainerLowest = base,
        surfaceContainerLow = tone(0.025f), surfaceContainer = tone(0.045f),
        surfaceContainerHigh = tone(0.075f), surfaceContainerHighest = tone(0.11f),
        surfaceBright = if (dark) tone(0.14f) else base,
        surfaceDim = if (dark) base else tone(0.14f),
        outline = target.tint(base, 0.56f), outlineVariant = target.tint(base, 0.18f),
    )
}

internal fun appearanceColors(options: Appearance, dark: Boolean, system: ColorScheme? = null): ColorScheme {
    val palette = system ?: (if (dark) night else day).withAccent(options.palette, dark)
    if (options.mode != ThemeMode.AMOLED) return palette
    return palette.copy(
        background = Color.Black, surface = Color.Black, surfaceDim = Color.Black,
        surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF080808),
        surfaceContainer = Color(0xFF101010), surfaceContainerHigh = Color(0xFF181818),
        surfaceContainerHighest = Color(0xFF202020),
    )
}

@Composable
internal fun Wallpaper(picture: Bitmap, shade: Float, modifier: Modifier) {
    Box(modifier) {
        Image(remember(picture) { picture.asImageBitmap() }, null, Modifier.matchParentSize(),
            contentScale = ContentScale.Crop)
        if (shade > 0f) Spacer(Modifier.matchParentSize().background(Color.Black.copy(alpha = shade)))
    }
}

@Composable
internal fun BackupTheme(model: AppearanceModel, content: @Composable () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val options = state.options
    val dark = options.mode.dark(isSystemInDarkTheme())
    val context = LocalContext.current
    val colors = remember(options.mode, options.palette, options.dynamic, dark, context, LocalConfiguration.current) {
        val system = when {
            !options.dynamic -> null
            dark -> dynamicDarkColorScheme(context)
            else -> dynamicLightColorScheme(context)
        }
        appearanceColors(options, dark, system)
    }
    val activity = LocalActivity.current
    SideEffect {
        val flags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        activity?.window?.insetsController?.setSystemBarsAppearance(if (dark) 0 else flags, flags)
    }
    val picture = state.picture
    val panel = if (picture == null) Color.Transparent else colors.surface.copy(alpha = if (dark) 0.82f else 0.92f)
    val geometry = remember(options.style) { shapes.styled(options.style) }
    MaterialTheme(colorScheme = colors, typography = typography, shapes = geometry) {
        CompositionLocalProvider(LocalStyle provides options.style, LocalContentColor provides colors.onSurface) {
            Box(Modifier.fillMaxSize().background(colors.background)) {
                if (picture != null) {
                    Wallpaper(picture, options.opacity, Modifier.matchParentSize())
                    // Protect text over photographs before drawing the chosen seasonal or style layer.
                    Spacer(Modifier.align(androidx.compose.ui.Alignment.Center)
                        .widthIn(max = Space.pageWidth).fillMaxSize().background(panel))
                }
                val phase = rememberThemePhase(options.animated)
                when (val choice = options.choice) {
                    is Season -> SeasonArt(choice, dark, Modifier.matchParentSize(), phase)
                    is Style -> StyleLight(choice, phase, Modifier.matchParentSize())
                }
                if (picture != null) {
                    Spacer(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(panel))
                    Spacer(Modifier.align(androidx.compose.ui.Alignment.BottomCenter).fillMaxWidth()
                        .windowInsetsBottomHeight(WindowInsets.navigationBars).background(panel))
                }
                content()
            }
            state.error?.let { message ->
                AlertDialog(onDismissRequest = {},
                    title = { Text(stringResource(R.string.theme)) },
                    text = { Text(stringResource(message)) },
                    confirmButton = { TextButton(model::dismissError) { Text(stringResource(R.string.close)) } })
            }
        }
    }
}
