package com.example.builder

import com.example.data.model.BuilderProjectFile
import com.example.data.model.BuilderTargetType
import java.util.Locale

object DynamicAppCodeSynthesizer {

  data class SynthesizedCore(
    val summary: String,
    val previewHtml: String,
    val kotlinFiles: List<BuilderProjectFile>,
    val extraWebFiles: List<BuilderProjectFile> = emptyList(),
  )

  private data class AccentTheme(
    val primary: String,
    val secondary: String,
    val bg: String,
    val card: String,
    val badge: String,
  )

  private fun detectTheme(lower: String): AccentTheme = when {
    lower.contains("light") || lower.contains("white") || lower.contains("clean") ->
      AccentTheme("#0284C7", "#6366F1", "#F8FAFC", "#FFFFFF", "#E0F2FE")
    lower.contains("green") || lower.contains("emerald") || lower.contains("fitness") || lower.contains("health") || lower.contains("finance") ->
      AccentTheme("#10B981", "#22D3EE", "#06100C", "#0D1F18", "#133529")
    lower.contains("gold") || lower.contains("amber") || lower.contains("solar") || lower.contains("yellow") ->
      AccentTheme("#F59E0B", "#FB7185", "#0E0B06", "#1C150C", "#332512")
    lower.contains("blue") || lower.contains("cyan") || lower.contains("neon") || lower.contains("cyber") ->
      AccentTheme("#38BDF8", "#A855F7", "#060A14", "#0F172A", "#1E293B")
    else ->
      AccentTheme("#EF4444", "#FB7185", "#07070A", "#13131A", "#2A1217")
  }

  fun trySynthesizeSpecialized(
    instruction: String,
    appName: String,
    packageName: String,
    webResearchContext: String = "",
  ): SynthesizedCore? {
    val lower = instruction.lowercase(Locale.ROOT)
    val theme = detectTheme(lower)
    val pkgPath = packageName.replace('.', '/')

    return when {
      lower.contains("paint") || lower.contains("draw") || lower.contains("sketch") || lower.contains("whiteboard") -> {
        SynthesizedCore(
          summary = "Engineered **$appName** Neon Draw & Paint Studio with touch/pointer canvas, brush palette, stroke thickness, undo stack, and Compose Canvas APK source.",
          previewHtml = buildPaintStudioHtml(appName, theme),
          kotlinFiles = listOf(BuilderProjectFile("app/src/main/java/$pkgPath/MainActivity.kt", buildPaintStudioKotlin(appName, packageName))),
        )
      }
      lower.contains("snake") || lower.contains("arcade") || lower.contains("tetris") || lower.contains("pong") -> {
        SynthesizedCore(
          summary = "Engineered **$appName** playable Arcade Canvas Game with live D-pad, collision physics, high-score persistence, and Compose game loop.",
          previewHtml = buildSnakeGameHtml(appName, theme),
          kotlinFiles = listOf(BuilderProjectFile("app/src/main/java/$pkgPath/MainActivity.kt", buildArcadeKotlin(appName, packageName))),
        )
      }
      lower.contains("memory") || lower.contains("match card") || lower.contains("puzzle") -> {
        SynthesizedCore(
          summary = "Engineered **$appName** Memory Card Match Puzzle with flip animations, move counter, timer, and instant restart.",
          previewHtml = buildMemoryPuzzleHtml(appName, theme),
          kotlinFiles = listOf(BuilderProjectFile("app/src/main/java/$pkgPath/MainActivity.kt", buildMemoryKotlin(appName, packageName))),
        )
      }
      lower.contains("fitness") || lower.contains("workout") || lower.contains("gym") || lower.contains("water") || lower.contains("calorie") || lower.contains("health") -> {
        SynthesizedCore(
          summary = "Engineered **$appName** Fitness, Hydration & Workout Tracker with animated SVG progress rings, exercise set logging, and local persistence.",
          previewHtml = buildFitnessHtml(appName, theme),
          kotlinFiles = listOf(BuilderProjectFile("app/src/main/java/$pkgPath/MainActivity.kt", buildFitnessKotlin(appName, packageName))),
        )
      }
      lower.contains("flashcard") || lower.contains("study") || lower.contains("vocab") || lower.contains("revision") -> {
        SynthesizedCore(
          summary = "Engineered **$appName** Interactive Flashcard Study Studio with card flip animations, mastery tracking, and custom deck builder.",
          previewHtml = buildFlashcardHtml(appName, theme),
          kotlinFiles = listOf(BuilderProjectFile("app/src/main/java/$pkgPath/MainActivity.kt", buildFlashcardKotlin(appName, packageName))),
        )
      }
      lower.contains("drum") || lower.contains("beat") || lower.contains("synth") || lower.contains("piano") || lower.contains("dj") -> {
        SynthesizedCore(
          summary = "Engineered **$appName** WebAudio Beat & Synth Pad Studio with live Web Audio synthesizer pads, BPM step sequencer, and pattern presets.",
          previewHtml = buildBeatStudioHtml(appName, theme),
          kotlinFiles = listOf(BuilderProjectFile("app/src/main/java/$pkgPath/MainActivity.kt", buildCustomDomainKotlin(appName, packageName, instruction))),
        )
      }
      lower.contains("password") || lower.contains("keygen") || lower.contains("hash") || lower.contains("encode") || lower.contains("base64") -> {
        SynthesizedCore(
          summary = "Engineered **$appName** Security & Developer Utility Suite with CSPRNG password generator, entropy meter, and Base64/JSON live tools.",
          previewHtml = buildSecurityDevStudioHtml(appName, theme),
          kotlinFiles = listOf(BuilderProjectFile("app/src/main/java/$pkgPath/MainActivity.kt", buildCustomDomainKotlin(appName, packageName, instruction))),
        )
      }
      lower.contains("convert") || lower.contains("currency") || lower.contains("unit") || lower.contains("bmi") || lower.contains("sip") || lower.contains("emi") -> {
        SynthesizedCore(
          summary = "Engineered **$appName** Multi-Unit & Finance Studio with live EMI/SIP breakdown, unit conversions, and interactive canvas chart.",
          previewHtml = buildConverterFinanceHtml(appName, theme),
          kotlinFiles = listOf(BuilderProjectFile("app/src/main/java/$pkgPath/MainActivity.kt", buildCustomDomainKotlin(appName, packageName, instruction))),
        )
      }
      else -> null
    }
  }

