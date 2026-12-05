package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AgentProfile
import com.example.data.model.BuiltInCatalog
import com.example.data.model.ProjectWorkspace
import com.example.data.model.ProviderType
import com.example.data.model.SkillDefinition
import com.example.files.DocumentEngine
import com.example.files.ExportFileFormat
import com.example.ui.CosmicViewModel
import com.example.ui.theme.LocalCosmicTheme
import org.json.JSONArray
import org.json.JSONObject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentManagerScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
  onOpenProviderSetup: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val clipboard = LocalClipboardManager.current
  val agents by viewModel.agents.collectAsStateWithLifecycle()
  val providers by viewModel.providers.collectAsStateWithLifecycle()
  val skills by viewModel.skills.collectAsStateWithLifecycle()
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()

  var editingAgent by remember { mutableStateOf<AgentProfile?>(null) }
  var importJsonDialog by remember { mutableStateOf(false) }
  var importJsonText by remember { mutableStateOf("") }

  Scaffold(
    containerColor = Color.Transparent,
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface.copy(alpha = 0.88f)),
        navigationIcon = {
          IconButton(onClick = onOpenDrawer) { Icon(Icons.Default.Menu, contentDescription = "Sidebar", tint = tokens.text) }
        },
        title = { Text("AI Agent Manager (${agents.size})", color = tokens.text) },
        actions = {
          IconButton(onClick = {
            val arr = JSONArray()
            agents.forEach { a ->
              arr.put(
                JSONObject().apply {
                  put("name", a.name)
                  put("modelId", a.modelId)
                  put("personality", a.personality)
                  put("customInstructions", a.customInstructions)
                  put("wakeWord", a.wakeWord)
                  put("voiceName", a.voiceName)
                  put("voiceSpeed", a.voiceSpeed)
                  put("voicePitch", a.voicePitch)
                },
              )
            }
            clipboard.setText(AnnotatedString(arr.toString(2)))
            viewModel.showStatus("Exported ${agents.size} Agents JSON to clipboard")
          }) {
            Icon(Icons.Default.Download, contentDescription = "Export Agents JSON", tint = tokens.icon)
          }
          IconButton(onClick = { importJsonDialog = true }) {
            Icon(Icons.Default.Upload, contentDescription = "Import Agents JSON", tint = tokens.icon)
          }
        },
      )
    },
    floatingActionButton = {
      FloatingActionButton(
        onClick = {
          val firstProv = providers.firstOrNull()
          editingAgent = AgentProfile(
            name = "Nova",
            providerConfigId = firstProv?.id ?: "prov_cosmic_cloud",
            providerType = firstProv?.providerType ?: ProviderType.COSMIC_CLOUD.name,
            modelId = firstProv?.selectedModel ?: "gemini-4-hydrogen",
            wakeWord = "Nova",
            personality = "Helpful specialist agent",
          )
        },
        modifier = Modifier.testTag("create_agent_fab"),
      ) {
        Icon(Icons.Default.Add, contentDescription = "Create Agent")
      }
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        OutlinedButton(onClick = onOpenProviderSetup, modifier = Modifier.fillMaxWidth()) {
          Text("Manage API Providers & Keys (${providers.size} active)")
        }
      }
      items(agents, key = { it.id }) { agent ->
        val isActive = prefs?.activeAgentId == agent.id
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.card),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, if (isActive) tokens.primary else tokens.border, RoundedCornerShape(18.dp)),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Default.SmartToy, contentDescription = null, tint = tokens.primary)
              Spacer(Modifier.width(8.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(agent.name, style = MaterialTheme.typography.titleLarge, color = tokens.text)
                Text("${agent.providerType} • ${agent.modelId} • Wake: \"${agent.wakeWord}\"", style = MaterialTheme.typography.labelSmall, color = tokens.primary)
              }
              FilterChip(
                selected = isActive,
                onClick = { viewModel.selectAgent(agent.id) },
                label = { Text(if (isActive) "Active" else "Use") },
              )
            }
            Text(agent.personality, style = MaterialTheme.typography.bodyMedium, color = tokens.icon)
            Text(
              "Voice: ${agent.voiceName} (${agent.voiceLanguage}, ${String.format("%.2f", agent.voiceSpeed)}x) • Skills: ${agent.skillIds.size}",
              style = MaterialTheme.typography.labelSmall,
              color = tokens.tertiary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              TextButton(onClick = { editingAgent = agent }) {
                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Configure")
              }
              TextButton(onClick = { viewModel.voiceEngine.speakForAgent("Hello, I am ${agent.name}, ready to assist.", agent) }) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Test Voice")
              }
              TextButton(onClick = { viewModel.duplicateAgent(agent) }) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Duplicate")
              }
              if (agents.size > 1) {
                IconButton(onClick = { viewModel.deleteAgent(agent.id) }) {
                  Icon(Icons.Default.Delete, contentDescription = "Delete agent", tint = tokens.quaternary)
                }
              }
            }
          }
        }
      }
    }
  }

  editingAgent?.let { draft ->
    AgentEditorDialog(
      initial = draft,
      providers = providers,
      skills = skills,
      viewModel = viewModel,
      onDismiss = { editingAgent = null },
      onSave = { updated ->
        viewModel.saveAgent(updated)
        editingAgent = null
      },
    )
  }

  if (importJsonDialog) {
    AlertDialog(
      onDismissRequest = { importJsonDialog = false },
      title = { Text("Import Agents JSON") },
      text = {
        OutlinedTextField(
          value = importJsonText,
          onValueChange = { importJsonText = it },
          placeholder = { Text("Paste exported Agents JSON array...") },
          minLines = 4,
          modifier = Modifier.fillMaxWidth(),
        )
      },
      confirmButton = {
        Button(onClick = {
          runCatching {
            val arr = JSONArray(importJsonText)
            for (i in 0 until arr.length()) {
              val o = arr.getJSONObject(i)
              viewModel.saveAgent(
                AgentProfile(
                  name = o.optString("name", "Imported Agent"),
                  modelId = o.optString("modelId", "gemini-4-hydrogen"),
                  personality = o.optString("personality", ""),
                  customInstructions = o.optString("customInstructions", ""),
                  wakeWord = o.optString("wakeWord", o.optString("name", "Agent")),
                  voiceName = o.optString("voiceName", "System Default"),
                  voiceSpeed = o.optDouble("voiceSpeed", 1.0),
                  voicePitch = o.optDouble("voicePitch", 1.0),
                ),
              )
            }
          }.onFailure { viewModel.showError("Invalid JSON: ${it.message}") }
          importJsonDialog = false
          importJsonText = ""
        }) { Text("Import") }
      },
      dismissButton = { TextButton(onClick = { importJsonDialog = false }) { Text("Cancel") } },
    )
  }
}

