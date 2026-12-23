package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.ProductImageStore
import com.example.data.model.CatalogField
import com.example.data.model.CatalogResult
import com.example.data.model.Category
import com.example.data.model.ProductDraft
import com.example.data.model.ProductUnit
import com.example.data.model.StockTrackingMode
import com.example.data.repository.CatalogRepository
import com.example.ui.util.formatPaiseForInput
import com.example.ui.util.parseRupeesToPaise
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProductFormState(
  val isEditMode: Boolean = false,
  val isLoading: Boolean = false,
  val isSaving: Boolean = false,
  val isCopyingImage: Boolean = false,
  val existingProductId: String? = null,
  val originalTrackingMode: StockTrackingMode = StockTrackingMode.TRACKED,
  val stockTrackingMode: StockTrackingMode = StockTrackingMode.TRACKED,
  val currentCalculatedStock: Int? = null,
  val reorderLevelText: String = "5",
  val originalPurchasePricePaise: Long = 0L,
  val name: String = "",
  val selectedCategoryId: String = "",
  val selectedCategoryName: String = "",
  val openingStockText: String = "",
  val imagePath: String? = null,
  val brand: String = "",
  val model: String = "",
  val sku: String = "",
  val barcode: String = "",
  val manufacturerPartNumber: String = "",
  val description: String = "",
  val selectedUnit: ProductUnit = ProductUnit.PIECES,
  val customUnitText: String = "",
  val purchasePriceText: String = "",
  val wholesalePriceText: String = "",
  val retailPriceText: String = "",
  val mrpText: String = "",
  val priceChangeNote: String = "",
  val supplierName: String = "",
  val aliases: String = "",
  val notes: String = "",
  val availableCategories: List<Category> = emptyList(),
  val errors: Map<CatalogField, String> = emptyMap(),
  // Inline Create Category dialog state
  val showCreateCategoryDialog: Boolean = false,
  val newCategoryName: String = "",
  val newCategoryDescription: String = "",
  val newCategoryError: String? = null,
  val isCreatingCategory: Boolean = false,
) {
  val isPurchasePriceChanged: Boolean
    get() {
      if (!isEditMode) return false
      val parsed = parseRupeesToPaise(purchasePriceText) ?: 0L
      return parsed != originalPurchasePricePaise && parsed > 0L
    }

  val showOpeningStockField: Boolean
    get() =
      stockTrackingMode == StockTrackingMode.TRACKED &&
        (!isEditMode || originalTrackingMode == StockTrackingMode.NOT_TRACKED)
}

sealed interface ProductFormEvent {
  data class Saved(val productId: String, val isEdit: Boolean) : ProductFormEvent

  data class Message(val text: String) : ProductFormEvent
}

