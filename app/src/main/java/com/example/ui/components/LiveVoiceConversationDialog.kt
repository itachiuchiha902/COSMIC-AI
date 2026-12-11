package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ClosedCaptionOff
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.AgentProfile
import com.example.ui.theme.LocalCosmicTheme
import com.example.voice.VoiceSessionState
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

@Composable
fun LiveVoiceConversationDialog(
  agent: AgentProfile,
  voiceState: VoiceSessionState,
  availableVoices: List<String>,
  latestReply: String,
  onSelectVoice: (String) -> Unit,
  onToggleMute: () -> Unit,
  onInterruptOrResume: () -> Unit,
  onSendTypedPrompt: (String) -> Unit,
  onClose: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  var voiceMenuExpanded by remember { mutableStateOf(false) }
  var showCaptions by remember { mutableStateOf(true) }
  var showKeyboardBar by remember { mutableStateOf(false) }
  var typedDraft by remember { mutableStateOf("") }

  Dialog(
    onDismissRequest = onClose,
    properties = DialogProperties(
      usePlatformDefaultWidth = false,
      decorFitsSystemWindows = false,
    ),
  ) {
    Surface(
      color = tokens.background,
      modifier = Modifier
        .fillMaxSize()
        .testTag("live_voice_fullscreen_dialog"),
    ) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(
            Brush.verticalGradient(
              listOf(
                tokens.surface,
                tokens.background,
                tokens.primary.copy(alpha = 0.08f),
              ),
            ),
          )
          .statusBarsPadding()
          .navigationBarsPadding(),
      ) {
        Column(
          modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 600.dp)
            .align(Alignment.Center)
            .padding(horizontal = 20.dp, vertical = 14.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          // 1. Top Bar: Agent identity + 1-tap Voice Switcher + Captions toggle + Close
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = agent.name,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = tokens.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = "Live Voice Conversation",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.primary,
                maxLines = 1,
              )
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              Box {
                Surface(
                  color = tokens.surface,
                  shape = RoundedCornerShape(20.dp),
                  modifier = Modifier
                    .border(1.dp, tokens.primary.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                    .clip(RoundedCornerShape(20.dp))
                    .clickable { voiceMenuExpanded = true }
                    .testTag("live_voice_picker_pill"),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    Icon(
                      Icons.Default.RecordVoiceOver,
                      contentDescription = "Choose AI voice",
                      tint = tokens.primary,
                      modifier = Modifier.size(16.dp),
                    )
                    Text(
                      text = agent.voiceName.substringBefore(" (").ifBlank { "Voice" },
                      style = MaterialTheme.typography.labelMedium,
                      color = tokens.text,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Icon(
                      Icons.Default.KeyboardArrowDown,
                      contentDescription = null,
                      tint = tokens.icon,
                      modifier = Modifier.size(16.dp),
                    )
                  }
                }

                DropdownMenu(
                  expanded = voiceMenuExpanded,
                  onDismissRequest = { voiceMenuExpanded = false },
                ) {
                  availableVoices.forEach { voiceOption ->
                    val isSelected = voiceOption == agent.voiceName
                    DropdownMenuItem(
                      text = {
                        Row(
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                          Text(
                            text = voiceOption,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                          )
                          if (isSelected) {
                            Icon(Icons.Default.Check, contentDescription = "Selected voice", modifier = Modifier.size(16.dp))
                          }
                        }
                      },
                      onClick = {
                        voiceMenuExpanded = false
                        onSelectVoice(voiceOption)
                      },
                    )
                  }
                }
              }

              IconButton(
                onClick = { showCaptions = !showCaptions },
                modifier = Modifier.size(48.dp),
              ) {
                Icon(
                  imageVector = if (showCaptions) Icons.Default.ClosedCaption else Icons.Default.ClosedCaptionOff,
                  contentDescription = "Toggle live captions",
                  tint = if (showCaptions) tokens.primary else tokens.icon,
                )
              }

              IconButton(
                onClick = onClose,
                modifier = Modifier
                  .size(48.dp)
                  .testTag("live_voice_close_btn"),
              ) {
                Icon(Icons.Default.Close, contentDescription = "Close voice conversation", tint = tokens.text)
              }
            }
          }

          Spacer(Modifier.height(16.dp))

          // 2. Center Breathing Cosmic Sound Orb
          Box(
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth(),
            contentAlignment = Alignment.Center,
          ) {
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
              LivingVoiceOrbVisualizer(
                listening = voiceState.listening,
                speaking = voiceState.speaking,
                thinking = voiceState.taskRunning,
                muted = voiceState.micMuted,
                rmsLevel = voiceState.micRmsDb,
                primaryColor = tokens.primary,
                secondaryColor = tokens.secondary,
                tertiaryColor = tokens.tertiary,
                surfaceColor = tokens.surface,
                onTapOrb = onInterruptOrResume,
              )

              val statusHeadline = when {
                voiceState.micMuted -> "Microphone muted"
                voiceState.taskRunning -> "${agent.name} is thinking..."
                voiceState.speaking -> "Speaking — speak or tap orb to interrupt"
                voiceState.listening && voiceState.partialTranscript.isNotBlank() -> "Hearing you..."
                voiceState.listening -> "Listening — speak naturally"
                else -> "Connecting microphone..."
              }
              Text(
                text = statusHeadline,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = when {
                  voiceState.micMuted -> tokens.quaternary
                  voiceState.speaking -> tokens.tertiary
                  voiceState.taskRunning -> tokens.secondary
                  else -> tokens.primary
                },
                textAlign = TextAlign.Center,
              )

              if (voiceState.partialTranscript.isNotBlank()) {
                Text(
                  text = "\"${voiceState.partialTranscript}\"",
                  style = MaterialTheme.typography.bodyLarge,
                  color = tokens.text,
                  textAlign = TextAlign.Center,
                  modifier = Modifier.padding(horizontal = 12.dp),
                )
              } else if (voiceState.lastUserSpoken.isNotBlank() && showCaptions) {
                Text(
                  text = "You: ${voiceState.lastUserSpoken}",
                  style = MaterialTheme.typography.bodyMedium,
                  color = tokens.icon,
                  textAlign = TextAlign.Center,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.padding(horizontal = 12.dp),
                )
              }

              val displayReply = voiceState.lastAiReply.ifBlank { latestReply }
              AnimatedVisibility(visible = showCaptions && displayReply.isNotBlank()) {
                Surface(
                  color = tokens.surface.copy(alpha = 0.84f),
                  shape = RoundedCornerShape(18.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 170.dp)
                    .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
                ) {
                  Column(
                    modifier = Modifier
                      .verticalScroll(rememberScrollState())
                      .padding(14.dp),
                  ) {
                    Text(
                      text = agent.name,
                      style = MaterialTheme.typography.labelSmall,
                      color = tokens.tertiary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                      text = displayReply,
                      style = MaterialTheme.typography.bodyMedium,
                      color = tokens.text,
                    )
                  }
                }
              }

              voiceState.lastError?.let { err ->
                Surface(
                  color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                  shape = RoundedCornerShape(12.dp),
                ) {
                  Text(
                    text = err,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                  )
                }
              }
            }
          }

          AnimatedVisibility(visible = showKeyboardBar) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedTextField(
                value = typedDraft,
                onValueChange = { typedDraft = it },
                placeholder = { Text("Ask ${agent.name} silently...", maxLines = 1) },
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
              IconButton(
                onClick = {
                  val p = typedDraft.trim()
                  if (p.isNotBlank()) {
                    typedDraft = ""
                    onSendTypedPrompt(p)
                  }
                },
                modifier = Modifier.size(48.dp),
              ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send prompt", tint = tokens.primary)
              }
            }
          }

          // 3. Bottom Action Dock (Mute, Type, Interrupt/Speak, End Call)
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Surface(
              onClick = onToggleMute,
              color = if (voiceState.micMuted) tokens.quaternary.copy(alpha = 0.25f) else tokens.surface,
              shape = CircleShape,
              modifier = Modifier
                .size(60.dp)
                .border(
                  1.dp,
                  if (voiceState.micMuted) tokens.quaternary else tokens.border,
                  CircleShape,
                )
                .testTag("live_voice_mute_btn"),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = if (voiceState.micMuted) Icons.Default.MicOff else Icons.Default.Mic,
                  contentDescription = if (voiceState.micMuted) "Unmute microphone" else "Mute microphone",
                  tint = if (voiceState.micMuted) tokens.quaternary else tokens.text,
                  modifier = Modifier.size(26.dp),
                )
              }
            }

            Surface(
              onClick = onInterruptOrResume,
              color = tokens.primary.copy(alpha = 0.18f),
              shape = CircleShape,
              modifier = Modifier
                .size(68.dp)
                .border(1.5.dp, tokens.primary, CircleShape)
                .testTag("live_voice_interrupt_btn"),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = if (voiceState.speaking || voiceState.taskRunning) Icons.Default.Stop else Icons.Default.GraphicEq,
                  contentDescription = if (voiceState.speaking || voiceState.taskRunning) "Interrupt speech" else "Listen now",
                  tint = tokens.primary,
                  modifier = Modifier.size(30.dp),
                )
              }
            }

            Surface(
              onClick = { showKeyboardBar = !showKeyboardBar },
              color = if (showKeyboardBar) tokens.primary.copy(alpha = 0.2f) else tokens.surface,
              shape = CircleShape,
              modifier = Modifier
                .size(52.dp)
                .border(1.dp, tokens.border, CircleShape),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  Icons.Default.Keyboard,
                  contentDescription = "Type message in voice mode",
                  tint = if (showKeyboardBar) tokens.primary else tokens.icon,
                  modifier = Modifier.size(22.dp),
                )
              }
            }

            Surface(
              onClick = onClose,
              color = Color(0xFFEF4444),
              shape = CircleShape,
              modifier = Modifier
                .size(60.dp)
                .testTag("live_voice_end_btn"),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  Icons.Default.CallEnd,
                  contentDescription = "End live voice conversation",
                  tint = Color.White,
                  modifier = Modifier.size(26.dp),
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun LivingVoiceOrbVisualizer(
  listening: Boolean,
  speaking: Boolean,
  thinking: Boolean,
  muted: Boolean,
  rmsLevel: Float,
  primaryColor: Color,
  secondaryColor: Color,
  tertiaryColor: Color,
  surfaceColor: Color,
  onTapOrb: () -> Unit,
) {
  var pressed by remember { mutableStateOf(false) }
  var motionEnergy by remember { mutableFloatStateOf(0f) }
  var shockwaveProgress by remember { mutableFloatStateOf(1f) }
  var shockwaveTriggerMs by remember { mutableLongStateOf(0L) }
  var dragOffset by remember { mutableStateOf(Offset.Zero) }
  var accumulatedDragDist by remember { mutableFloatStateOf(0f) }

  LaunchedEffect(shockwaveTriggerMs) {
    if (shockwaveTriggerMs > 0L) {
      shockwaveProgress = 0f
      val start = System.currentTimeMillis()
      val duration = 560L
      while (true) {
        val t = ((System.currentTimeMillis() - start).toFloat() / duration).coerceIn(0f, 1f)
        shockwaveProgress = t
        if (t >= 1f) break
        delay(16L)
      }
    }
  }

  LaunchedEffect(motionEnergy, pressed) {
    while (motionEnergy > 0.01f && !pressed) {
      delay(16L)
      motionEnergy = (motionEnergy * 0.91f).coerceAtLeast(0f)
    }
  }

  val inf = rememberInfiniteTransition(label = "voice_orb")
  val orbitPhase by inf.animateFloat(
    initialValue = 0f,
    targetValue = 360f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = if (thinking) 1700 else 4400, easing = LinearEasing),
      repeatMode = RepeatMode.Restart,
    ),
    label = "orbit_phase",
  )
  val pulse by inf.animateFloat(
    initialValue = 0.93f,
    targetValue = 1.07f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = if (speaking) 460 else 1400, easing = FastOutSlowInEasing),
      repeatMode = RepeatMode.Reverse,
    ),
    label = "orb_pulse",
  )
  val smoothRms by animateFloatAsState(
    targetValue = if (listening && !muted) rmsLevel else if (speaking) 0.55f else 0.14f,
    animationSpec = tween(durationMillis = 120),
    label = "rms_level",
  )
  val interactiveScale by animateFloatAsState(
    targetValue = when {
      pressed -> 0.92f
      motionEnergy > 0.25f -> 1.05f
      else -> 1f
    },
    animationSpec = tween(durationMillis = 130),
    label = "voice_orb_scale",
  )

  Box(
    modifier = Modifier
      .size(228.dp)
      .clip(CircleShape)
      .graphicsLayer {
        scaleX = interactiveScale
        scaleY = interactiveScale
      }
      .pointerInput(Unit) {
        awaitEachGesture {
          val down = awaitFirstDown(requireUnconsumed = false)
          pressed = true
          motionEnergy = (motionEnergy + 0.5f).coerceAtMost(1f)
          shockwaveTriggerMs = System.currentTimeMillis()
          accumulatedDragDist = 0f
          var pointerId = down.id
          while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == pointerId } ?: event.changes.firstOrNull() ?: break
            if (!change.pressed) {
              pressed = false
              dragOffset = Offset.Zero
              shockwaveTriggerMs = System.currentTimeMillis()
              if (accumulatedDragDist < 22f) {
                onTapOrb()
              }
              break
            }
            val delta = change.position - change.previousPosition
            val dist = hypot(delta.x, delta.y)
            accumulatedDragDist += dist
            dragOffset = Offset(
              x = (dragOffset.x + delta.x * 0.3f).coerceIn(-22f, 22f),
              y = (dragOffset.y + delta.y * 0.3f).coerceIn(-22f, 22f),
            )
            motionEnergy = (motionEnergy + dist * 0.015f).coerceAtMost(1f)
            change.consume()
          }
        }
      }
      .testTag("live_voice_orb"),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val cx = size.width / 2f + dragOffset.x * 0.35f
      val cy = size.height / 2f + dragOffset.y * 0.35f
      val baseRadius = size.minDimension * 0.27f

      val activeColor = when {
        muted -> Color(0xFF64748B)
        speaking -> tertiaryColor
        thinking -> secondaryColor
        else -> primaryColor
      }

      // Drag / touch comet wake behind orb movement
      if (hypot(dragOffset.x, dragOffset.y) > 1.5f) {
        drawCircle(
          brush = Brush.radialGradient(
            colors = listOf(activeColor.copy(alpha = 0.42f * motionEnergy.coerceAtLeast(0.35f)), Color.Transparent),
            center = Offset(cx - dragOffset.x * 0.9f, cy - dragOffset.y * 0.9f),
            radius = baseRadius * 1.15f,
          ),
          radius = baseRadius * 1.15f,
          center = Offset(cx - dragOffset.x * 0.9f, cy - dragOffset.y * 0.9f),
        )
      }

      // Outer audio + touch-reactive crimson/theme halo
      val rippleExpand = baseRadius * (1.28f + smoothRms * 0.65f + motionEnergy * 0.35f) * pulse
      drawCircle(
        brush = Brush.radialGradient(
          colors = listOf(activeColor.copy(alpha = 0.36f + motionEnergy * 0.22f), Color.Transparent),
          center = Offset(cx, cy),
          radius = rippleExpand * 1.32f,
        ),
        radius = rippleExpand * 1.32f,
        center = Offset(cx, cy),
      )

      // Expanding touch / release shockwave ripple
      if (shockwaveProgress < 1f) {
        val alpha = (1f - shockwaveProgress) * 0.85f
        drawCircle(
          color = activeColor.copy(alpha = alpha),
          radius = baseRadius * (0.98f + shockwaveProgress * 0.85f),
          center = Offset(cx, cy),
          style = Stroke(width = (1f - shockwaveProgress) * 6f + 1.5f),
        )
      }

      if (speaking || listening || thinking || motionEnergy > 0.05f) {
        for (ring in 1..3) {
          val factor = 1.0f + ring * (0.14f + smoothRms * 0.18f + motionEnergy * 0.08f)
          val ringAlpha = (0.48f - ring * 0.11f + motionEnergy * 0.15f).coerceIn(0.08f, 0.9f)
          drawCircle(
            color = activeColor.copy(alpha = ringAlpha),
            radius = baseRadius * factor * pulse,
            center = Offset(cx, cy),
            style = Stroke(width = 2.4f),
          )
        }
      }

      // Dynamic rotating segmented arc ring (spins faster on movement)
      val arcSweep = 88f + motionEnergy * 64f
      val arcSpin = orbitPhase + motionEnergy * 180f
      drawArc(
        color = activeColor.copy(alpha = 0.82f),
        startAngle = arcSpin,
        sweepAngle = arcSweep,
        useCenter = false,
        topLeft = Offset(cx - baseRadius * 1.15f, cy - baseRadius * 1.15f),
        size = androidx.compose.ui.geometry.Size(baseRadius * 2.3f, baseRadius * 2.3f),
        style = Stroke(width = 3.5f + motionEnergy * 2f, cap = StrokeCap.Round),
      )

      // Orbiting sparks
      val sparkCount = if (motionEnergy > 0.25f) 3 else 1
      for (s in 0 until sparkCount) {
        val rad = ((arcSpin + s * (360f / sparkCount)) * PI / 180.0)
        val orbitR = baseRadius * 1.24f
        val ox = cx + (cos(rad) * orbitR).toFloat()
        val oy = cy + (sin(rad) * orbitR).toFloat()
        drawCircle(
          color = if (thinking || s > 0) primaryColor else activeColor.copy(alpha = 0.9f),
          radius = if (thinking) 8f else 5.5f + motionEnergy * 2.5f,
          center = Offset(ox, oy),
        )
      }

      // Obsidian black core with glowing rim & radiant inner heart
      val coreRadius = baseRadius * (0.94f + smoothRms * 0.24f + motionEnergy * 0.08f)
      drawCircle(
        brush = Brush.radialGradient(
          colors = listOf(
            Color(0xFF050507),
            surfaceColor,
            activeColor.copy(alpha = if (muted) 0.45f else 0.95f),
          ),
          center = Offset(cx - coreRadius * 0.14f, cy - coreRadius * 0.16f),
          radius = coreRadius * 1.05f,
        ),
        radius = coreRadius,
        center = Offset(cx, cy),
      )
      drawCircle(
        color = Color.White.copy(alpha = if (muted) 0.18f else 0.72f),
        radius = coreRadius * 0.22f * pulse,
        center = Offset(cx, cy),
      )
      drawCircle(
        color = activeColor.copy(alpha = 0.92f),
        radius = coreRadius,
        center = Offset(cx, cy),
        style = Stroke(width = 2.6f),
      )
    }
  }
}
