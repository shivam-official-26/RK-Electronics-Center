package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.BillAttachmentDraft
import com.example.data.model.PaymentMethod
import com.example.data.model.PurchaseField
import com.example.data.model.PurchaseResult
import com.example.data.model.SupplierDetail
import com.example.data.model.SupplierDraft
import com.example.data.model.SupplierPaymentDraft
import com.example.data.repository.PurchaseSupplierRepository
import com.example.ui.util.formatPaiseForInput
import com.example.ui.util.parseRupeesToPaise
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SupplierFormUiState(
  val existingSupplierId: String? = null,
  val isLoading: Boolean = false,
  val isSaving: Boolean = false,
  val name: String = "",
  val contactPerson: String = "",
  val phone: String = "",
  val email: String = "",
  val gstin: String = "",
  val address: String = "",
  val cityState: String = "",
  val notes: String = "",
  val openingBalanceInput: String = "",
  val openingIsAdvance: Boolean = false,
  val existingOpeningBalancePaise: Long = 0L,
  val nameError: String? = null,
  val phoneError: String? = null,
  val openingBalanceError: String? = null,
  val generalError: String? = null,
) {
  val isEditMode: Boolean
    get() = existingSupplierId != null
}

class SupplierFormViewModel(
  private val existingSupplierId: String?,
  private val repository: PurchaseSupplierRepository,
) : ViewModel() {
  private val _uiState =
    MutableStateFlow(
      SupplierFormUiState(
        existingSupplierId = existingSupplierId,
        isLoading = existingSupplierId != null,
      )
    )
  val uiState: StateFlow<SupplierFormUiState> = _uiState.asStateFlow()

  init {
    if (existingSupplierId != null) {
      viewModelScope.launch {
        val existing = repository.getSupplierOnce(existingSupplierId)
        if (existing != null) {
          _uiState.update {
            it.copy(
              isLoading = false,
              name = existing.name,
              contactPerson = existing.contactPerson,
              phone = existing.phone,
              email = existing.email,
              gstin = existing.gstin,
              address = existing.address,
              cityState = existing.cityState,
              notes = existing.notes,
              openingBalanceInput = formatPaiseForInput(abs(existing.openingBalancePaise)),
              openingIsAdvance = existing.openingBalancePaise < 0L,
              existingOpeningBalancePaise = existing.openingBalancePaise,
            )
          }
        } else {
          _uiState.update { it.copy(isLoading = false, generalError = "Supplier not found") }
        }
      }
    }
  }

  fun onNameChanged(v: String) = _uiState.update { it.copy(name = v, nameError = null, generalError = null) }
  fun onContactPersonChanged(v: String) = _uiState.update { it.copy(contactPerson = v) }
  fun onPhoneChanged(v: String) = _uiState.update { it.copy(phone = v, phoneError = null) }
  fun onEmailChanged(v: String) = _uiState.update { it.copy(email = v) }
  fun onGstinChanged(v: String) = _uiState.update { it.copy(gstin = v) }
  fun onAddressChanged(v: String) = _uiState.update { it.copy(address = v) }
  fun onCityStateChanged(v: String) = _uiState.update { it.copy(cityState = v) }
  fun onNotesChanged(v: String) = _uiState.update { it.copy(notes = v) }
  fun onOpeningBalanceChanged(v: String) =
    _uiState.update { it.copy(openingBalanceInput = v, openingBalanceError = null) }
  fun onOpeningDirectionChanged(isAdvance: Boolean) =
    _uiState.update { it.copy(openingIsAdvance = isAdvance) }

  fun save(onSaved: (supplierId: String, isEdit: Boolean) -> Unit) {
    val current = _uiState.value
    if (current.isSaving) return

    val openingPaise =
      if (current.isEditMode) {
        current.existingOpeningBalancePaise
      } else if (current.openingBalanceInput.isBlank()) {
        0L
      } else {
        val parsed = parseRupeesToPaise(current.openingBalanceInput)
        if (parsed == null) {
          _uiState.update { it.copy(openingBalanceError = "Enter a valid non-negative amount") }
          return
        }
        if (current.openingIsAdvance) -parsed else parsed
      }

    viewModelScope.launch {
      _uiState.update { it.copy(isSaving = true, generalError = null) }
      val result =
        repository.saveSupplier(
          SupplierDraft(
            existingSupplierId = current.existingSupplierId,
            name = current.name,
            contactPerson = current.contactPerson,
            phone = current.phone,
            email = current.email,
            gstin = current.gstin,
            address = current.address,
            cityState = current.cityState,
            notes = current.notes,
            openingBalancePaise = openingPaise,
          )
        )
      when (result) {
        is PurchaseResult.Success -> {
          _uiState.update { it.copy(isSaving = false) }
          onSaved(result.data.id, current.isEditMode)
        }
        is PurchaseResult.ValidationError -> {
          _uiState.update {
            it.copy(
              isSaving = false,
              nameError = if (result.field == PurchaseField.SUPPLIER_NAME) result.message else null,
              phoneError = if (result.field == PurchaseField.SUPPLIER_PHONE) result.message else null,
              generalError = if (result.field == PurchaseField.GENERAL) result.message else null,
            )
          }
        }
      }
    }
  }

  class Factory(
    private val existingSupplierId: String?,
    private val repository: PurchaseSupplierRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return SupplierFormViewModel(existingSupplierId, repository) as T
    }
  }
}

