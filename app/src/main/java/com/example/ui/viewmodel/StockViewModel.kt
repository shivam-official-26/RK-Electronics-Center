package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.CatalogResult
import com.example.data.model.Product
import com.example.data.model.StockAlertStatus
import com.example.data.model.StockMovementRecord
import com.example.data.repository.CatalogRepository
import com.example.data.repository.InventoryRepository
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

enum class StockFilter(val label: String) {
  ALL("All"),
  ALERTS("Alerts"),
  OUT_OF_STOCK("Out"),
  LOW_STOCK("Low"),
  TRACKED("Tracked"),
  NOT_TRACKED("Not Tracked"),
}

enum class StockActionType(val label: String) {
  ADD("Add"),
  DEDUCT("Deduct"),
  PHYSICAL_COUNT("Count"),
}

data class StockDialogState(
  val product: Product? = null,
  val actionType: StockActionType = StockActionType.ADD,
  val quantityText: String = "",
  val note: String = "",
  val error: String? = null,
  val isSaving: Boolean = false,
)

data class ReorderDialogState(
  val product: Product? = null,
  val thresholdText: String = "",
  val error: String? = null,
  val isSaving: Boolean = false,
)

data class StartTrackingDialogState(
  val product: Product? = null,
  val initialStockText: String = "",
  val reorderLevelText: String = "5",
  val note: String = "",
  val error: String? = null,
  val isSaving: Boolean = false,
)

data class StockUiState(
  val products: List<Product> = emptyList(),
  val movements: List<StockMovementRecord> = emptyList(),
  val searchQuery: String = "",
  val selectedFilter: StockFilter = StockFilter.ALL,
  val selectedTab: Int = 0, // 0 = Inventory, 1 = Movements
  val outOfStockCount: Int = 0,
  val lowStockCount: Int = 0,
  val trackedCount: Int = 0,
  val notTrackedCount: Int = 0,
  val adjustDialog: StockDialogState = StockDialogState(),
  val reorderDialog: ReorderDialogState = ReorderDialogState(),
  val startTrackingDialog: StartTrackingDialogState = StartTrackingDialogState(),
)

sealed interface StockEvent {
  data class Message(val text: String) : StockEvent
}

