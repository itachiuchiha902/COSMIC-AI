package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ReasoningLevel
import com.example.data.model.SpecialistAgentRole
import com.example.ui.CosmicViewModel
import com.example.ui.theme.LocalCosmicTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BrainHubScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
  onOpenSetupHub: (Int) -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()
  val providers by viewModel.providers.collectAsStateWithLifecycle()
  val telemetry by viewModel.brainTelemetry.collectAsStateWithLifecycle()
  val memories by viewModel.brainMemories.collectAsStateWithLifecycle()
  val tasks by viewModel.brainTasks.collectAsStateWithLifecycle()
  val auditLogs by viewModel.brainAuditLogs.collectAsStateWithLifecycle()
  val evalSamples by viewModel.evalSamples.collectAsStateWithLifecycle()
  val checkpoints by viewModel.modelCheckpoints.collectAsStateWithLifecycle()
  val ggufReport by viewModel.lastGgufReport.collectAsStateWithLifecycle()
  val lastToolOutput by viewModel.lastToolOutput.collectAsStateWithLifecycle()
  val noticeDismissed by viewModel.firebaseNoticeDismissed.collectAsStateWithLifecycle()
  val selectedTabIndex by viewModel.brainHubTabIndex.collectAsStateWithLifecycle()
  val hubTabs = remember { listOf("Core", "Memory", "Business", "Social") }

  val activeLevel = remember(prefs.reasoningLevel) { prefs.resolvedReasoningLevel() }
  val activeProvider = remember(providers, prefs.activeAgentId) { viewModel.activeProvider() }
  val toolsList = remember { viewModel.astraBrain.toolRegistry.registeredTools }
  val evalSummary = remember(evalSamples) {
    viewModel.astraBrain.learningEngine.computeMetrics(evalSamples)
  }

  var goalDraft by remember { mutableStateOf("") }
  var memoryDraft by remember { mutableStateOf("") }
  var memoryImportance by remember { mutableIntStateOf(3) }
  var selectedToolId by remember { mutableStateOf(toolsList.firstOrNull()?.id ?: "clock_date") }
  var toolInputDraft by remember { mutableStateOf("") }
  var ggufPathDraft by remember { mutableStateOf("") }
  var fineTuneEndpointDraft by remember(prefs.fineTuneEndpointUrl) { mutableStateOf(prefs.fineTuneEndpointUrl) }

  val ggufPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) {
      viewModel.inspectLocalGgufUri(uri)
    }
  }

  Scaffold(
    containerColor = tokens.background,
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface),
        navigationIcon = {
          IconButton(
            onClick = onOpenDrawer,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("brain_hub_menu_button"),
          ) {
            Icon(Icons.Default.Menu, contentDescription = "Open navigation drawer", tint = tokens.text)
          }
        },
        title = {
          Column {
            Text(
              "LEGEND Hub",
              color = tokens.text,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              "${activeProvider.selectedModel} • ${activeLevel.label} • ${telemetry.totalRequests} runs",
              style = MaterialTheme.typography.labelSmall,
              color = tokens.primary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        },
        actions = {
          TextButton(
            onClick = { onOpenSetupHub(0) },
            modifier = Modifier.testTag("brain_hub_providers_action"),
          ) {
            Text("Providers")
          }
        },
      )
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
    ) {
      TabRow(
        selectedTabIndex = selectedTabIndex.coerceIn(0, hubTabs.lastIndex),
        containerColor = tokens.surface,
        contentColor = tokens.primary,
      ) {
        hubTabs.forEachIndexed { idx, label ->
          Tab(
            selected = selectedTabIndex == idx,
            onClick = { viewModel.selectBrainHubTab(idx) },
            text = {
              Text(
                label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (selectedTabIndex == idx) tokens.primary else tokens.icon,
              )
            },
            modifier = Modifier.testTag("legend_hub_tab_${label.lowercase()}"),
          )
        }
      }

      when (selectedTabIndex.coerceIn(0, hubTabs.lastIndex)) {
        1 -> MemoryCenterTab(viewModel)
        2 -> BusinessAutopilotTab(viewModel)
        3 -> SocialGrowthTab(viewModel)
        else -> LazyColumn(
          modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
          contentPadding = PaddingValues(16.dp),
          verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
      if (viewModel.requiresFirebaseNotice && !noticeDismissed) {
        item {
          Surface(
            color = tokens.tertiary.copy(alpha = 0.14f),
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, tokens.tertiary.copy(alpha = 0.45f)),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("brain_firebase_notice_card"),
          ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  modifier = Modifier.weight(1f),
                ) {
                  Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = tokens.tertiary, modifier = Modifier.size(18.dp))
                  Text(
                    "Built-In LEGEND Active (Zero API Keys)",
                    style = MaterialTheme.typography.titleSmall,
                    color = tokens.text,
                  )
                }
                IconButton(
                  onClick = { viewModel.dismissFirebaseNotice() },
                  modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                  Icon(Icons.Default.Close, contentDescription = "Dismiss Firebase notice", tint = tokens.icon)
                }
              }
              Text(
                "Cloud Gemini via Firebase is disabled because Firebase setup was declined. Local LEGEND reasoning, live web search, Local GGUF/Ollama servers, and optional user API keys all work right now.",
                style = MaterialTheme.typography.bodySmall,
                color = tokens.icon,
              )
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onOpenSetupHub(0) }) {
                  Text("Configure Models / GGUF")
                }
              }
            }
          }
        }
      }

      // 1. Telemetry & Reasoning Engine Configuration
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.primary.copy(alpha = 0.45f), RoundedCornerShape(18.dp)),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Default.Psychology, contentDescription = null, tint = tokens.primary)
              Text("Reasoning & Model Router", style = MaterialTheme.typography.titleMedium, color = tokens.text)
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              MetricBadge(label = "Requests", value = "${telemetry.totalRequests}", modifier = Modifier.weight(1f))
              MetricBadge(label = "In Tokens", value = "${telemetry.estimatedPromptTokens}", modifier = Modifier.weight(1f))
              MetricBadge(label = "Out Tokens", value = "${telemetry.estimatedCompletionTokens}", modifier = Modifier.weight(1f))
              MetricBadge(label = "Latency", value = "${telemetry.lastLatencyMs}ms", modifier = Modifier.weight(1f))
            }

            Text(
              "Reasoning Depth: ${activeLevel.label} (${activeLevel.verificationPasses} verification pass${if (activeLevel.verificationPasses > 1) "es" else ""})",
              style = MaterialTheme.typography.labelLarge,
              color = tokens.primary,
            )
            Text(activeLevel.summary, style = MaterialTheme.typography.bodySmall, color = tokens.icon)

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              ReasoningLevel.entries.forEach { lvl ->
                FilterChip(
                  selected = activeLevel == lvl,
                  onClick = { viewModel.setReasoningLevel(lvl) },
                  label = { Text(lvl.label, maxLines = 1) },
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("reasoning_chip_${lvl.name}"),
                )
              }
            }

            HorizontalDivider(color = tokens.border)

            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text("Automatic Failover Chain", style = MaterialTheme.typography.titleSmall, color = tokens.text)
                Text(
                  "Automatically recover using secondary providers, Local GGUF, or built-in LEGEND on timeout.",
                  style = MaterialTheme.typography.bodySmall,
                  color = tokens.icon,
                )
              }
              Switch(
                checked = prefs.fallbackChainEnabled,
                onCheckedChange = { viewModel.toggleFallbackChain(it) },
                modifier = Modifier.testTag("brain_failover_switch"),
              )
            }
          }
        }
      }

      // 2. Specialist Ensemble & Tool Registry Sandbox
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Default.Hub, contentDescription = null, tint = tokens.secondary)
              Text("Specialist Ensemble & Tools (${toolsList.size})", style = MaterialTheme.typography.titleMedium, color = tokens.text)
            }
            Text(
              "13 specialist domains coordinate cleanly while keeping Official Account APIs isolated from Phone UI control.",
              style = MaterialTheme.typography.bodySmall,
              color = tokens.icon,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              SpecialistAgentRole.entries.forEach { role ->
                AssistChip(
                  onClick = { },
                  label = { Text(role.title, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                )
              }
            }

            HorizontalDivider(color = tokens.border)
            Text("Quick Tool Runner", style = MaterialTheme.typography.labelLarge, color = tokens.primary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              toolsList.take(8).forEach { tool ->
                FilterChip(
                  selected = selectedToolId == tool.id,
                  onClick = { selectedToolId = tool.id },
                  label = { Text(tool.name, maxLines = 1) },
                )
              }
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              OutlinedTextField(
                value = toolInputDraft,
                onValueChange = { toolInputDraft = it },
                label = { Text("Tool Input") },
                singleLine = true,
                modifier = Modifier
                  .weight(1f)
                  .testTag("brain_tool_input"),
              )
              Button(
                onClick = { viewModel.invokeBrainTool(selectedToolId, toolInputDraft) },
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("brain_run_tool_btn"),
              ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Run")
              }
            }
            lastToolOutput?.let { out ->
              Surface(
                color = tokens.background,
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Text(
                    "${out.toolId} • ${if (out.executed) "Executed" else "Blocked"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (out.executed) tokens.tertiary else tokens.quaternary,
                    fontWeight = FontWeight.SemiBold,
                  )
                  Text(out.summary, style = MaterialTheme.typography.bodySmall, color = tokens.text)
                }
              }
            }
          }
        }
      }

      // 3. Autonomous Goal Queue & Scheduler
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = tokens.tertiary)
              Text("Autonomous Goal Scheduler (${tasks.size})", style = MaterialTheme.typography.titleMedium, color = tokens.text)
            }
            OutlinedTextField(
              value = goalDraft,
              onValueChange = { goalDraft = it },
              label = { Text("Multi-step Goal (persisted in Room + JobScheduler)") },
              placeholder = { Text("e.g. Research offline LLMs and create a structured comparison") },
              minLines = 2,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("brain_goal_input"),
            )
            Button(
              onClick = {
                viewModel.launchAutonomousBrainGoal(goalDraft)
                goalDraft = ""
              },
              enabled = goalDraft.isNotBlank(),
              modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("brain_launch_goal_btn"),
            ) {
              Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Plan & Run Autonomous Goal")
            }
          }
        }
      }

      items(tasks, key = { it.id }) { task ->
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(14.dp)),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
              Column(modifier = Modifier.weight(1f)) {
                Text(task.title, style = MaterialTheme.typography.titleSmall, color = tokens.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                  "${task.status} • Step ${task.currentStepIndex}/${task.totalSteps} • ${task.reasoningLevel}",
                  style = MaterialTheme.typography.labelSmall,
                  color = tokens.primary,
                )
              }
              Row {
                IconButton(
                  onClick = { viewModel.runAutonomousBrainTaskNow(task.id) },
                  modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                  Icon(Icons.Default.PlayArrow, contentDescription = "Run autonomous task", tint = tokens.tertiary)
                }
                IconButton(
                  onClick = { viewModel.deleteBrainTask(task.id) },
                  modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                  Icon(Icons.Default.Delete, contentDescription = "Delete autonomous task", tint = tokens.quaternary)
                }
              }
            }
            LinearProgressIndicator(
              progress = { (task.currentStepIndex.toFloat() / task.totalSteps.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f) },
              modifier = Modifier.fillMaxWidth(),
            )
            if (task.resultSummary.isNotBlank()) {
              Text(task.resultSummary, style = MaterialTheme.typography.bodySmall, color = tokens.icon, maxLines = 5, overflow = TextOverflow.Ellipsis)
            }
            if (task.lastError.isNotBlank()) {
              Text("Error: ${task.lastError}", style = MaterialTheme.typography.bodySmall, color = tokens.quaternary)
            }
          }
        }
      }

      // 4. Long-Term Episodic Memory Vault
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Default.Memory, contentDescription = null, tint = tokens.primary)
              Text("Long-Term Episodic Memory (${memories.size})", style = MaterialTheme.typography.titleMedium, color = tokens.text)
            }
            OutlinedTextField(
              value = memoryDraft,
              onValueChange = { memoryDraft = it },
              label = { Text("Fact, Preference, or Instruction to Remember") },
              singleLine = true,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("brain_memory_input"),
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Priority:", style = MaterialTheme.typography.labelMedium, color = tokens.icon)
                (1..5).forEach { lvl ->
                  FilterChip(
                    selected = memoryImportance == lvl,
                    onClick = { memoryImportance = lvl },
                    label = { Text("$lvl") },
                  )
                }
              }
              Button(
                onClick = {
                  viewModel.addBrainMemory(memoryDraft, importance = memoryImportance)
                  memoryDraft = ""
                },
                enabled = memoryDraft.isNotBlank(),
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("brain_add_memory_btn"),
              ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Remember")
              }
            }
          }
        }
      }

      items(memories.take(15), key = { it.id }) { mem ->
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(14.dp)),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(mem.summary, style = MaterialTheme.typography.bodyMedium, color = tokens.text)
              Text(
                "${mem.category} • Priority ${mem.importance}/5 • Recalled ${mem.accessCount}x",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.icon,
              )
            }
            IconButton(
              onClick = { viewModel.deleteBrainMemory(mem.id) },
              modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
              Icon(Icons.Default.Delete, contentDescription = "Forget memory", tint = tokens.quaternary)
            }
          }
        }
      }

      // 5. Local GGUF Verifier & Controlled Learning Pipeline
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Default.Tune, contentDescription = null, tint = tokens.secondary)
              Text("Local GGUF & Controlled Learning", style = MaterialTheme.typography.titleMedium, color = tokens.text)
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              MetricBadge(label = "Rated", value = "${evalSummary.totalSamples}", modifier = Modifier.weight(1f))
              MetricBadge(label = "Helpful", value = "${evalSummary.positiveCount}", modifier = Modifier.weight(1f))
              MetricBadge(label = "Negative", value = "${evalSummary.negativeCount}", modifier = Modifier.weight(1f))
              MetricBadge(label = "Accept", value = "${evalSummary.acceptanceRatePercent}%", modifier = Modifier.weight(1f))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
              Button(
                onClick = { viewModel.exportSftDataset() },
                modifier = Modifier
                  .weight(1f)
                  .minimumInteractiveComponentSize()
                  .testTag("brain_export_sft_btn"),
              ) {
                Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Export SFT .jsonl", maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
              OutlinedButton(
                onClick = { ggufPicker.launch(arrayOf("*/*")) },
                modifier = Modifier
                  .weight(1f)
                  .minimumInteractiveComponentSize()
                  .testTag("brain_pick_gguf_btn"),
              ) {
                Text("Pick .gguf File", maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
            }

            if (checkpoints.isNotEmpty()) {
              Text(
                "Latest Checkpoint: ${checkpoints.first().modelName} (${checkpoints.first().sampleCount} samples)",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.tertiary,
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              OutlinedTextField(
                value = ggufPathDraft,
                onValueChange = { ggufPathDraft = it },
                label = { Text("Local .gguf File Path") },
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
              OutlinedButton(
                onClick = { viewModel.inspectLocalGgufPath(ggufPathDraft) },
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("brain_inspect_gguf_btn"),
              ) {
                Text("Inspect")
              }
            }

            ggufReport?.let { rep ->
              Surface(
                color = tokens.background,
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(
                  1.dp,
                  if (rep.valid) tokens.tertiary else tokens.quaternary,
                ),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.padding(10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = if (rep.valid) tokens.tertiary else tokens.quaternary,
                    modifier = Modifier.size(18.dp),
                  )
                  Text(rep.message, style = MaterialTheme.typography.bodySmall, color = tokens.text)
                }
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              OutlinedTextField(
                value = fineTuneEndpointDraft,
                onValueChange = { fineTuneEndpointDraft = it },
                label = { Text("Remote Fine-Tune HTTPS URL") },
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
              OutlinedButton(
                onClick = { viewModel.verifyFineTuneEndpoint(fineTuneEndpointDraft) },
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .testTag("brain_verify_finetune_btn"),
              ) {
                Text("Verify")
              }
            }
          }
        }
      }

      // 6. Recent Audit Trail
      item {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Default.Security, contentDescription = null, tint = tokens.primary, modifier = Modifier.size(18.dp))
          Text("Recent Execution Trail (${auditLogs.size})", style = MaterialTheme.typography.titleMedium, color = tokens.text)
        }
      }

      if (auditLogs.isEmpty()) {
        item {
          Surface(
            color = tokens.surface,
            shape = RoundedCornerShape(14.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              "No execution entries recorded yet. Send a message or run a tool to inspect live execution traces.",
              style = MaterialTheme.typography.bodySmall,
              color = tokens.icon,
              modifier = Modifier.padding(14.dp),
            )
          }
        }
      } else {
        items(auditLogs.take(20), key = { it.id }) { log ->
          val timeText = remember(log.timestampMs) {
            SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(log.timestampMs))
          }
          Surface(
            color = tokens.surface,
            shape = RoundedCornerShape(12.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Box(
                modifier = Modifier
                  .size(8.dp)
                  .clip(CircleShape)
                  .background(if (log.success) tokens.tertiary else tokens.quaternary),
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  "${log.eventType} • ${log.actorAgent} • $timeText" + if (log.latencyMs > 0) " (${log.latencyMs}ms)" else "",
                  style = MaterialTheme.typography.labelSmall,
                  color = tokens.primary,
                )
                Text(log.summary, style = MaterialTheme.typography.bodySmall, color = tokens.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
              }
            }
          }
        }
      }

      item { Spacer(Modifier.height(16.dp)) }
        }
      }
    }
  }
}

@Composable
private fun MetricBadge(
  label: String,
  value: String,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalCosmicTheme.current
  Surface(
    color = tokens.background,
    shape = RoundedCornerShape(12.dp),
    border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(value, style = MaterialTheme.typography.titleSmall, color = tokens.primary, fontWeight = FontWeight.Bold, maxLines = 1)
      Text(label, style = MaterialTheme.typography.labelSmall, color = tokens.icon, maxLines = 1)
    }
  }
}
