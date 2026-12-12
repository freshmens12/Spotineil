package com.spotineil.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import com.spotineil.core.model.AppFont
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.spotineil.core.designsystem.R

@OptIn(ExperimentalTextApi::class)
private fun manrope(weight: Int) = Font(
    resId = R.font.manrope_variable,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

/** Manrope (SIL Open Font License 1.1), bundled as a variable font. */
val Manrope = FontFamily(
    manrope(400),
    manrope(500),
    manrope(600),
    manrope(700),
    manrope(800),
)

/** The typeface of [font] (Settings → Appearance → Font). */
fun appFontFamily(font: AppFont): FontFamily = when (font) {
    AppFont.Manrope -> Manrope
    AppFont.Sans -> FontFamily.SansSerif
    AppFont.Serif -> FontFamily.Serif
    AppFont.Monospace -> FontFamily.Monospace
    AppFont.Cursive -> FontFamily.Cursive
}

/** The same type scale, drawn in [font] and scaled by [scale] (Settings → Appearance). */
fun appTypography(font: AppFont = AppFont.Manrope, scale: Float = 1f): Typography {
    val family = appFontFamily(font)
    fun TextStyle.fitted() = copy(
        fontFamily = family,
        fontSize = fontSize * scale,
        lineHeight = if (lineHeight.isSpc) lineHeight * scale else lineHeight,
    )
    val base = SpotineilTypography
    return Typography(
        displayLarge = base.displayLarge.fitted(),
        displayMedium = base.displayMedium.fitted(),
        displaySmall = base.displaySmall.fitted(),
        headlineLarge = base.headlineLarge.fitted(),
        headlineMedium = base.headlineMedium.fitted(),
        headlineSmall = base.headlineSmall.fitted(),
        titleLarge = base.titleLarge.fitted(),
        titleMedium = base.titleMedium.fitted(),
        titleSmall = base.titleSmall.fitted(),
        bodyLarge = base.bodyLarge.fitted(),
        bodyMedium = base.bodyMedium.fitted(),
        bodySmall = base.bodySmall.fitted(),
        labelLarge = base.labelLarge.fitted(),
        labelMedium = base.labelMedium.fitted(),
        labelSmall = base.labelSmall.fitted(),
    )
}

/** True when this is a real sp size (not [TextUnit.Unspecified]). */
private val androidx.compose.ui.unit.TextUnit.isSpc
    get() = type == androidx.compose.ui.unit.TextUnitType.Sp

val SpotineilTypography = Typography(
    displayLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 52.sp, lineHeight = 58.sp, letterSpacing = (-1).sp),
    displayMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 40.sp, lineHeight = 46.sp, letterSpacing = (-0.5).sp),
    displaySmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 38.sp),
    headlineLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp),
    headlineSmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 16.sp),
)
