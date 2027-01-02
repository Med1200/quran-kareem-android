package com.quran.labs.androidquran.common.ui.core

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.quran.mobile.common.ui.core.R

val AppAmiriFont = FontFamily(
  Font(R.font.amiri_regular, FontWeight.Normal),
  Font(R.font.amiri_regular, FontWeight.Medium),
  Font(R.font.amiri_bold, FontWeight.SemiBold),
  Font(R.font.amiri_bold, FontWeight.Bold)
)

val Roboto = AppAmiriFont

val AppTypography = Typography(
  labelLarge = TextStyle(
    fontFamily = AppAmiriFont,
    fontWeight = FontWeight.Medium,
    letterSpacing = 0.sp,
    lineHeight = 18.sp,
    fontSize = 12.5.sp
  ),
  labelMedium = TextStyle(
    fontFamily = AppAmiriFont,
    fontWeight = FontWeight.Medium,
    letterSpacing = 0.sp,
    lineHeight = 15.sp,
    fontSize = 11.sp
  ),
  labelSmall = TextStyle(
    fontFamily = AppAmiriFont,
    fontWeight = FontWeight.Medium,
    letterSpacing = 0.sp,
    lineHeight = 14.sp,
    fontSize = 10.sp
  ),
  bodyLarge = TextStyle(
    fontFamily = AppAmiriFont,
    fontWeight = FontWeight.Normal,
    letterSpacing = 0.sp,
    lineHeight = 20.sp,
    fontSize = 14.sp
  ),
  bodyMedium = TextStyle(
    fontFamily = AppAmiriFont,
    fontWeight = FontWeight.Normal,
    letterSpacing = 0.sp,
    lineHeight = 18.sp,
    fontSize = 12.5.sp
  ),
  bodySmall = TextStyle(
    fontFamily = AppAmiriFont,
    fontWeight = FontWeight.Normal,
    letterSpacing = 0.sp,
    lineHeight = 15.sp,
    fontSize = 11.sp
  ),
  headlineLarge = TextStyle(
    fontFamily = AppAmiriFont,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.sp,
    lineHeight = 32.sp,
    fontSize = 24.sp
  ),
  headlineMedium = TextStyle(
    fontFamily = AppAmiriFont,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.sp,
    lineHeight = 28.sp,
    fontSize = 20.sp
  ),
  headlineSmall = TextStyle(
    fontFamily = AppAmiriFont,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.sp,
    lineHeight = 24.sp,
    fontSize = 18.sp
  ),
  displayLarge = TextStyle(
    fontFamily = AppAmiriFont,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.sp,
    lineHeight = 48.sp,
    fontSize = 40.sp
  ),
  displayMedium = TextStyle(
    fontFamily = AppAmiriFont,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.sp,
    lineHeight = 40.sp,
    fontSize = 32.sp
  ),
  displaySmall = TextStyle(
    fontFamily = AppAmiriFont,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.sp,
    lineHeight = 34.sp,
    fontSize = 26.sp
  ),
  titleLarge = TextStyle(
    fontFamily = AppAmiriFont,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.sp,
    lineHeight = 24.sp,
    fontSize = 18.sp
  ),
  titleMedium = TextStyle(
    fontFamily = AppAmiriFont,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.sp,
    lineHeight = 20.sp,
    fontSize = 14.sp
  ),
  titleSmall = TextStyle(
    fontFamily = AppAmiriFont,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.sp,
    lineHeight = 18.sp,
    fontSize = 12.5.sp
  ),
)
