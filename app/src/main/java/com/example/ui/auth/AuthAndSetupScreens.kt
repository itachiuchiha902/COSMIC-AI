package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.BuiltInCatalog
import com.example.data.model.ConnectionStatus
import com.example.data.model.ProviderConfig
import com.example.data.model.ProviderType
import com.example.ui.CosmicViewModel
import com.example.ui.theme.LocalCosmicTheme
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

fun attemptAutoSignIn(
  context: Context,
  credentialManager: CredentialManager,
  onAuthSuccess: () -> Unit,
  onUnauthenticated: () -> Unit,
  scope: CoroutineScope,
) {
  if (Firebase.auth.currentUser != null) {
    onAuthSuccess()
    return
  }
  val clientId = try {
    context.getString(R.string.default_web_client_id)
  } catch (_: Exception) {
    onUnauthenticated()
    return
  }
  val googleIdOption = GetGoogleIdOption.Builder()
    .setFilterByAuthorizedAccounts(true)
    .setServerClientId(clientId)
    .setAutoSelectEnabled(true)
    .build()
  val request = GetCredentialRequest.Builder().addCredentialOption(googleIdOption).build()
  scope.launch {
    try {
      val cred = credentialManager.getCredential(context, request).credential
      if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
        Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
        onAuthSuccess()
      } else {
        onUnauthenticated()
      }
    } catch (_: Exception) {
      onUnauthenticated()
    }
  }
}

fun onGoogleSignInClicked(
  context: Context,
  credentialManager: CredentialManager,
  onAuthSuccess: () -> Unit,
  onAuthError: (String) -> Unit,
  scope: CoroutineScope,
  onAuthCancelled: () -> Unit = {},
) {
  val clientId = try {
    context.getString(R.string.default_web_client_id)
  } catch (_: Exception) {
    onAuthError("Google Sign-In configuration missing: default_web_client_id not found")
    return
  }
  val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
  val request = GetCredentialRequest.Builder().addCredentialOption(signInOption).build()
  scope.launch {
    try {
      val cred = credentialManager.getCredential(context as Activity, request).credential
      if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
        Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
        onAuthSuccess()
      } else {
        onAuthError("Unexpected credential type")
      }
    } catch (e: GetCredentialCancellationException) {
      Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
      onAuthCancelled()
    } catch (e: Exception) {
      Log.e("Auth", "Google Sign-In failed", e)
      onAuthError(e.localizedMessage ?: "Sign in failed")
    }
  }
}

fun signOutUser(
  credentialManager: CredentialManager,
  scope: CoroutineScope,
  onSignOutComplete: () -> Unit = {},
) {
  scope.launch {
    withContext(NonCancellable) {
      try {
        credentialManager.clearCredentialState(ClearCredentialStateRequest())
      } catch (e: Exception) {
        Log.w("Auth", "Failed to clear credential state: ${e.message}")
      } finally {
        Firebase.auth.signOut()
        onSignOutComplete()
      }
    }
  }
}

@Composable
fun CosmicAuthScreen(
  onAuthSuccess: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember { CredentialManager.create(context) }
  val tokens = LocalCosmicTheme.current
  var isLoading by remember { mutableStateOf(false) }
  var errorText by remember { mutableStateOf<String?>(null) }

  LaunchedEffect(Unit) {
    attemptAutoSignIn(
      context = context,
      credentialManager = credentialManager,
      onAuthSuccess = onAuthSuccess,
      onUnauthenticated = {},
      scope = scope,
    )
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(tokens.background)
      .safeDrawingPadding(),
  ) {
    Image(
      painter = painterResource(id = R.drawable.img_cosmic_hero),
      contentDescription = null,
      contentScale = ContentScale.Crop,
      modifier = Modifier
        .fillMaxSize()
        .alpha(0.32f),
    )
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            listOf(
              tokens.background.copy(alpha = 0.55f),
              tokens.background.copy(alpha = 0.94f),
            ),
          ),
        ),
    )

    Column(
      modifier = Modifier
        .align(Alignment.Center)
        .widthIn(max = 520.dp)
        .padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
      Image(
        painter = painterResource(id = R.drawable.img_jarvis_core),
        contentDescription = "Cosmic AI emblem",
        modifier = Modifier
          .size(124.dp)
          .clip(CircleShape)
          .border(2.dp, tokens.primary, CircleShape),
        contentScale = ContentScale.Crop,
      )

      Text(
        text = "COSMIC AI",
        style = MaterialTheme.typography.displayLarge,
        color = tokens.text,
      )
      Text(
        text = "Multi-provider AI command center with autonomous agents, 4-way collaboration, live artifacts, voice, and device control.",
        style = MaterialTheme.typography.bodyLarge,
        color = tokens.icon,
      )

      errorText?.let { err ->
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        ) {
          Text(
            text = err,
            color = MaterialTheme.colorScheme.onErrorContainer,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(12.dp),
          )
        }
      }

      Button(
        onClick = {
          errorText = null
          isLoading = true
          onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
              isLoading = false
              onAuthSuccess()
            },
            onAuthError = { msg ->
              isLoading = false
              errorText = msg
            },
            scope = scope,
            onAuthCancelled = { isLoading = false },
          )
        },
        enabled = !isLoading,
        modifier = Modifier
          .fillMaxWidth()
          .height(54.dp)
          .testTag("google_sign_in_button"),
      ) {
        if (isLoading) {
          CircularProgressIndicator(
            modifier = Modifier.size(22.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.onPrimary,
          )
        } else {
          Icon(Icons.Default.AutoAwesome, contentDescription = null)
          Spacer(Modifier.size(8.dp))
          Text("Sign in with Google", style = MaterialTheme.typography.titleMedium)
        }
      }
    }
  }
}

