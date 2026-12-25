package com.spotineil.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spotineil.core.model.AccentColor
import com.spotineil.core.model.AppFont
import com.spotineil.core.model.TextColor
import com.spotineil.core.model.TextSize
import com.spotineil.core.model.ThemeMode
import kotlin.math.pow

/** When true, components request smaller images (Settings → Data saver). */
val LocalDataSaver = staticCompositionLocalOf { false }

/** Extra bottom padding scrolling content needs so it isn't hidden by the mini player / nav bar. */
val LocalBottomContentPadding = staticCompositionLocalOf<Dp> { 0.dp }

/** True when decorative movement is off: Settings → Appearance → Reduce motion, or the phone's
 * "Remove animations". Screens render the static end state and keep every feature. */
val LocalReduceMotion = staticCompositionLocalOf { false }

/** The Text size setting (Settings → Appearance → Text size). Used by [scaledSp] for explicit sp sizes. */
val LocalTextScale = staticCompositionLocalOf { 1f }

/** Multiplies an sp size by [scale]; dp/em sizes and Unspecified are left alone. */
fun scaleSp(base: TextUnit, scale: Float): TextUnit =
    if (base.type == TextUnitType.Sp) (base.value * scale).sp else base

/** An explicit sp size that follows the Text size setting (MaterialTheme typography is already scaled). */
@Composable
fun scaledSp(base: TextUnit): TextUnit = scaleSp(base, LocalTextScale.current)

/** Relative luminance of an sRGB colour (WCAG 2.x), 0..1. Pure Kotlin, so unit tests need no Android. */
private fun wcagLuminance(c: Color): Float {
    fun channel(v: Float): Float = if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
    return 0.2126f * channel(c.red) + 0.7152f * channel(c.green) + 0.0722f * channel(c.blue)
}

/** WCAG contrast ratio between two opaque colours (1..21). */
fun contrastRatio(a: Color, b: Color): Float {
    val la = wcagLuminance(a)
    val lb = wcagLuminance(b)
    val lighter = maxOf(la, lb)
    val darker = minOf(la, lb)
    return (lighter + 0.05f) / (darker + 0.05f)
}

/** Lightens [color] towards white until it reaches [minContrast] against [background]. */
internal fun lightenUntilContrast(color: Color, background: Color, minContrast: Float): Color {
    var c = color
    var step = 0
    while (contrastRatio(c, background) < minContrast && step < 32) {
        c = Color(
            red = c.red + (1f - c.red) * 0.08f,
            green = c.green + (1f - c.green) * 0.08f,
            blue = c.blue + (1f - c.blue) * 0.08f,
            alpha = 1f,
        )
        step++
    }
    return c
}

/** Black or white, whichever reads better on [background]. */
internal fun readableOn(background: Color): Color =
    if (contrastRatio(Color.Black, background) >= contrastRatio(Color.White, background)) Color.Black else Color.White

val SpotineilShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private fun darkScheme(accent: Color, amoled: Boolean): ColorScheme {
    val bg = if (amoled) Color.Black else Color(0xFF121212)
    return darkColorScheme(
        primary = accent,
        onPrimary = Color.Black,
        primaryContainer = accent.copy(alpha = 0.24f).compositeOver(bg),
        onPrimaryContainer = Color.White,
        secondary = Color(0xFFB3B3B3),
        onSecondary = Color.Black,
        secondaryContainer = if (amoled) Color(0xFF1A1A1A) else Color(0xFF2A2A2A),
        onSecondaryContainer = Color.White,
        tertiary = accent,
        background = bg,
        onBackground = Color.White,
        surface = bg,
        onSurface = Color.White,
        surfaceVariant = if (amoled) Color(0xFF121212) else Color(0xFF242424),
        onSurfaceVariant = Color(0xFFB3B3B3),
        surfaceContainerLowest = bg,
        surfaceContainerLow = if (amoled) Color(0xFF0A0A0A) else Color(0xFF181818),
        surfaceContainer = if (amoled) Color(0xFF101010) else Color(0xFF1E1E1E),
        surfaceContainerHigh = if (amoled) Color(0xFF161616) else Color(0xFF282828),
        surfaceContainerHighest = if (amoled) Color(0xFF1E1E1E) else Color(0xFF323232),
        outline = Color(0xFF535353),
        outlineVariant = Color(0xFF3A3A3A),
        error = Color(0xFFF15E6C),
        onError = Color.Black,
    )
}

