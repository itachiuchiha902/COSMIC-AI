package com.example.data.remote

import com.example.data.model.DatabaseConfig
import com.example.data.model.DatabaseType
import com.example.data.security.SecureKeyVault
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class DatabaseStorageClient(
  private val keyVault: SecureKeyVault,
) {
  private val client = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(25, TimeUnit.SECONDS)
    .writeTimeout(25, TimeUnit.SECONDS)
    .build()

  fun vaultSlot(dbId: String): String = "db_key_$dbId"

  suspend fun testConnection(
    dbType: DatabaseType,
    endpointUrl: String,
    tableName: String,
    apiKey: String,
  ): Result<String> = withContext(Dispatchers.IO) {
    if (dbType == DatabaseType.LOCAL_MOBILE) {
      return@withContext Result.success("Mobile Storage + RAM active locally (zero cloud latency).")
    }
    val base = endpointUrl.trim().trimEnd('/')
    val table = tableName.trim().ifBlank { "cosmic_snapshots" }
    val key = apiKey.trim()
    if (!base.startsWith("http://") && !base.startsWith("https://")) {
      return@withContext Result.failure(IllegalArgumentException("Enter a valid http/https API URL."))
    }

    runCatching {
      val reqBuilder = when (dbType) {
        DatabaseType.SUPABASE -> {
          val url = "$base/rest/v1/$table?select=id,updated_at&limit=1"
          Request.Builder()
            .url(url)
            .get()
            .addHeader("apikey", key)
            .addHeader("Authorization", "Bearer $key")
            .addHeader("Accept", "application/json")
        }
        DatabaseType.CUSTOM_REST -> {
          val url = if (base.endsWith(table)) base else "$base/$table"
          Request.Builder()
            .url(url)
            .get()
            .apply {
              if (key.isNotBlank()) addHeader("Authorization", "Bearer $key")
            }
            .addHeader("Accept", "application/json")
        }
        DatabaseType.LOCAL_MOBILE -> error("Handled above")
      }
      client.newCall(reqBuilder.build()).execute().use { resp ->
        val bodyStr = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) {
          throw IllegalStateException("HTTP ${resp.code}: ${bodyStr.take(180)}")
        }
        "Connected (${resp.code}) to ${dbType.label}"
      }
    }
  }

  suspend fun pushSnapshot(
    config: DatabaseConfig,
    snapshotJson: String,
  ): Result<String> = withContext(Dispatchers.IO) {
    val type = config.resolvedType()
    if (type == DatabaseType.LOCAL_MOBILE) {
      return@withContext Result.success("Saved directly to Mobile Storage + RAM.")
    }
    val key = keyVault.getSecret(vaultSlot(config.id))
    val base = config.endpointUrl.trim().trimEnd('/')
    val table = config.tableName.trim().ifBlank { "cosmic_snapshots" }

    runCatching {
      val payload = JSONObject().apply {
        put("id", "cosmic_primary")
        put("updated_at", System.currentTimeMillis())
        put("snapshot", JSONObject(snapshotJson))
      }
      val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())

      val req = when (type) {
        DatabaseType.SUPABASE -> {
          Request.Builder()
            .url("$base/rest/v1/$table?on_conflict=id")
            .post(body)
            .addHeader("apikey", key)
            .addHeader("Authorization", "Bearer $key")
            .addHeader("Content-Type", "application/json")
            .addHeader("Prefer", "resolution=merge-duplicates,return=minimal")
            .build()
        }
        DatabaseType.CUSTOM_REST -> {
          val url = if (base.endsWith(table)) base else "$base/$table"
          Request.Builder()
            .url(url)
            .post(body)
            .apply { if (key.isNotBlank()) addHeader("Authorization", "Bearer $key") }
            .addHeader("Content-Type", "application/json")
            .build()
        }
        DatabaseType.LOCAL_MOBILE -> error("Handled above")
      }

      client.newCall(req).execute().use { resp ->
        val err = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) {
          throw IllegalStateException("Sync failed (${resp.code}): ${err.take(180)}")
        }
        "Synced workspace to ${config.displayName}"
      }
    }
  }

  suspend fun pullSnapshot(config: DatabaseConfig): Result<String> = withContext(Dispatchers.IO) {
    val type = config.resolvedType()
    if (type == DatabaseType.LOCAL_MOBILE) {
      return@withContext Result.failure(IllegalStateException("Mobile Storage + RAM is already loaded locally."))
    }
    val key = keyVault.getSecret(vaultSlot(config.id))
    val base = config.endpointUrl.trim().trimEnd('/')
    val table = config.tableName.trim().ifBlank { "cosmic_snapshots" }

    runCatching {
      val req = when (type) {
        DatabaseType.SUPABASE -> {
          Request.Builder()
            .url("$base/rest/v1/$table?id=eq.cosmic_primary&select=snapshot&limit=1")
            .get()
            .addHeader("apikey", key)
            .addHeader("Authorization", "Bearer $key")
            .addHeader("Accept", "application/json")
            .build()
        }
        DatabaseType.CUSTOM_REST -> {
          val url = if (base.endsWith(table)) base else "$base/$table"
          Request.Builder()
            .url(url)
            .get()
            .apply { if (key.isNotBlank()) addHeader("Authorization", "Bearer $key") }
            .addHeader("Accept", "application/json")
            .build()
        }
        DatabaseType.LOCAL_MOBILE -> error("Handled above")
      }

      client.newCall(req).execute().use { resp ->
        val raw = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) {
          throw IllegalStateException("Pull failed (${resp.code}): ${raw.take(180)}")
        }
        val trimmed = raw.trim()
        val snapObj = when {
          trimmed.startsWith("[") -> {
            val arr = JSONArray(trimmed)
            if (arr.length() == 0) throw IllegalStateException("No saved snapshot found in remote table.")
            val row = arr.getJSONObject(0)
            row.optJSONObject("snapshot") ?: row
          }
          trimmed.startsWith("{") -> {
            val obj = JSONObject(trimmed)
            obj.optJSONObject("snapshot") ?: obj
          }
          else -> throw IllegalStateException("Unexpected response format.")
        }
        snapObj.toString()
      }
    }
  }
}
