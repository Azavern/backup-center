package id.azavern.backupcenter

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

object Space {
    val xxs = 4.dp
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 24.dp
    val xl = 32.dp
    val pageWidth = 760.dp
    val navWidth = 480.dp
    val navElevation = 8.dp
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

@Composable
fun BackupTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) night else day,
        typography = typography,
        shapes = shapes,
        content = content,
    )
}
