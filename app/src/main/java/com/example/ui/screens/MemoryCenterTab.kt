package com.example.ui.screens

import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.brain.db.MemoryEntity
import com.example.ui.CosmicViewModel
import com.example.ui.theme.LocalCosmicTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MemoryCenterTab(viewModel: CosmicViewModel) {
  val tokens = LocalCosmicTheme.current
  val profile by viewModel.adaptiveProfile.collectAsStateWithLifecycle()
  val allMemories by viewModel.brainMemories.collectAsStateWithLifecycle()
  val searchResults by viewModel.memorySearchResults.collectAsStateWithLifecycle()
  val convMemories by viewModel.conversationMemories.collectAsStateWithLifecycle()
  val projectMemories by viewModel.projectMemories.collectAsStateWithLifecycle()
  val prefs by viewModel.preferences.collectAsStateWithLifecycle()

  var searchQuery by remember { mutableStateOf("") }
  var scopeFilter by remember { mutableStateOf("ALL") }
  var currentPage by remember { mutableIntStateOf(0) }
  var newMemoryText by remember { mutableStateOf("") }
  var newMemoryPriority by remember { mutableIntStateOf(3) }
  var editingMemory by remember { mutableStateOf<MemoryEntity?>(null) }
  var confirmClearLongTerm by remember { mutableStateOf(false) }

  val displayedMemories = remember(allMemories, searchResults, scopeFilter, currentPage) {
    val base = searchResults ?: allMemories.filter {
      scopeFilter == "ALL" || it.scope.equals(scopeFilter, ignoreCase = true)
    }
    if (searchResults != null) base
    else base.drop(currentPage * 20).take(20)
  }

  val currentChatSummary = remember(convMemories, prefs.activeSessionId) {
    convMemories.firstOrNull { it.sessionId == prefs.activeSessionId }
  }
  val habits = remember(profile.workingHabitsJson) {
    viewModel.astraBrain.adaptiveEngine.parseStringList(profile.workingHabitsJson)
  }
  val corrections = remember(profile.correctionRulesJson) {
    viewModel.astraBrain.adaptiveEngine.parseStringList(profile.correctionRulesJson)
  }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .navigationBarsPadding(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // 1. Master Controls (Shared Brain Across Agents + Adaptive Learning + Memory On/Off)
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = tokens.surface),
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, tokens.primary.copy(alpha = 0.45f), RoundedCornerShape(18.dp)),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.Psychology, contentDescription = null, tint = tokens.primary)
            Text("Shared Brain & Adaptive Intelligence", style = MaterialTheme.typography.titleMedium, color = tokens.text)
          }
          ToggleSettingRow(
            title = "Full-History Memory System",
            subtitle = "Store & retrieve cross-chat facts, chat summaries, and isolated project workspaces.",
            checked = profile.memorySystemEnabled,
            testTag = "memory_master_switch",
            onCheckedChange = { viewModel.updateAdaptivePreferences(memorySystemEnabled = it) },
          )
          ToggleSettingRow(
            title = "Cross-Agent & Provider Shared Brain",
            subtitle = "Share task handoffs, chat history & ongoing goals when switching between built-in LEGEND agents and dedicated provider agents.",
            checked = profile.crossAgentMemorySharingEnabled,
            testTag = "memory_cross_agent_switch",
            onCheckedChange = { viewModel.updateAdaptivePreferences(crossAgentSharingEnabled = it) },
          )
          ToggleSettingRow(
            title = "Adaptive Style & Correction Learning",
            subtitle = "Learn tone, repeated workflows, and mistake-avoidance rules from real feedback without altering locked preferences silently.",
            checked = profile.adaptiveLearningEnabled,
            testTag = "memory_adaptive_switch",
            onCheckedChange = { viewModel.updateAdaptivePreferences(adaptiveLearningEnabled = it) },
          )
        }
      }
    }

    // 2. Adaptive Style Preferences, Habits & Corrections
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = tokens.surface),
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Adaptive Style & Learned Rules", style = MaterialTheme.typography.titleMedium, color = tokens.text)
          Text("Language: ${profile.preferredLanguage} • Detail: ${profile.detailLevel}", style = MaterialTheme.typography.labelMedium, color = tokens.primary)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Auto", "English", "Hinglish", "Hindi").forEach { lang ->
              FilterChip(
                selected = profile.preferredLanguage == lang,
                onClick = { viewModel.updateAdaptivePreferences(language = lang) },
                label = { Text(lang) },
              )
            }
          }
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Concise", "Balanced", "Detailed").forEach { det ->
              FilterChip(
                selected = profile.detailLevel == det,
                onClick = { viewModel.updateAdaptivePreferences(detailLevel = det) },
                label = { Text(det) },
              )
            }
          }
          if (profile.temporaryInstruction.isNotBlank()) {
            Surface(
              color = tokens.tertiary.copy(alpha = 0.14f),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  "Temp instruction: ${profile.temporaryInstruction}",
                  style = MaterialTheme.typography.bodySmall,
                  color = tokens.text,
                  modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { viewModel.updateAdaptivePreferences(clearTemporaryInstruction = true) }) {
                  Text("Clear")
                }
              }
            }
          }
          if (habits.isNotEmpty()) {
            Text("Observed Workflows: ${habits.joinToString(" • ")}", style = MaterialTheme.typography.bodySmall, color = tokens.icon)
          }
          if (corrections.isNotEmpty()) {
            HorizontalDivider(color = tokens.border)
            Text("Learned Mistake-Avoidance Rules (${corrections.size})", style = MaterialTheme.typography.labelMedium, color = tokens.tertiary)
            corrections.take(4).forEach { rule ->
              Text("• $rule", style = MaterialTheme.typography.bodySmall, color = tokens.text)
            }
          }
        }
      }
    }

    // 3. Current Chat Summary + Strictly Isolated Project Memory
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = tokens.surface),
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Default.Folder, contentDescription = null, tint = tokens.secondary)
              Text("Chat & Isolated Project Memory", style = MaterialTheme.typography.titleMedium, color = tokens.text)
            }
            OutlinedButton(
              onClick = { viewModel.clearCurrentChatMemory() },
              modifier = Modifier.testTag("clear_current_chat_mem_btn"),
            ) {
              Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Clear Chat")
            }
          }
          Text(
            currentChatSummary?.rollingSummary?.ifBlank { null }
              ?: "Current chat rolling summary will build automatically as you talk.",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.icon,
          )
          if (projectMemories.isNotEmpty()) {
            HorizontalDivider(color = tokens.border)
            Text("Isolated Project Memories (${projectMemories.size})", style = MaterialTheme.typography.labelLarge, color = tokens.primary)
            projectMemories.forEach { pm ->
              Surface(
                color = tokens.background,
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, tokens.border),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.padding(10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text("${pm.projectName} (${pm.lastAgentName})", style = MaterialTheme.typography.titleSmall, color = tokens.text)
                    Text(
                      pm.nextSteps.ifBlank { pm.objective }.ifBlank { "Isolated project context active" },
                      style = MaterialTheme.typography.bodySmall,
                      color = tokens.icon,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  IconButton(onClick = { viewModel.deleteProjectMemory(pm.projectId) }) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete project memory", tint = tokens.quaternary)
                  }
                }
              }
            }
          }
        }
      }
    }

    // 4. Memory Search, Scope Filter, Add & Clear All
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = tokens.surface),
        modifier = Modifier
          .fillMaxWidth()
          .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Default.Memory, contentDescription = null, tint = tokens.primary)
              Text("Memory Vault (${allMemories.size})", style = MaterialTheme.typography.titleMedium, color = tokens.text)
            }
            TextButton(onClick = { confirmClearLongTerm = true }) {
              Text("Clear Global", color = tokens.quaternary)
            }
          }
          OutlinedTextField(
            value = searchQuery,
            onValueChange = {
              searchQuery = it
              currentPage = 0
              viewModel.searchMemories(it, scopeFilter, 0)
            },
            label = { Text("Search Memories (Vector + Keyword)") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("memory_search_input"),
          )
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("ALL", "PERSONAL", "CROSS_AGENT_HANDOFF", "PROJECT", "CORRECTION", "WORKFLOW").forEach { sc ->
              FilterChip(
                selected = scopeFilter == sc,
                onClick = {
                  scopeFilter = sc
                  currentPage = 0
                  viewModel.searchMemories(searchQuery, sc, 0)
                },
                label = { Text(sc.replace("_", " ").take(14), style = MaterialTheme.typography.labelSmall) },
              )
            }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
              value = newMemoryText,
              onValueChange = { newMemoryText = it },
              label = { Text("Add Personal Fact or Rule") },
              singleLine = true,
              modifier = Modifier.weight(1f).testTag("memory_center_add_input"),
            )
            Button(
              onClick = {
                viewModel.addBrainMemory(newMemoryText, importance = newMemoryPriority)
                newMemoryText = ""
              },
              enabled = newMemoryText.isNotBlank(),
              modifier = Modifier.minimumInteractiveComponentSize().testTag("memory_center_add_btn"),
            ) {
              Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Save")
            }
          }
        }
      }
    }

    items(displayedMemories, key = { it.id }) { mem ->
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
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(mem.summary, style = MaterialTheme.typography.bodyMedium, color = tokens.text)
            Text(
              "${mem.scope} • ${mem.sourceAgentName} • Priority ${mem.importance}/5" +
                if (mem.projectId.isNotBlank()) " • Project Scoped" else "",
              style = MaterialTheme.typography.labelSmall,
              color = tokens.primary,
            )
          }
          IconButton(
            onClick = { editingMemory = mem },
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(Icons.Default.Edit, contentDescription = "Edit memory", tint = tokens.primary)
          }
          IconButton(
            onClick = { viewModel.deleteBrainMemory(mem.id) },
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(Icons.Default.Delete, contentDescription = "Delete memory", tint = tokens.quaternary)
          }
        }
      }
    }

    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        OutlinedButton(
          onClick = {
            if (currentPage > 0) {
              currentPage -= 1
              viewModel.searchMemories(searchQuery, scopeFilter, currentPage)
            }
          },
          enabled = currentPage > 0,
        ) { Text("Previous Page") }
        Text("Page ${currentPage + 1}", style = MaterialTheme.typography.labelMedium, color = tokens.icon)
        OutlinedButton(
          onClick = {
            currentPage += 1
            viewModel.searchMemories(searchQuery, scopeFilter, currentPage)
          },
          enabled = displayedMemories.size >= 20,
        ) { Text("Next Page") }
      }
      Spacer(Modifier.height(16.dp))
    }
  }

  editingMemory?.let { target ->
    var draftSummary by remember(target.id) { mutableStateOf(target.summary) }
    var draftDetail by remember(target.id) { mutableStateOf(target.detail) }
    var draftImportance by remember(target.id) { mutableIntStateOf(target.importance) }
    AlertDialog(
      onDismissRequest = { editingMemory = null },
      title = { Text("Edit Memory") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = draftSummary, onValueChange = { draftSummary = it }, label = { Text("Summary") }, modifier = Modifier.fillMaxWidth())
          OutlinedTextField(value = draftDetail, onValueChange = { draftDetail = it }, label = { Text("Detail") }, modifier = Modifier.fillMaxWidth())
          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            (1..5).forEach { lvl ->
              FilterChip(selected = draftImportance == lvl, onClick = { draftImportance = lvl }, label = { Text("$lvl") })
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.editBrainMemory(target.id, draftSummary, draftDetail, draftImportance)
            editingMemory = null
          },
        ) { Text("Save") }
      },
      dismissButton = {
        TextButton(onClick = { editingMemory = null }) { Text("Cancel") }
      },
    )
  }

  if (confirmClearLongTerm) {
    AlertDialog(
      onDismissRequest = { confirmClearLongTerm = false },
      title = { Text("Clear Global Long-Term Memory?") },
      text = { Text("This deletes global personal, workflow, and cross-agent handoff memories from Room storage. Isolated project workspaces remain intact.") },
      confirmButton = {
        Button(
          onClick = {
            viewModel.clearLongTermMemory()
            confirmClearLongTerm = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = tokens.quaternary),
        ) { Text("Delete Global Memory") }
      },
      dismissButton = {
        TextButton(onClick = { confirmClearLongTerm = false }) { Text("Cancel") }
      },
    )
  }
}

@Composable
private fun ToggleSettingRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  testTag: String,
  onCheckedChange: (Boolean) -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
      Text(title, style = MaterialTheme.typography.titleSmall, color = tokens.text)
      Text(subtitle, style = MaterialTheme.typography.bodySmall, color = tokens.icon)
    }
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = Modifier.testTag(testTag),
    )
  }
}
