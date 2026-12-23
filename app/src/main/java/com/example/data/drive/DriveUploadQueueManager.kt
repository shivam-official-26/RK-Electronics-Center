package com.example.data.drive

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.local.dao.BillAttachmentDao
import com.example.data.local.dao.CustomerAttachmentDao
import com.example.data.local.dao.CustomerDao
import com.example.data.local.dao.PurchaseDao
import com.example.data.local.dao.ShopSettingsDao
import com.example.data.local.dao.SupplierDao
import com.example.data.local.dao.SyncDao
import com.example.data.local.entity.BillAttachmentEntity
import com.example.data.local.entity.CustomerAttachmentEntity
import com.example.data.local.entity.SyncMetaEntity
import com.example.data.model.AttachmentFileType
import com.example.data.model.DriveSyncStatus
import com.example.data.model.SharedDocumentCategory
import com.example.data.sync.ConnectivityMonitor
import com.example.data.sync.OperationType
import com.example.data.sync.PRIMARY_OWNER_EMAIL
import com.example.data.sync.handleFirestoreError
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Reliable offline-first Google Drive upload & download queue shared by both authorized admins.
 *
 * Guarantees:
 * - New attachments stay in `PENDING_UPLOAD` inside `filesDir/pending_uploads/` until uploaded.
 * - Status strictly follows: Pending Upload -> Uploading -> Uploaded (or Upload Failed on error).
 * - Never marks an attachment UPLOADED until Drive confirms & verifies file ID + size/MD5.
 * - Stores Drive file ID, filename, customer/supplier ID, transaction ID, and checksum in Firestore
 *   `/drive_attachments/{attachmentId}` so the second phone can view/download immediately.
 * - Only moves/cleans the pending local copy AFTER Drive verification and Firestore write succeed.
 */
