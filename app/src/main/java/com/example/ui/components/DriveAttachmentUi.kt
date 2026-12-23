package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.data.model.AttachmentFileType
import com.example.data.model.DriveSyncStatus
import com.example.ui.util.formatFileSize
import com.example.ui.util.formatShortTimestamp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun DriveUploadStatusBadge(
  status: DriveSyncStatus,
  modifier: Modifier = Modifier,
) {
  val palette = ledgerPalette()
  val (bg, fg, icon) =
    when (status) {
      DriveSyncStatus.PENDING_UPLOAD ->
        Triple(
          MaterialTheme.colorScheme.secondaryContainer,
          MaterialTheme.colorScheme.secondary,
          Icons.Outlined.Schedule,
        )
      DriveSyncStatus.UPLOADING ->
        Triple(
          MaterialTheme.colorScheme.primaryContainer,
          MaterialTheme.colorScheme.primary,
          Icons.Outlined.CloudUpload,
        )
      DriveSyncStatus.UPLOADED ->
        Triple(
          palette.creditContainer,
          palette.credit,
          Icons.Outlined.CloudDone,
        )
      DriveSyncStatus.FAILED ->
        Triple(
          MaterialTheme.colorScheme.errorContainer,
          MaterialTheme.colorScheme.error,
          Icons.Outlined.ErrorOutline,
        )
    }

  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(50),
    color = bg,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = fg,
        modifier = Modifier.size(12.dp),
      )
      Text(
        text = status.label,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
        color = fg,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
fun PdfPreviewContent(
  file: File,
  modifier: Modifier = Modifier,
) {
  var pageIndex by remember(file.absolutePath) { mutableIntStateOf(0) }
  var pageCount by remember(file.absolutePath) { mutableIntStateOf(0) }
  var renderedBitmap by remember(file.absolutePath) { mutableStateOf<Bitmap?>(null) }
  var renderError by remember(file.absolutePath) { mutableStateOf<String?>(null) }
  var isRendering by remember(file.absolutePath) { mutableStateOf(true) }

  LaunchedEffect(file.absolutePath, pageIndex) {
    isRendering = true
    renderError = null
    val result =
      withContext(Dispatchers.IO) {
        runCatching {
          ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
              val count = renderer.pageCount
              if (count == 0) {
                Triple(0, null as Bitmap?, "PDF contains no pages")
              } else {
                val safeIdx = pageIndex.coerceIn(0, count - 1)
                renderer.openPage(safeIdx).use { page ->
                  val targetWidth = 1080
                  val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1).toFloat()
                  val targetHeight = (page.height * scale).toInt().coerceIn(200, 2200)
                  val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                  bitmap.eraseColor(android.graphics.Color.WHITE)
                  page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                  Triple(count, bitmap, null as String?)
                }
              }
            }
          }
        }.getOrElse { e ->
          Triple(0, null, e.localizedMessage ?: "Unable to render PDF preview")
        }
      }
    pageCount = result.first
    val prev = renderedBitmap
    renderedBitmap = result.second
    if (prev != null && prev != result.second && !prev.isRecycled) {
      prev.recycle()
    }
    renderError = result.third
    isRendering = false
  }

  DisposableEffect(file.absolutePath) {
    onDispose {
      renderedBitmap?.let { if (!it.isRecycled) it.recycle() }
    }
  }

  Column(
    modifier = modifier.fillMaxSize(),
    verticalArrangement = Arrangement.spacedBy(8.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Box(
      modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
      contentAlignment = Alignment.Center,
    ) {
      when {
        isRendering -> CircularProgressIndicator()
        renderError != null ->
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.Description,
              contentDescription = null,
              modifier = Modifier.size(40.dp),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = renderError.orEmpty(),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        renderedBitmap != null ->
          Image(
            bitmap = renderedBitmap!!.asImageBitmap(),
            contentDescription = "PDF page ${pageIndex + 1} of $pageCount",
            contentScale = ContentScale.FillWidth,
            modifier = Modifier.fillMaxWidth().padding(4.dp),
          )
      }
    }

    if (pageCount > 1) {
      Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.padding(horizontal = 4.dp),
        ) {
          IconButton(
            onClick = { if (pageIndex > 0) pageIndex-- },
            enabled = pageIndex > 0,
          ) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Previous page")
          }
          Text(
            text = "Page ${pageIndex + 1} / $pageCount",
            style = MaterialTheme.typography.labelMedium,
          )
          IconButton(
            onClick = { if (pageIndex < pageCount - 1) pageIndex++ },
            enabled = pageIndex < pageCount - 1,
          ) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Next page")
          }
        }
      }
    }
  }
}

