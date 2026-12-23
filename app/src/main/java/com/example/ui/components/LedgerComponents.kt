package com.example.ui.components

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Schedule
import com.example.data.model.DriveSyncStatus
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.data.model.AttachmentFileType
import com.example.data.model.CustomerAttachment
import com.example.data.model.CustomerAttachmentDraft
import com.example.ui.theme.LedgerCreditContainerDark
import com.example.ui.theme.LedgerCreditContainerLight
import com.example.ui.theme.LedgerCreditDark
import com.example.ui.theme.LedgerCreditLight
import com.example.ui.theme.LedgerDebitContainerDark
import com.example.ui.theme.LedgerDebitContainerLight
import com.example.ui.theme.LedgerDebitDark
import com.example.ui.theme.LedgerDebitLight
import com.example.ui.theme.LedgerOnCreditContainerDark
import com.example.ui.theme.LedgerOnCreditContainerLight
import com.example.ui.theme.LedgerOnDebitContainerDark
import com.example.ui.theme.LedgerOnDebitContainerLight
import com.example.ui.util.formatFileSize
import com.example.ui.util.formatInrFromPaise
import java.io.File

data class LedgerPalette(
  val debit: Color,
  val debitContainer: Color,
  val onDebitContainer: Color,
  val credit: Color,
  val creditContainer: Color,
  val onCreditContainer: Color,
)

@Composable
fun ledgerPalette(): LedgerPalette {
  val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
  return if (isDark) {
    LedgerPalette(
      debit = LedgerDebitDark,
      debitContainer = LedgerDebitContainerDark,
      onDebitContainer = LedgerOnDebitContainerDark,
      credit = LedgerCreditDark,
      creditContainer = LedgerCreditContainerDark,
      onCreditContainer = LedgerOnCreditContainerDark,
    )
  } else {
    LedgerPalette(
      debit = LedgerDebitLight,
      debitContainer = LedgerDebitContainerLight,
      onDebitContainer = LedgerOnDebitContainerLight,
      credit = LedgerCreditLight,
      creditContainer = LedgerCreditContainerLight,
      onCreditContainer = LedgerOnCreditContainerLight,
    )
  }
}

@Composable
fun CustomerBalanceBadge(
  outstandingPaise: Long,
  modifier: Modifier = Modifier,
) {
  val palette = ledgerPalette()
  val (bg, fg, label) =
    when {
      outstandingPaise > 0L ->
        Triple(
          palette.debitContainer,
          palette.debit,
          "${formatInrFromPaise(outstandingPaise)} Due",
        )
      outstandingPaise < 0L ->
        Triple(
          palette.creditContainer,
          palette.credit,
          "${formatInrFromPaise(-outstandingPaise)} Advance",
        )
      else ->
        Triple(
          palette.creditContainer.copy(alpha = 0.7f),
          palette.credit,
          "Settled",
        )
    }

  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(50),
    color = bg,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
      color = fg,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
    )
  }
}

@Composable
fun AttachmentPreviewDialog(
  title: String,
  filePath: String,
  caption: String,
  onDismiss: () -> Unit,
) {
  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier = Modifier.fillMaxSize().padding(16.dp),
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.surface,
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = title,
              style = MaterialTheme.typography.titleMedium,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (caption.isNotBlank()) {
              Text(
                text = caption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
              )
            }
          }
          IconButton(onClick = onDismiss) {
            Icon(imageVector = Icons.Outlined.Close, contentDescription = "Close preview")
          }
        }
        Box(
          modifier =
            Modifier.fillMaxSize()
              .weight(1f)
              .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
              .clip(MaterialTheme.shapes.medium)
              .background(MaterialTheme.colorScheme.surfaceContainerLowest),
          contentAlignment = Alignment.Center,
        ) {
          val file = File(filePath)
          if (file.exists()) {
            AsyncImage(
              model = file,
              contentDescription = title,
              contentScale = ContentScale.Fit,
              modifier = Modifier.fillMaxSize(),
            )
          } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Icon(
                imageVector = Icons.Outlined.Description,
                contentDescription = null,
                modifier = Modifier.size(40.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Spacer(modifier = Modifier.height(8.dp))
              Text(
                text = "Attachment file not found on this device",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
fun AttachmentDraftChip(
  draft: CustomerAttachmentDraft,
  onRemove: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(10.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Row(
      modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector =
          if (draft.fileType == AttachmentFileType.PDF) Icons.Outlined.PictureAsPdf
          else Icons.Outlined.Image,
        contentDescription = null,
        tint =
          if (draft.fileType == AttachmentFileType.PDF) MaterialTheme.colorScheme.error
          else MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(6.dp))
      Column(modifier = Modifier.weight(1f, fill = false)) {
        Text(
          text = draft.displayName,
          style = MaterialTheme.typography.labelMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = formatFileSize(draft.fileSizeBytes),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      IconButton(onClick = onRemove) {
        Icon(
          imageVector = Icons.Outlined.Close,
          contentDescription = "Remove attachment",
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}

@Composable
fun SavedAttachmentChip(
  attachment: CustomerAttachment,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick),
    shape = RoundedCornerShape(8.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      Icon(
        imageVector =
          if (attachment.fileType == AttachmentFileType.PDF) Icons.Outlined.PictureAsPdf
          else Icons.Outlined.Image,
        contentDescription = attachment.fileType.label,
        tint =
          if (attachment.fileType == AttachmentFileType.PDF) MaterialTheme.colorScheme.error
          else MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(16.dp),
      )
      Text(
        text = attachment.displayName,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f, fill = false),
      )
      val statusIcon =
        when (attachment.driveSyncStatus) {
          DriveSyncStatus.UPLOADED -> Icons.Outlined.CloudDone
          DriveSyncStatus.FAILED -> Icons.Outlined.ErrorOutline
          DriveSyncStatus.PENDING_UPLOAD,
          DriveSyncStatus.UPLOADING -> Icons.Outlined.Schedule
        }
      val statusTint =
        when (attachment.driveSyncStatus) {
          DriveSyncStatus.UPLOADED -> ledgerPalette().credit
          DriveSyncStatus.FAILED -> MaterialTheme.colorScheme.error
          DriveSyncStatus.PENDING_UPLOAD,
          DriveSyncStatus.UPLOADING -> MaterialTheme.colorScheme.secondary
        }
      Icon(
        imageVector = statusIcon,
        contentDescription = attachment.driveSyncStatus.label,
        tint = statusTint,
        modifier = Modifier.size(13.dp),
      )
    }
  }
}

/**
 * Opens a saved PDF attachment with an external viewer via FileProvider.
 * Returns null on success or a user-facing error message if unavailable.
 */
fun openPdfAttachment(context: Context, attachment: CustomerAttachment): String? {
  val file = File(attachment.filePath)
  if (!file.exists()) {
    return "PDF file is not available on this device"
  }
  return runCatching {
    val uri =
      FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file,
      )
    val intent =
      Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, attachment.mimeType.ifBlank { "application/pdf" })
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    context.startActivity(Intent.createChooser(intent, "Open PDF"))
    null
  }.getOrElse {
    "No PDF viewer app found to open this file"
  }
}
