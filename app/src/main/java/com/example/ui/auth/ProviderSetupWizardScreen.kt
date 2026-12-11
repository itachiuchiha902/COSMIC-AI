package com.example.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Storage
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
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.LocalCosmicRepository
import com.example.data.model.DatabaseConfig
import com.example.data.model.DatabaseType
import com.example.data.model.ProviderConfig
import com.example.data.model.ProviderType
import com.example.ui.CosmicViewModel
import com.example.ui.theme.LocalCosmicTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProviderSetupWizardScreen(
  viewModel: CosmicViewModel,
  initialTab: Int = 0,
  onClose: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val providers by viewModel.providers.collectAsStateWithLifecycle()
  val databases by viewModel.databases.collectAsStateWithLifecycle()
  val scope = rememberCoroutineScope()

  var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }

  // AI Provider Form
  var pType by remember { mutableStateOf(ProviderType.GPT6_ASTRA) }
  var pName by remember { mutableStateOf(ProviderType.GPT6_ASTRA.label) }
  var pBaseUrl by remember { mutableStateOf(ProviderType.GPT6_ASTRA.defaultBaseUrl) }
  var pModel by remember { mutableStateOf(ProviderType.GPT6_ASTRA.defaultModels.first()) }
  var pKey by remember { mutableStateOf("") }
  var createAgent by remember { mutableStateOf(true) }
  var pTestMsg by remember { mutableStateOf<String?>(null) }

  // Database Storage Form
  var dbType by remember { mutableStateOf(DatabaseType.SUPABASE) }
  var dbName by remember { mutableStateOf("Supabase Cloud Sync") }
  var dbUrl by remember { mutableStateOf(DatabaseType.SUPABASE.defaultEndpoint) }
  var dbTable by remember { mutableStateOf(DatabaseType.SUPABASE.defaultTable) }
  var dbKey by remember { mutableStateOf("") }
  var dbAutoSync by remember { mutableStateOf(true) }
  var dbTestMsg by remember { mutableStateOf<String?>(null) }

  var editKeyProvider by remember { mutableStateOf<ProviderConfig?>(null) }
  var editKeyDraft by remember { mutableStateOf("") }
  var editKeyStatus by remember { mutableStateOf<String?>(null) }

  Scaffold(
    containerColor = tokens.background,
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.background),
        navigationIcon = {
          IconButton(onClick = onClose, modifier = Modifier.testTag("close_setup_hub")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = tokens.text)
          }
        },
        title = {
          Text("AI Providers & Storage", color = tokens.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
      )
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
    ) {
      TabRow(selectedTabIndex = selectedTab, containerColor = tokens.surface) {
        Tab(
          selected = selectedTab == 0,
          onClick = { selectedTab = 0 },
          text = { Text("AI Providers", maxLines = 1) },
          icon = { Icon(Icons.Default.Key, contentDescription = null) },
        )
        Tab(
          selected = selectedTab == 1,
          onClick = { selectedTab = 1 },
          text = { Text("Databases & RAM", maxLines = 1) },
          icon = { Icon(Icons.Default.Storage, contentDescription = null) },
        )
      }

      if (selectedTab == 0) {
        LazyColumn(
          modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          item {
            Card(
              colors = CardDefaults.cardColors(containerColor = tokens.surface),
              modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.border, RoundedCornerShape(16.dp)),
            ) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Add AI Model Provider", style = MaterialTheme.typography.titleMedium, color = tokens.text)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  ProviderType.entries.forEach { t ->
                    FilterChip(
                      selected = pType == t,
                      onClick = {
                        pType = t
                        pName = t.label
                        pBaseUrl = t.defaultBaseUrl
                        pModel = t.defaultModels.first()
                        pTestMsg = null
                      },
                      label = { Text(t.label, maxLines = 1) },
                    )
                  }
                }
                if (pType == ProviderType.GEMINI && viewModel.requiresFirebaseNotice) {
                  Text(
                    "Note: Built-in Cloud Gemini via Firebase is unavailable because Firebase setup was declined. You can paste your own Gemini API key below or keep LEGEND active with zero API keys.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.tertiary,
                  )
                } else if (pType == ProviderType.GPT6_ASTRA || pType == ProviderType.LOCAL_GGUF) {
                  Text(
                    if (pType == ProviderType.GPT6_ASTRA) {
                      "Zero API key required — uses built-in LEGEND (or supply an optional OpenAI-compatible HTTPS URL + key)."
                    } else {
                      "Runs against a local OpenAI-compatible GGUF / Ollama endpoint (default http://127.0.0.1:11434/v1) with no cloud key required."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.tertiary,
                  )
                }
                OutlinedTextField(
                  value = pName,
                  onValueChange = { pName = it },
                  label = { Text("Display Name") },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                  value = pBaseUrl,
                  onValueChange = { pBaseUrl = it },
                  label = { Text("API Base URL") },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                  value = pModel,
                  onValueChange = { pModel = it },
                  label = { Text("Model ID") },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                  value = pKey,
                  onValueChange = { pKey = it },
                  label = {
                    Text(
                      if (pType == ProviderType.GPT6_ASTRA || pType == ProviderType.LOCAL_GGUF) {
                        "API Key (Optional)"
                      } else {
                        "API Key"
                      },
                    )
                  },
                  visualTransformation = PasswordVisualTransformation(),
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth(),
                )
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text("Create companion Agent automatically", color = tokens.text, modifier = Modifier.weight(1f))
                  Switch(checked = createAgent, onCheckedChange = { createAgent = it })
                }
                pTestMsg?.let { msg ->
                  Text(msg, style = MaterialTheme.typography.bodySmall, color = tokens.primary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                  OutlinedButton(
                    onClick = {
                      pTestMsg = "Testing connection..."
                      scope.launch {
                        val res = viewModel.testProviderConnection(pType, pKey, pBaseUrl, pModel)
                        pTestMsg = res.fold(
                          onSuccess = { "OK: $it" },
                          onFailure = { "Error: ${it.message}" },
                        )
                      }
                    },
                    modifier = Modifier.weight(1f),
                  ) { Text("Test API", maxLines = 1) }

                  Button(
                    onClick = {
                      viewModel.saveProviderWithKey(
                        config = ProviderConfig(
                          displayName = pName.ifBlank { pType.label },
                          providerType = pType.name,
                          baseUrl = pBaseUrl.ifBlank { pType.defaultBaseUrl },
                          selectedModel = pModel.ifBlank { pType.defaultModels.first() },
                          active = true,
                        ),
                        apiKey = pKey,
                        createCompanionAgent = createAgent,
                      )
                      pKey = ""
                    },
                    modifier = Modifier.weight(1f),
                  ) { Text("Save Provider", maxLines = 1) }
                }
              }
            }
          }

          item {
            Text("Configured Providers", style = MaterialTheme.typography.titleMedium, color = tokens.text)
          }

          items(providers, key = { it.id }) { prov ->
            val hasKey = viewModel.hasApiKey(prov.id)
            Card(
              colors = CardDefaults.cardColors(
                containerColor = if (prov.active) tokens.primary.copy(alpha = 0.14f) else tokens.surface,
              ),
              modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, if (prov.active) tokens.primary else tokens.border, RoundedCornerShape(14.dp))
                .clickable { viewModel.activateProvider(prov.id) },
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  Icons.Default.CheckCircle,
                  contentDescription = null,
                  tint = if (prov.active) tokens.primary else tokens.icon,
                )
                  Column(modifier = Modifier.weight(1f)) {
                    val pTypeResolved = prov.resolvedType()
                    val statusTag = when {
                      hasKey -> "Key Saved (Online Cloud)"
                      pTypeResolved == ProviderType.GPT6_ASTRA -> "Built-In LEGEND (Zero Key)"
                      pTypeResolved == ProviderType.LOCAL_GGUF -> "Local GGUF Server (Zero Key)"
                      else -> "No Key (Online Web / Offline)"
                    }
                    Text(prov.displayName, style = MaterialTheme.typography.titleSmall, color = tokens.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                      "${pTypeResolved.label} • ${prov.selectedModel} • $statusTag",
                      style = MaterialTheme.typography.bodySmall,
                      color = tokens.icon,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  TextButton(
                    onClick = {
                      editKeyProvider = prov
                      editKeyDraft = ""
                      editKeyStatus = null
                    },
                    modifier = Modifier.testTag("edit_key_${prov.id}"),
                  ) {
                    Text(if (hasKey) "Edit Key" else "Add Key", maxLines = 1)
                  }
                  if (providers.size > 1) {
                    IconButton(onClick = { viewModel.removeProvider(prov.id) }) {
                      Icon(Icons.Default.Delete, contentDescription = "Remove provider", tint = tokens.quaternary)
                    }
                  }
                }
              }
            }
          }
        } else {
        LazyColumn(
          modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          item {
            Card(
              colors = CardDefaults.cardColors(containerColor = tokens.surface),
              modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, tokens.border, RoundedCornerShape(16.dp)),
            ) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  Icon(Icons.Default.Memory, contentDescription = null, tint = tokens.tertiary)
                  Text("Connect Storage or Run on Mobile RAM", style = MaterialTheme.typography.titleMedium, color = tokens.text)
                }
                Text(
                  "Mobile Storage + RAM works automatically with zero cloud required. Connect Supabase or any custom REST database API whenever you want cloud sync.",
                  style = MaterialTheme.typography.bodySmall,
                  color = tokens.icon,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  DatabaseType.entries.forEach { dt ->
                    FilterChip(
                      selected = dbType == dt,
                      onClick = {
                        dbType = dt
                        dbName = dt.label
                        dbUrl = dt.defaultEndpoint
                        dbTable = dt.defaultTable
                        dbTestMsg = null
                      },
                      label = { Text(dt.label, maxLines = 1) },
                    )
                  }
                }
                OutlinedTextField(
                  value = dbName,
                  onValueChange = { dbName = it },
                  label = { Text("Storage Name") },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth(),
                )
                if (dbType != DatabaseType.LOCAL_MOBILE) {
                  OutlinedTextField(
                    value = dbUrl,
                    onValueChange = { dbUrl = it },
                    label = { Text(if (dbType == DatabaseType.SUPABASE) "Supabase Project URL" else "Database REST Endpoint URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                  )
                  OutlinedTextField(
                    value = dbTable,
                    onValueChange = { dbTable = it },
                    label = { Text("Table / Collection Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                  )
                  OutlinedTextField(
                    value = dbKey,
                    onValueChange = { dbKey = it },
                    label = { Text(if (dbType == DatabaseType.SUPABASE) "Supabase Anon / Service Key" else "Bearer API Key") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                  )
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
                    Text("Auto-sync workspace snapshots", color = tokens.text, modifier = Modifier.weight(1f))
                    Switch(checked = dbAutoSync, onCheckedChange = { dbAutoSync = it })
                  }
                }
                dbTestMsg?.let { msg ->
                  Text(msg, style = MaterialTheme.typography.bodySmall, color = tokens.tertiary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                  OutlinedButton(
                    onClick = {
                      dbTestMsg = "Testing storage..."
                      scope.launch {
                        val res = viewModel.testDatabaseConnection(dbType, dbUrl, dbTable, dbKey)
                        dbTestMsg = res.fold(onSuccess = { it }, onFailure = { "Error: ${it.message}" })
                      }
                    },
                    modifier = Modifier.weight(1f),
                  ) { Text("Test DB", maxLines = 1) }

                  Button(
                    onClick = {
                      viewModel.saveDatabaseWithKey(
                        config = DatabaseConfig(
                          displayName = dbName.ifBlank { dbType.label },
                          databaseType = dbType.name,
                          endpointUrl = dbUrl,
                          tableName = dbTable,
                          active = true,
                          autoSync = dbAutoSync,
                        ),
                        apiKey = dbKey,
                      )
                      dbKey = ""
                    },
                    modifier = Modifier.weight(1f),
                  ) { Text("Save Storage", maxLines = 1) }
                }
              }
            }
          }

          item {
            Text("Configured Storage Targets", style = MaterialTheme.typography.titleMedium, color = tokens.text)
          }

          items(databases, key = { it.id }) { db ->
            Card(
              colors = CardDefaults.cardColors(
                containerColor = if (db.active) tokens.tertiary.copy(alpha = 0.14f) else tokens.surface,
              ),
              modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, if (db.active) tokens.tertiary else tokens.border, RoundedCornerShape(14.dp))
                .clickable { viewModel.activateDatabase(db.id) },
            ) {
              Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(
                    if (db.resolvedType() == DatabaseType.LOCAL_MOBILE) Icons.Default.Memory else Icons.Default.CloudSync,
                    contentDescription = null,
                    tint = if (db.active) tokens.tertiary else tokens.icon,
                  )
                  Spacer(Modifier.width(8.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(db.displayName, style = MaterialTheme.typography.titleSmall, color = tokens.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                      "${db.resolvedType().label} • ${db.resolvedStatus().label}",
                      style = MaterialTheme.typography.bodySmall,
                      color = tokens.icon,
                    )
                  }
                  if (db.id != LocalCosmicRepository.DEFAULT_LOCAL_DB_ID) {
                    IconButton(onClick = { viewModel.removeDatabase(db.id) }) {
                      Icon(Icons.Default.Delete, contentDescription = "Remove DB", tint = tokens.quaternary)
                    }
                  }
                }
                if (db.resolvedType() != DatabaseType.LOCAL_MOBILE) {
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { viewModel.syncDatabaseNow(db) }) { Text("Push Snapshot") }
                    TextButton(onClick = { viewModel.pullDatabaseSnapshot(db) }) { Text("Pull Snapshot") }
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  if (editKeyProvider != null) {
    val target = editKeyProvider!!
    androidx.compose.material3.AlertDialog(
      onDismissRequest = { editKeyProvider = null },
      title = { Text("API Key for ${target.displayName}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            "Model: ${target.selectedModel} (${target.resolvedType().label})",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.icon,
          )
          OutlinedTextField(
            value = editKeyDraft,
            onValueChange = { editKeyDraft = it },
            label = { Text("Paste API Key") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          editKeyStatus?.let { st ->
            Text(st, style = MaterialTheme.typography.bodySmall, color = tokens.primary)
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            if (editKeyDraft.isNotBlank()) {
              viewModel.saveProviderWithKey(
                config = target.copy(active = true),
                apiKey = editKeyDraft,
                createCompanionAgent = false,
              )
              editKeyProvider = null
            }
          },
        ) { Text("Save Key") }
      },
      dismissButton = {
        Row {
          TextButton(
            onClick = {
              editKeyStatus = "Testing..."
              scope.launch {
                val res = viewModel.testProviderConnection(
                  target.resolvedType(),
                  editKeyDraft,
                  target.baseUrl,
                  target.selectedModel,
                )
                editKeyStatus = res.fold(onSuccess = { "OK: $it" }, onFailure = { "Error: ${it.message}" })
              }
            },
          ) { Text("Test") }
          TextButton(onClick = { editKeyProvider = null }) { Text("Cancel") }
        }
      },
    )
  }
}
