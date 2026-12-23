package com.example.data.sync

import com.example.data.local.SyncState
import com.example.data.local.dao.ShopSettingsDao
import com.example.data.local.dao.SyncDao
import com.example.data.local.dao.SyncOutboxDao
import com.example.data.local.entity.SyncConflictEntity
import com.example.data.local.entity.SyncEntityVersionEntity
import com.example.data.local.entity.SyncFailureEntity
import com.example.data.local.entity.SyncMetaEntity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Pure conflict-detection helper (easy to unit test without Firebase).
 * Flags a conflict when local record has unsynced offline edits, remote has advanced
 * past the last known synced version from a different phone, and payloads differ.
 */
object SyncConflictDetector {
  fun isConflict(
    localSyncState: String,
    localKnownVersion: Long,
    localPayload: Map<String, Any>,
    remoteVersion: Long,
    remoteDeviceId: String,
    localDeviceId: String,
    remotePayload: Map<String, Any>,
  ): Boolean {
    val localHasPendingEdit =
      localSyncState == SyncState.PENDING_UPLOAD ||
        localSyncState == SyncState.FAILED ||
        localSyncState == SyncState.LOCAL_ONLY
    if (!localHasPendingEdit) return false
    if (remoteVersion <= localKnownVersion) return false
    if (remoteDeviceId == localDeviceId) return false
    // Compare business fields ignoring updatedAtMs metadata
    val localClean = localPayload.filterKeys { it != "updatedAtMs" && it != "createdAtMs" }
    val remoteClean = remotePayload.filterKeys { it != "updatedAtMs" && it != "createdAtMs" }
    return localClean != remoteClean
  }
}

/**
 * Offline-first two-administrator synchronization engine backed by Room (source of truth)
 * and Cloud Firestore (no-cost Spark plan tier) using the named applet database ID.
 */
