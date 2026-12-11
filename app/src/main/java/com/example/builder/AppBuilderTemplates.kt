package com.example.builder

import com.example.data.model.AppBuilderProject
import com.example.data.model.BuilderProjectFile
import com.example.data.model.BuilderTargetType
import java.util.Locale

object AppBuilderTemplates {

  fun sanitizePackageName(appName: String, customPkg: String = ""): String {
    if (customPkg.matches(Regex("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*){2,}$"))) {
      return customPkg
    }
    val slug = appName.lowercase(Locale.ROOT)
      .replace(Regex("[^a-z0-9]"), "")
      .take(14)
      .ifBlank { "legendapp" }
    return "com.legend.apps.$slug"
  }

  fun sanitizeAppName(prompt: String, fallback: String = "LEGEND Mini App"): String {
    val words = prompt.trim()
      .replace(Regex("[^a-zA-Z0-9 ]"), " ")
      .split(Regex("\\s+"))
      .filter { it.length > 2 && it.lowercase(Locale.ROOT) !in setOf("build", "make", "create", "banao", "bana", "ek", "app", "application", "android", "apk", "web", "webapp", "for", "with", "that", "please", "mujhe", "karo") }
      .take(3)
    return if (words.isEmpty()) fallback else words.joinToString(" ") { w ->
      w.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
    }
  }

  fun ensureProjectFiles(
    appName: String,
    packageName: String,
    targetType: BuilderTargetType,
    generatedFiles: List<BuilderProjectFile>,
    previewHtml: String,
  ): List<BuilderProjectFile> {
    if (targetType == BuilderTargetType.WEB_APP) {
      val map = LinkedHashMap<String, String>()
      map["index.html"] = previewHtml.ifBlank {
        generatedFiles.firstOrNull { it.path.endsWith(".html", ignoreCase = true) }?.content
          ?: buildGenericPreviewHtml(appName, "Interactive Web App")
      }
      generatedFiles.forEach { f ->
        if (f.path.isNotBlank() && f.content.isNotBlank()) {
          map[f.path] = f.content
        }
      }
      map["README.md"] = "# $appName\n\nBuilt inside LEGEND Application Builder.\nOpen `index.html` in any browser."
      return map.entries.map { BuilderProjectFile(it.key, it.value) }
    }

    val pkgPath = packageName.replace('.', '/')
    val defaults = linkedMapOf(
      "settings.gradle.kts" to buildSettingsGradle(appName),
      "build.gradle.kts" to buildRootGradle(),
      "gradle.properties" to buildGradleProperties(),
      "app/build.gradle.kts" to buildAppGradle(packageName),
      "app/src/main/AndroidManifest.xml" to buildManifestXml(packageName),
      "app/src/main/res/values/strings.xml" to buildStringsXml(appName),
      "app/src/main/res/values/themes.xml" to buildThemesXml(),
      ".github/workflows/build-apk.yml" to buildGitHubWorkflowXml(),
      "preview/index.html" to previewHtml,
    )

    val hasMainActivity = generatedFiles.any { it.path.endsWith("MainActivity.kt") }
    if (!hasMainActivity) {
      defaults["app/src/main/java/$pkgPath/MainActivity.kt"] = buildFallbackKotlinMainActivity(appName, packageName)
    }

    generatedFiles.forEach { f ->
      val cleanPath = f.path.trimStart('/')
      if (cleanPath.isNotBlank() && f.content.isNotBlank()) {
        defaults[cleanPath] = f.content
      }
    }
    return defaults.entries.map { BuilderProjectFile(it.key, it.value) }
  }