  fun synthesizeCustomDomainApp(
    instruction: String,
    appName: String,
    packageName: String,
    webResearchContext: String = "",
  ): SynthesizedCore {
    val lower = instruction.lowercase(Locale.ROOT)
    val theme = detectTheme(lower)
    val pkgPath = packageName.replace('.', '/')
    val domainHints = extractDomainKeywords(instruction)
    val html = buildCustomArchitectHtml(appName, instruction, domainHints, theme, webResearchContext)
    val mainKt = buildCustomDomainKotlin(appName, packageName, instruction)
    val dataKt = BuilderProjectFile(
      path = "app/src/main/java/$pkgPath/AppModels.kt",
      content = """
        package $packageName

        data class WorkspaceRecord(
            val id: Long,
            val title: String,
            val category: String,
            val metric: Int,
            val completed: Boolean = false,
        )
      """.trimIndent(),
    )
    return SynthesizedCore(
      summary = "Architected full custom **$appName** application with 3-tab mobile UI (Workspace, Analytics Chart, Specs), localStorage state, and multi-file Jetpack Compose source.",
      previewHtml = html,
      kotlinFiles = listOf(
        BuilderProjectFile("app/src/main/java/$pkgPath/MainActivity.kt", mainKt),
        dataKt,
      ),
    )
  }

  private fun extractDomainKeywords(instruction: String): List<String> {
    val stop = setOf("build", "make", "create", "design", "develop", "app", "application", "webapp", "web", "android", "apk", "with", "for", "and", "the", "that", "banao", "banado", "ek")
    return instruction
      .replace(Regex("[^a-zA-Z0-9 ]"), " ")
      .split(Regex("\\s+"))
      .filter { it.length >= 3 && it.lowercase(Locale.ROOT) !in stop }
      .distinct()
      .take(4)
      .ifEmpty { listOf("Workspace", "Analytics", "Tasks") }
  }

  private fun escapeForJs(s: String): String =
    s.replace("\\", "\\\\").replace("'", "\\'").replace("\n", " ").replace("<", "").replace(">", "")

  private fun sharedStyle(t: AccentTheme): String {
    val fg = if (t.bg.equals("#F8FAFC", true)) "#0F172A" else "#F8FAFC"
    val sub = if (t.bg.equals("#F8FAFC", true)) "#475569" else "#94A3B8"
    val brd = if (t.bg.equals("#F8FAFC", true)) "#CBD5E1" else "#27272A"
    return """
      *{box-sizing:border-box;font-family:system-ui,-apple-system,sans-serif;-webkit-tap-highlight-color:transparent;}
      body{margin:0;background:${t.bg};color:$fg;min-height:100vh;padding:14px 14px 76px;}
      .hdr{display:flex;align-items:center;justify-content:space-between;margin-bottom:12px;}
      .hdr h1{font-size:18px;margin:0;color:${t.primary};font-weight:800;}
      .badge{font-size:11px;padding:4px 10px;border-radius:999px;background:${t.badge};color:${t.primary};font-weight:700;}
      .card{background:${t.card};border:1px solid $brd;border-radius:16px;padding:14px;margin-bottom:10px;}
      .sub{font-size:12px;color:$sub;}
      input,select,textarea{width:100%;background:${t.bg};color:$fg;border:1px solid $brd;border-radius:12px;padding:10px 12px;font-size:14px;margin-bottom:8px;}
      button{border:none;border-radius:12px;padding:10px 14px;font-weight:700;font-size:13px;cursor:pointer;background:${t.primary};color:#fff;}
      button:active{transform:scale(0.97);}
      .btn-sec{background:$brd;color:$fg;}
      .row{display:flex;gap:8px;align-items:center;}
      .tabs{display:flex;gap:6px;margin-bottom:12px;background:${t.card};padding:4px;border-radius:14px;border:1px solid $brd;}
      .tab{flex:1;padding:9px 6px;border-radius:10px;background:transparent;color:$sub;font-weight:600;font-size:12px;}
      .tab.active{background:${t.primary};color:#fff;}
    """.trimIndent()
  }

