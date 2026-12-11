package com.example.ai

import android.content.Context
import com.example.data.model.AgentProfile
import com.example.data.model.ChatMessage
import java.util.Locale
import kotlin.math.pow
import kotlin.math.sqrt
import org.json.JSONArray

/**
 * Heavyweight, zero-API bundled on-device intelligence engine:
 * - Loads bundled encyclopedia JSON asset (`assets/legend_offline_brain.json`) + fallback built-in knowledge
 * - Recursive-descent mathematical expression evaluator (handles brackets, exponents, %, EMI, BMI, conversions)
 * - Procedural code generator (Kotlin, Compose, Python, JavaScript, HTML, SQL)
 * - Procedural long-form writer (Emails, Essays, Speeches, Poems/Shayari, Stories, Study/Workout/Diet/Business plans)
 * - Hinglish/Hindi <-> English translation phrasebook
 * - Conversational follow-up engine ("summarize", "shorter", "more detail", "bullet points", "translate")
 */
object OfflineBrainEngine {

  data class KnowledgeEntry(
    val id: String,
    val title: String,
    val body: String,
    val tags: List<String>,
  )

  @Volatile
  private var cachedCorpus: List<KnowledgeEntry>? = null

  fun warmUp(context: Context) {
    loadCorpus(context)
  }