private fun lightScheme(accent: Color): ColorScheme {
    // Darken the accent for sufficient contrast on light surfaces.
    val primary = if (accent.luminance() > 0.4f) accent.darken(0.35f) else accent
    return lightColorScheme(
        primary = primary,
        onPrimary = Color.White,
        primaryContainer = accent.copy(alpha = 0.22f).compositeOver(Color.White),
        onPrimaryContainer = Color(0xFF0B2915),
        secondary = Color(0xFF5E5E5E),
        secondaryContainer = Color(0xFFEDEDED),
        onSecondaryContainer = Color(0xFF121212),
        tertiary = primary,
        background = Color(0xFFFAFAFA),
        onBackground = Color(0xFF121212),
        surface = Color(0xFFFAFAFA),
        onSurface = Color(0xFF121212),
        surfaceVariant = Color(0xFFEFEFEF),
        onSurfaceVariant = Color(0xFF5E5E5E),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF5F5F5),
        surfaceContainer = Color(0xFFF0F0F0),
        surfaceContainerHigh = Color(0xFFEAEAEA),
        surfaceContainerHighest = Color(0xFFE2E2E2),
        outline = Color(0xFFB0B0B0),
        outlineVariant = Color(0xFFDADADA),
    )
}

// ---------------------------------------------------------------------------------------------
// Soft glass: almost no panel at all, over a neutral charcoal backdrop. Frosted glass keeps the
// heavier navy gradient; the two themes should never look like the same thing.
// ---------------------------------------------------------------------------------------------

/** True in the frosted or soft glass theme: panels sit on the backdrop instead of a flat colour. */
val LocalGlass = staticCompositionLocalOf { false }

/** True in the new Soft glass theme: panels are almost invisible, so the background shows through. */
val LocalSoftGlass = staticCompositionLocalOf { false }

private val GlassTint = Color.White
private val GlassBase = Color(0xFF15152E)

private fun glassScheme(accent: Color): ColorScheme {
    val base = GlassBase
    return darkColorScheme(
        primary = accent,
        onPrimary = Color.Black,
        primaryContainer = accent.copy(alpha = 0.30f).compositeOver(base),
        onPrimaryContainer = Color.White,
        secondary = Color(0xFFD0D0EC),
        onSecondary = Color.Black,
        secondaryContainer = GlassTint.copy(alpha = 0.14f),
        onSecondaryContainer = Color.White,
        tertiary = accent,
        // Transparent, so the backdrop shows through every screen.
        background = Color.Transparent,
        onBackground = Color.White,
        surface = Color.Transparent,
        onSurface = Color.White,
        surfaceVariant = GlassTint.copy(alpha = 0.10f),
        onSurfaceVariant = Color(0xFFCFCFE8),
        surfaceContainerLowest = Color.Transparent,
        surfaceContainerLow = GlassTint.copy(alpha = 0.06f),
        surfaceContainer = GlassTint.copy(alpha = 0.09f),
        surfaceContainerHigh = GlassTint.copy(alpha = 0.12f),
        surfaceContainerHighest = GlassTint.copy(alpha = 0.16f),
        inverseSurface = Color.White.copy(alpha = 0.92f),
        inverseOnSurface = base,
        outline = GlassTint.copy(alpha = 0.38f),
        outlineVariant = GlassTint.copy(alpha = 0.18f),
        error = Color(0xFFFF8A95),
        onError = Color.Black,
    )
}