class StockViewModel(
  catalogRepository: CatalogRepository,
  private val inventoryRepository: InventoryRepository,
) : ViewModel() {
  private val _searchQuery = MutableStateFlow("")
  private val _selectedFilter = MutableStateFlow(StockFilter.ALL)
  private val _selectedTab = MutableStateFlow(0)
  private val _adjustDialog = MutableStateFlow(StockDialogState())
  private val _reorderDialog = MutableStateFlow(ReorderDialogState())
  private val _startTrackingDialog = MutableStateFlow(StartTrackingDialogState())

  private val _events = MutableSharedFlow<StockEvent>()
  val events: SharedFlow<StockEvent> = _events.asSharedFlow()

  val uiState: StateFlow<StockUiState> =
    combine(
      combine(catalogRepository.allProducts, inventoryRepository.allMovements) { p, m -> p to m },
      combine(_searchQuery, _selectedFilter, _selectedTab) { q, f, t -> Triple(q, f, t) },
      combine(_adjustDialog, _reorderDialog, _startTrackingDialog) { a, r, s -> Triple(a, r, s) },
    ) { (allProducts, allMovements), (query, filter, tab), (adjust, reorder, startTrack) ->
      val activeProducts = allProducts.filterNot { it.isArchived }
      val outCount = activeProducts.count { it.stockAlertStatus == StockAlertStatus.OUT_OF_STOCK }
      val lowCount = activeProducts.count { it.stockAlertStatus == StockAlertStatus.LOW_STOCK }
      val trackedCount = activeProducts.count { it.isTracked }
      val notTrackedCount = activeProducts.count { !it.isTracked }

      val filteredProducts =
        activeProducts
          .filter { p ->
            when (filter) {
              StockFilter.ALL -> true
              StockFilter.ALERTS ->
                p.stockAlertStatus == StockAlertStatus.OUT_OF_STOCK ||
                  p.stockAlertStatus == StockAlertStatus.LOW_STOCK
              StockFilter.OUT_OF_STOCK -> p.stockAlertStatus == StockAlertStatus.OUT_OF_STOCK
              StockFilter.LOW_STOCK -> p.stockAlertStatus == StockAlertStatus.LOW_STOCK
              StockFilter.TRACKED -> p.isTracked
              StockFilter.NOT_TRACKED -> !p.isTracked
            }
          }
          .filter { it.matchesSearchQuery(query) }

      val filteredMovements =
        if (query.isBlank()) allMovements
        else {
          val q = query.trim().lowercase()
          allMovements.filter {
            it.productName.lowercase().contains(q) ||
              it.note.lowercase().contains(q) ||
              it.referenceId.orEmpty().lowercase().contains(q)
          }
        }

      StockUiState(
        products = filteredProducts,
        movements = filteredMovements,
        searchQuery = query,
        selectedFilter = filter,
        selectedTab = tab,
        outOfStockCount = outCount,
        lowStockCount = lowCount,
        trackedCount = trackedCount,
        notTrackedCount = notTrackedCount,
        adjustDialog = adjust,
        reorderDialog = reorder,
        startTrackingDialog = startTrack,
      )
    }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = StockUiState(),
      )

  fun onSearchQueryChanged(query: String) {
    _searchQuery.value = query
  }

  fun onFilterSelected(filter: StockFilter) {
    _selectedFilter.value = filter
  }

  fun onTabSelected(index: Int) {
    _selectedTab.value = index
  }

  // Stock Adjustment / Physical Count Dialog
  fun openAdjustDialog(product: Product, initialAction: StockActionType = StockActionType.ADD) {
    _adjustDialog.value = StockDialogState(product = product, actionType = initialAction)
  }

  fun dismissAdjustDialog() {
    _adjustDialog.value = StockDialogState()
  }

  fun onAdjustActionChanged(action: StockActionType) {
    _adjustDialog.update { it.copy(actionType = action, error = null) }
  }

  fun onAdjustQuantityChanged(value: String) {
    _adjustDialog.update { it.copy(quantityText = value.filter { c -> c.isDigit() }.take(8), error = null) }
  }

  fun onAdjustNoteChanged(value: String) {
    _adjustDialog.update { it.copy(note = value) }
  }

  fun submitAdjustment() {
    val dialog = _adjustDialog.value
    val product = dialog.product ?: return
    val qty = dialog.quantityText.toIntOrNull()
    if (qty == null) {
      _adjustDialog.update { it.copy(error = "Enter a valid whole number.") }
      return
    }
    if (dialog.actionType != StockActionType.PHYSICAL_COUNT && qty <= 0) {
      _adjustDialog.update { it.copy(error = "Quantity must be greater than 0.") }
      return
    }
    if (qty < 0) {
      _adjustDialog.update { it.copy(error = "Quantity cannot be negative.") }
      return
    }

    viewModelScope.launch {
      _adjustDialog.update { it.copy(isSaving = true, error = null) }
      val result =
        when (dialog.actionType) {
          StockActionType.ADD ->
            inventoryRepository.recordStockAddition(product.id, qty, dialog.note)
          StockActionType.DEDUCT ->
            inventoryRepository.recordStockDeduction(product.id, qty, dialog.note)
          StockActionType.PHYSICAL_COUNT ->
            inventoryRepository.recordPhysicalCount(product.id, qty, dialog.note)
        }
      when (result) {
        is CatalogResult.Success -> {
          _adjustDialog.value = StockDialogState()
          _events.emit(
            StockEvent.Message("${product.name}: stock is now ${result.data}")
          )
        }
        is CatalogResult.ValidationError -> {
          _adjustDialog.update { it.copy(isSaving = false, error = result.message) }
        }
      }
    }
  }

  // Reorder Level Dialog
  fun openReorderDialog(product: Product) {
    _reorderDialog.value =
      ReorderDialogState(product = product, thresholdText = product.reorderLevel.toString())
  }

  fun dismissReorderDialog() {
    _reorderDialog.value = ReorderDialogState()
  }

  fun onReorderThresholdChanged(value: String) {
    _reorderDialog.update {
      it.copy(thresholdText = value.filter { c -> c.isDigit() }.take(6), error = null)
    }
  }

  fun submitReorderLevel() {
    val dialog = _reorderDialog.value
    val product = dialog.product ?: return
    val level = dialog.thresholdText.toIntOrNull()
    if (level == null || level < 0) {
      _reorderDialog.update { it.copy(error = "Enter a valid non-negative whole number.") }
      return
    }
    viewModelScope.launch {
      _reorderDialog.update { it.copy(isSaving = true, error = null) }
      when (val result = inventoryRepository.updateReorderLevel(product.id, level)) {
        is CatalogResult.Success -> {
          _reorderDialog.value = ReorderDialogState()
          _events.emit(StockEvent.Message("Reorder level updated to $level for ${product.name}"))
        }
        is CatalogResult.ValidationError -> {
          _reorderDialog.update { it.copy(isSaving = false, error = result.message) }
        }
      }
    }
  }

  // Switch NOT_TRACKED -> TRACKED Dialog
  fun openStartTrackingDialog(product: Product) {
    _startTrackingDialog.value =
      StartTrackingDialogState(
        product = product,
        initialStockText = "",
        reorderLevelText = product.reorderLevel.toString(),
      )
  }

  fun dismissStartTrackingDialog() {
    _startTrackingDialog.value = StartTrackingDialogState()
  }

  fun onStartTrackingInitialChanged(value: String) {
    _startTrackingDialog.update {
      it.copy(initialStockText = value.filter { c -> c.isDigit() }.take(8), error = null)
    }
  }

  fun onStartTrackingReorderChanged(value: String) {
    _startTrackingDialog.update {
      it.copy(reorderLevelText = value.filter { c -> c.isDigit() }.take(6), error = null)
    }
  }

  fun onStartTrackingNoteChanged(value: String) {
    _startTrackingDialog.update { it.copy(note = value) }
  }

  fun submitStartTracking() {
    val dialog = _startTrackingDialog.value
    val product = dialog.product ?: return
    val initialQty = dialog.initialStockText.toIntOrNull()
    if (initialQty == null || initialQty < 0) {
      _startTrackingDialog.update {
        it.copy(error = "Enter the current counted stock (0 or higher).")
      }
      return
    }
    val reorder = dialog.reorderLevelText.toIntOrNull() ?: 5
    if (reorder < 0) {
      _startTrackingDialog.update { it.copy(error = "Reorder level cannot be negative.") }
      return
    }
    viewModelScope.launch {
      _startTrackingDialog.update { it.copy(isSaving = true, error = null) }
      when (
        val result =
          inventoryRepository.switchToTrackedMode(
            productId = product.id,
            initialStock = initialQty,
            reorderLevel = reorder,
            note = dialog.note,
          )
      ) {
        is CatalogResult.Success -> {
          _startTrackingDialog.value = StartTrackingDialogState()
          _events.emit(
            StockEvent.Message("Now tracking ${product.name} with ${result.data} starting stock")
          )
        }
        is CatalogResult.ValidationError -> {
          _startTrackingDialog.update { it.copy(isSaving = false, error = result.message) }
        }
      }
    }
  }

  class Factory(
    private val catalogRepository: CatalogRepository,
    private val inventoryRepository: InventoryRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      if (modelClass.isAssignableFrom(StockViewModel::class.java)) {
        return StockViewModel(catalogRepository, inventoryRepository) as T
      }
      throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
  }
}