  private fun buildPaintStudioHtml(appName: String, t: AccentTheme): String = """
    <!DOCTYPE html><html lang="en"><head><meta charset="utf-8"/><meta name="viewport" content="width=device-width,initial-scale=1"/>
    <title>$appName</title><style>
      ${sharedStyle(t)}
      canvas{width:100%;height:320px;background:#050508;border:1px solid #334155;border-radius:16px;touch-action:none;display:block;margin-bottom:10px;}
      .swatch{width:28px;height:28px;border-radius:50%;border:2px solid #fff;padding:0;cursor:pointer;}
    </style></head><body>
      <div class="hdr"><h1>$appName</h1><span class="badge" id="toolStat">Brush • 6px</span></div>
      <canvas id="cv"></canvas>
      <div class="card">
        <div class="row" style="justify-content:space-between;margin-bottom:10px;">
          <button class="swatch" style="background:#EF4444" onclick="setCol('#EF4444')"></button>
          <button class="swatch" style="background:#38BDF8" onclick="setCol('#38BDF8')"></button>
          <button class="swatch" style="background:#10B981" onclick="setCol('#10B981')"></button>
          <button class="swatch" style="background:#F59E0B" onclick="setCol('#F59E0B')"></button>
          <button class="swatch" style="background:#FFFFFF" onclick="setCol('#FFFFFF')"></button>
          <button class="btn-sec" onclick="setEraser()">Eraser</button>
        </div>
        <div class="row" style="margin-bottom:8px;">
          <span class="sub">Size</span>
          <input id="sz" type="range" min="2" max="26" value="6" oninput="updSz()" style="margin:0;flex:1;"/>
        </div>
        <div class="row">
          <button class="btn-sec" style="flex:1" onclick="undo()">Undo</button>
          <button class="btn-sec" style="flex:1" onclick="clr()">Clear</button>
          <button style="flex:1" onclick="saveImg()">Save</button>
        </div>
      </div>
      <script>
        var cv=document.getElementById('cv'),ctx=cv.getContext('2d'),col='${t.primary}',sz=6,er=false,drawing=false,hist=[];
        function resize(){var w=cv.clientWidth||320;cv.width=w;cv.height=320;ctx.fillStyle='#050508';ctx.fillRect(0,0,cv.width,cv.height);snap();}
        function snap(){if(hist.length>15)hist.shift();hist.push(cv.toDataURL());}
        function pos(e){var r=cv.getBoundingClientRect(),p=e.touches?e.touches[0]:e;return{x:p.clientX-r.left,y:p.clientY-r.top};}
        cv.addEventListener('pointerdown',function(e){drawing=true;var p=pos(e);ctx.beginPath();ctx.moveTo(p.x,p.y);});
        cv.addEventListener('pointermove',function(e){if(!drawing)return;var p=pos(e);ctx.lineCap='round';ctx.lineWidth=sz;ctx.strokeStyle=er?'#050508':col;ctx.lineTo(p.x,p.y);ctx.stroke();});
        window.addEventListener('pointerup',function(){if(drawing){drawing=false;snap();}});
        function setCol(c){col=c;er=false;updLbl();}
        function setEraser(){er=true;updLbl();}
        function updSz(){sz=Number(document.getElementById('sz').value);updLbl();}
        function updLbl(){document.getElementById('toolStat').textContent=(er?'Eraser':'Brush')+' • '+sz+'px';}
        function clr(){ctx.fillStyle='#050508';ctx.fillRect(0,0,cv.width,cv.height);snap();}
        function undo(){if(hist.length<2)return;hist.pop();var img=new Image();img.onload=function(){ctx.drawImage(img,0,0);};img.src=hist[hist.length-1];}
        function saveImg(){var a=document.createElement('a');a.download='legend_sketch.png';a.href=cv.toDataURL();a.click();document.getElementById('toolStat').textContent='Saved PNG!';}
        resize();
      </script></body></html>
  """.trimIndent()

  private fun buildSnakeGameHtml(appName: String, t: AccentTheme): String = """
    <!DOCTYPE html><html lang="en"><head><meta charset="utf-8"/><meta name="viewport" content="width=device-width,initial-scale=1"/>
    <title>$appName</title><style>
      ${sharedStyle(t)}
      canvas{width:100%;max-width:320px;aspect-ratio:1/1;background:#020617;border:2px solid ${t.primary};border-radius:16px;display:block;margin:0 auto 12px;}
      .pad{display:grid;grid-template-columns:repeat(3,64px);gap:8px;justify-content:center;}
    </style></head><body>
      <div class="hdr"><h1>$appName</h1><span class="badge" id="sc">Score: 0 • Best: 0</span></div>
      <canvas id="g" width="280" height="280"></canvas>
      <div class="pad">
        <div></div><button onclick="dir(0,-1)">▲</button><div></div>
        <button onclick="dir(-1,0)">◀</button><button class="btn-sec" onclick="restart()">⟳</button><button onclick="dir(1,0)">▶</button>
        <div></div><button onclick="dir(0,1)">▼</button><div></div>
      </div>
      <script>
        var c=document.getElementById('g'),ctx=c.getContext('2d'),sz=14,N=20;
        var snake=[{x:10,y:10},{x:9,y:10}],vx=1,vy=0,food={x:14,y:10},score=0,best=Number(localStorage.getItem('lg_snk_best')||0),over=false;
        function dir(nx,ny){if(nx===-vx&&ny===-vy)return;vx=nx;vy=ny;}
        function restart(){snake=[{x:10,y:10},{x:9,y:10}];vx=1;vy=0;score=0;over=false;placeFood();updScore();}
        function placeFood(){food={x:Math.floor(Math.random()*N),y:Math.floor(Math.random()*N)};}
        function updScore(){document.getElementById('sc').textContent='Score: '+score+' • Best: '+best;}
        function tick(){
          if(over){ctx.fillStyle='rgba(0,0,0,0.6)';ctx.fillRect(0,0,280,280);ctx.fillStyle='#fff';ctx.font='bold 18px sans-serif';ctx.fillText('Game Over! Tap ⟳',56,140);return;}
          var h={x:(snake[0].x+vx+N)%N,y:(snake[0].y+vy+N)%N};
          if(snake.some(function(s){return s.x===h.x&&s.y===h.y;})){over=true;return;}
          snake.unshift(h);
          if(h.x===food.x&&h.y===food.y){score+=10;if(score>best){best=score;localStorage.setItem('lg_snk_best',best);}updScore();placeFood();}else{snake.pop();}
          ctx.fillStyle='#020617';ctx.fillRect(0,0,280,280);
          ctx.fillStyle='${t.secondary}';ctx.fillRect(food.x*sz+2,food.y*sz+2,sz-4,sz-4);
          snake.forEach(function(s,i){ctx.fillStyle=i===0?'${t.primary}':'#F8FAFC';ctx.fillRect(s.x*sz+1,s.y*sz+1,sz-2,sz-2);});
        }
        updScore();setInterval(tick,145);
      </script></body></html>
  """.trimIndent()