  fun generateOfflineOrTemplateApp(
    instruction: String,
    targetType: BuilderTargetType,
    existing: AppBuilderProject?,
    webResearchContext: String = "",
  ): TemplateOutput {
    val lower = instruction.lowercase(Locale.ROOT)
    val appName = existing?.name?.takeIf { existing.files.isNotEmpty() && it != "New LEGEND App" && it != "New Cosmic App" }
      ?: sanitizeAppName(instruction)
    val pkg = existing?.packageName?.takeIf { it.isNotBlank() } ?: sanitizePackageName(appName)

    val specialized = DynamicAppCodeSynthesizer.trySynthesizeSpecialized(
      instruction = instruction,
      appName = appName,
      packageName = pkg,
      webResearchContext = webResearchContext,
    )
    if (specialized != null) {
      val coreFiles = if (targetType == BuilderTargetType.ANDROID_APK) {
        specialized.kotlinFiles
      } else {
        listOf(BuilderProjectFile("index.html", specialized.previewHtml)) + specialized.extraWebFiles
      }
      return TemplateOutput(
        appName = appName,
        packageName = pkg,
        summary = specialized.summary,
        previewHtml = specialized.previewHtml,
        files = ensureProjectFiles(appName, pkg, targetType, coreFiles, specialized.previewHtml),
      )
    }

    val customFallback by lazy {
      DynamicAppCodeSynthesizer.synthesizeCustomDomainApp(
        instruction = instruction,
        appName = appName,
        packageName = pkg,
        webResearchContext = webResearchContext,
      )
    }

    val classicTriple: Triple<String, String, String>? = when {
      lower.contains("calc") || lower.contains("math") -> Triple(
        "Built interactive **$appName** calculator with live expression evaluation, history tape, and Material 3 keypad.",
        buildCalculatorHtml(appName),
        buildCalculatorKotlin(appName, pkg),
      )
      lower.contains("expense") || lower.contains("budget") || lower.contains("money") || lower.contains("kharch") -> Triple(
        "Built **$appName** expense & budget manager with category tracking, live totals, and item management.",
        buildExpenseTrackerHtml(appName),
        buildExpenseTrackerKotlin(appName, pkg),
      )
      lower.contains("todo") || lower.contains("task") || lower.contains("habit") || lower.contains("checklist") -> Triple(
        "Built **$appName** task & habit tracker with progress bar, priority pills, and completion toggles.",
        buildTodoHtml(appName),
        buildTodoKotlin(appName, pkg),
      )
      lower.contains("note") || lower.contains("diary") || lower.contains("journal") || lower.contains("memo") -> Triple(
        "Built interactive **$appName** Notes & Journal app with color tags, search, and create/delete notes.",
        buildNotesHtml(appName),
        buildNotesKotlin(appName, pkg),
      )
      lower.contains("timer") || lower.contains("pomodoro") || lower.contains("stopwatch") || lower.contains("clock") -> Triple(
        "Built **$appName** Focus Timer & Pomodoro app with start/pause/reset countdown and focus cycles.",
        buildTimerHtml(appName),
        buildTimerKotlin(appName, pkg),
      )
      lower.contains("shop") || lower.contains("store") || lower.contains("cart") || lower.contains("ecommerce") || lower.contains("food") -> Triple(
        "Built **$appName** Storefront & Shopping Cart app with interactive product catalog, quantities, and live checkout.",
        buildStoreHtml(appName),
        buildFallbackKotlinMainActivity(appName, pkg, instruction),
      )
      lower.contains("music") || lower.contains("player") || lower.contains("song") || lower.contains("audio") -> Triple(
        "Built **$appName** Music Player with interactive track queue, animated progress bar, play/pause, and skip controls.",
        buildMusicHtml(appName),
        buildFallbackKotlinMainActivity(appName, pkg, instruction),
      )
      lower.contains("chat") || lower.contains("message") || lower.contains("bot") -> Triple(
        "Built **$appName** Interactive Chat Assistant app with instant reply threads and message composer.",
        buildChatAppHtml(appName),
        buildFallbackKotlinMainActivity(appName, pkg, instruction),
      )
      lower.contains("quiz") || lower.contains("tic") || lower.contains("game") -> Triple(
        "Built playable **$appName** game with live scoreboard, interactive controls, and instant restart.",
        buildQuizAndGameHtml(appName, lower.contains("quiz")),
        buildGameKotlin(appName, pkg),
      )
      else -> null
    }

    if (classicTriple == null) {
      val coreFiles = if (targetType == BuilderTargetType.ANDROID_APK) {
        customFallback.kotlinFiles
      } else {
        listOf(BuilderProjectFile("index.html", customFallback.previewHtml)) + customFallback.extraWebFiles
      }
      return TemplateOutput(
        appName = appName,
        packageName = pkg,
        summary = customFallback.summary,
        previewHtml = customFallback.previewHtml,
        files = ensureProjectFiles(appName, pkg, targetType, coreFiles, customFallback.previewHtml),
      )
    }

    val (summary, previewHtml, mainKt) = classicTriple
    val coreFiles = if (targetType == BuilderTargetType.ANDROID_APK) {
      val pkgPath = pkg.replace('.', '/')
      listOf(BuilderProjectFile("app/src/main/java/$pkgPath/MainActivity.kt", mainKt))
    } else {
      listOf(BuilderProjectFile("index.html", previewHtml))
    }

    return TemplateOutput(
      appName = appName,
      packageName = pkg,
      summary = summary,
      previewHtml = previewHtml,
      files = ensureProjectFiles(appName, pkg, targetType, coreFiles, previewHtml),
    )
  }

  data class TemplateOutput(
    val appName: String,
    val packageName: String,
    val summary: String,
    val previewHtml: String,
    val files: List<BuilderProjectFile>,
  )

  private fun buildSettingsGradle(appName: String): String = """
    pluginManagement {
        repositories {
            google()
            mavenCentral()
            gradlePluginPortal()
        }
    }
    dependencyResolutionManagement {
        repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
        repositories {
            google()
            mavenCentral()
        }
    }
    rootProject.name = "${appName.replace("\"", "")}"
    include(":app")
  """.trimIndent()

  private fun buildRootGradle(): String = """
    plugins {
        id("com.android.application") version "8.7.2" apply false
        id("org.jetbrains.kotlin.android") version "2.0.21" apply false
        id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
    }
  """.trimIndent()

  private fun buildGradleProperties(): String = """
    org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
    android.useAndroidX=true
    kotlin.code.style=official
    android.nonTransitiveRClass=true
  """.trimIndent()

  private fun buildAppGradle(packageName: String): String = """
    plugins {
        id("com.android.application")
        id("org.jetbrains.kotlin.android")
        id("org.jetbrains.kotlin.plugin.compose")
    }

    android {
        namespace = "$packageName"
        compileSdk = 35

        defaultConfig {
            applicationId = "$packageName"
            minSdk = 24
            targetSdk = 35
            versionCode = 1
            versionName = "1.0"
        }

        buildTypes {
            release {
                isMinifyEnabled = false
            }
        }
        compileOptions {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
        kotlinOptions {
            jvmTarget = "17"
        }
        buildFeatures {
            compose = true
        }
    }

    dependencies {
        val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
        implementation(composeBom)
        implementation("androidx.core:core-ktx:1.15.0")
        implementation("androidx.activity:activity-compose:1.9.3")
        implementation("androidx.compose.ui:ui")
        implementation("androidx.compose.ui:ui-tooling-preview")
        implementation("androidx.compose.material3:material3")
    }
  """.trimIndent()

  private fun buildManifestXml(packageName: String): String = """
    <?xml version="1.0" encoding="utf-8"?>
    <manifest xmlns:android="http://schemas.android.com/apk/res/android">
        <application
            android:allowBackup="true"
            android:label="@string/app_name"
            android:supportsRtl="true"
            android:theme="@style/Theme.App">
            <activity
                android:name="$packageName.MainActivity"
                android:exported="true">
                <intent-filter>
                    <action android:name="android.intent.action.MAIN" />
                    <category android:name="android.intent.category.LAUNCHER" />
                </intent-filter>
            </activity>
        </application>
    </manifest>
  """.trimIndent()

  private fun buildStringsXml(appName: String): String = """
    <resources>
        <string name="app_name">${appName.replace("&", "&amp;").replace("<", "&lt;")}</string>
    </resources>
  """.trimIndent()

  private fun buildThemesXml(): String = """
    <resources>
        <style name="Theme.App" parent="android:Theme.Material.NoActionBar" />
    </resources>
  """.trimIndent()

  private fun buildGitHubWorkflowXml(): String = """
    name: Build Android APK
    on:
      workflow_dispatch:
      push:
        branches: [ main, master ]
    jobs:
      build:
        runs-on: ubuntu-latest
        steps:
          - uses: actions/checkout@v4
          - uses: actions/setup-java@v4
            with:
              distribution: 'temurin'
              java-version: '17'
          - uses: gradle/actions/setup-gradle@v4
            with:
              gradle-version: '8.9'
          - name: Build Debug APK
            run: gradle assembleDebug --no-daemon --stacktrace
          - uses: actions/upload-artifact@v4
            with:
              name: app-debug-apk
              path: app/build/outputs/apk/debug/*.apk
  """.trimIndent()

