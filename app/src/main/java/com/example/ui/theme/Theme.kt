package com.example.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.example.data.model.BuiltInCatalog
import com.example.data.model.CosmicThemeProfile

data class CosmicThemeTokens(
  val primary: Color = CosmicCyan,
  val secondary: Color = CosmicViolet,
  val tertiary: Color = CosmicTeal,
  val quaternary: Color = CosmicCoral,
  val background: Color = CosmicDeepVoid,
  val surface: Color = CosmicSurfaceSlate,
  val text: Color = CosmicSnowText,
  val icon: Color = CosmicMutedIcon,
  val border: Color = CosmicBorderSlate,
  val isDark: Boolean = true,
) {
  companion object {
    fun fromProfile(p: CosmicThemeProfile): CosmicThemeTokens = CosmicThemeTokens(
      primary = Color(p.primaryArgb),
      secondary = Color(p.secondaryArgb),
      tertiary = Color(p.tertiaryArgb),
      quaternary = Color(p.quaternaryArgb),
      background = Color(p.backgroundArgb),
      surface = Color(p.surfaceArgb),
      text = Color(p.textArgb),
      icon = if (p.isDark) Color(0xFF94A3B8) else Color(0xFF475569),
      border = Color(p.borderArgb),
      isDark = p.isDark,
    )
  }
}

val CosmicDefaultTokens = CosmicThemeTokens.fromProfile(BuiltInCatalog.themes.first())

val LocalCosmicTheme = staticCompositionLocalOf { CosmicDefaultTokens }

@Composable
fun CosmicTheme(
  tokens: CosmicThemeTokens,
  fontScale: Float = 1.0f,
  useDynamicColor: Boolean = false,
  content: @Composable () -> Unit,
) {
  val context = LocalContext.current
  val m3Scheme = when {
    useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
      if (tokens.isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    tokens.isDark -> darkColorScheme(
      primary = tokens.primary,
      secondary = tokens.secondary,
      tertiary = tokens.tertiary,
      error = tokens.quaternary,
      background = tokens.background,
      surface = tokens.surface,
      onBackground = tokens.text,
      onSurface = tokens.text,
      outline = tokens.border,
    )
    else -> lightColorScheme(
      primary = tokens.primary,
      secondary = tokens.secondary,
      tertiary = tokens.tertiary,
      error = tokens.quaternary,
      background = tokens.background,
      surface = tokens.surface,
      onBackground = tokens.text,
      onSurface = tokens.text,
      outline = tokens.border,
    )
  }

  CompositionLocalProvider(LocalCosmicTheme provides tokens) {
    MaterialTheme(
      colorScheme = m3Scheme,
      typography = cosmicTypography(fontScale),
      content = content,
    )
  }
}
