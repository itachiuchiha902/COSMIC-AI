package com.example.services

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import com.example.ai.AiProviderClient
import com.example.data.model.AgentProfile
import com.example.data.model.AnimationPreset
import com.example.data.model.ProviderConfig
import com.example.data.model.ProviderType
import com.example.data.security.SecureKeyVault
import com.example.voice.CosmicVoiceEngine
import org.json.JSONArray
import org.json.JSONObject

enum class FloatingWindowKind {
  BUILTIN_BROWSER,
  WEB_APP,
  BUILTIN_CALCULATOR,
  BUILTIN_NOTES,
  INSTALLED_APP,
}

data class FloatingWindowPin(
  val id: String,
  val title: String,
  val kind: FloatingWindowKind,
  val packageName: String = "",
  val url: String = "",
)

data class InstalledLauncherApp(
  val packageName: String,
  val label: String,
)

object CosmicAppRuntime {
  private const val PREFS_RUNTIME = "cosmic_runtime_bridge"
  private const val KEY_PINS_JSON = "floating_pins_json"
  private const val KEY_FLAPPS_CONNECTED = "floating_apps_connected"
  private const val KEY_NOTES_DRAFT = "floating_notes_draft"
  private const val KEY_PROVIDER_ID = "rt_provider_id"
  private const val KEY_PROVIDER_NAME = "rt_provider_name"
  private const val KEY_PROVIDER_TYPE = "rt_provider_type"
  private const val KEY_PROVIDER_URL = "rt_provider_url"
  private const val KEY_PROVIDER_MODEL = "rt_provider_model"
  private const val KEY_AGENT_ID = "rt_agent_id"
  private const val KEY_AGENT_NAME = "rt_agent_name"
  private const val KEY_AGENT_WAKE = "rt_agent_wake"
  private const val KEY_AGENT_VOICE = "rt_agent_voice"
  private const val KEY_ANIM_PRESET = "rt_anim_preset"
  private const val KEY_ANIM_SPEED = "rt_anim_speed"
  private const val KEY_ANIM_INTENSITY = "rt_anim_intensity"
  private const val KEY_ANIM_MEDIA = "rt_anim_media"
  private const val KEY_COL_PRIMARY = "rt_col_primary"
  private const val KEY_COL_SECONDARY = "rt_col_secondary"
  private const val KEY_COL_TERTIARY = "rt_col_tertiary"
  private const val KEY_COL_SURFACE = "rt_col_surface"
  private const val KEY_COL_TEXT = "rt_col_text"
  private const val KEY_FORCE_OFFLINE = "rt_force_offline"

  val FLOATING_APPS_PACKAGES = listOf(
    "com.lwi.android.flappsfull",
    "com.lwi.android.flapps",
  )

  fun isForceOffline(context: Context): Boolean =
    context.applicationContext.getSharedPreferences(PREFS_RUNTIME, Context.MODE_PRIVATE)
      .getBoolean(KEY_FORCE_OFFLINE, false)

  fun setForceOffline(context: Context, forceOffline: Boolean) {
    context.applicationContext.getSharedPreferences(PREFS_RUNTIME, Context.MODE_PRIVATE)
      .edit().putBoolean(KEY_FORCE_OFFLINE, forceOffline).apply()
  }

  @Volatile
  private var sharedVoiceEngine: CosmicVoiceEngine? = null

  @Volatile
  private var sharedAiClient: AiProviderClient? = null

  fun getVoiceEngine(context: Context): CosmicVoiceEngine {
    return sharedVoiceEngine ?: synchronized(this) {
      sharedVoiceEngine ?: CosmicVoiceEngine(context.applicationContext).also { sharedVoiceEngine = it }
    }
  }

  fun getAiClient(context: Context): AiProviderClient {
    return sharedAiClient ?: synchronized(this) {
      sharedAiClient ?: AiProviderClient(SecureKeyVault(context.applicationContext)).also { sharedAiClient = it }
    }
  }

  fun saveRuntimeProviderAndStyle(
    context: Context,
    provider: ProviderConfig,
    agent: AgentProfile,
    preset: AnimationPreset,
    speed: Float,
    intensity: Float,
    customMediaUri: String,
    primaryColor: Int,
    secondaryColor: Int,
    tertiaryColor: Int,
    surfaceColor: Int,
    textColor: Int,
  ) {
    context.applicationContext.getSharedPreferences(PREFS_RUNTIME, Context.MODE_PRIVATE)
      .edit()
      .putString(KEY_PROVIDER_ID, provider.id)
      .putString(KEY_PROVIDER_NAME, provider.displayName)
      .putString(KEY_PROVIDER_TYPE, provider.providerType)
      .putString(KEY_PROVIDER_URL, provider.baseUrl)
      .putString(KEY_PROVIDER_MODEL, provider.selectedModel)
      .putString(KEY_AGENT_ID, agent.id)
      .putString(KEY_AGENT_NAME, agent.name)
      .putString(KEY_AGENT_WAKE, agent.wakeWord)
      .putString(KEY_AGENT_VOICE, agent.voiceName)
      .putString(KEY_ANIM_PRESET, preset.name)
      .putFloat(KEY_ANIM_SPEED, speed)
      .putFloat(KEY_ANIM_INTENSITY, intensity)
      .putString(KEY_ANIM_MEDIA, customMediaUri)
      .putInt(KEY_COL_PRIMARY, primaryColor)
      .putInt(KEY_COL_SECONDARY, secondaryColor)
      .putInt(KEY_COL_TERTIARY, tertiaryColor)
      .putInt(KEY_COL_SURFACE, surfaceColor)
      .putInt(KEY_COL_TEXT, textColor)
      .apply()
  }

