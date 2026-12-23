package com.example.ui.components

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.data.local.PurchaseBillStore
import com.example.data.model.AttachmentFileType
import com.example.data.model.BillAttachment
import com.example.data.model.BillAttachmentDraft
import com.example.data.model.GoogleDriveBillStoragePlan
import com.example.ui.util.formatFileSize
import com.example.ui.util.formatShortTimestamp
import java.io.File
import kotlinx.coroutines.launch

@Composable
fun BillCaptureButtonsRow(
  billStore: PurchaseBillStore,
  onBillCaptured: (BillAttachmentDraft) -> Unit,
  onError: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var pendingCameraFile by remember { mutableStateOf<File?>(null) }

  val takePictureLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
      val file = pendingCameraFile
      pendingCameraFile = null
      if (success && file != null) {
        scope.launch {
          val stored = billStore.saveCapturedPhotoFile(file)
          if (stored != null) {
            onBillCaptured(
              BillAttachmentDraft(
                localFilePath = stored.localFilePath,
                displayName = stored.displayName,
                mimeType = stored.mimeType,
                fileType = AttachmentFileType.IMAGE,
                fileSizeBytes = stored.sizeBytes,
                sha256Checksum = stored.sha256Checksum,
              )
            )
          } else {
            onError("Could not save captured bill photo")
          }
        }
      } else {
        file?.delete()
      }
    }

  val launchCamera = {
    runCatching {
      val (uri: Uri, file: File) = billStore.createCameraCaptureUri()
      pendingCameraFile = file
      takePictureLauncher.launch(uri)
    }.onFailure {
      onError("Camera unavailable on this device")
    }
    Unit
  }

  val cameraPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) launchCamera()
      else onError("Camera permission is needed to snap a bill photo")
    }

  val photoPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      if (uri != null) {
        scope.launch {
          val stored = billStore.saveBillFromUri(uri, forcePdfHint = false)
          if (stored != null) {
            onBillCaptured(
              BillAttachmentDraft(
                localFilePath = stored.localFilePath,
                displayName = stored.displayName,
                mimeType = stored.mimeType,
                fileType = if (stored.isPdf) AttachmentFileType.PDF else AttachmentFileType.IMAGE,
                fileSizeBytes = stored.sizeBytes,
                sha256Checksum = stored.sha256Checksum,
              )
            )
          } else {
            onError("Could not read selected bill photo")
          }
        }
      }
    }

  val pdfPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) {
        scope.launch {
          val stored = billStore.saveBillFromUri(uri, forcePdfHint = true)
          if (stored != null) {
            onBillCaptured(
              BillAttachmentDraft(
                localFilePath = stored.localFilePath,
                displayName = stored.displayName,
                mimeType = stored.mimeType,
                fileType = AttachmentFileType.PDF,
                fileSizeBytes = stored.sizeBytes,
                sha256Checksum = stored.sha256Checksum,
              )
            )
          } else {
            onError("Could not read selected PDF bill")
          }
        }
      }
    }

  Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    OutlinedButton(
      onClick = {
        val hasPerm =
          ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (hasPerm) launchCamera()
        else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
      },
      modifier = Modifier.weight(1f).testTag("bill_capture_camera"),
    ) {
      Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(4.dp))
      Text("Camera", maxLines = 1)
    }
    OutlinedButton(
      onClick = {
        photoPickerLauncher.launch(
          PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
      },
      modifier = Modifier.weight(1f).testTag("bill_capture_gallery"),
    ) {
      Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(4.dp))
      Text("Gallery", maxLines = 1)
    }
    OutlinedButton(
      onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
      modifier = Modifier.weight(1f).testTag("bill_capture_pdf"),
    ) {
      Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(4.dp))
      Text("PDF", maxLines = 1)
    }
  }
}

