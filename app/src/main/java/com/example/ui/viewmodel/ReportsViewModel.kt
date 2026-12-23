package com.example.ui.viewmodel

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.export.LocalBackupManager
import com.example.data.export.ReportExporter
import com.example.data.model.BackupActionResult
import com.example.data.model.BackupPreview
import com.example.data.model.CsvExportSection
import com.example.data.model.FullReportSnapshot
import com.example.data.model.ReportPeriod
import com.example.data.repository.ReportsRepository
import com.example.data.repository.ShopRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class ReportsViewModel(
  private val reportsRepository: ReportsRepository,
  shopRepository: ShopRepository,
  private val backupManager: LocalBackupManager,
) : ViewModel() {

  private val _selectedPeriod = MutableStateFlow(ReportPeriod.MONTHLY)
  val selectedPeriod: StateFlow<ReportPeriod> = _selectedPeriod.asStateFlow()

  val shopName: StateFlow<String> =
    shopRepository.settings
      .map { it.shopName.ifBlank { "RK Electronics Center" } }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "RK Electronics Center")

  val reportSnapshot: StateFlow<FullReportSnapshot?> =
    _selectedPeriod
      .flatMapLatest { period -> reportsRepository.observeReport(period) }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

  private val _isWorking = MutableStateFlow(false)
  val isWorking: StateFlow<Boolean> = _isWorking.asStateFlow()

  private val _backupPreview = MutableStateFlow<BackupPreview?>(null)
  val backupPreview: StateFlow<BackupPreview?> = _backupPreview.asStateFlow()

  private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
  val messages: SharedFlow<String> = _messages.asSharedFlow()

  fun selectPeriod(period: ReportPeriod) {
    _selectedPeriod.value = period
  }

  fun exportPdfToUri(resolver: ContentResolver, uri: Uri) {
    val snapshot = reportSnapshot.value ?: run {
      _messages.tryEmit("Report data is still loading")
      return
    }
    viewModelScope.launch {
      _isWorking.value = true
      try {
        withContext(Dispatchers.IO) {
          val stream = resolver.openOutputStream(uri) ?: error("Unable to open selected file")
          stream.use { ReportExporter.writePdfReport(snapshot, shopName.value, it) }
        }
        _messages.emit("PDF report saved successfully")
      } catch (e: Exception) {
        _messages.emit(e.localizedMessage ?: "Failed to export PDF report")
      } finally {
        _isWorking.value = false
      }
    }
  }

  fun exportCsvToUri(resolver: ContentResolver, uri: Uri, section: CsvExportSection) {
    val snapshot = reportSnapshot.value ?: run {
      _messages.tryEmit("Report data is still loading")
      return
    }
    viewModelScope.launch {
      _isWorking.value = true
      try {
        withContext(Dispatchers.IO) {
          val csv = ReportExporter.generateCsv(snapshot, section, shopName.value)
          val stream = resolver.openOutputStream(uri) ?: error("Unable to open selected file")
          stream.use { it.write(csv.toByteArray(Charsets.UTF_8)) }
        }
        _messages.emit("${section.label} CSV saved")
      } catch (e: Exception) {
        _messages.emit(e.localizedMessage ?: "Failed to export CSV")
      } finally {
        _isWorking.value = false
      }
    }
  }

  fun exportBackupToUri(resolver: ContentResolver, uri: Uri) {
    viewModelScope.launch {
      _isWorking.value = true
      try {
        withContext(Dispatchers.IO) {
          val json = backupManager.createBackupJson()
          val stream = resolver.openOutputStream(uri) ?: error("Unable to open selected file")
          stream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
        }
        _messages.emit("Full backup file saved successfully")
      } catch (e: Exception) {
        _messages.emit(e.localizedMessage ?: "Failed to save backup")
      } finally {
        _isWorking.value = false
      }
    }
  }

  fun loadBackupPreviewFromUri(resolver: ContentResolver, uri: Uri) {
    viewModelScope.launch {
      _isWorking.value = true
      try {
        val preview =
          withContext(Dispatchers.IO) {
            val stream = resolver.openInputStream(uri) ?: error("Unable to read selected file")
            val text = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            backupManager.inspectBackupJson(text).getOrThrow()
          }
        _backupPreview.value = preview
      } catch (e: Exception) {
        _messages.emit(e.localizedMessage ?: "Invalid backup file")
      } finally {
        _isWorking.value = false
      }
    }
  }

  fun dismissBackupPreview() {
    _backupPreview.value = null
  }

  fun confirmRestoreBackup() {
    val preview = _backupPreview.value ?: return
    viewModelScope.launch {
      _isWorking.value = true
      try {
        when (val result = backupManager.restoreBackup(preview)) {
          is BackupActionResult.Success -> {
            _backupPreview.value = null
            _messages.emit(result.message)
          }
          is BackupActionResult.Error -> _messages.emit(result.message)
        }
      } finally {
        _isWorking.value = false
      }
    }
  }

  class Factory(
    private val reportsRepository: ReportsRepository,
    private val shopRepository: ShopRepository,
    private val backupManager: LocalBackupManager,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      ReportsViewModel(reportsRepository, shopRepository, backupManager) as T
  }
}
