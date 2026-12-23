package com.example.data.drive

import com.example.data.model.AttachmentFileType
import com.example.data.model.DriveSyncStatus
import com.example.data.model.SharedDocumentCategory

data class DriveFolderConfig(
  val rootFolderId: String = "",
  val purchaseBillsFolderId: String = "",
  val customerBillsFolderId: String = "",
  val scannedDocsFolderId: String = "",
  val ownerEmail: String = "",
  val sharedWithEmail: String = "",
) {
  val isReady: Boolean
    get() =
      rootFolderId.isNotBlank() &&
        purchaseBillsFolderId.isNotBlank() &&
        customerBillsFolderId.isNotBlank() &&
        scannedDocsFolderId.isNotBlank()

  fun folderIdFor(category: SharedDocumentCategory): String =
    when (category) {
      SharedDocumentCategory.PURCHASE_BILL -> purchaseBillsFolderId.ifBlank { rootFolderId }
      SharedDocumentCategory.CUSTOMER_BILL -> customerBillsFolderId.ifBlank { rootFolderId }
      SharedDocumentCategory.SCANNED_DOCUMENT,
      SharedDocumentCategory.OTHER -> scannedDocsFolderId.ifBlank { rootFolderId }
    }
}

data class DriveUploadedFile(
  val fileId: String,
  val name: String,
  val mimeType: String,
  val sizeBytes: Long,
  val md5Checksum: String,
  val webViewLink: String?,
  val parentFolderId: String,
  val verified: Boolean,
)

data class DriveUploadQueueSummary(
  val pendingCount: Int = 0,
  val uploadingCount: Int = 0,
  val uploadedCount: Int = 0,
  val failedCount: Int = 0,
  val pendingBytes: Long = 0L,
  val cacheBytes: Long = 0L,
) {
  val totalCount: Int
    get() = pendingCount + uploadingCount + uploadedCount + failedCount

  val needsAttentionCount: Int
    get() = pendingCount + failedCount
}

data class DriveConnectionSnapshot(
  val isAuthorized: Boolean = false,
  val needsConsent: Boolean = false,
  val connectedEmail: String = "",
  val folderConfig: DriveFolderConfig = DriveFolderConfig(),
  val isProcessingQueue: Boolean = false,
  val lastError: String = "",
  val queue: DriveUploadQueueSummary = DriveUploadQueueSummary(),
)

enum class SharedDocumentSource {
  BILL_ATTACHMENT,
  CUSTOMER_ATTACHMENT,
}

data class SharedDocumentItem(
  val id: String,
  val source: SharedDocumentSource,
  val category: SharedDocumentCategory,
  val displayName: String,
  val mimeType: String,
  val fileType: AttachmentFileType,
  val fileSizeBytes: Long,
  val sha256Checksum: String,
  val localFilePath: String,
  val hasLocalFile: Boolean,
  val localCacheCleaned: Boolean,
  val driveFileId: String?,
  val driveFolderId: String?,
  val driveWebViewLink: String?,
  val status: DriveSyncStatus,
  val uploadedAt: Long?,
  val uploadedByEmail: String,
  val uploadError: String,
  val uploadAttempts: Int,
  val recordedAt: Long,
  val customerId: String? = null,
  val customerName: String = "",
  val supplierId: String? = null,
  val supplierName: String = "",
  val transactionId: String? = null,
  val transactionLabel: String = "",
  val captionOrNote: String = "",
  val isVerifiedBill: Boolean = false,
)

sealed interface DriveTokenResult {
  data class Success(val accessToken: String) : DriveTokenResult

  data object NeedsConsent : DriveTokenResult

  data class Error(val message: String) : DriveTokenResult
}

sealed interface DriveApiResult<out T> {
  data class Success<out T>(val data: T) : DriveApiResult<T>

  data class Failure(
    val message: String,
    val httpCode: Int? = null,
    val isAuthError: Boolean = false,
    val isRetryable: Boolean = true,
  ) : DriveApiResult<Nothing>
}
