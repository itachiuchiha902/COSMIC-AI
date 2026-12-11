package com.example.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.data.model.BuiltInCatalog
import com.example.data.model.CosmicThemeProfile
import com.example.data.model.ThemeAppearanceMode

data class CosmicThemeTokens(
  val primary: Color = LegendRedGlow,
  val secondary: Color = LegendCrimsonPulse,
  val tertiary: Color = LegendEmber,
  val quaternary: Color = LegendCoral,
  val background: Color = LegendObsidianVoid,
  val surface: Color = LegendSurfaceBlack,
  val text: Color = LegendSnowText,
  val icon: Color = LegendMutedIcon,
  val border: Color = LegendBorderCrimson,
  val isDark: Boolean = true,
) {
  companion object {
    fun resolveIsDark(
      appearanceMode: ThemeAppearanceMode,
      systemDark: Boolean,
    ): Boolean = when (appearanceMode) {
      ThemeAppearanceMode.SYSTEM -> systemDark
      ThemeAppearanceMode.DARK -> true
      ThemeAppearanceMode.LIGHT -> false
    }

    fun fromProfile(
      p: CosmicThemeProfile,
      appearanceMode: ThemeAppearanceMode = ThemeAppearanceMode.DARK,
      systemDark: Boolean = true,
    ): CosmicThemeTokens {
      val resolvedDark = resolveIsDark(appearanceMode, systemDark)
      if (!resolvedDark) {
        val lightPrimary = when (p.id) {
          "legend_crimson" -> Color(0xFFE11D48)
          "solar_gold" -> Color(0xFFD97706)
          "cosmic_nebula" -> Color(0xFF0284C7)
          "emerald_matrix" -> Color(0xFF059669)
          "royal_purple" -> Color(0xFF9333EA)
          else -> Color(p.primaryArgb)
        }
        val lightSecondary = when (p.id) {
          "legend_crimson" -> Color(0xFFFB7185)
          "solar_gold" -> Color(0xFFE11D48)
          "cosmic_nebula" -> Color(0xFF7C3AED)
          "emerald_matrix" -> Color(0xFF0891B2)
          "royal_purple" -> Color(0xFFDB2777)
          else -> Color(p.secondaryArgb)
        }
        val lightTertiary = when (p.id) {
          "legend_crimson" -> Color(0xFFEA580C)
          "solar_gold" -> Color(0xFF059669)
          "cosmic_nebula" -> Color(0xFF0D9488)
          "emerald_matrix" -> Color(0xFF65A30D)
          "royal_purple" -> Color(0xFF0284C7)
          else -> Color(p.tertiaryArgb)
        }
        val lightQuaternary = when (p.id) {
          "legend_crimson" -> Color(0xFFDC2626)
          else -> Color(p.quaternaryArgb)
        }
        val baseWhite = Color(0xFFFFFFFF)
        val elevatedWhite = Color(0xFFF6F7FB)
        val hairlineBorder = lightPrimary.copy(alpha = 0.22f).compositeOver(Color(0xFFE5E7EB))
        return CosmicThemeTokens(
          primary = lightPrimary,
          secondary = lightSecondary,
          tertiary = lightTertiary,
          quaternary = lightQuaternary,
          background = baseWhite,
          surface = elevatedWhite,
          text = Color(0xFF111318),
          icon = Color(0xFF525866),
          border = hairlineBorder,
          isDark = false,
        )
      }

      // Dark mode: use native dark profile colors, or cleanly adapt light-only profiles (e.g. Arctic Daylight) to dark
      return if (p.isDark) {
        CosmicThemeTokens(
          primary = Color(p.primaryArgb),
          secondary = Color(p.secondaryArgb),
          tertiary = Color(p.tertiaryArgb),
          quaternary = Color(p.quaternaryArgb),
          background = Color(p.backgroundArgb),
          surface = Color(p.surfaceArgb),
          text = Color(p.textArgb),
          icon = if (p.id == "legend_crimson") Color(0xFFB3A3A8) else Color(0xFF94A3B8),
          border = Color(p.borderArgb),
          isDark = true,
        )
      } else {
        val primary = Color(p.primaryArgb)
        CosmicThemeTokens(
          primary = primary,
          secondary = Color(p.secondaryArgb),
          tertiary = Color(p.tertiaryArgb),
          quaternary = Color(p.quaternaryArgb),
          background = Color(0xFF060A13),
          surface = Color(0xFF0F172A),
          text = Color(0xFFF8FAFC),
          icon = Color(0xFF94A3B8),
          border = primary.copy(alpha = 0.30f).compositeOver(Color(0xFF1E293B)),
          isDark = true,
        )
      }
    }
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
  val view = LocalView.current
  if (!view.isInEditMode) {
    SideEffect {
      val window = (view.context as? Activity)?.window
      if (window != null) {
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !tokens.isDark
        controller.isAppearanceLightNavigationBars = !tokens.isDark
      }
    }
  }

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
