package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.local.entity.SyncConflictEntity
import com.example.data.local.entity.SyncEntityVersionEntity
import com.example.data.local.entity.SyncFailureEntity
import com.example.data.local.entity.SyncMetaEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncDao {
  @Query("SELECT * FROM sync_meta WHERE id = 1")
  fun observeMeta(): Flow<SyncMetaEntity?>

  @Query("SELECT * FROM sync_meta WHERE id = 1")
  suspend fun getMetaOnce(): SyncMetaEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertMeta(meta: SyncMetaEntity)

  @Query("SELECT * FROM sync_entity_versions WHERE entity_key = :entityKey")
  suspend fun getEntityVersion(entityKey: String): SyncEntityVersionEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertEntityVersion(version: SyncEntityVersionEntity)

  @Query("SELECT * FROM sync_failures ORDER BY last_attempt_at DESC")
  fun observeFailures(): Flow<List<SyncFailureEntity>>

  @Query("SELECT * FROM sync_failures ORDER BY last_attempt_at DESC")
  suspend fun getFailuresOnce(): List<SyncFailureEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertFailure(failure: SyncFailureEntity)

  @Query("DELETE FROM sync_failures WHERE record_key = :recordKey")
  suspend fun clearFailure(recordKey: String)

  @Query("DELETE FROM sync_failures")
  suspend fun clearAllFailures()

  @Query("SELECT * FROM sync_conflicts ORDER BY CASE WHEN status = 'OPEN' THEN 0 ELSE 1 END, created_at DESC")
  fun observeConflicts(): Flow<List<SyncConflictEntity>>

  @Query("SELECT * FROM sync_conflicts WHERE id = :conflictId")
  suspend fun getConflictOnce(conflictId: String): SyncConflictEntity?

  @Query("SELECT * FROM sync_conflicts WHERE record_type = :recordType AND record_id = :recordId AND status = 'OPEN' LIMIT 1")
  suspend fun findOpenConflict(recordType: String, recordId: String): SyncConflictEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertConflict(conflict: SyncConflictEntity)
}
