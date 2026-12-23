package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.sync.FirestoreSyncEngine
import com.example.data.sync.SyncActionResult
import com.example.data.sync.SyncStatusSnapshot
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SyncCenterViewModel(
  private val syncEngine: FirestoreSyncEngine,
) : ViewModel() {

  val snapshot: StateFlow<SyncStatusSnapshot> =
    syncEngine.syncStatus.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = SyncStatusSnapshot(),
    )

  private val _isBusy = MutableStateFlow(false)
  val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

  private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
  val messages: SharedFlow<String> = _messages.asSharedFlow()

  fun syncNow() {
    if (_isBusy.value) return
    viewModelScope.launch {
      _isBusy.value = true
      try {
        when (val result = syncEngine.syncNow()) {
          is SyncActionResult.Success -> _messages.emit(result.message)
          is SyncActionResult.Error -> _messages.emit(result.message)
        }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun resolveConflict(
    conflictId: String,
    keepLocal: Boolean,
    resolutionNote: String,
  ) {
    if (_isBusy.value) return
    viewModelScope.launch {
      _isBusy.value = true
      try {
        when (val result = syncEngine.resolveConflict(conflictId, keepLocal, resolutionNote)) {
          is SyncActionResult.Success -> _messages.emit(result.message)
          is SyncActionResult.Error -> _messages.emit(result.message)
        }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun updateCoAdmin(
    coAdminEmail: String,
    coAdminName: String,
    ownerName: String,
  ) {
    if (_isBusy.value) return
    viewModelScope.launch {
      _isBusy.value = true
      try {
        when (val result = syncEngine.updateCoAdminEmail(coAdminEmail, coAdminName, ownerName)) {
          is SyncActionResult.Success -> _messages.emit(result.message)
          is SyncActionResult.Error -> _messages.emit(result.message)
        }
      } finally {
        _isBusy.value = false
      }
    }
  }

  class Factory(
    private val syncEngine: FirestoreSyncEngine,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      SyncCenterViewModel(syncEngine) as T
  }
}
