package com.example.services

import android.app.Activity
import android.app.ActivityManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Drawable
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

data class InstalledAppWidgetItem(
  val label: String,
  val appName: String,
  val packageName: String,
  val className: String,
  val componentName: ComponentName,
  val minWidthDp: Int,
  val minHeightDp: Int,
  val icon: Drawable?,
  val hasConfigureActivity: Boolean,
)

data class DevicePulseInfo(
  val batteryPercent: Int,
  val isCharging: Boolean,
  val availRamMb: Long,
  val totalRamMb: Long,
)

object HomeWidgetRuntime {
  private const val APPWIDGET_HOST_ID = 2048

  @Volatile
  private var hostInstance: AppWidgetHost? = null

  private val httpClient = OkHttpClient.Builder()
    .connectTimeout(12, TimeUnit.SECONDS)
    .readTimeout(15, TimeUnit.SECONDS)
    .build()

  fun getHost(context: Context): AppWidgetHost {
    return hostInstance ?: synchronized(this) {
      hostInstance ?: AppWidgetHost(context.applicationContext, APPWIDGET_HOST_ID).also {
        hostInstance = it
      }
    }
  }

  fun startListening(context: Context) {
    runCatching { getHost(context).startListening() }
  }

  fun stopListening(context: Context) {
    runCatching { getHost(context).stopListening() }
  }

