package com.bedinmanfredi.opensticker.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bedinmanfredi.opensticker.R

val Manrope = FontFamily(
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_bold, FontWeight.Bold),
    Font(R.font.manrope_extrabold, FontWeight.ExtraBold)
)

/** The six text styles of the app (see docs/design/DESIGN_TOKENS.md). */
object AppType {
    val display = TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 34.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.03).em
    )
    val headline = TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 28.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.02).em
    )
    val title = TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    )
    val body = TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp
    )
    val bodySmall = TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp
    )
    val label = TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.Bold,
        fontSize = 17.sp,
        lineHeight = 24.sp
    )
}

/** Maps the app styles onto Material slots, so Material components use Manrope too. */
internal val MaterialTypography = Typography(
    displayLarge = AppType.display,
    displayMedium = AppType.display,
    displaySmall = AppType.display,
    headlineLarge = AppType.headline,
    headlineMedium = AppType.headline,
    headlineSmall = AppType.headline,
    titleLarge = AppType.headline.copy(fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = AppType.title,
    titleSmall = AppType.title.copy(fontSize = 16.sp),
    bodyLarge = AppType.body,
    bodyMedium = AppType.bodySmall,
    bodySmall = AppType.bodySmall,
    labelLarge = AppType.label.copy(fontSize = 16.sp),
    labelMedium = AppType.bodySmall.copy(fontWeight = FontWeight.Bold),
    labelSmall = AppType.bodySmall.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 16.sp)
)