  private fun baseMobileCss(): String = """
    * { box-sizing: border-box; font-family: system-ui, -apple-system, sans-serif; }
    body { margin:0; background:#090d16; color:#f8fafc; min-height:100vh; padding:16px; }
    .hdr { display:flex; align-items:center; justify-content:space-between; margin-bottom:14px; }
    .hdr h1 { font-size:18px; margin:0; color:#38bdf8; }
    .badge { font-size:11px; padding:4px 10px; border-radius:999px; background:#1e293b; color:#2dd4bf; font-weight:600; }
    .card { background:#111827; border:1px solid #1f2937; border-radius:16px; padding:14px; margin-bottom:12px; }
    input, select { width:100%; background:#0b1220; color:#f8fafc; border:1px solid #334155; border-radius:12px; padding:10px 12px; font-size:14px; margin-bottom:8px; }
    button { border:none; border-radius:12px; padding:10px 14px; font-weight:700; font-size:14px; cursor:pointer; background:#38bdf8; color:#090d16; }
    button:active { transform:scale(0.97); }
    .btn-sec { background:#1e293b; color:#e2e8f0; }
    .row { display:flex; gap:8px; align-items:center; }
  """.trimIndent()

  private fun buildCalculatorHtml(appName: String): String = """
    <!DOCTYPE html>
    <html lang="en">
    <head>
      <meta charset="utf-8" />
      <meta name="viewport" content="width=device-width,initial-scale=1" />
      <title>$appName</title>
      <style>
        ${baseMobileCss()}
        .display { background:#020617; border:1px solid #1e293b; border-radius:18px; padding:18px; text-align:right; margin-bottom:14px; }
        .expr { color:#94a3b8; font-size:14px; min-height:20px; }
        .res { font-size:34px; font-weight:800; color:#f8fafc; margin-top:4px; word-break:break-all; }
        .grid { display:grid; grid-template-columns:repeat(4,1fr); gap:10px; }
        .key { padding:16px 0; font-size:18px; border-radius:16px; background:#1e293b; color:#f8fafc; }
        .op { background:#312e81; color:#a5b4fc; }
        .eq { background:#38bdf8; color:#090d16; grid-column:span 2; }
      </style>
    </head>
    <body>
      <div class="hdr"><h1>$appName</h1><span class="badge">LIVE APP</span></div>
      <div class="display">
        <div class="expr" id="expr">0</div>
        <div class="res" id="res">0</div>
      </div>
      <div class="grid">
        <button class="key op" onclick="clr()">AC</button>
        <button class="key op" onclick="del()">DEL</button>
        <button class="key op" onclick="add('%')">%</button>
        <button class="key op" onclick="add('/')">/</button>
        <button class="key" onclick="add('7')">7</button>
        <button class="key" onclick="add('8')">8</button>
        <button class="key" onclick="add('9')">9</button>
        <button class="key op" onclick="add('*')">*</button>
        <button class="key" onclick="add('4')">4</button>
        <button class="key" onclick="add('5')">5</button>
        <button class="key" onclick="add('6')">6</button>
        <button class="key op" onclick="add('-')">-</button>
        <button class="key" onclick="add('1')">1</button>
        <button class="key" onclick="add('2')">2</button>
        <button class="key" onclick="add('3')">3</button>
        <button class="key op" onclick="add('+')">+</button>
        <button class="key" onclick="add('0')">0</button>
        <button class="key" onclick="add('.')">.</button>
        <button class="key eq" onclick="calc()">=</button>
      </div>
      <script>
        var cur = '';
        function sync(){ document.getElementById('expr').textContent = cur || '0'; }
        function add(v){ cur += v; sync(); }
        function clr(){ cur=''; document.getElementById('res').textContent='0'; sync(); }
        function del(){ cur = cur.slice(0,-1); sync(); }
        function calc(){
          try {
            var safe = cur.replace(/[^0-9+\-*/.%()]/g,'');
            var out = Function('"use strict";return (' + (safe || '0') + ')')();
            document.getElementById('res').textContent = String(out);
            cur = String(out); sync();
          } catch(e){ document.getElementById('res').textContent = 'Error'; }
        }
      </script>
    </body>
    </html>
  """.trimIndent()

  private fun buildExpenseTrackerHtml(appName: String): String = """
    <!DOCTYPE html>
    <html lang="en">
    <head>
      <meta charset="utf-8" />
      <meta name="viewport" content="width=device-width,initial-scale=1" />
      <title>$appName</title>
      <style>
        ${baseMobileCss()}
        .total { font-size:28px; font-weight:800; color:#2dd4bf; }
        .item { display:flex; justify-content:space-between; align-items:center; padding:10px 0; border-bottom:1px solid #1e293b; }
      </style>
    </head>
    <body>
      <div class="hdr"><h1>$appName</h1><span class="badge">BUDGET</span></div>
      <div class="card">
        <div style="font-size:12px;color:#94a3b8;">Total Logged Spend</div>
        <div class="total" id="totalAmt">Rs 450</div>
      </div>
      <div class="card">
        <input id="titleIn" placeholder="Expense item (e.g. Coffee, Uber)" />
        <div class="row">
          <input id="amtIn" type="number" placeholder="Amount" style="margin-bottom:0;" />
          <button onclick="addItem()">Add</button>
        </div>
      </div>
      <div class="card" id="listBox"></div>
      <script>
        var items = [{id:1, name:'Lunch', amt:250}, {id:2, name:'Metro Card', amt:200}];
        function render(){
          var sum = items.reduce(function(a,b){ return a + b.amt; }, 0);
          document.getElementById('totalAmt').textContent = 'Rs ' + sum;
          document.getElementById('listBox').innerHTML = items.map(function(it){
            return '<div class="item"><div><b>'+it.name+'</b></div><div class="row"><span>Rs '+it.amt+'</span><button class="btn-sec" onclick="rem('+it.id+')">X</button></div></div>';
          }).join('') || '<div style="color:#94a3b8;">No expenses yet.</div>';
        }
        function addItem(){
          var t = document.getElementById('titleIn').value.trim();
          var a = parseFloat(document.getElementById('amtIn').value || '0');
          if(!t || a <= 0) return;
          items.unshift({id:Date.now(), name:t, amt:a});
          document.getElementById('titleIn').value='';
          document.getElementById('amtIn').value='';
          render();
        }
        function rem(id){ items = items.filter(function(x){ return x.id !== id; }); render(); }
        render();
      </script>
    </body>
    </html>
  """.trimIndent()

