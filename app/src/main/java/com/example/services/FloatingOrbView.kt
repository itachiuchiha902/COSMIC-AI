package com.example.services

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.net.Uri
import android.view.View
import android.view.animation.LinearInterpolator
import com.example.data.model.AnimationPreset
import kotlin.concurrent.thread
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

class FloatingOrbView(context: Context) : View(context) {
  private var preset: AnimationPreset = AnimationPreset.LEGEND
  private var speed: Float = 1f
  private var intensity: Float = 0.95f
  private var customMediaUri: String = ""

  private var primaryColor: Int = Color.parseColor("#FF1E38")
  private var secondaryColor: Int = Color.parseColor("#FF4D6D")
  private var tertiaryColor: Int = Color.parseColor("#FF6B57")
  private var surfaceColor: Int = Color.parseColor("#0E090B")

  private var voiceActive: Boolean = false
  private var voiceListening: Boolean = false
  private var voiceSpeaking: Boolean = false
  private var aiBusy: Boolean = false

  private var phaseDeg: Float = 0f
  private var pulse: Float = 0.5f
  private var idleWave: Float = 0f

  // Interactive movement & touch animation state
  private var motionSpinOffsetDeg: Float = 0f
  private var interactionBurst: Float = 0f
  private var shockwaveProgress: Float = 1f
  private var dragVelocityMagnitude: Float = 0f
  private var dragHeadingRad: Float = 0f
  private var isPressedDown: Boolean = false

  private var customShader: BitmapShader? = null
  private var loadedUri: String = ""

