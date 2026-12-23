package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.CatalogResult
import com.example.data.model.Product
import com.example.data.model.QuickSaleAuditRecord
import com.example.data.model.QuickSaleDraft
import com.example.data.model.QuickSaleItemDraft
import com.example.data.model.QuickSaleRecord
import com.example.data.repository.CatalogRepository
import com.example.data.repository.InventoryRepository
import com.example.ui.util.formatPaiseForInput
import com.example.ui.util.parseRupeesToPaise
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class QuickOutCartItem(
  val productId: String,
  val productName: String,
  val productUnit: String,
  val isTracked: Boolean,
  val currentCalculatedStock: Int?,
  val quantity: Int = 1,
  val priceText: String = "",
  val note: String = "",
)

data class UndoDialogState(
  val transaction: QuickSaleRecord? = null,
  val reason: String = "",
  val isSubmitting: Boolean = false,
)

data class QuickStockOutUiState(
  val selectedTab: Int = 0, // 0 = New Quick Out, 1 = History & Audit
  val searchQuery: String = "",
  val availableProducts: List<Product> = emptyList(),
  val cartItems: List<QuickOutCartItem> = emptyList(),
  val notes: String = "",
  val correctingTransaction: QuickSaleRecord? = null,
  val correctionReason: String = "",
  val error: String? = null,
  val isSaving: Boolean = false,
  val history: List<QuickSaleRecord> = emptyList(),
  val auditLogs: List<QuickSaleAuditRecord> = emptyList(),
  val undoDialog: UndoDialogState = UndoDialogState(),
) {
  val totalQuantity: Int
    get() = cartItems.sumOf { it.quantity }

  val hasAnyPricedItem: Boolean
    get() = cartItems.any { parseRupeesToPaise(it.priceText) != null }

  val totalPricedAmountPaise: Long
    get() =
      cartItems.sumOf { item ->
        val unitPaise = parseRupeesToPaise(item.priceText) ?: 0L
        unitPaise * item.quantity
      }
}

sealed interface QuickStockOutEvent {
  data class Message(val text: String) : QuickStockOutEvent
}

