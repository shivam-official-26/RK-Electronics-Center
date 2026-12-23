package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.BillAttachment
import com.example.data.model.BillAttachmentDraft
import com.example.data.model.PaymentMethod
import com.example.data.model.Product
import com.example.data.model.PurchaseDetail
import com.example.data.model.PurchaseDraft
import com.example.data.model.PurchaseItemDraft
import com.example.data.model.PurchaseResult
import com.example.data.model.PurchaseStatus
import com.example.data.model.PurchaseSummary
import com.example.data.model.PurchasesOverviewStats
import com.example.data.model.SupplierPayment
import com.example.data.model.SupplierPaymentDraft
import com.example.data.model.SupplierSummary
import com.example.data.repository.CatalogRepository
import com.example.data.repository.PurchaseSupplierRepository
import com.example.ui.util.formatPaiseForInput
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PurchaseFilter(val label: String) {
  ALL("All"),
  CONFIRMED("Confirmed"),
  UNPAID("Unpaid / Partial"),
  DRAFT("Draft"),
  CANCELLED("Cancelled"),
}

data class PurchasesHubUiState(
  val isLoading: Boolean = true,
  val stats: PurchasesOverviewStats = PurchasesOverviewStats(),
  val purchases: List<PurchaseSummary> = emptyList(),
  val suppliers: List<SupplierSummary> = emptyList(),
  val payments: List<SupplierPayment> = emptyList(),
  val bills: List<BillAttachment> = emptyList(),
  val searchQuery: String = "",
  val filter: PurchaseFilter = PurchaseFilter.ALL,
)

class PurchasesHubViewModel(
  private val repository: PurchaseSupplierRepository,
) : ViewModel() {
  private val searchQuery = MutableStateFlow("")
  private val filter = MutableStateFlow(PurchaseFilter.ALL)
  private val _events = MutableSharedFlow<String>()
  val events: SharedFlow<String> = _events.asSharedFlow()

  val uiState: StateFlow<PurchasesHubUiState> =
    combine(
        repository.overviewStats,
        repository.allPurchases,
        repository.allSuppliers,
        repository.allPayments,
        repository.allBills,
      ) { stats, purchases, suppliers, payments, bills ->
        HubBundle(stats, purchases, suppliers, payments, bills)
      }
      .combine(combine(searchQuery, filter) { q, f -> q to f }) { bundle, (q, f) ->
        val filteredPurchases =
          bundle.purchases
            .filter { p ->
              when (f) {
                PurchaseFilter.ALL -> true
                PurchaseFilter.CONFIRMED -> p.status == PurchaseStatus.CONFIRMED
                PurchaseFilter.UNPAID -> p.status == PurchaseStatus.CONFIRMED && p.duePaise > 0L
                PurchaseFilter.DRAFT -> p.status == PurchaseStatus.DRAFT
                PurchaseFilter.CANCELLED -> p.status == PurchaseStatus.CANCELLED
              }
            }
            .filter { it.matchesSearchQuery(q) }
        val filteredSuppliers =
          bundle.suppliers
            .filter { !it.isArchived && it.matchesSearchQuery(q) }
            .sortedWith(compareByDescending<SupplierSummary> { it.outstandingPaise }.thenBy { it.name.lowercase() })

        PurchasesHubUiState(
          isLoading = false,
          stats = bundle.stats,
          purchases = filteredPurchases,
          suppliers = filteredSuppliers,
          payments = bundle.payments,
          bills = bundle.bills,
          searchQuery = q,
          filter = f,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PurchasesHubUiState(),
      )

  fun onSearchQueryChanged(value: String) {
    searchQuery.value = value
  }

  fun onFilterSelected(selected: PurchaseFilter) {
    filter.value = selected
  }

  fun addStandaloneBill(draft: BillAttachmentDraft) {
    viewModelScope.launch {
      when (val res = repository.addBillAttachment(draft, supplierId = null, purchaseId = null)) {
        is PurchaseResult.Success ->
          _events.emit("Bill saved (unlinked · no purchase, stock, or balance changed)")
        is PurchaseResult.ValidationError -> _events.emit(res.message)
      }
    }
  }

  fun setBillVerified(billId: String, verified: Boolean, note: String) {
    viewModelScope.launch {
      when (val res = repository.setBillVerified(billId, verified, note)) {
        is PurchaseResult.Success ->
          _events.emit(if (verified) "Bill marked verified" else "Bill marked for review")
        is PurchaseResult.ValidationError -> _events.emit(res.message)
      }
    }
  }

  fun reversePayment(paymentId: String, reason: String, onDone: (String?) -> Unit) {
    viewModelScope.launch {
      when (val res = repository.reverseSupplierPayment(paymentId, reason)) {
        is PurchaseResult.Success -> {
          _events.emit("Payment reversed (original preserved)")
          onDone(null)
        }
        is PurchaseResult.ValidationError -> onDone(res.message)
      }
    }
  }

  private data class HubBundle(
    val stats: PurchasesOverviewStats,
    val purchases: List<PurchaseSummary>,
    val suppliers: List<SupplierSummary>,
    val payments: List<SupplierPayment>,
    val bills: List<BillAttachment>,
  )

  class Factory(private val repository: PurchaseSupplierRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return PurchasesHubViewModel(repository) as T
    }
  }
}

