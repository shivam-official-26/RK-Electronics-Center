package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.CustomerSummary
import com.example.data.model.LedgerEntry
import com.example.data.model.UdhaarOverviewStats
import com.example.data.repository.CustomerUdhaarRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

enum class UdhaarFilter(val label: String) {
  WITH_DUE("With Due"),
  ALL("All Active"),
  SETTLED("Settled"),
}

data class UdhaarOverviewUiState(
  val isLoading: Boolean = true,
  val stats: UdhaarOverviewStats = UdhaarOverviewStats(),
  val customers: List<CustomerSummary> = emptyList(),
  val recentEntries: List<LedgerEntry> = emptyList(),
  val searchQuery: String = "",
  val filter: UdhaarFilter = UdhaarFilter.WITH_DUE,
)

class UdhaarOverviewViewModel(
  repository: CustomerUdhaarRepository,
) : ViewModel() {
  private val searchQuery = MutableStateFlow("")
  private val selectedFilter = MutableStateFlow(UdhaarFilter.WITH_DUE)

  val uiState: StateFlow<UdhaarOverviewUiState> =
    combine(
        repository.overviewStats,
        repository.allCustomers,
        repository.recentLedgerEntries,
        searchQuery,
        selectedFilter,
      ) { stats, customers, entries, query, filter ->
        val active = customers.filter { !it.isArchived }
        val filteredCustomers =
          when (filter) {
              UdhaarFilter.WITH_DUE -> active.filter { it.outstandingPaise > 0L }
              UdhaarFilter.ALL -> active
              UdhaarFilter.SETTLED -> active.filter { it.outstandingPaise <= 0L }
            }
            .filter { it.matchesSearchQuery(query) }
            .sortedWith(
              compareByDescending<CustomerSummary> { it.outstandingPaise }
                .thenBy { it.name.lowercase() }
            )

        val filteredEntries =
          entries
            .filter {
              query.isBlank() ||
                it.customerName.lowercase().contains(query.trim().lowercase()) ||
                it.note.lowercase().contains(query.trim().lowercase()) ||
                it.referenceNumber.lowercase().contains(query.trim().lowercase())
            }
            .take(80)

        UdhaarOverviewUiState(
          isLoading = false,
          stats = stats,
          customers = filteredCustomers,
          recentEntries = filteredEntries,
          searchQuery = query,
          filter = filter,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = UdhaarOverviewUiState(),
      )

  fun onSearchQueryChanged(query: String) {
    searchQuery.value = query
  }

  fun onFilterSelected(filter: UdhaarFilter) {
    selectedFilter.value = filter
  }

  class Factory(private val repository: CustomerUdhaarRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return UdhaarOverviewViewModel(repository) as T
    }
  }
}