class ProductFormViewModel(
  private val existingProductId: String?,
  private val repository: CatalogRepository,
  private val imageStore: ProductImageStore,
) : ViewModel() {
  private val _uiState =
    MutableStateFlow(
      ProductFormState(
        isEditMode = existingProductId != null,
        isLoading = existingProductId != null,
        existingProductId = existingProductId,
      )
    )
  val uiState: StateFlow<ProductFormState> = _uiState.asStateFlow()

  private val _events = MutableSharedFlow<ProductFormEvent>()
  val events: SharedFlow<ProductFormEvent> = _events.asSharedFlow()

  init {
    viewModelScope.launch {
      repository.allCategories.collect { allCategories ->
        val active = allCategories.filterNot { it.isArchived }
        _uiState.update { state ->
          val currentSelectedName =
            allCategories.firstOrNull { it.id == state.selectedCategoryId }?.name.orEmpty()
          // Include the product's current category if editing a product whose category was archived.
          val selectable =
            if (
              state.isEditMode &&
                state.selectedCategoryId.isNotBlank() &&
                active.none { it.id == state.selectedCategoryId }
            ) {
              val archivedCurrent = allCategories.firstOrNull { it.id == state.selectedCategoryId }
              if (archivedCurrent != null) listOf(archivedCurrent) + active else active
            } else {
              active
            }
          state.copy(
            availableCategories = selectable,
            selectedCategoryName = currentSelectedName.ifEmpty { state.selectedCategoryName },
          )
        }
      }
    }

    if (existingProductId != null) {
      viewModelScope.launch {
        val product = repository.getProductOnce(existingProductId)
        if (product == null) {
          _uiState.update { it.copy(isLoading = false) }
          _events.emit(ProductFormEvent.Message("Product not found."))
          return@launch
        }
        val unitType = ProductUnit.fromStoredUnit(product.unit)
        _uiState.update { state ->
          state.copy(
            isLoading = false,
            existingProductId = product.id,
            originalTrackingMode = product.stockTrackingMode,
            stockTrackingMode = product.stockTrackingMode,
            currentCalculatedStock = product.calculatedStock,
            reorderLevelText = product.reorderLevel.toString(),
            originalPurchasePricePaise = product.purchasePricePaise,
            name = product.name,
            selectedCategoryId = product.categoryId.orEmpty(),
            selectedCategoryName = product.categoryName,
            openingStockText = if (product.isTracked) product.openingStock.toString() else "",
            imagePath = product.imagePath,
            brand = product.brand,
            model = product.model,
            sku = product.sku,
            barcode = product.barcode,
            manufacturerPartNumber = product.manufacturerPartNumber,
            description = product.description,
            selectedUnit = unitType,
            customUnitText = if (unitType == ProductUnit.CUSTOM) product.unit else "",
            purchasePriceText = formatPaiseForInput(product.purchasePricePaise),
            wholesalePriceText = formatPaiseForInput(product.wholesalePricePaise),
            retailPriceText = formatPaiseForInput(product.sellingPricePaise),
            mrpText = formatPaiseForInput(product.mrpPaise),
            supplierName = product.supplierName,
            aliases = product.aliases,
            notes = product.notes,
          )
        }
      }
    }
  }

  private fun clearError(field: CatalogField) {
    _uiState.update { it.copy(errors = it.errors - field) }
  }

  fun onNameChanged(value: String) {
    _uiState.update { it.copy(name = value, errors = it.errors - CatalogField.PRODUCT_NAME) }
  }

  fun onCategorySelected(category: Category) {
    _uiState.update {
      it.copy(
        selectedCategoryId = category.id,
        selectedCategoryName = category.name,
        errors = it.errors - CatalogField.PRODUCT_CATEGORY,
      )
    }
  }

  fun onTrackingModeSelected(mode: StockTrackingMode) {
    _uiState.update {
      it.copy(
        stockTrackingMode = mode,
        errors = it.errors - CatalogField.OPENING_STOCK - CatalogField.REORDER_LEVEL,
      )
    }
  }

  fun onOpeningStockChanged(value: String) {
    val digits = value.filter { it.isDigit() || it == '-' }.take(8)
    _uiState.update {
      it.copy(openingStockText = digits, errors = it.errors - CatalogField.OPENING_STOCK)
    }
  }

  fun onReorderLevelChanged(value: String) {
    val digits = value.filter { it.isDigit() || it == '-' }.take(6)
    _uiState.update {
      it.copy(reorderLevelText = digits, errors = it.errors - CatalogField.REORDER_LEVEL)
    }
  }

  fun onImagePicked(uri: Uri) {
    viewModelScope.launch {
      _uiState.update { it.copy(isCopyingImage = true) }
      val savedPath = imageStore.saveImageFromUri(uri)
      if (savedPath != null) {
        _uiState.update { it.copy(imagePath = savedPath, isCopyingImage = false) }
      } else {
        _uiState.update { it.copy(isCopyingImage = false) }
        _events.emit(ProductFormEvent.Message("Could not load selected image."))
      }
    }
  }

  fun onRemoveImage() {
    _uiState.update { it.copy(imagePath = null) }
  }

  fun onBrandChanged(value: String) {
    _uiState.update { it.copy(brand = value) }
  }

  fun onModelChanged(value: String) {
    _uiState.update { it.copy(model = value) }
  }

  fun onSkuChanged(value: String) {
    _uiState.update { it.copy(sku = value, errors = it.errors - CatalogField.SKU) }
  }

  fun onBarcodeChanged(value: String) {
    _uiState.update { it.copy(barcode = value, errors = it.errors - CatalogField.BARCODE) }
  }

  fun onMpnChanged(value: String) {
    _uiState.update { it.copy(manufacturerPartNumber = value) }
  }

  fun onDescriptionChanged(value: String) {
    _uiState.update { it.copy(description = value) }
  }

  fun onUnitSelected(unit: ProductUnit) {
    _uiState.update { it.copy(selectedUnit = unit, errors = it.errors - CatalogField.UNIT) }
  }

  fun onCustomUnitChanged(value: String) {
    _uiState.update { it.copy(customUnitText = value, errors = it.errors - CatalogField.UNIT) }
  }

  fun onPurchasePriceChanged(value: String) {
    _uiState.update {
      it.copy(purchasePriceText = sanitizeMoneyInput(value), errors = it.errors - CatalogField.PURCHASE_PRICE)
    }
  }

  fun onWholesalePriceChanged(value: String) {
    _uiState.update {
      it.copy(wholesalePriceText = sanitizeMoneyInput(value), errors = it.errors - CatalogField.WHOLESALE_PRICE)
    }
  }

  fun onRetailPriceChanged(value: String) {
    _uiState.update {
      it.copy(retailPriceText = sanitizeMoneyInput(value), errors = it.errors - CatalogField.RETAIL_PRICE)
    }
  }

  fun onMrpChanged(value: String) {
    _uiState.update {
      it.copy(
        mrpText = sanitizeMoneyInput(value),
        errors = it.errors - CatalogField.MRP - CatalogField.RETAIL_PRICE - CatalogField.WHOLESALE_PRICE,
      )
    }
  }

  fun onPriceChangeNoteChanged(value: String) {
    _uiState.update { it.copy(priceChangeNote = value) }
  }

  fun onSupplierChanged(value: String) {
    _uiState.update { it.copy(supplierName = value) }
  }

  fun onAliasesChanged(value: String) {
    _uiState.update { it.copy(aliases = value) }
  }

  fun onNotesChanged(value: String) {
    _uiState.update { it.copy(notes = value) }
  }

  // Inline Create Category Dialog actions
  fun openCreateCategoryDialog() {
    _uiState.update {
      it.copy(
        showCreateCategoryDialog = true,
        newCategoryName = "",
        newCategoryDescription = "",
        newCategoryError = null,
      )
    }
  }

  fun dismissCreateCategoryDialog() {
    _uiState.update { it.copy(showCreateCategoryDialog = false, newCategoryError = null) }
  }

  fun onNewCategoryNameChanged(value: String) {
    _uiState.update { it.copy(newCategoryName = value, newCategoryError = null) }
  }

  fun onNewCategoryDescriptionChanged(value: String) {
    _uiState.update { it.copy(newCategoryDescription = value) }
  }

  fun createInlineCategory() {
    val state = _uiState.value
    if (state.newCategoryName.trim().isEmpty()) {
      _uiState.update { it.copy(newCategoryError = "Category name is required.") }
      return
    }
    viewModelScope.launch {
      _uiState.update { it.copy(isCreatingCategory = true, newCategoryError = null) }
      when (
        val result =
          repository.createCategory(
            name = state.newCategoryName,
            description = state.newCategoryDescription,
          )
      ) {
        is CatalogResult.Success -> {
          _uiState.update {
            it.copy(
              showCreateCategoryDialog = false,
              isCreatingCategory = false,
              selectedCategoryId = result.data.id,
              selectedCategoryName = result.data.name,
              errors = it.errors - CatalogField.PRODUCT_CATEGORY,
            )
          }
          _events.emit(
            ProductFormEvent.Message("Created & selected category \"${result.data.name}\"")
          )
        }
        is CatalogResult.ValidationError -> {
          _uiState.update {
            it.copy(isCreatingCategory = false, newCategoryError = result.message)
          }
        }
      }
    }
  }

  fun saveProduct() {
    val state = _uiState.value
    val errors = mutableMapOf<CatalogField, String>()

    if (state.name.trim().isEmpty()) {
      errors[CatalogField.PRODUCT_NAME] = "Product name is required."
    }
    if (state.selectedCategoryId.isBlank()) {
      errors[CatalogField.PRODUCT_CATEGORY] = "Please select a category or create a new one."
    }

    val resolvedUnit =
      if (state.selectedUnit == ProductUnit.CUSTOM) {
        state.customUnitText.trim()
      } else {
        state.selectedUnit.code
      }
    if (resolvedUnit.isEmpty()) {
      errors[CatalogField.UNIT] = "Enter a custom unit name (e.g., Roll, Coil, Pair)."
    }

    val purchasePaise =
      if (state.purchasePriceText.isBlank()) 0L
      else parseRupeesToPaise(state.purchasePriceText)
    if (purchasePaise == null) {
      errors[CatalogField.PURCHASE_PRICE] = "Enter a valid non-negative price (max 2 decimals)."
    }

    val wholesalePaise =
      if (state.wholesalePriceText.isBlank()) 0L
      else parseRupeesToPaise(state.wholesalePriceText)
    if (wholesalePaise == null) {
      errors[CatalogField.WHOLESALE_PRICE] = "Enter a valid non-negative price (max 2 decimals)."
    }

    val retailPaise =
      if (state.retailPriceText.isBlank()) 0L
      else parseRupeesToPaise(state.retailPriceText)
    if (retailPaise == null) {
      errors[CatalogField.RETAIL_PRICE] = "Enter a valid non-negative price (max 2 decimals)."
    }

    val mrpPaise =
      if (state.mrpText.isBlank()) null
      else parseRupeesToPaise(state.mrpText)
    if (state.mrpText.isNotBlank() && mrpPaise == null) {
      errors[CatalogField.MRP] = "Enter a valid non-negative MRP (max 2 decimals)."
    }

    if (mrpPaise != null && mrpPaise > 0L) {
      if (retailPaise != null && retailPaise > mrpPaise) {
        errors[CatalogField.RETAIL_PRICE] = "Retail price cannot exceed MRP."
      }
      if (wholesalePaise != null && wholesalePaise > mrpPaise) {
        errors[CatalogField.WHOLESALE_PRICE] = "Wholesale price cannot exceed MRP."
      }
    }

    val openingStock: Int? =
      if (!state.showOpeningStockField || state.openingStockText.isBlank()) {
        null
      } else {
        state.openingStockText.trim().toIntOrNull()
      }
    if (state.showOpeningStockField && state.openingStockText.isNotBlank()) {
      if (openingStock == null || openingStock < 0) {
        errors[CatalogField.OPENING_STOCK] = "Enter a valid non-negative whole number."
      }
    }

    val reorderLevel: Int? =
      if (state.stockTrackingMode == StockTrackingMode.NOT_TRACKED || state.reorderLevelText.isBlank()) {
        null
      } else {
        state.reorderLevelText.trim().toIntOrNull()
      }
    if (state.stockTrackingMode == StockTrackingMode.TRACKED && state.reorderLevelText.isNotBlank()) {
      if (reorderLevel == null || reorderLevel < 0) {
        errors[CatalogField.REORDER_LEVEL] = "Enter a valid non-negative whole number."
      }
    }

    if (errors.isNotEmpty()) {
      _uiState.update { it.copy(errors = errors) }
      viewModelScope.launch {
        _events.emit(ProductFormEvent.Message("Please fix the highlighted fields."))
      }
      return
    }

    viewModelScope.launch {
      _uiState.update { it.copy(isSaving = true, errors = emptyMap()) }
      val result =
        repository.saveProduct(
          ProductDraft(
            existingProductId = state.existingProductId,
            name = state.name,
            categoryId = state.selectedCategoryId,
            stockTrackingMode = state.stockTrackingMode,
            openingStock = openingStock,
            reorderLevel = reorderLevel,
            imagePath = state.imagePath,
            brand = state.brand,
            model = state.model,
            sku = state.sku,
            barcode = state.barcode,
            manufacturerPartNumber = state.manufacturerPartNumber,
            description = state.description,
            unit = resolvedUnit,
            purchasePricePaise = purchasePaise ?: 0L,
            wholesalePricePaise = wholesalePaise ?: 0L,
            retailPricePaise = retailPaise ?: 0L,
            mrpPaise = mrpPaise,
            supplierName = state.supplierName,
            aliases = state.aliases,
            notes = state.notes,
            priceChangeNote = state.priceChangeNote,
          )
        )
      when (result) {
        is CatalogResult.Success -> {
          _uiState.update { it.copy(isSaving = false) }
          _events.emit(
            ProductFormEvent.Saved(productId = result.data.id, isEdit = state.isEditMode)
          )
        }
        is CatalogResult.ValidationError -> {
          _uiState.update {
            it.copy(isSaving = false, errors = mapOf(result.field to result.message))
          }
          _events.emit(ProductFormEvent.Message(result.message))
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
    private val existingProductId: String?,
    private val repository: CatalogRepository,
    private val imageStore: ProductImageStore,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      if (modelClass.isAssignableFrom(ProductFormViewModel::class.java)) {
        return ProductFormViewModel(existingProductId, repository, imageStore) as T
      }
      throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
  }
}
