package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.ImageGenSpec
import com.example.data.model.AiActivityState
import com.example.files.DocumentEngine
import com.example.files.ExportFileFormat
import com.example.ui.CosmicViewModel
import com.example.ui.theme.LocalCosmicTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageStudioScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val context = LocalContext.current
  val generatedImages by viewModel.generatedImages.collectAsStateWithLifecycle()
  val isLoading by viewModel.imageGenLoading.collectAsStateWithLifecycle()

  var prompt by remember { mutableStateOf("") }
  var aspectRatio by remember { mutableStateOf("1:1") }
  var resolution by remember { mutableStateOf("1K") }
  var style by remember { mutableStateOf("Cosmic Digital Art") }
  var referenceBitmap by remember { mutableStateOf<Bitmap?>(null) }

  val refPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
    if (uri != null) {
      val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
      referenceBitmap = bmp
    }
  }

  val ratios = listOf("1:1", "16:9", "9:16", "4:3", "3:4")
  val resolutions = listOf("1K", "2K", "4K")
  val styles = listOf("Cosmic Digital Art", "Photorealistic", "Cyberpunk Neon", "Minimal Vector", "Isometric 3D", "Oil Painting")

  Scaffold(
    containerColor = Color.Transparent,
    topBar = {
      TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = tokens.surface.copy(alpha = 0.88f)),
        navigationIcon = {
          IconButton(onClick = onOpenDrawer) { Icon(Icons.Default.Menu, contentDescription = "Sidebar", tint = tokens.text) }
        },
        title = { Text("Cosmic Image Studio", color = tokens.text) },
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
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.card),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
              value = prompt,
              onValueChange = { prompt = it },
              label = { Text("Image Prompt or Edit Instruction") },
              minLines = 2,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("image_prompt_input"),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
              OutlinedButton(onClick = {
                refPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
              }) {
                Icon(Icons.Default.Image, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(if (referenceBitmap == null) "Reference Image (Optional)" else "Reference Ready ✓")
              }
              if (referenceBitmap != null) {
                OutlinedButton(onClick = { referenceBitmap = null }) { Text("Clear") }
              }
            }

            Text("Aspect Ratio", style = MaterialTheme.typography.labelLarge, color = tokens.primary)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              items(ratios) { r ->
                FilterChip(selected = aspectRatio == r, onClick = { aspectRatio = r }, label = { Text(r) })
              }
            }

            Text("Resolution", style = MaterialTheme.typography.labelLarge, color = tokens.primary)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              items(resolutions) { res ->
                FilterChip(selected = resolution == res, onClick = { resolution = res }, label = { Text(res) })
              }
            }

            Text("Visual Style", style = MaterialTheme.typography.labelLarge, color = tokens.primary)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              items(styles) { st ->
                FilterChip(selected = style == st, onClick = { style = st }, label = { Text(st) })
              }
            }

            Button(
              onClick = {
                viewModel.generateImage(
                  prompt = prompt,
                  spec = ImageGenSpec(aspectRatio = aspectRatio, resolution = resolution, style = style),
                  referenceBitmap = referenceBitmap,
                )
              },
              enabled = !isLoading && prompt.isNotBlank(),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("generate_image_button"),
            ) {
              if (isLoading) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Rendering Image...")
              } else {
                Icon(Icons.Default.AutoAwesome, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (referenceBitmap != null) "Edit / Remix Image" else "Generate Image")
              }
            }
          }
        }
      }

      items(generatedImages, key = { it.id }) { entry ->
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Image(
              bitmap = entry.bitmap.asImageBitmap(),
              contentDescription = entry.prompt,
              contentScale = ContentScale.Crop,
              modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(14.dp)),
            )
            Text(entry.prompt, style = MaterialTheme.typography.bodyMedium, color = tokens.text)
            Text("${entry.style} • ${entry.aspectRatio}", style = MaterialTheme.typography.labelSmall, color = tokens.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(onClick = { viewModel.saveBitmapToGallery(entry.bitmap, entry.prompt) }) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Save Gallery")
              }
              OutlinedButton(onClick = { viewModel.saveImageAsArtifact(entry) }) {
                Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Artifact")
              }
              OutlinedButton(onClick = {
                referenceBitmap = entry.bitmap
                viewModel.generateImage(
                  prompt = "Create an imaginative variation of: ${entry.prompt}",
                  spec = ImageGenSpec(aspectRatio = entry.aspectRatio, resolution = resolution, style = entry.style),
                  referenceBitmap = entry.bitmap,
                )
              }) {
                Text("Variation")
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
fun FileStudioScreen(
  viewModel: CosmicViewModel,
  onOpenDrawer: () -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  val context = LocalContext.current
  val generatedFiles by viewModel.generatedFiles.collectAsStateWithLifecycle()

  var docTitle by remember { mutableStateOf("Cosmic Executive Brief") }
  var docContent by remember { mutableStateOf("Summary, architecture metrics, and action checklist.") }
  var selectedFormat by remember { mutableStateOf(ExportFileFormat.PDF) }
  var aiDocPrompt by remember { mutableStateOf("") }
  var uploadedAnalysis by remember { mutableStateOf("") }

  val uploadFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) {
      val att = DocumentEngine.readAttachmentFromUri(context, uri)
      if (att != null) {
        docTitle = att.label.substringBeforeLast(".")
        val extracted = att.textContent.orEmpty()
        docContent = extracted
        viewModel.runQuickAiTask(
          systemPrompt = "Analyze this uploaded file and provide key insights, extracted structured data, and summary.",
          userPrompt = "File: ${att.label} (${att.mimeType})\n\n$extracted",
          activity = AiActivityState.RESEARCH,
        ) { analysis ->
          uploadedAnalysis = analysis
        }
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
        title = { Text("File Generation & Analysis Studio", color = tokens.text) },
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
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.card),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(18.dp)),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
              OutlinedTextField(
                value = aiDocPrompt,
                onValueChange = { aiDocPrompt = it },
                label = { Text("Ask AI to Draft Document Content") },
                modifier = Modifier.weight(1f),
              )
              Button(onClick = {
                if (aiDocPrompt.isNotBlank()) {
                  viewModel.runQuickAiTask(
                    systemPrompt = "Draft clean structured content suitable for a ${selectedFormat.label}.",
                    userPrompt = aiDocPrompt,
                    activity = AiActivityState.FILE_GEN,
                  ) { drafted ->
                    docContent = drafted
                  }
                }
              }) { Text("AI Draft") }
            }

            OutlinedTextField(
              value = docTitle,
              onValueChange = { docTitle = it },
              label = { Text("Document Title") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
              value = docContent,
              onValueChange = { docContent = it },
              label = { Text("Content (CSV uses commas/newlines; DOCX/PDF/XLSX/PPTX/ZIP)") },
              minLines = 4,
              modifier = Modifier.fillMaxWidth(),
            )

            Text("Target Format", style = MaterialTheme.typography.labelLarge, color = tokens.primary)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              items(ExportFileFormat.entries) { fmt ->
                FilterChip(
                  selected = selectedFormat == fmt,
                  onClick = { selectedFormat = fmt },
                  label = { Text(fmt.ext.uppercase()) },
                )
              }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Button(
                onClick = { viewModel.generateRealDocument(docTitle, docContent, selectedFormat) },
                modifier = Modifier
                  .weight(1f)
                  .testTag("generate_real_file_button"),
              ) {
                Icon(Icons.Default.Description, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Build ${selectedFormat.ext.uppercase()}")
              }
              OutlinedButton(
                onClick = { uploadFilePicker.launch(arrayOf("*/*")) },
                modifier = Modifier.weight(1f),
              ) {
                Icon(Icons.Default.UploadFile, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Upload & Analyze")
              }
            }
          }
        }
      }

      if (uploadedAnalysis.isNotBlank()) {
        item {
          Card(colors = CardDefaults.cardColors(containerColor = tokens.surface)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text("Uploaded File AI Analysis", style = MaterialTheme.typography.titleMedium, color = tokens.primary)
              Text(uploadedAnalysis, style = MaterialTheme.typography.bodyMedium, color = tokens.text)
            }
          }
        }
      }

      items(generatedFiles, key = { it.file.absolutePath }) { rec ->
        Card(
          colors = CardDefaults.cardColors(containerColor = tokens.surface),
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(14.dp)),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(rec.file.name, style = MaterialTheme.typography.titleMedium, color = tokens.text)
              Text("${rec.format.label} • ${rec.sizeBytes} bytes", style = MaterialTheme.typography.labelSmall, color = tokens.primary)
            }
            Button(onClick = { viewModel.shareGeneratedFile(rec) }) {
              Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text("Export / Open")
            }
          }
        }
      }
    }
  }
}