@Composable
private fun AgentEditorDialog(
  initial: AgentProfile,
  providers: List<com.example.data.model.ProviderConfig>,
  skills: List<SkillDefinition>,
  viewModel: CosmicViewModel,
  onDismiss: () -> Unit,
  onSave: (AgentProfile) -> Unit,
) {
  var name by remember { mutableStateOf(initial.name) }
  var wakeWord by remember { mutableStateOf(initial.wakeWord) }
  var selectedProvId by remember { mutableStateOf(initial.providerConfigId) }
  var modelId by remember { mutableStateOf(initial.modelId) }
  var personality by remember { mutableStateOf(initial.personality) }
  var instructions by remember { mutableStateOf(initial.customInstructions) }
  var memory by remember { mutableStateOf(initial.memorySummary) }
  var voiceName by remember { mutableStateOf(initial.voiceName) }
  var voiceLang by remember { mutableStateOf(initial.voiceLanguage) }
  var voiceStyle by remember { mutableStateOf(initial.voiceStyle) }
  var voiceSpeed by remember { mutableDoubleStateOf(initial.voiceSpeed) }
  var voicePitch by remember { mutableDoubleStateOf(initial.voicePitch) }
  val chosenSkills = remember { mutableStateListOf<String>().apply { addAll(initial.skillIds) } }
  val chosenTools = remember { mutableStateListOf<String>().apply { addAll(initial.enabledTools) } }

  val selectedProvider = providers.firstOrNull { it.id == selectedProvId } ?: providers.firstOrNull()
  val providerType = selectedProvider?.resolvedType() ?: ProviderType.COSMIC_CLOUD
  val voiceOptions = remember(providerType) { viewModel.voiceEngine.voicesForProvider(providerType) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(if (initial.id.isBlank()) "Create AI Agent" else "Configure ${initial.name}") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Agent Name") }, singleLine = true)
        OutlinedTextField(value = wakeWord, onValueChange = { wakeWord = it }, label = { Text("Wake Word") }, singleLine = true)

        Text("Bound Provider", style = MaterialTheme.typography.labelLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          items(providers) { p ->
            FilterChip(
              selected = selectedProvId == p.id,
              onClick = {
                selectedProvId = p.id
                modelId = p.selectedModel
              },
              label = { Text(p.displayName) },
            )
          }
        }
        OutlinedTextField(value = modelId, onValueChange = { modelId = it }, label = { Text("Model ID") }, singleLine = true)
        OutlinedTextField(value = personality, onValueChange = { personality = it }, label = { Text("Personality") })
        OutlinedTextField(value = instructions, onValueChange = { instructions = it }, label = { Text("Custom System Instructions") }, minLines = 2)
        OutlinedTextField(value = memory, onValueChange = { memory = it }, label = { Text("Agent Persistent Memory") }, minLines = 2)

        Text("Voice Profile", style = MaterialTheme.typography.labelLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          items(voiceOptions.take(12), key = { it.id }) { v ->
            FilterChip(
              selected = voiceName == v.id || voiceName == v.displayName,
              onClick = {
                voiceName = v.id
                voiceLang = v.locale
              },
              label = { Text(v.displayName.take(20)) },
            )
          }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = voiceLang, onValueChange = { voiceLang = it }, label = { Text("Locale") }, modifier = Modifier.weight(1f))
          OutlinedTextField(value = voiceStyle, onValueChange = { voiceStyle = it }, label = { Text("Style") }, modifier = Modifier.weight(1f))
        }
        Text("Speed: ${String.format("%.2f", voiceSpeed)}x")
        Slider(value = voiceSpeed.toFloat(), onValueChange = { voiceSpeed = it.toDouble() }, valueRange = 0.5f..2.0f)
        Text("Pitch: ${String.format("%.2f", voicePitch)}x")
        Slider(value = voicePitch.toFloat(), onValueChange = { voicePitch = it.toDouble() }, valueRange = 0.5f..1.8f)

        Text("Assigned Skills", style = MaterialTheme.typography.labelLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          items(skills, key = { it.id }) { s ->
            val picked = s.id in chosenSkills
            FilterChip(
              selected = picked,
              onClick = { if (picked) chosenSkills.remove(s.id) else chosenSkills.add(s.id) },
              label = { Text(s.name) },
            )
          }
        }

        Text("Enabled Tools", style = MaterialTheme.typography.labelLarge)
        val allTools = listOf("web_browser", "artifacts", "files", "image_gen", "phone_control")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          items(allTools) { t ->
            val on = t in chosenTools
            FilterChip(
              selected = on,
              onClick = { if (on) chosenTools.remove(t) else chosenTools.add(t) },
              label = { Text(t) },
            )
          }
        }
      }
    },
    confirmButton = {
      Button(onClick = {
        onSave(
          initial.copy(
            name = name.trim().ifBlank { "Agent" },
            wakeWord = wakeWord.trim().ifBlank { name.trim() },
            providerConfigId = selectedProvId,
            providerType = providerType.name,
            modelId = modelId.trim(),
            personality = personality,
            customInstructions = instructions,
            memorySummary = memory,
            voiceName = voiceName,
            voiceLanguage = voiceLang,
            voiceSpeed = voiceSpeed,
            voicePitch = voicePitch,
            voiceStyle = voiceStyle,
            skillIds = chosenSkills.toList(),
            enabledTools = chosenTools.toList(),
          ),
        )
      }) { Text("Save Agent") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectsScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val context = LocalContext.current
  val projects by viewModel.projects.collectAsStateWithLifecycle()
  val agents by viewModel.agents.collectAsStateWithLifecycle()
  val skills by viewModel.skills.collectAsStateWithLifecycle()
  var editing by remember { mutableStateOf<ProjectWorkspace?>(null) }

  val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    val target = editing
    if (uri != null && target != null) {
      val att = DocumentEngine.readAttachmentFromUri(context, uri)
      if (att != null) {
        val appendedNotes = buildString {
          if (target.knowledgeNotes.isNotBlank()) appendLine(target.knowledgeNotes)
          appendLine("\n[File: ${att.label}]")
          append(att.textContent?.take(3000).orEmpty())
        }
        editing = target.copy(
          fileNames = (target.fileNames + att.label).distinct(),
          knowledgeNotes = appendedNotes,
        )
      }
    }
  }

  Scaffold(
    containerColor = Color.Transparent,
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface.copy(alpha = 0.88f)),
        navigationIcon = {
          IconButton(onClick = onOpenDrawer) { Icon(Icons.Default.Menu, contentDescription = "Sidebar", tint = tokens.text) }
        },
        title = { Text("Projects (${projects.size})", color = tokens.text) },
      )
    },
    floatingActionButton = {
      FloatingActionButton(
        onClick = { editing = ProjectWorkspace(name = "New Project", description = "Isolated AI workspace") },
        modifier = Modifier.testTag("create_project_fab"),
      ) {
        Icon(Icons.Default.Add, contentDescription = "Create Project")
      }
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (projects.isEmpty()) {
        item {
          Card(colors = CardDefaults.cardColors(containerColor = tokens.card)) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Text("No Projects Yet", style = MaterialTheme.typography.titleLarge, color = tokens.primary)
              Text(
                "Create isolated Claude-style Projects with dedicated instructions, memory, files, tasks, skills, and chat history.",
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.text,
              )
            }
          }
        }
      }
      items(projects, key = { it.id }) { proj ->
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.card),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Default.Folder, contentDescription = null, tint = tokens.secondary)
              Column(modifier = Modifier.weight(1f)) {
                Text(proj.name, style = MaterialTheme.typography.titleLarge, color = tokens.text)
                Text(proj.description, style = MaterialTheme.typography.bodyMedium, color = tokens.icon)
              }
            }
            Text(
              "Files: ${proj.fileNames.size} • Tasks: ${proj.tasks.size} • Agents: ${proj.assignedAgentIds.size} • Skills: ${proj.assignedSkillIds.size}",
              style = MaterialTheme.typography.labelSmall,
              color = tokens.primary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Button(onClick = { viewModel.openProjectChat(proj) }) {
                Text("Open Project Chat")
              }
              OutlinedButton(onClick = { editing = proj }) {
                Text("Workspace & Files")
              }
              IconButton(onClick = { viewModel.deleteProject(proj.id) }) {
                Icon(Icons.Default.Delete, contentDescription = "Delete project", tint = tokens.quaternary)
              }
            }
          }
        }
      }
    }
  }

  editing?.let { proj ->
    var name by remember(proj.id) { mutableStateOf(proj.name) }
    var desc by remember(proj.id) { mutableStateOf(proj.description) }
    var instructions by remember(proj.id) { mutableStateOf(proj.customInstructions) }
    var memory by remember(proj.id) { mutableStateOf(proj.memorySummary) }
    var knowledge by remember(proj.id) { mutableStateOf(proj.knowledgeNotes) }
    var newTask by remember(proj.id) { mutableStateOf("") }
    val tasks = remember(proj.id) { mutableStateListOf<String>().apply { addAll(proj.tasks) } }
    val pickedAgents = remember(proj.id) { mutableStateListOf<String>().apply { addAll(proj.assignedAgentIds) } }
    val pickedSkills = remember(proj.id) { mutableStateListOf<String>().apply { addAll(proj.assignedSkillIds) } }

    AlertDialog(
      onDismissRequest = { editing = null },
      title = { Text(if (proj.id.isBlank()) "Create Project" else "Edit ${proj.name}") },
      text = {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Project Name") })
          OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") })
          OutlinedTextField(value = instructions, onValueChange = { instructions = it }, label = { Text("Custom Project Instructions") }, minLines = 2)
          OutlinedTextField(value = memory, onValueChange = { memory = it }, label = { Text("Project Memory") }, minLines = 2)
          OutlinedTextField(value = knowledge, onValueChange = { knowledge = it }, label = { Text("Knowledge Base Notes") }, minLines = 3)
          OutlinedButton(onClick = { filePicker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
            Text("Attach File to Project Knowledge (${proj.fileNames.size})")
          }
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = newTask, onValueChange = { newTask = it }, label = { Text("Add Milestone/Task") }, modifier = Modifier.weight(1f))
            IconButton(onClick = { if (newTask.isNotBlank()) { tasks.add(newTask.trim()); newTask = "" } }) {
              Icon(Icons.Default.Add, contentDescription = "Add task")
            }
          }
          tasks.forEachIndexed { idx, t ->
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text("• $t", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
              IconButton(onClick = { tasks.removeAt(idx) }, modifier = Modifier.size(24.dp)) {
                Icon(Icons.Default.Delete, contentDescription = "Remove task", modifier = Modifier.size(16.dp))
              }
            }
          }
          Text("Assigned Agents", style = MaterialTheme.typography.labelLarge)
          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(agents) { a ->
              FilterChip(
                selected = a.id in pickedAgents,
                onClick = { if (a.id in pickedAgents) pickedAgents.remove(a.id) else pickedAgents.add(a.id) },
                label = { Text(a.name) },
              )
            }
          }
          Text("Assigned Skills", style = MaterialTheme.typography.labelLarge)
          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(skills) { s ->
              FilterChip(
                selected = s.id in pickedSkills,
                onClick = { if (s.id in pickedSkills) pickedSkills.remove(s.id) else pickedSkills.add(s.id) },
                label = { Text(s.name) },
              )
            }
          }
        }
      },
      confirmButton = {
        Button(onClick = {
          viewModel.saveProject(
            proj.copy(
              name = name.trim().ifBlank { "Project" },
              description = desc,
              customInstructions = instructions,
              memorySummary = memory,
              knowledgeNotes = knowledge,
              tasks = tasks.toList(),
              assignedAgentIds = pickedAgents.toList(),
              assignedSkillIds = pickedSkills.toList(),
            ),
          )
          editing = null
        }) { Text("Save Project") }
      },
      dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkillsScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val clipboard = LocalClipboardManager.current
  val skills by viewModel.skills.collectAsStateWithLifecycle()
  var editing by remember { mutableStateOf<SkillDefinition?>(null) }
  var importDialog by remember { mutableStateOf(false) }
  var importText by remember { mutableStateOf("") }

  Scaffold(
    containerColor = Color.Transparent,
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface.copy(alpha = 0.88f)),
        navigationIcon = {
          IconButton(onClick = onOpenDrawer) { Icon(Icons.Default.Menu, contentDescription = "Sidebar", tint = tokens.text) }
        },
        title = { Text("Claude-Style Skills (${skills.count { it.enabled }} active)", color = tokens.text) },
        actions = {
          IconButton(onClick = {
            val arr = JSONArray()
            skills.forEach { s ->
              arr.put(
                JSONObject().apply {
                  put("name", s.name)
                  put("description", s.description)
                  put("instructions", s.instructions)
                  put("workflowSteps", s.workflowSteps)
                  put("toolDefinitions", s.toolDefinitions)
                  put("referenceNotes", s.referenceNotes)
                },
              )
            }
            clipboard.setText(AnnotatedString(arr.toString(2)))
            viewModel.showStatus("Exported ${skills.size} Skills JSON to clipboard")
          }) {
            Icon(Icons.Default.Download, contentDescription = "Export Skills JSON", tint = tokens.icon)
          }
          IconButton(onClick = { importDialog = true }) {
            Icon(Icons.Default.Upload, contentDescription = "Import Skills JSON", tint = tokens.icon)
          }
        },
      )
    },
    floatingActionButton = {
      FloatingActionButton(
        onClick = { editing = SkillDefinition(name = "Custom Skill", description = "Custom capability module") },
        modifier = Modifier.testTag("create_skill_fab"),
      ) {
        Icon(Icons.Default.Add, contentDescription = "Create Skill")
      }
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      items(skills, key = { it.id }) { skill ->
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.card),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, if (skill.enabled) tokens.primary.copy(alpha = 0.5f) else tokens.border, RoundedCornerShape(16.dp)),
        ) {
          Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Default.Bolt, contentDescription = null, tint = if (skill.enabled) tokens.primary else tokens.icon)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(skill.name, style = MaterialTheme.typography.titleMedium, color = tokens.text)
              Text(skill.description, style = MaterialTheme.typography.bodySmall, color = tokens.icon)
              if (skill.toolDefinitions.isNotBlank()) {
                Text("Tools: ${skill.toolDefinitions}", style = MaterialTheme.typography.labelSmall, color = tokens.tertiary)
              }
            }
            Switch(
              checked = skill.enabled,
              onCheckedChange = { checked -> viewModel.saveSkill(skill.copy(enabled = checked)) },
            )
            IconButton(onClick = { editing = skill }) {
              Icon(Icons.Default.Edit, contentDescription = "Edit skill", tint = tokens.icon)
            }
            if (!skill.builtIn) {
              IconButton(onClick = { viewModel.deleteSkill(skill.id) }) {
                Icon(Icons.Default.Delete, contentDescription = "Delete skill", tint = tokens.quaternary)
              }
            }
          }
        }
      }
    }
  }

  editing?.let { sk ->
    var name by remember(sk.id) { mutableStateOf(sk.name) }
    var desc by remember(sk.id) { mutableStateOf(sk.description) }
    var instr by remember(sk.id) { mutableStateOf(sk.instructions) }
    var workflow by remember(sk.id) { mutableStateOf(sk.workflowSteps) }
    var tools by remember(sk.id) { mutableStateOf(sk.toolDefinitions) }
    var notes by remember(sk.id) { mutableStateOf(sk.referenceNotes) }

    AlertDialog(
      onDismissRequest = { editing = null },
      title = { Text(if (sk.id.isBlank()) "Create Skill" else "Edit ${sk.name}") },
      text = {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Skill Name") })
          OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") })
          OutlinedTextField(value = instr, onValueChange = { instr = it }, label = { Text("Instructions") }, minLines = 2)
          OutlinedTextField(value = workflow, onValueChange = { workflow = it }, label = { Text("Workflows") }, minLines = 2)
          OutlinedTextField(value = tools, onValueChange = { tools = it }, label = { Text("Tools") })
          OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Reference Notes") }, minLines = 2)
        }
      },
      confirmButton = {
        Button(onClick = {
          viewModel.saveSkill(
            sk.copy(name = name, description = desc, instructions = instr, workflowSteps = workflow, toolDefinitions = tools, referenceNotes = notes),
          )
          editing = null
        }) { Text("Save Skill") }
      },
      dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
    )
  }

  if (importDialog) {
    AlertDialog(
      onDismissRequest = { importDialog = false },
      title = { Text("Import Skills JSON") },
      text = {
        OutlinedTextField(
          value = importText,
          onValueChange = { importText = it },
          placeholder = { Text("Paste Skills JSON array...") },
          minLines = 4,
          modifier = Modifier.fillMaxWidth(),
        )
      },
      confirmButton = {
        Button(onClick = {
          runCatching {
            val arr = JSONArray(importText)
            for (i in 0 until arr.length()) {
              val o = arr.getJSONObject(i)
              viewModel.saveSkill(
                SkillDefinition(
                  name = o.optString("name", "Imported Skill"),
                  description = o.optString("description", ""),
                  instructions = o.optString("instructions", ""),
                  workflowSteps = o.optString("workflowSteps", ""),
                  toolDefinitions = o.optString("toolDefinitions", ""),
                  referenceNotes = o.optString("referenceNotes", ""),
                  enabled = true,
                  builtIn = false,
                ),
              )
            }
          }.onFailure { viewModel.showError("Invalid JSON: ${it.message}") }
          importDialog = false
          importText = ""
        }) { Text("Import") }
      },
      dismissButton = { TextButton(onClick = { importDialog = false }) { Text("Cancel") } },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectorsScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val connectors by viewModel.connectors.collectAsStateWithLifecycle()

  Scaffold(
    containerColor = Color.Transparent,
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface.copy(alpha = 0.88f)),
        navigationIcon = {
          IconButton(onClick = onOpenDrawer) { Icon(Icons.Default.Menu, contentDescription = "Sidebar", tint = tokens.text) }
        },
        title = { Text("Connectors & Integrations", color = tokens.text) },
      )
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      items(connectors, key = { it.id }) { conn ->
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.card),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, if (conn.connected) tokens.tertiary else tokens.border, RoundedCornerShape(16.dp)),
        ) {
          Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Default.Extension, contentDescription = null, tint = if (conn.connected) tokens.tertiary else tokens.icon)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(conn.displayName, style = MaterialTheme.typography.titleMedium, color = tokens.text)
              Text(conn.permissionsSummary, style = MaterialTheme.typography.bodySmall, color = tokens.icon)
              Text("Status: ${conn.lastStatus}", style = MaterialTheme.typography.labelSmall, color = tokens.primary)
            }
            Switch(
              checked = conn.connected,
              onCheckedChange = { next ->
                viewModel.toggleConnector(conn, next, if (next) "Connected" else "Disconnected by user")
              },
            )
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KnowledgeBaseScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val projects by viewModel.projects.collectAsStateWithLifecycle()
  val artifacts by viewModel.artifacts.collectAsStateWithLifecycle()
  val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()

  Scaffold(
    containerColor = Color.Transparent,
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface.copy(alpha = 0.88f)),
        navigationIcon = {
          IconButton(onClick = onOpenDrawer) { Icon(Icons.Default.Menu, contentDescription = "Sidebar", tint = tokens.text) }
        },
        title = { Text("Cosmic Knowledge Base", color = tokens.text) },
      )
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Card(colors = CardDefaults.cardColors(containerColor = tokens.card)) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Default.LibraryBooks, contentDescription = null, tint = tokens.primary)
              Text("Indexed Workspace Knowledge", style = MaterialTheme.typography.titleLarge, color = tokens.text)
            }
            Text(
              "${projects.size} Projects • ${artifacts.size} Saved Artifacts • ${bookmarks.size} Web Sources",
              style = MaterialTheme.typography.bodyMedium,
              color = tokens.icon,
            )
          }
        }
      }
      items(projects, key = { it.id }) { p ->
        Card(colors = CardDefaults.cardColors(containerColor = tokens.surface)) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(p.name, style = MaterialTheme.typography.titleMedium, color = tokens.primary)
            Text(p.memorySummary.ifBlank { p.description }, style = MaterialTheme.typography.bodyMedium, color = tokens.text)
            if (p.knowledgeNotes.isNotBlank()) {
              Text(p.knowledgeNotes.take(280), style = MaterialTheme.typography.bodySmall, color = tokens.icon)
            }
          }
        }
      }
    }
  }
}