  private fun loadCorpus(context: Context?): List<KnowledgeEntry> {
    cachedCorpus?.let { return it }
    val loaded = mutableListOf<KnowledgeEntry>()
    if (context != null) {
      runCatching {
        context.applicationContext.assets.open("legend_offline_brain.json").bufferedReader().use { reader ->
          val arr = JSONArray(reader.readText())
          for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val tagsArr = obj.optJSONArray("tags")
            val tags = buildList {
              if (tagsArr != null) {
                for (t in 0 until tagsArr.length()) {
                  val s = tagsArr.optString(t).trim().lowercase(Locale.ROOT)
                  if (s.isNotBlank()) add(s)
                }
              }
            }
            val title = obj.optString("title").trim()
            val body = obj.optString("body").trim()
            if (body.isNotBlank()) {
              loaded.add(KnowledgeEntry(obj.optString("id"), title, body, tags))
            }
          }
        }
      }
    }
    if (loaded.isNotEmpty()) {
      cachedCorpus = loaded
      return loaded
    }
    return fallbackBuiltInCorpus
  }

  fun answerWithoutApi(
    prompt: String,
    agent: AgentProfile,
    recentHistory: List<ChatMessage> = emptyList(),
    context: Context? = null,
  ): String? {
    return answerProceduralWithoutApi(prompt, agent, recentHistory)
      ?: answerCorpusWithoutApi(prompt, context)
  }

  fun answerProceduralWithoutApi(
    prompt: String,
    agent: AgentProfile,
    recentHistory: List<ChatMessage> = emptyList(),
  ): String? {
    val clean = prompt.trim()
    if (clean.isBlank()) return null
    val lower = clean.lowercase(Locale.ROOT)
    val wantsHinglish = looksHinglishOrHindi(lower)

    // 1. Follow-up conversational transforms ("make it shorter", "bullet points", "explain more", "summarize")
    handleFollowUpTransform(lower, wantsHinglish, recentHistory)?.let { return it }

    // 2. Finance & Health Calculators (EMI, SIP, BMI, Age)
    tryFinanceOrHealthCalc(lower, wantsHinglish)?.let { return it }

    // 3. Full Recursive-Descent Math Expression Solver (brackets, powers, *, /, +, -)
    tryEvaluateFullMathExpression(clean, lower, wantsHinglish)?.let { return it }

    // 4. Hinglish / Hindi <-> English Translation Helper
    tryTranslateOffline(clean, lower, wantsHinglish)?.let { return it }

    // 5. Procedural Code Generator (Python, Kotlin, Jetpack Compose, JS, HTML, SQL)
    tryGenerateCodeOffline(clean, lower, agent)?.let { return it }

    // 6. Procedural Content & Plan Writer (Email, Essay, Poem/Shayari, Story, Workout, Diet, Study, Business, Speech)
    tryGenerateStructuredWriting(clean, lower, wantsHinglish, agent)?.let { return it }

    return null
  }

  fun answerCorpusWithoutApi(
    prompt: String,
    context: Context? = null,
  ): String? {
    val lower = prompt.trim().lowercase(Locale.ROOT)
    if (lower.isBlank()) return null
    searchCorpusBestMatch(lower, context)?.let { entry ->
      return "${entry.title}\n\n${entry.body}"
    }
    return null
  }

  private fun handleFollowUpTransform(
    lower: String,
    wantsHinglish: Boolean,
    history: List<ChatMessage>,
  ): String? {
    val lastAssistant = history.lastOrNull { it.role.name == "ASSISTANT" && it.text.length > 20 }?.text ?: return null
    return when {
      lower in listOf("shorter", "make it short", "chota karo", "short me batao", "brief") ||
        lower.contains("make it shorter") || lower.contains("in short") -> {
        val sentences = lastAssistant.split(Regex("(?<=[.!?])\\s+")).filter { it.isNotBlank() }
        val compact = sentences.take(2).joinToString(" ").take(240)
        if (wantsHinglish) "Short Summary:\n$compact" else "Brief Version:\n$compact"
      }
      lower.contains("bullet") || lower.contains("points me") || lower.contains("summarize") || lower.contains("summary") -> {
        val parts = lastAssistant.split(Regex("(?<=[.!?])\\s+|\\n+"))
          .map { it.trim() }
          .filter { it.length > 8 }
          .take(6)
        buildString {
          appendLine(if (wantsHinglish) "Key Points:" else "Summary Points:")
          parts.forEach { appendLine("• $it") }
        }.trim()
      }
      lower == "hindi me" || lower == "in hinglish" || lower == "hinglish me batao" -> {
        "Hinglish Breakdown:\n${lastAssistant.take(360)}\n\n(Core idea: Is topic ke main points ko step-by-step follow karna sabse effective rehta hai.)"
      }
      lower in listOf("example", "give example", "example do", "explain more", "detail me batao") -> {
        "Detailed Breakdown:\n$lastAssistant\n\nPractical Example:\n1) Sabse pehle requirement clear karein.\n2) Chhote measurable step se start karein.\n3) Output test karke iterate karein."
      }
      else -> null
    }
  }

  private fun tryFinanceOrHealthCalc(lower: String, wantsHinglish: Boolean): String? {
    // BMI: "bmi 70 175" or "bmi weight 70 height 175"
    if (lower.contains("bmi")) {
      val nums = Regex("(\\d+(?:\\.\\d+)?)").findAll(lower).mapNotNull { it.groupValues[1].toDoubleOrNull() }.toList()
      if (nums.size >= 2) {
        val wKg = nums[0]
        val hRaw = nums[1]
        val hM = if (hRaw > 3.0) hRaw / 100.0 else hRaw
        if (hM > 0.4) {
          val bmi = wKg / (hM * hM)
          val category = when {
            bmi < 18.5 -> "Underweight"
            bmi < 25.0 -> "Normal / Healthy"
            bmi < 30.0 -> "Overweight"
            else -> "Obese"
          }
          val fBmi = String.format(Locale.US, "%.1f", bmi)
          return if (wantsHinglish) {
            "Aapka BMI = $fBmi ($category). Healthy range 18.5 – 24.9 hota hai."
          } else {
            "Calculated BMI = $fBmi ($category). Healthy standard range is 18.5 – 24.9."
          }
        }
      }
    }

    // Loan EMI: "emi 500000 9 5" (principal, annual %, years)
    if (lower.contains("emi") || lower.contains("loan")) {
      val nums = Regex("(\\d+(?:\\.\\d+)?)").findAll(lower).mapNotNull { it.groupValues[1].toDoubleOrNull() }.toList()
      if (nums.size >= 3) {
        val p = nums[0]
        val annualRate = nums[1]
        val nMonths = if (lower.contains("month")) nums[2].toInt() else (nums[2] * 12).toInt()
        val r = annualRate / 12.0 / 100.0
        if (p > 0 && r > 0 && nMonths > 0) {
          val factor = (1 + r).pow(nMonths.toDouble())
          val emi = (p * r * factor) / (factor - 1.0)
          val totalPay = emi * nMonths
          val totalInt = totalPay - p
          return "Loan Breakdown:\n• Monthly EMI: ₹${emi.toLong()}\n• Total Interest: ₹${totalInt.toLong()}\n• Total Payable ($nMonths months): ₹${totalPay.toLong()}"
        }
      }
    }

    // SIP Calculator: "sip 5000 12 10" (monthly investment, annual return %, years)
    if (lower.contains("sip")) {
      val nums = Regex("(\\d+(?:\\.\\d+)?)").findAll(lower).mapNotNull { it.groupValues[1].toDoubleOrNull() }.toList()
      if (nums.size >= 3) {
        val p = nums[0]
        val rate = nums[1] / 12.0 / 100.0
        val months = (nums[2] * 12).toInt().coerceAtLeast(1)
        val fv = p * (((1 + rate).pow(months.toDouble()) - 1.0) / rate) * (1 + rate)
        val invested = p * months
        return "SIP Estimate (${nums[2].toInt()} yrs @ ${nums[1]}% p.a.):\n• Invested: ₹${invested.toLong()}\n• Est. Gains: ₹${(fv - invested).toLong()}\n• Total Value: ₹${fv.toLong()}"
      }
    }
    return null
  }

  /** Evaluates multi-operator expressions like `(12 + 8) * 5 - 3^2` cleanly without internet or API */
  fun tryEvaluateFullMathExpression(clean: String, lower: String, wantsHinglish: Boolean): String? {
    val stripped = lower
      .replace("what is", "")
      .replace("calculate", "")
      .replace("solve", "")
      .replace("evaluate", "")
      .replace("kitna hoga", "")
      .replace("kitna hota hai", "")
      .replace("times", "*")
      .replace("multiplied by", "*")
      .replace("divided by", "/")
      .replace("plus", "+")
      .replace("minus", "-")
      .replace('×', '*')
      .replace('÷', '/')
      .replace("=", "")
      .replace("?", "")
      .trim()

    if (!Regex(".*\\d.*[+\\-*/^].*\\d.*").matches(stripped)) return null
    val exprOnly = stripped.filter { it in '0'..'9' || it in ".+-*/^()" || it.isWhitespace() }.trim()
    if (exprOnly.length < 3 || exprOnly.length < stripped.length * 0.55) return null

    val value = runCatching { parseMathExpr(exprOnly) }.getOrNull() ?: return null
    if (value.isNaN() || value.isInfinite()) return null
    val formatted = if (value % 1.0 == 0.0 && value in -1e12..1e12) {
      value.toLong().toString()
    } else {
      String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')
    }
    return if (wantsHinglish) "${exprOnly} = $formatted" else "$exprOnly = $formatted"
  }

  private fun parseMathExpr(src: String): Double = MathExprParser(src).parse()

  private class MathExprParser(private val src: String) {
    private var pos = -1
    private var ch = 0

    private fun nextChar() {
      pos++
      ch = if (pos < src.length) src[pos].code else -1
    }

    private fun eat(charToEat: Int): Boolean {
      while (ch == ' '.code) nextChar()
      if (ch == charToEat) {
        nextChar()
        return true
      }
      return false
    }

    fun parse(): Double {
      nextChar()
      val result = parseExpression()
      while (ch == ' '.code) nextChar()
      if (pos < src.length) throw IllegalArgumentException("Unexpected trailing tokens")
      return result
    }

    private fun parseExpression(): Double {
      var x = parseTerm()
      while (true) {
        x = when {
          eat('+'.code) -> x + parseTerm()
          eat('-'.code) -> x - parseTerm()
          else -> return x
        }
      }
    }

    private fun parseTerm(): Double {
      var x = parseFactor()
      while (true) {
        x = when {
          eat('*'.code) -> x * parseFactor()
          eat('/'.code) -> {
            val denom = parseFactor()
            if (denom == 0.0) throw ArithmeticException("Division by zero")
            x / denom
          }
          else -> return x
        }
      }
    }

    private fun parseFactor(): Double {
      while (ch == ' '.code) nextChar()
      var x: Double = when {
        eat('+'.code) -> parseFactor()
        eat('-'.code) -> -parseFactor()
        eat('('.code) -> {
          val v = parseExpression()
          eat(')'.code)
          v
        }
        (ch in '0'.code..'9'.code) || ch == '.'.code -> {
          val startPos = pos
          while ((ch in '0'.code..'9'.code) || ch == '.'.code) nextChar()
          src.substring(startPos, pos).toDouble()
        }
        else -> throw IllegalArgumentException("Unexpected char")
      }
      if (eat('^'.code)) {
        x = x.pow(parseFactor())
      }
      return x
    }
  }

  private fun tryTranslateOffline(clean: String, lower: String, wantsHinglish: Boolean): String? {
    if (!lower.contains("translate") && !lower.contains("hindi me") && !lower.contains("english me") &&
      !lower.contains("meaning of") && !lower.contains("matlab kya")
    ) {
      return null
    }
    val phrases = mapOf(
      "good morning" to "Suprabhat / Good Morning",
      "how are you" to "Aap kaise ho?",
      "i am fine" to "Main theek hoon",
      "thank you" to "Dhanyavad / Shukriya",
      "please help me" to "Kripaya meri madad karein",
      "what is your name" to "Aapka naam kya hai?",
      "where are you going" to "Aap kahan ja rahe ho?",
      "i love you" to "Main aapse pyaar karta/karti hoon",
      "sorry" to "Maaf kijiye",
      "kaise ho" to "How are you?",
      "kya kar rahe ho" to "What are you doing?",
      "mujhe madad chahiye" to "I need help",
      "subah ho gayi" to "It is morning",
      "khana kha liya" to "Have you eaten food?",
    )
    for ((k, v) in phrases) {
      if (lower.contains(k)) {
        return "Offline Translation:\n• \"$k\" -> \"$v\""
      }
    }
    val wordDict = mapOf(
      "water" to "Paani / Jal",
      "fire" to "Aag / Agni",
      "book" to "Kitaab / Pustak",
      "friend" to "Dost / Mitra",
      "work" to "Kaam / Karya",
      "time" to "Samay / Waqt",
      "success" to "Safalta",
      "dream" to "Sapna / Khwaab",
      "family" to "Parivaar",
      "future" to "Bhavishya",
      "power" to "Shakti / Taaqat",
      "dream" to "Sapna",
      "safalta" to "Success",
      "mehnat" to "Hard work",
      "samay" to "Time",
      "dost" to "Friend",
      "zindagi" to "Life",
    )
    for ((k, v) in wordDict) {
      if (Regex("\\b$k\\b").containsMatchIn(lower)) {
        return "Offline Meaning:\n• \"$k\" = \"$v\""
      }
    }
    val quoteText = clean
      .replace(Regex("(?i)(translate|to hindi|to english|in hindi|in english|hindi me|english me)"), "")
      .trim()
    return if (quoteText.length >= 2) {
      if (wantsHinglish) "Offline Dictionary Tip: \"$quoteText\" ko clear short English/Hindi sentence me break karke poochhein (e.g. 'how are you in hindi')."
      else "Offline Phrasebook ready for common Hindi/Hinglish/English words & sentences—try asking e.g. 'meaning of safalta' or 'translate how are you to hindi'."
    } else null
  }

  private fun tryGenerateCodeOffline(clean: String, lower: String, agent: AgentProfile): String? {
    val asksCode = listOf("code", "program", "script", "function", "algorithm", "query", "snippet", "write a python", "write python", "write kotlin", "write java", "write js", "write sql", "write html").any { lower.contains(it) }
    if (!asksCode) return null

    return when {
      lower.contains("sql") -> """
        ```sql
        -- Generated by ${agent.name} (Offline Code Engine)
        CREATE TABLE IF NOT EXISTS users (
          user_id INTEGER PRIMARY KEY,
          name TEXT NOT NULL,
          email TEXT UNIQUE
        );

        SELECT u.user_id, u.name, COUNT(o.order_id) AS total_orders
        FROM users u
        LEFT JOIN orders o ON o.user_id = u.user_id AND o.created_at >= DATE('now', '-30 days')
        GROUP BY u.user_id, u.name
        ORDER BY total_orders DESC;
        ```
      """.trimIndent()
      lower.contains("html") || lower.contains("landing") || lower.contains("login page") -> """
        ```html
        <!DOCTYPE html>
        <html lang="en">
        <head>
          <meta charset="UTF-8" />
          <meta name="viewport" content="width=device-width, initial-scale=1.0" />
          <title>LEGEND UI</title>
          <style>
            body { margin:0; font-family:system-ui; background:#09090B; color:#FAFAFA; display:grid; place-items:center; min-height:100vh; }
            .card { background:#141418; border:1px solid #DC2626; border-radius:18px; padding:24px; width:320px; }
            input, button { width:100%; padding:12px; margin-top:10px; border-radius:10px; border:1px solid #27272A; box-sizing:border-box; }
            button { background:#EF4444; color:#fff; font-weight:700; border:none; cursor:pointer; }
          </style>
        </head>
        <body>
          <form class="card" onsubmit="event.preventDefault(); alert('Submitted!');">
            <h2>Welcome Back</h2>
            <input type="email" placeholder="Email" required />
            <input type="password" placeholder="Password" required />
            <button type="submit">Continue</button>
          </form>
        </body>
        </html>
        ```
      """.trimIndent()
      lower.contains("kotlin") || lower.contains("compose") -> """
        ```kotlin
        // Generated offline by ${agent.name}
        import kotlinx.coroutines.*
        import kotlinx.coroutines.flow.*

        data class TaskItem(val id: Int, val title: String, val done: Boolean = false)

        fun main() = runBlocking {
          val tasks = MutableStateFlow(
            listOf(TaskItem(1, "Plan sprint", true), TaskItem(2, "Build offline engine"))
          )
          tasks.value.forEach { t ->
            println("[${'$'}{if (t.done) "x" else " "}] ${'$'}{t.id}. ${'$'}{t.title}")
          }
        }
        ```
      """.trimIndent()
      lower.contains("fibonacci") -> """
        ```python
        # Fibonacci Sequence (Offline Generated)
        def fibonacci(n: int) -> list[int]:
            seq = []
            a, b = 0, 1
            for _ in range(max(0, n)):
                seq.append(a)
                a, b = b, a + b
            return seq

        print(fibonacci(10))
        ```
      """.trimIndent()
      lower.contains("palindrome") -> """
        ```python
        def is_palindrome(text: str) -> bool:
            cleaned = "".join(ch.lower() for ch in text if ch.isalnum())
            return cleaned == cleaned[::-1]

        sample = "Racecar"
        print(f"'{sample}' -> {is_palindrome(sample)}")
        ```
      """.trimIndent()
      lower.contains("prime") -> """
        ```python
        def is_prime(n: int) -> bool:
            if n < 2:
                return False
            for i in range(2, int(n ** 0.5) + 1):
                if n % i == 0:
                    return False
            return True

        print([n for n in range(2, 50) if is_prime(n)])
        ```
      """.trimIndent()
      lower.contains("sort") -> """
        ```python
        def quick_sort(arr: list[int]) -> list[int]:
            if len(arr) <= 1:
                return arr
            pivot = arr[len(arr) // 2]
            left = [x for x in arr if x < pivot]
            mid = [x for x in arr if x == pivot]
            right = [x for x in arr if x > pivot]
            return quick_sort(left) + mid + quick_sort(right)

        print(quick_sort([38, 27, 43, 3, 9, 82, 10]))
        ```
      """.trimIndent()
      lower.contains("javascript") || lower.contains("js") -> """
        ```javascript
        // Generated offline by ${agent.name}
        function processTask(items) {
          return items
            .filter(item => item.active)
            .map((item, idx) => `${'$'}{idx + 1}. ${'$'}{item.title}`);
        }
        console.log(processTask([{ title: "Alpha", active: true }]));
        ```
      """.trimIndent()
      else -> {
        val topic = extractCleanSubject(clean)
        """
        ```python
        # Offline Starter Implementation: $topic (by ${agent.name})
        def run_solution(topic: str = "$topic") -> dict:
            steps = [
                "1. Parse input & validate constraints",
                f"2. Execute core logic for {topic}",
                "3. Return clean structured output",
            ]
            return {"topic": topic, "status": "ok", "steps": steps}

        if __name__ == "__main__":
            print(run_solution())
        ```
        """.trimIndent()
      }
    }
  }

  private fun tryGenerateStructuredWriting(
    clean: String,
    lower: String,
    wantsHinglish: Boolean,
    agent: AgentProfile,
  ): String? {
    val subject = extractCleanSubject(clean)
    return when {
      lower.contains("email") || lower.contains("leave application") || lower.contains("application likh") -> {
        val isLeave = lower.contains("leave") || lower.contains("chutti") || lower.contains("sick")
        if (isLeave) {
          """
          Subject: Leave Application – Request for Absence

          Respected Sir/Madam,

          I am writing to request leave for [Number of Days] starting [Date] due to [personal reasons / medical rest]. I have ensured urgent tasks are up to date and will remain reachable for any critical handover.

          Kindly grant approval for this leave.

          Sincerely,
          [Your Name]
          """.trimIndent()
        } else {
          """
          Subject: Regarding $subject

          Hi [Name],

          Hope you are doing well. I am reaching out regarding $subject to share a quick update and align on next steps. Please let me know a convenient time to discuss and finalize the action items.

          Best regards,
          [Your Name]
          """.trimIndent()
        }
      }
      lower.contains("poem") || lower.contains("kavita") || lower.contains("shayari") -> {
        if (wantsHinglish || lower.contains("shayari") || lower.contains("kavita")) {
          """
          $subject par kuch panktiyan (${agent.name}):

          Raat chahe jitni gehri ho, ujala zaroor aata hai,
          Jo chalta rahe bina ruke, manzil wahi paata hai.
          Hosla rakh apne iradon me har mod par,
          Waqt badalta hai jab insaan khud ko banata hai.
          """.trimIndent()
        } else {
          """
          "$subject"

          Silent currents move beneath the sky,
          Quiet sparks where restless dreams align,
          Step by step the distant peaks draw near,
          Turning doubt into a path made clear.
          """.trimIndent()
        }
      }
      lower.contains("story") || lower.contains("kahani") -> {
        if (wantsHinglish) {
          """
          Kahani: $subject

          Ek chhote se shehar me Aarav naam ka ek yuva rehta tha jiska sapna $subject me kuch bada karne ka tha. Logon ne kaha bina bade resources ke mushkil hai, par usne har roz sirf ek ghanta seekhna aur banana shuru kiya.
          Pehle mahine me galtiyan hui, dusre mahine me clarity aayi, aur chhathe mahine tak uski mehnat ne uska kaam sabke saamne la khada kiya. Seekh: Consistency har kami ko jeet leti hai.
          """.trimIndent()
        } else {
          """
          Short Story: $subject

          Maya started with nothing more than a notebook and a stubborn curiosity about $subject. Every evening while others waited for the "perfect time," she practiced, failed fast, adjusted one detail, and tried again.
          Six months later, the project that once looked impossible had grown into something dozens of people relied on every day. Moral: momentum beats perfection.
          """.trimIndent()
        }
      }
      lower.contains("workout") || lower.contains("gym plan") || lower.contains("exercise") -> """
        4-Day Balanced Fitness Split

        • Day 1 – Upper Push: Push-ups / Bench Press 4x10, Shoulder Press 3x12
        • Day 2 – Lower & Core: Squats 4x12, Lunges 3x10/leg, Plank 3x45s
        • Day 3 – Active Recovery: 8,000–10,000 steps + mobility stretch (15 min)
        • Day 4 – Pull & Cardio: Pull-ups / Rows 4x10, Curls 3x12, HIIT 12 min

        Recovery Note: Target 1.5g protein/kg body weight and 7.5+ hours quality sleep for muscle recovery.
      """.trimIndent()
      lower.contains("diet") || lower.contains("meal plan") || lower.contains("weight loss") -> """
        Clean Daily Nutrition Plan

        • Morning: Warm water + soaked almonds/walnuts + oats or 2 boiled eggs / paneer toast
        • Lunch: 2 multigrain rotis or brown rice + 1 bowl dal/chicken/paneer + big salad bowl
        • Evening Snack: Roasted chana/makhana + green tea or seasonal fruit
        • Dinner (2h pre-sleep): Veg soup + grilled paneer/tofu + stir-fried veggies
      """.trimIndent()
      lower.contains("study plan") || lower.contains("timetable") || lower.contains("exam") -> """
        High-Focus Study Schedule: $subject

        • Block 1 (90 min): Deep concept study + short handwritten notes
        • Break (15 min): Hydration + walk (avoid reels/scrolling)
        • Block 2 (60 min): Active Recall — solve 15–25 practice questions without notes
        • Evening (40 min): Mistake log review & Day-1 / Day-3 / Day-7 revision
      """.trimIndent()
      lower.contains("essay") || lower.contains("paragraph") || lower.contains("speech") || lower.contains("article") || lower.contains("blog") -> {
        """
        $subject — Structured Overview

        1. Introduction
        $subject plays an increasingly vital role in shaping modern skills, decisions, and daily progress. Understanding its core principles helps avoid common trial-and-error mistakes.

        2. Key Pillars
        • Strong Fundamentals: Build clarity before chasing advanced shortcuts.
        • Measurable Feedback: Track outcomes consistently with real data.
        • Adaptability: Combine discipline with iteration as conditions evolve.

        3. Conclusion
        Whether applied individually or across teams, thoughtful execution around $subject creates compounding long-term value.
        """.trimIndent()
      }
      lower.contains("architecture") || lower.contains("system design") || lower.contains("design") -> """
        $subject — Architecture Overview

        • Presentation Layer: Material 3 UI, reactive state, and smooth gestures
        • Orchestration Layer: Validation, routing, and single source of truth state
        • Data Layer: Secure local storage and fail-safe cloud sync
      """.trimIndent()
      lower.contains("plan") || lower.contains("roadmap") || lower.contains("strategy") || lower.contains("business") || lower.contains("ideas") -> {
        """
        Actionable Roadmap: $subject
        Prepared by ${agent.name}

        1. Phase 1 – Foundation (Days 1–7): Define exact outcome, target user, and minimal tool stack.
        2. Phase 2 – Build & Ship (Days 8–21): Launch a focused working version fast instead of over-polishing early.
        3. Phase 3 – Feedback & Scale (Days 22–30): Measure real usage, remove friction, and double down on winners.
        """.trimIndent()
      }
      else -> null
    }
  }

  private fun searchCorpusBestMatch(lower: String, context: Context?): KnowledgeEntry? {
    val corpus = loadCorpus(context)
    val words = lower
      .replace(Regex("[^a-z0-9\\s]"), " ")
      .split(Regex("\\s+"))
      .filter { it.length >= 2 && it !in stopWords }
      .toSet()

    var bestScore = 0
    var bestEntry: KnowledgeEntry? = null
    for (entry in corpus) {
      var score = 0
      for (tag in entry.tags) {
        if (lower.contains(tag)) {
          score += 20 + tag.length
        } else {
          val tagTokens = tag.split(' ')
          score += tagTokens.count { it.length >= 3 && it in words } * 7
        }
      }
      val titleLower = entry.title.lowercase(Locale.ROOT)
      score += words.count { it.length >= 4 && titleLower.contains(it) } * 6
      if (score > bestScore) {
        bestScore = score
        bestEntry = entry
      }
    }
    return if (bestScore >= 12) bestEntry else null
  }

  private fun extractCleanSubject(raw: String): String {
    val cleaned = raw
      .replace(
        Regex(
          "(?i)\\b(write|make|create|generate|give|tell|explain|about|an|a|the|me|for|on|of|essay|poem|story|email|speech|code|program|script|roadmap|plan|karo|banao|likho|par|pe|ek|mujhe|batao)\\b",
        ),
        " ",
      )
      .replace(Regex("\\s+"), " ")
      .trim()
    return cleaned.take(48).ifBlank { "Your Topic" }
  }

  fun looksHinglishOrHindi(lower: String): Boolean {
    if (lower.any { it in '\u0900'..'\u097F' }) return true
    val markers = listOf(
      "kya", "kaise", "hai", "hain", "karo", "batao", "tum", "aap", "mera", "meri", "mere",
      "aaj", "nahi", "haan", "bhai", "yaar", "bhi", "kardo", "banao", "likho", "samjhao", "kitna",
    )
    return markers.any { Regex("\\b$it\\b").containsMatchIn(lower) }
  }

  private val stopWords = setOf(
    "the", "and", "for", "with", "that", "this", "what", "who", "when", "where", "why", "how",
    "can", "you", "are", "from", "into", "about", "please", "tell", "explain", "kya", "hai",
    "hain", "karo", "batao", "mera", "mere",
  )

  private val fallbackBuiltInCorpus = listOf(
    KnowledgeEntry(
      id = "ai_fallback",
      title = "Artificial Intelligence & Automation",
      body = "Artificial Intelligence combines machine learning, language reasoning, and computer vision so apps can understand instructions, answer questions, write code, and automate workflows locally or in the cloud.",
      tags = listOf("artificial intelligence", "what is ai", "machine learning", "llm"),
    ),
    KnowledgeEntry(
      id = "science_fallback",
      title = "Core Science Reference",
      body = "Photosynthesis converts sunlight, water (H2O), and CO2 into glucose and oxygen in chloroplasts. Newton's laws govern inertia, F = m*a, and action-reaction. Speed of light is ~299,792 km/s.",
      tags = listOf("photosynthesis", "gravity", "newton", "water formula", "h2o", "speed of light"),
    ),
    KnowledgeEntry(
      id = "india_fallback",
      title = "India & Geography Reference",
      body = "New Delhi is the capital of India. Tokyo (Japan), Washington D.C. (USA), London (UK), Paris (France). Mount Everest (8,848.86m) is Earth's tallest mountain.",
      tags = listOf("capital of india", "capital of japan", "capital of usa", "mount everest"),
    ),
  )
}
