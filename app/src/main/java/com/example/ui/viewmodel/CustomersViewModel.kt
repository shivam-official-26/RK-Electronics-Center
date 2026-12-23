package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.CustomerSummary
import com.example.data.repository.CustomerUdhaarRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

enum class CustomerFilter(val label: String) {
  ACTIVE("Active"),
  WITH_DUE("With Due"),
  SETTLED("Settled"),
  ARCHIVED("Archived"),
}

data class CustomersUiState(
  val isLoading: Boolean = true,
  val customers: List<CustomerSummary> = emptyList(),
  val searchQuery: String = "",
  val filter: CustomerFilter = CustomerFilter.ACTIVE,
  val activeCount: Int = 0,
  val withDueCount: Int = 0,
  val archivedCount: Int = 0,
  val totalDuePaise: Long = 0L,
)

class CustomersViewModel(
  repository: CustomerUdhaarRepository,
) : ViewModel() {
  private val searchQuery = MutableStateFlow("")
  private val selectedFilter = MutableStateFlow(CustomerFilter.ACTIVE)

  val uiState: StateFlow<CustomersUiState> =
    combine(
        repository.allCustomers,
        searchQuery,
        selectedFilter,
      ) { all, query, filter ->
        val active = all.filter { !it.isArchived }
        val archived = all.filter { it.isArchived }
        val byFilter =
          when (filter) {
            CustomerFilter.ACTIVE -> active
            CustomerFilter.WITH_DUE -> active.filter { it.outstandingPaise > 0L }
            CustomerFilter.SETTLED -> active.filter { it.outstandingPaise <= 0L }
            CustomerFilter.ARCHIVED -> archived
          }
        val filtered =
          byFilter
            .filter { it.matchesSearchQuery(query) }
            .sortedWith(
              if (filter == CustomerFilter.WITH_DUE)
                compareByDescending<CustomerSummary> { it.outstandingPaise }
                  .thenBy { it.name.lowercase() }
              else compareBy<CustomerSummary> { it.name.lowercase() }
            )

        CustomersUiState(
          isLoading = false,
          customers = filtered,
          searchQuery = query,
          filter = filter,
          activeCount = active.size,
          withDueCount = active.count { it.outstandingPaise > 0L },
          archivedCount = archived.size,
          totalDuePaise = all.sumOf { it.outstandingPaise.coerceAtLeast(0L) },
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CustomersUiState(),
      )

  fun onSearchQueryChanged(query: String) {
    searchQuery.value = query
  }

  fun onFilterSelected(filter: CustomerFilter) {
    selectedFilter.value = filter
  }

  class Factory(private val repository: CustomerUdhaarRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return CustomersViewModel(repository) as T
    }
  }
}