  fun loadInstalledWidgetProviders(context: Context): List<InstalledAppWidgetItem> {
    val manager = AppWidgetManager.getInstance(context.applicationContext)
    val pm = context.packageManager
    val density = context.resources.displayMetrics.density.coerceAtLeast(1f)

    val providers: List<AppWidgetProviderInfo> = runCatching {
      manager.installedProviders
    }.getOrDefault(emptyList())

    return providers.mapNotNull { info ->
      val comp = info.provider ?: return@mapNotNull null
      if (comp.packageName == context.packageName) return@mapNotNull null
      val widgetLabel = runCatching { info.loadLabel(pm).orEmpty() }.getOrDefault("").ifBlank {
        comp.shortClassName.substringAfterLast('.')
      }
      val appLabel = runCatching {
        val ai = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          pm.getApplicationInfo(comp.packageName, android.content.pm.PackageManager.ApplicationInfoFlags.of(0L))
        } else {
          @Suppress("DEPRECATION")
          pm.getApplicationInfo(comp.packageName, 0)
        }
        pm.getApplicationLabel(ai).toString()
      }.getOrDefault(comp.packageName)

      val icon = runCatching {
        info.loadIcon(context, context.resources.displayMetrics.densityDpi)
          ?: pm.getApplicationIcon(comp.packageName)
      }.getOrNull()

      InstalledAppWidgetItem(
        label = widgetLabel,
        appName = appLabel,
        packageName = comp.packageName,
        className = comp.className,
        componentName = comp,
        minWidthDp = (info.minWidth / density).toInt().coerceIn(110, 360),
        minHeightDp = (info.minHeight / density).toInt().coerceIn(110, 380),
        icon = icon,
        hasConfigureActivity = info.configure != null,
      )
    }.sortedWith(compareBy({ it.appName.lowercase() }, { it.label.lowercase() }))
  }

  fun allocateAppWidgetId(context: Context): Int =
    runCatching { getHost(context).allocateAppWidgetId() }.getOrDefault(-1)

  fun deleteAppWidgetId(context: Context, appWidgetId: Int) {
    if (appWidgetId > 0) {
      runCatching { getHost(context).deleteAppWidgetId(appWidgetId) }
    }
  }

  fun tryBindAppWidget(context: Context, appWidgetId: Int, provider: ComponentName): Boolean {
    if (appWidgetId <= 0) return false
    return runCatching {
      AppWidgetManager.getInstance(context.applicationContext)
        .bindAppWidgetIdIfAllowed(appWidgetId, provider)
    }.getOrDefault(false)
  }

  fun buildBindIntent(appWidgetId: Int, provider: ComponentName): Intent =
    Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
      putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
      putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider)
    }

  fun launchConfigureIfNeeded(
    activity: Activity?,
    context: Context,
    appWidgetId: Int,
    requestCode: Int = 9204,
  ): Boolean {
    if (activity == null || appWidgetId <= 0) return false
    val info = runCatching {
      AppWidgetManager.getInstance(context.applicationContext).getAppWidgetInfo(appWidgetId)
    }.getOrNull() ?: return false
    if (info.configure == null) return false
    return runCatching {
      getHost(context).startAppWidgetConfigureActivityForResult(activity, appWidgetId, 0, requestCode, null)
      true
    }.getOrDefault(false)
  }

  fun createHostView(
    context: Context,
    appWidgetId: Int,
    widthDp: Int,
    heightDp: Int,
  ): AppWidgetHostView? {
    if (appWidgetId <= 0) return null
    val manager = AppWidgetManager.getInstance(context.applicationContext)
    val info = runCatching { manager.getAppWidgetInfo(appWidgetId) }.getOrNull() ?: return null
    return runCatching {
      val host = getHost(context)
      val hostView = host.createView(context, appWidgetId, info)
      hostView.setAppWidget(appWidgetId, info)
      val w = widthDp.coerceAtLeast(110)
      val h = heightDp.coerceAtLeast(110)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        hostView.updateAppWidgetSize(Bundle(), listOf(android.util.SizeF(w.toFloat(), h.toFloat())))
      } else {
        @Suppress("DEPRECATION")
        hostView.updateAppWidgetSize(Bundle(), w, h, w, h)
      }
      hostView
    }.getOrNull()
  }

  suspend fun fetchLiveWeather(city: String): Result<String> = withContext(Dispatchers.IO) {
    val cleanCity = city.trim().ifBlank { "New Delhi" }
    runCatching {
      val encoded = URLEncoder.encode(cleanCity, "UTF-8")
      val geoReq = Request.Builder()
        .url("https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=en&format=json")
        .get()
        .build()
      val geoBody = httpClient.newCall(geoReq).execute().use { resp ->
        if (!resp.isSuccessful) error("Weather lookup failed (${resp.code})")
        resp.body?.string().orEmpty()
      }
      val geoJson = JSONObject(geoBody)
      val results = geoJson.optJSONArray("results")
      if (results == null || results.length() == 0) {
        error("City \"$cleanCity\" not found")
      }
      val first = results.getJSONObject(0)
      val lat = first.getDouble("latitude")
      val lon = first.getDouble("longitude")
      val resolvedName = first.optString("name", cleanCity)
      val country = first.optString("country", "")

      val weatherReq = Request.Builder()
        .url("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m")
        .get()
        .build()
      val weatherBody = httpClient.newCall(weatherReq).execute().use { resp ->
        if (!resp.isSuccessful) error("Forecast error (${resp.code})")
        resp.body?.string().orEmpty()
      }
      val cur = JSONObject(weatherBody).getJSONObject("current")
      val temp = cur.optDouble("temperature_2m", 0.0)
      val feels = cur.optDouble("apparent_temperature", temp)
      val humidity = cur.optInt("relative_humidity_2m", 0)
      val wind = cur.optDouble("wind_speed_10m", 0.0)
      val code = cur.optInt("weather_code", 0)
      val condition = describeWmoCode(code)
      val locationTitle = if (country.isNotBlank()) "$resolvedName, $country" else resolvedName

      "$locationTitle\n${String.format("%.1f", temp)}°C • $condition\nFeels ${String.format("%.0f", feels)}°C • Humidity $humidity% • Wind ${String.format("%.0f", wind)} km/h"
    }
  }

  private fun describeWmoCode(code: Int): String = when (code) {
    0 -> "Clear Sky"
    1, 2 -> "Partly Cloudy"
    3 -> "Overcast"
    45, 48 -> "Foggy"
    51, 53, 55, 56, 57 -> "Drizzle"
    61, 63, 65, 66, 67 -> "Rain"
    71, 73, 75, 77 -> "Snow"
    80, 81, 82 -> "Rain Showers"
    85, 86 -> "Snow Showers"
    95, 96, 99 -> "Thunderstorm"
    else -> "Atmospheric ($code)"
  }

  fun readLiveDevicePulse(context: Context): DevicePulseInfo {
    val batteryIntent = runCatching {
      context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()
    val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else -1
    val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    runCatching { am?.getMemoryInfo(memInfo) }
    val availMb = memInfo.availMem / (1024L * 1024L)
    val totalMb = memInfo.totalMem / (1024L * 1024L)

    return DevicePulseInfo(
      batteryPercent = pct,
      isCharging = charging,
      availRamMb = availMb,
      totalRamMb = totalMb,
    )
  }
}