  private fun buildTodoHtml(appName: String): String = """
    <!DOCTYPE html>
    <html lang="en">
    <head>
      <meta charset="utf-8" />
      <meta name="viewport" content="width=device-width,initial-scale=1" />
      <title>$appName</title>
      <style>
        ${baseMobileCss()}
        .barWrap { height:8px; background:#1e293b; border-radius:999px; overflow:hidden; margin-top:8px; }
        .barFill { height:100%; background:#2dd4bf; transition:width .25s; }
        .todo { display:flex; justify-content:space-between; align-items:center; padding:10px; background:#0b1220; border-radius:12px; margin-bottom:8px; }
        .done { text-decoration:line-through; color:#64748b; }
      </style>
    </head>
    <body>
      <div class="hdr"><h1>$appName</h1><span class="badge" id="pct">50%</span></div>
      <div class="card">
        <div id="stats" style="font-size:13px;color:#94a3b8;">1 of 2 completed</div>
        <div class="barWrap"><div class="barFill" id="fill" style="width:50%"></div></div>
      </div>
      <div class="card row">
        <input id="taskIn" placeholder="Add new task..." style="margin-bottom:0;" />
        <button onclick="addTask()">+</button>
      </div>
      <div id="tasks"></div>
      <script>
        var list = [{id:1, text:'Review project plan', done:true}, {id:2, text:'Build & test APK', done:false}];
        function render(){
          var doneCnt = list.filter(function(x){return x.done;}).length;
          var pct = list.length ? Math.round(doneCnt * 100 / list.length) : 0;
          document.getElementById('pct').textContent = pct + '%';
          document.getElementById('stats').textContent = doneCnt + ' of ' + list.length + ' completed';
          document.getElementById('fill').style.width = pct + '%';
          document.getElementById('tasks').innerHTML = list.map(function(t){
            return '<div class="todo"><span onclick="tog('+t.id+')" class="'+(t.done?'done':'')+'" style="flex:1;cursor:pointer;">'+(t.done?'[x] ':'[ ] ')+t.text+'</span><button class="btn-sec" onclick="delT('+t.id+')">Del</button></div>';
          }).join('');
        }
        function addTask(){
          var v = document.getElementById('taskIn').value.trim();
          if(!v) return;
          list.unshift({id:Date.now(), text:v, done:false});
          document.getElementById('taskIn').value='';
          render();
        }
        function tog(id){ list = list.map(function(t){ return t.id===id?{id:t.id,text:t.text,done:!t.done}:t; }); render(); }
        function delT(id){ list = list.filter(function(t){ return t.id!==id; }); render(); }
        render();
      </script>
    </body>
    </html>
  """.trimIndent()

  private fun buildQuizAndGameHtml(appName: String, quizMode: Boolean): String = if (quizMode) """
    <!DOCTYPE html>
    <html lang="en">
    <head>
      <meta charset="utf-8" /><meta name="viewport" content="width=device-width,initial-scale=1" />
      <title>$appName</title>
      <style>${baseMobileCss()} .opt{width:100%;text-align:left;margin-bottom:8px;}</style>
    </head>
    <body>
      <div class="hdr"><h1>$appName</h1><span class="badge" id="scoreBadge">Score: 0</span></div>
      <div class="card">
        <div id="qText" style="font-size:16px;font-weight:700;margin-bottom:12px;"></div>
        <div id="opts"></div>
      </div>
      <button onclick="resetQuiz()" style="width:100%;">Restart Quiz</button>
      <script>
        var qs = [
          {q:'Which language powers modern Android Jetpack Compose?', a:['Kotlin','Ruby','PHP'], ok:0},
          {q:'What file stores Android package permissions?', a:['styles.xml','AndroidManifest.xml','Main.kt'], ok:1},
          {q:'Standard Material 3 touch target minimum size?', a:['24dp','48dp','12dp'], ok:1}
        ];
        var idx=0, score=0;
        function render(){
          if(idx>=qs.length){
            document.getElementById('qText').textContent='Finished! Final Score: '+score+'/'+qs.length;
            document.getElementById('opts').innerHTML=''; return;
          }
          var cur=qs[idx];
          document.getElementById('qText').textContent=(idx+1)+'. '+cur.q;
          document.getElementById('opts').innerHTML=cur.a.map(function(o,i){
            return '<button class="btn-sec opt" onclick="pick('+i+')">'+o+'</button>';
          }).join('');
        }
        function pick(i){ if(i===qs[idx].ok) score++; idx++; document.getElementById('scoreBadge').textContent='Score: '+score; render(); }
        function resetQuiz(){ idx=0; score=0; document.getElementById('scoreBadge').textContent='Score: 0'; render(); }
        render();
      </script>
    </body>
    </html>
  """.trimIndent() else """
    <!DOCTYPE html>
    <html lang="en">
    <head>
      <meta charset="utf-8" /><meta name="viewport" content="width=device-width,initial-scale=1" />
      <title>$appName</title>
      <style>
        ${baseMobileCss()}
        .board { display:grid; grid-template-columns:repeat(3,1fr); gap:10px; margin:14px 0; }
        .cell { height:86px; font-size:32px; background:#1e293b; color:#38bdf8; border-radius:16px; }
      </style>
    </head>
    <body>
      <div class="hdr"><h1>$appName</h1><span class="badge" id="turnBadge">Turn: X</span></div>
      <div class="card"><div id="statusMsg">Tap any square to play!</div></div>
      <div class="board" id="board"></div>
      <button onclick="rst()" style="width:100%;">New Match</button>
      <script>
        var b = ['','','','','','','','',''], turn='X', over=false;
        var wins=[[0,1,2],[3,4,5],[6,7,8],[0,3,6],[1,4,7],[2,5,8],[0,4,8],[2,4,6]];
        function render(){
          document.getElementById('turnBadge').textContent = over ? 'Finished' : 'Turn: ' + turn;
          document.getElementById('board').innerHTML = b.map(function(v,i){
            return '<button class="cell" onclick="mv('+i+')">'+v+'</button>';
          }).join('');
        }
        function mv(i){
          if(over || b[i]) return;
          b[i]=turn;
          for(var k=0;k<wins.length;k++){
            var w=wins[k];
            if(b[w[0]] && b[w[0]]===b[w[1]] && b[w[1]]===b[w[2]]){
              over=true; document.getElementById('statusMsg').textContent='Winner: ' + turn + '!'; render(); return;
            }
          }
          if(b.every(Boolean)){ over=true; document.getElementById('statusMsg').textContent='Draw Match!'; render(); return; }
          turn = turn==='X' ? 'O' : 'X';
          document.getElementById('statusMsg').textContent = 'Player ' + turn + ' move';
          render();
        }
        function rst(){ b=['','','','','','','','','']; turn='X'; over=false; document.getElementById('statusMsg').textContent='Tap any square to play!'; render(); }
        render();
      </script>
    </body>
    </html>
  """.trimIndent()

