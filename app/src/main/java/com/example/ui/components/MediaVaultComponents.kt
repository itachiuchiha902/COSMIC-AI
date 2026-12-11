package com.example.ui.components

import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.GeneratedFileRecord
import com.example.ui.theme.LocalCosmicTheme
import java.io.File

@Composable
fun GeneratedMediaAttachmentCard(
  fileName: String,
  mimeType: String,
  onOpenOrPlay: () -> Unit,
  onShare: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val tokens = LocalCosmicTheme.current
  val isVideo = mimeType == "video/mp4" || fileName.endsWith(".mp4", ignoreCase = true)

  Surface(
    color = tokens.background.copy(alpha = 0.72f),
    shape = RoundedCornerShape(12.dp),
    modifier = modifier
      .fillMaxWidth()
      .border(1.dp, if (isVideo) tokens.tertiary else tokens.primary.copy(alpha = 0.55f), RoundedCornerShape(12.dp)),
  ) {
    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = if (isVideo) Icons.Default.Movie else Icons.Default.Description,
          contentDescription = null,
          tint = if (isVideo) tokens.tertiary else tokens.primary,
          modifier = Modifier.size(22.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = fileName,
            style = MaterialTheme.typography.labelLarge,
            color = tokens.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = if (isVideo) "HD AI Video (MP4)" else "Generated File • Downloads & Vault",
            style = MaterialTheme.typography.labelSmall,
            color = tokens.icon,
          )
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Button(
          onClick = onOpenOrPlay,
          colors = ButtonDefaults.buttonColors(containerColor = if (isVideo) tokens.tertiary else tokens.primary),
          modifier = Modifier
            .weight(1f)
            .testTag(if (isVideo) "play_generated_video_btn" else "open_generated_file_btn"),
        ) {
          Icon(
            imageVector = if (isVideo) Icons.Default.PlayArrow else Icons.AutoMirrored.Filled.OpenInNew,
            contentDescription = if (isVideo) "Play video" else "Open file",
            modifier = Modifier.size(16.dp),
          )
          Spacer(Modifier.width(4.dp))
          Text(if (isVideo) "Play Video" else "Open File", maxLines = 1)
        }
        OutlinedButton(
          onClick = onShare,
          modifier = Modifier.testTag("share_generated_media_btn"),
        ) {
          Icon(Icons.Default.Share, contentDescription = "Share", modifier = Modifier.size(16.dp))
        }
      }
    }
  }
}

@Composable
fun InAppVideoPlayerDialog(
  record: GeneratedFileRecord,
  onDismiss: () -> Unit,
  onShare: (GeneratedFileRecord) -> Unit,
) {
  val tokens = LocalCosmicTheme.current
  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(Icons.Default.Movie, contentDescription = null, tint = tokens.tertiary)
        Text(
          record.fileName,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          style = MaterialTheme.typography.titleMedium,
        )
      }
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(340.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(tokens.background)
            .border(1.dp, tokens.border, RoundedCornerShape(14.dp)),
          contentAlignment = Alignment.Center,
        ) {
          AndroidView(
            factory = { ctx ->
              VideoView(ctx).apply {
                val controller = MediaController(ctx)
                controller.setAnchorView(this)
                setMediaController(controller)
                setVideoURI(Uri.fromFile(File(record.localPath)))
                setOnPreparedListener { mp ->
                  mp.isLooping = true
                  start()
                }
              }
            },
            modifier = Modifier
              .fillMaxWidth()
              .height(340.dp),
          )
        }
        Text(
          "Saved in Movies/LEGEND & Vault (${record.sizeBytes / 1024} KB)",
          style = MaterialTheme.typography.labelSmall,
          color = tokens.icon,
        )
      }
    },
    confirmButton = {
      Button(onClick = { onShare(record) }) {
        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("Share Video")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Close")
      }
    },
  )
}