@Composable
fun ProviderSetupWizardScreen(
  viewModel: CosmicViewModel,
  isFirstLaunch: Boolean,
  onDone: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val providers by viewModel.providers.collectAsStateWithLifecycle()
  val scope = rememberCoroutineScope()

  var selectedType by remember { mutableStateOf(ProviderType.GEMINI) }
  var displayName by remember { mutableStateOf(ProviderType.GEMINI.label) }
  var apiKey by remember { mutableStateOf("") }
  var showKey by remember { mutableStateOf(false) }
  var baseUrl by remember { mutableStateOf(ProviderType.GEMINI.defaultBaseUrl) }
  var selectedModel by remember { mutableStateOf(BuiltInCatalog.modelsForProvider(ProviderType.GEMINI).first()) }
  var createAgentToggle by remember { mutableStateOf(true) }
  var testing by remember { mutableStateOf(false) }
  var testStatus by remember { mutableStateOf<ConnectionStatus>(ConnectionStatus.UNTESTED) }
  var testMessage by remember { mutableStateOf<String?>(null) }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(tokens.background)
      .safeDrawingPadding()
      .verticalScroll(rememberScrollState())
      .padding(20.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = if (isFirstLaunch) "Configure AI Providers" else "Multi-Provider API Studio",
          style = MaterialTheme.typography.headlineLarge,
          color = tokens.text,
        )
        Text(
          text = "Connect Gemini, OpenAI, Claude, Meta Llama, or Cosmic Cloud. Keys are encrypted on-device.",
          style = MaterialTheme.typography.bodyMedium,
          color = tokens.icon,
        )
      }
      if (!isFirstLaunch || providers.isNotEmpty()) {
        TextButton(
          onClick = {
            if (isFirstLaunch) viewModel.completeOnboarding()
            onDone()
          },
          modifier = Modifier.testTag("finish_provider_setup_button"),
        ) {
          Text("Continue")
        }
      }
    }

    // Connected providers list
    if (providers.isNotEmpty()) {
      Text("Configured Providers (${providers.size})", style = MaterialTheme.typography.titleMedium, color = tokens.primary)
      providers.forEach { p ->
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.card),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(16.dp)),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(p.displayName, style = MaterialTheme.typography.titleMedium, color = tokens.text)
              Text(
                "${p.resolvedType().label} • ${p.selectedModel}",
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.icon,
              )
              Text(
                if (p.resolvedType() == ProviderType.COSMIC_CLOUD) "App Check Active (No Key Needed)"
                else if (viewModel.hasApiKey(p.id)) "Encrypted Key Stored • ${p.connectionStatus}"
                else "Status: ${p.connectionStatus}",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.primary,
              )
            }
            if (p.id != "prov_cosmic_cloud") {
              IconButton(
                onClick = { viewModel.removeProvider(p.id) },
                modifier = Modifier.testTag("remove_provider_${p.id}"),
              ) {
                Icon(Icons.Default.Delete, contentDescription = "Remove provider", tint = tokens.quaternary)
              }
            }
          }
        }
      }
    }

    // Add New Provider Form
    Card(
      colors = CardDefaults.cardColors(containerColor = tokens.surface),
      modifier = Modifier
        .fillMaxWidth()
        .border(1.dp, tokens.border, RoundedCornerShape(20.dp)),
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text("Add Provider Configuration", style = MaterialTheme.typography.titleLarge, color = tokens.text)

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          items(ProviderType.entries) { type ->
            FilterChip(
              selected = selectedType == type,
              onClick = {
                selectedType = type
                displayName = type.label
                baseUrl = type.defaultBaseUrl
                selectedModel = BuiltInCatalog.modelsForProvider(type).first()
                testStatus = ConnectionStatus.UNTESTED
                testMessage = null
              },
              label = { Text(type.label) },
              modifier = Modifier.testTag("provider_chip_${type.name.lowercase()}"),
            )
          }
        }

        OutlinedTextField(
          value = displayName,
          onValueChange = { displayName = it },
          label = { Text("Configuration Label") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("provider_label_input"),
        )

        if (selectedType != ProviderType.COSMIC_CLOUD) {
          OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text("API Key") },
            leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
            trailingIcon = {
              IconButton(onClick = { showKey = !showKey }) {
                Icon(
                  imageVector = if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                  contentDescription = if (showKey) "Hide API key" else "Show API key",
                )
              }
            },
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("provider_apikey_input"),
          )

          OutlinedTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it },
            label = { Text("Endpoint Base URL") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("provider_baseurl_input"),
          )
        } else {
          Text(
            text = "Cosmic Cloud Gemini routes directly through Firebase AI Logic with App Check — no API key required.",
            style = MaterialTheme.typography.bodyMedium,
            color = tokens.primary,
          )
        }

        Text("Model Selection", style = MaterialTheme.typography.labelLarge, color = tokens.text)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          items(BuiltInCatalog.modelsForProvider(selectedType)) { model ->
            FilterChip(
              selected = selectedModel == model,
              onClick = { selectedModel = model },
              label = { Text(model) },
            )
          }
        }
        OutlinedTextField(
          value = selectedModel,
          onValueChange = { selectedModel = it },
          label = { Text("Model ID (or custom model)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )

        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier
            .fillMaxWidth()
            .clickable { createAgentToggle = !createAgentToggle }
            .padding(vertical = 4.dp),
        ) {
          FilterChip(
            selected = createAgentToggle,
            onClick = { createAgentToggle = !createAgentToggle },
            label = { Text("Create Independent Agent for this Provider") },
          )
        }

        testMessage?.let { msg ->
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(
              imageVector = if (testStatus == ConnectionStatus.CONNECTED) Icons.Default.CheckCircle else Icons.Default.Error,
              contentDescription = null,
              tint = if (testStatus == ConnectionStatus.CONNECTED) tokens.tertiary else MaterialTheme.colorScheme.error,
            )
            Text(msg, style = MaterialTheme.typography.bodyMedium, color = tokens.text)
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedButton(
            onClick = {
              testing = true
              testMessage = null
              scope.launch {
                val res = viewModel.testProviderConnection(selectedType, apiKey.trim(), baseUrl.trim(), selectedModel.trim())
                testing = false
                res.onSuccess { ok ->
                  testStatus = ConnectionStatus.CONNECTED
                  testMessage = ok
                }.onFailure { err ->
                  testStatus = ConnectionStatus.ERROR
                  testMessage = err.message ?: "Connection failed"
                }
              }
            },
            enabled = !testing,
            modifier = Modifier
              .weight(1f)
              .testTag("test_connection_button"),
          ) {
            if (testing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else Text("Test Connection")
          }

          Button(
            onClick = {
              viewModel.saveProviderWithKey(
                config = ProviderConfig(
                  providerType = selectedType.name,
                  displayName = displayName.trim().ifBlank { selectedType.label },
                  selectedModel = selectedModel.trim(),
                  baseUrl = baseUrl.trim(),
                  connectionStatus = testStatus.name,
                ),
                apiKey = apiKey,
                createCompanionAgent = createAgentToggle,
              )
              apiKey = ""
              testMessage = "Provider saved!"
            },
            modifier = Modifier
              .weight(1f)
              .testTag("save_provider_button"),
          ) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.size(6.dp))
            Text("Save Provider")
          }
        }
      }
    }

    if (isFirstLaunch) {
      Button(
        onClick = {
          viewModel.completeOnboarding()
          onDone()
        },
        modifier = Modifier
          .fillMaxWidth()
          .height(52.dp)
          .testTag("launch_cosmic_workspace_button"),
      ) {
        Text("Enter Cosmic AI Workspace", fontWeight = FontWeight.Bold)
      }
    }
  }
}