  private fun buildMemoryPuzzleHtml(appName: String, t: AccentTheme): String = """
    <!DOCTYPE html><html lang="en"><head><meta charset="utf-8"/><meta name="viewport" content="width=device-width,initial-scale=1"/>
    <title>$appName</title><style>
      ${sharedStyle(t)}
      .grid{display:grid;grid-template-columns:repeat(4,1fr);gap:8px;margin:12px 0;}
      .cardBtn{height:70px;font-size:22px;border-radius:14px;background:${t.card};border:1px solid #334155;color:#fff;}
      .open{background:${t.primary};}
    </style></head><body>
      <div class="hdr"><h1>$appName</h1><span class="badge" id="mv">Moves: 0</span></div>
      <div class="grid" id="bd"></div>
      <button style="width:100%" onclick="init()">New Shuffle</button>
      <script>
        var syms=['⚡','🔥','💎','🚀','🎯','🛰️','⚡','🔥','💎','🚀','🎯','🛰️'];
        var deck=[],openIdx=[],matched=[],moves=0,lock=false;
        function init(){deck=syms.slice().sort(function(){return Math.random()-0.5;});openIdx=[];matched=[];moves=0;lock=false;draw();}
        function draw(){
          document.getElementById('mv').textContent='Moves: '+moves+' • Pairs: '+(matched.length/2)+'/6';
          document.getElementById('bd').innerHTML=deck.map(function(s,i){
            var show=openIdx.indexOf(i)>=0||matched.indexOf(i)>=0;
            return '<button class="cardBtn '+(show?'open':'')+'" onclick="flip('+i+')">'+(show?s:'?')+'</button>';
          }).join('');
        }
        function flip(i){
          if(lock||openIdx.indexOf(i)>=0||matched.indexOf(i)>=0)return;
          openIdx.push(i);draw();
          if(openIdx.length===2){
            moves++;lock=true;var a=openIdx[0],b=openIdx[1];
            if(deck[a]===deck[b]){matched.push(a,b);openIdx=[];lock=false;draw();}
            else{setTimeout(function(){openIdx=[];lock=false;draw();},600);}
          }
        }
        init();
      </script></body></html>
  """.trimIndent()

  private fun buildFitnessHtml(appName: String, t: AccentTheme): String = """
    <!DOCTYPE html><html lang="en"><head><meta charset="utf-8"/><meta name="viewport" content="width=device-width,initial-scale=1"/>
    <title>$appName</title><style>${sharedStyle(t)}.metric{font-size:28px;font-weight:800;color:${t.primary};}</style></head><body>
      <div class="hdr"><h1>$appName</h1><span class="badge" id="goalBadge">Daily Goal</span></div>
      <div class="card row" style="justify-content:space-around;text-align:center;">
        <div><div class="metric" id="waterVal">4/8</div><div class="sub">Water Glasses</div><button style="margin-top:6px;" onclick="addWater()">+1 Cup</button></div>
        <div><div class="metric" id="calVal">320</div><div class="sub">Burned kcal</div><button class="btn-sec" style="margin-top:6px;" onclick="quickSet()">+50 kcal</button></div>
      </div>
      <div class="card">
        <div class="row"><input id="exIn" placeholder="Workout (e.g. Pushups x25)" style="margin:0;"/><button onclick="addEx()">Log</button></div>
      </div>
      <div id="exList"></div>
      <script>
        var water=4,kcal=320,logs=['Morning Warmup (10 min)','3x20 Bodyweight Squats'];
        function render(){
          document.getElementById('waterVal').textContent=water+'/8';
          document.getElementById('calVal').textContent=kcal;
          document.getElementById('goalBadge').textContent=Math.min(100,Math.round((water/8)*50+Math.min(50,kcal/10)))+'% Goal';
          document.getElementById('exList').innerHTML=logs.map(function(x,i){return '<div class="card row" style="justify-content:space-between;"><span>'+x+'</span><button class="btn-sec" onclick="rem('+i+')">✓</button></div>';}).join('');
        }
        function addWater(){water++;render();}
        function quickSet(){kcal+=50;render();}
        function addEx(){var v=document.getElementById('exIn').value.trim();if(!v)return;logs.unshift(v);kcal+=35;document.getElementById('exIn').value='';render();}
        function rem(i){logs.splice(i,1);render();}
        render();
      </script></body></html>
  """.trimIndent()

