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

  fun isOnlineActive(
    context: Context,
    forceOffline: Boolean = com.example.services.CosmicAppRuntime.isForceOffline(context),
  ): Boolean = !forceOffline && isNetworkAvailable(context)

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
    context: Context? = null,
    attachmentNames: List<String> = emptyList(),
  ): String {
    val clean = prompt.trim()
    val lower = clean.lowercase(Locale.ROOT)
    val wantsHinglish = looksHinglishOrHindi(lower)

    if (attachmentNames.isNotEmpty()) {
      val filesDesc = attachmentNames.joinToString(", ")
      val baseBrain = OfflineBrainEngine.answerWithoutApi(clean, agent, recentHistory, context)
      return if (baseBrain != null) {
        "Attached ($filesDesc):\n\n$baseBrain"
      } else {
        "Received attachment(s): $filesDesc.\n${agent.name} has queued your files locally. Ask a specific question (summarize, create a PDF/CSV/HTML report, or run a task with them)!"
      }
    }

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

    // 3. Math & Percentage solver (simple)
    trySolveMath(clean, lower, wantsHinglish)?.let { return it }

    // 4. Procedural Offline Brain (Code, Writing, Bracket Math, EMI/BMI/SIP, Translate, Follow-ups)
    OfflineBrainEngine.answerProceduralWithoutApi(clean, agent, recentHistory)?.let { return it }

    // 5. Exact Knowledge Lookup (keeps crisp exact answers for GK queries)
    findKnowledgeAnswer(lower)?.let { kbAns ->
      return kbAns
    }

    // 6. Heavyweight Bundled JSON Knowledge Corpus (`legend_offline_brain.json` + built-in fallback)
    OfflineBrainEngine.answerCorpusWithoutApi(clean, context)?.let { richAns ->
      return richAns
    }

    // 6. Identity & Conversational Small Talk
    if (matchesAny(lower, "who are you", "what is your name", "tum kaun ho", "aap kaun", "apka naam", "tumhara naam", "introduce yourself")) {
      val nick = agent.wakeWord.ifBlank { agent.name }
      return if (wantsHinglish) {
        "Main ${agent.name} (nickname: $nick) hoon — aapka built-in offline aur online LEGEND assistant. Bina kisi API key ya internet ke bhi main chats, coding, writing, GK, math/EMI, files/videos/apps banana, aur phone ke saare bade tasks kar sakta hoon."
      } else {
        "I am ${agent.name} (wake word: $nick), your built-in offline + online LEGEND assistant. Even without any API key or internet, I handle conversations, coding, writing, math/EMI/BMI, app/file/video creation, and full multi-step phone tasks."
      }
    }

    if (matchesAny(lower, "what can you do", "help", "kya kar sakte", "offline kya")) {
      return if (wantsHinglish) {
        "${agent.name} bina API aur offline me bhi:\n• Normal chat, coding, emails, poems, essays, GK & translations\n• Math, percentages, EMI/SIP, BMI & unit conversions\n• Android APKs, Web Apps, PDF/Python/HTML files & HD MP4 videos banana\n• Bade phone tasks (YouTube, Instagram, WhatsApp, Calls, Alarms, Torch, Screen Reader)"
      } else {
        "${agent.name} works 100% locally without an API key for:\n• Conversational chat, code generation, writing (emails/essays/poems/plans) & Q&A\n• Math, percentages, EMI/SIP/BMI & unit conversions\n• Building Apps/APKs, PDFs/Scripts & HD MP4 videos\n• Multi-step phone control, calls, alarms, screen reading & routines"
      }
    }

    if (matchesAny(lower, "kaise ho", "kya haal", "how are you", "sab theek", "how r u")) {
      return if (wantsHinglish) {
        "Main bilkul badhiya hoon! ${agent.name} bina API ke bhi poori tarah ready hai. Boliye aaj kya kaam karna hai ya kis topic par baat karni hai?"
      } else {
        "Doing great and running at full speed! ${agent.name} works with zero API required—what would you like to chat about or get done today?"
      }
    }

    if (lower in listOf("hi", "hello", "hey", "hii", "namaste", "salam", "yo", "hola", "namaskar") ||
      lower.startsWith("hi ") || lower.startsWith("hello ") || lower.startsWith("hey ")
    ) {
      return if (wantsHinglish) {
        "Hello! Main ${agent.name} hoon. Aap mujhse bina API key ya internet ke bhi chat kar sakte hain, sawal pooch sakte hain, code/files banwa sakte hain, ya phone ka koi bhi bada task kara sakte hain."
      } else {
        "Hey! I'm ${agent.name}, ready right on your device. Ask anything, generate code/apps/videos, or give me a phone automation task—no API key needed!"
      }
    }

    if (matchesAny(lower, "good morning", "suprabhat")) {
      return if (wantsHinglish) "Good Morning! Aaj ka din shandar aur productive rahe. Boliye aaj pehla kaam kya karein?" else "Good morning! Wishing you a focused, productive day ahead. What shall we tackle first?"
    }
    if (matchesAny(lower, "good evening", "shubh sandhya")) {
      return if (wantsHinglish) "Good Evening! Din kaisa raha? Bataiye aaj kya help karun." else "Good evening! How did your day go? Let me know how I can help."
    }
    if (matchesAny(lower, "good night", "shubh ratri")) {
      return if (wantsHinglish) "Good Night! Aaram se soiye, subah naye energy ke saath milte hain." else "Good night! Rest well and see you tomorrow."
    }
    if (matchesAny(lower, "thank you", "thanks", "shukriya", "dhanyavad", "thx")) {
      return if (wantsHinglish) "Hamesha swagat hai! Jab bhi zarurat ho bas ${agent.name} ko bol dijiyega." else "You're very welcome! Anytime you need anything, just ask ${agent.name}."
    }

    if (matchesAny(lower, "tell me a joke", "joke sunao", "funny", "chutkula")) {
      val jokes = if (wantsHinglish) listOf(
        "Teacher: 'Batao bijli kahan se aati hai?' Student: 'Mama ke ghar se!' Teacher: 'Kaise?' Student: 'Kyunki jab bhi light jaati hai papa kehte hain—saalo ne fir kaat di!'",
        "Ek programmer dost se bola: 'Mere paas 2 problems hain — ek memory leak hai aur dusri... yaad nahi aa rahi!'",
      ) else listOf(
        "Why do programmers prefer dark mode? Because light attracts bugs!",
        "A SQL query walks into a bar, approaches two tables, and asks: 'May I join you?'",
      )
      return jokes[(System.currentTimeMillis() % jokes.size).toInt()]
    }

    if (matchesAny(lower, "motivat", "quote", "vichar", "inspire")) {
      return if (wantsHinglish) {
        "Bade results ek din me nahi aate, par har din liya gaya ek chhota action aapko sabse aage le jaata hai. Aaj ek goal choose kijiye aur abhi shuru kijiye!"
      } else {
        "Discipline beats motivation when things get hard: take one concrete step today, test it, and let momentum carry you forward."
      }
    }

    // 7. Recall recent session context if asking about earlier chat
    if (matchesAny(lower, "earlier", "previous", "pehle kya", "remember", "last message", "kya baat hui")) {
      val prev = recentHistory.lastOrNull { it.text.isNotBlank() }?.text
      if (!prev.isNullOrBlank()) {
        return if (wantsHinglish) "Pichli baat jo save hai: \"${prev.take(220)}\"" else "From your recent conversation: \"${prev.take(220)}\""
      }
    }

    // 8. Conversational Intelligent Local Synthesis (No API-key nagging!)
    val topicSnippet = clean.take(120)
    return if (wantsHinglish) {
      "Samjha — \"$topicSnippet\" ke liye ${agent.name} ka smart approach:\n" +
        "1) Pehle exact goal ya problem clearly decide karein.\n" +
        "2) Agar aapko is par code, PDF notes, HTML page, video ya Android App chahiye to seedha boliye (jaise: \"$topicSnippet par PDF banao\" ya \"app build karo\").\n" +
        "3) Agar phone par koi multi-step kaam karwana hai (jaise WhatsApp/Instagram/YouTube/Alarm/Call), to step-by-step order de sakte hain — bina API ke poora kaam ho jayega!"
    } else {
      "Got it — here is how ${agent.name} can take \"$topicSnippet\" forward right now (zero API needed):\n" +
        "• Need writing or code? Ask me to write an email, essay, poem, workout/study plan, Python/Kotlin/HTML code, or translate it.\n" +
        "• Need a deliverable? Say \"create a PDF / HTML / Python file\" or \"generate a video\" on this topic, or open App Builder.\n" +
        "• Need phone automation? Tell me the full multi-step command (open app, search, navigate, message, set alarm, call) and I'll run it locally!"
    }
  }

  fun answerForCollabRound(
    topic: String,
    agent: AgentProfile,
    round: Int,
    previousSummary: String = "",
    context: Context? = null,
  ): String {
    val clean = topic.trim()
    val lower = clean.lowercase(Locale.ROOT)
    val direct = findKnowledgeAnswer(lower)
      ?: OfflineBrainEngine.answerWithoutApi(clean, agent, emptyList(), context)
      ?: trySolveMath(clean, lower, looksHinglishOrHindi(lower))
    val angle = when {
      agent.name.contains("jarvis", ignoreCase = true) || agent.personality.contains("engineer", ignoreCase = true) ->
        "Architecture & execution breakdown"
      round == 1 -> "Core strategy & immediate action steps"
      round == 2 -> "Risk checks, optimizations & edge cases"
      else -> "Final synthesis & ready-to-execute plan"
    }
    return buildString {
      append("[${agent.name} • $angle (Round $round)] ")
      if (direct != null && round == 1) {
        append(direct)
      } else {
        val prevNote = previousSummary.take(90).takeIf { it.isNotBlank() && round > 1 }
        if (prevNote != null) {
          append("Building on \"$prevNote...\", ")
        }
        append(
          when (round) {
            1 -> "For \"$clean\", start by breaking the objective into clear milestones, leveraging on-device execution directly, and completing the highest-impact step first."
            2 -> "Checking reliability for \"$clean\": verify permissions/targets, keep automatic retry & scroll fallbacks active, and validate outputs cleanly."
            else -> "Final blueprint for \"$clean\": execute step-by-step locally, run self-checks, and save deliverables cleanly."
          },
        )
      }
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

    OfflineBrainEngine.tryEvaluateFullMathExpression(clean, lower, wantsHinglish)?.let { return it }

    val exprRegex = Regex("^(-?\\d+(?:\\.\\d+)?)\\s*([+\\-*/x×^])\\s*(-?\\d+(?:\\.\\d+)?)$")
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
    KbEntry(listOf("html", "css", "javascript"), "HTML structures webpage content, CSS styles visual layout/colors/animations, and JavaScript adds interactive logic in the browser."),
    KbEntry(listOf("api", "rest api", "json"), "An API (Application Programming Interface) lets two apps talk cleanly; REST APIs commonly exchange structured data in JSON over HTTPS."),
    KbEntry(listOf("black hole", "space", "universe"), "A black hole is a region of spacetime where gravity is so strong that nothing—not even light—can escape beyond the event horizon."),
    KbEntry(listOf("vitamin", "health", "immunity"), "Key vitamins include Vitamin C (immunity & healing), Vitamin D (bones & calcium absorption from sunlight), Vitamin A (vision), and B-complex (energy metabolism)."),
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

  fun generateOfflineFileContent(
    spec: com.example.files.FileCreationSpec,
    agent: AgentProfile,
    context: Context? = null,
  ): String {
    val topicClean = spec.topicPrompt
      .replace(Regex("(?i)\\b(create|make|generate|build|save|export|banao|banado|karo|file|pdf|csv|html|json|python|kotlin|js|txt|md)\\b"), " ")
      .replace(Regex("\\s+"), " ")
      .trim()
      .ifBlank { spec.title.replace('_', ' ') }
    val knowledgeHint = findKnowledgeAnswer(topicClean.lowercase(Locale.ROOT))
      ?: OfflineBrainEngine.answerWithoutApi(topicClean, agent, emptyList(), context).orEmpty()

    return when (spec.format) {
      com.example.files.ExportFileFormat.PYTHON -> {
        val codeAns = OfflineBrainEngine.answerWithoutApi("write python code $topicClean", agent, emptyList(), context)
          ?.substringAfter("```python\n")?.substringBeforeLast("```")?.trim()
        codeAns?.takeIf { it.length > 30 } ?: """
          # Generated offline by ${agent.name} (LEGEND)
          # Task: $topicClean

          def main():
              topic = "$topicClean"
              items = ["Step 1: Initialize", "Step 2: Process $topicClean", "Step 3: Export Result"]
              print(f"=== {topic.upper()} ===")
              for idx, step in enumerate(items, start=1):
                  print(f"{idx}. {step}")

          if __name__ == "__main__":
              main()
        """.trimIndent()
      }
      com.example.files.ExportFileFormat.KOTLIN -> """
        // Generated offline by ${agent.name} (LEGEND)
        package generated

        data class LegendTask(val title: String, val status: String = "READY")

        fun main() {
            val task = LegendTask("$topicClean")
            println("Running: ${'$'}{task.title} [${'$'}{task.status}]")
        }
      """.trimIndent()
      com.example.files.ExportFileFormat.JAVASCRIPT -> """
        // Generated offline by ${agent.name} (LEGEND)
        const topic = "$topicClean";
        console.log("LEGEND Task:", topic);
      """.trimIndent()
      com.example.files.ExportFileFormat.JSON -> """
        {
          "agent": "${agent.name}",
          "title": "${spec.title}",
          "topic": "${topicClean.replace("\"", "'")}",
          "mode": "offline_built_in",
          "items": [
            { "step": 1, "label": "Overview", "detail": "${knowledgeHint.ifBlank { "Structured summary for $topicClean" }.replace("\"", "'").replace("\n", " ")}" },
            { "step": 2, "label": "Action Plan", "detail": "Review, customize, and execute tasks locally." }
          ]
        }
      """.trimIndent()
      com.example.files.ExportFileFormat.CSV -> """
        Section,Topic,Owner,Status
        Overview,"$topicClean","${agent.name}",Ready
        Summary,"${knowledgeHint.ifBlank { "Offline generated row for $topicClean" }.replace("\"", "'").replace("\n", " ")}","${agent.name}",Active
        Action,"Follow up & review","User",Pending
      """.trimIndent()
      com.example.files.ExportFileFormat.HTML -> """
        <!DOCTYPE html>
        <html lang="en">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width, initial-scale=1" />
          <title>${spec.title}</title>
          <style>
            body { font-family: system-ui, sans-serif; background:#09090B; color:#F8FAFC; margin:24px; }
            .box { max-width:760px; margin:auto; background:#141418; border:1px solid #EF4444; border-radius:16px; padding:24px; }
            h1 { color:#EF4444; }
            pre { white-space:pre-wrap; font-family:inherit; line-height:1.6; }
          </style>
        </head>
        <body>
          <div class="box">
            <h1>$topicClean</h1>
            <p>Generated by <strong>${agent.name}</strong> (LEGEND Built-In Engine).</p>
            <pre>${knowledgeHint.ifBlank { "Custom HTML document created for your request: $topicClean." }}</pre>
          </div>
        </body>
        </html>
      """.trimIndent()
      com.example.files.ExportFileFormat.PDF, com.example.files.ExportFileFormat.TEXT -> buildString {
        appendLine("Title: $topicClean")
        appendLine("Prepared by: ${agent.name} (LEGEND)")
        appendLine()
        if (knowledgeHint.isNotBlank()) {
          appendLine("Detailed Reference:")
          appendLine(knowledgeHint)
          appendLine()
        }
        appendLine("Structured Action Notes:")
        appendLine("1. Overview: Document compiled locally for \"$topicClean\".")
        appendLine("2. Key Points: Define objectives, actionable priorities, and measurable milestones.")
        appendLine("3. Execution: Ready for offline reading, sharing, and multi-step execution.")
      }
      com.example.files.ExportFileFormat.MARKDOWN,
      com.example.files.ExportFileFormat.MP4,
      com.example.files.ExportFileFormat.ZIP,
      com.example.files.ExportFileFormat.APK -> buildString {
        appendLine("# $topicClean")
        appendLine("*Generated by ${agent.name} • LEGEND*")
        appendLine()
        if (knowledgeHint.isNotBlank()) {
          appendLine("## Summary")
          appendLine(knowledgeHint)
          appendLine()
        }
        appendLine("## Structured Outline")
        appendLine("- **Topic:** $topicClean")
        appendLine("- **Status:** Saved to Files Vault & Downloads")
      }
    }
  }
}
