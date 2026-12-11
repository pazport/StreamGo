package app.flixgoplxy.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object Flix {
    val Background = Color(0xFF0B0E17)
    val Surface = Color(0xFF141927)
    val SurfaceHigh = Color(0xFF1D2436)
    val Cyan = Color(0xFF22D3EE)
    val Violet = Color(0xFF8B5CF6)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val Accent = Brush.linearGradient(listOf(Cyan, Violet))
}

private val colors = darkColorScheme(
    primary = Flix.Cyan,
    onPrimary = Color(0xFF04131A),
    secondary = Flix.Violet,
    onSecondary = Color.White,
    background = Flix.Background,
    onBackground = Flix.TextPrimary,
    surface = Flix.Background,
    onSurface = Flix.TextPrimary,
    surfaceVariant = Flix.Surface,
    onSurfaceVariant = Flix.TextSecondary,
    surfaceContainer = Flix.Surface,
    surfaceContainerHigh = Flix.SurfaceHigh,
    outline = Color(0xFF334155),
)

private val typography = Typography(
    headlineLarge = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 24.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp),
)

@Composable
fun FlixTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