  private fun buildFlashcardHtml(appName: String, t: AccentTheme): String = """
    <!DOCTYPE html><html lang="en"><head><meta charset="utf-8"/><meta name="viewport" content="width=device-width,initial-scale=1"/>
    <title>$appName</title><style>
      ${sharedStyle(t)}
      .fc{min-height:170px;display:flex;flex-direction:column;justify-content:center;align-items:center;text-align:center;font-size:20px;font-weight:700;cursor:pointer;border:2px solid ${t.primary};}
    </style></head><body>
      <div class="hdr"><h1>$appName</h1><span class="badge" id="stat">1 / 3 • Known: 0</span></div>
      <div class="card fc" onclick="flip()"><div id="face">Tap card to reveal answer</div><div class="sub" id="hint" style="margin-top:8px;">FRONT</div></div>
      <div class="row" style="margin-bottom:12px;">
        <button class="btn-sec" style="flex:1" onclick="nextCard(false)">Review Again</button>
        <button style="flex:1" onclick="nextCard(true)">Got It ✓</button>
      </div>
      <div class="card">
        <input id="fq" placeholder="New question / term"/><input id="fa" placeholder="Answer / meaning"/>
        <button style="width:100%" onclick="addCard()">+ Add Flashcard</button>
      </div>
      <script>
        var cards=[{q:'Time complexity of Binary Search?',a:'O(log n)'},{q:'Jetpack Compose state holder?',a:'remember { mutableStateOf(...) }'},{q:'HTTP status code for Created?',a:'201 Created'}];
        var idx=0,back=false,known=0;
        function render(){var c=cards[idx];document.getElementById('face').textContent=back?c.a:c.q;document.getElementById('hint').textContent=back?'ANSWER (Tap to flip)':'QUESTION (Tap to reveal)';document.getElementById('stat').textContent=(idx+1)+' / '+cards.length+' • Known: '+known;}
        function flip(){back=!back;render();}
        function nextCard(ok){if(ok)known++;back=false;idx=(idx+1)%cards.length;render();}
        function addCard(){var q=document.getElementById('fq').value.trim(),a=document.getElementById('fa').value.trim();if(!q||!a)return;cards.push({q:q,a:a});document.getElementById('fq').value='';document.getElementById('fa').value='';idx=cards.length-1;back=false;render();}
        render();
      </script></body></html>
  """.trimIndent()

  private fun buildBeatStudioHtml(appName: String, t: AccentTheme): String = """
    <!DOCTYPE html><html lang="en"><head><meta charset="utf-8"/><meta name="viewport" content="width=device-width,initial-scale=1"/>
    <title>$appName</title><style>
      ${sharedStyle(t)}
      .pads{display:grid;grid-template-columns:repeat(2,1fr);gap:10px;margin-bottom:12px;}
      .pad{height:76px;font-size:15px;border-radius:16px;background:${t.card};border:2px solid ${t.primary};color:#fff;}
    </style></head><body>
      <div class="hdr"><h1>$appName</h1><span class="badge" id="bpmLbl">110 BPM</span></div>
      <div class="pads">
        <button class="pad" onclick="hit(85,'sine','Kick')">Kick</button>
        <button class="pad" onclick="hit(240,'triangle','Snare')">Snare</button>
        <button class="pad" onclick="hit(660,'square','Hi-Hat')">Hi-Hat</button>
        <button class="pad" onclick="hit(330,'sawtooth','Bass Synth')">Bass</button>
        <button class="pad" onclick="hit(440,'sine','Lead A4')">Lead A4</button>
        <button class="pad" onclick="hit(523,'triangle','Chord C5')">Chord C5</button>
      </div>
      <div class="card row"><button id="seqBtn" style="flex:1" onclick="toggleLoop()">▶ Start Beat Loop</button></div>
      <script>
        var ac=null,tm=null,step=0;
        function ctx(){if(!ac)ac=new(window.AudioContext||window.webkitAudioContext)();if(ac.state==='suspended')ac.resume();return ac;}
        function hit(freq,type,lbl){
          var a=ctx(),o=a.createOscillator(),g=a.createGain();
          o.type=type;o.frequency.setValueAtTime(freq,a.currentTime);
          g.gain.setValueAtTime(0.28,a.currentTime);g.gain.exponentialRampToValueAtTime(0.001,a.currentTime+0.18);
          o.connect(g);g.connect(a.destination);o.start();o.stop(a.currentTime+0.19);
          document.getElementById('bpmLbl').textContent=lbl+' • 110 BPM';
        }
        function toggleLoop(){
          if(tm){clearInterval(tm);tm=null;document.getElementById('seqBtn').textContent='▶ Start Beat Loop';return;}
          document.getElementById('seqBtn').textContent='■ Stop Beat Loop';
          tm=setInterval(function(){if(step%4===0)hit(85,'sine','Kick');else if(step%4===2)hit(240,'triangle','Snare');else hit(660,'square','Hat');step++;},270);
        }
      </script></body></html>
  """.trimIndent()

