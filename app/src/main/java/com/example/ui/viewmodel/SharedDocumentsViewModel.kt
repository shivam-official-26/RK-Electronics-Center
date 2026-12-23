package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.drive.DriveApiResult
import com.example.data.drive.DriveConnectionSnapshot
import com.example.data.drive.DriveUploadQueueManager
import com.example.data.drive.SharedDocumentItem
import com.example.data.drive.SharedDocumentSource
import com.example.data.model.BillAttachmentDraft
import com.example.data.model.DriveSyncStatus
import com.example.data.model.PurchaseResult
import com.example.data.model.SharedDocumentCategory
import com.example.data.repository.PurchaseSupplierRepository
import com.example.ui.util.formatFileSize
import java.io.File
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class SharedDocFilter(val label: String) {
  ALL("All"),
  PURCHASE_BILLS("Purchase Bills"),
  CUSTOMER_BILLS("Customer Bills"),
  SCANNED("Scanned Docs"),
  NEEDS_UPLOAD("Needs Upload"),
}

data class SharedDocumentsUiState(
  val connection: DriveConnectionSnapshot = DriveConnectionSnapshot(),
  val documents: List<SharedDocumentItem> = emptyList(),
  val selectedFilter: SharedDocFilter = SharedDocFilter.ALL,
  val isAuthorizing: Boolean = false,
  val downloadingDocId: String? = null,
)

class SharedDocumentsViewModel(
  private val driveQueueManager: DriveUploadQueueManager,
  private val purchaseSupplierRepository: PurchaseSupplierRepository,
) : ViewModel() {

  private val selectedFilter = MutableStateFlow(SharedDocFilter.ALL)
  private val isAuthorizing = MutableStateFlow(false)
  private val downloadingDocId = MutableStateFlow<String?>(null)
  private val _messages = MutableSharedFlow<String>()
  val messages: SharedFlow<String> = _messages.asSharedFlow()

  val uiState: StateFlow<SharedDocumentsUiState> =
    combine(
      driveQueueManager.connectionSnapshot,
      driveQueueManager.sharedDocuments,
      selectedFilter,
      isAuthorizing,
      downloadingDocId,
    ) { conn, docs, filter, authorizing, dlId ->
      val filtered =
        when (filter) {
          SharedDocFilter.ALL -> docs
          SharedDocFilter.PURCHASE_BILLS ->
            docs.filter { it.category == SharedDocumentCategory.PURCHASE_BILL }
          SharedDocFilter.CUSTOMER_BILLS ->
            docs.filter { it.category == SharedDocumentCategory.CUSTOMER_BILL }
          SharedDocFilter.SCANNED ->
            docs.filter {
              it.category == SharedDocumentCategory.SCANNED_DOCUMENT ||
                it.category == SharedDocumentCategory.OTHER
            }
          SharedDocFilter.NEEDS_UPLOAD ->
            docs.filter {
              it.status == DriveSyncStatus.PENDING_UPLOAD ||
                it.status == DriveSyncStatus.UPLOADING ||
                it.status == DriveSyncStatus.FAILED
            }
        }
      SharedDocumentsUiState(
        connection = conn,
        documents = filtered,
        selectedFilter = filter,
        isAuthorizing = authorizing,
        downloadingDocId = dlId,
      )
    }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SharedDocumentsUiState(),
      )

  fun selectFilter(filter: SharedDocFilter) {
    selectedFilter.value = filter
  }

  fun setAuthorizing(active: Boolean) {
    isAuthorizing.value = active
  }

  fun onDriveTokenGranted(accessToken: String) {
    viewModelScope.launch {
      isAuthorizing.value = true
      when (val res = driveQueueManager.onInteractiveTokenGranted(accessToken)) {
        is DriveApiResult.Success ->
          _messages.emit("Connected to shared Google Drive folder")
        is DriveApiResult.Failure ->
          _messages.emit(res.message)
      }
      isAuthorizing.value = false
    }
  }

  fun emitMessage(text: String) {
    viewModelScope.launch { _messages.emit(text) }
  }

  fun uploadQueueNow() {
    viewModelScope.launch {
      val outcome = driveQueueManager.processQueueNow()
      _messages.emit(outcome.message)
    }
  }

  fun addScannedDocument(draft: BillAttachmentDraft) {
    viewModelScope.launch {
      val taggedDraft = draft.copy(documentCategory = SharedDocumentCategory.SCANNED_DOCUMENT)
      when (
        val res =
          purchaseSupplierRepository.addBillAttachment(
            draft = taggedDraft,
            supplierId = null,
            purchaseId = null,
          )
      ) {
        is PurchaseResult.Success ->
          _messages.emit("Document saved & queued for Google Drive upload")
        is PurchaseResult.ValidationError ->
          _messages.emit(res.message)
      }
    }
  }

  fun clearTemporaryCache() {
    val freed = driveQueueManager.clearTemporaryCache()
    emitMessage(
      if (freed > 0L) "Cleared ${formatFileSize(freed)} preview cache (pending uploads kept safe)"
      else "Temporary preview cache is already empty"
    )
  }

  suspend fun resolveDocumentFile(doc: SharedDocumentItem): DriveApiResult<File> {
    downloadingDocId.value = doc.id
    val res =
      driveQueueManager.resolveOrDownloadFile(
        driveFileId = doc.driveFileId,
        localPath = doc.localFilePath,
        mimeType = doc.mimeType,
        displayName = doc.displayName,
        expectedSizeBytes = doc.fileSizeBytes,
        source = doc.source,
        attachmentId = doc.id,
      )
    downloadingDocId.value = null
    return res
  }

  class Factory(
    private val driveQueueManager: DriveUploadQueueManager,
    private val purchaseSupplierRepository: PurchaseSupplierRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return SharedDocumentsViewModel(driveQueueManager, purchaseSupplierRepository) as T
    }
  }
}