@Composable
fun SharedDocumentPreviewDialog(
  title: String,
  fileType: AttachmentFileType,
  mimeType: String,
  fileSizeBytes: Long,
  recordedAt: Long,
  driveStatus: DriveSyncStatus,
  driveFileId: String?,
  driveWebViewLink: String?,
  uploadedByEmail: String,
  uploadedAt: Long?,
  uploadError: String,
  caption: String,
  resolvedFile: File?,
  isDownloading: Boolean,
  downloadError: String?,
  onDownloadFromDrive: (() -> Unit)? = null,
  onRetryUpload: (() -> Unit)? = null,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  var actionError by remember { mutableStateOf<String?>(null) }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier = Modifier.fillMaxSize().padding(16.dp),
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.surface,
    ) {
      Column(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = title,
              style = MaterialTheme.typography.titleMedium,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = "${formatFileSize(fileSizeBytes)} · ${formatShortTimestamp(recordedAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              DriveUploadStatusBadge(status = driveStatus)
            }
          }
          IconButton(onClick = onDismiss) {
            Icon(Icons.Outlined.Close, contentDescription = "Close preview")
          }
        }

        if (caption.isNotBlank()) {
          Text(
            text = caption,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
          )
        }

        Box(
          modifier =
            Modifier.fillMaxWidth()
              .weight(1f)
              .clip(MaterialTheme.shapes.medium)
              .background(MaterialTheme.colorScheme.surfaceContainerLowest),
          contentAlignment = Alignment.Center,
        ) {
          when {
            isDownloading ->
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                CircularProgressIndicator()
                Text(
                  text = "Downloading from shared Google Drive…",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            resolvedFile != null && resolvedFile.exists() -> {
              if (fileType == AttachmentFileType.PDF) {
                PdfPreviewContent(file = resolvedFile)
              } else {
                AsyncImage(
                  model = resolvedFile,
                  contentDescription = title,
                  contentScale = ContentScale.Fit,
                  modifier = Modifier.fillMaxSize(),
                )
              }
            }
            else ->
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(24.dp),
              ) {
                Icon(
                  imageVector = Icons.Outlined.CloudDownload,
                  contentDescription = null,
                  modifier = Modifier.size(44.dp),
                  tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                  text =
                    downloadError
                      ?: if (!driveFileId.isNullOrBlank()) "Stored in shared Google Drive"
                      else "Waiting for upload from capturing phone",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                if (!driveFileId.isNullOrBlank() && onDownloadFromDrive != null) {
                  Button(onClick = onDownloadFromDrive) {
                    Icon(
                      Icons.Outlined.CloudDownload,
                      contentDescription = null,
                      modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Download from Drive")
                  }
                }
              }
          }
        }

        // Cloud metadata & error footer
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            if (!driveFileId.isNullOrBlank()) {
              Text(
                text = "Drive ID: ${driveFileId.take(22)}${if (driveFileId.length > 22) "…" else ""}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            if (uploadedByEmail.isNotBlank()) {
              val whenText = uploadedAt?.let { " · ${formatShortTimestamp(it)}" }.orEmpty()
              Text(
                text = "Uploaded by $uploadedByEmail$whenText",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            if (uploadError.isNotBlank() && driveStatus != DriveSyncStatus.UPLOADED) {
              Text(
                text = uploadError,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
              )
            }
            actionError?.let { err ->
              Text(
                text = err,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
              )
            }
            Row(
              modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              if (resolvedFile != null && resolvedFile.exists()) {
                OutlinedButton(
                  onClick = {
                    actionError = openFileExternally(context, resolvedFile, mimeType, title)
                  },
                  modifier = Modifier.weight(1f).testTag("preview_open_external_button"),
                ) {
                  Icon(
                    Icons.AutoMirrored.Outlined.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                  )
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Open Externally", maxLines = 1)
                }
              }
              if (!driveWebViewLink.isNullOrBlank() && driveWebViewLink.startsWith("https://")) {
                OutlinedButton(
                  onClick = {
                    actionError = openDriveLinkInBrowser(context, driveWebViewLink)
                  },
                  modifier = Modifier.weight(1f).testTag("preview_open_drive_button"),
                ) {
                  Icon(
                    Icons.Outlined.CloudDone,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                  )
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Open in Drive", maxLines = 1)
                }
              }
              if (driveStatus == DriveSyncStatus.FAILED && onRetryUpload != null) {
                Button(
                  onClick = onRetryUpload,
                  modifier = Modifier.weight(1f).testTag("preview_retry_upload_button"),
                ) {
                  Text("Retry Upload", maxLines = 1)
                }
              }
            }
          }
        }
      }
    }
  }
}

fun openFileExternally(
  context: Context,
  file: File,
  mimeType: String,
  title: String = "Document",
): String? {
  if (!file.exists()) return "File is not downloaded on this device yet"
  return runCatching {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent =
      Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mimeType.ifBlank { "*/*" })
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    context.startActivity(Intent.createChooser(intent, "Open $title"))
    null
  }.getOrElse {
    "No viewer app installed for this file type"
  }
}

fun openDriveLinkInBrowser(context: Context, webViewLink: String): String? {
  if (!webViewLink.startsWith("https://")) {
    return "Invalid Google Drive link"
  }
  return runCatching {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(webViewLink))
    context.startActivity(intent)
    null
  }.getOrElse {
    "Could not open Google Drive link on this device"
  }
}