  fun restoreOverlayStateFromPrefs(context: Context) {
    val sp = context.applicationContext.getSharedPreferences(PREFS_RUNTIME, Context.MODE_PRIVATE)
    if (!sp.contains(KEY_COL_PRIMARY)) return
    OverlayStateBridge.syncThemeColors(
      primary = sp.getInt(KEY_COL_PRIMARY, OverlayStateBridge.primaryColor()),
      secondary = sp.getInt(KEY_COL_SECONDARY, OverlayStateBridge.secondaryColor()),
      tertiary = sp.getInt(KEY_COL_TERTIARY, OverlayStateBridge.tertiaryColor()),
      surface = sp.getInt(KEY_COL_SURFACE, OverlayStateBridge.surfaceColor()),
      text = sp.getInt(KEY_COL_TEXT, OverlayStateBridge.textColor()),
    )
    OverlayStateBridge.syncAnimation(
      preset = AnimationPreset.safeValueOf(sp.getString(KEY_ANIM_PRESET, AnimationPreset.LEGEND.name).orEmpty()),
      speed = sp.getFloat(KEY_ANIM_SPEED, 1f),
      intensity = sp.getFloat(KEY_ANIM_INTENSITY, 0.95f),
      customMediaUri = sp.getString(KEY_ANIM_MEDIA, "").orEmpty(),
    )
  }

  fun getRuntimeProvider(context: Context): ProviderConfig {
    val sp = context.applicationContext.getSharedPreferences(PREFS_RUNTIME, Context.MODE_PRIVATE)
    return ProviderConfig(
      id = sp.getString(KEY_PROVIDER_ID, "prov_astra_default").orEmpty(),
      displayName = sp.getString(KEY_PROVIDER_NAME, "LEGEND").orEmpty(),
      providerType = sp.getString(KEY_PROVIDER_TYPE, ProviderType.GPT6_ASTRA.name).orEmpty(),
      baseUrl = sp.getString(KEY_PROVIDER_URL, ProviderType.GPT6_ASTRA.defaultBaseUrl).orEmpty(),
      selectedModel = sp.getString(KEY_PROVIDER_MODEL, "legend-core").orEmpty(),
    )
  }

  fun getRuntimeAgent(context: Context): AgentProfile {
    val sp = context.applicationContext.getSharedPreferences(PREFS_RUNTIME, Context.MODE_PRIVATE)
    return AgentProfile(
      id = sp.getString(KEY_AGENT_ID, "agent_cosmic_default").orEmpty(),
      name = sp.getString(KEY_AGENT_NAME, "Legend").orEmpty(),
      wakeWord = sp.getString(KEY_AGENT_WAKE, "Legend").orEmpty(),
      voiceName = sp.getString(KEY_AGENT_VOICE, "Orus (Deep Male • Natural)").orEmpty(),
    )
  }

  fun getNotesDraft(context: Context): String =
    context.applicationContext.getSharedPreferences(PREFS_RUNTIME, Context.MODE_PRIVATE)
      .getString(KEY_NOTES_DRAFT, "").orEmpty()

  fun saveNotesDraft(context: Context, text: String) {
    context.applicationContext.getSharedPreferences(PREFS_RUNTIME, Context.MODE_PRIVATE)
      .edit().putString(KEY_NOTES_DRAFT, text).apply()
  }

