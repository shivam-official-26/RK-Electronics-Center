package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.DashboardSummary
import com.example.data.model.EnhancedDashboardData
import com.example.data.model.ShopSettings
import com.example.data.model.ThemeMode
import com.example.data.repository.ReportsRepository
import com.example.data.repository.ShopRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class MainViewModel(repository: ShopRepository) : ViewModel() {
  val themeMode: StateFlow<ThemeMode> =
    repository.settings
      .map { it.themeMode }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ThemeMode.SYSTEM,
      )

  class Factory(private val repository: ShopRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
        return MainViewModel(repository) as T
      }
      throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
  }
}

sealed interface DashboardUiState {
  data object Loading : DashboardUiState

  data class Ready(
    val settings: ShopSettings,
    val summary: DashboardSummary,
    val enhanced: EnhancedDashboardData,
  ) : DashboardUiState
}

class DashboardViewModel(
  repository: ShopRepository,
  reportsRepository: ReportsRepository,
) : ViewModel() {
  val uiState: StateFlow<DashboardUiState> =
    combine(
      repository.settings,
      repository.dashboardSummary,
      reportsRepository.enhancedDashboard,
    ) { settings, summary, enhanced ->
      DashboardUiState.Ready(settings = settings, summary = summary, enhanced = enhanced)
    }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DashboardUiState.Loading,
      )

  class Factory(
    private val repository: ShopRepository,
    private val reportsRepository: ReportsRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      if (modelClass.isAssignableFrom(DashboardViewModel::class.java)) {
        return DashboardViewModel(repository, reportsRepository) as T
      }
      throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
  }
}
