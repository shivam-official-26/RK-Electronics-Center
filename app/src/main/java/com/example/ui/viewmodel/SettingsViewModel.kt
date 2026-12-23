package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.DashboardSummary
import com.example.data.model.ShopSettings
import com.example.data.model.ThemeMode
import com.example.data.repository.ShopRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsFormState(
  val shopName: String = "RK Electronics Center",
  val ownerName: String = "",
  val phoneNumber: String = "",
  val gstin: String = "",
  val streetAddress: String = "",
  val cityState: String = "",
  val lowStockThresholdText: String = "5",
  val deviceLabel: String = "Admin Phone 1",
  val deviceId: String = "",
  val themeMode: ThemeMode = ThemeMode.SYSTEM,
  val lastUpdatedAt: Long = 0L,
  val shopNameError: Boolean = false,
  val phoneError: Boolean = false,
  val thresholdError: Boolean = false,
  val isSaving: Boolean = false,
  val isDirty: Boolean = false,
  val isLoaded: Boolean = false,
  val dbSummary: DashboardSummary = DashboardSummary(),
)

sealed interface SettingsEvent {
  data object Saved : SettingsEvent
}

class SettingsViewModel(private val repository: ShopRepository) : ViewModel() {

  private var lastPersisted: ShopSettings = ShopSettings()

  private val _uiState = MutableStateFlow(SettingsFormState())
  val uiState: StateFlow<SettingsFormState> = _uiState.asStateFlow()

  private val _events = MutableSharedFlow<SettingsEvent>()
  val events: SharedFlow<SettingsEvent> = _events.asSharedFlow()

  init {
    viewModelScope.launch {
      combine(repository.settings, repository.dashboardSummary) { settings, summary ->
          settings to summary
        }
        .collect { (settings, summary) ->
          lastPersisted = settings
          _uiState.update { current ->
            if (!current.isLoaded || !current.isDirty) {
              SettingsFormState(
                shopName = settings.shopName,
                ownerName = settings.ownerName,
                phoneNumber = settings.phoneNumber,
                gstin = settings.gstin,
                streetAddress = settings.streetAddress,
                cityState = settings.cityState,
                lowStockThresholdText = settings.lowStockThreshold.toString(),
                deviceLabel = settings.deviceLabel,
                deviceId = settings.deviceId,
                themeMode = settings.themeMode,
                lastUpdatedAt = settings.updatedAt,
                isLoaded = true,
                isDirty = false,
                dbSummary = summary,
              )
            } else {
              current.copy(
                deviceId = settings.deviceId,
                lastUpdatedAt = settings.updatedAt,
                dbSummary = summary,
              )
            }
          }
        }
    }
  }

  fun onShopNameChanged(value: String) {
    _uiState.update {
      it.copy(shopName = value, shopNameError = false, isDirty = true)
    }
  }

  fun onOwnerNameChanged(value: String) {
    _uiState.update { it.copy(ownerName = value, isDirty = true) }
  }

  fun onPhoneChanged(value: String) {
    val filtered = value.filter { it.isDigit() || it == '+' || it == ' ' || it == '-' }
    _uiState.update { it.copy(phoneNumber = filtered, phoneError = false, isDirty = true) }
  }

  fun onGstinChanged(value: String) {
    _uiState.update { it.copy(gstin = value.take(15).uppercase(), isDirty = true) }
  }

  fun onStreetAddressChanged(value: String) {
    _uiState.update { it.copy(streetAddress = value, isDirty = true) }
  }

  fun onCityStateChanged(value: String) {
    _uiState.update { it.copy(cityState = value, isDirty = true) }
  }

  fun onLowStockThresholdChanged(value: String) {
    val digitsOnly = value.filter { it.isDigit() }.take(5)
    _uiState.update {
      it.copy(lowStockThresholdText = digitsOnly, thresholdError = false, isDirty = true)
    }
  }

  fun onDeviceLabelChanged(value: String) {
    _uiState.update { it.copy(deviceLabel = value, isDirty = true) }
  }

  fun onThemeModeSelected(mode: ThemeMode) {
    _uiState.update { it.copy(themeMode = mode, isDirty = true) }
  }

  fun discardChanges() {
    val settings = lastPersisted
    _uiState.update { current ->
      current.copy(
        shopName = settings.shopName,
        ownerName = settings.ownerName,
        phoneNumber = settings.phoneNumber,
        gstin = settings.gstin,
        streetAddress = settings.streetAddress,
        cityState = settings.cityState,
        lowStockThresholdText = settings.lowStockThreshold.toString(),
        deviceLabel = settings.deviceLabel,
        themeMode = settings.themeMode,
        shopNameError = false,
        phoneError = false,
        thresholdError = false,
        isDirty = false,
      )
    }
  }

  fun saveSettings() {
    val state = _uiState.value
    val trimmedShopName = state.shopName.trim()
    val parsedThreshold = state.lowStockThresholdText.toIntOrNull()
    val trimmedPhone = state.phoneNumber.trim()
    val digitsCount = trimmedPhone.count { it.isDigit() }

    val shopNameInvalid = trimmedShopName.isEmpty()
    val thresholdInvalid = parsedThreshold == null || parsedThreshold < 0
    val phoneInvalid = trimmedPhone.isNotEmpty() && digitsCount !in 10..13

    if (shopNameInvalid || thresholdInvalid || phoneInvalid) {
      _uiState.update {
        it.copy(
          shopNameError = shopNameInvalid,
          thresholdError = thresholdInvalid,
          phoneError = phoneInvalid,
        )
      }
      return
    }

    viewModelScope.launch {
      _uiState.update { it.copy(isSaving = true) }
      repository.saveSettings(
        ShopSettings(
          shopName = trimmedShopName,
          ownerName = state.ownerName,
          phoneNumber = trimmedPhone,
          gstin = state.gstin,
          streetAddress = state.streetAddress,
          cityState = state.cityState,
          lowStockThreshold = parsedThreshold ?: 5,
          deviceLabel = state.deviceLabel,
          deviceId = state.deviceId,
          themeMode = state.themeMode,
        )
      )
      _uiState.update { it.copy(isSaving = false, isDirty = false) }
      _events.emit(SettingsEvent.Saved)
    }
  }

  class Factory(private val repository: ShopRepository) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      if (modelClass.isAssignableFrom(SettingsViewModel::class.java)) {
        return SettingsViewModel(repository) as T
      }
      throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
  }
}