// ---------------------------------------------------------------------------------------------
// Soft glass: nearly invisible panels, so the person's own picture or video (or the accent
// gradient when there is none) is what the app is drawn on.
// ---------------------------------------------------------------------------------------------

private val SoftGlassBase = Color(0xFF0B0B0F)

private fun softGlassScheme(accent: Color): ColorScheme {
    val tint = Color.White
    return darkColorScheme(
        primary = accent,
        onPrimary = Color.Black,
        primaryContainer = accent.copy(alpha = 0.18f).compositeOver(SoftGlassBase),
        onPrimaryContainer = Color.White,
        secondary = Color(0xFFE2E2EE),
        onSecondary = Color.Black,
        secondaryContainer = tint.copy(alpha = 0.05f),
        onSecondaryContainer = Color.White,
        tertiary = accent,
        // Transparent, so the picture, video or backdrop shows through every screen.
        background = Color.Transparent,
        onBackground = Color.White,
        surface = Color.Transparent,
        onSurface = Color.White,
        surfaceVariant = tint.copy(alpha = 0.035f),
        onSurfaceVariant = Color(0xFFE8E8F2),
        surfaceContainerLowest = Color.Transparent,
        // Almost no panel: a few percent of white, and nothing else. Frosted glass is 6–16%.
        surfaceContainerLow = tint.copy(alpha = 0.015f),
        surfaceContainer = tint.copy(alpha = 0.03f),
        surfaceContainerHigh = tint.copy(alpha = 0.045f),
        surfaceContainerHighest = tint.copy(alpha = 0.07f),
        inverseSurface = Color.White.copy(alpha = 0.94f),
        inverseOnSurface = SoftGlassBase,
        outline = tint.copy(alpha = 0.20f),
        outlineVariant = tint.copy(alpha = 0.08f),
        error = Color(0xFFFF8A95),
        onError = Color.Black,
    )
}

// ---------------------------------------------------------------------------------------------
// Midnight: a dark theme with a deep blue background instead of grey.
// ---------------------------------------------------------------------------------------------

private fun midnightScheme(accent: Color): ColorScheme {
    val bg = Color(0xFF0E1630)
    return darkColorScheme(
        primary = accent,
        onPrimary = Color.Black,
        primaryContainer = accent.copy(alpha = 0.26f).compositeOver(bg),
        onPrimaryContainer = Color.White,
        secondary = Color(0xFFA9B6D6),
        onSecondary = Color.Black,
        secondaryContainer = Color(0xFF1B2647),
        onSecondaryContainer = Color(0xFFE6ECFF),
        tertiary = accent,
        background = bg,
        onBackground = Color(0xFFE8EDFF),
        surface = bg,
        onSurface = Color(0xFFE8EDFF),
        surfaceVariant = Color(0xFF1B2647),
        onSurfaceVariant = Color(0xFFAFB9D6),
        surfaceContainerLowest = Color(0xFF0A1024),
        surfaceContainerLow = Color(0xFF121A36),
        surfaceContainer = Color(0xFF162040),
        surfaceContainerHigh = Color(0xFF1B2648),
        surfaceContainerHighest = Color(0xFF202C52),
        outline = Color(0xFF4A5680),
        outlineVariant = Color(0xFF2C3860),
        error = Color(0xFFF15E6C),
        onError = Color.Black,
    )
}

// ---------------------------------------------------------------------------------------------
// High contrast: pure black and pure white, bright borders, and an accent lightened until it
// reads clearly on black. Flat: no backdrop, no wallpaper, no text colour override.
// ---------------------------------------------------------------------------------------------

private const val HIGH_CONTRAST_ACCENT_RATIO = 7f