data class SupplierDetailUiState(
  val isLoading: Boolean = true,
  val detail: SupplierDetail? = null,
  val isBusy: Boolean = false,
)

class SupplierDetailViewModel(
  private val supplierId: String,
  private val repository: PurchaseSupplierRepository,
) : ViewModel() {
  private val isBusy = MutableStateFlow(false)
  private val _events = MutableSharedFlow<String>()
  val events: SharedFlow<String> = _events.asSharedFlow()

  val uiState: StateFlow<SupplierDetailUiState> =
    combine(repository.observeSupplierDetail(supplierId), isBusy) { detail, busy ->
        SupplierDetailUiState(isLoading = false, detail = detail, isBusy = busy)
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SupplierDetailUiState(),
      )

  fun recordPayment(
    purchaseId: String?,
    amountPaise: Long,
    paymentMethod: PaymentMethod,
    referenceNumber: String,
    note: String,
    onDone: (String?) -> Unit,
  ) {
    viewModelScope.launch {
      isBusy.value = true
      val result =
        repository.recordSupplierPayment(
          SupplierPaymentDraft(
            supplierId = supplierId,
            purchaseId = purchaseId,
            amountPaise = amountPaise,
            paymentMethod = paymentMethod,
            referenceNumber = referenceNumber,
            note = note,
          )
        )
      isBusy.value = false
      when (result) {
        is PurchaseResult.Success -> {
          _events.emit("Supplier payment recorded (${paymentMethod.label})")
          onDone(null)
        }
        is PurchaseResult.ValidationError -> onDone(result.message)
      }
    }
  }

  fun reversePayment(paymentId: String, reason: String, onDone: (String?) -> Unit) {
    viewModelScope.launch {
      isBusy.value = true
      val result = repository.reverseSupplierPayment(paymentId, reason)
      isBusy.value = false
      when (result) {
        is PurchaseResult.Success -> {
          _events.emit("Payment reversed (original record preserved)")
          onDone(null)
        }
        is PurchaseResult.ValidationError -> onDone(result.message)
      }
    }
  }

  fun addBill(draft: BillAttachmentDraft) {
    viewModelScope.launch {
      isBusy.value = true
      when (val result = repository.addBillAttachment(draft, supplierId = supplierId, purchaseId = null)) {
        is PurchaseResult.Success ->
          _events.emit("Bill saved (unlinked · no purchase, stock, or balance changed)")
        is PurchaseResult.ValidationError -> _events.emit(result.message)
      }
      isBusy.value = false
    }
  }

  fun setBillVerified(billId: String, verified: Boolean, note: String) {
    viewModelScope.launch {
      when (val result = repository.setBillVerified(billId, verified, note)) {
        is PurchaseResult.Success ->
          _events.emit(if (verified) "Bill marked verified" else "Bill marked for review")
        is PurchaseResult.ValidationError -> _events.emit(result.message)
      }
    }
  }

  fun setArchived(archived: Boolean) {
    viewModelScope.launch {
      when (val result = repository.setSupplierArchived(supplierId, archived)) {
        is PurchaseResult.Success ->
          _events.emit(if (archived) "Supplier archived" else "Supplier restored")
        is PurchaseResult.ValidationError -> _events.emit(result.message)
      }
    }
  }

  class Factory(
    private val supplierId: String,
    private val repository: PurchaseSupplierRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return SupplierDetailViewModel(supplierId, repository) as T
    }
  }
}
