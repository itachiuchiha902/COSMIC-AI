package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AgentProfile
import com.example.data.model.BuiltInCatalog
import com.example.data.model.ConnectorKind
import com.example.data.model.ConnectorPermission
import com.example.data.model.ConnectorProfile
import com.example.services.InstalledLauncherApp
import com.example.ui.CosmicViewModel
import com.example.ui.theme.LocalCosmicTheme

private enum class ConnectorFilter(val label: String) {
  ALL("All"),
  BUILTIN("Built-in"),
  MCP("MCP URLs"),
  DIRECT("Direct URL / Apps"),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ConnectorsScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val connectors by viewModel.connectors.collectAsStateWithLifecycle()
  val agents by viewModel.agents.collectAsStateWithLifecycle()
  val busy by viewModel.connectorBusy.collectAsStateWithLifecycle()

  var activeFilter by remember { mutableStateOf(ConnectorFilter.ALL) }
  var editingConnector by remember { mutableStateOf<ConnectorProfile?>(null) }
  var showAddMcpDialog by remember { mutableStateOf(false) }
  var showAddDirectDialog by remember { mutableStateOf(false) }

  val filteredConnectors = remember(connectors, activeFilter) {
    when (activeFilter) {
      ConnectorFilter.ALL -> connectors
      ConnectorFilter.BUILTIN -> connectors.filter { it.resolvedKind() == ConnectorKind.BUILTIN }
      ConnectorFilter.MCP -> connectors.filter { it.resolvedKind() == ConnectorKind.MCP_URL }
      ConnectorFilter.DIRECT -> connectors.filter { it.resolvedKind() == ConnectorKind.DIRECT_URL }
    }
  }
  val connectedCount = remember(connectors) { connectors.count { it.connected && it.enabled } }
  val builtinIds = remember { BuiltInCatalog.builtInConnectors.map { it.id }.toSet() }

  Scaffold(
    containerColor = tokens.background,
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface),
        navigationIcon = {
          IconButton(onClick = onOpenDrawer, modifier = Modifier.testTag("connectors_menu_button")) {
            Icon(Icons.Default.Menu, contentDescription = "Open drawer", tint = tokens.text)
          }
        },
        title = {
          Column {
            Text("Plugins & Connectors", color = tokens.text, fontWeight = FontWeight.SemiBold)
            Text(
              text = "$connectedCount active • Built-in, MCP Servers & Direct URLs",
              style = MaterialTheme.typography.labelSmall,
              color = tokens.primary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        },
        actions = {
          if (busy) {
            CircularProgressIndicator(
              modifier = Modifier.padding(end = 14.dp).size(20.dp),
              color = tokens.primary,
              strokeWidth = 2.dp,
            )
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
      // Hero Action Card: Add MCP Server URL / Add Direct URL or App
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.primary.copy(alpha = 0.4f), RoundedCornerShape(18.dp)),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Default.Hub, contentDescription = null, tint = tokens.primary)
              Text(
                "Connect Any App, Web Service or MCP Server",
                style = MaterialTheme.typography.titleMedium,
                color = tokens.text,
                fontWeight = FontWeight.SemiBold,
              )
            }
            Text(
              "Once connected, granted permissions (Read, Write, MCP Tools, App Control, Offline Cache) are shared automatically with authorized agents so they act on your prompts cleanly.",
              style = MaterialTheme.typography.bodySmall,
              color = tokens.icon,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Button(
                onClick = { showAddMcpDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = tokens.primary, contentColor = tokens.background),
                modifier = Modifier.weight(1f).testTag("add_mcp_connector_btn"),
              ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add MCP URL", maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
              OutlinedButton(
                onClick = { showAddDirectDialog = true },
                border = BorderStroke(1.dp, tokens.border),
                modifier = Modifier.weight(1f).testTag("add_direct_connector_btn"),
              ) {
                Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Direct URL / App", maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
            }
          }
        }
      }