data class PurchaseFormLine(
  val product: Product,
  val quantity: Int = 1,
  val rateInput: String = "",
  val discountInput: String = "",
  val taxPercentInput: String = "18",
)

data class PurchaseFormUiState(
  val existingPurchaseId: String? = null,
  val isLoading: Boolean = true,
  val isSaving: Boolean = false,
  val suppliers: List<SupplierSummary> = emptyList(),
  val products: List<Product> = emptyList(),
  val selectedSupplierId: String? = null,
  val invoiceNumber: String = "",
  val overallDiscountInput: String = "",
  val billTaxOverrideInput: String = "",
  val extraChargesInput: String = "",
  val extraChargesNote: String = "",
  val notes: String = "",
  val lines: List<PurchaseFormLine> = emptyList(),
  val newBills: List<BillAttachmentDraft> = emptyList(),
  val prelinkedBillId: String? = null,
  val errorMessage: String? = null,
)

class PurchaseFormViewModel(
  private val existingPurchaseId: String?,
  private val initialSupplierId: String?,
  private val initialBillId: String?,
  private val repository: PurchaseSupplierRepository,
  private val catalogRepository: CatalogRepository,
) : ViewModel() {
  private val _uiState =
    MutableStateFlow(
      PurchaseFormUiState(
        existingPurchaseId = existingPurchaseId,
        selectedSupplierId = initialSupplierId,
        prelinkedBillId = initialBillId,
      )
    )
  val uiState: StateFlow<PurchaseFormUiState> = _uiState.asStateFlow()

  init {
    viewModelScope.launch {
      val suppliers = repository.allSuppliers.first().filter { !it.isArchived }
      val products = catalogRepository.allProducts.first().filter { !it.isArchived }
      val productMap = products.associateBy { it.id }

      if (existingPurchaseId != null) {
        val existing = repository.getPurchaseOnce(existingPurchaseId)
        val items = repository.getPurchaseItemsOnce(existingPurchaseId)
        if (existing != null) {
          val mappedLines =
            items.mapNotNull { item ->
              val product = productMap[item.productId] ?: return@mapNotNull null
              PurchaseFormLine(
                product = product,
                quantity = item.quantity,
                rateInput = formatPaiseForInput(item.unitRatePaise),
                discountInput = formatPaiseForInput(item.discountPaise),
                taxPercentInput = item.taxRatePercent.toString(),
              )
            }
          _uiState.update {
            it.copy(
              isLoading = false,
              suppliers = suppliers,
              products = products,
              selectedSupplierId = existing.supplierId,
              invoiceNumber = existing.invoiceNumber,
              overallDiscountInput = formatPaiseForInput(existing.overallDiscountPaise),
              billTaxOverrideInput = formatPaiseForInput(existing.billTaxOverridePaise),
              extraChargesInput = formatPaiseForInput(existing.extraChargesPaise),
              extraChargesNote = existing.extraChargesNote,
              notes = existing.notes,
              lines = mappedLines,
            )
          }
          return@launch
        }
      }

      _uiState.update {
        it.copy(
          isLoading = false,
          suppliers = suppliers,
          products = products,
          selectedSupplierId = initialSupplierId ?: suppliers.firstOrNull()?.id,
        )
      }
    }
  }

  fun selectSupplier(id: String) = _uiState.update { it.copy(selectedSupplierId = id, errorMessage = null) }
  fun onInvoiceNumberChanged(v: String) = _uiState.update { it.copy(invoiceNumber = v) }
  fun onOverallDiscountChanged(v: String) = _uiState.update { it.copy(overallDiscountInput = v) }
  fun onBillTaxOverrideChanged(v: String) = _uiState.update { it.copy(billTaxOverrideInput = v) }
  fun onExtraChargesChanged(v: String) = _uiState.update { it.copy(extraChargesInput = v) }
  fun onExtraChargesNoteChanged(v: String) = _uiState.update { it.copy(extraChargesNote = v) }
  fun onNotesChanged(v: String) = _uiState.update { it.copy(notes = v) }
  fun clearError() = _uiState.update { it.copy(errorMessage = null) }

  fun addProduct(product: Product) {
    _uiState.update { state ->
      val idx = state.lines.indexOfFirst { it.product.id == product.id }
      val updated =
        if (idx >= 0) {
          state.lines.toMutableList().apply {
            this[idx] = this[idx].copy(quantity = this[idx].quantity + 1)
          }
        } else {
          state.lines +
            PurchaseFormLine(
              product = product,
              quantity = 1,
              rateInput = formatPaiseForInput(product.purchasePricePaise),
              taxPercentInput = "18",
            )
        }
      state.copy(lines = updated, errorMessage = null)
    }
  }

  fun updateLine(index: Int, transform: (PurchaseFormLine) -> PurchaseFormLine) {
    _uiState.update { state ->
      if (index !in state.lines.indices) return@update state
      val copy = state.lines.toMutableList()
      copy[index] = transform(copy[index])
      state.copy(lines = copy, errorMessage = null)
    }
  }

  fun removeLine(index: Int) {
    _uiState.update { state ->
      if (index !in state.lines.indices) return@update state
      state.copy(lines = state.lines.toMutableList().apply { removeAt(index) })
    }
  }

  fun addBillDraft(draft: BillAttachmentDraft) {
    _uiState.update { it.copy(newBills = it.newBills + draft) }
  }

  fun removeBillDraft(index: Int) {
    _uiState.update { state ->
      if (index !in state.newBills.indices) return@update state
      state.copy(newBills = state.newBills.toMutableList().apply { removeAt(index) })
    }
  }

  fun save(
    confirmImmediately: Boolean,
    parsedItems: List<PurchaseItemDraft>,
    overallDiscountPaise: Long,
    billTaxOverridePaise: Long?,
    extraChargesPaise: Long,
    onSaved: (purchaseId: String) -> Unit,
  ) {
    val current = _uiState.value
    if (current.isSaving) return
    val supplierId = current.selectedSupplierId
    if (supplierId.isNullOrBlank()) {
      _uiState.update { it.copy(errorMessage = "Select a supplier first") }
      return
    }

    viewModelScope.launch {
      _uiState.update { it.copy(isSaving = true, errorMessage = null) }
      val result =
        repository.savePurchase(
          PurchaseDraft(
            existingPurchaseId = current.existingPurchaseId,
            supplierId = supplierId,
            invoiceNumber = current.invoiceNumber,
            items = parsedItems,
            overallDiscountPaise = overallDiscountPaise,
            billTaxOverridePaise = billTaxOverridePaise,
            extraChargesPaise = extraChargesPaise,
            extraChargesNote = current.extraChargesNote,
            notes = current.notes,
            confirmImmediately = confirmImmediately,
            newBills = current.newBills,
            existingBillIdsToLink = listOfNotNull(current.prelinkedBillId),
          )
        )
      when (result) {
        is PurchaseResult.Success -> {
          _uiState.update { it.copy(isSaving = false) }
          onSaved(result.data.id)
        }
        is PurchaseResult.ValidationError -> {
          _uiState.update { it.copy(isSaving = false, errorMessage = result.message) }
        }
      }
    }
  }

  class Factory(
    private val existingPurchaseId: String?,
    private val initialSupplierId: String?,
    private val initialBillId: String?,
    private val repository: PurchaseSupplierRepository,
    private val catalogRepository: CatalogRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return PurchaseFormViewModel(
        existingPurchaseId,
        initialSupplierId,
        initialBillId,
        repository,
        catalogRepository,
      ) as T
    }
  }
}

