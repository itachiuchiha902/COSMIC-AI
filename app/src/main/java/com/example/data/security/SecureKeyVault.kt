package com.example.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SecureKeyVault(context: Context) {
  private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  fun saveSecret(slotId: String, secret: String) {
    val cleaned = secret.trim()
    if (cleaned.isEmpty()) {
      removeSecret(slotId)
      return
    }
    val encrypted = encryptValue(cleaned)
    prefs.edit().putString(KEY_PREFIX + slotId, encrypted).apply()
  }

  fun getSecret(slotId: String): String {
    val raw = prefs.getString(KEY_PREFIX + slotId, null) ?: return ""
    return decryptValue(raw)
  }

  fun hasSecret(slotId: String): Boolean = getSecret(slotId).isNotBlank()

  fun removeSecret(slotId: String) {
    prefs.edit().remove(KEY_PREFIX + slotId).apply()
  }

  private fun getOrCreateAesKey(): SecretKey? = runCatching {
    val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
    if (existing != null) return@runCatching existing

    val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
    val spec = KeyGenParameterSpec.Builder(
      KEY_ALIAS,
      KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
    )
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setKeySize(256)
      .build()
    gen.init(spec)
    gen.generateKey()
  }.getOrNull()

  private fun encryptValue(plain: String): String {
    val key = getOrCreateAesKey() ?: return "raw:" + Base64.encodeToString(plain.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    return runCatching {
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.ENCRYPT_MODE, key)
      val iv = cipher.iv
      val cipherBytes = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
      val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
      val dataB64 = Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
      "gcm:$ivB64:$dataB64"
    }.getOrElse {
      "raw:" + Base64.encodeToString(plain.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    }
  }

  private fun decryptValue(encoded: String): String {
    if (encoded.startsWith("raw:")) {
      return runCatching {
        String(Base64.decode(encoded.removePrefix("raw:"), Base64.NO_WRAP), Charsets.UTF_8)
      }.getOrDefault("")
    }
    if (!encoded.startsWith("gcm:")) return ""
    val parts = encoded.removePrefix("gcm:").split(":", limit = 2)
    if (parts.size != 2) return ""
    val key = getOrCreateAesKey() ?: return ""
    return runCatching {
      val iv = Base64.decode(parts[0], Base64.NO_WRAP)
      val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
      String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
    }.getOrDefault("")
  }

  companion object {
    private const val PREFS_NAME = "cosmic_secure_vault"
    private const val KEY_PREFIX = "secret_"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "cosmic_vault_aes_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
  }
}
