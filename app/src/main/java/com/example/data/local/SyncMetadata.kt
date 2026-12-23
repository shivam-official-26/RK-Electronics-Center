package com.example.data.local

import androidx.room.ColumnInfo
import java.util.UUID

/**
 * Sync state constants embedded on every mutable business record
 * for two-administrator offline-first synchronization.
 */
object SyncState {
  const val LOCAL_ONLY = "LOCAL_ONLY"
  const val PENDING_UPLOAD = "PENDING_UPLOAD"
  const val SYNCED = "SYNCED"
  const val FAILED = "FAILED"
  const val CONFLICT_REVIEW = "CONFLICT_REVIEW"
}

data class SyncMetadata(
  @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
  @ColumnInfo(name = "updated_at") val updatedAt: Long = System.currentTimeMillis(),
  @ColumnInfo(name = "is_deleted") val isDeleted: Boolean = false,
  @ColumnInfo(name = "sync_state") val syncState: String = SyncState.LOCAL_ONLY,
  @ColumnInfo(name = "last_modified_device_id") val lastModifiedDeviceId: String = "",
)

fun newRecordId(): String = UUID.randomUUID().toString()
