package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.CatalogResult
import com.example.data.model.Category
import com.example.data.repository.CatalogRepository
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

data class CategoriesUiState(
  val categories: List<Category> = emptyList(),
  val searchQuery: String = "",
  val showArchived: Boolean = false,
  val activeCount: Int = 0,
  val archivedCount: Int = 0,
  val dialogVisible: Boolean = false,
  val editingCategory: Category? = null,
  val nameInput: String = "",
  val descriptionInput: String = "",
  val nameError: String? = null,
  val isSaving: Boolean = false,
  val archiveTarget: Category? = null,
)

sealed interface CategoriesEvent {
  data class Message(val text: String) : CategoriesEvent
}

class CategoriesViewModel(private val repository: CatalogRepository) : ViewModel() {
  private val _searchQuery = MutableStateFlow("")
  private val _showArchived = MutableStateFlow(false)
  private val _dialogState = MutableStateFlow(CategoryDialogInternalState())
  private val _archiveTarget = MutableStateFlow<Category?>(null)

  private val _events = MutableSharedFlow<CategoriesEvent>()
  val events: SharedFlow<CategoriesEvent> = _events.asSharedFlow()

  val uiState: StateFlow<CategoriesUiState> =
    combine(
      repository.allCategories,
      _searchQuery,
      _showArchived,
      _dialogState,
      _archiveTarget,
    ) { all, query, showArchived, dialog, archiveTarget ->
      val trimmed = query.trim().lowercase()
      val activeCount = all.count { !it.isArchived }
      val archivedCount = all.count { it.isArchived }
      val filtered =
        all
          .filter { it.isArchived == showArchived }
          .filter { category ->
            trimmed.isEmpty() ||
              category.name.lowercase().contains(trimmed) ||
              category.description.lowercase().contains(trimmed)
          }
      CategoriesUiState(
        categories = filtered,
        searchQuery = query,
        showArchived = showArchived,
        activeCount = activeCount,
        archivedCount = archivedCount,
        dialogVisible = dialog.visible,
        editingCategory = dialog.editingCategory,
        nameInput = dialog.nameInput,
        descriptionInput = dialog.descriptionInput,
        nameError = dialog.nameError,
        isSaving = dialog.isSaving,
        archiveTarget = archiveTarget,
      )
    }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CategoriesUiState(),
      )

  fun onSearchQueryChanged(query: String) {
    _searchQuery.value = query
  }

  fun onShowArchivedChanged(showArchived: Boolean) {
    _showArchived.value = showArchived
  }

  fun openCreateDialog() {
    _dialogState.value = CategoryDialogInternalState(visible = true)
  }

  fun openEditDialog(category: Category) {
    _dialogState.value =
      CategoryDialogInternalState(
        visible = true,
        editingCategory = category,
        nameInput = category.name,
        descriptionInput = category.description,
      )
  }

  fun dismissDialog() {
    _dialogState.value = CategoryDialogInternalState()
  }

  fun onNameInputChanged(value: String) {
    _dialogState.update { it.copy(nameInput = value, nameError = null) }
  }

  fun onDescriptionInputChanged(value: String) {
    _dialogState.update { it.copy(descriptionInput = value) }
  }

  fun saveCategory() {
    val dialog = _dialogState.value
    if (dialog.nameInput.trim().isEmpty()) {
      _dialogState.update { it.copy(nameError = "Category name is required.") }
      return
    }

    viewModelScope.launch {
      _dialogState.update { it.copy(isSaving = true, nameError = null) }
      val result =
        if (dialog.editingCategory == null) {
          repository.createCategory(
            name = dialog.nameInput,
            description = dialog.descriptionInput,
          )
        } else {
          repository.updateCategory(
            id = dialog.editingCategory.id,
            name = dialog.nameInput,
            description = dialog.descriptionInput,
          )
        }

      when (result) {
        is CatalogResult.Success -> {
          val message =
            if (dialog.editingCategory == null) {
              "Category \"${result.data.name}\" added"
            } else {
              "Category updated to \"${result.data.name}\""
            }
          _dialogState.value = CategoryDialogInternalState()
          _events.emit(CategoriesEvent.Message(message))
        }
        is CatalogResult.ValidationError -> {
          _dialogState.update { it.copy(isSaving = false, nameError = result.message) }
        }
      }
    }
  }

  fun requestArchive(category: Category) {
    _archiveTarget.value = category
  }

  fun dismissArchiveDialog() {
    _archiveTarget.value = null
  }

  fun confirmArchiveToggle() {
    val target = _archiveTarget.value ?: return
    val newArchived = !target.isArchived
    _archiveTarget.value = null
    viewModelScope.launch {
      val result = repository.setCategoryArchived(target.id, newArchived)
      when (result) {
        is CatalogResult.Success -> {
          val msg =
            if (newArchived) "Archived \"${target.name}\"" else "Restored \"${target.name}\""
          _events.emit(CategoriesEvent.Message(msg))
        }
        is CatalogResult.ValidationError -> {
          _events.emit(CategoriesEvent.Message(result.message))
        }
      }
    }
  }

  private data class CategoryDialogInternalState(
    val visible: Boolean = false,
    val editingCategory: Category? = null,
    val nameInput: String = "",
    val descriptionInput: String = "",
    val nameError: String? = null,
    val isSaving: Boolean = false,
  )

  class Factory(private val repository: CatalogRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      if (modelClass.isAssignableFrom(CategoriesViewModel::class.java)) {
        return CategoriesViewModel(repository) as T
      }
      throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
  }
}