internal fun highContrastScheme(accent: Color): ColorScheme {
    val primary = lightenUntilContrast(accent, Color.Black, HIGH_CONTRAST_ACCENT_RATIO)
    return darkColorScheme(
        primary = primary,
        onPrimary = readableOn(primary),
        primaryContainer = Color.Black,
        onPrimaryContainer = Color.White,
        secondary = Color.White,
        onSecondary = Color.Black,
        secondaryContainer = Color.Black,
        onSecondaryContainer = Color.White,
        tertiary = primary,
        onTertiary = readableOn(primary),
        background = Color.Black,
        onBackground = Color.White,
        surface = Color.Black,
        onSurface = Color.White,
        surfaceVariant = Color.Black,
        onSurfaceVariant = Color.White,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color.Black,
        surfaceContainer = Color.Black,
        surfaceContainerHigh = Color.Black,
        surfaceContainerHighest = Color.Black,
        inverseSurface = Color.White,
        inverseOnSurface = Color.Black,
        outline = Color.White,
        outlineVariant = Color(0xFFB0B0B0),
        error = Color(0xFFFF8A95),
        onError = Color.Black,
    )
}

// ---------------------------------------------------------------------------------------------
// Sepia: a light theme on warm paper, easy on the eyes at night.
// ---------------------------------------------------------------------------------------------

private fun sepiaScheme(accent: Color): ColorScheme {
    val paper = Color(0xFFF4ECD8)
    val primary = if (accent.luminance() > 0.4f) accent.darken(0.35f) else accent
    return lightColorScheme(
        primary = primary,
        onPrimary = Color.White,
        primaryContainer = accent.copy(alpha = 0.22f).compositeOver(paper),
        onPrimaryContainer = Color(0xFF3A2A12),
        secondary = Color(0xFF7A6A52),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFEADFC7),
        onSecondaryContainer = Color(0xFF2E2416),
        tertiary = primary,
        background = paper,
        onBackground = Color(0xFF2E2416),
        surface = paper,
        onSurface = Color(0xFF2E2416),
        surfaceVariant = Color(0xFFEADFC7),
        onSurfaceVariant = Color(0xFF6B5B45),
        surfaceContainerLowest = Color(0xFFFFF9EC),
        surfaceContainerLow = Color(0xFFF8F1E0),
        surfaceContainer = Color(0xFFF1E8D3),
        surfaceContainerHigh = Color(0xFFEADFC7),
        surfaceContainerHighest = Color(0xFFE3D6BB),
        outline = Color(0xFFB3A489),
        outlineVariant = Color(0xFFD8CBB2),
        error = Color(0xFFB3261E),
        onError = Color.White,
    )
}

// ---------------------------------------------------------------------------------------------
// Frosted glass backdrop: deep navy with soft blobs of the accent, violet and cyan.
// ---------------------------------------------------------------------------------------------

/** The glass backdrop: deep navy with soft blobs of the accent, violet and cyan. */
private fun Modifier.glassBackdrop(accent: Color): Modifier = drawBehind {
    val w = size.width
    val h = size.height
    drawRect(
        Brush.linearGradient(
            listOf(Color(0xFF0D1230), Color(0xFF1A1745), Color(0xFF0B2E3E)),
            start = Offset(0f, 0f),
            end = Offset(w, h),
        ),
    )
    fun blob(color: Color, cx: Float, cy: Float, radius: Float) = drawRect(
        Brush.radialGradient(listOf(color, Color.Transparent), center = Offset(w * cx, h * cy), radius = radius),
    )
    blob(accent.copy(alpha = 0.34f), 0.12f, 0.10f, w * 0.95f)
    blob(Color(0xFF8B6CFF).copy(alpha = 0.30f), 0.95f, 0.45f, w * 0.95f)
    blob(Color(0xFF22D3EE).copy(alpha = 0.20f), 0.15f, 0.95f, w * 0.85f)
}

// ---------------------------------------------------------------------------------------------
// Soft glass backdrop: neutral charcoal with one faint accent bloom. Deliberately not the navy,
// violet and cyan of Frosted glass, so the two themes never look like the same one.
// ---------------------------------------------------------------------------------------------

