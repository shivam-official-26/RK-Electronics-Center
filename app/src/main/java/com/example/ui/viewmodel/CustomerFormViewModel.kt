package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.CustomerDraft
import com.example.data.model.CustomerType
import com.example.data.model.LedgerField
import com.example.data.model.LedgerResult
import com.example.data.repository.CustomerUdhaarRepository
import com.example.ui.util.formatPaiseForInput
import com.example.ui.util.parseRupeesToPaise
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CustomerFormUiState(
  val existingCustomerId: String? = null,
  val isLoading: Boolean = false,
  val isSaving: Boolean = false,
  val name: String = "",
  val phone: String = "",
  val address: String = "",
  val customerType: CustomerType = CustomerType.RETAIL,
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
    get() = existingCustomerId != null
}

class CustomerFormViewModel(
  private val existingCustomerId: String?,
  private val repository: CustomerUdhaarRepository,
) : ViewModel() {
  private val _uiState =
    MutableStateFlow(
      CustomerFormUiState(
        existingCustomerId = existingCustomerId,
        isLoading = existingCustomerId != null,
      )
    )
  val uiState: StateFlow<CustomerFormUiState> = _uiState.asStateFlow()

  init {
    if (existingCustomerId != null) {
      viewModelScope.launch {
        val existing = repository.getCustomerOnce(existingCustomerId)
        if (existing != null) {
          _uiState.update {
            it.copy(
              isLoading = false,
              name = existing.name,
              phone = existing.phone,
              address = existing.address,
              customerType = CustomerType.fromStorageValue(existing.customerType),
              notes = existing.notes,
              openingBalanceInput = formatPaiseForInput(abs(existing.openingBalancePaise)),
              openingIsAdvance = existing.openingBalancePaise < 0L,
              existingOpeningBalancePaise = existing.openingBalancePaise,
            )
          }
        } else {
          _uiState.update {
            it.copy(isLoading = false, generalError = "Customer record not found")
          }
        }
      }
    }
  }

  fun onNameChanged(value: String) {
    _uiState.update { it.copy(name = value, nameError = null, generalError = null) }
  }

  fun onPhoneChanged(value: String) {
    _uiState.update { it.copy(phone = value, phoneError = null, generalError = null) }
  }

  fun onAddressChanged(value: String) {
    _uiState.update { it.copy(address = value) }
  }

  fun onCustomerTypeSelected(type: CustomerType) {
    _uiState.update { it.copy(customerType = type) }
  }

  fun onNotesChanged(value: String) {
    _uiState.update { it.copy(notes = value) }
  }

  fun onOpeningBalanceChanged(value: String) {
    _uiState.update { it.copy(openingBalanceInput = value, openingBalanceError = null) }
  }

  fun onOpeningDirectionChanged(isAdvance: Boolean) {
    _uiState.update { it.copy(openingIsAdvance = isAdvance) }
  }

  fun save(onSaved: (customerId: String, isEdit: Boolean) -> Unit) {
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
          _uiState.update {
            it.copy(openingBalanceError = "Enter a valid non-negative rupee amount")
          }
          return
        }
        if (current.openingIsAdvance) -parsed else parsed
      }

    viewModelScope.launch {
      _uiState.update { it.copy(isSaving = true, generalError = null) }
      val result =
        repository.saveCustomer(
          CustomerDraft(
            existingCustomerId = current.existingCustomerId,
            name = current.name,
            phone = current.phone,
            address = current.address,
            customerType = current.customerType,
            notes = current.notes,
            openingBalancePaise = openingPaise,
          )
        )
      when (result) {
        is LedgerResult.Success -> {
          _uiState.update { it.copy(isSaving = false) }
          onSaved(result.data.id, current.isEditMode)
        }
        is LedgerResult.ValidationError -> {
          _uiState.update { state ->
            state.copy(
              isSaving = false,
              nameError = if (result.field == LedgerField.CUSTOMER_NAME) result.message else null,
              phoneError = if (result.field == LedgerField.CUSTOMER_PHONE) result.message else null,
              openingBalanceError =
                if (result.field == LedgerField.OPENING_BALANCE) result.message else null,
              generalError =
                if (result.field == LedgerField.GENERAL) result.message else null,
            )
          }
        }
      }
    }
  }

  class Factory(
    private val existingCustomerId: String?,
    private val repository: CustomerUdhaarRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return CustomerFormViewModel(existingCustomerId, repository) as T
    }
  }
}