  private fun buildGenericPreviewHtml(appName: String, instruction: String): String {
    val safeDesc = instruction.replace("<", "&lt;").replace(">", "&gt;").take(160)
    return """
      <!DOCTYPE html>
      <html lang="en">
      <head>
        <meta charset="utf-8" /><meta name="viewport" content="width=device-width,initial-scale=1" />
        <title>$appName</title>
        <style>${baseMobileCss()} .pill{padding:6px 10px;border-radius:10px;background:#1e293b;color:#38bdf8;font-size:12px;}</style>
      </head>
      <body>
        <div class="hdr"><h1>$appName</h1><span class="badge">INTERACTIVE</span></div>
        <div class="card">
          <div style="font-size:12px;color:#94a3b8;margin-bottom:6px;">App Specification</div>
          <div style="font-size:14px;line-height:1.45;">$safeDesc</div>
        </div>
        <div class="card">
          <div class="row" style="margin-bottom:8px;">
            <input id="itemInput" placeholder="Enter item or entry..." style="margin-bottom:0;" />
            <button onclick="addEntry()">Save</button>
          </div>
          <div id="entries"></div>
        </div>
        <div class="row">
          <button style="flex:1;" onclick="incCounter()">Quick Action (<span id="cnt">1</span>)</button>
          <button class="btn-sec" onclick="clearEntries()">Reset</button>
        </div>
        <script>
          var entries = ['Workspace initialized', 'Ready for live interaction'];
          var cnt = 1;
          function render(){
            document.getElementById('entries').innerHTML = entries.map(function(e, i){
              return '<div style="display:flex;justify-content:space-between;padding:8px 0;border-bottom:1px solid #1e293b;"><span>'+e+'</span><span class="pill">#'+(i+1)+'</span></div>';
            }).join('');
          }
          function addEntry(){
            var v = document.getElementById('itemInput').value.trim();
            if(!v) return;
            entries.unshift(v);
            document.getElementById('itemInput').value='';
            render();
          }
          function incCounter(){ cnt++; document.getElementById('cnt').textContent = cnt; }
          function clearEntries(){ entries = []; cnt = 0; document.getElementById('cnt').textContent = '0'; render(); }
          render();
        </script>
      </body>
      </html>
    """.trimIndent()
  }

  private fun buildCalculatorKotlin(appName: String, pkg: String): String = """
    package $pkg

    import android.os.Bundle
    import androidx.activity.ComponentActivity
    import androidx.activity.compose.setContent
    import androidx.compose.foundation.layout.*
    import androidx.compose.material3.*
    import androidx.compose.runtime.*
    import androidx.compose.ui.Modifier
    import androidx.compose.ui.unit.dp

    class MainActivity : ComponentActivity() {
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            setContent {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    CalculatorScreen("$appName")
                }
            }
        }
    }

    @Composable
    fun CalculatorScreen(title: String) {
        var display by remember { mutableStateOf("0") }
        var first by remember { mutableStateOf<Double?>(null) }
        var op by remember { mutableStateOf<String?>(null) }
        Scaffold { pad ->
            Column(Modifier.fillMaxSize().padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Card(Modifier.fillMaxWidth()) {
                    Text(display, style = MaterialTheme.typography.displaySmall, modifier = Modifier.padding(20.dp))
                }
                val rows = listOf(listOf("7","8","9","/"), listOf("4","5","6","*"), listOf("1","2","3","-"), listOf("C","0","=","+"))
                rows.forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { key ->
                            Button(onClick = {
                                when (key) {
                                    "C" -> { display = "0"; first = null; op = null }
                                    "+", "-", "*", "/" -> { first = display.toDoubleOrNull() ?: 0.0; op = key; display = "0" }
                                    "=" -> {
                                        val a = first ?: return@Button
                                        val b = display.toDoubleOrNull() ?: 0.0
                                        val r = when (op) { "+" -> a + b; "-" -> a - b; "*" -> a * b; "/" -> if (b != 0.0) a / b else 0.0; else -> b }
                                        display = if (r % 1.0 == 0.0) r.toLong().toString() else r.toString()
                                        first = null; op = null
                                    }
                                    else -> display = if (display == "0") key else display + key
                                }
                            }, modifier = Modifier.weight(1f).height(56.dp)) { Text(key) }
                        }
                    }
                }
            }
        }
    }
  """.trimIndent()

  private fun buildExpenseTrackerKotlin(appName: String, pkg: String): String = """
    package $pkg

    import android.os.Bundle
    import androidx.activity.ComponentActivity
    import androidx.activity.compose.setContent
    import androidx.compose.foundation.layout.*
    import androidx.compose.foundation.lazy.LazyColumn
    import androidx.compose.foundation.lazy.items
    import androidx.compose.material3.*
    import androidx.compose.runtime.*
    import androidx.compose.ui.Modifier
    import androidx.compose.ui.unit.dp

    class MainActivity : ComponentActivity() {
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            setContent {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    ExpenseScreen("$appName")
                }
            }
        }
    }

    @Composable
    fun ExpenseScreen(title: String) {
        var label by remember { mutableStateOf("") }
        var amt by remember { mutableStateOf("") }
        val entries = remember { mutableStateListOf("Lunch" to 250.0, "Metro" to 200.0) }
        Scaffold { pad ->
            Column(Modifier.fillMaxSize().padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Card(Modifier.fillMaxWidth()) {
                    Text("Total: Rs ${'$'}{entries.sumOf { it.second }.toInt()}", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(16.dp))
                }
                OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Expense") }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = amt, onValueChange = { amt = it }, label = { Text("Amount") }, modifier = Modifier.weight(1f))
                    Button(onClick = {
                        val v = amt.toDoubleOrNull() ?: return@Button
                        if (label.isNotBlank()) { entries.add(0, label.trim() to v); label = ""; amt = "" }
                    }) { Text("Add") }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(entries) { e ->
                        Card(Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(e.first); Text("Rs ${'$'}{e.second.toInt()}")
                            }
                        }
                    }
                }
            }
        }
    }
  """.trimIndent()