/** The Soft glass backdrop: flat charcoal with one very faint accent bloom. */
private fun Modifier.softGlassBackdrop(accent: Color): Modifier = drawBehind {
    val w = size.width
    val h = size.height
    drawRect(
        Brush.linearGradient(
            listOf(Color(0xFF191920), Color(0xFF0B0B0F), Color(0xFF141419)),
            start = Offset(0f, 0f),
            end = Offset(w, h),
        ),
    )
    drawRect(
        Brush.radialGradient(
            listOf(accent.copy(alpha = 0.10f), Color.Transparent),
            center = Offset(w * 0.15f, h * 0.05f),
            radius = w * 0.9f,
        ),
    )
}

/** A frosted panel: translucent white with a soft light edge. Falls back to a plain tint outside the glass theme. */
@Composable
fun Modifier.glassPanel(shape: Shape, fill: Float = 0.12f, scrim: Float = 0f): Modifier {
    if (!LocalGlass.current) return this
    val soft = LocalSoftGlass.current
    return this
        .clip(shape)
        // Soft glass keeps only a trace of the dark base and the white fill, so the picture or the
        // backdrop behind the panel is what you see. Frosted glass keeps its full frosted values.
        .background((if (soft) SoftGlassBase else GlassBase).copy(alpha = if (soft) scrim * 0.08f else scrim))
        .background(GlassTint.copy(alpha = if (soft) fill * 0.25f else fill))
        .border(
            1.dp,
            Brush.verticalGradient(
                listOf(
                    GlassTint.copy(alpha = if (soft) 0.10f else 0.38f),
                    GlassTint.copy(alpha = if (soft) 0.02f else 0.08f),
                ),
            ),
            shape,
        )
}

/**
 * The colour to paint under a full-screen layer that must hide what is behind it (the full player).
 * In Soft glass the theme's own background is transparent, so a screen drawn on top would show the
 * page underneath through it; this is the solid base colour of the glass backdrop instead.
 */
@Composable
fun opaqueBackground(): Color = when {
    LocalSoftGlass.current -> SoftGlassBase
    LocalGlass.current -> GlassBase
    else -> MaterialTheme.colorScheme.background
}

// Dialogs, sheets and menus sit over content, so in a glass theme they get a dark, mostly opaque glass.
private val GlassOverlay = Color(0xFF22224A).copy(alpha = 0.94f)
private val SoftGlassOverlay = Color(0xFF15151F).copy(alpha = 0.92f)

@Composable
fun dialogContainer(): Color = when {
    LocalSoftGlass.current -> SoftGlassOverlay
    LocalGlass.current -> GlassOverlay
    else -> MaterialTheme.colorScheme.surfaceContainerHigh
}

@Composable
fun sheetContainer(): Color = when {
    LocalSoftGlass.current -> SoftGlassOverlay
    LocalGlass.current -> GlassOverlay
    else -> MaterialTheme.colorScheme.surfaceContainerLow
}

@Composable
fun menuContainer(): Color = when {
    LocalSoftGlass.current -> SoftGlassOverlay
    LocalGlass.current -> GlassOverlay
    else -> MaterialTheme.colorScheme.surfaceContainer
}

private fun Color.compositeOver(background: Color): Color {
    val a = alpha
    return Color(
        red = red * a + background.red * (1 - a),
        green = green * a + background.green * (1 - a),
        blue = blue * a + background.blue * (1 - a),
        alpha = 1f,
    )
}

private fun Color.darken(fraction: Float) = Color(red * (1 - fraction), green * (1 - fraction), blue * (1 - fraction), alpha)

@Composable
fun isAppInDarkTheme(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.System -> isSystemInDarkTheme()
    ThemeMode.Light -> false
    ThemeMode.Dark, ThemeMode.Amoled, ThemeMode.Glass, ThemeMode.SoftGlass, ThemeMode.Midnight -> true
    ThemeMode.HighContrast -> true
    ThemeMode.Sepia -> false
}

