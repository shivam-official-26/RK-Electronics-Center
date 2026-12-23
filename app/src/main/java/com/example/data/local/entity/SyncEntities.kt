package com.example.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sync_meta")
data class SyncMetaEntity(
  @PrimaryKey val id: Int = SINGLETON_ID,
  @ColumnInfo(name = "last_synced_at") val lastSyncedAt: Long? = null,
  @ColumnInfo(name = "last_attempt_at") val lastAttemptAt: Long? = null,
  @ColumnInfo(name = "last_error") val lastError: String = "",
  @ColumnInfo(name = "co_admin_email") val coAdminEmail: String = "",
  @ColumnInfo(name = "co_admin_name") val coAdminName: String = "",
  @ColumnInfo(name = "owner_name") val ownerName: String = "",
  @ColumnInfo(name = "drive_root_folder_id") val driveRootFolderId: String = "",
  @ColumnInfo(name = "drive_purchase_folder_id") val drivePurchaseFolderId: String = "",
  @ColumnInfo(name = "drive_customer_folder_id") val driveCustomerFolderId: String = "",
  @ColumnInfo(name = "drive_scanned_folder_id") val driveScannedFolderId: String = "",
  @ColumnInfo(name = "drive_shared_with_email") val driveSharedWithEmail: String = "",
  @ColumnInfo(name = "drive_connected_email") val driveConnectedEmail: String = "",
  @ColumnInfo(name = "drive_last_error") val driveLastError: String = "",
  @ColumnInfo(name = "drive_authorized") val driveAuthorized: Boolean = false,
) {
  companion object {
    const val SINGLETON_ID = 1
  }
}

/**
 * Tracks the last known server revision for each mutable master record
 * so concurrent offline edits on the two admin phones trigger conflict review
 * instead of silently overwriting either admin's changes.
 */
@Entity(tableName = "sync_entity_versions")
data class SyncEntityVersionEntity(
  @PrimaryKey @ColumnInfo(name = "entity_key") val entityKey: String,
  @ColumnInfo(name = "record_type") val recordType: String,
  @ColumnInfo(name = "record_id") val recordId: String,
  @ColumnInfo(name = "synced_version") val syncedVersion: Long = 0L,
  @ColumnInfo(name = "last_remote_device_id") val lastRemoteDeviceId: String = "",
  @ColumnInfo(name = "last_synced_at") val lastSyncedAt: Long = System.currentTimeMillis(),
)

/**
 * Tracks retry count and error detail for pending/failed records without
 * ever discarding an offline transaction.
 */
@Entity(tableName = "sync_failures")
data class SyncFailureEntity(
  @PrimaryKey @ColumnInfo(name = "record_key") val recordKey: String,
  @ColumnInfo(name = "record_type") val recordType: String,
  @ColumnInfo(name = "record_id") val recordId: String,
  @ColumnInfo(name = "record_label") val recordLabel: String,
  @ColumnInfo(name = "is_immutable_event") val isImmutableEvent: Boolean,
  @ColumnInfo(name = "retry_count") val retryCount: Int = 0,
  @ColumnInfo(name = "last_error") val lastError: String = "",
  @ColumnInfo(name = "last_attempt_at") val lastAttemptAt: Long = System.currentTimeMillis(),
)

/**
 * Preserved conflict records flagged when both administrators modified the same
 * master record offline before syncing. Both snapshots stay intact for manual review.
 */
@Entity(tableName = "sync_conflicts")
data class SyncConflictEntity(
  @PrimaryKey val id: String,
  @ColumnInfo(name = "record_type") val recordType: String,
  @ColumnInfo(name = "record_id") val recordId: String,
  @ColumnInfo(name = "record_label") val recordLabel: String,
  @ColumnInfo(name = "status") val status: String = "OPEN",
  @ColumnInfo(name = "local_device_id") val localDeviceId: String,
  @ColumnInfo(name = "remote_device_id") val remoteDeviceId: String,
  @ColumnInfo(name = "local_updated_at") val localUpdatedAt: Long,
  @ColumnInfo(name = "remote_updated_at") val remoteUpdatedAt: Long,
  @ColumnInfo(name = "local_summary") val localSummary: String,
  @ColumnInfo(name = "remote_summary") val remoteSummary: String,
  @ColumnInfo(name = "local_payload_json") val localPayloadJson: String,
  @ColumnInfo(name = "remote_payload_json") val remotePayloadJson: String,
  @ColumnInfo(name = "remote_version") val remoteVersion: Long,
  @ColumnInfo(name = "resolution_note") val resolutionNote: String = "",
  @ColumnInfo(name = "resolved_by_email") val resolvedByEmail: String = "",
  @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
  @ColumnInfo(name = "resolved_at") val resolvedAt: Long? = null,
)
