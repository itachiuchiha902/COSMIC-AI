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
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

class FloatingOrbView(context: Context) : View(context) {
  private var preset: AnimationPreset = AnimationPreset.COSMIC
  private var speed: Float = 1f
  private var intensity: Float = 0.85f
  private var customMediaUri: String = ""

  private var primaryColor: Int = Color.parseColor("#38BDF8")
  private var secondaryColor: Int = Color.parseColor("#A855F7")
  private var tertiaryColor: Int = Color.parseColor("#2DD4BF")
  private var surfaceColor: Int = Color.parseColor("#0F172A")

  private var voiceActive: Boolean = false
  private var voiceListening: Boolean = false
  private var voiceSpeaking: Boolean = false
  private var aiBusy: Boolean = false

  private var phaseDeg: Float = 0f
  private var pulse: Float = 0.5f

  private var customShader: BitmapShader? = null
  private var loadedUri: String = ""

  private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
  private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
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
      phaseDeg = (raw * speed.coerceIn(0.35f, 3.0f)) % 360f
      val rad = Math.toRadians((phaseDeg * 2f).toDouble())
      pulse = 0.55f + 0.45f * sin(rad).toFloat()
      invalidate()
    }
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
    this.primaryColor = ensureVisibleColor(primary, Color.parseColor("#38BDF8"))
    this.secondaryColor = ensureVisibleColor(secondary, Color.parseColor("#A855F7"))
    this.tertiaryColor = ensureVisibleColor(tertiary, Color.parseColor("#2DD4BF"))
    this.surfaceColor = if (Color.alpha(surface) < 40) Color.parseColor("#0F172A") else surface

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

    val cx = w * 0.5f
    val cy = h * 0.5f
    val density = resources.displayMetrics.density
    val outerRadius = min(w, h) * 0.43f

    val glowColor = when {
      voiceSpeaking -> secondaryColor
      voiceListening || voiceActive -> tertiaryColor
      aiBusy -> secondaryColor
      else -> primaryColor
    }

    // Outer ambient halo for crisp contrast on light/dark screens
    haloPaint.color = withAlpha(glowColor, (85 * intensity).toInt().coerceIn(30, 145))
    haloPaint.strokeWidth = 5f * density
    canvas.drawCircle(cx, cy, outerRadius + 2.5f * density * pulse, haloPaint)

    // Orb dark glass base
    bgPaint.color = withAlpha(surfaceColor, 240)
    canvas.drawCircle(cx, cy, outerRadius, bgPaint)

    if (preset == AnimationPreset.CUSTOM_MEDIA && customShader != null) {
      mediaPaint.shader = customShader
      canvas.drawCircle(cx, cy, outerRadius - 3f * density, mediaPaint)
    }

    // High-contrast crisp rim
    borderPaint.color = withAlpha(glowColor, 230)
    borderPaint.strokeWidth = 2.0f * density
    canvas.drawCircle(cx, cy, outerRadius, borderPaint)

    val ringR = outerRadius * 0.72f
    arcRect.set(cx - ringR, cy - ringR, cx + ringR, cy + ringR)

    when (preset) {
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