  private fun buildTodoKotlin(appName: String, pkg: String): String = """
    package $pkg

    import android.os.Bundle
    import androidx.activity.ComponentActivity
    import androidx.activity.compose.setContent
    import androidx.compose.foundation.layout.*
    import androidx.compose.foundation.lazy.LazyColumn
    import androidx.compose.foundation.lazy.itemsIndexed
    import androidx.compose.material3.*
    import androidx.compose.runtime.*
    import androidx.compose.ui.Modifier
    import androidx.compose.ui.unit.dp

    class MainActivity : ComponentActivity() {
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            setContent { MaterialTheme(colorScheme = darkColorScheme()) { TodoScreen("$appName") } }
        }
    }

    @Composable
    fun TodoScreen(title: String) {
        var input by remember { mutableStateOf("") }
        val itemsList = remember { mutableStateListOf("Plan milestones" to true, "Ship release APK" to false) }
        Scaffold { pad ->
            Column(Modifier.fillMaxSize().padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = input, onValueChange = { input = it }, label = { Text("New task") }, modifier = Modifier.weight(1f))
                    Button(onClick = { if (input.isNotBlank()) { itemsList.add(0, input.trim() to false); input = "" } }) { Text("Add") }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(itemsList) { idx, item ->
                        Card(Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(item.first, modifier = Modifier.weight(1f))
                                Checkbox(checked = item.second, onCheckedChange = { itemsList[idx] = item.first to it })
                            }
                        }
                    }
                }
            }
        }
    }
  """.trimIndent()

  private fun buildGameKotlin(appName: String, pkg: String): String = """
    package $pkg

    import android.os.Bundle
    import androidx.activity.ComponentActivity
    import androidx.activity.compose.setContent
    import androidx.compose.foundation.layout.*
    import androidx.compose.material3.*
    import androidx.compose.runtime.*
    import androidx.compose.ui.Modifier
    import androidx.compose.ui.unit.dp

    class MainActivity : ComponentActivity() {
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            setContent { MaterialTheme(colorScheme = darkColorScheme()) { GameScreen("$appName") } }
        }
    }

    @Composable
    fun GameScreen(title: String) {
        val board = remember { mutableStateListOf("", "", "", "", "", "", "", "", "") }
        var turn by remember { mutableStateOf("X") }
        Scaffold { pad ->
            Column(Modifier.fillMaxSize().padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${'$'}title • Turn: ${'$'}turn", style = MaterialTheme.typography.titleLarge)
                for (r in 0..2) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (c in 0..2) {
                            val idx = r * 3 + c
                            FilledTonalButton(onClick = {
                                if (board[idx].isEmpty()) { board[idx] = turn; turn = if (turn == "X") "O" else "X" }
                            }, modifier = Modifier.weight(1f).height(76.dp)) { Text(board[idx]) }
                        }
                    }
                }
                Button(onClick = { for (i in 0..8) board[i] = ""; turn = "X" }, modifier = Modifier.fillMaxWidth()) { Text("Reset") }
            }
        }
    }
  """.trimIndent()

  private fun buildFallbackKotlinMainActivity(appName: String, pkg: String, desc: String = "Interactive LEGEND Built App"): String = """
    package $pkg

    import android.os.Bundle
    import androidx.activity.ComponentActivity
    import androidx.activity.compose.setContent
    import androidx.compose.foundation.layout.*
    import androidx.compose.foundation.lazy.LazyColumn
    import androidx.compose.foundation.lazy.items
    import androidx.compose.material3.*
    import androidx.compose.runtime.*
    import androidx.compose.ui.Modifier
    import androidx.compose.ui.unit.dp

    class MainActivity : ComponentActivity() {
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            setContent { MaterialTheme(colorScheme = darkColorScheme()) { CustomAppScreen("$appName", "${desc.replace("\"", "").take(100)}") } }
        }
    }

    @Composable
    fun CustomAppScreen(title: String, subtitle: String) {
        var entry by remember { mutableStateOf("") }
        val items = remember { mutableStateListOf("Ready inside ${'$'}title") }
        Scaffold { pad ->
            Column(Modifier.fillMaxSize().padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(subtitle, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = entry, onValueChange = { entry = it }, label = { Text("Add entry") }, modifier = Modifier.weight(1f))
                    Button(onClick = { if (entry.isNotBlank()) { items.add(0, entry.trim()); entry = "" } }) { Text("Save") }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(items) { item -> Card(Modifier.fillMaxWidth()) { Text(item, modifier = Modifier.padding(12.dp)) } }
                }
            }
        }
    }
  """.trimIndent()

