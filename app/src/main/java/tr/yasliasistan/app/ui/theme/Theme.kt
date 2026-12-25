package tr.yasliasistan.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// NFG-01: high contrast (text at least 7:1 in both themes) and large type. Sizes are in sp, so the
// phone's own font-size setting scales them further. V-05: yellow marks, red is only for errors.
private val Ink = Color(0xFF111111)
private val Paper = Color(0xFFFFFFFF)
private val Accent = Color(0xFF0B3D91)
private val Highlight = Color(0xFFFFD400)

private val LightColors = lightColorScheme(
    primary = Accent,
    onPrimary = Paper,
    primaryContainer = Color(0xFFE3ECFB),
    onPrimaryContainer = Color(0xFF0A2A63),
    secondary = Highlight,
    onSecondary = Ink,
    secondaryContainer = Color(0xFFFFF1B0),
    onSecondaryContainer = Ink,
    tertiaryContainer = Color(0xFFDDF3E4),
    onTertiaryContainer = Color(0xFF0B3B1F),
    background = Color(0xFFF6F8FC),
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = Paper,
    onSurfaceVariant = Color(0xFF333A45),
    outline = Color(0xFF5A6475),
    outlineVariant = Color(0xFFC9D2E0),
    error = Color(0xFFB00020),
    onError = Paper,
    errorContainer = Color(0xFFFFE4E1),
    onErrorContainer = Color(0xFF5C0010),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA9C7FF),
    onPrimary = Color(0xFF0A1F44),
    primaryContainer = Color(0xFF22355A),
    onPrimaryContainer = Color(0xFFE3ECFB),
    secondary = Highlight,
    onSecondary = Ink,
    secondaryContainer = Color(0xFF4A3F00),
    onSecondaryContainer = Color(0xFFFFF1B0),
    tertiaryContainer = Color(0xFF163D26),
    onTertiaryContainer = Color(0xFFD5F5DF),
    background = Color(0xFF10141B),
    onBackground = Color(0xFFF5F6F8),
    surface = Color(0xFF1B212B),
    onSurface = Color(0xFFF5F6F8),
    surfaceVariant = Color(0xFF1B212B),
    onSurfaceVariant = Color(0xFFD5DAE3),
    outline = Color(0xFF9AA5B8),
    outlineVariant = Color(0xFF3A4454),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF5C0010),
    errorContainer = Color(0xFF5C1620),
    onErrorContainer = Color(0xFFFFE4E1),
)

private val LargeTypography = Typography(
    headlineLarge = TextStyle(fontSize = 34.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold),
    headlineSmall = TextStyle(fontSize = 26.sp, lineHeight = 34.sp),
    titleLarge = TextStyle(fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 23.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold),
    bodyLarge = TextStyle(fontSize = 22.sp, lineHeight = 31.sp),
    bodyMedium = TextStyle(fontSize = 20.sp, lineHeight = 28.sp),
    labelLarge = TextStyle(fontSize = 23.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold),
)

private val SoftShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
)

/** Follows the phone's light / dark setting (B6). */
@Composable
fun AssistantTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = LargeTypography,
        shapes = SoftShapes,
        content = content,
    )
}
