package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val LocalCosmicTheme = staticCompositionLocalOf { CosmicDefaultTokens }

private val CosmicShapes = Shapes(
  extraSmall = RoundedCornerShape(8.dp),
  small = RoundedCornerShape(12.dp),
  medium = RoundedCornerShape(18.dp),
  large = RoundedCornerShape(24.dp),
  extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun CosmicTheme(
  tokens: CosmicThemeTokens = CosmicDefaultTokens,
  content: @Composable () -> Unit,
) {
  val colorScheme = if (tokens.darkMode) {
    darkColorScheme(
      primary = tokens.primary,
      onPrimary = Color(0xFF04111E),
      primaryContainer = tokens.primary.copy(alpha = 0.22f),
      onPrimaryContainer = tokens.text,
      secondary = tokens.secondary,
      onSecondary = Color.White,
      secondaryContainer = tokens.secondary.copy(alpha = 0.22f),
      onSecondaryContainer = tokens.text,
      tertiary = tokens.tertiary,
      onTertiary = Color(0xFF04111E),
      background = tokens.background,
      onBackground = tokens.text,
      surface = tokens.surface,
      onSurface = tokens.text,
      surfaceVariant = tokens.card,
      onSurfaceVariant = tokens.icon,
      outline = tokens.border,
      outlineVariant = tokens.border.copy(alpha = 0.5f),
    )
  } else {
    lightColorScheme(
      primary = tokens.primary,
      onPrimary = Color.White,
      primaryContainer = tokens.primary.copy(alpha = 0.14f),
      onPrimaryContainer = tokens.text,
      secondary = tokens.secondary,
      onSecondary = Color.White,
      secondaryContainer = tokens.secondary.copy(alpha = 0.14f),
      onSecondaryContainer = tokens.text,
      tertiary = tokens.tertiary,
      onTertiary = Color.White,
      background = tokens.background,
      onBackground = tokens.text,
      surface = tokens.surface,
      onSurface = tokens.text,
      surfaceVariant = tokens.card,
      onSurfaceVariant = tokens.icon,
      outline = tokens.border,
      outlineVariant = tokens.border.copy(alpha = 0.5f),
    )
  }

  CompositionLocalProvider(LocalCosmicTheme provides tokens) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = Typography,
      shapes = CosmicShapes,
      content = content,
    )
  }
}

@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = true,
  dynamicColor: Boolean = false,
  content: @Composable () -> Unit,
) {
  CosmicTheme(tokens = CosmicDefaultTokens, content = content)
}
