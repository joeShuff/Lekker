package app.lekker.client.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.lekker.client.resources.Res
import app.lekker.client.resources.fraunces_semibold
import org.jetbrains.compose.resources.Font

// The brand's colours from BRANDING.md, with the same values as frontend/src/index.css.
// The comments name the web token each one matches.

private val Light = lightColorScheme(
    primary = Color(0xFFB8431B), // brand-600
    inversePrimary = Color(0xFFF2A07E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFCEFE8), // brand-50
    onPrimaryContainer = Color(0xFF9C3714), // brand-700
    secondary = Color(0xFF3E7C59), // herb
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFCEFE8), // brand-50: the selected tab
    onSecondaryContainer = Color(0xFFB8431B), // brand-600
    tertiary = Color(0xFFF2B43C), // saffron
    onTertiary = Color(0xFF2B2118), // ink
    background = Color(0xFFFBF6EE), // cream
    onBackground = Color(0xFF2B2118), // ink
    surface = Color(0xFFFBF6EE), // cream
    onSurface = Color(0xFF2B2118), // ink
    onSurfaceVariant = Color(0xFF57534E), // stone-600
    surfaceVariant = Color(0xFFF5F5F4), // stone-100
    surfaceContainerLowest = Color.White, // surface
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color.White,
    outline = Color(0xFFA8A29E), // stone-400
    outlineVariant = Color(0xFFE7E5E4), // stone-200
    error = Color(0xFFC10007), // red-700
    errorContainer = Color(0xFFFEF2F2), // red-50
    onErrorContainer = Color(0xFFC10007), // red-700
)

private val NightSurface = Color(0xFF221A15)

private val Dark = darkColorScheme(
    primary = Color(0xFFC94E22), // brand-600
    inversePrimary = Color(0xFFB8431B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3A2117), // brand-50
    onPrimaryContainer = Color(0xFFF0A07A), // brand-700
    secondary = Color(0xFF3E7C59), // herb
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF3A2117), // brand-50
    onSecondaryContainer = Color(0xFFF0A07A), // brand-700
    tertiary = Color(0xFFF2B43C), // saffron
    onTertiary = Color(0xFF2B2118),
    background = Color(0xFF17120E), // cream
    onBackground = Color(0xFFF3EBE1), // ink
    surface = Color(0xFF17120E), // cream
    onSurface = Color(0xFFF3EBE1), // ink
    onSurfaceVariant = Color(0xFFCBBDB0), // stone-600
    surfaceVariant = Color(0xFF352A22), // stone-100
    surfaceContainerLowest = NightSurface, // surface
    surfaceContainerLow = NightSurface,
    surfaceContainer = NightSurface,
    surfaceContainerHigh = NightSurface,
    surfaceContainerHighest = NightSurface,
    outline = Color(0xFF94847A), // stone-400
    outlineVariant = Color(0xFF45372D), // stone-200
    error = Color(0xFFF5A59B), // red-700
    errorContainer = Color(0xFF3D1C19), // red-50
    onErrorContainer = Color(0xFFF5A59B), // red-700
)

/** Text on a plain background that can be tapped. `primary` is for filled buttons: at night it's too dim for words. */
val ColorScheme.link: Color get() = onPrimaryContainer

/** For food that needs eating while it's fresh. At night `secondary` is too dim for words. */
val ColorScheme.fresh: Color get() = if (background == Dark.background) Color(0xFF7DBE8A) else secondary // leaf, herb

private val LekkerShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
)

/** Fraunces for the wordmark and page titles. Everything else is the phone's own font. */
val DisplayFont: FontFamily
    @Composable get() = FontFamily(Font(Res.font.fraunces_semibold, FontWeight.SemiBold))

@Composable
fun LekkerTheme(dark: Boolean, content: @Composable () -> Unit) {
    val base = Typography()
    val display = DisplayFont
    MaterialTheme(
        colorScheme = if (dark) Dark else Light,
        shapes = LekkerShapes,
        typography = base.copy(
            displayMedium = base.displayMedium.copy(fontFamily = display, fontWeight = FontWeight.SemiBold),
            headlineSmall = base.headlineSmall.copy(fontFamily = display, fontWeight = FontWeight.SemiBold),
            titleLarge = base.titleLarge.copy(fontFamily = display, fontWeight = FontWeight.SemiBold),
        ),
        content = content,
    )
}
