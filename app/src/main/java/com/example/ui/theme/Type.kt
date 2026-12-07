package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

val SpaceGroteskFamily = FontFamily(
  Font(R.font.space_grotesk, FontWeight.Normal),
  Font(R.font.space_grotesk, FontWeight.SemiBold),
  Font(R.font.space_grotesk, FontWeight.Bold),
)

val PlusJakartaSansFamily = FontFamily(
  Font(R.font.plus_jakarta_sans, FontWeight.Normal),
  Font(R.font.plus_jakarta_sans, FontWeight.Medium),
  Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
)

val JetBrainsMonoFamily = FontFamily(
  Font(R.font.jetbrains_mono, FontWeight.Normal),
  Font(R.font.jetbrains_mono, FontWeight.Medium),
)

fun cosmicTypography(scale: Float = 1.0f): Typography {
  val s = scale.coerceIn(0.85f, 1.35f)
  return Typography(
    headlineLarge = TextStyle(
      fontFamily = SpaceGroteskFamily,
      fontWeight = FontWeight.Bold,
      fontSize = (26f * s).sp,
      lineHeight = (32f * s).sp,
    ),
    headlineSmall = TextStyle(
      fontFamily = SpaceGroteskFamily,
      fontWeight = FontWeight.Bold,
      fontSize = (20f * s).sp,
      lineHeight = (26f * s).sp,
    ),
    titleLarge = TextStyle(
      fontFamily = SpaceGroteskFamily,
      fontWeight = FontWeight.SemiBold,
      fontSize = (18f * s).sp,
      lineHeight = (24f * s).sp,
    ),
    titleMedium = TextStyle(
      fontFamily = SpaceGroteskFamily,
      fontWeight = FontWeight.SemiBold,
      fontSize = (16f * s).sp,
      lineHeight = (22f * s).sp,
    ),
    bodyLarge = TextStyle(
      fontFamily = PlusJakartaSansFamily,
      fontWeight = FontWeight.Normal,
      fontSize = (15f * s).sp,
      lineHeight = (22f * s).sp,
    ),
    bodyMedium = TextStyle(
      fontFamily = PlusJakartaSansFamily,
      fontWeight = FontWeight.Normal,
      fontSize = (13.5f * s).sp,
      lineHeight = (20f * s).sp,
    ),
    labelLarge = TextStyle(
      fontFamily = PlusJakartaSansFamily,
      fontWeight = FontWeight.SemiBold,
      fontSize = (13f * s).sp,
      lineHeight = (18f * s).sp,
    ),
    labelMedium = TextStyle(
      fontFamily = PlusJakartaSansFamily,
      fontWeight = FontWeight.Medium,
      fontSize = (12f * s).sp,
      lineHeight = (16f * s).sp,
    ),
    labelSmall = TextStyle(
      fontFamily = JetBrainsMonoFamily,
      fontWeight = FontWeight.Normal,
      fontSize = (11f * s).sp,
      lineHeight = (15f * s).sp,
    ),
  )
}
