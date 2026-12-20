package app.flixgoplxy.ui.theme

import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Everything that differs between themes. */
data class FlixPalette(
    val id: String,
    val name: String,
    val description: String,
    val dark: Boolean,
    val background: Color,
    /** Two soft colour glows behind the screens (top-left, bottom-right); transparent for none. */
    val glowA: Color,
    val glowB: Color,
    /** Solid surfaces: menus, dialogs, rows. */
    val surface: Color,
    val surfaceHigh: Color,
    /** See-through fill for the floating bar and chips. */
    val glassFill: Color,
    /** Hairline edge on cards and the bar; transparent for none. */
    val edge: Color,
    val primary: Color,
    val secondary: Color,
    val onPrimary: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val outline: Color,
    /** Shine on buttons, cards and the bar. */
    val glossy: Boolean,
    /** Gloss strength, 0–1. */
    val gloss: Float,
    /** Coloured glow under the main button and the focused card. */
    val glow: Boolean,
    val cardRadius: Dp,
    val buttonRadius: Dp,
    /** Bottom bar floats above the content (true) or sits flat along the bottom edge (false). */
    val floatingBar: Boolean,
    val barRadius: Dp,
)

object Themes {
    val MidnightGlass = FlixPalette(
        id = "glass", name = "Midnight Glass", description = "Glossy frosted glass, cyan to violet",
        dark = true,
        background = Color(0xFF070B18), glowA = Color(0x551D4ED8), glowB = Color(0x557C3AED),
        surface = Color(0xFF111827), surfaceHigh = Color(0xFF1C2438),
        glassFill = Color(0x16FFFFFF), edge = Color(0x24FFFFFF),
        primary = Color(0xFF22D3EE), secondary = Color(0xFF8B5CF6), onPrimary = Color.White,
        textPrimary = Color(0xFFF1F5F9), textSecondary = Color(0xFF94A3B8), outline = Color(0xFF334155),
        glossy = true, gloss = 0.32f, glow = true,
        cardRadius = 14.dp, buttonRadius = 999.dp, floatingBar = true, barRadius = 22.dp,
    )
    val AuroraGloss = FlixPalette(
        id = "aurora", name = "Aurora Gloss", description = "Vivid teal and pink, extra shine",
        dark = true,
        background = Color(0xFF0A0618), glowA = Color(0x660F766E), glowB = Color(0x66BE185D),
        surface = Color(0xFF1A1230), surfaceHigh = Color(0xFF261B42),
        glassFill = Color(0x1FFFFFFF), edge = Color(0x38FFFFFF),
        primary = Color(0xFF2DD4BF), secondary = Color(0xFFEC4899), onPrimary = Color.White,
        textPrimary = Color.White, textSecondary = Color(0xFFC4B5FD), outline = Color(0xFF4C3D75),
        glossy = true, gloss = 0.5f, glow = true,
        cardRadius = 18.dp, buttonRadius = 16.dp, floatingBar = true, barRadius = 999.dp,
    )
    val OledMinimal = FlixPalette(
        id = "oled", name = "OLED Minimal", description = "Pure black and flat, saves power on OLED",
        dark = true,
        background = Color.Black, glowA = Color.Transparent, glowB = Color.Transparent,
        surface = Color(0xFF141414), surfaceHigh = Color(0xFF1F1F1F),
        glassFill = Color(0xFF141414), edge = Color(0xFF1F1F1F),
        primary = Color(0xFF22D3EE), secondary = Color(0xFF22D3EE), onPrimary = Color(0xFF001014),
        textPrimary = Color(0xFFFAFAFA), textSecondary = Color(0xFF8A8A8A), outline = Color(0xFF2A2A2A),
        glossy = false, gloss = 0f, glow = false,
        cardRadius = 8.dp, buttonRadius = 10.dp, floatingBar = false, barRadius = 0.dp,
    )
    val SlateSoft = FlixPalette(
        id = "slate", name = "Slate Soft", description = "Soft grey-blue with a violet accent",
        dark = true,
        background = Color(0xFF1B1F2A), glowA = Color.Transparent, glowB = Color.Transparent,
        surface = Color(0xFF232838), surfaceHigh = Color(0xFF2C3244),
        glassFill = Color(0xFF232838), edge = Color(0xFF2C3244),
        primary = Color(0xFF818CF8), secondary = Color(0xFF6366F1), onPrimary = Color.White,
        textPrimary = Color(0xFFE5E7EB), textSecondary = Color(0xFF8B93A7), outline = Color(0xFF3A4157),
        glossy = false, gloss = 0f, glow = true,
        cardRadius = 16.dp, buttonRadius = 14.dp, floatingBar = true, barRadius = 20.dp,
    )
    val FrostLight = FlixPalette(
        id = "frost", name = "Frost Light", description = "Bright, icy and glossy",
        dark = false,
        background = Color(0xFFE8EEFB), glowA = Color(0xFFC7D2FE), glowB = Color(0xFFBAE6FD),
        surface = Color.White, surfaceHigh = Color(0xFFEEF2FF),
        glassFill = Color(0xA6FFFFFF), edge = Color(0xE6FFFFFF),
        primary = Color(0xFF4F46E5), secondary = Color(0xFF0EA5E9), onPrimary = Color.White,
        textPrimary = Color(0xFF0F172A), textSecondary = Color(0xFF475569), outline = Color(0xFFCBD5E1),
        glossy = true, gloss = 0.45f, glow = true,
        cardRadius = 14.dp, buttonRadius = 999.dp, floatingBar = true, barRadius = 22.dp,
    )

