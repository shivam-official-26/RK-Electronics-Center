package com.example.data.sync

import com.example.data.local.entity.SyncConflictEntity
import com.example.data.local.entity.SyncFailureEntity

enum class OverallSyncStatus(val label: String) {
  SYNCED("Synced"),
  PENDING("Pending"),
  OFFLINE("Offline"),
  FAILED("Failed"),
  CONFLICT_REVIEW("Conflict Review"),
}

data class SyncStatusSnapshot(
  val overallStatus: OverallSyncStatus = OverallSyncStatus.OFFLINE,
  val isOnline: Boolean = false,
  val isSyncing: Boolean = false,
  val pendingCount: Int = 0,
  val failedCount: Int = 0,
  val openConflictCount: Int = 0,
  val lastSyncedAt: Long? = null,
  val lastError: String = "",
  val coAdminEmail: String = "",
  val coAdminName: String = "",
  val ownerName: String = "",
  val failures: List<SyncFailureEntity> = emptyList(),
  val conflicts: List<SyncConflictEntity> = emptyList(),
)

data class SyncRunSummary(
  val pushedEvents: Int = 0,
  val pushedEntities: Int = 0,
  val pulledEvents: Int = 0,
  val pulledEntities: Int = 0,
  val newConflicts: Int = 0,
  val failedItems: Int = 0,
)

sealed interface SyncActionResult {
  data class Success(val message: String) : SyncActionResult

  data class Error(val message: String) : SyncActionResult
}