class FirestoreSyncEngine(
  private val firestore: FirebaseFirestore,
  private val auth: FirebaseAuth,
  private val syncDao: SyncDao,
  private val outboxDao: SyncOutboxDao,
  private val settingsDao: ShopSettingsDao,
  private val connectivityMonitor: ConnectivityMonitor,
) {
  private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val syncMutex = Mutex()
  private val isSyncing = MutableStateFlow(false)
  private var adminConfigListener: ListenerRegistration? = null
  private var autoSyncStarted = false

  val syncStatus: Flow<SyncStatusSnapshot> =
    combine(
      connectivityMonitor.isOnline,
      isSyncing,
      outboxDao.observePendingCount(),
      syncDao.observeFailures(),
      syncDao.observeConflicts(),
      syncDao.observeMeta(),
    ) { values ->
      val online = values[0] as Boolean
      val syncing = values[1] as Boolean
      val pending = values[2] as Int
      @Suppress("UNCHECKED_CAST")
      val failures = values[3] as List<SyncFailureEntity>
      @Suppress("UNCHECKED_CAST")
      val conflicts = values[4] as List<SyncConflictEntity>
      val meta = values[5] as? SyncMetaEntity

      val openConflicts = conflicts.count { it.status == "OPEN" }
      val overall =
        when {
          openConflicts > 0 -> OverallSyncStatus.CONFLICT_REVIEW
          !online -> OverallSyncStatus.OFFLINE
          failures.isNotEmpty() -> OverallSyncStatus.FAILED
          pending > 0 -> OverallSyncStatus.PENDING
          else -> OverallSyncStatus.SYNCED
        }

      SyncStatusSnapshot(
        overallStatus = overall,
        isOnline = online,
        isSyncing = syncing,
        pendingCount = pending,
        failedCount = failures.size,
        openConflictCount = openConflicts,
        lastSyncedAt = meta?.lastSyncedAt,
        lastError = meta?.lastError.orEmpty(),
        coAdminEmail = meta?.coAdminEmail.orEmpty(),
        coAdminName = meta?.coAdminName.orEmpty(),
        ownerName = meta?.ownerName.orEmpty(),
        failures = failures,
        conflicts = conflicts,
      )
    }

  fun startAutoSync() {
    if (autoSyncStarted) return
    autoSyncStarted = true
    engineScope.launch {
      connectivityMonitor.isOnline.collect { online ->
        if (online && auth.currentUser != null) {
          attachAdminConfigListener()
          syncNow()
        }
      }
    }
  }

  fun triggerSyncAsync() {
    engineScope.launch {
      if (connectivityMonitor.isCurrentlyOnline() && auth.currentUser != null) {
        syncNow()
      }
    }
  }

  fun attachAdminConfigListener() {
    val user = auth.currentUser ?: return
    if (!user.isEmailVerified) return
    if (adminConfigListener != null) return
    val ref = firestore.collection("shop_config").document("admins")
    adminConfigListener =
      ref.addSnapshotListener { snap, error ->
        if (error != null) {
          handleFirestoreError(error, OperationType.GET, ref.path)
          return@addSnapshotListener
        }
        if (snap != null && snap.exists()) {
          val coEmail = snap.getString("coAdminEmail").orEmpty().trim().lowercase()
          val coName = snap.getString("coAdminName").orEmpty()
          val ownerName = snap.getString("ownerName").orEmpty()
          engineScope.launch {
            val prev = syncDao.getMetaOnce() ?: SyncMetaEntity()
            syncDao.upsertMeta(
              prev.copy(
                coAdminEmail = coEmail,
                coAdminName = coName,
                ownerName = ownerName,
              )
            )
          }
        }
      }
  }

  fun stopListeners() {
    adminConfigListener?.remove()
    adminConfigListener = null
  }

  suspend fun fetchAdminAllowlistOnce(): String {
    val cached = syncDao.getMetaOnce()?.coAdminEmail.orEmpty()
    val user = auth.currentUser ?: return cached
    if (!user.isEmailVerified || !connectivityMonitor.isCurrentlyOnline()) return cached
    val ref = firestore.collection("shop_config").document("admins")
    return try {
      val snap = ref.get().await()
      if (snap.exists()) {
        val coEmail = snap.getString("coAdminEmail").orEmpty().trim().lowercase()
        val prev = syncDao.getMetaOnce() ?: SyncMetaEntity()
        syncDao.upsertMeta(
          prev.copy(
            coAdminEmail = coEmail,
            coAdminName = snap.getString("coAdminName").orEmpty(),
            ownerName = snap.getString("ownerName").orEmpty(),
          )
        )
        coEmail
      } else {
        if (user.email?.trim()?.lowercase() == PRIMARY_OWNER_EMAIL) {
          bootstrapOwnerAllowlist(user)
        }
        cached
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.GET, ref.path)
      cached
    }
  }

  private suspend fun bootstrapOwnerAllowlist(user: FirebaseUser) {
    val ref = firestore.collection("shop_config").document("admins")
    val payload =
      mapOf(
        "ownerEmail" to PRIMARY_OWNER_EMAIL,
        "coAdminEmail" to "",
        "ownerName" to (user.displayName?.take(80) ?: "Shop Owner"),
        "coAdminName" to "Father",
        "updatedByUid" to user.uid,
        "updatedAt" to FieldValue.serverTimestamp(),
      )
    ref.set(payload, SetOptions.merge()).await()
  }

  suspend fun updateCoAdminEmail(
    newEmailRaw: String,
    coAdminName: String,
    ownerName: String,
  ): SyncActionResult =
    withContext(Dispatchers.IO) {
      val user = auth.currentUser ?: return@withContext SyncActionResult.Error("Sign in first")
      if (user.email?.trim()?.lowercase() != PRIMARY_OWNER_EMAIL || !user.isEmailVerified) {
        return@withContext SyncActionResult.Error("Only the Shop Owner can update the second administrator")
      }
      val normalized = newEmailRaw.trim().lowercase()
      if (normalized.isNotEmpty() && !normalized.matches(Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"))) {
        return@withContext SyncActionResult.Error("Enter a valid Google email address")
      }
      if (normalized == PRIMARY_OWNER_EMAIL) {
        return@withContext SyncActionResult.Error("Enter the second admin's email (different from owner)")
      }
      val ref = firestore.collection("shop_config").document("admins")
      try {
        val payload =
          mapOf(
            "ownerEmail" to PRIMARY_OWNER_EMAIL,
            "coAdminEmail" to normalized,
            "ownerName" to ownerName.trim().take(100),
            "coAdminName" to coAdminName.trim().take(100),
            "updatedByUid" to user.uid,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ref.set(payload).await()
        val prev = syncDao.getMetaOnce() ?: SyncMetaEntity()
        syncDao.upsertMeta(
          prev.copy(
            coAdminEmail = normalized,
            coAdminName = coAdminName.trim().take(100),
            ownerName = ownerName.trim().take(100),
          )
        )
        SyncActionResult.Success(
          if (normalized.isEmpty()) "Second administrator access removed"
          else "Authorized $normalized as Co-Admin"
        )
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, ref.path)
        SyncActionResult.Error(e.localizedMessage ?: "Failed to update administrator list")
      }
    }

  suspend fun syncNow(): SyncActionResult =
    withContext(Dispatchers.IO) {
      val user = auth.currentUser ?: return@withContext SyncActionResult.Error("Not signed in")
      if (!user.isEmailVerified) {
        return@withContext SyncActionResult.Error("Verified Google account required")
      }
      if (!connectivityMonitor.isCurrentlyOnline()) {
        return@withContext SyncActionResult.Error("Offline — pending records safely saved on this phone")
      }

      val acquired = syncMutex.tryLock()
      if (!acquired) return@withContext SyncActionResult.Success("Sync already running")
      isSyncing.value = true
      val now = System.currentTimeMillis()
      try {
        val cachedCoAdmin = fetchAdminAllowlistOnce()
        val role = resolveAdminRole(user.email, cachedCoAdmin)
        if (role == AdminRole.UNAUTHORIZED) {
          return@withContext SyncActionResult.Error("Account not authorized for RK Electronics Center sync")
        }

        val myDeviceId = settingsDao.getSettingsOnce()?.deviceId?.ifBlank { "android_device" } ?: "android_device"
        val userEmail = user.email?.trim()?.lowercase().orEmpty()

        var pulledEntities = 0
        var pulledEvents = 0
        var pushedEntities = 0
        var pushedEvents = 0
        var newConflicts = 0
        var failedItems = 0

        // 1. Pull remote mutable entities (detect concurrent offline edits cleanly)
        pulledEntities += pullRemoteEntities(myDeviceId, user) { newConflicts++ }

        // 2. Pull remote immutable financial & stock events (idempotent INSERT IGNORE)
        pulledEvents += pullRemoteEvents()

        // 3. Push pending immutable events (append-only; never overwritten or discarded)
        val (evOk, evFail) = pushPendingEvents(myDeviceId, user, userEmail)
        pushedEvents += evOk
        failedItems += evFail

        // 4. Push pending mutable master records (version-checked; conflicts preserved)
        val (enOk, enFail, enConf) = pushPendingEntities(myDeviceId, user, userEmail)
        pushedEntities += enOk
        failedItems += enFail
        newConflicts += enConf

        // 5. Pull open conflicts from the other phone
        pullRemoteConflicts()

        val prev = syncDao.getMetaOnce() ?: SyncMetaEntity()
        syncDao.upsertMeta(
          prev.copy(
            lastSyncedAt = if (failedItems == 0) now else prev.lastSyncedAt,
            lastAttemptAt = now,
            lastError = if (failedItems > 0) "$failedItems item(s) waiting retry" else "",
          )
        )

        val msg =
          buildString {
            append("Sync complete")
            if (pushedEvents + pushedEntities > 0) {
              append(" · uploaded ${pushedEvents + pushedEntities}")
            }
            if (pulledEvents + pulledEntities > 0) {
              append(" · received ${pulledEvents + pulledEntities}")
            }
            if (newConflicts > 0) append(" · $newConflicts conflict(s) flagged for review")
            if (failedItems > 0) append(" · $failedItems failed (kept in queue)")
          }
        SyncActionResult.Success(msg)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "syncNow")
        val prev = syncDao.getMetaOnce() ?: SyncMetaEntity()
        syncDao.upsertMeta(
          prev.copy(lastAttemptAt = now, lastError = e.localizedMessage ?: "Sync error")
        )
        SyncActionResult.Error(e.localizedMessage ?: "Sync failed — offline queue preserved")
      } finally {
        isSyncing.value = false
        syncMutex.unlock()
      }
    }

  private suspend fun pullRemoteEntities(
    myDeviceId: String,
    user: FirebaseUser,
    onConflict: () -> Unit,
  ): Int {
    val col = firestore.collection("sync_entities")
    val snap =
      try {
        col.get().await()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.LIST, col.path)
        throw e
      }

    var applied = 0
    for (doc in snap.documents) {
      val recordType = doc.getString("recordType") ?: continue
      val recordId = doc.getString("recordId") ?: continue
      val remoteVersion = doc.getLong("version") ?: 1L
      val remoteDeviceId = doc.getString("deviceId").orEmpty()
      val remoteUpdatedAt = doc.getLong("clientUpdatedAtMs") ?: System.currentTimeMillis()
      @Suppress("UNCHECKED_CAST")
      val remotePayload = (doc.get("payload") as? Map<String, Any?>)?.filterValues { it != null }
        as? Map<String, Any> ?: continue
      val entityKey = entityKeyFor(recordType, recordId)
      val known = syncDao.getEntityVersion(entityKey)
      val knownVersion = known?.syncedVersion ?: 0L

      val localStateAndPayload = readLocalEntityState(recordType, recordId)
      if (localStateAndPayload == null) {
        applyRemoteEntity(recordType, recordId, remotePayload, remoteDeviceId, SyncState.SYNCED)
        syncDao.upsertEntityVersion(
          SyncEntityVersionEntity(entityKey, recordType, recordId, remoteVersion, remoteDeviceId)
        )
        applied++
      } else {
        val (localState, localUpdatedAt, localPayload) = localStateAndPayload
        if (
          SyncConflictDetector.isConflict(
            localSyncState = localState,
            localKnownVersion = knownVersion,
            localPayload = localPayload,
            remoteVersion = remoteVersion,
            remoteDeviceId = remoteDeviceId,
            localDeviceId = myDeviceId,
            remotePayload = remotePayload,
          )
        ) {
          recordConflict(
            recordType = recordType,
            recordId = recordId,
            localDeviceId = myDeviceId,
            remoteDeviceId = remoteDeviceId,
            localUpdatedAt = localUpdatedAt,
            remoteUpdatedAt = remoteUpdatedAt,
            localPayload = localPayload,
            remotePayload = remotePayload,
            remoteVersion = remoteVersion,
            user = user,
          )
          setLocalEntitySyncState(recordType, recordId, SyncState.CONFLICT_REVIEW)
          onConflict()
        } else if (remoteVersion > knownVersion && localState == SyncState.SYNCED) {
          applyRemoteEntity(recordType, recordId, remotePayload, remoteDeviceId, SyncState.SYNCED)
          syncDao.upsertEntityVersion(
            SyncEntityVersionEntity(entityKey, recordType, recordId, remoteVersion, remoteDeviceId)
          )
          applied++
        }
      }
    }
    return applied
  }

  private suspend fun pullRemoteEvents(): Int {
    val col = firestore.collection("sync_events")
    val snap =
      try {
        col.get().await()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.LIST, col.path)
        throw e
      }

    var count = 0
    for (doc in snap.documents) {
      val eventType = doc.getString("eventType") ?: continue
      val eventId = doc.getString("eventId") ?: doc.id
      val deviceId = doc.getString("deviceId").orEmpty()
      @Suppress("UNCHECKED_CAST")
      val payload = (doc.get("payload") as? Map<String, Any?>) ?: continue
      applyRemoteEventIdempotent(eventType, eventId, payload, deviceId)
      count++
    }
    return count
  }

  private suspend fun pushPendingEvents(
    myDeviceId: String,
    user: FirebaseUser,
    userEmail: String,
  ): Pair<Int, Int> {
    var ok = 0
    var failed = 0

    suspend fun pushOne(
      eventType: String,
      eventId: String,
      label: String,
      recordedAtMs: Long,
      payload: Map<String, Any>,
      markState: suspend (String) -> Unit,
    ) {
      val ref = firestore.collection("sync_events").document(eventId)
      val failureKey = "EVT_$eventId"
      try {
        // Idempotent: if already created remotely (e.g. ack lost on drop), mark synced cleanly
        if (ref.get().await().exists()) {
          markState(SyncState.SYNCED)
          syncDao.clearFailure(failureKey)
          return
        }
        val docData =
          mapOf(
            "eventType" to eventType,
            "eventId" to eventId,
            "deviceId" to myDeviceId,
            "adminUid" to user.uid,
            "adminEmail" to userEmail,
            "recordedAtMs" to recordedAtMs,
            "payload" to payload,
            "createdAt" to FieldValue.serverTimestamp(),
          )
        ref.set(docData).await()
        markState(SyncState.SYNCED)
        syncDao.clearFailure(failureKey)
        ok++
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, ref.path)
        markState(SyncState.FAILED)
        recordFailure(failureKey, eventType, eventId, label, isImmutable = true, e.localizedMessage)
        failed++
      }
    }

    with(SyncMappers) {
      outboxDao.getPendingStockMovements().forEach {
        pushOne("STOCK_MOVEMENT", it.id, "Stock ${it.movementType} (${it.quantityDelta})", it.recordedAt, it.toMap()) { s ->
          outboxDao.setStockMovementSyncState(it.id, s)
        }
      }
      outboxDao.getPendingPriceHistory().forEach {
        pushOne("PURCHASE_PRICE_HISTORY", it.id, "Price history", it.recordedAt, it.toMap()) { s ->
          outboxDao.setPriceHistorySyncState(it.id, s)
        }
      }
      outboxDao.getPendingQuickSales().forEach {
        pushOne("QUICK_SALE", it.id, "Quick Sale ${it.transactionCode}", it.recordedAt, it.toMap()) { s ->
          outboxDao.setQuickSaleSyncState(it.id, s)
        }
      }
      outboxDao.getPendingQuickSaleItems().forEach {
        pushOne("QUICK_SALE_ITEM", it.id, "Quick Sale item ${it.productNameSnapshot}", it.sync.createdAt, it.toMap()) { s ->
          outboxDao.setQuickSaleItemSyncState(it.id, s)
        }
      }
      outboxDao.getPendingQuickSaleAuditLogs().forEach {
        pushOne("QUICK_SALE_AUDIT_LOG", it.id, "Quick Sale audit ${it.action}", it.recordedAt, it.toMap()) { s ->
          outboxDao.setQuickSaleAuditLogSyncState(it.id, s)
        }
      }
      outboxDao.getPendingPurchaseItems().forEach {
        pushOne("PURCHASE_ITEM", it.id, "Purchase item ${it.productNameSnapshot}", it.sync.createdAt, it.toMap()) { s ->
          outboxDao.setPurchaseItemSyncState(it.id, s)
        }
      }
      outboxDao.getPendingSupplierPayments().forEach {
        pushOne("SUPPLIER_PAYMENT", it.id, "Supplier ${it.entryType}", it.paidAt, it.toMap()) { s ->
          outboxDao.setSupplierPaymentSyncState(it.id, s)
        }
      }
      outboxDao.getPendingSales().forEach {
        pushOne("SALE", it.id, "Sale ${it.invoiceNumber}", it.soldAt, it.toMap()) { s ->
          outboxDao.setSaleSyncState(it.id, s)
        }
      }
      outboxDao.getPendingUdhaarEntries().forEach {
        pushOne("UDHAAR_ENTRY", it.id, "Udhaar ${it.entryType} (${it.entryKind})", it.recordedAt, it.toMap()) { s ->
          outboxDao.setUdhaarEntrySyncState(it.id, s)
        }
      }
      outboxDao.getPendingUdhaarSaleItems().forEach {
        pushOne("UDHAAR_SALE_ITEM", it.id, "Udhaar item ${it.productNameSnapshot}", it.sync.createdAt, it.toMap()) { s ->
          outboxDao.setUdhaarSaleItemSyncState(it.id, s)
        }
      }
    }

    return ok to failed
  }

  private suspend fun pushPendingEntities(
    myDeviceId: String,
    user: FirebaseUser,
    userEmail: String,
  ): Triple<Int, Int, Int> {
    var ok = 0
    var failed = 0
    var conflicts = 0

    suspend fun pushOne(
      recordType: String,
      recordId: String,
      label: String,
      isDeleted: Boolean,
      updatedAtMs: Long,
      payload: Map<String, Any>,
      markState: suspend (String) -> Unit,
    ) {
      val key = entityKeyFor(recordType, recordId)
      val ref = firestore.collection("sync_entities").document(key)
      try {
        val known = syncDao.getEntityVersion(key)?.syncedVersion ?: 0L
        val snap = ref.get().await()
        if (!snap.exists()) {
          val createDoc =
            mapOf(
              "recordType" to recordType,
              "recordId" to recordId,
              "version" to 1L,
              "baseVersion" to 0L,
              "isDeleted" to isDeleted,
              "deviceId" to myDeviceId,
              "adminUid" to user.uid,
              "adminEmail" to userEmail,
              "clientUpdatedAtMs" to updatedAtMs,
              "payload" to payload,
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          ref.set(createDoc).await()
          syncDao.upsertEntityVersion(SyncEntityVersionEntity(key, recordType, recordId, 1L, myDeviceId))
          markState(SyncState.SYNCED)
          syncDao.clearFailure(key)
          ok++
        } else {
          val remoteVersion = snap.getLong("version") ?: 1L
          val remoteDeviceId = snap.getString("deviceId").orEmpty()
          val remoteUpdatedAt = snap.getLong("clientUpdatedAtMs") ?: updatedAtMs
          @Suppress("UNCHECKED_CAST")
          val remotePayload = (snap.get("payload") as? Map<String, Any?>)?.filterValues { it != null }
            as? Map<String, Any> ?: emptyMap()

          if (
            SyncConflictDetector.isConflict(
              localSyncState = SyncState.PENDING_UPLOAD,
              localKnownVersion = known,
              localPayload = payload,
              remoteVersion = remoteVersion,
              remoteDeviceId = remoteDeviceId,
              localDeviceId = myDeviceId,
              remotePayload = remotePayload,
            )
          ) {
            recordConflict(
              recordType, recordId, myDeviceId, remoteDeviceId,
              updatedAtMs, remoteUpdatedAt, payload, remotePayload, remoteVersion, user,
            )
            markState(SyncState.CONFLICT_REVIEW)
            syncDao.clearFailure(key)
            conflicts++
          } else {
            val nextVersion = remoteVersion + 1L
            val updateDoc =
              mapOf(
                "version" to nextVersion,
                "baseVersion" to remoteVersion,
                "isDeleted" to isDeleted,
                "deviceId" to myDeviceId,
                "adminUid" to user.uid,
                "adminEmail" to userEmail,
                "clientUpdatedAtMs" to updatedAtMs,
                "payload" to payload,
                "updatedAt" to FieldValue.serverTimestamp(),
              )
            ref.update(updateDoc).await()
            syncDao.upsertEntityVersion(
              SyncEntityVersionEntity(key, recordType, recordId, nextVersion, myDeviceId)
            )
            markState(SyncState.SYNCED)
            syncDao.clearFailure(key)
            ok++
          }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, ref.path)
        markState(SyncState.FAILED)
        recordFailure(key, recordType, recordId, label, isImmutable = false, e.localizedMessage)
        failed++
      }
    }

    with(SyncMappers) {
      outboxDao.getPendingCategories().forEach {
        pushOne("CATEGORY", it.id, "Category: ${it.name}", it.sync.isDeleted, it.sync.updatedAt, it.toMap()) { s ->
          outboxDao.setCategorySyncState(it.id, s)
        }
      }
      outboxDao.getPendingProducts().forEach {
        pushOne("PRODUCT", it.id, "Product: ${it.name}", it.sync.isDeleted, it.sync.updatedAt, it.toMap()) { s ->
          outboxDao.setProductSyncState(it.id, s)
        }
      }
      outboxDao.getPendingCustomers().forEach {
        pushOne("CUSTOMER", it.id, "Customer: ${it.name}", it.sync.isDeleted, it.sync.updatedAt, it.toMap()) { s ->
          outboxDao.setCustomerSyncState(it.id, s)
        }
      }
      outboxDao.getPendingSuppliers().forEach {
        pushOne("SUPPLIER", it.id, "Supplier: ${it.name}", it.sync.isDeleted, it.sync.updatedAt, it.toMap()) { s ->
          outboxDao.setSupplierSyncState(it.id, s)
        }
      }
      outboxDao.getPendingPurchases().forEach {
        pushOne("PURCHASE", it.id, "Purchase: ${it.supplierName}", it.sync.isDeleted, it.sync.updatedAt, it.toMap()) { s ->
          outboxDao.setPurchaseSyncState(it.id, s)
        }
      }
      outboxDao.getPendingBillAttachments().forEach {
        pushOne("BILL_ATTACHMENT", it.id, "Bill: ${it.displayName}", it.sync.isDeleted, it.sync.updatedAt, it.toMap()) { s ->
          outboxDao.setBillAttachmentSyncState(it.id, s)
        }
      }
      outboxDao.getPendingCustomerAttachments().forEach {
        pushOne("CUSTOMER_ATTACHMENT", it.id, "Attachment: ${it.displayName}", it.sync.isDeleted, it.sync.updatedAt, it.toMap()) { s ->
          outboxDao.setCustomerAttachmentSyncState(it.id, s)
        }
      }
    }

    return Triple(ok, failed, conflicts)
  }

  private suspend fun recordConflict(
    recordType: String,
    recordId: String,
    localDeviceId: String,
    remoteDeviceId: String,
    localUpdatedAt: Long,
    remoteUpdatedAt: Long,
    localPayload: Map<String, Any>,
    remotePayload: Map<String, Any>,
    remoteVersion: Long,
    user: FirebaseUser,
  ) {
    if (syncDao.findOpenConflict(recordType, recordId) != null) return
    val id = "conf_${UUID.randomUUID().toString().replace("-", "").take(16)}"
    val label = (localPayload["name"] ?: remotePayload["name"] ?: recordId).toString()
    val entity =
      SyncConflictEntity(
        id = id,
        recordType = recordType,
        recordId = recordId,
        recordLabel = label.take(180),
        status = "OPEN",
        localDeviceId = localDeviceId,
        remoteDeviceId = remoteDeviceId,
        localUpdatedAt = localUpdatedAt,
        remoteUpdatedAt = remoteUpdatedAt,
        localSummary = SyncMappers.summarizePayload(recordType, localPayload),
        remoteSummary = SyncMappers.summarizePayload(recordType, remotePayload),
        localPayloadJson = SyncMappers.mapToJson(localPayload),
        remotePayloadJson = SyncMappers.mapToJson(remotePayload),
        remoteVersion = remoteVersion,
      )
    syncDao.upsertConflict(entity)
    val ref = firestore.collection("sync_conflicts").document(id)
    runCatching {
      ref.set(
        mapOf(
          "recordType" to recordType,
          "recordId" to recordId,
          "recordLabel" to entity.recordLabel,
          "status" to "OPEN",
          "localDeviceId" to localDeviceId,
          "remoteDeviceId" to remoteDeviceId,
          "localPayload" to localPayload,
          "remotePayload" to remotePayload,
          "reportedByUid" to user.uid,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
    }.onFailure { e ->
      handleFirestoreError(e, OperationType.CREATE, ref.path)
    }
  }

  private suspend fun pullRemoteConflicts() {
    val col = firestore.collection("sync_conflicts")
    val snap = runCatching { col.get().await() }.getOrNull() ?: return
    for (doc: DocumentSnapshot in snap.documents) {
      val status = doc.getString("status") ?: continue
      val existing = syncDao.getConflictOnce(doc.id)
      if (existing != null) {
        if (existing.status == "OPEN" && status != "OPEN") {
          syncDao.upsertConflict(
            existing.copy(
              status = status,
              resolvedByEmail = doc.getString("resolvedByEmail").orEmpty(),
              resolutionNote = doc.getString("resolutionNote").orEmpty(),
              resolvedAt = System.currentTimeMillis(),
            )
          )
        }
        continue
      }
      if (status != "OPEN") continue
      val recordType = doc.getString("recordType") ?: continue
      val recordId = doc.getString("recordId") ?: continue
      @Suppress("UNCHECKED_CAST")
      val localP = (doc.get("localPayload") as? Map<String, Any?>)?.filterValues { it != null } as? Map<String, Any> ?: emptyMap()
      @Suppress("UNCHECKED_CAST")
      val remoteP = (doc.get("remotePayload") as? Map<String, Any?>)?.filterValues { it != null } as? Map<String, Any> ?: emptyMap()
      syncDao.upsertConflict(
        SyncConflictEntity(
          id = doc.id,
          recordType = recordType,
          recordId = recordId,
          recordLabel = doc.getString("recordLabel") ?: recordId,
          status = status,
          localDeviceId = doc.getString("localDeviceId").orEmpty(),
          remoteDeviceId = doc.getString("remoteDeviceId").orEmpty(),
          localUpdatedAt = System.currentTimeMillis(),
          remoteUpdatedAt = System.currentTimeMillis(),
          localSummary = SyncMappers.summarizePayload(recordType, localP),
          remoteSummary = SyncMappers.summarizePayload(recordType, remoteP),
          localPayloadJson = SyncMappers.mapToJson(localP),
          remotePayloadJson = SyncMappers.mapToJson(remoteP),
          remoteVersion = 1L,
        )
      )
    }
  }

  suspend fun resolveConflict(
    conflictId: String,
    keepLocal: Boolean,
    resolutionNote: String,
  ): SyncActionResult =
    withContext(Dispatchers.IO) {
      val user = auth.currentUser ?: return@withContext SyncActionResult.Error("Sign in required")
      val conflict =
        syncDao.getConflictOnce(conflictId)
          ?: return@withContext SyncActionResult.Error("Conflict not found")
      if (conflict.status != "OPEN") {
        return@withContext SyncActionResult.Error("Conflict already resolved")
      }
      val chosenStatus = if (keepLocal) "RESOLVED_LOCAL" else "RESOLVED_REMOTE"
      val myDeviceId = settingsDao.getSettingsOnce()?.deviceId ?: "android_device"
      val userEmail = user.email?.trim()?.lowercase().orEmpty()
      val key = entityKeyFor(conflict.recordType, conflict.recordId)

      try {
        if (keepLocal) {
          val localMap = SyncMappers.jsonToMap(conflict.localPayloadJson)
          val entityRef = firestore.collection("sync_entities").document(key)
          val snap = entityRef.get().await()
          val currentRemoteV = snap.getLong("version") ?: conflict.remoteVersion
          val nextV = currentRemoteV + 1L
          if (snap.exists()) {
            entityRef.update(
              mapOf(
                "version" to nextV,
                "baseVersion" to currentRemoteV,
                "deviceId" to myDeviceId,
                "adminUid" to user.uid,
                "adminEmail" to userEmail,
                "clientUpdatedAtMs" to System.currentTimeMillis(),
                "payload" to localMap,
                "updatedAt" to FieldValue.serverTimestamp(),
              )
            ).await()
          }
          syncDao.upsertEntityVersion(
            SyncEntityVersionEntity(key, conflict.recordType, conflict.recordId, nextV, myDeviceId)
          )
          setLocalEntitySyncState(conflict.recordType, conflict.recordId, SyncState.SYNCED)
        } else {
          val remoteMap = SyncMappers.jsonToMap(conflict.remotePayloadJson)
          applyRemoteEntity(
            conflict.recordType,
            conflict.recordId,
            remoteMap,
            conflict.remoteDeviceId,
            SyncState.SYNCED,
          )
          syncDao.upsertEntityVersion(
            SyncEntityVersionEntity(
              key, conflict.recordType, conflict.recordId, conflict.remoteVersion, conflict.remoteDeviceId
            )
          )
        }

        val confRef = firestore.collection("sync_conflicts").document(conflictId)
        runCatching {
          confRef.update(
            mapOf(
              "status" to chosenStatus,
              "resolvedByEmail" to userEmail,
              "resolutionNote" to resolutionNote.trim().take(500),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          ).await()
        }.onFailure { e ->
          handleFirestoreError(e, OperationType.UPDATE, confRef.path)
        }

        syncDao.upsertConflict(
          conflict.copy(
            status = chosenStatus,
            resolvedByEmail = userEmail,
            resolutionNote = resolutionNote.trim().take(500),
            resolvedAt = System.currentTimeMillis(),
          )
        )
        SyncActionResult.Success(
          if (keepLocal) "Conflict resolved — kept this phone's version"
          else "Conflict resolved — accepted other phone's version"
        )
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "sync_conflicts/$conflictId")
        SyncActionResult.Error(e.localizedMessage ?: "Failed to resolve conflict")
      }
    }

  private suspend fun recordFailure(
    key: String,
    type: String,
    id: String,
    label: String,
    isImmutable: Boolean,
    error: String?,
  ) {
    val existing = syncDao.getFailuresOnce().firstOrNull { it.recordKey == key }
    syncDao.upsertFailure(
      SyncFailureEntity(
        recordKey = key,
        recordType = type,
        recordId = id,
        recordLabel = label,
        isImmutableEvent = isImmutable,
        retryCount = (existing?.retryCount ?: 0) + 1,
        lastError = (error ?: "Upload failed").take(240),
        lastAttemptAt = System.currentTimeMillis(),
      )
    )
  }

  private fun entityKeyFor(recordType: String, recordId: String): String =
    "${recordType}_${recordId}".replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(155)

  private suspend fun readLocalEntityState(
    type: String,
    id: String,
  ): Triple<String, Long, Map<String, Any>>? =
    with(SyncMappers) {
      when (type) {
        "CATEGORY" -> outboxDao.getCategoryById(id)?.let { Triple(it.sync.syncState, it.sync.updatedAt, it.toMap()) }
        "PRODUCT" -> outboxDao.getProductById(id)?.let { Triple(it.sync.syncState, it.sync.updatedAt, it.toMap()) }
        "CUSTOMER" -> outboxDao.getCustomerById(id)?.let { Triple(it.sync.syncState, it.sync.updatedAt, it.toMap()) }
        "SUPPLIER" -> outboxDao.getSupplierById(id)?.let { Triple(it.sync.syncState, it.sync.updatedAt, it.toMap()) }
        "PURCHASE" -> outboxDao.getPurchaseById(id)?.let { Triple(it.sync.syncState, it.sync.updatedAt, it.toMap()) }
        "BILL_ATTACHMENT" -> outboxDao.getBillAttachmentById(id)?.let { Triple(it.sync.syncState, it.sync.updatedAt, it.toMap()) }
        "CUSTOMER_ATTACHMENT" -> outboxDao.getCustomerAttachmentById(id)?.let { Triple(it.sync.syncState, it.sync.updatedAt, it.toMap()) }
        else -> null
      }
    }

  private suspend fun setLocalEntitySyncState(type: String, id: String, state: String) {
    when (type) {
      "CATEGORY" -> outboxDao.setCategorySyncState(id, state)
      "PRODUCT" -> outboxDao.setProductSyncState(id, state)
      "CUSTOMER" -> outboxDao.setCustomerSyncState(id, state)
      "SUPPLIER" -> outboxDao.setSupplierSyncState(id, state)
      "PURCHASE" -> outboxDao.setPurchaseSyncState(id, state)
      "BILL_ATTACHMENT" -> outboxDao.setBillAttachmentSyncState(id, state)
      "CUSTOMER_ATTACHMENT" -> outboxDao.setCustomerAttachmentSyncState(id, state)
    }
  }

  private suspend fun applyRemoteEntity(
    type: String,
    id: String,
    payload: Map<String, Any?>,
    deviceId: String,
    state: String,
  ) =
    with(SyncMappers) {
      when (type) {
        "CATEGORY" -> outboxDao.upsertCategory(categoryFromMap(id, payload, deviceId, state))
        "PRODUCT" -> {
          val existingImg = outboxDao.getProductById(id)?.imagePath
          outboxDao.upsertProduct(productFromMap(id, payload, deviceId, state, existingImg))
        }
        "CUSTOMER" -> outboxDao.upsertCustomer(customerFromMap(id, payload, deviceId, state))
        "SUPPLIER" -> outboxDao.upsertSupplier(supplierFromMap(id, payload, deviceId, state))
        "PURCHASE" -> outboxDao.upsertPurchase(purchaseFromMap(id, payload, deviceId, state))
        "BILL_ATTACHMENT" -> {
          val existingPath = outboxDao.getBillAttachmentById(id)?.localFilePath.orEmpty()
          outboxDao.upsertBillAttachment(billAttachmentFromMap(id, payload, deviceId, state, existingPath))
        }
        "CUSTOMER_ATTACHMENT" -> {
          val existingPath = outboxDao.getCustomerAttachmentById(id)?.filePath.orEmpty()
          outboxDao.upsertCustomerAttachment(customerAttachmentFromMap(id, payload, deviceId, state, existingPath))
        }
      }
    }

  private suspend fun applyRemoteEventIdempotent(
    type: String,
    id: String,
    payload: Map<String, Any?>,
    deviceId: String,
  ) =
    with(SyncMappers) {
      when (type) {
        "STOCK_MOVEMENT" -> outboxDao.insertStockMovementIgnore(stockMovementFromMap(id, payload, deviceId))
        "PURCHASE_PRICE_HISTORY" -> outboxDao.insertPriceHistoryIgnore(priceHistoryFromMap(id, payload, deviceId))
        "QUICK_SALE" -> outboxDao.insertQuickSaleIgnore(quickSaleFromMap(id, payload, deviceId))
        "QUICK_SALE_ITEM" -> outboxDao.insertQuickSaleItemIgnore(quickSaleItemFromMap(id, payload, deviceId))
        "QUICK_SALE_AUDIT_LOG" -> outboxDao.insertQuickSaleAuditLogIgnore(quickSaleAuditLogFromMap(id, payload, deviceId))
        "PURCHASE_ITEM" -> outboxDao.insertPurchaseItemIgnore(purchaseItemFromMap(id, payload, deviceId))
        "SUPPLIER_PAYMENT" -> outboxDao.insertSupplierPaymentIgnore(supplierPaymentFromMap(id, payload, deviceId))
        "SALE" -> outboxDao.insertSaleIgnore(saleFromMap(id, payload, deviceId))
        "UDHAAR_ENTRY" -> outboxDao.insertUdhaarEntryIgnore(udhaarEntryFromMap(id, payload, deviceId))
        "UDHAAR_SALE_ITEM" -> outboxDao.insertUdhaarSaleItemIgnore(udhaarSaleItemFromMap(id, payload, deviceId))
      }
    }
}