  private fun buildNotesHtml(appName: String): String = """
    <!DOCTYPE html><html><head><meta charset="utf-8"/><meta name="viewport" content="width=device-width,initial-scale=1"/>
    <title>$appName</title>
    <style>
      body{margin:0;font-family:system-ui;background:#09090B;color:#F8FAFC;padding:16px}
      .hdr{display:flex;justify-content:space-between;align-items:center;margin-bottom:12px}
      h2{margin:0;color:#EF4444}
      input,textarea,button{width:100%;box-sizing:border-box;border-radius:12px;border:1px solid #27272A;background:#141418;color:#fff;padding:10px;margin-bottom:8px;font-family:inherit}
      button{background:#EF4444;border:none;font-weight:700;cursor:pointer}
      .note{background:#141418;border-left:4px solid #EF4444;border-radius:12px;padding:12px;margin-bottom:8px;display:flex;justify-content:space-between;gap:8px}
      .del{width:auto;padding:4px 10px;background:#27272A;font-size:12px;margin:0}
    </style></head><body>
    <div class="hdr"><h2>$appName</h2><span id="cnt">2 notes</span></div>
    <input id="q" placeholder="Search notes..." oninput="draw()"/>
    <input id="t" placeholder="Note title..."/>
    <textarea id="b" rows="2" placeholder="Write note content..."></textarea>
    <button onclick="addNote()">+ Save Note</button>
    <div id="list"></div>
    <script>
      const notes=[{id:1,title:'Project Roadmap',body:'Finish offline engine & APK tests.'},{id:2,title:'Ideas',body:'Voice shortcuts and dark red glass theme.'}];
      function addNote(){const t=document.getElementById('t').value.trim(),b=document.getElementById('b').value.trim();if(!t&&!b)return;notes.unshift({id:Date.now(),title:t||'Untitled',body:b||t});document.getElementById('t').value='';document.getElementById('b').value='';draw();}
      function delNote(id){const i=notes.findIndex(n=>n.id===id);if(i>=0)notes.splice(i,1);draw();}
      function draw(){const q=document.getElementById('q').value.toLowerCase();const f=notes.filter(n=>n.title.toLowerCase().includes(q)||n.body.toLowerCase().includes(q));document.getElementById('cnt').textContent=f.length+' notes';document.getElementById('list').innerHTML=f.map(n=>'<div class="note"><div><b>'+n.title+'</b><div style="font-size:13px;color:#A1A1AA;margin-top:4px">'+n.body+'</div></div><button class="del" onclick="delNote('+n.id+')">Del</button></div>').join('');}
      draw();
    </script></body></html>
  """.trimIndent()

  private fun buildNotesKotlin(appName: String, pkg: String): String = """
    package $pkg
    import android.os.Bundle
    import androidx.activity.ComponentActivity
    import androidx.activity.compose.setContent
    import androidx.compose.foundation.layout.*
    import androidx.compose.foundation.lazy.LazyColumn
    import androidx.compose.foundation.lazy.items
    import androidx.compose.material3.*
    import androidx.compose.runtime.*
    import androidx.compose.ui.Modifier
    import androidx.compose.ui.unit.dp
    class MainActivity : ComponentActivity() {
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            setContent { MaterialTheme(colorScheme = darkColorScheme()) { NotesScreen("$appName") } }
        }
    }
    @Composable
    fun NotesScreen(title: String) {
        var noteText by remember { mutableStateOf("") }
        val notes = remember { mutableStateListOf("Welcome to ${'$'}title", "Tap Save to add offline notes") }
        Scaffold { pad ->
            Column(Modifier.fillMaxSize().padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = noteText, onValueChange = { noteText = it }, label = { Text("Note") }, modifier = Modifier.weight(1f))
                    Button(onClick = { if (noteText.isNotBlank()) { notes.add(0, noteText.trim()); noteText = "" } }) { Text("Save") }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(notes) { n -> Card(Modifier.fillMaxWidth()) { Text(n, Modifier.padding(12.dp)) } }
                }
            }
        }
    }
  """.trimIndent()

  private fun buildTimerHtml(appName: String): String = """
    <!DOCTYPE html><html><head><meta charset="utf-8"/><meta name="viewport" content="width=device-width,initial-scale=1"/>
    <title>$appName</title>
    <style>
      body{margin:0;font-family:system-ui;background:#09090B;color:#fff;display:flex;flex-direction:column;align-items:center;justify-content:center;min-height:100vh;padding:16px}
      .ring{width:190px;height:190px;border-radius:50%;border:6px solid #EF4444;display:grid;place-items:center;font-size:40px;font-weight:800;margin:18px 0;background:#141418}
      .row{display:flex;gap:10px}
      button{padding:12px 18px;border-radius:14px;border:none;font-weight:700;cursor:pointer;background:#EF4444;color:#fff}
      .sec{background:#27272A}
    </style></head><body>
    <h2 style="margin:0">$appName</h2>
    <div id="mode" style="color:#A1A1AA;margin-top:4px">Focus Session</div>
    <div class="ring" id="clk">25:00</div>
    <div class="row">
      <button onclick="toggle()" id="btn">Start</button>
      <button class="sec" onclick="reset(25)">25m</button>
      <button class="sec" onclick="reset(5)">5m Break</button>
    </div>
    <script>
      let sec=1500,tid=null;
      function render(){const m=String(Math.floor(sec/60)).padStart(2,'0'),s=String(sec%60).padStart(2,'0');document.getElementById('clk').textContent=m+':'+s;}
      function toggle(){if(tid){clearInterval(tid);tid=null;document.getElementById('btn').textContent='Start';}else{document.getElementById('btn').textContent='Pause';tid=setInterval(()=>{if(sec>0){sec--;render();}else{clearInterval(tid);tid=null;}},1000);}}
      function reset(m){if(tid){clearInterval(tid);tid=null;}sec=m*60;document.getElementById('btn').textContent='Start';document.getElementById('mode').textContent=m===5?'Short Break':'Focus Session';render();}
    </script></body></html>
  """.trimIndent()

  private fun buildTimerKotlin(appName: String, pkg: String): String = """
    package $pkg
    import android.os.Bundle
    import androidx.activity.ComponentActivity
    import androidx.activity.compose.setContent
    import androidx.compose.foundation.layout.*
    import androidx.compose.material3.*
    import androidx.compose.runtime.*
    import androidx.compose.ui.Alignment
    import androidx.compose.ui.Modifier
    import androidx.compose.ui.unit.dp
    import kotlinx.coroutines.delay
    class MainActivity : ComponentActivity() {
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            setContent { MaterialTheme(colorScheme = darkColorScheme()) { TimerScreen("$appName") } }
        }
    }
    @Composable
    fun TimerScreen(title: String) {
        var seconds by remember { mutableIntStateOf(1500) }
        var running by remember { mutableStateOf(false) }
        LaunchedEffect(running) { while (running && seconds > 0) { delay(1000L); seconds-- } }
        Scaffold { pad ->
            Column(Modifier.fillMaxSize().padding(pad), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text("${'$'}{seconds / 60}:${'$'}{(seconds % 60).toString().padStart(2, '0')}", style = MaterialTheme.typography.displayMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { running = !running }) { Text(if (running) "Pause" else "Start") }
                    OutlinedButton(onClick = { running = false; seconds = 1500 }) { Text("Reset") }
                }
            }
        }
    }
  """.trimIndent()