      // Filter Chips
      item {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          items(ConnectorFilter.entries) { filter ->
            val selected = activeFilter == filter
            FilterChip(
              selected = selected,
              onClick = { activeFilter = filter },
              label = { Text(filter.label) },
              colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = tokens.primary.copy(alpha = 0.2f),
                selectedLabelColor = tokens.primary,
              ),
              modifier = Modifier.testTag("connector_filter_${filter.name.lowercase()}"),
            )
          }
        }
      }

      // Connector Cards
      items(filteredConnectors, key = { it.id }) { conn ->
        val isBuiltIn = conn.id in builtinIds
        val hasToken = viewModel.connectorHasSavedToken(conn.id)
        val kind = conn.resolvedKind()

        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(
              1.dp,
              if (conn.connected && conn.enabled) tokens.primary.copy(alpha = 0.55f) else tokens.border,
              RoundedCornerShape(18.dp),
            )
            .testTag("connector_card_${conn.id}"),
        ) {
          Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Box(
                modifier = Modifier
                  .size(40.dp)
                  .clip(RoundedCornerShape(12.dp))
                  .background(tokens.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = when {
                    kind == ConnectorKind.MCP_URL -> Icons.Default.Hub
                    conn.packageName.isNotBlank() && conn.serverOrAppUrl.isBlank() -> Icons.Default.Android
                    kind == ConnectorKind.DIRECT_URL -> Icons.Default.Public
                    else -> Icons.Default.Extension
                  },
                  contentDescription = null,
                  tint = tokens.primary,
                )
              }
              Spacer(Modifier.width(10.dp))
              Column(modifier = Modifier.weight(1f)) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Text(
                    conn.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.text,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (conn.connected) tokens.tertiary.copy(alpha = 0.16f) else tokens.background,
                  ) {
                    Text(
                      text = if (conn.connected) "Connected" else kind.label,
                      style = MaterialTheme.typography.labelSmall,
                      color = if (conn.connected) tokens.tertiary else tokens.icon,
                      modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                  }
                }
                Text(
                  text = conn.serverOrAppUrl.ifBlank { conn.packageName.ifBlank { kind.label } },
                  style = MaterialTheme.typography.bodySmall,
                  color = tokens.icon,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Switch(
                checked = conn.enabled,
                onCheckedChange = { viewModel.toggleConnectorEnabled(conn.id) },
                modifier = Modifier.testTag("connector_enable_switch_${conn.id}"),
              )
            }

            if (conn.description.isNotBlank()) {
              Text(conn.description, style = MaterialTheme.typography.bodySmall, color = tokens.text.copy(alpha = 0.85f))
            }

            // Status / Sync message
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = tokens.background,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Default.CheckCircle,
                  contentDescription = null,
                  tint = if (conn.connected) tokens.tertiary else tokens.icon,
                  modifier = Modifier.size(16.dp),
                )
                Text(
                  text = conn.lastStatusMessage + if (hasToken) " • Token stored encrypted" else "",
                  style = MaterialTheme.typography.bodySmall,
                  color = if (conn.connected) tokens.text else tokens.icon,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }

            // Agent Permissions Grid
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.Security, contentDescription = null, tint = tokens.primary, modifier = Modifier.size(15.dp))
                Text("Permissions Granted to Agents", style = MaterialTheme.typography.labelMedium, color = tokens.text)
              }
              val allGranted = conn.grantedPermissions.size == ConnectorPermission.entries.size
              TextButton(
                onClick = { viewModel.setAllConnectorPermissions(conn.id, !allGranted) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
              ) {
                Text(if (allGranted) "Clear" else "Grant All", style = MaterialTheme.typography.labelSmall)
              }
            }

            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              ConnectorPermission.entries.forEach { perm ->
                val granted = conn.hasPermission(perm)
                FilterChip(
                  selected = granted,
                  onClick = { viewModel.toggleConnectorPermission(conn.id, perm) },
                  label = { Text(perm.label, style = MaterialTheme.typography.labelSmall) },
                  modifier = Modifier.testTag("perm_chip_${conn.id}_${perm.name.lowercase()}"),
                )
              }
            }

            // Authorized Agents Row
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Icon(Icons.Default.SmartToy, contentDescription = null, tint = tokens.secondary, modifier = Modifier.size(15.dp))
              Text("Authorized Agents", style = MaterialTheme.typography.labelMedium, color = tokens.text)
            }
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              FilterChip(
                selected = conn.allowedAgentIds.isEmpty(),
                onClick = { viewModel.allowAllAgentsOnConnector(conn.id) },
                label = { Text("All Agents (${agents.size})", style = MaterialTheme.typography.labelSmall) },
              )
              agents.forEach { ag ->
                val isSelected = conn.allowedAgentIds.isNotEmpty() && ag.id in conn.allowedAgentIds
                FilterChip(
                  selected = isSelected,
                  onClick = { viewModel.toggleConnectorAgentAccess(conn.id, ag.id) },
                  label = { Text(ag.name, style = MaterialTheme.typography.labelSmall) },
                )
              }
            }

            // Discovered MCP Tools
            if (conn.mcpTools.isNotEmpty()) {
              HorizontalDivider(color = tokens.border)
              Text(
                "Discovered MCP Tools (${conn.mcpTools.size})",
                style = MaterialTheme.typography.labelMedium,
                color = tokens.primary,
              )
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                conn.mcpTools.take(10).forEach { tool ->
                  Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = tokens.primary.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, tokens.primary.copy(alpha = 0.3f)),
                  ) {
                    Text(
                      text = tool.name,
                      style = MaterialTheme.typography.labelSmall,
                      color = tokens.primary,
                      modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    )
                  }
                }
              }
            }

            // Offline Cache Snapshot
            if (conn.cachedSnapshotSummary.isNotBlank()) {
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = tokens.background,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(10.dp)) {
                  Text("Synced Context (Offline Ready)", style = MaterialTheme.typography.labelSmall, color = tokens.primary)
                  Spacer(Modifier.height(3.dp))
                  Text(
                    conn.cachedSnapshotSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.icon,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }

            // Action Buttons
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Button(
                onClick = { editingConnector = conn },
                colors = ButtonDefaults.buttonColors(containerColor = tokens.primary, contentColor = tokens.background),
                modifier = Modifier.weight(1f).testTag("connector_configure_${conn.id}"),
              ) {
                Text(if (conn.connected) "Configure" else "Connect")
              }
              if (conn.connected || conn.serverOrAppUrl.isNotBlank() || conn.accountHandle.isNotBlank()) {
                OutlinedButton(
                  onClick = { viewModel.connectOrUpdateConnector(conn, null) },
                  enabled = !busy,
                  modifier = Modifier.testTag("connector_resync_${conn.id}"),
                ) {
                  Icon(Icons.Default.Refresh, contentDescription = "Re-sync", modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Sync")
                }
              }
              if (conn.connected) {
                TextButton(onClick = { viewModel.disconnectConnector(conn.id) }) {
                  Text("Disconnect", color = tokens.icon)
                }
              }
              if (!isBuiltIn) {
                IconButton(onClick = { viewModel.deleteConnector(conn.id) }) {
                  Icon(Icons.Default.Delete, contentDescription = "Remove connector", tint = tokens.primary)
                }
              }
            }
          }
        }
      }
    }
  }

  editingConnector?.let { target ->
    ConfigureConnectorDialog(
      connector = target,
      agents = agents,
      hasSavedToken = viewModel.connectorHasSavedToken(target.id),
      onDismiss = { editingConnector = null },
      onConnect = { updated, token ->
        editingConnector = null
        viewModel.connectOrUpdateConnector(updated, token)
      },
    )
  }

  if (showAddMcpDialog) {
    AddMcpConnectorDialog(
      agents = agents,
      onDismiss = { showAddMcpDialog = false },
      onConnect = { profile, token ->
        showAddMcpDialog = false
        viewModel.connectOrUpdateConnector(profile, token)
      },
    )
  }

  if (showAddDirectDialog) {
    val installedApps = remember { viewModel.loadInstalledApps() }
    AddDirectUrlOrAppDialog(
      agents = agents,
      installedApps = installedApps,
      onDismiss = { showAddDirectDialog = false },
      onConnect = { profile, token ->
        showAddDirectDialog = false
        viewModel.connectOrUpdateConnector(profile, token)
      },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConfigureConnectorDialog(
  connector: ConnectorProfile,
  agents: List<AgentProfile>,
  hasSavedToken: Boolean,
  onDismiss: () -> Unit,
  onConnect: (ConnectorProfile, String?) -> Unit,
) {
  var name by remember { mutableStateOf(connector.name) }
  var endpointUrl by remember { mutableStateOf(connector.serverOrAppUrl) }
  var accountHandle by remember { mutableStateOf(connector.accountHandle) }
  var headerName by remember { mutableStateOf(connector.customHeaderName.ifBlank { "Authorization" }) }
  var httpMethod by remember { mutableStateOf(connector.httpMethod.ifBlank { "GET" }) }
  var tokenInput by remember { mutableStateOf("") }
  val selectedPerms = remember {
    mutableStateListOf<String>().apply { addAll(connector.grantedPermissions) }
  }
  val selectedAgents = remember {
    mutableStateListOf<String>().apply { addAll(connector.allowedAgentIds) }
  }

  val isBuiltIn = BuiltInCatalog.builtInConnectors.any { it.id == connector.id }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Connect ${connector.name}") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 460.dp)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (!isBuiltIn) {
          OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Connector Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
        if (connector.builtinKey == "github") {
          OutlinedTextField(
            value = accountHandle,
            onValueChange = { accountHandle = it },
            label = { Text("GitHub Username (for public repos)") },
            placeholder = { Text("octocat") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
        if (connector.packageName.isBlank() || connector.serverOrAppUrl.isNotBlank() || connector.resolvedKind() != ConnectorKind.DIRECT_URL) {
          OutlinedTextField(
            value = endpointUrl,
            onValueChange = { endpointUrl = it },
            label = {
              Text(
                when {
                  connector.builtinKey == "slack" -> "Slack Incoming Webhook URL"
                  connector.resolvedKind() == ConnectorKind.MCP_URL -> "MCP Server URL"
                  else -> "Server / API URL"
                },
              )
            },
            placeholder = { Text("https://...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
        if (connector.resolvedKind() != ConnectorKind.BUILTIN || connector.builtinKey in listOf("github", "notion", "linear", "gdrive")) {
          if (connector.resolvedKind() != ConnectorKind.BUILTIN) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              listOf("GET", "POST").forEach { m ->
                FilterChip(
                  selected = httpMethod.equals(m, true),
                  onClick = { httpMethod = m },
                  label = { Text(m) },
                )
              }
            }
          }
          OutlinedTextField(
            value = headerName,
            onValueChange = { headerName = it },
            label = { Text("Auth Header Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = tokenInput,
            onValueChange = { tokenInput = it },
            label = { Text(if (hasSavedToken) "Replace Token / API Key (saved encrypted)" else "API Token / PAT (optional)") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }

        HorizontalDivider()
        Text("Permissions Granted to Agents", style = MaterialTheme.typography.titleSmall)
        ConnectorPermission.entries.forEach { perm ->
          val checked = perm.name in selectedPerms
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable { if (checked) selectedPerms.remove(perm.name) else selectedPerms.add(perm.name) }
              .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Checkbox(
              checked = checked,
              onCheckedChange = { on -> if (on) selectedPerms.add(perm.name) else selectedPerms.remove(perm.name) },
            )
            Column {
              Text(perm.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
              Text(perm.summary, style = MaterialTheme.typography.bodySmall)
            }
          }
        }

        HorizontalDivider()
        Text("Agent Access", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          FilterChip(
            selected = selectedAgents.isEmpty(),
            onClick = { selectedAgents.clear() },
            label = { Text("All Agents") },
          )
          agents.forEach { ag ->
            val on = ag.id in selectedAgents
            FilterChip(
              selected = on,
              onClick = { if (on) selectedAgents.remove(ag.id) else selectedAgents.add(ag.id) },
              label = { Text(ag.name) },
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onConnect(
            connector.copy(
              name = name.trim().ifBlank { connector.name },
              serverOrAppUrl = endpointUrl.trim(),
              accountHandle = accountHandle.trim(),
              customHeaderName = headerName.trim().ifBlank { "Authorization" },
              httpMethod = httpMethod,
              grantedPermissions = selectedPerms.toList(),
              allowedAgentIds = selectedAgents.toList(),
            ),
            tokenInput.takeIf { it.isNotBlank() },
          )
        },
        modifier = Modifier.testTag("dialog_connect_confirm_btn"),
      ) {
        Text("Test & Connect")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddMcpConnectorDialog(
  agents: List<AgentProfile>,
  onDismiss: () -> Unit,
  onConnect: (ConnectorProfile, String?) -> Unit,
) {
  var name by remember { mutableStateOf("") }
  var serverUrl by remember { mutableStateOf("") }
  var headerName by remember { mutableStateOf("Authorization") }
  var token by remember { mutableStateOf("") }
  val perms = remember {
    mutableStateListOf<String>().apply { addAll(ConnectorPermission.entries.map { it.name }) }
  }
  val selectedAgents = remember { mutableStateListOf<String>() }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Add MCP Server URL") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 440.dp)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          "Connect any remote Model Context Protocol (MCP) server (HTTP / Streamable SSE). Tools & schemas are discovered automatically.",
          style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Server Name") },
          placeholder = { Text("e.g. GitHub MCP, Supabase MCP") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("mcp_name_input"),
        )
        OutlinedTextField(
          value = serverUrl,
          onValueChange = { serverUrl = it },
          label = { Text("MCP Server URL") },
          placeholder = { Text("https://mcp.example.com/mcp") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("mcp_url_input"),
        )
        OutlinedTextField(
          value = headerName,
          onValueChange = { headerName = it },
          label = { Text("Auth Header") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = token,
          onValueChange = { token = it },
          label = { Text("Bearer Token / API Key (optional)") },
          visualTransformation = PasswordVisualTransformation(),
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )

        Text("Agent Permissions", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          ConnectorPermission.entries.forEach { p ->
            val on = p.name in perms
            FilterChip(
              selected = on,
              onClick = { if (on) perms.remove(p.name) else perms.add(p.name) },
              label = { Text(p.label, style = MaterialTheme.typography.labelSmall) },
            )
          }
        }
        Text("Grant to Agents", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          FilterChip(
            selected = selectedAgents.isEmpty(),
            onClick = { selectedAgents.clear() },
            label = { Text("All Agents") },
          )
          agents.forEach { ag ->
            val on = ag.id in selectedAgents
            FilterChip(
              selected = on,
              onClick = { if (on) selectedAgents.remove(ag.id) else selectedAgents.add(ag.id) },
              label = { Text(ag.name) },
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        enabled = serverUrl.trim().startsWith("http"),
        onClick = {
          onConnect(
            ConnectorProfile(
              name = name.trim().ifBlank { "Custom MCP Server" },
              description = "Custom MCP Server connected via HTTP/SSE JSON-RPC.",
              kind = ConnectorKind.MCP_URL.name,
              serverOrAppUrl = serverUrl.trim(),
              httpMethod = "POST",
              customHeaderName = headerName.trim().ifBlank { "Authorization" },
              grantedPermissions = perms.toList(),
              allowedAgentIds = selectedAgents.toList(),
            ),
            token.takeIf { it.isNotBlank() },
          )
        },
        modifier = Modifier.testTag("mcp_connect_submit_btn"),
      ) {
        Text("Connect & Discover")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddDirectUrlOrAppDialog(
  agents: List<AgentProfile>,
  installedApps: List<InstalledLauncherApp>,
  onDismiss: () -> Unit,
  onConnect: (ConnectorProfile, String?) -> Unit,
) {
  var isAppMode by remember { mutableStateOf(false) }
  var name by remember { mutableStateOf("") }
  var url by remember { mutableStateOf("") }
  var packageName by remember { mutableStateOf("") }
  var method by remember { mutableStateOf("GET") }
  var token by remember { mutableStateOf("") }
  var appSearch by remember { mutableStateOf("") }
  val perms = remember {
    mutableStateListOf<String>().apply { addAll(ConnectorPermission.entries.map { it.name }) }
  }
  val selectedAgents = remember { mutableStateListOf<String>() }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Add Direct URL or Android App") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 460.dp)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FilterChip(
            selected = !isAppMode,
            onClick = { isAppMode = false },
            label = { Text("Web / API URL") },
          )
          FilterChip(
            selected = isAppMode,
            onClick = { isAppMode = true },
            label = { Text("Android App") },
          )
        }

        if (!isAppMode) {
          OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Service / Web App Name") },
            placeholder = { Text("e.g. CRM Dashboard, Weather API") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("direct_name_input"),
          )
          OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("Direct URL") },
            placeholder = { Text("https://api.example.com/status") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("direct_url_input"),
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("GET", "POST").forEach { m ->
              FilterChip(
                selected = method == m,
                onClick = { method = m },
                label = { Text(m) },
              )
            }
          }
          OutlinedTextField(
            value = token,
            onValueChange = { token = it },
            label = { Text("Bearer Token / API Key (optional)") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        } else {
          OutlinedTextField(
            value = appSearch,
            onValueChange = { appSearch = it },
            label = { Text("Filter installed apps") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          val filteredApps = remember(installedApps, appSearch) {
            if (appSearch.isBlank()) installedApps.take(15)
            else installedApps.filter {
              it.label.contains(appSearch, ignoreCase = true) ||
                it.packageName.contains(appSearch, ignoreCase = true)
            }.take(15)
          }
          filteredApps.forEach { app ->
            val picked = packageName == app.packageName
            Surface(
              shape = RoundedCornerShape(10.dp),
              tonalElevation = if (picked) 4.dp else 0.dp,
              modifier = Modifier
                .fillMaxWidth()
                .clickable {
                  packageName = app.packageName
                  name = app.label
                },
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(Icons.Default.Android, contentDescription = null, modifier = Modifier.size(18.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(app.label, style = MaterialTheme.typography.bodyMedium, fontWeight = if (picked) FontWeight.Bold else FontWeight.Normal)
                  Text(app.packageName, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (picked) {
                  Icon(Icons.Default.CheckCircle, contentDescription = "Selected", modifier = Modifier.size(18.dp))
                }
              }
            }
          }
        }

        Text("Permissions Granted to Agents", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          ConnectorPermission.entries.forEach { p ->
            val on = p.name in perms
            FilterChip(
              selected = on,
              onClick = { if (on) perms.remove(p.name) else perms.add(p.name) },
              label = { Text(p.label, style = MaterialTheme.typography.labelSmall) },
            )
          }
        }
        Text("Authorized Agents", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          FilterChip(
            selected = selectedAgents.isEmpty(),
            onClick = { selectedAgents.clear() },
            label = { Text("All Agents") },
          )
          agents.forEach { ag ->
            val on = ag.id in selectedAgents
            FilterChip(
              selected = on,
              onClick = { if (on) selectedAgents.remove(ag.id) else selectedAgents.add(ag.id) },
              label = { Text(ag.name) },
            )
          }
        }
      }
    },
    confirmButton = {
      val canSubmit = if (isAppMode) packageName.isNotBlank() else url.trim().startsWith("http")
      Button(
        enabled = canSubmit,
        onClick = {
          onConnect(
            ConnectorProfile(
              name = name.trim().ifBlank { if (isAppMode) packageName else "Direct Endpoint" },
              description = if (isAppMode) "Connected installed Android app ($packageName)" else "Direct URL / Web API connector.",
              kind = ConnectorKind.DIRECT_URL.name,
              serverOrAppUrl = if (isAppMode) "" else url.trim(),
              packageName = if (isAppMode) packageName else "",
              httpMethod = method,
              grantedPermissions = perms.toList(),
              allowedAgentIds = selectedAgents.toList(),
            ),
            token.takeIf { it.isNotBlank() },
          )
        },
        modifier = Modifier.testTag("direct_connect_submit_btn"),
      ) {
        Text("Connect")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}
