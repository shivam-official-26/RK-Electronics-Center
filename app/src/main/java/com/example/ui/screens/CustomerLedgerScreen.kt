package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.example.data.drive.DriveApiResult
import com.example.data.drive.DriveUploadQueueManager
import com.example.data.drive.SharedDocumentSource
import com.example.data.local.CustomerAttachmentStore
import com.example.data.model.DriveSyncStatus
import com.example.ui.components.DriveUploadStatusBadge
import com.example.ui.components.SharedDocumentPreviewDialog
import java.io.File
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AttachmentFileType
import com.example.data.model.CustomerAttachment
import com.example.data.model.CustomerSummary
import com.example.data.model.LedgerEntry
import com.example.ui.components.AttachmentPreviewDialog
import com.example.ui.components.CustomerBalanceBadge
import com.example.ui.components.SavedAttachmentChip
import com.example.ui.components.ledgerPalette
import com.example.ui.components.openPdfAttachment
import com.example.ui.util.formatFileSize
import com.example.ui.util.formatInrFromPaise
import com.example.ui.util.formatShortTimestamp
import com.example.ui.util.formatSignedBalanceInr
import com.example.ui.viewmodel.CustomerLedgerUiState
import com.example.ui.viewmodel.CustomerLedgerViewModel
import com.example.ui.viewmodel.LedgerUiEvent
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerLedgerScreen(
  state: CustomerLedgerUiState,
  viewModel: CustomerLedgerViewModel,
  attachmentStore: CustomerAttachmentStore,
  driveQueueManager: DriveUploadQueueManager,
  onEditCustomer: (String) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }
  val palette = ledgerPalette()

  var selectedTab by remember { mutableIntStateOf(0) }
  var showDebitDialog by remember { mutableStateOf(false) }
  var showPaymentDialog by remember { mutableStateOf(false) }
  var reversingEntry by remember { mutableStateOf<LedgerEntry?>(null) }
  var adjustingRefEntry by remember { mutableStateOf<LedgerEntry?>(null) }
  var showAdjustmentDialog by remember { mutableStateOf(false) }
  var pendingAttachmentEntryId by remember { mutableStateOf<String?>(null) }
  var pendingCameraFile by remember { mutableStateOf<File?>(null) }
  var previewAttachment by remember { mutableStateOf<CustomerAttachment?>(null) }
  var previewResolvedFile by remember { mutableStateOf<File?>(null) }
  var previewIsDownloading by remember { mutableStateOf(false) }
  var previewDownloadError by remember { mutableStateOf<String?>(null) }
  var showTopMenu by remember { mutableStateOf(false) }

  val tabs = listOf("Ledger", "Purchases", "Payments", "Docs")

  val takePictureLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
      val file = pendingCameraFile
      pendingCameraFile = null
      val entryId = pendingAttachmentEntryId
      pendingAttachmentEntryId = null
      if (success && file != null) {
        viewModel.attachCapturedPhoto(file, entryId)
      } else {
        file?.delete()
      }
    }

  val launchCamera = {
    runCatching {
      val (uri, file) = attachmentStore.createCameraCaptureUri()
      pendingCameraFile = file
      takePictureLauncher.launch(uri)
    }.onFailure {
      pendingAttachmentEntryId = null
      scope.launch { snackbarHostState.showSnackbar("Camera unavailable on this device") }
    }
    Unit
  }

  val cameraPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) launchCamera()
      else {
        pendingAttachmentEntryId = null
        scope.launch { snackbarHostState.showSnackbar("Camera permission is needed to snap a bill photo") }
      }
    }

  val photoPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      if (uri != null) {
        viewModel.attachToExisting(uri, forcePdfHint = false, entryId = pendingAttachmentEntryId)
      }
      pendingAttachmentEntryId = null
    }
  val pdfPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) {
        viewModel.attachToExisting(uri, forcePdfHint = true, entryId = pendingAttachmentEntryId)
      }
      pendingAttachmentEntryId = null
    }

  LaunchedEffect(Unit) {
    viewModel.events.collect { event ->
      when (event) {
        is LedgerUiEvent.Message -> snackbarHostState.showSnackbar(event.text)
      }
    }
  }

  val openAttachment: (CustomerAttachment) -> Unit = { attachment ->
    previewAttachment = attachment
    previewDownloadError = null
    val local = File(attachment.filePath).takeIf { it.exists() && it.length() > 0L }
    previewResolvedFile = local
    if (local == null && !attachment.driveFileId.isNullOrBlank()) {
      previewIsDownloading = true
      scope.launch {
        when (
          val res =
            driveQueueManager.resolveOrDownloadFile(
              driveFileId = attachment.driveFileId,
              localPath = attachment.filePath,
              mimeType = attachment.mimeType,
              displayName = attachment.displayName,
              expectedSizeBytes = attachment.fileSizeBytes,
              source = SharedDocumentSource.CUSTOMER_ATTACHMENT,
              attachmentId = attachment.id,
            )
        ) {
          is DriveApiResult.Success -> previewResolvedFile = res.data
          is DriveApiResult.Failure -> previewDownloadError = res.message
        }
        previewIsDownloading = false
      }
    }
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      val detail = state.detail
      TopAppBar(
        title = {
          Column {
            Text(
              text = detail?.customer?.name ?: "Customer Ledger",
              style = MaterialTheme.typography.titleLarge,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (detail != null) {
              Text(
                text = "${detail.customer.customerType.label} · ${detail.customer.phone}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
              )
            }
          }
        },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("ledger_back_button")) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.cd_back),
            )
          }
        },
        actions = {
          if (detail != null) {
            IconButton(
              onClick = { onEditCustomer(detail.customer.id) },
              modifier = Modifier.testTag("ledger_edit_customer_button"),
            ) {
              Icon(Icons.Outlined.Edit, contentDescription = "Edit customer")
            }
            Box {
              IconButton(onClick = { showTopMenu = true }) {
                Icon(Icons.Outlined.MoreVert, contentDescription = "More options")
              }
              DropdownMenu(expanded = showTopMenu, onDismissRequest = { showTopMenu = false }) {
                DropdownMenuItem(
                  text = { Text("Record Adjustment") },
                  leadingIcon = { Icon(Icons.Outlined.Tune, contentDescription = null) },
                  onClick = {
                    showTopMenu = false
                    adjustingRefEntry = null
                    showAdjustmentDialog = true
                  },
                )
                DropdownMenuItem(
                  text = {
                    Text(if (detail.customer.isArchived) "Restore Customer" else "Archive Customer")
                  },
                  leadingIcon = {
                    Icon(
                      if (detail.customer.isArchived) Icons.Outlined.Unarchive
                      else Icons.Outlined.Archive,
                      contentDescription = null,
                    )
                  },
                  onClick = {
                    showTopMenu = false
                    viewModel.setArchived(!detail.customer.isArchived)
                  },
                )
              }
            }
          }
        },
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
          ),
      )
    },
  ) { innerPadding ->
    if (state.isLoading) {
      Box(
        modifier = Modifier.fillMaxSize().padding(innerPadding),
        contentAlignment = Alignment.Center,
      ) {
        CircularProgressIndicator()
      }
      return@Scaffold
    }

    val detail = state.detail
    if (detail == null) {
      Box(
        modifier = Modifier.fillMaxSize().padding(innerPadding),
        contentAlignment = Alignment.Center,
      ) {
        Text("Customer record not found")
      }
      return@Scaffold
    }

    val customer = detail.customer

    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        // Outstanding Balance Summary Card
        item {
          BalanceSummaryCard(
            customer = customer,
            onCall = {
              runCatching {
                context.startActivity(
                  Intent(Intent.ACTION_DIAL, Uri.parse("tel:${customer.phone}"))
                )
              }
            },
          )
        }

        // Action Buttons Row (Red Debit / Green Credit)
        item {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Button(
              onClick = { showDebitDialog = true },
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = palette.debit,
                  contentColor = MaterialTheme.colorScheme.surface,
                ),
              modifier = Modifier.weight(1f).height(48.dp).testTag("ledger_add_debit_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.ArrowUpward,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("Give Debit", maxLines = 1)
            }
            Button(
              onClick = { showPaymentDialog = true },
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = palette.credit,
                  contentColor = MaterialTheme.colorScheme.surface,
                ),
              modifier = Modifier.weight(1f).height(48.dp).testTag("ledger_add_payment_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.ArrowDownward,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("Receive Pay", maxLines = 1)
            }
          }
        }

        // Separation clarity note
        item {
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text =
                "Financial entries are immutable and separate from stock movements. Corrections use reversals or adjustments.",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
          }
        }

        // Tabs
        item {
          PrimaryTabRow(
            selectedTabIndex = selectedTab,
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)),
          ) {
            tabs.forEachIndexed { index, title ->
              val badge =
                when (index) {
                  0 -> detail.entriesChronological.size
                  1 -> detail.purchaseEntries.size
                  2 -> detail.paymentEntries.size
                  else -> detail.attachments.size
                }
              Tab(
                selected = selectedTab == index,
                onClick = { selectedTab = index },
                text = {
                  Text(
                    text = "$title ($badge)",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium,
                  )
                },
                modifier = Modifier.testTag("ledger_tab_${title.lowercase()}"),
              )
            }
          }
        }

        when (selectedTab) {
          0 -> {
            if (detail.entriesNewestFirst.isEmpty()) {
              item {
                EmptyLedgerNotice(
                  message =
                    "No transactions yet. Tap 'Give Debit' for a credit sale/debit or 'Receive Pay' for a payment."
                )
              }
            } else {
              items(detail.entriesNewestFirst, key = { it.id }) { entry ->
                LedgerEntryCard(
                  entry = entry,
                  onReverse = { reversingEntry = entry },
                  onAdjust = {
                    adjustingRefEntry = entry
                    showAdjustmentDialog = true
                  },
                  onAttachPhoto = {
                    pendingAttachmentEntryId = entry.id
                    photoPicker.launch(
                      PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                  },
                  onAttachPdf = {
                    pendingAttachmentEntryId = entry.id
                    pdfPicker.launch(arrayOf("application/pdf"))
                  },
                  onOpenAttachment = openAttachment,
                )
              }
            }
            // Opening Balance anchor row
            item {
              OpeningBalanceAnchorRow(openingBalancePaise = customer.openingBalancePaise)
            }
          }
          1 -> {
            if (detail.purchaseEntries.isEmpty()) {
              item { EmptyLedgerNotice(message = "No credit sales or debit purchases recorded yet.") }
            } else {
              items(detail.purchaseEntries, key = { "p_${it.id}" }) { entry ->
                LedgerEntryCard(
                  entry = entry,
                  onReverse = { reversingEntry = entry },
                  onAdjust = {
                    adjustingRefEntry = entry
                    showAdjustmentDialog = true
                  },
                  onAttachPhoto = {
                    pendingAttachmentEntryId = entry.id
                    photoPicker.launch(
                      PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                  },
                  onAttachPdf = {
                    pendingAttachmentEntryId = entry.id
                    pdfPicker.launch(arrayOf("application/pdf"))
                  },
                  onOpenAttachment = openAttachment,
                )
              }
            }
          }
          2 -> {
            if (detail.paymentEntries.isEmpty()) {
              item { EmptyLedgerNotice(message = "No payments received yet.") }
            } else {
              items(detail.paymentEntries, key = { "pay_${it.id}" }) { entry ->
                LedgerEntryCard(
                  entry = entry,
                  onReverse = { reversingEntry = entry },
                  onAdjust = {
                    adjustingRefEntry = entry
                    showAdjustmentDialog = true
                  },
                  onAttachPhoto = {
                    pendingAttachmentEntryId = entry.id
                    photoPicker.launch(
                      PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                  },
                  onAttachPdf = {
                    pendingAttachmentEntryId = entry.id
                    pdfPicker.launch(arrayOf("application/pdf"))
                  },
                  onOpenAttachment = openAttachment,
                )
              }
            }
          }
          else -> {
            item {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                OutlinedButton(
                  onClick = {
                    pendingAttachmentEntryId = null
                    val hasPerm =
                      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                        PackageManager.PERMISSION_GRANTED
                    if (hasPerm) launchCamera()
                    else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                  },
                  modifier = Modifier.weight(1f).testTag("customer_add_camera_button"),
                ) {
                  Icon(
                    Icons.Outlined.CameraAlt,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                  Text("Camera", maxLines = 1)
                }
                OutlinedButton(
                  onClick = {
                    pendingAttachmentEntryId = null
                    photoPicker.launch(
                      PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                  },
                  modifier = Modifier.weight(1f).testTag("customer_add_photo_button"),
                ) {
                  Icon(
                    Icons.Outlined.AddPhotoAlternate,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                  Text("Gallery", maxLines = 1)
                }
                OutlinedButton(
                  onClick = {
                    pendingAttachmentEntryId = null
                    pdfPicker.launch(arrayOf("application/pdf"))
                  },
                  modifier = Modifier.weight(1f).testTag("customer_add_pdf_button"),
                ) {
                  Icon(
                    Icons.Outlined.PictureAsPdf,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                  Text("PDF", maxLines = 1)
                }
              }
            }
            if (detail.attachments.isEmpty()) {
              item {
                EmptyLedgerNotice(
                  message = "Attach handwritten bill photos or PDF documents to this customer or any ledger entry."
                )
              }
            } else {
              items(detail.attachments, key = { it.id }) { attachment ->
                CustomerAttachmentCard(
                  attachment = attachment,
                  onClick = { openAttachment(attachment) },
                )
              }
            }
          }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
      }
    }
  }

  if (showDebitDialog) {
    DebitEntryDialog(
      availableProducts = state.availableProducts,
      viewModel = viewModel,
      isBusy = state.isBusy,
      onDismiss = { showDebitDialog = false },
    )
  }

  if (showPaymentDialog && state.detail != null) {
    PaymentEntryDialog(
      currentOutstandingPaise = state.detail.customer.outstandingPaise,
      viewModel = viewModel,
      isBusy = state.isBusy,
      onDismiss = { showPaymentDialog = false },
    )
  }

  reversingEntry?.let { entry ->
    ReverseEntryDialog(
      entry = entry,
      isBusy = state.isBusy,
      onConfirm = { reason, onError ->
        viewModel.reverseEntry(entry, reason, onError)
      },
      onDismiss = { reversingEntry = null },
    )
  }

  if (showAdjustmentDialog) {
    AdjustmentEntryDialog(
      referenceEntry = adjustingRefEntry,
      isBusy = state.isBusy,
      onConfirm = { type, amountPaise, reason, note, onError ->
        viewModel.recordAdjustment(
          entryType = type,
          amountPaise = amountPaise,
          reason = reason,
          note = note,
          referenceEntryId = adjustingRefEntry?.id,
          onComplete = onError,
        )
      },
      onDismiss = {
        showAdjustmentDialog = false
        adjustingRefEntry = null
      },
    )
  }

  previewAttachment?.let { attachment ->
    SharedDocumentPreviewDialog(
      title = attachment.displayName,
      fileType = attachment.fileType,
      mimeType = attachment.mimeType,
      fileSizeBytes = attachment.fileSizeBytes,
      recordedAt = attachment.recordedAt,
      driveStatus = attachment.driveSyncStatus,
      driveFileId = attachment.driveFileId,
      driveWebViewLink = attachment.driveWebViewLink,
      uploadedByEmail = attachment.driveUploadedByEmail,
      uploadedAt = attachment.driveUploadedAt,
      uploadError = attachment.driveUploadError,
      caption = attachment.caption,
      resolvedFile = previewResolvedFile,
      isDownloading = previewIsDownloading,
      downloadError = previewDownloadError,
      onDownloadFromDrive = {
        previewDownloadError = null
        previewIsDownloading = true
        scope.launch {
          when (
            val res =
              driveQueueManager.resolveOrDownloadFile(
                driveFileId = attachment.driveFileId,
                localPath = attachment.filePath,
                mimeType = attachment.mimeType,
                displayName = attachment.displayName,
                expectedSizeBytes = attachment.fileSizeBytes,
                source = SharedDocumentSource.CUSTOMER_ATTACHMENT,
                attachmentId = attachment.id,
              )
          ) {
            is DriveApiResult.Success -> previewResolvedFile = res.data
            is DriveApiResult.Failure -> previewDownloadError = res.message
          }
          previewIsDownloading = false
        }
      },
      onRetryUpload = {
        driveQueueManager.triggerImmediateUploadAsync()
        previewAttachment = null
        previewResolvedFile = null
      },
      onDismiss = {
        previewAttachment = null
        previewResolvedFile = null
        previewDownloadError = null
      },
    )
  }
}

@Composable
private fun BalanceSummaryCard(
  customer: CustomerSummary,
  onCall: () -> Unit,
) {
  val palette = ledgerPalette()
  val accentColor = if (customer.outstandingPaise > 0L) palette.debit else palette.credit

  Card(
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Net Outstanding Balance",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = formatInrFromPaise(kotlin.math.abs(customer.outstandingPaise)),
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            color = accentColor,
            modifier = Modifier.testTag("ledger_outstanding_amount"),
          )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
          CustomerBalanceBadge(outstandingPaise = customer.outstandingPaise)
          if (customer.phone.isNotBlank()) {
            TextButton(onClick = onCall) {
              Icon(Icons.Outlined.Phone, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Call")
            }
          }
        }
      }

      if (customer.address.isNotBlank() || customer.notes.isNotBlank()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          if (customer.address.isNotBlank()) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                Icons.Outlined.LocationOn,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = customer.address,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          if (customer.notes.isNotBlank()) {
            Text(
              text = customer.notes,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      HorizontalDivider()

      // Explicit formula strip: Opening + Debits - Credits = Outstanding
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        FormulaMetric(
          label = "Opening",
          value = formatInrFromPaise(customer.openingBalancePaise, includeDecimals = false),
          color = MaterialTheme.colorScheme.onSurface,
        )
        FormulaMetric(
          label = "+ Debits (Red)",
          value = formatInrFromPaise(customer.totalDebitsPaise, includeDecimals = false),
          color = palette.debit,
        )
        FormulaMetric(
          label = "− Credits (Green)",
          value = formatInrFromPaise(customer.totalCreditsPaise, includeDecimals = false),
          color = palette.credit,
        )
      }
    }
  }
}

@Composable
private fun FormulaMetric(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
      color = color,
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LedgerEntryCard(
  entry: LedgerEntry,
  onReverse: (() -> Unit)? = null,
  onAdjust: (() -> Unit)? = null,
  onAttachPhoto: (() -> Unit)? = null,
  onAttachPdf: (() -> Unit)? = null,
  onOpenAttachment: ((CustomerAttachment) -> Unit)? = null,
  showCustomerName: Boolean = false,
  onClick: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val palette = ledgerPalette()
  val accentColor = if (entry.isDebit) palette.debit else palette.credit
  val containerColor = if (entry.isDebit) palette.debitContainer else palette.creditContainer
  var menuOpen by remember { mutableStateOf(false) }

  Card(
    onClick = onClick ?: {},
    enabled = onClick != null,
    modifier = modifier.fillMaxWidth().testTag("ledger_entry_${entry.id}"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.28f)),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
      // Bold semantic RED / GREEN side bar
      Box(
        modifier =
          Modifier.width(5.dp)
            .fillMaxHeight()
            .background(accentColor.copy(alpha = if (entry.isReversed) 0.35f else 1f))
      )
      Column(
        modifier = Modifier.weight(1f).padding(start = 12.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.Top,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Surface(shape = RoundedCornerShape(4.dp), color = containerColor) {
                Text(
                  text = if (entry.isDebit) "DEBIT" else "CREDIT",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                  color = accentColor,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
              Text(
                text = entry.entryKind.label,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              if (entry.isReversed) {
                Surface(
                  shape = RoundedCornerShape(4.dp),
                  color = MaterialTheme.colorScheme.surfaceContainerHighest,
                ) {
                  Text(
                    text = "Reversed",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                  )
                }
              }
            }
            if (showCustomerName && entry.customerName.isNotBlank()) {
              Text(
                text = entry.customerName,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
            val metaParts =
              buildList {
                entry.paymentMethod?.let { add(it.label) }
                if (entry.referenceNumber.isNotBlank()) add("Ref: ${entry.referenceNumber}")
                add(formatShortTimestamp(entry.recordedAt))
              }
            Text(
              text = metaParts.joinToString(" · "),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          Row(verticalAlignment = Alignment.CenterVertically) {
            Column(horizontalAlignment = Alignment.End) {
              Text(
                text =
                  (if (entry.isDebit) "+" else "−") + formatInrFromPaise(entry.amountPaise),
                style =
                  MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    textDecoration =
                      if (entry.isReversed) TextDecoration.LineThrough else TextDecoration.None,
                  ),
                color = accentColor,
              )
              Text(
                text = "Bal: ${formatSignedBalanceInr(entry.runningBalanceAfterPaise)}",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            if (onReverse != null || onAdjust != null || onAttachPhoto != null || onAttachPdf != null) {
              Box {
                IconButton(onClick = { menuOpen = true }) {
                  Icon(
                    Icons.Outlined.MoreVert,
                    contentDescription = "Transaction actions",
                    modifier = Modifier.size(18.dp),
                  )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                  if (onAttachPhoto != null) {
                    DropdownMenuItem(
                      text = { Text("Attach Bill Photo") },
                      leadingIcon = { Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null) },
                      onClick = {
                        menuOpen = false
                        onAttachPhoto()
                      },
                    )
                  }
                  if (onAttachPdf != null) {
                    DropdownMenuItem(
                      text = { Text("Attach PDF") },
                      leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, contentDescription = null) },
                      onClick = {
                        menuOpen = false
                        onAttachPdf()
                      },
                    )
                  }
                  if (onAdjust != null) {
                    DropdownMenuItem(
                      text = { Text("Record Adjustment") },
                      leadingIcon = { Icon(Icons.Outlined.Tune, contentDescription = null) },
                      onClick = {
                        menuOpen = false
                        onAdjust()
                      },
                    )
                  }
                  if (onReverse != null && entry.canReverse) {
                    DropdownMenuItem(
                      text = { Text("Reverse Entry") },
                      leadingIcon = {
                        Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = null)
                      },
                      onClick = {
                        menuOpen = false
                        onReverse()
                      },
                    )
                  }
                }
              }
            }
          }
        }

        if (entry.items.isNotEmpty()) {
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth().padding(end = 4.dp),
          ) {
            Column(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
              verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
              entry.items.forEach { item ->
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(
                    text = "${item.productNameSnapshot} × ${item.quantity} ${item.productUnitSnapshot}",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(
                    text = formatInrFromPaise(item.lineTotalPaise),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                  )
                }
              }
            }
          }
        }

        if (entry.note.isNotBlank()) {
          Text(
            text = entry.note,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
        if (entry.reason.isNotBlank()) {
          Text(
            text = "Reason: ${entry.reason}",
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        if (entry.attachments.isNotEmpty() && onOpenAttachment != null) {
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            entry.attachments.forEach { attachment ->
              SavedAttachmentChip(
                attachment = attachment,
                onClick = { onOpenAttachment(attachment) },
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun OpeningBalanceAnchorRow(openingBalancePaise: Long) {
  Surface(
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceContainer,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column {
        Text(
          text = "Opening Balance",
          style = MaterialTheme.typography.titleSmall,
        )
        Text(
          text = "Starting balance when customer profile was created",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Text(
        text = formatSignedBalanceInr(openingBalancePaise),
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
      )
    }
  }
}

@Composable
private fun CustomerAttachmentCard(
  attachment: CustomerAttachment,
  onClick: () -> Unit,
) {
  Card(
    onClick = onClick,
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier =
          Modifier.size(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
              if (attachment.fileType == AttachmentFileType.PDF)
                MaterialTheme.colorScheme.errorContainer
              else MaterialTheme.colorScheme.primaryContainer
            ),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector =
            if (attachment.fileType == AttachmentFileType.PDF) Icons.Outlined.PictureAsPdf
            else Icons.Outlined.Image,
          contentDescription = attachment.fileType.label,
          tint =
            if (attachment.fileType == AttachmentFileType.PDF) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.primary,
        )
      }
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = attachment.displayName,
          style = MaterialTheme.typography.titleSmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        val scopeLabel =
          if (attachment.udhaarEntryId == null) "Customer Profile Doc"
          else "Transaction Attachment"
        Text(
          text =
            "$scopeLabel · ${formatFileSize(attachment.fileSizeBytes)} · ${formatShortTimestamp(attachment.recordedAt)}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        DriveUploadStatusBadge(status = attachment.driveSyncStatus)
        if (attachment.driveUploadError.isNotBlank() && attachment.driveSyncStatus != DriveSyncStatus.UPLOADED) {
          Text(
            text = attachment.driveUploadError,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      Icon(
        imageVector = Icons.Outlined.AttachFile,
        contentDescription = "Open attachment",
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun EmptyLedgerNotice(message: String) {
  Surface(
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(
        imageVector = Icons.Outlined.Description,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(28.dp),
      )
      Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
