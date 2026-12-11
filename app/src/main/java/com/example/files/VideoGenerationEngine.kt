package com.example.files

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Surface
import com.example.ai.AiProviderClient
import com.example.ai.OfflineAssistantEngine
import com.example.data.model.AgentProfile
import com.example.data.model.GeneratedFileRecord
import com.example.data.model.ProviderConfig
import java.io.File
import java.nio.ByteBuffer
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class VideoMotif {
  NEBULA,
  SUNSET,
  CYBER_GRID,
  WAVES,
  ORBIT,
}

data class VideoScene(
  val title: String,
  val caption: String,
  val accentColor: Int,
  val bgTopColor: Int,
  val bgBottomColor: Int,
  val motif: VideoMotif,
)

data class VideoGenerationOutcome(
  val record: GeneratedFileRecord,
  val scenes: List<VideoScene>,
  val summaryText: String,
)

class VideoGenerationEngine(
  private val context: Context,
  private val documentEngine: DocumentEngine,
) {
  private val appContext = context.applicationContext

  suspend fun generateVideoForAgent(
    agent: AgentProfile,
    provider: ProviderConfig,
    aiClient: AiProviderClient,
    spec: VideoGenerationSpec,
    hasApiKey: Boolean,
    onProgress: suspend (String) -> Unit = {},
  ): Result<VideoGenerationOutcome> = withContext(Dispatchers.IO) {
    runCatching {
      onProgress("${agent.name} is scripting visual scenes for \"${spec.topic}\"...")

      val isOnlineAndReady = hasApiKey && OfflineAssistantEngine.isOnlineActive(appContext)
      val scenes = if (isOnlineAndReady) {
        val prompt = buildStoryboardPrompt(spec)
        val raw = aiClient.completeOnce(
          provider = provider,
          systemPrompt = "You are ${agent.name}, an AI film director. Return ONLY a JSON array of 4 visual scenes for a short mobile video. No markdown fences.",
          userPrompt = prompt,
        ).getOrNull()
        parseStoryboardJson(raw, spec.topic, agent.name).ifEmpty {
          buildFallbackStoryboard(spec.topic, agent.name)
        }
      } else {
        buildFallbackStoryboard(spec.topic, agent.name)
      }

      onProgress("${agent.name} is rendering ${spec.durationSeconds}s HD MP4 video (${scenes.size} scenes)...")

      val safeTopic = spec.topic.lowercase(Locale.ROOT)
        .replace(Regex("[^a-z0-9]+"), "_")
        .trim('_')
        .take(26)
        .ifBlank { "legend_video" }
      val outFile = File(
        documentEngine.exportDir,
        "${safeTopic}_${System.currentTimeMillis() % 100000}.mp4",
      )

      val width = if (spec.landscape) 1280 else 720
      val height = if (spec.landscape) 720 else 1280
      val fps = 24
      renderScenesToMp4(
        outputFile = outFile,
        scenes = scenes,
        topic = spec.topic,
        agentName = agent.name,
        durationSeconds = spec.durationSeconds,
        width = width,
        height = height,
        fps = fps,
        onPercent = { pct ->
          onProgress("${agent.name} rendering MP4 video: $pct%")
        },
      )

      publishVideoToMoviesBestEffort(outFile)

      val record = GeneratedFileRecord(
        id = outFile.name,
        fileName = outFile.name,
        formatLabel = ExportFileFormat.MP4.label,
        localPath = outFile.absolutePath,
        createdAtMs = outFile.lastModified(),
        sizeBytes = outFile.length(),
      )

      val sceneListSummary = scenes.mapIndexed { idx, s -> "${idx + 1}. ${s.title}" }.joinToString(" -> ")
      val summary = buildString {
        append("Generated ${spec.durationSeconds}s MP4 video \"${outFile.name}\" (${width}x${height}) by ${agent.name}.\n")
        append("Scenes: $sceneListSummary\n")
        append("Saved to Files Vault & Movies/LEGEND. Tap Play Video below to watch!")
      }
      VideoGenerationOutcome(record = record, scenes = scenes, summaryText = summary)
    }
  }

  private suspend fun renderScenesToMp4(
    outputFile: File,
    scenes: List<VideoScene>,
    topic: String,
    agentName: String,
    durationSeconds: Int,
    width: Int,
    height: Int,
    fps: Int,
    onPercent: suspend (Int) -> Unit,
  ) {
    val totalFrames = (durationSeconds * fps).coerceIn(72, 480)
    val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
      setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
      setInteger(MediaFormat.KEY_BIT_RATE, 2_200_000)
      setInteger(MediaFormat.KEY_FRAME_RATE, fps)
      setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
    }

    var codec: MediaCodec? = null
    var muxer: MediaMuxer? = null
    var inputSurface: Surface? = null
    var muxerStarted = false

    try {
      val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
      codec = enc
      enc.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
      val surface = enc.createInputSurface()
      inputSurface = surface
      enc.start()

      val mp4Muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
      muxer = mp4Muxer
      val bufferInfo = MediaCodec.BufferInfo()
      var trackIndex = -1
      var nextPtsUs = 0L
      val frameStepUs = 1_000_000L / fps
      var lastReportedPct = -1

      fun drain(endOfStream: Boolean) {
        if (endOfStream) enc.signalEndOfInputStream()
        while (true) {
          val outIdx = enc.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000L else 0L)
          when {
            outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
              if (!endOfStream) break
            }
            outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
              if (muxerStarted) throw IllegalStateException("Format changed twice")
              trackIndex = mp4Muxer.addTrack(enc.outputFormat)
              mp4Muxer.start()
              muxerStarted = true
            }
            outIdx >= 0 -> {
              val encodedData: ByteBuffer? = enc.getOutputBuffer(outIdx)
              if (encodedData != null && bufferInfo.size > 0) {
                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                  bufferInfo.size = 0
                }
                if (bufferInfo.size > 0 && muxerStarted) {
                  encodedData.position(bufferInfo.offset)
                  encodedData.limit(bufferInfo.offset + bufferInfo.size)
                  bufferInfo.presentationTimeUs = nextPtsUs
                  nextPtsUs += frameStepUs
                  mp4Muxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                }
              }
              enc.releaseOutputBuffer(outIdx, false)
              if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
            }
          }
        }
      }

      for (frameIdx in 0 until totalFrames) {
        val globalProgress = frameIdx.toFloat() / totalFrames.coerceAtLeast(1)
        val exactScene = globalProgress * scenes.size
        val sceneIdx = exactScene.toInt().coerceIn(0, scenes.lastIndex)
        val sceneProgress = (exactScene - sceneIdx).coerceIn(0f, 1f)
        val curScene = scenes[sceneIdx]

        val canvas = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
          surface.lockHardwareCanvas()
        } else {
          surface.lockCanvas(null)
        }
        try {
          drawVideoFrame(
            canvas = canvas,
            width = width,
            height = height,
            scene = curScene,
            sceneIdx = sceneIdx,
            sceneCount = scenes.size,
            sceneProgress = sceneProgress,
            globalProgress = globalProgress,
            topic = topic,
            agentName = agentName,
          )
        } finally {
          surface.unlockCanvasAndPost(canvas)
        }

        drain(endOfStream = false)

        val pct = ((frameIdx + 1) * 100) / totalFrames
        if (pct >= lastReportedPct + 15 || pct == 100) {
          lastReportedPct = pct
          onPercent(pct)
        }
      }

      drain(endOfStream = true)
    } finally {
      runCatching { codec?.stop() }
      runCatching { codec?.release() }
      runCatching { inputSurface?.release() }
      if (muxerStarted) runCatching { muxer?.stop() }
      runCatching { muxer?.release() }
    }
  }

  private fun drawVideoFrame(
    canvas: Canvas,
    width: Int,
    height: Int,
    scene: VideoScene,
    sceneIdx: Int,
    sceneCount: Int,
    sceneProgress: Float,
    globalProgress: Float,
    topic: String,
    agentName: String,
  ) {
    val w = width.toFloat()
    val h = height.toFloat()

    // 1. Background gradient
    val bgPaint = Paint().apply {
      shader = LinearGradient(
        0f, 0f, w * 0.25f, h,
        intArrayOf(scene.bgTopColor, scene.bgBottomColor),
        null,
        Shader.TileMode.CLAMP,
      )
    }
    canvas.drawRect(0f, 0f, w, h, bgPaint)

    // 2. Motif procedural animation
    val phase = (globalProgress * 2.0 * PI * 3.0).toFloat()
    when (scene.motif) {
      VideoMotif.NEBULA -> drawNebulaMotif(canvas, w, h, scene.accentColor, phase)
      VideoMotif.SUNSET -> drawSunsetMotif(canvas, w, h, scene.accentColor, sceneProgress, phase)
      VideoMotif.CYBER_GRID -> drawCyberGridMotif(canvas, w, h, scene.accentColor, phase)
      VideoMotif.WAVES -> drawWavesMotif(canvas, w, h, scene.accentColor, phase)
      VideoMotif.ORBIT -> drawOrbitMotif(canvas, w, h, scene.accentColor, phase)
    }

    // 3. Top Header Badge
    val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.argb(175, 10, 15, 30)
    }
    val badgeStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = scene.accentColor
      style = Paint.Style.STROKE
      strokeWidth = 2.5f
    }
    val badgeRect = RectF(w * 0.06f, h * 0.05f, w * 0.94f, h * 0.05f + 64f)
    canvas.drawRoundRect(badgeRect, 32f, 32f, badgePaint)
    canvas.drawRoundRect(badgeRect, 32f, 32f, badgeStroke)

    val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.WHITE
      textSize = (w * 0.033f).coerceIn(22f, 30f)
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    val headerLabel = "LEGEND • ${agentName.uppercase(Locale.ROOT)} • SCENE ${sceneIdx + 1}/$sceneCount"
    canvas.drawText(headerLabel.take(40), badgeRect.left + 26f, badgeRect.centerY() + 10f, brandPaint)

    // 4. Floating topic headline
    val slideIn = ((1f - (sceneProgress * 4f).coerceIn(0f, 1f)) * 40f)
    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.WHITE
      textSize = (w * 0.064f).coerceIn(36f, 54f)
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
      setShadowLayer(12f, 0f, 4f, Color.argb(180, 0, 0, 0))
    }
    val sceneTitleLines = wrapCanvasText(scene.title, titlePaint, w * 0.84f).take(2)
    var titleY = h * 0.20f + slideIn
    sceneTitleLines.forEach { line ->
      canvas.drawText(line, w * 0.08f, titleY, titlePaint)
      titleY += titlePaint.textSize * 1.18f
    }

    // 5. Bottom frosted glass caption card
    val cardTop = h * 0.68f
    val cardBottom = h * 0.89f
    val cardRect = RectF(w * 0.06f, cardTop, w * 0.94f, cardBottom)
    val cardBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.argb(195, 9, 13, 28)
    }
    val cardBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.argb(160, Color.red(scene.accentColor), Color.green(scene.accentColor), Color.blue(scene.accentColor))
      style = Paint.Style.STROKE
      strokeWidth = 3f
    }
    canvas.drawRoundRect(cardRect, 28f, 28f, cardBg)
    canvas.drawRoundRect(cardRect, 28f, 28f, cardBorder)

    val accentTagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = scene.accentColor
      textSize = (w * 0.032f).coerceIn(20f, 28f)
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    canvas.drawText(topic.take(36), cardRect.left + 26f, cardRect.top + 42f, accentTagPaint)

    val captionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.parseColor("#E2E8F0")
      textSize = (w * 0.038f).coerceIn(24f, 34f)
      typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    val capLines = wrapCanvasText(scene.caption, captionPaint, cardRect.width() - 52f).take(4)
    var capY = cardRect.top + 86f
    capLines.forEach { line ->
      canvas.drawText(line, cardRect.left + 26f, capY, captionPaint)
      capY += captionPaint.textSize * 1.25f
    }

    // 6. Scene dots & timeline bar
    val barY = h * 0.935f
    val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(90, 255, 255, 255) }
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = scene.accentColor }
    val barLeft = w * 0.08f
    val barRight = w * 0.92f
    canvas.drawRoundRect(RectF(barLeft, barY, barRight, barY + 10f), 5f, 5f, trackPaint)
    val fillX = barLeft + (barRight - barLeft) * globalProgress.coerceIn(0.02f, 1f)
    canvas.drawRoundRect(RectF(barLeft, barY, fillX, barY + 10f), 5f, 5f, fillPaint)
  }

  private fun drawNebulaMotif(canvas: Canvas, w: Float, h: Float, accent: Int, phase: Float) {
    val cx = w * 0.5f + cos(phase * 0.6f) * w * 0.14f
    val cy = h * 0.43f + sin(phase * 0.5f) * h * 0.06f
    val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      shader = RadialGradient(
        cx, cy, w * 0.55f,
        intArrayOf(
          Color.argb(170, Color.red(accent), Color.green(accent), Color.blue(accent)),
          Color.TRANSPARENT,
        ),
        null,
        Shader.TileMode.CLAMP,
      )
    }
    canvas.drawCircle(cx, cy, w * 0.55f, glow)

    val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    for (i in 0 until 42) {
      val sx = (((i * 197 + 43) % 100) / 100f) * w
      val sy = ((((i * 313 + 17) % 100) / 100f) * h + phase * (18f + (i % 5) * 6f)) % h
      val radius = 1.8f + (i % 4) * 1.1f
      starPaint.alpha = (110 + 130 * ((sin(phase * 2f + i) + 1f) / 2f)).toInt().coerceIn(50, 255)
      canvas.drawCircle(sx, sy, radius, starPaint)
    }
  }

  private fun drawSunsetMotif(canvas: Canvas, w: Float, h: Float, accent: Int, sceneProgress: Float, phase: Float) {
    val sunX = w * 0.5f
    val sunY = h * (0.44f - sceneProgress * 0.04f)
    val sunGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      shader = RadialGradient(
        sunX, sunY, w * 0.48f,
        intArrayOf(Color.parseColor("#FEF08A"), accent, Color.TRANSPARENT),
        floatArrayOf(0.18f, 0.45f, 1f),
        Shader.TileMode.CLAMP,
      )
    }
    canvas.drawCircle(sunX, sunY, w * 0.48f, sunGlow)

    val sunCore = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FDE047") }
    canvas.drawCircle(sunX, sunY, w * 0.14f, sunCore)

    val ridge1 = Path().apply {
      moveTo(0f, h * 0.62f)
      lineTo(w * 0.25f, h * 0.50f)
      lineTo(w * 0.52f, h * 0.58f)
      lineTo(w * 0.80f, h * 0.47f)
      lineTo(w, h * 0.59f)
      lineTo(w, h)
      lineTo(0f, h)
      close()
    }
    canvas.drawPath(ridge1, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(215, 20, 12, 32) })

    val sparkle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(120, 255, 245, 200) }
    for (i in 0 until 18) {
      val rx = w * (0.15f + 0.7f * ((i * 73 % 100) / 100f))
      val ry = h * (0.15f + 0.3f * ((i * 41 % 100) / 100f)) + sin(phase + i) * 14f
      canvas.drawCircle(rx, ry, 3f, sparkle)
    }
  }

  private fun drawCyberGridMotif(canvas: Canvas, w: Float, h: Float, accent: Int, phase: Float) {
    val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.argb(130, Color.red(accent), Color.green(accent), Color.blue(accent))
      strokeWidth = 2.2f
    }
    val horizonY = h * 0.50f
    for (i in -6..6) {
      val bottomX = w * 0.5f + i * (w * 0.22f)
      canvas.drawLine(w * 0.5f, horizonY, bottomX, h, linePaint)
    }
    val offset = (phase * 0.12f) % 1f
    for (r in 1..8) {
      val t = ((r + offset) / 8f).coerceIn(0f, 1f)
      val y = horizonY + (t * t) * (h - horizonY)
      canvas.drawLine(0f, y, w, y, linePaint)
    }
    val orbGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      shader = RadialGradient(w * 0.5f, horizonY, w * 0.35f, intArrayOf(accent, Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
    }
    canvas.drawCircle(w * 0.5f, horizonY, w * 0.35f, orbGlow)
  }

  private fun drawWavesMotif(canvas: Canvas, w: Float, h: Float, accent: Int, phase: Float) {
    for (layer in 0 until 4) {
      val path = Path()
      val baseY = h * (0.36f + layer * 0.08f)
      path.moveTo(0f, baseY)
      var x = 0f
      while (x <= w + 24f) {
        val y = baseY + sin((x / w) * 2.5f * PI.toFloat() + phase * (1f + layer * 0.25f) + layer) * (24f + layer * 8f)
        path.lineTo(x, y)
        x += 24f
      }
      path.lineTo(w, h)
      path.lineTo(0f, h)
      path.close()
      val alpha = (70 + layer * 35).coerceAtMost(210)
      canvas.drawPath(
        path,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
          color = Color.argb(alpha, Color.red(accent), Color.green(accent), Color.blue(accent))
        },
      )
    }
  }

  private fun drawOrbitMotif(canvas: Canvas, w: Float, h: Float, accent: Int, phase: Float) {
    val cx = w * 0.5f
    val cy = h * 0.44f
    val core = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      shader = RadialGradient(cx, cy, w * 0.36f, intArrayOf(Color.WHITE, accent, Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
    }
    canvas.drawCircle(cx, cy, w * 0.36f, core)

    val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.argb(155, Color.red(accent), Color.green(accent), Color.blue(accent))
      style = Paint.Style.STROKE
      strokeWidth = 3f
    }
    val planetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    for (ring in 1..3) {
      val rad = w * (0.13f * ring)
      canvas.drawCircle(cx, cy, rad, ringPaint)
      val angle = phase * (1.4f / ring) + ring * 2.1f
      canvas.drawCircle(cx + cos(angle) * rad, cy + sin(angle) * rad, 8f + ring * 2f, planetPaint)
    }
  }

  private fun wrapCanvasText(text: String, paint: Paint, maxWidth: Float): List<String> {
    val out = mutableListOf<String>()
    val words = text.replace("\n", " ").split(Regex("\\s+")).filter { it.isNotBlank() }
    var current = StringBuilder()
    for (w in words) {
      val cand = if (current.isEmpty()) w else "$current $w"
      if (paint.measureText(cand) <= maxWidth || current.isEmpty()) {
        current = StringBuilder(cand)
      } else {
        out.add(current.toString())
        current = StringBuilder(w)
      }
    }
    if (current.isNotEmpty()) out.add(current.toString())
    return out
  }

  private fun publishVideoToMoviesBestEffort(file: File) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !file.exists()) return
    runCatching {
      val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
        put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
        put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/LEGEND")
      }
      val resolver = appContext.contentResolver
      val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return
      resolver.openOutputStream(uri)?.use { out ->
        file.inputStream().use { input -> input.copyTo(out) }
      }
    }
  }

  companion object {
    private fun buildStoryboardPrompt(spec: VideoGenerationSpec): String = """
      Create a 4-scene visual storyboard for a short ${spec.durationSeconds}-second video about: "${spec.topic}".
      Return ONLY a valid JSON array of 4 objects. Each object must have:
      - "title": short punchy 2-4 word scene headline
      - "caption": crisp 1 sentence narration/caption (under 14 words) in the same language as the topic
      - "accentHex": vibrant hex color like "#38BDF8"
      - "bgTopHex": dark top gradient hex like "#070B16"
      - "bgBottomHex": rich bottom gradient hex like "#1E1B4B"
      - "motif": one of "NEBULA", "SUNSET", "CYBER_GRID", "WAVES", "ORBIT"
    """.trimIndent()

    fun parseStoryboardJson(raw: String?, topic: String, agentName: String): List<VideoScene> {
      if (raw.isNullOrBlank()) return emptyList()
      val trimmed = raw.trim()
        .removePrefix("```json")
        .removePrefix("```")
        .removeSuffix("```")
        .trim()
      val start = trimmed.indexOf('[')
      val end = trimmed.lastIndexOf(']')
      if (start < 0 || end <= start) return emptyList()
      val jsonSlice = trimmed.substring(start, end + 1)

      return runCatching {
        val arr = JSONArray(jsonSlice)
        (0 until arr.length()).mapNotNull { i ->
          val o = arr.optJSONObject(i) ?: return@mapNotNull null
          val title = o.optString("title").trim().ifBlank { "Scene ${i + 1}" }
          val caption = o.optString("caption").trim().ifBlank { "$topic — curated by $agentName" }
          val accent = safeColor(o.optString("accentHex"), Color.parseColor("#38BDF8"))
          val bgTop = safeColor(o.optString("bgTopHex"), Color.parseColor("#070B16"))
          val bgBot = safeColor(o.optString("bgBottomHex"), Color.parseColor("#1E1B4B"))
          val motif = runCatching { VideoMotif.valueOf(o.optString("motif", "NEBULA").uppercase(Locale.ROOT)) }
            .getOrDefault(VideoMotif.NEBULA)
          VideoScene(title, caption, accent, bgTop, bgBot, motif)
        }
      }.getOrDefault(emptyList())
    }

    fun buildFallbackStoryboard(topic: String, agentName: String): List<VideoScene> {
      val lower = topic.lowercase(Locale.ROOT)
      val baseMotif = when {
        listOf("sunset", "sunrise", "mountain", "nature", "morning", "evening", "शाम", "सूरज")
          .any { lower.contains(it) } -> VideoMotif.SUNSET
        listOf("cyber", "neon", "city", "tech", "robot", "future", "game", "gaming", "code")
          .any { lower.contains(it) } -> VideoMotif.CYBER_GRID
        listOf("ocean", "sea", "water", "rain", "wave", "river", "samundar")
          .any { lower.contains(it) } -> VideoMotif.WAVES
        listOf("orbit", "planet", "earth", "mars", "moon", "sun", "solar")
          .any { lower.contains(it) } -> VideoMotif.ORBIT
        else -> VideoMotif.NEBULA
      }

      val (accent, topBg, botBg) = when (baseMotif) {
        VideoMotif.SUNSET -> Triple("#FB923C", "#1F1024", "#451A03")
        VideoMotif.CYBER_GRID -> Triple("#E879F9", "#090818", "#1E1B4B")
        VideoMotif.WAVES -> Triple("#2DD4BF", "#04121D", "#0F2942")
        VideoMotif.ORBIT -> Triple("#FACC15", "#050914", "#172554")
        VideoMotif.NEBULA -> Triple("#38BDF8", "#070B16", "#1E1B4B")
      }
      val cleanTopic = topic.trim().replaceFirstChar { it.uppercase() }.ifBlank { "LEGEND Vision" }

      return listOf(
        VideoScene(
          title = cleanTopic.take(26),
          caption = "$agentName introduces your visual story: $cleanTopic.",
          accentColor = Color.parseColor(accent),
          bgTopColor = Color.parseColor(topBg),
          bgBottomColor = Color.parseColor(botBg),
          motif = baseMotif,
        ),
        VideoScene(
          title = "Rising Atmosphere",
          caption = "Exploring the depth, colors, and rhythm of $cleanTopic.",
          accentColor = Color.parseColor("#A855F7"),
          bgTopColor = Color.parseColor(topBg),
          bgBottomColor = Color.parseColor("#0F172A"),
          motif = if (baseMotif == VideoMotif.SUNSET) VideoMotif.WAVES else VideoMotif.ORBIT,
        ),
        VideoScene(
          title = "Core Energy",
          caption = "Every frame crafted on-device with dynamic motion & lighting.",
          accentColor = Color.parseColor(accent),
          bgTopColor = Color.parseColor("#090D16"),
          bgBottomColor = Color.parseColor(botBg),
          motif = baseMotif,
        ),
        VideoScene(
          title = "Final Horizon",
          caption = "Saved in MP4 HD by $agentName • LEGEND.",
          accentColor = Color.parseColor("#34D399"),
          bgTopColor = Color.parseColor("#04100C"),
          bgBottomColor = Color.parseColor(botBg),
          motif = VideoMotif.NEBULA,
        ),
      )
    }

    private fun safeColor(hex: String, fallback: Int): Int {
      val clean = hex.trim()
      return if (clean.startsWith("#")) runCatching { Color.parseColor(clean) }.getOrDefault(fallback) else fallback
    }
  }
}