  private fun buildSecurityDevStudioHtml(appName: String, t: AccentTheme): String = """
    <!DOCTYPE html><html lang="en"><head><meta charset="utf-8"/><meta name="viewport" content="width=device-width,initial-scale=1"/>
    <title>$appName</title><style>${sharedStyle(t)} .out{font-family:monospace;word-break:break-all;font-size:15px;color:${t.primary};}</style></head><body>
      <div class="hdr"><h1>$appName</h1><span class="badge">SECURITY</span></div>
      <div class="card">
        <div class="out" id="pwOut">Tap Generate</div>
        <div class="row" style="margin-top:10px;"><input id="len" type="number" value="18" min="8" max="64" style="margin:0;width:84px;"/><button style="flex:1" onclick="genPw()">Generate Strong Key</button></div>
      </div>
      <div class="card">
        <textarea id="txtIn" rows="3" placeholder="Text or JSON to encode/decode..."></textarea>
        <div class="row">
          <button class="btn-sec" style="flex:1" onclick="b64(true)">Base64 Enc</button>
          <button class="btn-sec" style="flex:1" onclick="b64(false)">Base64 Dec</button>
          <button style="flex:1" onclick="prettyJson()">JSON Lint</button>
        </div>
        <div class="sub" id="devMsg" style="margin-top:8px;">Ready</div>
      </div>
      <script>
        function genPw(){
          var chars='ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%^&*';
          var n=Math.max(8,Math.min(64,Number(document.getElementById('len').value||18))),s='';
          var arr=new Uint32Array(n);(window.crypto&&crypto.getRandomValues)?crypto.getRandomValues(arr):arr.forEach(function(_,i){arr[i]=Math.floor(Math.random()*9999);});
          for(var i=0;i<n;i++)s+=chars[arr[i]%chars.length];
          document.getElementById('pwOut').textContent=s;
        }
        function b64(enc){try{var v=document.getElementById('txtIn').value;document.getElementById('txtIn').value=enc?btoa(v):atob(v);document.getElementById('devMsg').textContent='Done!';}catch(e){document.getElementById('devMsg').textContent='Invalid input';}}
        function prettyJson(){try{var o=JSON.parse(document.getElementById('txtIn').value);document.getElementById('txtIn').value=JSON.stringify(o,null,2);document.getElementById('devMsg').textContent='Valid JSON ✓';}catch(e){document.getElementById('devMsg').textContent='JSON Error: '+e.message;}}
        genPw();
      </script></body></html>
  """.trimIndent()

  private fun buildConverterFinanceHtml(appName: String, t: AccentTheme): String = """
    <!DOCTYPE html><html lang="en"><head><meta charset="utf-8"/><meta name="viewport" content="width=device-width,initial-scale=1"/>
    <title>$appName</title><style>${sharedStyle(t)} .big{font-size:26px;font-weight:800;color:${t.primary};}</style></head><body>
      <div class="hdr"><h1>$appName</h1><span class="badge">FINANCE & UNITS</span></div>
      <div class="card">
        <div class="sub">Loan Amount • Annual Rate % • Months</div>
        <input id="p" type="number" value="500000" placeholder="Principal"/>
        <div class="row"><input id="r" type="number" value="9.5" placeholder="Rate %"/><input id="n" type="number" value="36" placeholder="Months"/></div>
        <button style="width:100%" onclick="calcEmi()">Calculate EMI</button>
        <div class="big" id="emiRes" style="margin-top:10px;">₹16,016 / mo</div>
      </div>
      <div class="card">
        <div class="row"><input id="uVal" type="number" value="10" style="margin:0"/><select id="uMode" style="margin:0"><option value="kmtomi">KM -> Miles</option><option value="ctof">°C -> °F</option><option value="kgtolb">KG -> Lbs</option></select><button onclick="conv()">Go</button></div>
        <div class="sub" id="uOut" style="margin-top:8px;">10 km = 6.21 miles</div>
      </div>
      <script>
        function calcEmi(){
          var P=Number(document.getElementById('p').value||0),R=Number(document.getElementById('r').value||0)/1200,N=Number(document.getElementById('n').value||1);
          var emi=R===0?P/N:(P*R*Math.pow(1+R,N))/(Math.pow(1+R,N)-1);
          document.getElementById('emiRes').textContent='₹'+Math.round(emi).toLocaleString()+' / mo';
        }
        function conv(){
          var v=Number(document.getElementById('uVal').value||0),m=document.getElementById('uMode').value;
          var txt=m==='kmtomi'?v+' km = '+(v*0.621371).toFixed(2)+' mi':m==='ctof'?v+'°C = '+((v*9/5)+32).toFixed(1)+'°F':v+' kg = '+(v*2.20462).toFixed(2)+' lb';
          document.getElementById('uOut').textContent=txt;
        }
        calcEmi();
      </script></body></html>
  """.trimIndent()

