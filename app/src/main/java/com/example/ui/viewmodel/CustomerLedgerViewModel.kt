package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.CustomerAttachmentStore
import com.example.data.model.AttachmentFileType
import com.example.data.model.CustomerAttachmentDraft
import com.example.data.model.CustomerLedgerDetail
import com.example.data.model.LedgerAdjustmentDraft
import com.example.data.model.LedgerEntry
import com.example.data.model.LedgerEntryType
import com.example.data.model.LedgerResult
import com.example.data.model.ManualDebitDraft
import com.example.data.model.PaymentDraft
import com.example.data.model.PaymentMethod
import com.example.data.model.Product
import com.example.data.model.ProductCreditSaleDraft
import com.example.data.model.UdhaarSaleItemDraft
import com.example.data.repository.CatalogRepository
import com.example.data.repository.CustomerUdhaarRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CustomerLedgerUiState(
  val isLoading: Boolean = true,
  val detail: CustomerLedgerDetail? = null,
  val availableProducts: List<Product> = emptyList(),
  val isBusy: Boolean = false,
)

sealed interface LedgerUiEvent {
  data class Message(val text: String) : LedgerUiEvent
}

class CustomerLedgerViewModel(
  private val customerId: String,
  private val repository: CustomerUdhaarRepository,
  catalogRepository: CatalogRepository,
  private val attachmentStore: CustomerAttachmentStore,
) : ViewModel() {
  private val isBusy = MutableStateFlow(false)
  private val _events = MutableSharedFlow<LedgerUiEvent>()
  val events: SharedFlow<LedgerUiEvent> = _events.asSharedFlow()

  val uiState: StateFlow<CustomerLedgerUiState> =
    combine(
        repository.observeCustomerLedger(customerId),
        catalogRepository.allProducts,
        isBusy,
      ) { detail, products, busy ->
        CustomerLedgerUiState(
          isLoading = false,
          detail = detail,
          availableProducts = products.filter { !it.isArchived },
          isBusy = busy,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CustomerLedgerUiState(),
      )

  suspend fun importAttachment(uri: Uri, forcePdfHint: Boolean): CustomerAttachmentDraft? {
    val saved = attachmentStore.saveAttachmentFromUri(uri, forcePdfHint)
    if (saved == null) {
      _events.emit(LedgerUiEvent.Message("Could not read selected file"))
      return null
    }
    return CustomerAttachmentDraft(
      filePath = saved.filePath,
      displayName = saved.displayName,
      mimeType = saved.mimeType,
      fileType = if (saved.isPdf) AttachmentFileType.PDF else AttachmentFileType.IMAGE,
      fileSizeBytes = saved.sizeBytes,
      sha256Checksum = saved.sha256Checksum,
    )
  }

  suspend fun importCapturedPhoto(tempFile: java.io.File): CustomerAttachmentDraft? {
    val saved = attachmentStore.saveCapturedPhotoFile(tempFile)
    if (saved == null) {
      _events.emit(LedgerUiEvent.Message("Could not save captured bill photo"))
      return null
    }
    return CustomerAttachmentDraft(
      filePath = saved.filePath,
      displayName = saved.displayName,
      mimeType = saved.mimeType,
      fileType = AttachmentFileType.IMAGE,
      fileSizeBytes = saved.sizeBytes,
      sha256Checksum = saved.sha256Checksum,
    )
  }

  fun attachCapturedPhoto(tempFile: java.io.File, entryId: String?, caption: String = "") {
    viewModelScope.launch {
      isBusy.value = true
      val draft = importCapturedPhoto(tempFile)?.copy(caption = caption)
      if (draft != null) {
        when (val result = repository.addAttachment(customerId, entryId, draft)) {
          is LedgerResult.Success ->
            _events.emit(
              LedgerUiEvent.Message(
                if (entryId == null) "Bill photo queued for Google Drive upload"
                else "Bill photo linked & queued for Google Drive upload"
              )
            )
          is LedgerResult.ValidationError -> _events.emit(LedgerUiEvent.Message(result.message))
        }
      }
      isBusy.value = false
    }
  }

  fun attachToExisting(uri: Uri, forcePdfHint: Boolean, entryId: String?, caption: String = "") {
    viewModelScope.launch {
      isBusy.value = true
      val draft = importAttachment(uri, forcePdfHint)?.copy(caption = caption)
      if (draft != null) {
        when (val result = repository.addAttachment(customerId, entryId, draft)) {
          is LedgerResult.Success ->
            _events.emit(
              LedgerUiEvent.Message(
                if (entryId == null) "Attachment queued for Google Drive upload"
                else "Attachment linked & queued for Google Drive upload"
              )
            )
          is LedgerResult.ValidationError -> _events.emit(LedgerUiEvent.Message(result.message))
        }
      }
      isBusy.value = false
    }
  }

  fun recordManualDebit(
    amountPaise: Long,
    referenceNumber: String,
    note: String,
    attachments: List<CustomerAttachmentDraft>,
    onComplete: (String?) -> Unit,
  ) {
    viewModelScope.launch {
      isBusy.value = true
      val result =
        repository.recordManualDebit(
          ManualDebitDraft(
            customerId = customerId,
            amountPaise = amountPaise,
            referenceNumber = referenceNumber,
            note = note,
            attachments = attachments,
          )
        )
      isBusy.value = false
      when (result) {
        is LedgerResult.Success -> {
          _events.emit(LedgerUiEvent.Message("Debit entry recorded"))
          onComplete(null)
        }
        is LedgerResult.ValidationError -> onComplete(result.message)
      }
    }
  }

  fun recordProductCreditSale(
    items: List<UdhaarSaleItemDraft>,
    referenceNumber: String,
    note: String,
    alsoDeductTrackedStock: Boolean,
    attachments: List<CustomerAttachmentDraft>,
    onComplete: (String?) -> Unit,
  ) {
    viewModelScope.launch {
      isBusy.value = true
      val result =
        repository.recordProductCreditSale(
          ProductCreditSaleDraft(
            customerId = customerId,
            items = items,
            referenceNumber = referenceNumber,
            note = note,
            alsoDeductTrackedStock = alsoDeductTrackedStock,
            attachments = attachments,
          )
        )
      isBusy.value = false
      when (result) {
        is LedgerResult.Success -> {
          val stockSuffix =
            if (alsoDeductTrackedStock) " & separate stock deduction saved" else ""
          _events.emit(LedgerUiEvent.Message("Credit sale recorded$stockSuffix"))
          onComplete(null)
        }
        is LedgerResult.ValidationError -> onComplete(result.message)
      }
    }
  }

  fun recordPayment(
    amountPaise: Long,
    paymentMethod: PaymentMethod,
    referenceNumber: String,
    note: String,
    attachments: List<CustomerAttachmentDraft>,
    onComplete: (String?) -> Unit,
  ) {
    viewModelScope.launch {
      isBusy.value = true
      val result =
        repository.recordPayment(
          PaymentDraft(
            customerId = customerId,
            amountPaise = amountPaise,
            paymentMethod = paymentMethod,
            referenceNumber = referenceNumber,
            note = note,
            attachments = attachments,
          )
        )
      isBusy.value = false
      when (result) {
        is LedgerResult.Success -> {
          _events.emit(LedgerUiEvent.Message("Payment received (${paymentMethod.label})"))
          onComplete(null)
        }
        is LedgerResult.ValidationError -> onComplete(result.message)
      }
    }
  }

  fun recordAdjustment(
    entryType: LedgerEntryType,
    amountPaise: Long,
    reason: String,
    note: String,
    referenceEntryId: String?,
    onComplete: (String?) -> Unit,
  ) {
    viewModelScope.launch {
      isBusy.value = true
      val result =
        repository.recordAdjustment(
          LedgerAdjustmentDraft(
            customerId = customerId,
            entryType = entryType,
            amountPaise = amountPaise,
            reason = reason,
            referenceEntryId = referenceEntryId,
            note = note,
          )
        )
      isBusy.value = false
      when (result) {
        is LedgerResult.Success -> {
          _events.emit(LedgerUiEvent.Message("${entryType.label} adjustment recorded"))
          onComplete(null)
        }
        is LedgerResult.ValidationError -> onComplete(result.message)
      }
    }
  }

  fun reverseEntry(
    entry: LedgerEntry,
    reason: String,
    onComplete: (String?) -> Unit,
  ) {
    viewModelScope.launch {
      isBusy.value = true
      val result = repository.reverseEntry(entry.id, reason)
      isBusy.value = false
      when (result) {
        is LedgerResult.Success -> {
          _events.emit(LedgerUiEvent.Message("Reversal entry added (original preserved)"))
          onComplete(null)
        }
        is LedgerResult.ValidationError -> onComplete(result.message)
      }
    }
  }

  fun setArchived(archived: Boolean) {
    viewModelScope.launch {
      isBusy.value = true
      when (val result = repository.setCustomerArchived(customerId, archived)) {
        is LedgerResult.Success ->
          _events.emit(
            LedgerUiEvent.Message(
              if (archived) "Customer archived (ledger preserved)" else "Customer restored"
            )
          )
        is LedgerResult.ValidationError -> _events.emit(LedgerUiEvent.Message(result.message))
      }
      isBusy.value = false
    }
  }

  class Factory(
    private val customerId: String,
    private val repository: CustomerUdhaarRepository,
    private val catalogRepository: CatalogRepository,
    private val attachmentStore: CustomerAttachmentStore,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return CustomerLedgerViewModel(customerId, repository, catalogRepository, attachmentStore) as T
    }
  }
}