@Composable
fun BillAttachmentCard(
  bill: BillAttachment,
  onPreview: () -> Unit,
  onVerifyClick: () -> Unit,
  onLinkToPurchase: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val palette = ledgerPalette()
  Card(
    onClick = onPreview,
    modifier = modifier.fillMaxWidth().testTag("bill_card_${bill.id}"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Box(
          modifier =
            Modifier.size(44.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(
                if (bill.fileType == AttachmentFileType.PDF)
                  MaterialTheme.colorScheme.errorContainer
                else MaterialTheme.colorScheme.primaryContainer
              ),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector =
              if (bill.fileType == AttachmentFileType.PDF) Icons.Outlined.PictureAsPdf
              else Icons.Outlined.Image,
            contentDescription = bill.fileType.label,
            tint =
              if (bill.fileType == AttachmentFileType.PDF) MaterialTheme.colorScheme.error
              else MaterialTheme.colorScheme.primary,
          )
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = bill.displayName,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          val meta =
            buildList {
              add(formatFileSize(bill.fileSizeBytes))
              add(bill.storageProvider.label)
              if (bill.sha256Checksum.isNotBlank()) add("#${bill.sha256Checksum.take(8)}")
            }.joinToString(" · ")
          Text(
            text = meta,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Surface(
            shape = RoundedCornerShape(50),
            color =
              if (bill.isLinkedToPurchase) MaterialTheme.colorScheme.primaryContainer
              else MaterialTheme.colorScheme.surfaceContainerHigh,
          ) {
            Text(
              text =
                if (bill.isLinkedToPurchase) "Linked · ${bill.purchaseInvoiceRef.ifBlank { "Purchase" }}"
                else "Unlinked (No Stock/Bal Impact)",
              style = MaterialTheme.typography.labelSmall,
              color =
                if (bill.isLinkedToPurchase) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          Surface(
            shape = RoundedCornerShape(50),
            color =
              if (bill.isVerified) palette.creditContainer
              else MaterialTheme.colorScheme.secondaryContainer,
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
              if (bill.isVerified) {
                Icon(
                  Icons.Outlined.CheckCircle,
                  contentDescription = null,
                  tint = palette.credit,
                  modifier = Modifier.size(12.dp),
                )
              }
              Text(
                text = if (bill.isVerified) "Verified" else "Needs Verify",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = if (bill.isVerified) palette.credit else MaterialTheme.colorScheme.secondary,
              )
            }
          }
        }
      }

      if (bill.verificationNote.isNotBlank()) {
        Text(
          text = "Check note: ${bill.verificationNote}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(onClick = onVerifyClick, modifier = Modifier.weight(1f)) {
          Icon(Icons.Outlined.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(if (bill.isVerified) "Edit Check" else "Verify Bill")
        }
        if (onLinkToPurchase != null && !bill.isLinkedToPurchase) {
          Button(onClick = onLinkToPurchase, modifier = Modifier.weight(1f)) {
            Text("Create Purchase")
          }
        }
      }
    }
  }
}

@Composable
fun BillPreviewAndVerifyDialog(
  bill: BillAttachment,
  onSaveVerification: (verified: Boolean, note: String) -> Unit,
  onDismiss: () -> Unit,
) {
  var isVerified by remember(bill.id) { mutableStateOf(bill.isVerified) }
  var note by remember(bill.id) { mutableStateOf(bill.verificationNote) }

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
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = bill.displayName,
              style = MaterialTheme.typography.titleMedium,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "${formatFileSize(bill.fileSizeBytes)} · ${formatShortTimestamp(bill.recordedAt)}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          IconButton(onClick = onDismiss) {
            Icon(Icons.Outlined.Close, contentDescription = "Close")
          }
        }

        Box(
          modifier =
            Modifier.fillMaxWidth()
              .weight(1f)
              .clip(MaterialTheme.shapes.medium)
              .background(MaterialTheme.colorScheme.surfaceContainerLowest),
          contentAlignment = Alignment.Center,
        ) {
          val file = File(bill.localFilePath)
          if (bill.fileType == AttachmentFileType.IMAGE && file.exists()) {
            AsyncImage(
              model = file,
              contentDescription = bill.displayName,
              contentScale = ContentScale.Fit,
              modifier = Modifier.fillMaxSize(),
            )
          } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
              Icon(
                imageVector =
                  if (bill.fileType == AttachmentFileType.PDF) Icons.Outlined.PictureAsPdf
                  else Icons.Outlined.Description,
                contentDescription = null,
                modifier = Modifier.size(44.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Spacer(modifier = Modifier.height(6.dp))
              Text(
                text =
                  if (bill.fileType == AttachmentFileType.PDF) "PDF Document (${formatFileSize(bill.fileSizeBytes)})"
                  else "File not available on this device",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = "Manual Verification",
              style = MaterialTheme.typography.titleSmall,
            )
            OutlinedTextField(
              value = note,
              onValueChange = { note = it },
              label = { Text("Verification note (bill no., checked totals, remarks)") },
              maxLines = 2,
              modifier = Modifier.fillMaxWidth(),
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              OutlinedButton(
                onClick = {
                  onSaveVerification(false, note)
                  onDismiss()
                },
                modifier = Modifier.weight(1f),
              ) {
                Text("Needs Review")
              }
              Button(
                onClick = {
                  isVerified = true
                  onSaveVerification(isVerified, note)
                  onDismiss()
                },
                modifier = Modifier.weight(1f).testTag("bill_mark_verified_button"),
              ) {
                Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Mark Verified")
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun GoogleDriveStoragePlanCard(modifier: Modifier = Modifier) {
  Card(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Outlined.CloudQueue,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(20.dp),
        )
        Text(
          text = "Bill Storage · Free Google Drive Plan",
          style = MaterialTheme.typography.titleSmall,
        )
      }
      Text(
        text = GoogleDriveBillStoragePlan.ACTIVE_FALLBACK_LABEL,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.primary,
      )
      Text(
        text = GoogleDriveBillStoragePlan.PLAN_SUMMARY,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = "Planned path: ${GoogleDriveBillStoragePlan.ROOT_FOLDER_NAME} / ${GoogleDriveBillStoragePlan.BILLS_SUBFOLDER_NAME} · Scope: drive.file",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

fun openBillPdf(context: Context, bill: BillAttachment): String? {
  val file = File(bill.localFilePath)
  if (!file.exists()) return "PDF file not available on this device"
  return runCatching {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent =
      Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, bill.mimeType.ifBlank { "application/pdf" })
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    context.startActivity(Intent.createChooser(intent, "Open Bill PDF"))
    null
  }.getOrElse {
    "No PDF viewer app found to open this bill"
  }
}