data class PurchaseDetailUiState(
  val isLoading: Boolean = true,
  val detail: PurchaseDetail? = null,
  val isBusy: Boolean = false,
)

class PurchaseDetailViewModel(
  private val purchaseId: String,
  private val repository: PurchaseSupplierRepository,
) : ViewModel() {
  private val isBusy = MutableStateFlow(false)
  private val _events = MutableSharedFlow<String>()
  val events: SharedFlow<String> = _events.asSharedFlow()

  val uiState: StateFlow<PurchaseDetailUiState> =
    combine(repository.observePurchaseDetail(purchaseId), isBusy) { detail, busy ->
        PurchaseDetailUiState(isLoading = false, detail = detail, isBusy = busy)
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PurchaseDetailUiState(),
      )

  fun confirmPurchase() {
    viewModelScope.launch {
      isBusy.value = true
      when (val res = repository.confirmPurchase(purchaseId)) {
        is PurchaseResult.Success ->
          _events.emit("Purchase confirmed · stock added for Tracked products only")
        is PurchaseResult.ValidationError -> _events.emit(res.message)
      }
      isBusy.value = false
    }
  }

  fun cancelPurchase(reason: String, onDone: (String?) -> Unit) {
    viewModelScope.launch {
      isBusy.value = true
      when (val res = repository.cancelPurchase(purchaseId, reason)) {
        is PurchaseResult.Success -> {
          _events.emit("Purchase cancelled (tracked stock reversed if confirmed)")
          onDone(null)
        }
        is PurchaseResult.ValidationError -> onDone(res.message)
      }
      isBusy.value = false
    }
  }

  fun recordPayment(
    supplierId: String,
    amountPaise: Long,
    method: PaymentMethod,
    ref: String,
    note: String,
    onDone: (String?) -> Unit,
  ) {
    viewModelScope.launch {
      isBusy.value = true
      val res =
        repository.recordSupplierPayment(
          SupplierPaymentDraft(
            supplierId = supplierId,
            purchaseId = purchaseId,
            amountPaise = amountPaise,
            paymentMethod = method,
            referenceNumber = ref,
            note = note,
          )
        )
      isBusy.value = false
      when (res) {
        is PurchaseResult.Success -> {
          _events.emit("Payment recorded against bill")
          onDone(null)
        }
        is PurchaseResult.ValidationError -> onDone(res.message)
      }
    }
  }

  fun reversePayment(paymentId: String, reason: String, onDone: (String?) -> Unit) {
    viewModelScope.launch {
      isBusy.value = true
      val res = repository.reverseSupplierPayment(paymentId, reason)
      isBusy.value = false
      when (res) {
        is PurchaseResult.Success -> {
          _events.emit("Payment reversed (original preserved)")
          onDone(null)
        }
        is PurchaseResult.ValidationError -> onDone(res.message)
      }
    }
  }

  fun attachBill(draft: BillAttachmentDraft, supplierId: String?) {
    viewModelScope.launch {
      when (val res = repository.addBillAttachment(draft, supplierId = supplierId, purchaseId = purchaseId)) {
        is PurchaseResult.Success -> _events.emit("Bill attached to purchase")
        is PurchaseResult.ValidationError -> _events.emit(res.message)
      }
    }
  }

  fun setBillVerified(billId: String, verified: Boolean, note: String) {
    viewModelScope.launch {
      when (val res = repository.setBillVerified(billId, verified, note)) {
        is PurchaseResult.Success ->
          _events.emit(if (verified) "Bill marked verified" else "Bill marked for review")
        is PurchaseResult.ValidationError -> _events.emit(res.message)
      }
    }
  }

  class Factory(
    private val purchaseId: String,
    private val repository: PurchaseSupplierRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return PurchaseDetailViewModel(purchaseId, repository) as T
    }
  }
}