  private fun buildStoreHtml(appName: String): String = """
    <!DOCTYPE html><html><head><meta charset="utf-8"/><meta name="viewport" content="width=device-width,initial-scale=1"/>
    <title>$appName</title>
    <style>
      body{margin:0;font-family:system-ui;background:#09090B;color:#fff;padding:16px}
      .item{background:#141418;border:1px solid #27272A;border-radius:14px;padding:12px;margin-bottom:8px;display:flex;justify-content:space-between;align-items:center}
      button{background:#EF4444;color:#fff;border:none;border-radius:10px;padding:8px 12px;font-weight:700;cursor:pointer}
      .bar{position:sticky;bottom:8px;background:#18181B;border:1px solid #EF4444;border-radius:16px;padding:12px 16px;display:flex;justify-content:space-between;align-items:center;margin-top:12px}
    </style></head><body>
    <h2 style="margin-top:0">$appName</h2>
    <div id="prod"></div>
    <div class="bar"><b id="tot">Cart: 0 items • ₹0</b><button onclick="checkout()">Checkout</button></div>
    <script>
      const catalog=[{id:1,n:'Wireless Studio Buds',p:1499,q:0},{id:2,n:'Mechanical Keyboard',p:2999,q:0},{id:3,n:'Fast USB-C GaN 65W',p:1299,q:0}];
      function add(id,d){const x=catalog.find(i=>i.id===id);if(x)x.q=Math.max(0,x.q+d);draw();}
      function checkout(){const s=catalog.reduce((a,b)=>a+b.p*b.q,0);if(!s)return;catalog.forEach(i=>i.q=0);draw();document.getElementById('tot').textContent='Order Placed (₹'+s+')!';}
      function draw(){document.getElementById('prod').innerHTML=catalog.map(i=>'<div class="item"><div><b>'+i.n+'</b><div style="color:#A1A1AA">₹'+i.p+'</div></div><div><button onclick="add('+i.id+',-1)">-</button> <span style="margin:0 8px">'+i.q+'</span> <button onclick="add('+i.id+',1)">+</button></div></div>').join('');const cnt=catalog.reduce((a,b)=>a+b.q,0),sum=catalog.reduce((a,b)=>a+b.p*b.q,0);document.getElementById('tot').textContent='Cart: '+cnt+' items • ₹'+sum;}
      draw();
    </script></body></html>
  """.trimIndent()

  private fun buildMusicHtml(appName: String): String = """
    <!DOCTYPE html><html><head><meta charset="utf-8"/><meta name="viewport" content="width=device-width,initial-scale=1"/>
    <title>$appName</title>
    <style>
      body{margin:0;font-family:system-ui;background:#09090B;color:#fff;padding:18px;text-align:center}
      .art{width:130px;height:130px;margin:14px auto;border-radius:26px;background:radial-gradient(circle,#EF4444,#450A0A);display:grid;place-items:center;font-size:44px}
      input[type=range]{width:100%;accent-color:#EF4444}
      .row{display:flex;justify-content:center;gap:12px;margin:12px 0}
      button{padding:10px 18px;border-radius:14px;border:none;background:#EF4444;color:#fff;font-weight:700;cursor:pointer}
      .sec{background:#27272A}
    </style></head><body>
    <h2 style="margin:0">$appName</h2>
    <div class="art">♪</div>
    <h3 id="trk" style="margin:6px 0">Midnight Skyline</h3>
    <div id="artName" style="color:#A1A1AA;font-size:13px">LEGEND Audio</div>
    <input id="seek" type="range" min="0" max="100" value="28"/>
    <div class="row"><button class="sec" onclick="nav(-1)">Prev</button><button id="pb" onclick="tog()">Play</button><button class="sec" onclick="nav(1)">Next</button></div>
    <script>
      const tracks=[['Midnight Skyline','Lo-Fi Sessions'],['Crimson Pulse','Synthwave Mix'],['Morning Focus','Acoustic Piano']];
      let idx=0,playing=false,tm=null;
      function load(){document.getElementById('trk').textContent=tracks[idx][0];document.getElementById('artName').textContent=tracks[idx][1];document.getElementById('seek').value=10;}
      function nav(d){idx=(idx+d+tracks.length)%tracks.length;load();}
      function tog(){playing=!playing;document.getElementById('pb').textContent=playing?'Pause':'Play';if(tm)clearInterval(tm);if(playing)tm=setInterval(()=>{const s=document.getElementById('seek');s.value=(Number(s.value)+2)%100;},500);}
    </script></body></html>
  """.trimIndent()

  private fun buildChatAppHtml(appName: String): String = """
    <!DOCTYPE html><html><head><meta charset="utf-8"/><meta name="viewport" content="width=device-width,initial-scale=1"/>
    <title>$appName</title>
    <style>
      body{margin:0;font-family:system-ui;background:#09090B;color:#fff;display:flex;flex-direction:column;height:100vh}
      .top{padding:14px 16px;background:#141418;border-bottom:1px solid #27272A;font-weight:700;color:#EF4444}
      #feed{flex:1;overflow:auto;padding:12px;display:flex;flex-direction:column;gap:8px}
      .b{padding:10px 14px;border-radius:16px;max-width:80%;font-size:14px}
      .u{align-self:flex-end;background:#EF4444}
      .a{align-self:flex-start;background:#1C1C22}
      .bar{display:flex;gap:8px;padding:10px;background:#141418;border-top:1px solid #27272A}
      input{flex:1;padding:10px;border-radius:16px;border:1px solid #27272A;background:#09090B;color:#fff}
      button{padding:10px 16px;border-radius:16px;border:none;background:#EF4444;color:#fff;font-weight:700}
    </style></head><body>
    <div class="top">$appName • Offline AI Chat</div>
    <div id="feed"><div class="b a">Hey! Ask me anything inside $appName.</div></div>
    <div class="bar"><input id="in" placeholder="Type message..."/><button onclick="send()">Send</button></div>
    <script>
      function send(){const i=document.getElementById('in'),t=i.value.trim();if(!t)return;const f=document.getElementById('feed');f.innerHTML+='<div class="b u">'+t+'</div>';i.value='';setTimeout(()=>{f.innerHTML+='<div class="b a">Got your message: "'+t+'" — ready to help!</div>';f.scrollTop=f.scrollHeight;},250);}
    </script></body></html>
  """.trimIndent()
}