    val all = listOf(MidnightGlass, AuroraGloss, OledMinimal, SlateSoft, FrostLight)
    const val DEFAULT_ID = "glass"
    fun byId(id: String?) = all.firstOrNull { it.id == id } ?: MidnightGlass
}

/**
 * The colours screens use. Backed by Compose state, so changing [palette] redraws the app
 * in the new theme at once.
 */
object Flix {
    var palette by mutableStateOf(Themes.MidnightGlass)

    /**
     * A device with little memory (Fire TV Stick, Stick Lite, older boxes): heavier effects
     * (focus glow shadows, image fades) are left out so scrolling stays smooth. Set on start.
     */
    var lowEnd = false

    val Background get() = palette.background
    val Surface get() = palette.surface
    val SurfaceHigh get() = palette.surfaceHigh
    val Primary get() = palette.primary
    val Secondary get() = palette.secondary
    val OnPrimary get() = palette.onPrimary
    val TextPrimary get() = palette.textPrimary
    val TextSecondary get() = palette.textSecondary
    val GlassFill get() = palette.glassFill
    val Edge get() = palette.edge
    val Accent: Brush get() = Brush.linearGradient(listOf(palette.primary, palette.secondary))

    /** Top-down shine for buttons and bars. */
    fun gloss(strength: Float = palette.gloss): Brush =
        Brush.verticalGradient(0f to Color.White.copy(alpha = strength), 0.5f to Color.White.copy(alpha = strength * 0.15f), 0.51f to Color.Transparent)

    /** Diagonal highlight across the top-left of artwork. */
    fun cardGloss(strength: Float = palette.gloss): Brush =
        Brush.linearGradient(0f to Color.White.copy(alpha = strength * 0.8f), 0.35f to Color.White.copy(alpha = 0f),
            start = Offset.Zero, end = Offset(400f, 520f))
}

/** Screen background: the theme colour plus its two soft glows. */
fun Modifier.flixBackdrop(): Modifier = this
    .background(Flix.Background)
    .drawBehind {
        val p = Flix.palette
        if (p.glowA.alpha > 0f) drawRect(Brush.radialGradient(listOf(p.glowA, Color.Transparent),
            center = Offset(size.width * 0.12f, size.height * 0.05f), radius = size.maxDimension * 0.55f))
        if (p.glowB.alpha > 0f) drawRect(Brush.radialGradient(listOf(p.glowB, Color.Transparent),
            center = Offset(size.width * 0.9f, size.height * 0.95f), radius = size.maxDimension * 0.6f))
    }

private val typography = Typography(
    headlineLarge = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 26.sp, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, letterSpacing = 0.2.sp),
)

private fun colorsFor(p: FlixPalette) = if (p.dark) darkColorScheme(
    primary = p.primary, onPrimary = p.onPrimary, secondary = p.secondary, onSecondary = Color.White,
    background = p.background, onBackground = p.textPrimary, surface = p.background, onSurface = p.textPrimary,
    surfaceVariant = p.surface, onSurfaceVariant = p.textSecondary,
    surfaceContainer = p.surface, surfaceContainerHigh = p.surfaceHigh, surfaceContainerHighest = p.surfaceHigh,
    outline = p.outline,
) else lightColorScheme(
    primary = p.primary, onPrimary = p.onPrimary, secondary = p.secondary, onSecondary = Color.White,
    background = p.background, onBackground = p.textPrimary, surface = p.background, onSurface = p.textPrimary,
    surfaceVariant = p.surfaceHigh, onSurfaceVariant = p.textSecondary,
    surfaceContainer = p.surface, surfaceContainerHigh = p.surface, surfaceContainerHighest = p.surfaceHigh,
    outline = p.outline,
)

@Composable
fun FlixTheme(themeId: String? = null, content: @Composable () -> Unit) {
    val palette = Themes.byId(themeId)
    remember(palette) { Flix.palette = palette }
    MaterialTheme(colorScheme = remember(palette) { colorsFor(palette) }, typography = typography) {
        // Screens sit on a see-through backdrop, so give text its colour here rather than from a surface.
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides palette.textPrimary, content = content)
    }
}