class QuickStockOutViewModel(
  catalogRepository: CatalogRepository,
  private val inventoryRepository: InventoryRepository,
) : ViewModel() {

  private val _selectedTab = MutableStateFlow(0)
  private val _searchQuery = MutableStateFlow("")
  private val _cartItems = MutableStateFlow<List<QuickOutCartItem>>(emptyList())
  private val _notes = MutableStateFlow("")
  private val _correctingTx = MutableStateFlow<QuickSaleRecord?>(null)
  private val _correctionReason = MutableStateFlow("")
  private val _error = MutableStateFlow<String?>(null)
  private val _isSaving = MutableStateFlow(false)
  private val _undoDialog = MutableStateFlow(UndoDialogState())

  private val _events = MutableSharedFlow<QuickStockOutEvent>()
  val events: SharedFlow<QuickStockOutEvent> = _events.asSharedFlow()

  val uiState: StateFlow<QuickStockOutUiState> =
    combine(
      combine(
        catalogRepository.allProducts,
        inventoryRepository.allQuickSales,
        inventoryRepository.allAuditLogs,
      ) { products, history, logs ->
        Triple(products, history, logs)
      },
      combine(_selectedTab, _searchQuery, _cartItems) { tab, query, cart ->
        Triple(tab, query, cart)
      },
      combine(_notes, _correctingTx, _correctionReason) { notes, correcting, reason ->
        Triple(notes, correcting, reason)
      },
      combine(_error, _isSaving, _undoDialog) { err, saving, undo ->
        Triple(err, saving, undo)
      },
    ) { (allProducts, history, logs), (tab, query, cart), (notes, correcting, reason), (err, saving, undo) ->
      val activeProducts =
        allProducts
          .filterNot { it.isArchived }
          .filter { it.matchesSearchQuery(query) }

      val productById = allProducts.associateBy { it.id }
      val refreshedCart =
        cart.map { item ->
          val live = productById[item.productId]
          if (live != null) {
            item.copy(
              productName = live.name,
              productUnit = live.unit,
              isTracked = live.isTracked,
              currentCalculatedStock = live.calculatedStock,
            )
          } else {
            item
          }
        }

      QuickStockOutUiState(
        selectedTab = tab,
        searchQuery = query,
        availableProducts = activeProducts,
        cartItems = refreshedCart,
        notes = notes,
        correctingTransaction = correcting,
        correctionReason = reason,
        error = err,
        isSaving = saving,
        history = history,
        auditLogs = logs,
        undoDialog = undo,
      )
    }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = QuickStockOutUiState(),
      )

  fun onTabSelected(index: Int) {
    _selectedTab.value = index
  }

  fun onSearchQueryChanged(query: String) {
    _searchQuery.value = query
  }

  fun addOrIncrementProduct(product: Product) {
    _error.value = null
    _cartItems.update { current ->
      val existing = current.firstOrNull { it.productId == product.id }
      if (existing != null) {
        current.map {
          if (it.productId == product.id) it.copy(quantity = it.quantity + 1) else it
        }
      } else {
        current +
          QuickOutCartItem(
            productId = product.id,
            productName = product.name,
            productUnit = product.unit,
            isTracked = product.isTracked,
            currentCalculatedStock = product.calculatedStock,
            quantity = 1,
            priceText = "",
          )
      }
    }
  }

  fun adjustQuantity(productId: String, delta: Int) {
    _error.value = null
    _cartItems.update { current ->
      current.mapNotNull { item ->
        if (item.productId == productId) {
          val next = item.quantity + delta
          if (next <= 0) null else item.copy(quantity = next)
        } else {
          item
        }
      }
    }
  }

  fun setQuantity(productId: String, rawText: String) {
    _error.value = null
    val digits = rawText.filter { it.isDigit() }.take(6)
    val parsed = digits.toIntOrNull() ?: 1
    _cartItems.update { current ->
      current.map { item ->
        if (item.productId == productId) item.copy(quantity = parsed.coerceAtLeast(1)) else item
      }
    }
  }

  fun onItemPriceChanged(productId: String, rawText: String) {
    _error.value = null
    val sanitized = sanitizeMoneyInput(rawText)
    _cartItems.update { current ->
      current.map { item ->
        if (item.productId == productId) item.copy(priceText = sanitized) else item
      }
    }
  }

  fun removeItem(productId: String) {
    _cartItems.update { current -> current.filterNot { it.productId == productId } }
  }

  fun onNotesChanged(value: String) {
    _notes.value = value
  }

  fun onCorrectionReasonChanged(value: String) {
    _correctionReason.value = value
  }

  fun startCorrection(record: QuickSaleRecord) {
    _correctingTx.value = record
    _correctionReason.value = ""
    _notes.value = record.notes
    _cartItems.value =
      record.items.map { item ->
        QuickOutCartItem(
          productId = item.productId,
          productName = item.productName,
          productUnit = item.productUnit,
          isTracked = item.wasTracked,
          currentCalculatedStock = null,
          quantity = item.quantity,
          priceText = formatPaiseForInput(item.unitPricePaise),
          note = item.note,
        )
      }
    _error.value = null
    _selectedTab.value = 0
  }

  fun cancelCorrection() {
    _correctingTx.value = null
    _correctionReason.value = ""
    _cartItems.value = emptyList()
    _notes.value = ""
    _error.value = null
  }

  fun submitQuickStockOut() {
    val cart = _cartItems.value
    if (cart.isEmpty()) {
      _error.value = "Select at least one product first."
      return
    }

    val lineDrafts = mutableListOf<QuickSaleItemDraft>()
    for (item in cart) {
      if (item.quantity <= 0) {
        _error.value = "Quantity must be at least 1 for ${item.productName}."
        return
      }
      val pricePaise =
        if (item.priceText.isBlank()) null else parseRupeesToPaise(item.priceText)
      if (item.priceText.isNotBlank() && pricePaise == null) {
        _error.value = "Enter a valid selling price for ${item.productName} or leave blank."
        return
      }
      lineDrafts.add(
        QuickSaleItemDraft(
          productId = item.productId,
          quantity = item.quantity,
          unitPricePaise = pricePaise,
          note = item.note,
        )
      )
    }

    val draft = QuickSaleDraft(items = lineDrafts, notes = _notes.value)
    val correcting = _correctingTx.value
    val reason = _correctionReason.value

    viewModelScope.launch {
      _isSaving.value = true
      _error.value = null
      val result =
        if (correcting != null) {
          inventoryRepository.correctQuickSale(
            originalQuickSaleId = correcting.id,
            newDraft = draft,
            reason = reason,
          )
        } else {
          inventoryRepository.recordQuickSale(draft)
        }

      when (result) {
        is CatalogResult.Success -> {
          _isSaving.value = false
          _cartItems.value = emptyList()
          _notes.value = ""
          _correctingTx.value = null
          _correctionReason.value = ""
          val msg =
            if (correcting != null) {
              "Saved correction ${result.data.transactionCode} (replaces ${correcting.transactionCode})"
            } else {
              "Recorded ${result.data.transactionCode}"
            }
          _events.emit(QuickStockOutEvent.Message(msg))
          _selectedTab.value = 1
        }
        is CatalogResult.ValidationError -> {
          _isSaving.value = false
          _error.value = result.message
        }
      }
    }
  }

  fun requestUndo(record: QuickSaleRecord) {
    _undoDialog.value = UndoDialogState(transaction = record, reason = "")
  }

  fun dismissUndoDialog() {
    _undoDialog.value = UndoDialogState()
  }

  fun onUndoReasonChanged(value: String) {
    _undoDialog.update { it.copy(reason = value) }
  }

  fun confirmUndo() {
    val tx = _undoDialog.value.transaction ?: return
    val reason = _undoDialog.value.reason
    viewModelScope.launch {
      _undoDialog.update { it.copy(isSubmitting = true) }
      when (val result = inventoryRepository.undoQuickSale(tx.id, reason)) {
        is CatalogResult.Success -> {
          _undoDialog.value = UndoDialogState()
          _events.emit(
            QuickStockOutEvent.Message(
              "Undid ${tx.transactionCode}. Tracked stock restored via reversal entry."
            )
          )
        }
        is CatalogResult.ValidationError -> {
          _undoDialog.value = UndoDialogState()
          _events.emit(QuickStockOutEvent.Message(result.message))
        }
      }
    }
  }

  private fun sanitizeMoneyInput(raw: String): String {
    val allowed = raw.filter { it.isDigit() || it == '.' }
    val firstDot = allowed.indexOf('.')
    if (firstDot == -1) return allowed.take(10)
    val integerPart = allowed.substring(0, firstDot).take(10)
    val decimalPart = allowed.substring(firstDot + 1).replace(".", "").take(2)
    return "$integerPart.$decimalPart"
  }

  class Factory(
    private val catalogRepository: CatalogRepository,
    private val inventoryRepository: InventoryRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      if (modelClass.isAssignableFrom(QuickStockOutViewModel::class.java)) {
        return QuickStockOutViewModel(catalogRepository, inventoryRepository) as T
      }
      throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
  }
}