@Composable
fun SpotineilTheme(
    themeMode: ThemeMode = ThemeMode.Dark,
    accent: AccentColor = AccentColor.Green,
    dataSaver: Boolean = false,
    useSystemColors: Boolean = false,
    font: AppFont = AppFont.Manrope,
    textSize: TextSize = TextSize.Normal,
    textColor: TextColor = TextColor.Default,
    /** A picture or video is set behind the app, so the theme must not paint over it. */
    customBackground: Boolean = false,
    /** Stops decorative movement (Settings → Appearance → Reduce motion, or the phone's
     * "Remove animations"). Kept at the end of the parameter list. */
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val accentColor = Color(accent.argb)
    val highContrast = themeMode == ThemeMode.HighContrast
    val glass = themeMode == ThemeMode.Glass
    val softGlass = themeMode == ThemeMode.SoftGlass
    val seeThrough = glass || softGlass
    // Each glass theme paints its own backdrop, but only when the person has not chosen a
    // background of their own: Frosted glass the navy one, Soft glass the neutral charcoal one.
    val backdropPaint = when {
        !seeThrough || customBackground -> Modifier
        softGlass -> Modifier.softGlassBackdrop(accentColor)
        else -> Modifier.glassBackdrop(accentColor)
    }
    val dark = isAppInDarkTheme(themeMode)
    val context = LocalContext.current
    val dynamic = useSystemColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val scheme = when {
        // Both glass themes are see-through: the picture, video or gradient behind shows through.
        glass -> glassScheme(accentColor)
        softGlass -> softGlassScheme(accentColor)
        themeMode == ThemeMode.HighContrast -> highContrastScheme(accentColor)
        themeMode == ThemeMode.Midnight -> midnightScheme(accentColor)
        themeMode == ThemeMode.Sepia -> sepiaScheme(accentColor)
        dynamic && dark -> dynamicDarkColorScheme(context)
        dynamic -> dynamicLightColorScheme(context)
        dark -> darkScheme(accentColor, amoled = themeMode == ThemeMode.Amoled)
        else -> lightScheme(accentColor)
    }
    // A chosen text colour replaces the scheme's own, so every screen follows it at once — the
    // screens paint their text with `onSurface` / `onSurfaceVariant`, not with a fixed colour.
    // A colour too close to the background (White on Light, Black on Dark) is ignored, so text
    // never turns invisible when the theme or the phone's dark mode changes.
    val background = scheme.background.luminance()
    // High contrast always keeps the scheme's own pure white text: no colour override.
    val chosenText = if (highContrast) null else textColor.argb?.let { Color(it) }?.takeIf {
        val l = it.luminance()
        (maxOf(l, background) + 0.05f) / (minOf(l, background) + 0.05f) >= 3f
    }
    val painted = if (chosenText == null) scheme else scheme.copy(
        onSurface = chosenText,
        onBackground = chosenText,
        onSurfaceVariant = chosenText.copy(alpha = 0.78f),
    )
    // With the person's own background, the theme's flat background must get out of the way —
    // otherwise Dark or Light would hide the picture behind an opaque colour.
    // High contrast ignores the person's background picture or video (flat black instead).
    val textScheme = if (customBackground && !seeThrough && !highContrast) {
        painted.copy(background = Color.Transparent, surface = Color.Transparent)
    } else {
        painted
    }
    val typography = remember(font, textSize) { appTypography(font, textSize.scale) }
    CompositionLocalProvider(
        LocalDataSaver provides dataSaver,
        LocalGlass provides seeThrough,
        LocalSoftGlass provides softGlass,
        LocalReduceMotion provides reduceMotion,
        LocalTextScale provides textSize.scale,
    ) {
        MaterialTheme(
            colorScheme = textScheme,
            typography = typography,
            shapes = SpotineilShapes,
        ) {
            // Always the same Box: wrapping the content only for one theme would rebuild the whole app
            // (and send it back to Home) every time the theme is switched to or from a glass theme.
            Box(Modifier.fillMaxSize().then(backdropPaint)) { content() }
        }
    }
}
