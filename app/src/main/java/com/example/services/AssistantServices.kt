package com.example.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R

class CosmicVoiceForegroundService : Service() {
  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val mgr = getSystemService(NotificationManager::class.java)
      mgr.createNotificationChannel(
        NotificationChannel(CHANNEL_ID, "Cosmic Voice Session", NotificationManager.IMPORTANCE_LOW),
      )
    }
    val openPending = PendingIntent.getActivity(
      this,
      0,
      Intent(this, MainActivity::class.java),
      PendingIntent.FLAG_IMMUTABLE,
    )
    val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle("Cosmic Voice Session Active")
      .setContentText("Listening for agent commands and wake words")
      .setContentIntent(openPending)
      .setOngoing(true)
      .build()
    startForeground(NOTIF_ID, notif)
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      stopSelf()
      return START_NOT_STICKY
    }
    return START_STICKY
  }

  companion object {
    const val CHANNEL_ID = "cosmic_voice_channel"
    const val NOTIF_ID = 4102
    const val ACTION_STOP = "com.example.ACTION_STOP_VOICE_FGS"
  }
}

class CosmicVoiceInteractionService : VoiceInteractionService()

class CosmicVoiceInteractionSessionService : VoiceInteractionSessionService() {
  override fun onNewSession(args: Bundle?): VoiceInteractionSession =
    CosmicVoiceSession(this)
}

class CosmicVoiceSession(context: Context) : VoiceInteractionSession(context) {
  override fun onShow(args: Bundle?, showFlags: Int) {
    super.onShow(args, showFlags)
    val intent = Intent(context, MainActivity::class.java).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
      putExtra(CosmicOverlayService.EXTRA_START_VOICE, true)
    }
    context.startActivity(intent)
    hide()
  }
}

object LauncherIconManager {
  private val aliases = mapOf(
    "DEFAULT" to "com.example.MainActivity",
    "NEBULA" to "com.example.LauncherAliasNebula",
    "AURORA" to "com.example.LauncherAliasAurora",
  )

  fun applyIconStyle(context: Context, styleKey: String) {
    val pm = context.packageManager
    val target = aliases[styleKey] ?: aliases.getValue("DEFAULT")
    aliases.values.forEach { componentClass ->
      val state = if (componentClass == target) {
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED
      } else {
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED
      }
      runCatching {
        pm.setComponentEnabledSetting(
          ComponentName(context.packageName, componentClass),
          state,
          PackageManager.DONT_KILL_APP,
        )
      }
    }
  }
}
