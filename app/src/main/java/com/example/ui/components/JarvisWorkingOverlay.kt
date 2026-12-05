package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.model.AiActivityState
import com.example.data.model.AnimationPreset
import com.example.services.TouchVisualEvent
import com.example.services.TouchVisualType
import com.example.ui.theme.LocalCosmicTheme
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun JarvisWorkingHud(
  activity: AiActivityState,
  preset: AnimationPreset,
  speed: Float,
  intensity: Float,
  customMediaUri: String,
  statusDetail: String,
  onStop: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalCosmicTheme.current
  val isBusy = activity != AiActivityState.IDLE && activity != AiActivityState.COMPLETED && activity != AiActivityState.ERROR

  AnimatedVisibility(visible = isBusy, modifier = modifier) {
    val durationMs = (2400f / speed.coerceIn(0.25f, 3f)).roundToInt().coerceAtLeast(600)
    val transition = rememberInfiniteTransition(label = "jarvis_hud")
    val phase by transition.animateFloat(
      initialValue = 0f,
      targetValue = 360f,
      animationSpec = infiniteRepeatable(tween(durationMs, easing = LinearEasing), RepeatMode.Restart),
      label = "phase",
    )
    val pulse by transition.animateFloat(
      initialValue = 0.6f,
      targetValue = 1.0f,
      animationSpec = infiniteRepeatable(tween(durationMs / 2, easing = LinearEasing), RepeatMode.Reverse),
      label = "pulse",
    )

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(20.dp))
        .background(
          Brush.horizontalGradient(
            listOf(tokens.card, tokens.surface, tokens.card),
          ),
        )
        .border(1.dp, tokens.primary.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
        .padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(modifier = Modifier.size(50.dp), contentAlignment = Alignment.Center) {
        if (preset == AnimationPreset.CUSTOM_MEDIA && customMediaUri.isNotBlank()) {
          AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(customMediaUri).build(),
            contentDescription = "Custom AI working animation",
            contentScale = ContentScale.Crop,
            modifier = Modifier
              .size(46.dp)
              .clip(CircleShape),
          )
        } else {
          Image(
            painter = painterResource(id = R.drawable.img_jarvis_core),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
              .size(34.dp)
              .clip(CircleShape),
          )
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
          val center = Offset(size.width / 2f, size.height / 2f)
          val r = size.minDimension / 2f - 2f
          val activeColor = when (activity) {
            AiActivityState.CODING -> tokens.tertiary
            AiActivityState.REASONING -> tokens.secondary
            AiActivityState.COLLABORATION -> tokens.quaternary
            AiActivityState.IMAGE_GEN -> tokens.accent
            else -> tokens.primary
          }

          when (preset) {
            AnimationPreset.JARVIS_HUD, AnimationPreset.ENERGY_RINGS -> {
              rotate(phase, center) {
                drawArc(
                  color = activeColor.copy(alpha = 0.9f * intensity.coerceAtMost(1.2f)),
                  startAngle = 0f,
                  sweepAngle = 115f,
                  useCenter = false,
                  style = Stroke(width = 3.2f),
                )
                drawArc(
                  color = tokens.secondary.copy(alpha = 0.8f),
                  startAngle = 180f,
                  sweepAngle = 100f,
                  useCenter = false,
                  style = Stroke(width = 2.6f),
                )
              }
              rotate(-phase * 1.4f, center) {
                drawCircle(
                  color = activeColor.copy(alpha = 0.45f * pulse),
                  radius = r * 0.72f,
                  style = Stroke(width = 1.6f),
                )
              }
            }
            AnimationPreset.PARTICLE_FIELD -> {
              for (i in 0 until 8) {
                val angleRad = Math.toRadians((phase + i * 45f).toDouble())
                val px = center.x + (r * 0.85f * cos(angleRad)).toFloat()
                val py = center.y + (r * 0.85f * sin(angleRad)).toFloat()
                drawCircle(
                  color = if (i % 2 == 0) activeColor else tokens.secondary,
                  radius = 3.2f * pulse,
                  center = Offset(px, py),
                )
              }
            }
            else -> {
              rotate(phase, center) {
                drawArc(
                  brush = Brush.sweepGradient(listOf(activeColor, tokens.secondary, Color.Transparent)),
                  startAngle = 0f,
                  sweepAngle = 290f,
                  useCenter = false,
                  style = Stroke(width = 3.5f),
                )
              }
            }
          }
        }
      }

      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = activity.label,
          style = MaterialTheme.typography.titleMedium,
          color = tokens.primary,
        )
        Text(
          text = statusDetail.ifBlank { "Executing ${preset.label} pipeline..." },
          style = MaterialTheme.typography.bodyMedium,
          color = tokens.text,
          maxLines = 2,
        )
      }

      if (onStop != null) {
        FilledTonalIconButton(
          onClick = onStop,
          modifier = Modifier.testTag("stop_generation_button"),
        ) {
          Icon(Icons.Default.Stop, contentDescription = "Stop AI generation", tint = tokens.quaternary)
        }
      }
    }
  }
}

@Composable
fun TouchVisualIndicatorLayer(
  event: TouchVisualEvent?,
  modifier: Modifier = Modifier,
) {
  if (event == null) return
  val tokens = LocalCosmicTheme.current
  val transition = rememberInfiniteTransition(label = "touch_ripple")
  val scale by transition.animateFloat(
    initialValue = 0.7f,
    targetValue = 1.35f,
    animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
    label = "ripple",
  )

  Box(modifier = modifier.fillMaxSize()) {
    Box(
      modifier = Modifier
        .offset { IntOffset((event.x - 44).roundToInt(), (event.y - 44).roundToInt()) }
        .size(88.dp),
      contentAlignment = Alignment.Center,
    ) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        drawCircle(
          color = tokens.primary.copy(alpha = 0.35f),
          radius = (size.minDimension / 2.2f) * scale,
        )
        drawCircle(
          color = tokens.primary,
          radius = 12f,
        )
      }
      if (event.label.isNotBlank()) {
        Text(
          text = when (event.type) {
            TouchVisualType.TAP_RIPPLE -> "TAP: ${event.label}"
            TouchVisualType.SCROLL_SWIPE -> "SCROLL: ${event.label}"
            TouchVisualType.TYPING -> "TYPING"
            TouchVisualType.CURSOR_MOVE -> event.label
          },
          style = MaterialTheme.typography.labelSmall,
          color = tokens.text,
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .clip(RoundedCornerShape(8.dp))
            .background(tokens.surface.copy(alpha = 0.9f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        )
      }
    }
  }
}
