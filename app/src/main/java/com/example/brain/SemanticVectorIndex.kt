package com.example.brain

import java.util.Locale
import kotlin.math.sqrt

/**
 * Lightweight on-device semantic vector indexer (64-dim signed token + char-trigram hashing
 * with L2 normalization). Enables fast offline hybrid vector + keyword memory recall across
 * English, Hindi, and Hinglish without external embedding APIs.
 */
object SemanticVectorIndex {
  private const val DIMS = 64

  fun embed(text: String): FloatArray {
    val vec = FloatArray(DIMS)
    val clean = text.lowercase(Locale.ROOT)
      .replace(Regex("[^a-z0-9\\u0900-\\u097f\\s]"), " ")
      .trim()
    if (clean.isBlank()) return vec

    val tokens = clean.split(Regex("\\s+")).filter { it.length >= 2 }
    for (tok in tokens) {
      val w = if (tok.length >= 4) 1.5f else 1.0f
      addHashedFeature(vec, "w:$tok", w)
      if (tok.length >= 4) {
        for (i in 0..(tok.length - 3)) {
          addHashedFeature(vec, "tri:${tok.substring(i, i + 3)}", 0.55f)
        }
      }
    }

    var normSq = 0f
    for (v in vec) normSq += v * v
    if (normSq > 1e-8f) {
      val inv = (1.0 / sqrt(normSq.toDouble())).toFloat()
      for (i in vec.indices) vec[i] *= inv
    }
    return vec
  }

  fun encode(vec: FloatArray): String =
    vec.joinToString(",") { String.format(Locale.US, "%.4f", it) }

  fun decode(blob: String): FloatArray {
    if (blob.isBlank()) return FloatArray(DIMS)
    val parts = blob.split(',')
    val out = FloatArray(DIMS)
    for (i in 0 until minOf(DIMS, parts.size)) {
      out[i] = parts[i].toFloatOrNull() ?: 0f
    }
    return out
  }

  fun cosineSimilarity(a: FloatArray, b: FloatArray): Double {
    val len = minOf(a.size, b.size)
    if (len == 0) return 0.0
    var dot = 0.0
    var magA = 0.0
    var magB = 0.0
    for (i in 0 until len) {
      val va = a[i].toDouble()
      val vb = b[i].toDouble()
      dot += va * vb
      magA += va * va
      magB += vb * vb
    }
    val denom = sqrt(magA) * sqrt(magB)
    return if (denom <= 1e-9) 0.0 else (dot / denom).coerceIn(-1.0, 1.0)
  }

  private fun addHashedFeature(vec: FloatArray, feature: String, weight: Float) {
    val h = feature.hashCode()
    val idx = (h and Int.MAX_VALUE) % DIMS
    val sign = if ((h ushr 31) == 0) 1f else -1f
    vec[idx] += sign * weight
  }
}