  private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
  private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
  private val shockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
  private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
  }
  private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val mediaPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val badgeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.WHITE
    style = Paint.Style.STROKE
  }

  private val arcRect = RectF()
  private val innerRect = RectF()

  private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
    duration = 2800L
    repeatCount = ValueAnimator.INFINITE
    interpolator = LinearInterpolator()
    addUpdateListener { anim ->
      val raw = anim.animatedValue as Float
      phaseDeg = (raw * speed.coerceIn(0.35f, 3.0f) + motionSpinOffsetDeg) % 360f
      val rad = Math.toRadians((phaseDeg * 2f).toDouble())
      pulse = 0.58f + 0.42f * sin(rad).toFloat()
      idleWave = (raw / 360f)

      // Smoothly decay movement / touch burst animations every frame
      if (interactionBurst > 0.01f) interactionBurst *= 0.91f else interactionBurst = 0f
      if (dragVelocityMagnitude > 0.2f) dragVelocityMagnitude *= 0.85f else dragVelocityMagnitude = 0f
      if (shockwaveProgress < 1f) shockwaveProgress = (shockwaveProgress + 0.042f).coerceAtMost(1f)
      if (!isPressedDown && dragVelocityMagnitude > 0.5f) {
        motionSpinOffsetDeg = (motionSpinOffsetDeg + dragVelocityMagnitude * 0.35f) % 360f
      }
      invalidate()
    }
  }

  fun notifyPressDown() {
    isPressedDown = true
    interactionBurst = 1.0f
    shockwaveProgress = 0.04f
    invalidate()
  }

  fun notifyDragMovement(dx: Float, dy: Float) {
    val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
    if (dist > 0.5f) {
      dragHeadingRad = atan2(dy.toDouble(), dx.toDouble()).toFloat()
      dragVelocityMagnitude = (dragVelocityMagnitude * 0.5f + dist * 0.9f).coerceIn(0f, 36f)
      motionSpinOffsetDeg = (motionSpinOffsetDeg + dist * 1.8f) % 360f
      interactionBurst = (interactionBurst + 0.25f).coerceAtMost(1.0f)
    }
    invalidate()
  }

  fun notifySnapOrTap() {
    isPressedDown = false
    interactionBurst = 1.0f
    shockwaveProgress = 0.02f
    motionSpinOffsetDeg = (motionSpinOffsetDeg + 24f) % 360f
    invalidate()
  }

  fun updateAppearance(
    preset: AnimationPreset,
    speed: Float,
    intensity: Float,
    customMediaUri: String,
    primary: Int,
    secondary: Int,
    tertiary: Int,
    surface: Int,
  ) {
    this.preset = preset
    this.speed = speed.coerceIn(0.35f, 3.0f)
    this.intensity = intensity.coerceIn(0.15f, 1.5f)
    this.primaryColor = ensureVisibleColor(primary, Color.parseColor("#FF1E38"))
    this.secondaryColor = ensureVisibleColor(secondary, Color.parseColor("#FF4D6D"))
    this.tertiaryColor = ensureVisibleColor(tertiary, Color.parseColor("#FF6B57"))
    this.surfaceColor = if (Color.alpha(surface) < 40) Color.parseColor("#0E090B") else surface

    if (customMediaUri != loadedUri) {
      loadedUri = customMediaUri
      this.customMediaUri = customMediaUri
      loadMediaBitmap(customMediaUri)
    }
    invalidate()
  }

  fun updateStatus(
    voiceActive: Boolean,
    listening: Boolean,
    speaking: Boolean,
    busy: Boolean,
  ) {
    this.voiceActive = voiceActive
    this.voiceListening = listening
    this.voiceSpeaking = speaking
    this.aiBusy = busy
    invalidate()
  }

  override fun onAttachedToWindow() {
    super.onAttachedToWindow()
    if (!animator.isStarted) animator.start()
  }

  override fun onDetachedFromWindow() {
    animator.cancel()
    super.onDetachedFromWindow()
  }

  private fun loadMediaBitmap(uriStr: String) {
    if (uriStr.isBlank()) {
      customShader = null
      return
    }
    thread(isDaemon = true) {
      val bmp = runCatching {
        context.contentResolver.openInputStream(Uri.parse(uriStr))?.use { stream ->
          val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
          BitmapFactory.decodeStream(stream, null, opts)
        }
      }.getOrNull()

      post {
        if (bmp != null && bmp.width > 0 && bmp.height > 0) {
          val target = min(width, height).coerceAtLeast(140).toFloat()
          val shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
          val m = Matrix()
          val scale = maxOf(target / bmp.width, target / bmp.height)
          m.setScale(scale, scale)
          shader.setLocalMatrix(m)
          customShader = shader
        } else {
          customShader = null
        }
        invalidate()
      }
    }
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    val w = width.toFloat()
    val h = height.toFloat()
    if (w <= 0f || h <= 0f) return

    val shiftLimit = 3.2f * resources.displayMetrics.density
    val vxOffset = if (dragVelocityMagnitude > 0.6f) cos(dragHeadingRad) * min(dragVelocityMagnitude * 0.16f, shiftLimit) else 0f
    val vyOffset = if (dragVelocityMagnitude > 0.6f) sin(dragHeadingRad) * min(dragVelocityMagnitude * 0.16f, shiftLimit) else 0f

    val cx = w * 0.5f + vxOffset
    val cy = h * 0.5f + vyOffset
    val density = resources.displayMetrics.density
    val scale = if (isPressedDown) 0.91f else (1.0f + interactionBurst * 0.05f)
    val outerRadius = min(w, h) * 0.40f * scale

    val redGlow = Color.parseColor("#FF1E38")
    val crimsonPulse = Color.parseColor("#FF4D6D")

    val glowColor = when {
      preset == AnimationPreset.LEGEND && voiceSpeaking -> crimsonPulse
      preset == AnimationPreset.LEGEND -> redGlow
      voiceSpeaking -> secondaryColor
      voiceListening || voiceActive -> tertiaryColor
      aiBusy -> secondaryColor
      else -> primaryColor
    }

    // Outer ambient halo boosted during motion or touch
    val haloAlpha = ((95 * intensity) + interactionBurst * 110).toInt().coerceIn(35, 220)
    haloPaint.color = withAlpha(glowColor, haloAlpha)
    haloPaint.strokeWidth = (5.2f + interactionBurst * 2.5f) * density
    canvas.drawCircle(cx, cy, outerRadius + (2.5f + interactionBurst * 2.2f) * density * pulse, haloPaint)

    // Shockwave burst ring on tap / press / release
    if (shockwaveProgress < 0.99f) {
      shockPaint.color = withAlpha(glowColor, ((1f - shockwaveProgress) * 215).toInt())
      shockPaint.strokeWidth = (2.6f * (1f - shockwaveProgress * 0.5f)) * density
      canvas.drawCircle(cx, cy, outerRadius * (0.72f + shockwaveProgress * 0.52f), shockPaint)
    }

    // Orb obsidian black / glass base
    bgPaint.color = if (preset == AnimationPreset.LEGEND) Color.parseColor("#050507") else withAlpha(surfaceColor, 240)
    canvas.drawCircle(cx, cy, outerRadius, bgPaint)

    if (preset == AnimationPreset.CUSTOM_MEDIA && customShader != null) {
      mediaPaint.shader = customShader
      canvas.drawCircle(cx, cy, outerRadius - 3f * density, mediaPaint)
    }

    // High-contrast crisp neon rim
    borderPaint.color = withAlpha(glowColor, 235)
    borderPaint.strokeWidth = (2.2f + interactionBurst * 0.9f) * density
    canvas.drawCircle(cx, cy, outerRadius, borderPaint)

    val ringR = outerRadius * 0.72f
    arcRect.set(cx - ringR, cy - ringR, cx + ringR, cy + ringR)

    when (preset) {
      AnimationPreset.LEGEND -> {
        // Idle breathing pulse wave inside circle
        shockPaint.color = withAlpha(redGlow, ((1f - idleWave) * 115 * intensity).toInt().coerceIn(10, 150))
        shockPaint.strokeWidth = 1.5f * density
        canvas.drawCircle(cx, cy, outerRadius * (0.58f + idleWave * 0.40f), shockPaint)

        // Sweeping crimson + obsidian circle ring
        ringPaint.strokeWidth = (3.4f + interactionBurst * 1.1f) * density
        ringPaint.shader = SweepGradient(
          cx,
          cy,
          intArrayOf(Color.TRANSPARENT, redGlow, crimsonPulse, Color.parseColor("#070406"), redGlow),
          null,
        )
        canvas.save()
        canvas.rotate(phaseDeg, cx, cy)
        canvas.drawCircle(cx, cy, ringR * 1.05f, ringPaint)
        canvas.restore()
        ringPaint.shader = null

        // Counter-rotating segmented crimson reactor arcs
        val r2 = ringR * 0.68f
        innerRect.set(cx - r2, cy - r2, cx + r2, cy + r2)
        ringPaint.strokeWidth = 2.0f * density
        ringPaint.color = withAlpha(crimsonPulse, (175 + interactionBurst * 75).toInt().coerceIn(120, 255))
        canvas.save()
        canvas.rotate(-phaseDeg * 1.55f, cx, cy)
        canvas.drawArc(innerRect, 0f, 75f, false, ringPaint)
        canvas.drawArc(innerRect, 120f, 75f, false, ringPaint)
        canvas.drawArc(innerRect, 240f, 75f, false, ringPaint)
        canvas.restore()

        // Motion comet sparks trailing drag movement
        if (dragVelocityMagnitude > 1.2f) {
          val tailRad = dragHeadingRad + Math.PI.toFloat()
          for (i in 1..3) {
            val sx = cx + cos(tailRad) * (outerRadius * 0.25f * i)
            val sy = cy + sin(tailRad) * (outerRadius * 0.25f * i)
            dotPaint.color = withAlpha(redGlow, (200 - i * 50).coerceAtLeast(50))
            canvas.drawCircle(sx, sy, (3.8f - i * 0.8f) * density, dotPaint)
          }
        }

        // Orbiting red embers
        for (i in 0 until 4) {
          val rad = Math.toRadians((phaseDeg * 1.2f + i * 90f).toDouble())
          val px = cx + (ringR * 0.90f * cos(rad)).toFloat()
          val py = cy + (ringR * 0.90f * sin(rad)).toFloat()
          dotPaint.color = if (i % 2 == 0) redGlow else Color.parseColor("#FF8A80")
          canvas.drawCircle(px, py, (2.0f + interactionBurst * 1.0f) * density * pulse, dotPaint)
        }

        // Glowing crimson core center
        corePaint.color = redGlow
        canvas.drawCircle(cx, cy, (5.8f + interactionBurst * 1.6f) * density * pulse, corePaint)
        corePaint.color = Color.parseColor("#FFD6DC")
        canvas.drawCircle(cx, cy, 2.2f * density, corePaint)
      }

      AnimationPreset.JARVIS_HUD -> {
        ringPaint.shader = null
        ringPaint.strokeWidth = 2.4f * density
        ringPaint.color = glowColor
        canvas.save()
        canvas.rotate(phaseDeg, cx, cy)
        canvas.drawArc(arcRect, 0f, 80f, false, ringPaint)
        canvas.drawArc(arcRect, 120f, 80f, false, ringPaint)
        canvas.drawArc(arcRect, 240f, 80f, false, ringPaint)
        canvas.restore()

        val r2 = ringR * 0.62f
        innerRect.set(cx - r2, cy - r2, cx + r2, cy + r2)
        ringPaint.color = tertiaryColor
        ringPaint.strokeWidth = 1.8f * density
        canvas.save()
        canvas.rotate(-phaseDeg * 1.5f, cx, cy)
        canvas.drawArc(innerRect, 15f, 110f, false, ringPaint)
        canvas.drawArc(innerRect, 195f, 110f, false, ringPaint)
        canvas.restore()

        corePaint.color = withAlpha(glowColor, 210)
        canvas.drawCircle(cx, cy, 4.8f * density * pulse, corePaint)
      }

      AnimationPreset.ENERGY_RINGS -> {
        ringPaint.shader = null
        ringPaint.strokeWidth = 2.5f * density
        ringPaint.color = glowColor
        canvas.save()
        canvas.rotate(phaseDeg, cx, cy)
        canvas.drawArc(arcRect, 0f, 220f, false, ringPaint)
        canvas.restore()

        val r2 = ringR * 0.68f
        innerRect.set(cx - r2, cy - r2, cx + r2, cy + r2)
        ringPaint.strokeWidth = 2.0f * density
        ringPaint.color = withAlpha(tertiaryColor, (180 * pulse).toInt().coerceIn(90, 240))
        canvas.save()
        canvas.rotate(-phaseDeg * 1.4f, cx, cy)
        canvas.drawArc(innerRect, 40f, 130f, false, ringPaint)
        canvas.drawArc(innerRect, 220f, 110f, false, ringPaint)
        canvas.restore()

        corePaint.color = glowColor
        canvas.drawCircle(cx, cy, 4.5f * density * pulse, corePaint)
      }

      AnimationPreset.PARTICLE_FIELD -> {
        ringPaint.shader = null
        for (i in 0 until 8) {
          val rad = Math.toRadians((phaseDeg + i * 45f).toDouble())
          val px = cx + (ringR * 0.84f * cos(rad)).toFloat()
          val py = cy + (ringR * 0.84f * sin(rad)).toFloat()
          dotPaint.color = if (i % 2 == 0) glowColor else secondaryColor
          canvas.drawCircle(px, py, (2.6f + 1.2f * pulse) * density, dotPaint)
        }
        corePaint.color = withAlpha(glowColor, 220)
        canvas.drawCircle(cx, cy, 5.5f * density * pulse, corePaint)
      }

      AnimationPreset.HOLOGRAPHIC -> {
        ringPaint.shader = null
        ringPaint.strokeWidth = 2.6f * density
        for (i in -2..2) {
          val bx = cx + i * 5.2f * density
          val amp = (0.35f + 0.65f * kotlin.math.abs(sin(Math.toRadians((phaseDeg * 1.5f + i * 50f).toDouble())))).toFloat()
          val halfH = outerRadius * 0.48f * amp
          ringPaint.color = if (i % 2 == 0) glowColor else tertiaryColor
          canvas.drawLine(bx, cy - halfH, bx, cy + halfH, ringPaint)
        }
      }

      AnimationPreset.NEBULA_WAVE -> {
        ringPaint.strokeWidth = 3.2f * density
        ringPaint.shader = SweepGradient(
          cx,
          cy,
          intArrayOf(glowColor, secondaryColor, tertiaryColor, glowColor),
          null,
        )
        canvas.save()
        canvas.rotate(phaseDeg, cx, cy)
        canvas.drawCircle(cx, cy, ringR * 0.88f, ringPaint)
        canvas.restore()
        ringPaint.shader = null
        corePaint.color = withAlpha(tertiaryColor, (200 * pulse).toInt().coerceIn(100, 255))
        canvas.drawCircle(cx, cy, 6f * density * pulse, corePaint)
      }

      else -> {
        ringPaint.strokeWidth = 3.4f * density
        ringPaint.shader = SweepGradient(
          cx,
          cy,
          intArrayOf(Color.TRANSPARENT, glowColor, secondaryColor, glowColor),
          null,
        )
        canvas.save()
        canvas.rotate(phaseDeg, cx, cy)
        canvas.drawArc(arcRect, 0f, 300f, false, ringPaint)
        canvas.restore()
        ringPaint.shader = null

        if (preset != AnimationPreset.CUSTOM_MEDIA || customShader == null) {
          corePaint.color = glowColor
          canvas.drawCircle(cx, cy, 6.2f * density * pulse, corePaint)
          corePaint.color = Color.WHITE
          canvas.drawCircle(cx, cy, 2.4f * density, corePaint)
        }
      }
    }

    if (voiceActive) {
      val badgeR = 5.2f * density
      val bx = cx + outerRadius * 0.68f
      val by = cy - outerRadius * 0.68f
      dotPaint.color = if (voiceSpeaking) secondaryColor else Color.parseColor("#22C55E")
      canvas.drawCircle(bx, by, badgeR, dotPaint)
      badgeBorderPaint.strokeWidth = 1.4f * density
      canvas.drawCircle(bx, by, badgeR, badgeBorderPaint)
    }
  }

  private fun ensureVisibleColor(color: Int, fallback: Int): Int {
    return if (Color.alpha(color) < 50) fallback else color
  }

  private fun withAlpha(color: Int, alpha: Int): Int {
    val a = alpha.coerceIn(0, 255)
    return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
  }
}