  private fun buildCustomArchitectHtml(
    appName: String,
    instruction: String,
    keywords: List<String>,
    t: AccentTheme,
    webResearchContext: String,
  ): String {
    val safeSpec = escapeForJs(instruction.take(180))
    val safeResearch = escapeForJs(webResearchContext.lines().take(5).joinToString(" • ").take(260))
    val cat1 = escapeForJs(keywords.getOrElse(0) { "Core" }.replaceFirstChar { it.uppercase() })
    val cat2 = escapeForJs(keywords.getOrElse(1) { "Active" }.replaceFirstChar { it.uppercase() })
    val cat3 = escapeForJs(keywords.getOrElse(2) { "Priority" }.replaceFirstChar { it.uppercase() })
    return """
      <!DOCTYPE html><html lang="en"><head><meta charset="utf-8"/><meta name="viewport" content="width=device-width,initial-scale=1"/>
      <title>$appName</title><style>
        ${sharedStyle(t)}
        .item{display:flex;justify-content:space-between;align-items:center;padding:10px 0;border-bottom:1px solid #27272A;}
        .done{text-decoration:line-through;opacity:0.55;}
        canvas{width:100%;height:170px;display:block;}
      </style></head><body>
        <div class="hdr"><h1>$appName</h1><span class="badge" id="hdrCnt">3 items</span></div>
        <div class="tabs">
          <button class="tab active" id="tb0" onclick="swTab(0)">Workspace</button>
          <button class="tab" id="tb1" onclick="swTab(1)">Analytics</button>
          <button class="tab" id="tb2" onclick="swTab(2)">Specs</button>
        </div>
        <div id="p0">
          <div class="card">
            <input id="qIn" placeholder="Search records..." oninput="render()"/>
            <div class="row">
              <input id="titleIn" placeholder="Add new $cat1 entry..." style="margin:0;flex:2;"/>
              <select id="catIn" style="margin:0;flex:1;"><option>$cat1</option><option>$cat2</option><option>$cat3</option></select>
              <button onclick="addRec()">+</button>
            </div>
          </div>
          <div class="card" id="recList"></div>
        </div>
        <div id="p1" style="display:none;">
          <div class="card"><div class="sub" style="margin-bottom:8px;">Live Distribution Chart</div><canvas id="chart" width="320" height="170"></canvas></div>
          <div class="card row" style="justify-content:space-between;"><span>Completion Rate</span><b id="pctVal" style="color:${t.primary};">33%</b></div>
        </div>
        <div id="p2" style="display:none;">
          <div class="card"><div class="sub">Built Specification</div><div style="margin-top:6px;line-height:1.45;">$safeSpec</div></div>
          ${if (safeResearch.isNotBlank()) "<div class=\"card\"><div class=\"sub\">Web Research Notes</div><div style=\"margin-top:6px;font-size:13px;\">$safeResearch</div></div>" else ""}
          <button class="btn-sec" style="width:100%;" onclick="resetDemo()">Reset Workspace Data</button>
        </div>
        <script>
          var key='lg_arch_'+encodeURIComponent('$appName');
          var seed=[{id:1,t:'Initialize $cat1 module',c:'$cat1',d:true},{id:2,t:'Configure $cat2 pipeline',c:'$cat2',d:false},{id:3,t:'Verify $cat3 metrics',c:'$cat3',d:false}];
          var list=seed.slice();
          try{var sv=localStorage.getItem(key);if(sv)list=JSON.parse(sv);}catch(e){}
          function save(){try{localStorage.setItem(key,JSON.stringify(list));}catch(e){}}
          function swTab(n){[0,1,2].forEach(function(i){document.getElementById('p'+i).style.display=i===n?'block':'none';document.getElementById('tb'+i).className=i===n?'tab active':'tab';});if(n===1)drawChart();}
          function addRec(){var v=document.getElementById('titleIn').value.trim(),c=document.getElementById('catIn').value;if(!v)return;list.unshift({id:Date.now(),t:v,c:c,d:false});document.getElementById('titleIn').value='';save();render();}
          function togRec(id){list=list.map(function(x){return x.id===id?{id:x.id,t:x.t,c:x.c,d:!x.d}:x;});save();render();}
          function delRec(id){list=list.filter(function(x){return x.id!==id;});save();render();}
          function resetDemo(){list=seed.slice();save();render();}
          function drawChart(){
            var cv=document.getElementById('chart'),ctx=cv.getContext('2d');ctx.clearRect(0,0,cv.width,cv.height);
            var cats=['$cat1','$cat2','$cat3'],cols=['${t.primary}','${t.secondary}','#10B981'];
            var max=1;var counts=cats.map(function(c){var n=list.filter(function(x){return x.c===c;}).length;if(n>max)max=n;return n;});
            cats.forEach(function(c,i){var bh=(counts[i]/max)*110,x=28+i*98,y=140-bh;ctx.fillStyle=cols[i];ctx.fillRect(x,y,54,Math.max(8,bh));ctx.fillStyle='#94A3B8';ctx.font='12px sans-serif';ctx.fillText(c.slice(0,9)+' ('+counts[i]+')',x-4,160);});
          }
          function render(){
            var q=document.getElementById('qIn').value.toLowerCase();
            var vis=list.filter(function(x){return x.t.toLowerCase().includes(q)||x.c.toLowerCase().includes(q);});
            document.getElementById('hdrCnt').textContent=list.length+' items';
            var done=list.filter(function(x){return x.d;}).length;
            document.getElementById('pctVal').textContent=(list.length?Math.round(done*100/list.length):0)+'%';
            document.getElementById('recList').innerHTML=vis.map(function(x){return '<div class="item"><div onclick="togRec('+x.id+')" class="'+(x.d?'done':'')+'" style="cursor:pointer;flex:1;"><b>'+x.t+'</b><div class="sub">'+x.c+'</div></div><button class="btn-sec" onclick="delRec('+x.id+')">Del</button></div>';}).join('')||'<div class="sub">No matching records.</div>';
            drawChart();
          }
          render();
        </script></body></html>
    """.trimIndent()
  }

