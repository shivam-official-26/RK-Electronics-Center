package com.example.ui.screens

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FolderShared
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.drive.DriveApiResult
import com.example.data.drive.DriveConnectionSnapshot
import com.example.data.drive.DriveTokenResult
import com.example.data.drive.GoogleDriveAuthManager
import com.example.data.drive.InteractiveAuthOutcome
import com.example.data.drive.SharedDocumentItem
import com.example.data.local.PurchaseBillStore
import com.example.data.model.AttachmentFileType
import com.example.data.model.DriveSyncStatus
import com.example.data.model.GoogleDriveBillStoragePlan
import com.example.ui.components.BillCaptureButtonsRow
import com.example.ui.components.DriveUploadStatusBadge
import com.example.ui.components.SectionHeader
import com.example.ui.components.SharedDocumentPreviewDialog
import com.example.ui.components.ledgerPalette
import com.example.ui.util.formatFileSize
import com.example.ui.util.formatShortTimestamp
import com.example.ui.viewmodel.SharedDocFilter
import com.example.ui.viewmodel.SharedDocumentsUiState
import com.example.ui.viewmodel.SharedDocumentsViewModel
import java.io.File
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedDocumentsScreen(
  state: SharedDocumentsUiState,
  viewModel: SharedDocumentsViewModel,
  driveAuthManager: GoogleDriveAuthManager,
  billStore: PurchaseBillStore,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }

  var previewDoc by remember { mutableStateOf<SharedDocumentItem?>(null) }
  var previewFile by remember { mutableStateOf<File?>(null) }
  var previewDownloadError by remember { mutableStateOf<String?>(null) }
  var showSetupGuide by remember { mutableStateOf(false) }

  LaunchedEffect(Unit) {
    viewModel.messages.collect { snackbarHostState.showSnackbar(it) }
  }

  val driveConsentLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
      viewModel.setAuthorizing(false)
      if (result.resultCode == Activity.RESULT_OK) {
        when (val parsed = driveAuthManager.parseAuthorizationIntent(context, result.data)) {
          is DriveTokenResult.Success -> viewModel.onDriveTokenGranted(parsed.accessToken)
          DriveTokenResult.NeedsConsent ->
            viewModel.emitMessage("Google Drive permission is still needed")
          is DriveTokenResult.Error -> viewModel.emitMessage(parsed.message)
        }
      } else {
        viewModel.emitMessage("Google Drive connection cancelled")
      }
    }

  fun startDriveConnect() {
    scope.launch {
      viewModel.setAuthorizing(true)
      when (val outcome = driveAuthManager.startInteractiveAuthorization(context)) {
        is InteractiveAuthOutcome.Authorized -> viewModel.onDriveTokenGranted(outcome.accessToken)
        is InteractiveAuthOutcome.LaunchConsent -> driveConsentLauncher.launch(outcome.request)
        is InteractiveAuthOutcome.Error -> {
          viewModel.setAuthorizing(false)
          viewModel.emitMessage(outcome.message)
        }
      }
    }
  }

  fun openPreview(doc: SharedDocumentItem) {
    previewDoc = doc
    previewDownloadError = null
    previewFile = File(doc.localFilePath).takeIf { it.exists() && it.length() > 0L }
    if (previewFile == null && !doc.driveFileId.isNullOrBlank()) {
      scope.launch {
        when (val res = viewModel.resolveDocumentFile(doc)) {
          is DriveApiResult.Success -> previewFile = res.data
          is DriveApiResult.Failure -> previewDownloadError = res.message
        }
      }
    }
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text(
              text = stringResource(R.string.shared_docs_title),
              style = MaterialTheme.typography.titleLarge,
            )
            Text(
              text = GoogleDriveBillStoragePlan.ACTIVE_FALLBACK_LABEL,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("shared_docs_back")) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.cd_back),
            )
          }
        },
        actions = {
          IconButton(
            onClick = viewModel::uploadQueueNow,
            enabled = !state.connection.isProcessingQueue,
            modifier = Modifier.testTag("shared_docs_refresh_queue"),
          ) {
            Icon(Icons.Outlined.Refresh, contentDescription = "Retry upload queue")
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
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        item {
          DriveConnectionCard(
            connection = state.connection,
            isAuthorizing = state.isAuthorizing,
            onConnectClick = ::startDriveConnect,
            onUploadNowClick = viewModel::uploadQueueNow,
            onClearCacheClick = viewModel::clearTemporaryCache,
          )
        }

        item {
          QueueCountersStrip(connection = state.connection)
        }

        // Collapsible Free Setup Note (honest disclosure of Google Cloud Console steps)
        item {
          Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "Free Google Drive Setup Checklist",
                  style = MaterialTheme.typography.titleSmall,
                  modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { showSetupGuide = !showSetupGuide }) {
                  Text(if (showSetupGuide) "Hide" else "Show")
                  Icon(
                    imageVector =
                      if (showSetupGuide) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                  )
                }
              }
              AnimatedVisibility(visible = showSetupGuide) {
                Column(
                  verticalArrangement = Arrangement.spacedBy(4.dp),
                  modifier = Modifier.padding(top = 6.dp),
                ) {
                  Text(
                    text = "1. Enable Google Drive API (free) in your Firebase/Cloud project.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text = "2. Set OAuth consent screen to Testing mode (free, no verification fees) and add both admin Gmail accounts as Test Users.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text = "3. Confirm Android package name and SHA-1 fingerprint are registered in the OAuth client.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text = "4. Tap Connect Google Drive on the owner phone first so the shared folder is created and shared automatically with your father's Gmail.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }

        item {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(
              title = "Add Scanned Document",
              subtitle = "Queued locally and auto-uploaded to shared Google Drive when online.",
            )
            BillCaptureButtonsRow(
              billStore = billStore,
              onBillCaptured = viewModel::addScannedDocument,
              onError = { msg -> viewModel.emitMessage(msg) },
            )
          }
        }

        item {
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            SharedDocFilter.entries.forEach { filter ->
              FilterChip(
                selected = state.selectedFilter == filter,
                onClick = { viewModel.selectFilter(filter) },
                label = { Text(filter.label) },
                modifier = Modifier.testTag("shared_docs_filter_${filter.name.lowercase()}"),
              )
            }
          }
        }

        if (state.documents.isEmpty()) {
          item {
            Surface(
              shape = MaterialTheme.shapes.large,
              color = MaterialTheme.colorScheme.surface,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.fillMaxWidth().padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Outlined.Description,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(34.dp),
                )
                Text(
                  text = "No documents in this view",
                  style = MaterialTheme.typography.titleMedium,
                )
                Text(
                  text =
                    "Purchase bills, customer Udhaar bills, and scanned PDFs captured on either phone appear here.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        } else {
          items(state.documents, key = { "${it.source.name}_${it.id}" }) { doc ->
            SharedDocumentRowCard(
              doc = doc,
              isDownloading = state.downloadingDocId == doc.id,
              onOpen = { openPreview(doc) },
              onRetry = viewModel::uploadQueueNow,
            )
          }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
      }
    }
  }

  previewDoc?.let { doc ->
    SharedDocumentPreviewDialog(
      title = doc.displayName,
      fileType = doc.fileType,
      mimeType = doc.mimeType,
      fileSizeBytes = doc.fileSizeBytes,
      recordedAt = doc.recordedAt,
      driveStatus = doc.status,
      driveFileId = doc.driveFileId,
      driveWebViewLink = doc.driveWebViewLink,
      uploadedByEmail = doc.uploadedByEmail,
      uploadedAt = doc.uploadedAt,
      uploadError = doc.uploadError,
      caption = doc.captionOrNote,
      resolvedFile = previewFile,
      isDownloading = state.downloadingDocId == doc.id,
      downloadError = previewDownloadError,
      onDownloadFromDrive = {
        previewDownloadError = null
        scope.launch {
          when (val res = viewModel.resolveDocumentFile(doc)) {
            is DriveApiResult.Success -> previewFile = res.data
            is DriveApiResult.Failure -> previewDownloadError = res.message
          }
        }
      },
      onRetryUpload = {
        viewModel.uploadQueueNow()
        previewDoc = null
      },
      onDismiss = {
        previewDoc = null
        previewFile = null
        previewDownloadError = null
      },
    )
  }
}

@Composable
private fun DriveConnectionCard(
  connection: DriveConnectionSnapshot,
  isAuthorizing: Boolean,
  onConnectClick: () -> Unit,
  onUploadNowClick: () -> Unit,
  onClearCacheClick: () -> Unit,
) {
  val palette = ledgerPalette()
  Card(
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    modifier = Modifier.fillMaxWidth().testTag("drive_connection_card"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Box(
          modifier =
            Modifier.size(42.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(
                if (connection.isAuthorized) palette.creditContainer
                else MaterialTheme.colorScheme.primaryContainer
              ),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector =
              if (connection.isAuthorized) Icons.Outlined.FolderShared
              else Icons.Outlined.CloudQueue,
            contentDescription = null,
            tint = if (connection.isAuthorized) palette.credit else MaterialTheme.colorScheme.primary,
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text =
              if (connection.isAuthorized) "Google Drive Connected"
              else "Connect Shared Google Drive",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          )
          Text(
            text =
              if (connection.connectedEmail.isNotBlank()) connection.connectedEmail
              else GoogleDriveBillStoragePlan.ROOT_FOLDER_NAME,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      if (connection.folderConfig.isReady) {
        Text(
          text =
            "Shared folder ready · " +
              if (connection.folderConfig.sharedWithEmail.isNotBlank())
                "Shared with ${connection.folderConfig.sharedWithEmail}"
              else "Add co-admin Gmail in Sync Center to share",
          style = MaterialTheme.typography.bodySmall,
          color = palette.credit,
        )
      }

      if (connection.lastError.isNotBlank()) {
        Text(
          text = connection.lastError,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
        )
      }

      HorizontalDivider()

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "Pending local queue: ${formatFileSize(connection.queue.pendingBytes)}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = "Preview cache: ${formatFileSize(connection.queue.cacheBytes)}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Button(
          onClick = if (connection.isAuthorized) onUploadNowClick else onConnectClick,
          enabled = !isAuthorizing && !connection.isProcessingQueue,
          modifier = Modifier.weight(1f).height(48.dp).testTag("drive_primary_action_button"),
        ) {
          if (isAuthorizing || connection.isProcessingQueue) {
            CircularProgressIndicator(
              modifier = Modifier.size(18.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(if (isAuthorizing) "Connecting…" else "Uploading…")
          } else {
            Icon(
              imageVector =
                if (connection.isAuthorized) Icons.Outlined.CloudUpload else Icons.Outlined.CloudDone,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = if (connection.isAuthorized) "Upload Queue" else "Connect Drive",
              maxLines = 1,
            )
          }
        }
        OutlinedButton(
          onClick = onClearCacheClick,
          enabled = connection.queue.cacheBytes > 0L,
          modifier = Modifier.height(48.dp).testTag("drive_clear_cache_button"),
        ) {
          Icon(
            Icons.Outlined.DeleteSweep,
            contentDescription = "Clear temporary preview cache",
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text("Clear Cache", maxLines = 1)
        }
      }
    }
  }
}

@Composable
private fun QueueCountersStrip(connection: DriveConnectionSnapshot) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    QueueStatBox("Pending", connection.queue.pendingCount, Modifier.weight(1f))
    QueueStatBox("Uploading", connection.queue.uploadingCount, Modifier.weight(1f))
    QueueStatBox("Uploaded", connection.queue.uploadedCount, Modifier.weight(1f))
    QueueStatBox("Failed", connection.queue.failedCount, Modifier.weight(1f))
  }
}

@Composable
private fun QueueStatBox(label: String, count: Int, modifier: Modifier = Modifier) {
  Surface(
    modifier = modifier,
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
        text = count.toString(),
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun SharedDocumentRowCard(
  doc: SharedDocumentItem,
  isDownloading: Boolean,
  onOpen: () -> Unit,
  onRetry: () -> Unit,
) {
  Card(
    onClick = onOpen,
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    modifier = Modifier.fillMaxWidth().testTag("shared_doc_card_${doc.id}"),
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
                if (doc.fileType == AttachmentFileType.PDF)
                  MaterialTheme.colorScheme.errorContainer
                else MaterialTheme.colorScheme.primaryContainer
              ),
          contentAlignment = Alignment.Center,
        ) {
          if (isDownloading) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
          } else {
            Icon(
              imageVector =
                if (doc.fileType == AttachmentFileType.PDF) Icons.Outlined.PictureAsPdf
                else Icons.Outlined.Image,
              contentDescription = doc.fileType.label,
              tint =
                if (doc.fileType == AttachmentFileType.PDF) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.primary,
            )
          }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = doc.displayName,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          val contextText =
            buildList {
              add(doc.category.label)
              if (doc.customerName.isNotBlank()) add(doc.customerName)
              if (doc.supplierName.isNotBlank()) add(doc.supplierName)
              if (doc.transactionLabel.isNotBlank()) add(doc.transactionLabel)
            }.joinToString(" · ")
          Text(
            text = contextText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          val storageMeta =
            buildList {
              add(formatFileSize(doc.fileSizeBytes))
              add(formatShortTimestamp(doc.recordedAt))
              add(if (doc.hasLocalFile) "Cached" else "Drive only")
            }.joinToString(" · ")
          Text(
            text = storageMeta,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        DriveUploadStatusBadge(status = doc.status)
        if (doc.status == DriveSyncStatus.FAILED) {
          TextButton(onClick = onRetry) {
            Text("Retry")
          }
        }
      }

      if (doc.uploadError.isNotBlank() && doc.status != DriveSyncStatus.UPLOADED) {
        Text(
          text = doc.uploadError,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.error,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}
