package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AgentProfile
import com.example.data.model.ProjectWorkspace
import com.example.data.model.SkillDefinition
import com.example.files.ExportFileFormat
import com.example.ui.CosmicViewModel
import com.example.ui.theme.LocalCosmicTheme

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AgentsDirectoryScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val agents by viewModel.agents.collectAsStateWithLifecycle()
  val providers by viewModel.providers.collectAsStateWithLifecycle()
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()
  val voiceState by viewModel.voiceEngine.state.collectAsStateWithLifecycle()

  var selectedProviderId by remember(providers) {
    mutableStateOf(providers.firstOrNull { it.active }?.id ?: providers.firstOrNull()?.id.orEmpty())
  }
  val selectedProvider = remember(providers, selectedProviderId) {
    providers.firstOrNull { it.id == selectedProviderId } ?: viewModel.activeProvider()
  }
  val voiceChoices = remember(selectedProvider.providerType) {
    viewModel.voiceEngine.voicesForProvider(selectedProvider.resolvedType())
  }

  var selectedVoice by remember(voiceChoices) {
    mutableStateOf(voiceChoices.firstOrNull() ?: "en-US-Standard")
  }
  var name by remember { mutableStateOf("") }
  var wakeWord by remember { mutableStateOf("") }
  var personality by remember { mutableStateOf("Helpful AI specialist agent.") }

  Scaffold(
    containerColor = tokens.background,
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface),
        navigationIcon = {
          IconButton(onClick = onOpenDrawer) {
            Icon(Icons.Default.Menu, contentDescription = "Open drawer", tint = tokens.text)
          }
        },
        title = {
          Column {
            Text("AI Agents (${agents.size})", color = tokens.text)
            Text("Choose provider • name • voice", style = MaterialTheme.typography.labelSmall, color = tokens.primary)
          }
        },
      )
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.primary.copy(alpha = 0.45f), RoundedCornerShape(16.dp)),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Default.SmartToy, contentDescription = null, tint = tokens.primary)
              Text("Add New Agent", style = MaterialTheme.typography.titleMedium, color = tokens.text)
            }

            Text("1. Select Configured Provider", style = MaterialTheme.typography.labelLarge, color = tokens.primary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              providers.forEach { prov ->
                FilterChip(
                  selected = prov.id == selectedProvider.id,
                  onClick = { selectedProviderId = prov.id },
                  label = {
                    Text(
                      "${prov.displayName} • ${prov.selectedModel}",
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  },
                )
              }
            }

            Text("2. Agent Identity", style = MaterialTheme.typography.labelLarge, color = tokens.primary)
            OutlinedTextField(
              value = name,
              onValueChange = { name = it },
              label = { Text("Agent Name (e.g. Jarvis, Analyst, Priya)") },
              singleLine = true,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("agent_name_input"),
            )
            OutlinedTextField(
              value = wakeWord,
              onValueChange = { wakeWord = it },
              label = { Text("Agent Nickname / Wake Word (wakes only when switched)") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
              value = personality,
              onValueChange = { personality = it },
              label = { Text("Role & Personality") },
              modifier = Modifier.fillMaxWidth(),
            )

            Text("3. Select Agent Voice", style = MaterialTheme.typography.labelLarge, color = tokens.primary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              voiceChoices.forEach { voice ->
                FilterChip(
                  selected = selectedVoice == voice,
                  onClick = { selectedVoice = voice },
                  label = { Text(voice, maxLines = 1) },
                )
              }
            }

            voiceState.lastError?.let { err ->
              Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            if (voiceState.speaking) {
              Text("Playing voice preview ($selectedVoice)...", style = MaterialTheme.typography.labelSmall, color = tokens.tertiary)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
              OutlinedButton(
                onClick = {
                  val sampleAgent = AgentProfile(
                    name = name.ifBlank { "Preview" },
                    voiceName = selectedVoice,
                  )
                  viewModel.voiceEngine.speakForAgent(
                    "Hello, I am ${sampleAgent.name} using the $selectedVoice voice.",
                    sampleAgent,
                  )
                },
                modifier = Modifier.weight(1f),
              ) {
                Icon(Icons.Default.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Preview Voice", maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
              Button(
                onClick = {
                  val cleanName = name.trim()
                  if (cleanName.isNotBlank()) {
                    viewModel.saveAgent(
                      AgentProfile(
                        name = cleanName,
                        wakeWord = wakeWord.trim().ifBlank { cleanName },
                        personality = personality.trim().ifBlank { "Helpful AI specialist agent." },
                        providerConfigId = selectedProvider.id,
                        providerType = selectedProvider.providerType,
                        modelId = selectedProvider.selectedModel,
                        voiceName = selectedVoice,
                      ),
                    )
                    name = ""
                    wakeWord = ""
                  }
                },
                enabled = name.isNotBlank(),
                modifier = Modifier
                  .weight(1f)
                  .testTag("save_agent_button"),
              ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add Agent", maxLines = 1)
              }
            }
          }
        }
      }

      items(agents, key = { it.id }) { ag ->
        val isCurrent = ag.id == prefs.activeAgentId
        val matchedProv = providers.firstOrNull { it.id == ag.providerConfigId }
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, if (isCurrent) tokens.primary else tokens.border, RoundedCornerShape(14.dp))
            .clickable { viewModel.selectAgent(ag.id) },
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = if (isCurrent) tokens.primary else tokens.icon)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(ag.name, style = MaterialTheme.typography.titleSmall, color = tokens.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
              Text(
                "${matchedProv?.displayName ?: ag.providerType} • ${ag.modelId} • Voice: ${ag.voiceName}",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(ag.personality, style = MaterialTheme.typography.bodySmall, color = tokens.icon, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = { viewModel.voiceEngine.speakForAgent("Hello, I am ${ag.name}, speaking with ${ag.voiceName}.", ag) }) {
              Icon(Icons.Default.VolumeUp, contentDescription = "Preview Voice", tint = tokens.tertiary)
            }
            if (agents.size > 1) {
              IconButton(onClick = { viewModel.deleteAgent(ag.id) }) {
                Icon(Icons.Default.Delete, contentDescription = "Delete Agent", tint = tokens.quaternary)
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectsDirectoryScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val projects by viewModel.projects.collectAsStateWithLifecycle()
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()

  var title by remember { mutableStateOf("") }
  var instruction by remember { mutableStateOf("") }

  Scaffold(
    containerColor = tokens.background,
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface),
        navigationIcon = {
          IconButton(onClick = onOpenDrawer) {
            Icon(Icons.Default.Menu, contentDescription = "Open drawer", tint = tokens.text)
          }
        },
        title = { Text("Project Workspaces", color = tokens.text) },
      )
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(16.dp)),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("New Workspace", style = MaterialTheme.typography.titleMedium, color = tokens.text)
            OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Workspace Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = instruction, onValueChange = { instruction = it }, label = { Text("Workspace System Prompt") }, modifier = Modifier.fillMaxWidth())
            Button(
              onClick = {
                if (title.isNotBlank()) {
                  viewModel.saveProject(ProjectWorkspace(name = title.trim(), systemInstruction = instruction.trim()))
                  title = ""
                  instruction = ""
                }
              },
              modifier = Modifier.fillMaxWidth(),
            ) { Text("Create Workspace") }
          }
        }
      }

      items(projects, key = { it.id }) { proj ->
        val active = proj.id == prefs.activeProjectId
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, if (active) tokens.primary else tokens.border, RoundedCornerShape(14.dp))
            .clickable { viewModel.selectProject(proj.id) },
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(proj.name, style = MaterialTheme.typography.titleSmall, color = if (active) tokens.primary else tokens.text)
            Text(proj.systemInstruction, style = MaterialTheme.typography.bodySmall, color = tokens.icon)
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkillsDirectoryScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val skills by viewModel.skills.collectAsStateWithLifecycle()

  var skillName by remember { mutableStateOf("") }
  var skillRule by remember { mutableStateOf("") }

  Scaffold(
    containerColor = tokens.background,
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface),
        navigationIcon = {
          IconButton(onClick = onOpenDrawer) {
            Icon(Icons.Default.Menu, contentDescription = "Open drawer", tint = tokens.text)
          }
        },
        title = { Text("Modular AI Skills", color = tokens.text) },
      )
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(16.dp)),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Add Custom Skill", style = MaterialTheme.typography.titleMedium, color = tokens.text)
            OutlinedTextField(value = skillName, onValueChange = { skillName = it }, label = { Text("Skill Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = skillRule, onValueChange = { skillRule = it }, label = { Text("Prompt Directive") }, modifier = Modifier.fillMaxWidth())
            Button(
              onClick = {
                if (skillName.isNotBlank()) {
                  viewModel.saveSkill(SkillDefinition(name = skillName.trim(), summary = skillRule.trim(), promptTemplate = skillRule.trim()))
                  skillName = ""
                  skillRule = ""
                }
              },
              modifier = Modifier.fillMaxWidth(),
            ) { Text("Add Skill") }
          }
        }
      }

      items(skills, key = { it.id }) { sk ->
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(14.dp)),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(sk.name, style = MaterialTheme.typography.titleSmall, color = tokens.text)
              Text(sk.summary, style = MaterialTheme.typography.bodySmall, color = tokens.icon)
            }
            Switch(checked = sk.enabled, onCheckedChange = { viewModel.toggleSkill(sk.id) })
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesVaultScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val files by viewModel.generatedFiles.collectAsStateWithLifecycle()

  var title by remember { mutableStateOf("cosmic_note") }
  var body by remember { mutableStateOf("") }

  Scaffold(
    containerColor = tokens.background,
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface),
        navigationIcon = {
          IconButton(onClick = onOpenDrawer) {
            Icon(Icons.Default.Menu, contentDescription = "Open drawer", tint = tokens.text)
          }
        },
        title = { Text("Files & Exports", color = tokens.text) },
      )
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(16.dp)),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Generate File", style = MaterialTheme.typography.titleMedium, color = tokens.text)
            OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("File Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Content") }, minLines = 3, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
              OutlinedButton(onClick = { viewModel.exportDocument(title, body, ExportFileFormat.MARKDOWN) }, modifier = Modifier.weight(1f)) {
                Text(".MD")
              }
              OutlinedButton(onClick = { viewModel.exportDocument(title, body, ExportFileFormat.TEXT) }, modifier = Modifier.weight(1f)) {
                Text(".TXT")
              }
              OutlinedButton(onClick = { viewModel.exportDocument(title, body, ExportFileFormat.CSV) }, modifier = Modifier.weight(1f)) {
                Text(".CSV")
              }
            }
          }
        }
      }

      items(files, key = { it.id }) { rec ->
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
            Column(modifier = Modifier.weight(1f)) {
              Text(rec.fileName, style = MaterialTheme.typography.titleSmall, color = tokens.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
              Text("${rec.formatLabel} • ${rec.sizeBytes} bytes", style = MaterialTheme.typography.bodySmall, color = tokens.icon)
            }
            IconButton(onClick = { viewModel.shareExport(rec) }) {
              Icon(Icons.Default.Share, contentDescription = "Share file", tint = tokens.primary)
            }
            IconButton(onClick = { viewModel.deleteExport(rec) }) {
              Icon(Icons.Default.Delete, contentDescription = "Delete file", tint = tokens.quaternary)
            }
          }
        }
      }
    }
  }
}