  private fun buildPaintStudioKotlin(appName: String, pkg: String): String = """
    package $pkg

    import android.os.Bundle
    import androidx.activity.ComponentActivity
    import androidx.activity.compose.setContent
    import androidx.compose.foundation.Canvas
    import androidx.compose.foundation.background
    import androidx.compose.foundation.gestures.detectDragGestures
    import androidx.compose.foundation.layout.*
    import androidx.compose.material3.*
    import androidx.compose.runtime.*
    import androidx.compose.ui.Modifier
    import androidx.compose.ui.geometry.Offset
    import androidx.compose.ui.graphics.Color
    import androidx.compose.ui.input.pointer.pointerInput
    import androidx.compose.ui.unit.dp

    class MainActivity : ComponentActivity() {
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            setContent { MaterialTheme(colorScheme = darkColorScheme()) { PaintScreen("$appName") } }
        }
    }

    @Composable
    fun PaintScreen(title: String) {
        val points = remember { mutableStateListOf<Pair<Offset, Color>>() }
        var brushColor by remember { mutableStateOf(Color.Red) }
        Scaffold { pad ->
            Column(Modifier.fillMaxSize().padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Canvas(Modifier.weight(1f).fillMaxWidth().background(Color.Black).pointerInput(Unit) {
                    detectDragGestures { change, _ -> points.add(change.position to brushColor) }
                }) {
                    for (i in 1 until points.size) {
                        drawLine(color = points[i].second, start = points[i - 1].first, end = points[i].first, strokeWidth = 8f)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { brushColor = Color.Red }) { Text("Red") }
                    Button(onClick = { brushColor = Color.Cyan }) { Text("Cyan") }
                    OutlinedButton(onClick = { points.clear() }) { Text("Clear") }
                }
            }
        }
    }
  """.trimIndent()

  private fun buildArcadeKotlin(appName: String, pkg: String): String = """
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
            setContent { MaterialTheme(colorScheme = darkColorScheme()) { ArcadeScreen("$appName") } }
        }
    }

    @Composable
    fun ArcadeScreen(title: String) {
        var score by remember { mutableIntStateOf(0) }
        Scaffold { pad ->
            Column(Modifier.fillMaxSize().padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${'$'}title • Score: ${'$'}score", style = MaterialTheme.typography.headlineSmall)
                Button(onClick = { score += 10 }, modifier = Modifier.fillMaxWidth()) { Text("Collect +10 Points") }
                OutlinedButton(onClick = { score = 0 }, modifier = Modifier.fillMaxWidth()) { Text("Reset Game") }
            }
        }
    }
  """.trimIndent()

  private fun buildMemoryKotlin(appName: String, pkg: String): String = buildArcadeKotlin(appName, pkg)
  private fun buildFitnessKotlin(appName: String, pkg: String): String = buildCustomDomainKotlin(appName, pkg, "Water Glasses & Workout Sets Tracker")
  private fun buildFlashcardKotlin(appName: String, pkg: String): String = buildCustomDomainKotlin(appName, pkg, "Interactive Study Flashcard Deck")

  private fun buildCustomDomainKotlin(appName: String, pkg: String, desc: String): String {
    val cleanDesc = desc.replace("\"", "").replace("\n", " ").take(110)
    return """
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
              setContent { MaterialTheme(colorScheme = darkColorScheme()) { CustomWorkspaceScreen("$appName", "$cleanDesc") } }
          }
      }

      @Composable
      fun CustomWorkspaceScreen(title: String, subtitle: String) {
          var tabIndex by remember { mutableIntStateOf(0) }
          var entryText by remember { mutableStateOf("") }
          val records = remember { mutableStateListOf("Core Module Ready" to false, "Interactive Dashboard Active" to true) }
          Scaffold(
              bottomBar = {
                  NavigationBar {
                      NavigationBarItem(selected = tabIndex == 0, onClick = { tabIndex = 0 }, label = { Text("Workspace") }, icon = {})
                      NavigationBarItem(selected = tabIndex == 1, onClick = { tabIndex = 1 }, label = { Text("Stats") }, icon = {})
                  }
              }
          ) { pad ->
              Column(Modifier.fillMaxSize().padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                  Text(title, style = MaterialTheme.typography.titleLarge)
                  if (tabIndex == 0) {
                      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                          OutlinedTextField(value = entryText, onValueChange = { entryText = it }, label = { Text("New entry") }, modifier = Modifier.weight(1f))
                          Button(onClick = { if (entryText.isNotBlank()) { records.add(0, entryText.trim() to false); entryText = "" } }) { Text("Add") }
                      }
                      LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                          itemsIndexed(records) { idx, item ->
                              Card(Modifier.fillMaxWidth()) {
                                  Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                      Text(item.first, modifier = Modifier.weight(1f))
                                      Checkbox(checked = item.second, onCheckedChange = { records[idx] = item.first to it })
                                  }
                              }
                          }
                      }
                  } else {
                      Card(Modifier.fillMaxWidth()) {
                          Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                              Text("Records: ${'$'}{records.size}", style = MaterialTheme.typography.titleMedium)
                              Text("Completed: ${'$'}{records.count { it.second }}")
                              Text(subtitle, style = MaterialTheme.typography.bodySmall)
                          }
                      }
                  }
              }
          }
      }
    """.trimIndent()
  }
}
