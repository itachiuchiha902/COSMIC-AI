package com.example.ui.theme

import androidx.compose.ui.graphics.Color

data class CosmicThemeTokens(
  val id: String,
  val name: String,
  val primary: Color,
  val secondary: Color,
  val tertiary: Color,
  val quaternary: Color,
  val background: Color,
  val surface: Color,
  val card: Color,
  val text: Color,
  val icon: Color,
  val border: Color,
  val accent: Color,
  val darkMode: Boolean = true,
)

val CosmicDefaultTokens = CosmicThemeTokens(
  id = "theme_cosmic",
  name = "Cosmic",
  primary = Color(0xFF38BDF8),
  secondary = Color(0xFFA855F7),
  tertiary = Color(0xFF22D3EE),
  quaternary = Color(0xFFF472B6),
  background = Color(0xFF070916),
  surface = Color(0xFF10152D),
  card = Color(0xFF171E3E),
  text = Color(0xFFF1F5F9),
  icon = Color(0xFF94A3B8),
  border = Color(0xFF2B3666),
  accent = Color(0xFF6366F1),
  darkMode = true,
)

val Purple80 = Color(0xFF38BDF8)
val PurpleGrey80 = Color(0xFFA855F7)
val Pink80 = Color(0xFFF472B6)
val Purple40 = Color(0xFF0284C7)
val PurpleGrey40 = Color(0xFF7E22CE)
val Pink40 = Color(0xFFDB2777)
