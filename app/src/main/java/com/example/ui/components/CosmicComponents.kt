package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.model.AnimationPreset
import com.example.services.TouchVisualPoint
import com.example.ui.theme.LocalCosmicTheme
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@Composable
fun CosmicOrbPreview(
  preset: AnimationPreset,
  speed: Float = 1.0f,
  intensity: Float = 0.85f,
  customMediaUri: String = "",
  isBusy: Boolean = false,
  size: Dp = 68.dp,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalCosmicTheme.current
  val durationMs = (2800f / speed.coerceIn(0.4f, 2.8f)).toInt().coerceIn(750, 5000)
  val transition = rememberInfiniteTransition(label = "cosmic_orb_preview")
  val angle by transition.animateFloat(
    initialValue = 0f,
    targetValue = 360f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = durationMs, easing = LinearEasing),
      repeatMode = RepeatMode.Restart,
    ),
    label = "orb_angle",
  )
  val pulse by transition.animateFloat(
    initialValue = 0.72f,
    targetValue = 1.0f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = (durationMs / 2).coerceAtLeast(450), easing = LinearEasing),
      repeatMode = RepeatMode.Reverse,
    ),
    label = "orb_pulse",
  )

  val activePrimary = if (isBusy) tokens.secondary else tokens.primary
  val context = LocalContext.current

  Box(
    modifier = modifier.size(size),
    contentAlignment = Alignment.Center,
  ) {
    if (preset == AnimationPreset.CUSTOM_MEDIA && customMediaUri.isNotBlank()) {
      AsyncImage(
        model = ImageRequest.Builder(context).data(customMediaUri).build(),
        contentDescription = "Custom AI orb media",
        contentScale = ContentScale.Crop,
        modifier = Modifier
          .fillMaxSize(0.76f)
          .clip(CircleShape),
      )
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
      val radius = min(this.size.width, this.size.height) * 0.44f
      val center = Offset(this.size.width / 2f, this.size.height / 2f)

      // Ambient glow
      drawCircle(
        color = activePrimary.copy(alpha = (0.24f * intensity * pulse).coerceIn(0.08f, 0.48f)),
        radius = radius * 1.15f,
        center = center,
      )

      if (preset != AnimationPreset.CUSTOM_MEDIA || customMediaUri.isBlank()) {
        drawCircle(
          brush = Brush.radialGradient(
            colors = listOf(tokens.surface.copy(alpha = 0.96f), tokens.background),
            center = center,
            radius = radius,
          ),
          radius = radius,
          center = center,
        )
      }

      when (preset) {
        AnimationPreset.JARVIS_HUD -> {
          rotate(degrees = angle, pivot = center) {
            for (s in listOf(0f, 120f, 240f)) {
              drawArc(
                color = activePrimary,
                startAngle = s,
                sweepAngle = 78f,
                useCenter = false,
                style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round),
              )
            }
          }
          rotate(degrees = -angle * 1.4f, pivot = center) {
            drawCircle(
              color = tokens.tertiary.copy(alpha = 0.7f),
              radius = radius * 0.56f,
              center = center,
              style = Stroke(width = 1.8.dp.toPx()),
            )
          }
          drawCircle(color = activePrimary, radius = radius * 0.16f * pulse, center = center)
        }

        AnimationPreset.ENERGY_RINGS -> {
          rotate(degrees = angle, pivot = center) {
            drawArc(
              brush = Brush.sweepGradient(listOf(activePrimary, tokens.secondary, Color.Transparent)),
              startAngle = 0f,
              sweepAngle = 250f,
              useCenter = false,
              style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
            )
          }
          drawCircle(
            color = tokens.tertiary.copy(alpha = 0.8f * pulse),
            radius = radius * 0.48f,
            center = center,
            style = Stroke(width = 2.dp.toPx()),
          )
          drawCircle(color = activePrimary, radius = radius * 0.14f, center = center)
        }

        AnimationPreset.PARTICLE_FIELD -> {
          for (i in 0 until 8) {
            val rad = Math.toRadians((angle + i * 45f).toDouble())
            val px = center.x + (radius * 0.72f * cos(rad)).toFloat()
            val py = center.y + (radius * 0.72f * sin(rad)).toFloat()
            drawCircle(
              color = if (i % 2 == 0) activePrimary else tokens.secondary,
              radius = 3.2.dp.toPx() * pulse,
              center = Offset(px, py),
            )
          }
          drawCircle(color = activePrimary.copy(alpha = 0.85f), radius = radius * 0.22f * pulse, center = center)
        }

        AnimationPreset.HOLOGRAPHIC -> {
          for (i in -2..2) {
            val bx = center.x + i * (radius * 0.24f)
            val amp = 0.35f + 0.65f * abs(sin(Math.toRadians((angle * 1.5f + i * 48f).toDouble()))).toFloat()
            val halfH = radius * 0.52f * amp
            drawLine(
              color = if (i % 2 == 0) activePrimary else tokens.tertiary,
              start = Offset(bx, center.y - halfH),
              end = Offset(bx, center.y + halfH),
              strokeWidth = 3.dp.toPx(),
              cap = StrokeCap.Round,
            )
          }
        }

        AnimationPreset.NEBULA_WAVE -> {
          rotate(degrees = angle, pivot = center) {
            drawCircle(
              brush = Brush.sweepGradient(listOf(activePrimary, tokens.secondary, tokens.tertiary, activePrimary)),
              radius = radius * 0.84f,
              center = center,
              style = Stroke(width = 4.dp.toPx()),
            )
          }
          drawCircle(color = tokens.tertiary.copy(alpha = 0.85f), radius = radius * 0.22f * pulse, center = center)
        }

        else -> {
          rotate(degrees = angle, pivot = center) {
            drawArc(
              brush = Brush.sweepGradient(listOf(Color.Transparent, activePrimary, tokens.secondary, activePrimary)),
              startAngle = 0f,
              sweepAngle = 300f,
              useCenter = false,
              style = Stroke(width = 3.8.dp.toPx(), cap = StrokeCap.Round),
            )
          }
          if (preset != AnimationPreset.CUSTOM_MEDIA || customMediaUri.isBlank()) {
            drawCircle(color = activePrimary, radius = radius * 0.22f * pulse, center = center)
            drawCircle(color = Color.White, radius = radius * 0.08f, center = center)
          }
        }
      }
    }
  }
}

@Composable
fun TouchVisualIndicatorLayer(point: TouchVisualPoint?) {
  if (point == null) return
  if (System.currentTimeMillis() - point.timestampMs > 1800L) return
  val tokens = LocalCosmicTheme.current
  val density = LocalDensity.current
  val halfSize = with(density) { 22.dp.roundToPx() }

  Box(modifier = Modifier.fillMaxSize()) {
    Box(
      modifier = Modifier
        .offset { IntOffset((point.xPx - halfSize).toInt(), (point.yPx - halfSize).toInt()) }
        .size(44.dp)
        .border(2.dp, tokens.primary, CircleShape)
        .background(tokens.primary.copy(alpha = 0.18f), CircleShape),
    )
    Text(
      text = point.label,
      color = tokens.text,
      fontSize = 11.sp,
      modifier = Modifier
        .offset { IntOffset(point.xPx.toInt(), (point.yPx + halfSize).toInt()) }
        .background(tokens.surface.copy(alpha = 0.9f), RoundedCornerShape(8.dp))
        .padding(horizontal = 8.dp, vertical = 4.dp),
    )
  }
}
