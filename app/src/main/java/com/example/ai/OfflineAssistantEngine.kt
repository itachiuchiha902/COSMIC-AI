package com.example.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.data.model.AgentProfile
import com.example.data.model.ChatMessage
import com.example.services.ScreenNodeInfo
import com.example.services.ScreenSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.pow
import kotlin.math.sqrt

object OfflineAssistantEngine {

  fun isNetworkAvailable(context: Context): Boolean {
    return runCatching {
      val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
      val net = cm.activeNetwork ?: return false
      val caps = cm.getNetworkCapabilities(net) ?: return false
      caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(false)
  }

  fun findOfflineNodeMatch(snap: ScreenSnapshot?, targetQuery: String): ScreenNodeInfo? {
    if (snap == null || targetQuery.isBlank()) return null
    val q = targetQuery.trim().lowercase(Locale.ROOT)
    val candidates = snap.nodes.filter { it.clickable || it.editable || it.text.isNotBlank() || it.contentDesc.isNotBlank() }
    return candidates.firstOrNull { n ->
      n.text.equals(q, ignoreCase = true) || n.contentDesc.equals(q, ignoreCase = true)
    } ?: candidates.firstOrNull { n ->
      n.text.contains(q, ignoreCase = true) ||
        n.contentDesc.contains(q, ignoreCase = true) ||
        n.hintText.contains(q, ignoreCase = true) ||
        n.viewId.contains(q, ignoreCase = true)
    }
  }

  fun answerOfflineChat(
    prompt: String,
    agent: AgentProfile,
    recentHistory: List<ChatMessage> = emptyList(),
  ): String {
    val clean = prompt.trim()
    val lower = clean.lowercase(Locale.ROOT)
    val wantsHinglish = looksHinglishOrHindi(lower)

    // 1. Live Date / Time queries
    if (matchesAny(lower, "what time", "current time", "time kya", "kitne baje", "samay", "tell me the time")) {
      val t = SimpleDateFormat("hh:mm a, EEEE dd MMM yyyy", Locale.getDefault()).format(Date())
      return if (wantsHinglish) "Abhi time $t hai." else "The current time is $t."
    }
    if (matchesAny(lower, "today's date", "what is the date", "what day is", "aaj ki tarikh", "aaj kaun sa din", "aaj date")) {
      val d = SimpleDateFormat("EEEE, dd MMMM yyyy", Locale.getDefault()).format(Date())
      return if (wantsHinglish) "Aaj $d hai." else "Today is $d."
    }

    // 2. Unit conversions
    tryUnitConversion(lower, wantsHinglish)?.let { return it }

    // 3. Math & Percentage solver
    trySolveMath(clean, lower, wantsHinglish)?.let { return it }

    // 4. Identity & Conversational Small Talk
    if (matchesAny(lower, "who are you", "what is your name", "tum kaun ho", "aap kaun", "apka naam", "tumhara naam", "introduce yourself")) {
      val nick = agent.wakeWord.ifBlank { agent.name }
      return if (wantsHinglish) {
        "Main ${agent.name} (nickname: $nick) hoon — aapka offline aur online COSMIC AI assistant. Bina internet ke bhi main normal chat, Q&A, calculations, aur apps/phone tasks kar sakta hoon."
      } else {
        "I am ${agent.name} (wake word: $nick), your COSMIC AI assistant. Even offline, I can chat with you, answer questions, solve math, and run local phone tasks."
      }
    }

    if (matchesAny(lower, "what can you do", "help", "kya kar sakte", "offline kya")) {
      return if (wantsHinglish) {
        "${agent.name} offline me bhi: 1) Normal chat & GK Q&A, 2) Math aur unit conversions, 3) Apps kholna, Torch ON/OFF, Calls, Screen reading, aur Routines chala sakta hai."
      } else {
        "${agent.name} works offline for casual chat, Q&A knowledge, math & unit conversions, launching apps, toggling flashlight, reading screen nodes, and running offline commands."
      }
    }

    if (matchesAny(lower, "kaise ho", "kya haal", "how are you", "sab theek", "how r u")) {
      return if (wantsHinglish) {
        "Main bilkul badhiya hoon! ${agent.name} offline mode me bhi ready hai. Boliye aaj kya help karun?"
      } else {
        "Doing great and running smoothly in offline mode! How can ${agent.name} help you right now?"
      }
    }

    if (lower in listOf("hi", "hello", "hey", "hii", "namaste", "salam", "yo", "hola") ||
      lower.startsWith("hi ") || lower.startsWith("hello ") || lower.startsWith("hey ")
    ) {
      return if (wantsHinglish) {
        "Hello! Main ${agent.name} hoon. Aap bina internet ke bhi mujhse sawal pooch sakte hain ya phone tasks kara sakte hain."
      } else {
        "Hey! ${agent.name} here in offline mode. Ask me any question, calculation, or phone task!"
      }
    }

    if (matchesAny(lower, "good morning", "suprabhat")) {
      return if (wantsHinglish) "Good Morning! Aaj ka din productive aur awesome rahe. Bataiye kya kaam shuru karein?" else "Good morning! Hope you have a focused and great day ahead. What shall we tackle first?"
    }
    if (matchesAny(lower, "good night", "shubh ratri")) {
      return if (wantsHinglish) "Good Night! Aaram se soiye, subah phir milte hain." else "Good night! Rest well and catch you tomorrow."
    }
    if (matchesAny(lower, "thank you", "thanks", "shukriya", "dhanyavad", "thx")) {
      return if (wantsHinglish) "Welcome! Jab bhi zarurat ho ${agent.name} ko bol dijiyega." else "You're welcome! Anytime you need help, ${agent.name} is ready."
    }

    if (matchesAny(lower, "tell me a joke", "joke sunao", "funny", "chutkula")) {
      return if (wantsHinglish) {
        "Ek programmer dost se bola: 'Mere paas 2 problems hain — ek memory leak hai aur dusri... yaad nahi aa rahi!'"
      } else {
        "Why do programmers prefer dark mode? Because light attracts bugs!"
      }
    }

    if (matchesAny(lower, "motivat", "quote", "vichar")) {
      return if (wantsHinglish) {
        "Chhote consistent steps har roz lene se bada result banta hai — aaj ek kaam poora karke momentum pakdo!"
      } else {
        "Consistency beats intensity: small daily steps compound into breakthroughs."
      }
    }

    // 5. Offline Knowledge Q&A matching
    findKnowledgeAnswer(lower)?.let { kbAns ->
      return kbAns
    }

    // 6. Recall recent session context if asking about earlier chat
    if (matchesAny(lower, "earlier", "previous", "pehle kya", "remember", "last message")) {
      val prev = recentHistory.lastOrNull { it.text.isNotBlank() }?.text
      if (!prev.isNullOrBlank()) {
        return if (wantsHinglish) "Pichli baat jo save hai: \"${prev.take(180)}\"" else "From your recent conversation: \"${prev.take(180)}\""
      }
    }

    // 7. Honest graceful fallback when offline and topic needs live internet/cloud LLM
    return if (wantsHinglish) {
      "Abhi phone offline hai (ya AI API key connected nahi hai), isliye ${agent.name} offline brain par chal raha hai. Main normal chat, GK sawal (Science, Capitals, Tech, History), math/conversions, aur device tasks (apps open, torch, calls, settings) bina internet ke kar sakta hoon."
    } else {
      "${agent.name} is currently running in offline mode (no internet or active cloud API key). I can answer offline Q&A topics (science, world capitals, tech, coding), solve math & unit conversions, chat normally, or execute offline device tasks."
    }
  }

  private fun looksHinglishOrHindi(lower: String): Boolean {
    if (lower.any { it in '\u0900'..'\u097F' }) return true
    val markers = listOf("kya", "kaise", "hai", "hain", "karo", "batao", "tum", "aap", "mera", "aaj", "nahi", "haan", "bhai", "yaar")
    return markers.any { Regex("\\b$it\\b").containsMatchIn(lower) }
  }

  private fun matchesAny(lower: String, vararg phrases: String): Boolean =
    phrases.any { lower.contains(it) }

  private fun tryUnitConversion(lower: String, wantsHinglish: Boolean): String? {
    val kmToMiles = Regex("(\\d+(?:\\.\\d+)?)\\s*(?:km|kilometer|kilometers)\\s*(?:to|in|into|me)\\s*(?:mile|miles)")
      .find(lower)
    if (kmToMiles != null) {
      val km = kmToMiles.groupValues[1].toDoubleOrNull() ?: return null
      val miles = km * 0.621371
      return "${km} km = ${String.format(Locale.US, "%.2f", miles)} miles."
    }
    val cToF = Regex("(-?\\d+(?:\\.\\d+)?)\\s*(?:c|celsius)\\s*(?:to|in|into)\\s*(?:f|fahrenheit)").find(lower)
    if (cToF != null) {
      val c = cToF.groupValues[1].toDoubleOrNull() ?: return null
      val f = (c * 9.0 / 5.0) + 32.0
      return "${c}°C = ${String.format(Locale.US, "%.1f", f)}°F."
    }
    val fToC = Regex("(-?\\d+(?:\\.\\d+)?)\\s*(?:f|fahrenheit)\\s*(?:to|in|into)\\s*(?:c|celsius)").find(lower)
    if (fToC != null) {
      val f = fToC.groupValues[1].toDoubleOrNull() ?: return null
      val c = (f - 32.0) * 5.0 / 9.0
      return "${f}°F = ${String.format(Locale.US, "%.1f", c)}°C."
    }
    val kgToG = Regex("(\\d+(?:\\.\\d+)?)\\s*kg\\s*(?:to|in|into|me)\\s*(?:g|gram|grams)").find(lower)
    if (kgToG != null) {
      val kg = kgToG.groupValues[1].toDoubleOrNull() ?: return null
      return "${kg} kg = ${(kg * 1000).toLong()} grams."
    }
    val kgToLbs = Regex("(\\d+(?:\\.\\d+)?)\\s*kg\\s*(?:to|in|into)\\s*(?:lb|lbs|pound|pounds)").find(lower)
    if (kgToLbs != null) {
      val kg = kgToLbs.groupValues[1].toDoubleOrNull() ?: return null
      return "${kg} kg = ${String.format(Locale.US, "%.2f", kg * 2.20462)} lbs."
    }
    val gbToMb = Regex("(\\d+(?:\\.\\d+)?)\\s*gb\\s*(?:to|in|into)\\s*mb").find(lower)
    if (gbToMb != null) {
      val gb = gbToMb.groupValues[1].toDoubleOrNull() ?: return null
      return if (wantsHinglish) "${gb} GB = ${(gb * 1024).toLong()} MB hote hain." else "${gb} GB = ${(gb * 1024).toLong()} MB."
    }
    return null
  }

  private fun trySolveMath(clean: String, lower: String, wantsHinglish: Boolean): String? {
    val pctMatch = Regex("(\\d+(?:\\.\\d+)?)\\s*%\\s*(?:of|ka)\\s*(\\d+(?:\\.\\d+)?)").find(lower)
    if (pctMatch != null) {
      val p = pctMatch.groupValues[1].toDoubleOrNull() ?: return null
      val total = pctMatch.groupValues[2].toDoubleOrNull() ?: return null
      val res = (p / 100.0) * total
      return "${p}% of ${total} = ${formatNumber(res)}"
    }

    val sqrtMatch = Regex("(?:square root of|sqrt|vargmul)\\s*(\\d+(?:\\.\\d+)?)").find(lower)
    if (sqrtMatch != null) {
      val v = sqrtMatch.groupValues[1].toDoubleOrNull() ?: return null
      return "Square root of $v = ${formatNumber(sqrt(v))}"
    }

    val normalized = lower
      .replace("plus", "+")
      .replace("minus", "-")
      .replace("multiplied by", "*")
      .replace("times", "*")
      .replace("divided by", "/")
      .replace("what is", "")
      .replace("calculate", "")
      .replace("kitna hota hai", "")
      .replace("kitna hoga", "")
      .replace("=", "")
      .replace("?", "")
      .trim()

    val exprRegex = Regex("(-?\\d+(?:\\.\\d+)?)\\s*([+\\-*/x×^])\\s*(-?\\d+(?:\\.\\d+)?)")
    val match = exprRegex.find(normalized)
    if (match != null && normalized.length <= 42) {
      val a = match.groupValues[1].toDoubleOrNull() ?: return null
      val op = match.groupValues[2]
      val b = match.groupValues[3].toDoubleOrNull() ?: return null
      val ans = when (op) {
        "+" -> a + b
        "-" -> a - b
        "*", "x", "×" -> a * b
        "/" -> if (b != 0.0) a / b else return if (wantsHinglish) "Zero se divide nahi kar sakte." else "Cannot divide by zero."
        "^" -> a.pow(b)
        else -> return null
      }
      return if (wantsHinglish) "Answer hai: ${formatNumber(ans)}" else "Result: ${formatNumber(ans)}"
    }
    return null
  }

  private fun formatNumber(value: Double): String =
    if (value % 1.0 == 0.0 && value in -1e12..1e12) value.toLong().toString()
    else String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')

  private data class KbEntry(val keywords: List<String>, val answer: String)

  private val knowledgeBase = listOf(
    KbEntry(listOf("capital of india", "india capital", "bharat ki rajdhani"), "New Delhi is the capital of India."),
    KbEntry(listOf("capital of usa", "capital of america", "us capital"), "Washington, D.C. is the capital of the United States."),
    KbEntry(listOf("capital of uk", "capital of england"), "London is the capital of the United Kingdom."),
    KbEntry(listOf("capital of japan"), "Tokyo is the capital of Japan."),
    KbEntry(listOf("capital of france"), "Paris is the capital of France."),
    KbEntry(listOf("capital of china"), "Beijing is the capital of China."),
    KbEntry(listOf("capital of russia"), "Moscow is the capital of Russia."),
    KbEntry(listOf("capital of germany"), "Berlin is the capital of Germany."),
    KbEntry(listOf("capital of pakistan"), "Islamabad is the capital of Pakistan."),
    KbEntry(listOf("capital of nepal"), "Kathmandu is the capital of Nepal."),
    KbEntry(listOf("photosynthesis", "prakash sanshleshan"), "Photosynthesis is the process by which green plants use sunlight, water, and carbon dioxide (CO2) to produce glucose and oxygen inside chloroplasts using chlorophyll."),
    KbEntry(listOf("gravity", "gurutvakarshan"), "Gravity is a fundamental force of attraction between objects with mass. On Earth, gravitational acceleration is about 9.81 m/s²."),
    KbEntry(listOf("speed of light", "light speed", "prakash ki gati"), "The speed of light in vacuum is approximately 299,792 km/s (about 3 × 10^8 m/s)."),
    KbEntry(listOf("water formula", "formula of water", "h2o", "pani ka formula"), "The chemical formula of water is H2O — two hydrogen atoms bonded to one oxygen atom."),
    KbEntry(listOf("solar system", "planets", "grah"), "The Solar System has 8 planets orbiting the Sun: Mercury, Venus, Earth, Mars, Jupiter, Saturn, Uranus, and Neptune."),
    KbEntry(listOf("largest planet"), "Jupiter is the largest planet in our Solar System."),
    KbEntry(listOf("closest planet", "nearest planet"), "Mercury is the closest planet to the Sun."),
    KbEntry(listOf("red planet"), "Mars is called the Red Planet because of iron oxide (rust) on its surface."),
    KbEntry(listOf("artificial intelligence", "what is ai", "machine learning", "kya hai ai"), "Artificial Intelligence (AI) is software designed to perform tasks requiring human-like intelligence—such as language understanding, vision, reasoning, and automation. Machine Learning is the subfield where systems learn patterns from data."),
    KbEntry(listOf("what is ram", "ram kya hai", "random access memory"), "RAM (Random Access Memory) is high-speed temporary memory used by a phone or computer to keep active apps and running data ready for instant access by the CPU."),
    KbEntry(listOf("what is cpu", "processor"), "The CPU (Central Processing Unit) is the main processor that executes instructions and calculations for all apps and the operating system."),
    KbEntry(listOf("what is android"), "Android is an open-source mobile operating system based on the Linux kernel, developed by Google for smartphones, tablets, wearables, and TVs."),
    KbEntry(listOf("kotlin"), "Kotlin is a modern, statically typed programming language from JetBrains and Google's preferred language for Android app development."),
    KbEntry(listOf("python"), "Python is a high-level, readable programming language widely used in AI/ML, automation, web backends, and data science."),
    KbEntry(listOf("human heart", "heart beat", "dil"), "The human heart has 4 chambers and pumps oxygenated blood throughout the body, averaging 60–100 beats per minute at rest."),
    KbEntry(listOf("bones in human", "how many bones"), "An adult human skeleton has 206 bones."),
    KbEntry(listOf("longest river"), "The Nile (around 6,650 km) and the Amazon are the world's longest rivers; the Amazon carries the largest water volume."),
    KbEntry(listOf("highest mountain", "tallest mountain", "mount everest"), "Mount Everest is Earth's highest mountain above sea level at 8,848.86 meters."),
    KbEntry(listOf("internet", "wi-fi", "wifi"), "The Internet is a global network of interconnected computers communicating via TCP/IP, while Wi-Fi uses local radio waves (2.4 / 5 / 6 GHz) to connect devices wirelessly to a router."),
    KbEntry(listOf("dna"), "DNA (Deoxyribonucleic Acid) is the double-helix molecule carrying genetic instructions in almost all living organisms."),
    KbEntry(listOf("newton", "laws of motion"), "Newton's 3 laws of motion: 1) Inertia (objects stay at rest or uniform motion unless acted on), 2) F = m × a, 3) Every action has an equal and opposite reaction."),
    KbEntry(listOf("oxygen", "o2"), "Oxygen (O2) makes up about 21% of Earth's atmosphere and is essential for cellular respiration."),
  )

  private fun findKnowledgeAnswer(lower: String): String? {
    var bestScore = 0
    var bestAnswer: String? = null
    for (entry in knowledgeBase) {
      var score = 0
      for (kw in entry.keywords) {
        if (lower.contains(kw)) {
          score += kw.length + 10
        }
      }
      if (score > bestScore) {
        bestScore = score
        bestAnswer = entry.answer
      }
    }
    return bestAnswer
  }
}
