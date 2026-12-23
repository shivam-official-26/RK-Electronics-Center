package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.CatalogResult
import com.example.data.model.Category
import com.example.data.model.Product
import com.example.data.model.PurchasePriceRecord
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
import kotlinx.coroutines.launch

data class ProductsListUiState(
  val products: List<Product> = emptyList(),
  val activeCategories: List<Category> = emptyList(),
  val selectedCategoryId: String? = null,
  val searchQuery: String = "",
  val showArchived: Boolean = false,
  val activeCount: Int = 0,
  val archivedCount: Int = 0,
)

class ProductsListViewModel(repository: CatalogRepository) : ViewModel() {
  private val _searchQuery = MutableStateFlow("")
  private val _selectedCategoryId = MutableStateFlow<String?>(null)
  private val _showArchived = MutableStateFlow(false)

  val uiState: StateFlow<ProductsListUiState> =
    combine(
      repository.allProducts,
      repository.activeCategories,
      _searchQuery,
      _selectedCategoryId,
      _showArchived,
    ) { allProducts, activeCategories, query, selectedCategoryId, showArchived ->
      val activeCount = allProducts.count { !it.isArchived }
      val archivedCount = allProducts.count { it.isArchived }
      val filtered =
        allProducts
          .filter { it.isArchived == showArchived }
          .filter { product ->
            selectedCategoryId == null || product.categoryId == selectedCategoryId
          }
          .filter { product -> product.matchesSearchQuery(query) }

      ProductsListUiState(
        products = filtered,
        activeCategories = activeCategories,
        selectedCategoryId = selectedCategoryId,
        searchQuery = query,
        showArchived = showArchived,
        activeCount = activeCount,
        archivedCount = archivedCount,
      )
    }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ProductsListUiState(),
      )

  fun onSearchQueryChanged(query: String) {
    _searchQuery.value = query
  }

  fun onCategorySelected(categoryId: String?) {
    _selectedCategoryId.value = categoryId
  }

  fun onShowArchivedChanged(showArchived: Boolean) {
    _showArchived.value = showArchived
  }

  class Factory(private val repository: CatalogRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      if (modelClass.isAssignableFrom(ProductsListViewModel::class.java)) {
        return ProductsListViewModel(repository) as T
      }
      throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
  }
}

sealed interface ProductDetailUiState {
  data object Loading : ProductDetailUiState

  data object NotFound : ProductDetailUiState

  data class Ready(
    val product: Product,
    val priceHistory: List<PurchasePriceRecord>,
    val stockMovements: List<StockMovementRecord>,
    val showArchiveDialog: Boolean = false,
  ) : ProductDetailUiState
}

sealed interface ProductDetailEvent {
  data class Message(val text: String) : ProductDetailEvent
}

class ProductDetailViewModel(
  private val productId: String,
  private val repository: CatalogRepository,
  inventoryRepository: InventoryRepository,
) : ViewModel() {
  private val _showArchiveDialog = MutableStateFlow(false)
  private val _events = MutableSharedFlow<ProductDetailEvent>()
  val events: SharedFlow<ProductDetailEvent> = _events.asSharedFlow()

  val uiState: StateFlow<ProductDetailUiState> =
    combine(
      repository.observeProductById(productId),
      repository.observePriceHistory(productId),
      inventoryRepository.observeMovementsForProduct(productId),
      _showArchiveDialog,
    ) { product, history, movements, showDialog ->
      if (product == null) {
        ProductDetailUiState.NotFound
      } else {
        ProductDetailUiState.Ready(
          product = product,
          priceHistory = history,
          stockMovements = movements,
          showArchiveDialog = showDialog,
        )
      }
    }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ProductDetailUiState.Loading,
      )

  fun requestArchiveToggle() {
    _showArchiveDialog.value = true
  }

  fun dismissArchiveDialog() {
    _showArchiveDialog.value = false
  }

  fun confirmArchiveToggle() {
    val current = (uiState.value as? ProductDetailUiState.Ready)?.product ?: return
    val newArchived = !current.isArchived
    _showArchiveDialog.value = false
    viewModelScope.launch {
      when (val result = repository.setProductArchived(current.id, newArchived)) {
        is CatalogResult.Success -> {
          val msg =
            if (newArchived) "Archived \"${current.name}\"" else "Restored \"${current.name}\""
          _events.emit(ProductDetailEvent.Message(msg))
        }
        is CatalogResult.ValidationError -> {
          _events.emit(ProductDetailEvent.Message(result.message))
        }
      }
    }
  }

  class Factory(
    private val productId: String,
    private val repository: CatalogRepository,
    private val inventoryRepository: InventoryRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      if (modelClass.isAssignableFrom(ProductDetailViewModel::class.java)) {
        return ProductDetailViewModel(productId, repository, inventoryRepository) as T
      }
      throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
  }
}