class DriveUploadQueueManager(
  private val appContext: Context,
  private val authManager: GoogleDriveAuthManager,
  private val apiClient: GoogleDriveApiClient,
  private val fileStore: AttachmentFileStore,
  private val billDao: BillAttachmentDao,
  private val customerAttachmentDao: CustomerAttachmentDao,
  private val customerDao: CustomerDao,
  private val supplierDao: SupplierDao,
  private val purchaseDao: PurchaseDao,
  private val syncDao: SyncDao,
  private val settingsDao: ShopSettingsDao,
  private val connectivityMonitor: ConnectivityMonitor,
  private val firestoreProvider: () -> FirebaseFirestore,
  private val authProvider: () -> FirebaseAuth,
  private val onMetadataUpdated: () -> Unit = {},
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val queueMutex = Mutex()
  private val isProcessing = MutableStateFlow(false)
  private val needsConsent = MutableStateFlow(false)
  private val cacheRefreshTick = MutableStateFlow(0)
  private var autoMonitorStarted = false

  val sharedDocuments: Flow<List<SharedDocumentItem>> =
    combine(
      billDao.observeAllBills(),
      customerAttachmentDao.observeAllAttachments(),
      customerDao.observeAllCustomers(),
      supplierDao.observeAllSuppliers(),
      purchaseDao.observeAllPurchases(),
    ) { bills, customerAtts, customers, suppliers, purchases ->
      val customerMap = customers.associateBy { it.id }
      val supplierMap = suppliers.associateBy { it.id }
      val purchaseMap = purchases.associateBy { it.id }

      val billItems =
        bills.map { bill ->
          val purchase = bill.purchaseId?.let { purchaseMap[it] }
          val supplier = bill.supplierId?.let { supplierMap[it] }
          val readable =
            fileStore.resolveReadableFile(bill.localFilePath, bill.driveFileId, bill.mimeType, bill.displayName)
          SharedDocumentItem(
            id = bill.id,
            source = SharedDocumentSource.BILL_ATTACHMENT,
            category = SharedDocumentCategory.fromStorageValue(bill.documentCategory),
            displayName = bill.displayName,
            mimeType = bill.mimeType,
            fileType = AttachmentFileType.fromStorageValue(bill.fileType),
            fileSizeBytes = bill.fileSizeBytes,
            sha256Checksum = bill.sha256Checksum,
            localFilePath = readable?.absolutePath ?: bill.localFilePath,
            hasLocalFile = readable != null,
            localCacheCleaned = bill.localCacheCleaned,
            driveFileId = bill.driveFileId,
            driveFolderId = bill.driveFolderId,
            driveWebViewLink = bill.driveWebViewLink,
            status = DriveSyncStatus.fromStorageValue(bill.driveSyncStatus),
            uploadedAt = bill.driveUploadedAt,
            uploadedByEmail = bill.driveUploadedByEmail,
            uploadError = bill.driveUploadError,
            uploadAttempts = bill.driveUploadAttempts,
            recordedAt = bill.recordedAt,
            supplierId = bill.supplierId,
            supplierName = supplier?.name ?: purchase?.supplierName.orEmpty(),
            transactionId = bill.purchaseId,
            transactionLabel =
              purchase?.let { "Purchase ${it.invoiceNumber.ifBlank { it.id.take(6) }}" }.orEmpty(),
            captionOrNote = bill.verificationNote,
            isVerifiedBill = bill.isVerified,
          )
        }

      val customerItems =
        customerAtts.map { att ->
          val customer = customerMap[att.customerId]
          val readable =
            fileStore.resolveReadableFile(att.filePath, att.driveFileId, att.mimeType, att.displayName)
          SharedDocumentItem(
            id = att.id,
            source = SharedDocumentSource.CUSTOMER_ATTACHMENT,
            category = SharedDocumentCategory.CUSTOMER_BILL,
            displayName = att.displayName,
            mimeType = att.mimeType,
            fileType = AttachmentFileType.fromStorageValue(att.fileType),
            fileSizeBytes = att.fileSizeBytes,
            sha256Checksum = att.sha256Checksum,
            localFilePath = readable?.absolutePath ?: att.filePath,
            hasLocalFile = readable != null,
            localCacheCleaned = att.localCacheCleaned,
            driveFileId = att.driveFileId,
            driveFolderId = att.driveFolderId,
            driveWebViewLink = att.driveWebViewLink,
            status = DriveSyncStatus.fromStorageValue(att.driveSyncStatus),
            uploadedAt = att.driveUploadedAt,
            uploadedByEmail = att.driveUploadedByEmail,
            uploadError = att.driveUploadError,
            uploadAttempts = att.driveUploadAttempts,
            recordedAt = att.recordedAt,
            customerId = att.customerId,
            customerName = customer?.name.orEmpty(),
            transactionId = att.udhaarEntryId,
            transactionLabel = if (att.udhaarEntryId != null) "Udhaar Entry" else "Customer Doc",
            captionOrNote = att.caption,
          )
        }

      (billItems + customerItems).sortedByDescending { it.recordedAt }
    }

  val connectionSnapshot: Flow<DriveConnectionSnapshot> =
    combine(
      syncDao.observeMeta(),
      sharedDocuments,
      isProcessing,
      needsConsent,
      cacheRefreshTick,
    ) { meta, docs, processing, consentNeeded, _ ->
      val folderCfg =
        DriveFolderConfig(
          rootFolderId = meta?.driveRootFolderId.orEmpty(),
          purchaseBillsFolderId = meta?.drivePurchaseFolderId.orEmpty(),
          customerBillsFolderId = meta?.driveCustomerFolderId.orEmpty(),
          scannedDocsFolderId = meta?.driveScannedFolderId.orEmpty(),
          ownerEmail = PRIMARY_OWNER_EMAIL,
          sharedWithEmail = meta?.driveSharedWithEmail.orEmpty(),
        )
      val summary =
        DriveUploadQueueSummary(
          pendingCount = docs.count { it.status == DriveSyncStatus.PENDING_UPLOAD },
          uploadingCount = docs.count { it.status == DriveSyncStatus.UPLOADING },
          uploadedCount = docs.count { it.status == DriveSyncStatus.UPLOADED },
          failedCount = docs.count { it.status == DriveSyncStatus.FAILED },
          pendingBytes = fileStore.getPendingQueueBytes(),
          cacheBytes = fileStore.getTemporaryCacheBytes(),
        )
      DriveConnectionSnapshot(
        isAuthorized = meta?.driveAuthorized == true && !consentNeeded,
        needsConsent = consentNeeded,
        connectedEmail = meta?.driveConnectedEmail.orEmpty(),
        folderConfig = folderCfg,
        isProcessingQueue = processing,
        lastError = meta?.driveLastError.orEmpty(),
        queue = summary,
      )
    }

  fun startAutoMonitoring() {
    if (autoMonitorStarted) return
    autoMonitorStarted = true
    scope.launch {
      connectivityMonitor.isOnline.collect { online ->
        if (online) {
          scheduleBackgroundWorker()
          processQueueNow()
        }
      }
    }
  }

  /**
   * Enqueues persistent WorkManager retry job requiring internet connectivity.
   */
  fun scheduleBackgroundWorker() {
    runCatching {
      val constraints =
        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
      val req =
        OneTimeWorkRequestBuilder<DriveUploadWorker>()
          .setConstraints(constraints)
          .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
          .build()
      WorkManager.getInstance(appContext)
        .enqueueUniqueWork(DriveUploadWorker.UNIQUE_WORK_NAME, ExistingWorkPolicy.KEEP, req)
    }
  }

  fun triggerImmediateUploadAsync() {
    scheduleBackgroundWorker()
    scope.launch { processQueueNow() }
  }

  /**
   * Called after interactive Google Drive consent returns an access token.
   */
  suspend fun onInteractiveTokenGranted(accessToken: String): DriveApiResult<DriveFolderConfig> =
    withContext(Dispatchers.IO) {
      needsConsent.value = false
      val userEmail = authProvider().currentUser?.email?.trim()?.lowercase().orEmpty()
      val cfgRes = ensureAndPersistFolderConfig(accessToken, userEmail)
      if (cfgRes is DriveApiResult.Success) {
        val prev = syncDao.getMetaOnce() ?: SyncMetaEntity()
        syncDao.upsertMeta(
          prev.copy(
            driveAuthorized = true,
            driveConnectedEmail = userEmail,
            driveLastError = "",
          )
        )
        processQueueNow(preObtainedToken = accessToken)
      } else if (cfgRes is DriveApiResult.Failure) {
        val prev = syncDao.getMetaOnce() ?: SyncMetaEntity()
        syncDao.upsertMeta(prev.copy(driveLastError = cfgRes.message))
      }
      cfgRes
    }

  suspend fun pullDriveFolderConfigFromCloud(): DriveFolderConfig? =
    withContext(Dispatchers.IO) {
      val user = authProvider().currentUser ?: return@withContext null
      if (!user.isEmailVerified || !connectivityMonitor.isCurrentlyOnline()) return@withContext null
      val ref = firestoreProvider().collection("shop_config").document("drive")
      try {
        val snap = ref.get().await()
        if (!snap.exists()) return@withContext null
        val cfg =
          DriveFolderConfig(
            rootFolderId = snap.getString("rootFolderId").orEmpty(),
            purchaseBillsFolderId = snap.getString("purchaseBillsFolderId").orEmpty(),
            customerBillsFolderId = snap.getString("customerBillsFolderId").orEmpty(),
            scannedDocsFolderId = snap.getString("scannedDocsFolderId").orEmpty(),
            ownerEmail = snap.getString("ownerEmail").orEmpty(),
            sharedWithEmail = snap.getString("sharedWithEmail").orEmpty(),
          )
        val prev = syncDao.getMetaOnce() ?: SyncMetaEntity()
        syncDao.upsertMeta(
          prev.copy(
            driveRootFolderId = cfg.rootFolderId,
            drivePurchaseFolderId = cfg.purchaseBillsFolderId,
            driveCustomerFolderId = cfg.customerBillsFolderId,
            driveScannedFolderId = cfg.scannedDocsFolderId,
            driveSharedWithEmail = cfg.sharedWithEmail,
          )
        )
        cfg
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        handleFirestoreError(e, OperationType.GET, ref.path)
        null
      }
    }

  /**
   * Processes every pending/failed bill & customer attachment in order.
   * Returns a human-readable summary and whether WorkManager should retry later.
   */
  suspend fun processQueueNow(preObtainedToken: String? = null): QueueRunOutcome =
    withContext(Dispatchers.IO) {
      if (!connectivityMonitor.isCurrentlyOnline()) {
        return@withContext QueueRunOutcome(0, 0, 0, "Offline — attachments kept safely in upload queue", shouldRetry = true)
      }
      val user = authProvider().currentUser
      if (user == null || !user.isEmailVerified) {
        return@withContext QueueRunOutcome(0, 0, 0, "Sign in with an approved admin account first", shouldRetry = false)
      }
      if (!queueMutex.tryLock()) {
        return@withContext QueueRunOutcome(0, 0, 0, "Upload queue already running", shouldRetry = false)
      }

      isProcessing.value = true
      var uploaded = 0
      var failed = 0
      var skipped = 0
      var lastErr = ""

      try {
        val pendingBills = billDao.getPendingDriveUploads()
        val pendingCustomerAtts = customerAttachmentDao.getPendingDriveUploads()
        if (pendingBills.isEmpty() && pendingCustomerAtts.isEmpty()) {
          cacheRefreshTick.value++
          return@withContext QueueRunOutcome(0, 0, 0, "All documents uploaded to Google Drive", shouldRetry = false)
        }

        val token =
          preObtainedToken?.takeIf { it.isNotBlank() }
            ?: when (val t = authManager.fetchAccessTokenSilently()) {
              is DriveTokenResult.Success -> {
                needsConsent.value = false
                t.accessToken
              }
              DriveTokenResult.NeedsConsent -> {
                needsConsent.value = true
                val prev = syncDao.getMetaOnce() ?: SyncMetaEntity()
                syncDao.upsertMeta(
                  prev.copy(
                    driveAuthorized = false,
                    driveLastError = "Authorize Google Drive to upload pending attachments",
                  )
                )
                return@withContext QueueRunOutcome(
                  0,
                  0,
                  pendingBills.size + pendingCustomerAtts.size,
                  "Authorize Google Drive to start automatic uploads",
                  shouldRetry = false,
                )
              }
              is DriveTokenResult.Error -> {
                val prev = syncDao.getMetaOnce() ?: SyncMetaEntity()
                syncDao.upsertMeta(prev.copy(driveLastError = t.message))
                return@withContext QueueRunOutcome(0, 0, pendingBills.size + pendingCustomerAtts.size, t.message, shouldRetry = true)
              }
            }

        val userEmail = user.email?.trim()?.lowercase().orEmpty()
        val folderRes = ensureAndPersistFolderConfig(token, userEmail)
        val folderCfg =
          when (folderRes) {
            is DriveApiResult.Success -> folderRes.data
            is DriveApiResult.Failure -> {
              if (folderRes.isAuthError) needsConsent.value = true
              val prev = syncDao.getMetaOnce() ?: SyncMetaEntity()
              syncDao.upsertMeta(prev.copy(driveLastError = folderRes.message))
              return@withContext QueueRunOutcome(0, 0, pendingBills.size + pendingCustomerAtts.size, folderRes.message, shouldRetry = folderRes.isRetryable)
            }
          }

        val prevMeta = syncDao.getMetaOnce() ?: SyncMetaEntity()
        syncDao.upsertMeta(
          prevMeta.copy(
            driveAuthorized = true,
            driveConnectedEmail = userEmail,
            driveLastError = "",
          )
        )

        val deviceId = settingsDao.getSettingsOnce()?.deviceId?.ifBlank { "android_device" } ?: "android_device"

        for (bill in pendingBills) {
          val ok = uploadBillAttachment(token, bill, folderCfg, user.uid, userEmail, deviceId)
          if (ok == UploadItemOutcome.UPLOADED) uploaded++
          else if (ok == UploadItemOutcome.SKIPPED_NO_LOCAL_FILE) skipped++
          else {
            failed++
            lastErr = (ok as UploadItemOutcome.Failed).message
          }
        }

        for (att in pendingCustomerAtts) {
          val ok = uploadCustomerAttachment(token, att, folderCfg, user.uid, userEmail, deviceId)
          if (ok == UploadItemOutcome.UPLOADED) uploaded++
          else if (ok == UploadItemOutcome.SKIPPED_NO_LOCAL_FILE) skipped++
          else {
            failed++
            lastErr = (ok as UploadItemOutcome.Failed).message
          }
        }

        if (uploaded > 0) {
          onMetadataUpdated()
        }
        cacheRefreshTick.value++

        val msg =
          buildString {
            if (uploaded > 0) append("Uploaded $uploaded document(s) to Google Drive")
            if (failed > 0) {
              if (isNotEmpty()) append(" · ")
              append("$failed failed ($lastErr)")
            }
            if (skipped > 0) {
              if (isNotEmpty()) append(" · ")
              append("$skipped waiting on original phone")
            }
            if (isEmpty()) append("All documents uploaded to Google Drive")
          }
        QueueRunOutcome(uploaded, failed, skipped, msg, shouldRetry = failed > 0)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        val err = e.localizedMessage ?: "Drive queue error"
        val prev = syncDao.getMetaOnce() ?: SyncMetaEntity()
        syncDao.upsertMeta(prev.copy(driveLastError = err))
        QueueRunOutcome(uploaded, failed + 1, skipped, err, shouldRetry = true)
      } finally {
        isProcessing.value = false
        queueMutex.unlock()
      }
    }

  private suspend fun uploadBillAttachment(
    token: String,
    bill: BillAttachmentEntity,
    folderCfg: DriveFolderConfig,
    userUid: String,
    userEmail: String,
    deviceId: String,
  ): UploadItemOutcome {
    if (!bill.driveFileId.isNullOrBlank() && bill.driveSyncStatus == DriveSyncStatus.UPLOADED.storageValue) {
      return UploadItemOutcome.UPLOADED
    }
    val localFile = File(bill.localFilePath)
    if (bill.localFilePath.isBlank() || !localFile.exists() || localFile.length() == 0L) {
      // File was captured on the other phone and hasn't finished uploading from that phone yet.
      return UploadItemOutcome.SKIPPED_NO_LOCAL_FILE
    }

    val attempts = bill.driveUploadAttempts + 1
    billDao.updateDriveUploadStatus(bill.id, DriveSyncStatus.UPLOADING.storageValue, "", attempts, System.currentTimeMillis())

    val category = SharedDocumentCategory.fromStorageValue(bill.documentCategory)
    val targetFolderId = folderCfg.folderIdFor(category)
    val result =
      apiClient.uploadFileVerified(
        accessToken = token,
        localFile = localFile,
        fileName = bill.displayName,
        mimeType = bill.mimeType,
        folderId = targetFolderId,
        appProperties =
          buildMap {
            put("rkAttachmentId", bill.id)
            put("rkSource", "BILL_ATTACHMENT")
            bill.supplierId?.let { put("rkSupplierId", it) }
            bill.purchaseId?.let { put("rkTransactionId", it) }
          },
      )

    return when (result) {
      is DriveApiResult.Success -> {
        val uploaded = result.data
        val now = System.currentTimeMillis()
        // 1. Write verified metadata document to Firestore /drive_attachments/{id}
        val firestoreOk =
          writeDriveAttachmentMetadata(
            attachmentId = bill.id,
            sourceType = "BILL_ATTACHMENT",
            documentCategory = category.storageValue,
            driveFileId = uploaded.fileId,
            driveFolderId = uploaded.parentFolderId,
            driveWebViewLink = uploaded.webViewLink,
            fileName = bill.displayName,
            mimeType = bill.mimeType,
            fileType = bill.fileType,
            fileSizeBytes = uploaded.sizeBytes,
            sha256Checksum = bill.sha256Checksum,
            customerId = null,
            supplierId = bill.supplierId,
            transactionId = bill.purchaseId,
            transactionType = if (!bill.purchaseId.isNullOrBlank()) "PURCHASE" else "STANDALONE",
            caption = bill.verificationNote,
            uploadedByUid = userUid,
            uploadedByEmail = userEmail,
            recordedAtMs = bill.recordedAt,
            uploadedAtMs = now,
          )

        if (!firestoreOk) {
          val err = "Uploaded to Drive, waiting to sync reference metadata to Firestore"
          billDao.updateDriveUploadStatus(bill.id, DriveSyncStatus.FAILED.storageValue, err, attempts, now)
          return UploadItemOutcome.Failed(err)
        }

        // 2. Move pending local file to evictable cache ONLY AFTER Drive + Firestore verification succeed.
        val (newPath, cleaned) =
          fileStore.promoteToCacheAndDeletePending(bill.localFilePath, uploaded.fileId, bill.mimeType, bill.displayName)
        billDao.markDriveUploaded(
          id = bill.id,
          driveFileId = uploaded.fileId,
          driveFolderId = uploaded.parentFolderId,
          webViewLink = uploaded.webViewLink,
          uploadedAt = now,
          uploadedByEmail = userEmail,
          newPath = newPath,
          localCacheCleaned = cleaned,
          deviceId = deviceId,
        )
        UploadItemOutcome.UPLOADED
      }
      is DriveApiResult.Failure -> {
        if (result.isAuthError) needsConsent.value = true
        billDao.updateDriveUploadStatus(
          bill.id,
          DriveSyncStatus.FAILED.storageValue,
          result.message.take(240),
          attempts,
          System.currentTimeMillis(),
        )
        UploadItemOutcome.Failed(result.message)
      }
    }
  }

  private suspend fun uploadCustomerAttachment(
    token: String,
    att: CustomerAttachmentEntity,
    folderCfg: DriveFolderConfig,
    userUid: String,
    userEmail: String,
    deviceId: String,
  ): UploadItemOutcome {
    if (!att.driveFileId.isNullOrBlank() && att.driveSyncStatus == DriveSyncStatus.UPLOADED.storageValue) {
      return UploadItemOutcome.UPLOADED
    }
    val localFile = File(att.filePath)
    if (att.filePath.isBlank() || !localFile.exists() || localFile.length() == 0L) {
      return UploadItemOutcome.SKIPPED_NO_LOCAL_FILE
    }

    val attempts = att.driveUploadAttempts + 1
    customerAttachmentDao.updateDriveUploadStatus(att.id, DriveSyncStatus.UPLOADING.storageValue, "", attempts, System.currentTimeMillis())

    val targetFolderId = folderCfg.folderIdFor(SharedDocumentCategory.CUSTOMER_BILL)
    val result =
      apiClient.uploadFileVerified(
        accessToken = token,
        localFile = localFile,
        fileName = att.displayName,
        mimeType = att.mimeType,
        folderId = targetFolderId,
        appProperties =
          buildMap {
            put("rkAttachmentId", att.id)
            put("rkSource", "CUSTOMER_ATTACHMENT")
            put("rkCustomerId", att.customerId)
            att.udhaarEntryId?.let { put("rkTransactionId", it) }
          },
      )

    return when (result) {
      is DriveApiResult.Success -> {
        val uploaded = result.data
        val now = System.currentTimeMillis()
        val firestoreOk =
          writeDriveAttachmentMetadata(
            attachmentId = att.id,
            sourceType = "CUSTOMER_ATTACHMENT",
            documentCategory = SharedDocumentCategory.CUSTOMER_BILL.storageValue,
            driveFileId = uploaded.fileId,
            driveFolderId = uploaded.parentFolderId,
            driveWebViewLink = uploaded.webViewLink,
            fileName = att.displayName,
            mimeType = att.mimeType,
            fileType = att.fileType,
            fileSizeBytes = uploaded.sizeBytes,
            sha256Checksum = att.sha256Checksum,
            customerId = att.customerId,
            supplierId = null,
            transactionId = att.udhaarEntryId,
            transactionType = if (!att.udhaarEntryId.isNullOrBlank()) "UDHAAR_ENTRY" else "STANDALONE",
            caption = att.caption,
            uploadedByUid = userUid,
            uploadedByEmail = userEmail,
            recordedAtMs = att.recordedAt,
            uploadedAtMs = now,
          )
        if (!firestoreOk) {
          val err = "Uploaded to Drive, waiting to sync reference metadata to Firestore"
          customerAttachmentDao.updateDriveUploadStatus(att.id, DriveSyncStatus.FAILED.storageValue, err, attempts, now)
          return UploadItemOutcome.Failed(err)
        }

        val (newPath, cleaned) =
          fileStore.promoteToCacheAndDeletePending(att.filePath, uploaded.fileId, att.mimeType, att.displayName)
        customerAttachmentDao.markDriveUploaded(
          id = att.id,
          driveFileId = uploaded.fileId,
          driveFolderId = uploaded.parentFolderId,
          webViewLink = uploaded.webViewLink,
          uploadedAt = now,
          uploadedByEmail = userEmail,
          newPath = newPath,
          localCacheCleaned = cleaned,
          deviceId = deviceId,
        )
        UploadItemOutcome.UPLOADED
      }
      is DriveApiResult.Failure -> {
        if (result.isAuthError) needsConsent.value = true
        customerAttachmentDao.updateDriveUploadStatus(
          att.id,
          DriveSyncStatus.FAILED.storageValue,
          result.message.take(240),
          attempts,
          System.currentTimeMillis(),
        )
        UploadItemOutcome.Failed(result.message)
      }
    }
  }

  private suspend fun writeDriveAttachmentMetadata(
    attachmentId: String,
    sourceType: String,
    documentCategory: String,
    driveFileId: String,
    driveFolderId: String,
    driveWebViewLink: String?,
    fileName: String,
    mimeType: String,
    fileType: String,
    fileSizeBytes: Long,
    sha256Checksum: String,
    customerId: String?,
    supplierId: String?,
    transactionId: String?,
    transactionType: String,
    caption: String,
    uploadedByUid: String,
    uploadedByEmail: String,
    recordedAtMs: Long,
    uploadedAtMs: Long,
  ): Boolean {
    val ref = firestoreProvider().collection("drive_attachments").document(attachmentId)
    return try {
      val payload =
        mutableMapOf<String, Any>(
          "attachmentId" to attachmentId,
          "sourceType" to sourceType,
          "documentCategory" to documentCategory,
          "driveFileId" to driveFileId,
          "driveFolderId" to driveFolderId,
          "fileName" to fileName.take(300),
          "mimeType" to mimeType.take(120),
          "fileType" to fileType,
          "fileSizeBytes" to fileSizeBytes,
          "status" to "UPLOADED",
          "transactionType" to transactionType,
          "uploadedByUid" to uploadedByUid,
          "uploadedByEmail" to uploadedByEmail,
          "recordedAtMs" to recordedAtMs,
          "uploadedAtMs" to uploadedAtMs,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      if (!driveWebViewLink.isNullOrBlank() && driveWebViewLink.startsWith("https://")) {
        payload["driveWebViewLink"] = driveWebViewLink.take(500)
      }
      if (sha256Checksum.isNotBlank()) payload["sha256Checksum"] = sha256Checksum.take(128)
      if (!customerId.isNullOrBlank()) payload["customerId"] = customerId
      if (!supplierId.isNullOrBlank()) payload["supplierId"] = supplierId
      if (!transactionId.isNullOrBlank()) payload["transactionId"] = transactionId
      if (caption.isNotBlank()) payload["caption"] = caption.take(500)

      ref.set(payload).await()
      true
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, ref.path)
      false
    }
  }

  private suspend fun ensureAndPersistFolderConfig(
    accessToken: String,
    userEmail: String,
  ): DriveApiResult<DriveFolderConfig> {
    val cloudCfg = pullDriveFolderConfigFromCloud()
    val meta = syncDao.getMetaOnce() ?: SyncMetaEntity()
    val existing =
      cloudCfg?.takeIf { it.isReady }
        ?: DriveFolderConfig(
          rootFolderId = meta.driveRootFolderId,
          purchaseBillsFolderId = meta.drivePurchaseFolderId,
          customerBillsFolderId = meta.driveCustomerFolderId,
          scannedDocsFolderId = meta.driveScannedFolderId,
          ownerEmail = PRIMARY_OWNER_EMAIL,
          sharedWithEmail = meta.driveSharedWithEmail,
        )

    val isOwner = userEmail == PRIMARY_OWNER_EMAIL
    val coAdminEmail = meta.coAdminEmail

    // If Co-Admin sees owner's shared folder config in Firestore, use it directly without creating a duplicate folder!
    if (!isOwner && existing.isReady) {
      return DriveApiResult.Success(existing)
    }

    val ensureRes =
      apiClient.ensureFolderStructure(
        accessToken = accessToken,
        existingConfig = existing,
        ownerEmail = PRIMARY_OWNER_EMAIL,
        coAdminEmail = coAdminEmail,
        shareWithCoAdmin = isOwner && coAdminEmail.isNotBlank(),
      )

    if (ensureRes is DriveApiResult.Success) {
      val cfg = ensureRes.data
      val latestMeta = syncDao.getMetaOnce() ?: SyncMetaEntity()
      syncDao.upsertMeta(
        latestMeta.copy(
          driveRootFolderId = cfg.rootFolderId,
          drivePurchaseFolderId = cfg.purchaseBillsFolderId,
          driveCustomerFolderId = cfg.customerBillsFolderId,
          driveScannedFolderId = cfg.scannedDocsFolderId,
          driveSharedWithEmail = cfg.sharedWithEmail,
        )
      )
      if (isOwner) {
        val uid = authProvider().currentUser?.uid.orEmpty()
        if (uid.isNotBlank()) {
          val ref = firestoreProvider().collection("shop_config").document("drive")
          runCatching {
            ref.set(
              mapOf(
                "rootFolderId" to cfg.rootFolderId,
                "purchaseBillsFolderId" to cfg.purchaseBillsFolderId,
                "customerBillsFolderId" to cfg.customerBillsFolderId,
                "scannedDocsFolderId" to cfg.scannedDocsFolderId,
                "ownerEmail" to PRIMARY_OWNER_EMAIL,
                "sharedWithEmail" to cfg.sharedWithEmail,
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp(),
              )
            ).await()
          }.onFailure { e -> handleFirestoreError(e, OperationType.WRITE, ref.path) }
        }
      }
    }
    return ensureRes
  }

  /**
   * Resolves a readable local File for viewing or opening a document on EITHER phone.
   * Downloads automatically from Google Drive into the temporary cache if not cached locally.
   */
  suspend fun resolveOrDownloadFile(
    driveFileId: String?,
    localPath: String,
    mimeType: String,
    displayName: String,
    expectedSizeBytes: Long,
    source: SharedDocumentSource,
    attachmentId: String,
  ): DriveApiResult<File> =
    withContext(Dispatchers.IO) {
      val existing = fileStore.resolveReadableFile(localPath, driveFileId, mimeType, displayName)
      if (existing != null) return@withContext DriveApiResult.Success(existing)

      if (driveFileId.isNullOrBlank()) {
        return@withContext DriveApiResult.Failure(
          "This file has not finished uploading from the phone that captured it yet",
          isRetryable = false,
        )
      }
      if (!connectivityMonitor.isCurrentlyOnline()) {
        return@withContext DriveApiResult.Failure(
          "Connect to internet to download this document from Google Drive",
          isRetryable = true,
        )
      }

      val token =
        when (val t = authManager.fetchAccessTokenSilently()) {
          is DriveTokenResult.Success -> {
            needsConsent.value = false
            t.accessToken
          }
          DriveTokenResult.NeedsConsent -> {
            needsConsent.value = true
            return@withContext DriveApiResult.Failure(
              "Authorize Google Drive first to open shared documents",
              isAuthError = true,
              isRetryable = false,
            )
          }
          is DriveTokenResult.Error -> return@withContext DriveApiResult.Failure(t.message)
        }

      val dest = fileStore.cacheFileFor(driveFileId, mimeType, displayName)
      val dl = apiClient.downloadFile(token, driveFileId, dest, expectedSizeBytes)
      if (dl is DriveApiResult.Success) {
        fileStore.trimCacheIfNeeded()
        when (source) {
          SharedDocumentSource.BILL_ATTACHMENT ->
            billDao.updateLocalCachePath(attachmentId, dl.data.absolutePath, cleaned = true)
          SharedDocumentSource.CUSTOMER_ATTACHMENT ->
            customerAttachmentDao.updateLocalCachePath(attachmentId, dl.data.absolutePath, cleaned = true)
        }
        cacheRefreshTick.value++
      } else if (dl is DriveApiResult.Failure && dl.isAuthError) {
        needsConsent.value = true
      }
      dl
    }

  fun clearTemporaryCache(): Long {
    val freed = fileStore.clearTemporaryCache()
    cacheRefreshTick.value++
    return freed
  }

  private sealed interface UploadItemOutcome {
    data object UPLOADED : UploadItemOutcome

    data object SKIPPED_NO_LOCAL_FILE : UploadItemOutcome

    data class Failed(val message: String) : UploadItemOutcome
  }
}

data class QueueRunOutcome(
  val uploadedCount: Int,
  val failedCount: Int,
  val skippedCount: Int,
  val message: String,
  val shouldRetry: Boolean,
)