  fun findInstalledFloatingAppsPackage(context: Context): String? {
    val pm = context.packageManager
    return FLOATING_APPS_PACKAGES.firstOrNull { pkg ->
      runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
        } else {
          @Suppress("DEPRECATION")
          pm.getPackageInfo(pkg, 0)
        }
        true
      }.getOrDefault(false)
    }
  }

  fun isFloatingAppsConnected(context: Context): Boolean =
    context.applicationContext.getSharedPreferences(PREFS_RUNTIME, Context.MODE_PRIVATE)
      .getBoolean(KEY_FLAPPS_CONNECTED, findInstalledFloatingAppsPackage(context) != null)

  fun setFloatingAppsConnected(context: Context, connected: Boolean) {
    context.applicationContext.getSharedPreferences(PREFS_RUNTIME, Context.MODE_PRIVATE)
      .edit().putBoolean(KEY_FLAPPS_CONNECTED, connected).apply()
  }

  fun openFloatingAppsOrPlayStore(context: Context): Boolean {
    val pkg = findInstalledFloatingAppsPackage(context)
    if (pkg != null) {
      val launch = context.packageManager.getLaunchIntentForPackage(pkg)?.apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      if (launch != null) {
        context.startActivity(launch)
        return true
      }
    }
    val playIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.lwi.android.flapps"))
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(playIntent) }
    return false
  }

  fun loadInstalledLauncherApps(context: Context): List<InstalledLauncherApp> {
    val pm = context.packageManager
    val queryIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      pm.queryIntentActivities(queryIntent, PackageManager.ResolveInfoFlags.of(0L))
    } else {
      @Suppress("DEPRECATION")
      pm.queryIntentActivities(queryIntent, 0)
    }
    return resolved
      .mapNotNull { ri ->
        val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
        if (pkg == context.packageName) return@mapNotNull null
        val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty()
        if (label.isBlank()) return@mapNotNull null
        InstalledLauncherApp(packageName = pkg, label = label)
      }
      .distinctBy { it.packageName }
      .sortedBy { it.label.lowercase() }
  }

  fun getPinnedFloatingWindows(context: Context): List<FloatingWindowPin> {
    val raw = context.applicationContext.getSharedPreferences(PREFS_RUNTIME, Context.MODE_PRIVATE)
      .getString(KEY_PINS_JSON, null)
    if (raw.isNullOrBlank()) {
      return defaultFloatingPins()
    }
    return runCatching {
      val arr = JSONArray(raw)
      val out = (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        val kind = runCatching { FloatingWindowKind.valueOf(o.optString("kind")) }.getOrNull() ?: return@mapNotNull null
        FloatingWindowPin(
          id = o.optString("id"),
          title = o.optString("title"),
          kind = kind,
          packageName = o.optString("packageName"),
          url = o.optString("url"),
        )
      }
      out.ifEmpty { defaultFloatingPins() }
    }.getOrDefault(defaultFloatingPins())
  }

  fun savePinnedFloatingWindows(context: Context, pins: List<FloatingWindowPin>) {
    val arr = JSONArray()
    pins.forEach { p ->
      arr.put(JSONObject().apply {
        put("id", p.id)
        put("title", p.title)
        put("kind", p.kind.name)
        put("packageName", p.packageName)
        put("url", p.url)
      })
    }
    context.applicationContext.getSharedPreferences(PREFS_RUNTIME, Context.MODE_PRIVATE)
      .edit().putString(KEY_PINS_JSON, arr.toString()).apply()
  }

  fun addPinnedWindow(context: Context, pin: FloatingWindowPin): List<FloatingWindowPin> {
    val current = getPinnedFloatingWindows(context).toMutableList()
    if (current.none { it.id == pin.id || (pin.packageName.isNotBlank() && it.packageName == pin.packageName) }) {
      current.add(pin)
      savePinnedFloatingWindows(context, current)
    }
    return current
  }

  fun removePinnedWindow(context: Context, id: String): List<FloatingWindowPin> {
    val next = getPinnedFloatingWindows(context).filterNot { it.id == id }
    savePinnedFloatingWindows(context, next)
    return next
  }

  fun launchAppInFloatingBounds(context: Context, packageName: String, bounds: Rect): Boolean {
    val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
    launchIntent.addFlags(
      Intent.FLAG_ACTIVITY_NEW_TASK or
        Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or
        Intent.FLAG_ACTIVITY_MULTIPLE_TASK,
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      val opts = ActivityOptions.makeBasic()
      opts.launchBounds = bounds
      runCatching {
        val method = ActivityOptions::class.java.getMethod("setLaunchWindowingMode", Int::class.javaPrimitiveType)
        method.invoke(opts, 5) // WINDOWING_MODE_FREEFORM
      }
      return runCatching {
        context.startActivity(launchIntent, opts.toBundle())
        true
      }.getOrElse {
        runCatching {
          context.startActivity(launchIntent)
          true
        }.getOrDefault(false)
      }
    }
    return runCatching {
      context.startActivity(launchIntent)
      true
    }.getOrDefault(false)
  }

  private fun defaultFloatingPins(): List<FloatingWindowPin> = listOf(
    FloatingWindowPin("pin_browser", "Floating Browser", FloatingWindowKind.BUILTIN_BROWSER, url = "https://www.google.com"),
    FloatingWindowPin("pin_notes", "Quick Notes", FloatingWindowKind.BUILTIN_NOTES),
    FloatingWindowPin("pin_calc", "Calculator", FloatingWindowKind.BUILTIN_CALCULATOR),
    FloatingWindowPin("pin_youtube", "YouTube Web", FloatingWindowKind.WEB_APP, url = "https://m.youtube.com"),
  )
}
