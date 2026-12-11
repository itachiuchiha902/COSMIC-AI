package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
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
import com.example.ui.theme.LegendCrimsonPulse
import com.example.ui.theme.LegendEmber
import com.example.ui.theme.LegendRedGlow
import com.example.ui.theme.LocalCosmicTheme
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.launch

@Composable
fun CosmicOrbPreview(
  preset: AnimationPreset,
  speed: Float = 1.0f,
  intensity: Float = 0.95f,
  customMediaUri: String = "",
  isBusy: Boolean = false,
  size: Dp = 68.dp,
  modifier: Modifier = Modifier,
  onOrbInteract: (() -> Unit)? = null,
) {
  val tokens = LocalCosmicTheme.current
  val scope = rememberCoroutineScope()
  val durationMs = (2800f / speed.coerceIn(0.4f, 2.8f)).toInt().coerceIn(750, 5000)
  val transition = rememberInfiniteTransition(label = "legend_orb_preview")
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
    initialValue = 0.74f,
    targetValue = 1.04f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = (durationMs / 2).coerceAtLeast(450), easing = FastOutSlowInEasing),
      repeatMode = RepeatMode.Reverse,
    ),
    label = "orb_pulse",
  )
  val idleWave by transition.animateFloat(
    initialValue = 0f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = (durationMs * 0.95f).toInt().coerceAtLeast(1200), easing = LinearEasing),
      repeatMode = RepeatMode.Restart,
    ),
    label = "idle_wave",
  )

  var isPressed by remember { mutableStateOf(false) }
  var dragOffsetX by remember { mutableFloatStateOf(0f) }
  var dragOffsetY by remember { mutableFloatStateOf(0f) }
  var dragHeadingRad by remember { mutableFloatStateOf(0f) }
  val shockwave = remember { Animatable(0f) }
  val spinBoost = remember { Animatable(0f) }
  val flareBoost = remember { Animatable(0f) }

  val smoothOffsetX by animateFloatAsState(
    targetValue = dragOffsetX,
    animationSpec = tween(durationMillis = 120),
    label = "orb_drag_x",
  )
  val smoothOffsetY by animateFloatAsState(
    targetValue = dragOffsetY,
    animationSpec = tween(durationMillis = 120),
    label = "orb_drag_y",
  )
  val pressScale by animateFloatAsState(
    targetValue = if (isPressed) 0.90f else 1.0f,
    animationSpec = tween(durationMillis = 110),
    label = "orb_press_scale",
  )

  fun fireInteractionBurst(spinKick: Float = 160f) {
    scope.launch {
      shockwave.snapTo(0f)
      shockwave.animateTo(1f, animationSpec = tween(680, easing = FastOutSlowInEasing))
    }
    scope.launch {
      flareBoost.snapTo(1f)
      flareBoost.animateTo(0f, animationSpec = tween(720, easing = FastOutSlowInEasing))
    }
    scope.launch {
      val start = spinBoost.value
      spinBoost.animateTo(start + spinKick, animationSpec = tween(780, easing = FastOutSlowInEasing))
    }
  }

  val activePrimary = if (isBusy) tokens.secondary else tokens.primary
  val context = LocalContext.current
  val effectiveAngle = angle + spinBoost.value
  val dragMag = hypot(smoothOffsetX.toDouble(), smoothOffsetY.toDouble()).toFloat().coerceIn(0f, 18f)

  Box(
    modifier = modifier
      .size(size)
      .clip(CircleShape)
      .pointerInput(Unit) {
        detectTapGestures(
          onPress = {
            isPressed = true
            fireInteractionBurst(130f)
            tryAwaitRelease()
            isPressed = false
            fireInteractionBurst(90f)
          },
          onTap = {
            fireInteractionBurst(200f)
            onOrbInteract?.invoke()
          },
        )
      }
      .pointerInput(Unit) {
        detectDragGestures(
          onDragStart = {
            isPressed = true
            fireInteractionBurst(120f)
          },
          onDragEnd = {
            isPressed = false
            dragOffsetX = 0f
            dragOffsetY = 0f
            fireInteractionBurst(180f)
          },
          onDragCancel = {
            isPressed = false
            dragOffsetX = 0f
            dragOffsetY = 0f
          },
          onDrag = { change, dragAmount ->
            change.consume()
            dragOffsetX = (dragOffsetX + dragAmount.x * 0.35f).coerceIn(-14f, 14f)
            dragOffsetY = (dragOffsetY + dragAmount.y * 0.35f).coerceIn(-14f, 14f)
            dragHeadingRad = atan2(dragAmount.y.toDouble(), dragAmount.x.toDouble()).toFloat()
            scope.launch {
              flareBoost.snapTo(0.85f)
              spinBoost.snapTo(spinBoost.value + hypot(dragAmount.x, dragAmount.y) * 1.4f)
            }
          },
        )
      },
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
      val radius = min(this.size.width, this.size.height) * 0.41f * pressScale
      val center = Offset(
        this.size.width / 2f + smoothOffsetX * 0.45f,
        this.size.height / 2f + smoothOffsetY * 0.45f,
      )
      val burstAlpha = flareBoost.value

      // Ambient glow (boosted on interaction)
      val glowColor = if (preset == AnimationPreset.LEGEND) LegendRedGlow else activePrimary
      drawCircle(
        brush = Brush.radialGradient(
          colors = listOf(
            glowColor.copy(alpha = (0.34f * intensity * pulse + burstAlpha * 0.32f).coerceIn(0.10f, 0.75f)),
            Color.Transparent,
          ),
          center = center,
          radius = radius * (1.35f + burstAlpha * 0.25f),
        ),
        radius = radius * (1.35f + burstAlpha * 0.25f),
        center = center,
      )

      if (preset != AnimationPreset.CUSTOM_MEDIA || customMediaUri.isBlank()) {
        val coreBaseColors = if (preset == AnimationPreset.LEGEND) {
          listOf(Color(0xFF1A0408), Color(0xFF050507))
        } else {
          listOf(tokens.surface.copy(alpha = 0.96f), tokens.background)
        }
        drawCircle(
          brush = Brush.radialGradient(
            colors = coreBaseColors,
            center = center,
            radius = radius,
          ),
          radius = radius,
          center = center,
        )
      }

      when (preset) {
        AnimationPreset.LEGEND -> {
          // Idle expanding heartbeat wave
          val idleWaveR = radius * (0.72f + idleWave * 0.48f)
          drawCircle(
            color = LegendRedGlow.copy(alpha = (1f - idleWave) * 0.42f * intensity),
            radius = idleWaveR,
            center = center,
            style = Stroke(width = 1.6.dp.toPx()),
          )

          // Interactive shockwave ring on tap / drag / release
          if (shockwave.value in 0.01f..0.99f) {
            val sR = radius * (0.55f + shockwave.value * 0.85f)
            drawCircle(
              color = LegendCrimsonPulse.copy(alpha = (1f - shockwave.value) * 0.88f),
              radius = sR,
              center = center,
              style = Stroke(width = 2.8.dp.toPx()),
            )
          }

          // Outer Red + Black sweeping glow ring
          rotate(degrees = effectiveAngle, pivot = center) {
            drawCircle(
              brush = Brush.sweepGradient(
                listOf(
                  Color.Transparent,
                  LegendRedGlow.copy(alpha = 0.95f),
                  LegendCrimsonPulse,
                  Color(0xFF050507),
                  LegendRedGlow.copy(alpha = 0.85f),
                ),
                center = center,
              ),
              radius = radius * 0.96f,
              center = center,
              style = Stroke(width = (3.4 + burstAlpha * 1.4).dp.toPx(), cap = StrokeCap.Round),
            )
          }

          // Counter-rotating obsidian-crimson inner arc segments
          rotate(degrees = -effectiveAngle * 1.55f, pivot = center) {
            for (degStart in listOf(0f, 120f, 240f)) {
              drawArc(
                color = LegendEmber.copy(alpha = 0.86f),
                startAngle = degStart,
                sweepAngle = 74f,
                useCenter = false,
                topLeft = Offset(center.x - radius * 0.68f, center.y - radius * 0.68f),
                size = androidx.compose.ui.geometry.Size(radius * 1.36f, radius * 1.36f),
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round),
              )
            }
          }

          // Orbiting red energy sparks + directional drag comet trail
          for (i in 0 until 4) {
            val sparkRad = Math.toRadians((effectiveAngle * 1.25f + i * 90f).toDouble())
            val sx = center.x + (radius * 0.84f * cos(sparkRad)).toFloat()
            val sy = center.y + (radius * 0.84f * sin(sparkRad)).toFloat()
            drawCircle(
              color = if (i % 2 == 0) LegendRedGlow else Color(0xFFFF8A80),
              radius = (2.1f + burstAlpha * 1.5f).dp.toPx() * pulse,
              center = Offset(sx, sy),
            )
          }

          if (dragMag > 1.2f) {
            val tailAngle = dragHeadingRad + Math.PI.toFloat()
            for (t in 1..3) {
              val tx = center.x + cos(tailAngle) * (radius * 0.25f * t)
              val ty = center.y + sin(tailAngle) * (radius * 0.25f * t)
              drawCircle(
                color = LegendRedGlow.copy(alpha = (0.55f - t * 0.14f).coerceAtLeast(0.1f)),
                radius = (4.2f - t * 0.9f).dp.toPx(),
                center = Offset(tx, ty),
              )
            }
          }

          // Obsidian core with glowing crimson heart
          drawCircle(
            brush = Brush.radialGradient(
              colors = listOf(
                Color(0xFFFF334B).copy(alpha = (0.95f + burstAlpha * 0.05f)),
                LegendRedGlow.copy(alpha = 0.72f),
                Color(0xFF0A0305),
              ),
              center = center,
              radius = radius * (0.34f + burstAlpha * 0.10f) * pulse,
            ),
            radius = radius * (0.34f + burstAlpha * 0.10f) * pulse,
            center = center,
          )
          drawCircle(
            color = Color(0xFFFFD6DC),
            radius = radius * (0.09f + burstAlpha * 0.04f),
            center = center,
          )
        }

        AnimationPreset.JARVIS_HUD -> {
          rotate(degrees = effectiveAngle, pivot = center) {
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
          rotate(degrees = -effectiveAngle * 1.4f, pivot = center) {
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
          rotate(degrees = effectiveAngle, pivot = center) {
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
            val rad = Math.toRadians((effectiveAngle + i * 45f).toDouble())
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
            val amp = 0.35f + 0.65f * abs(sin(Math.toRadians((effectiveAngle * 1.5f + i * 48f).toDouble()))).toFloat()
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
          rotate(degrees = effectiveAngle, pivot = center) {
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
          if (shockwave.value in 0.01f..0.99f) {
            drawCircle(
              color = activePrimary.copy(alpha = (1f - shockwave.value) * 0.8f),
              radius = radius * (0.65f + shockwave.value * 0.75f),
              center = center,
              style = Stroke(width = 2.4.dp.toPx()),
            )
          }
          rotate(degrees = effectiveAngle, pivot = center) {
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
