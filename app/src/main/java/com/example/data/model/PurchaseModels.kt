package com.example.data.model

enum class PurchaseStatus(val storageValue: String, val label: String) {
  DRAFT("DRAFT", "Draft"),
  CONFIRMED("CONFIRMED", "Confirmed"),
  CANCELLED("CANCELLED", "Cancelled");

  companion object {
    fun fromStorageValue(value: String): PurchaseStatus {
      return entries.firstOrNull { it.storageValue.equals(value, ignoreCase = true) } ?: DRAFT
    }
  }
}

enum class SupplierPaymentType(val storageValue: String, val label: String) {
  PAYMENT("PAYMENT", "Payment"),
  REVERSAL("REVERSAL", "Reversal");

  companion object {
    fun fromStorageValue(value: String): SupplierPaymentType {
      return if (value.equals("REVERSAL", ignoreCase = true)) REVERSAL else PAYMENT
    }
  }
}

enum class BillStorageProvider(val storageValue: String, val label: String) {
  LOCAL("LOCAL", "Temp Local Copy"),
  GOOGLE_DRIVE("GOOGLE_DRIVE", "Google Drive");

  companion object {
    fun fromStorageValue(value: String): BillStorageProvider {
      return if (value.equals("LOCAL", ignoreCase = true)) LOCAL else GOOGLE_DRIVE
    }
  }
}

enum class DriveSyncStatus(val storageValue: String, val label: String) {
  PENDING_UPLOAD("PENDING_UPLOAD", "Pending Upload"),
  UPLOADING("UPLOADING", "Uploading"),
  UPLOADED("UPLOADED", "Uploaded"),
  FAILED("FAILED", "Upload Failed");

  companion object {
    fun fromStorageValue(value: String): DriveSyncStatus {
      return when (value.uppercase()) {
        "UPLOADED", "SYNCED" -> UPLOADED
        "UPLOADING" -> UPLOADING
        "FAILED" -> FAILED
        "PENDING_UPLOAD", "LOCAL_ONLY" -> PENDING_UPLOAD
        else -> PENDING_UPLOAD
      }
    }
  }
}

enum class SharedDocumentCategory(val storageValue: String, val label: String) {
  PURCHASE_BILL("PURCHASE_BILL", "Purchase Bill"),
  CUSTOMER_BILL("CUSTOMER_BILL", "Customer Bill"),
  SCANNED_DOCUMENT("SCANNED_DOCUMENT", "Scanned Document"),
  OTHER("OTHER", "Other Document");

  companion object {
    fun fromStorageValue(value: String): SharedDocumentCategory {
      return entries.firstOrNull { it.storageValue.equals(value, ignoreCase = true) }
        ?: PURCHASE_BILL
    }
  }
}

/**
 * Shared Google Drive configuration for free-tier permanent document storage across both
 * authorized administrator phones (zero Firebase Storage or paid billing).
 */
object GoogleDriveBillStoragePlan {
  const val OAUTH_SCOPE = "https://www.googleapis.com/auth/drive"
  const val ROOT_FOLDER_NAME = "RK Electronics Center - Documents"
  const val BILLS_SUBFOLDER_NAME = "Purchase Bills"
  const val CUSTOMER_BILLS_SUBFOLDER_NAME = "Customer Bills"
  const val SCANNED_DOCS_SUBFOLDER_NAME = "Scanned Documents"
  const val MAX_LOCAL_CACHE_BYTES = 50L * 1024L * 1024L
  const val ACTIVE_FALLBACK_LABEL = "Shared Google Drive (15 GB Free Tier)"
  const val PLAN_SUMMARY =
    "Uploads all bill photos, JPGs, PDFs, and scanned documents to one shared Google Drive folder accessible by both approved admin phones. Local files are kept only while pending upload or as a clearable temporary preview cache."
}

data class SupplierSummary(
  val id: String,
  val name: String,
  val contactPerson: String,
  val phone: String,
  val email: String,
  val gstin: String,
  val address: String,
  val cityState: String,
  val notes: String,
  val openingBalancePaise: Long,
  val confirmedPurchasesPaise: Long,
  val totalPaidNetPaise: Long,
  /** Strictly computed: openingBalancePaise + confirmedPurchasesPaise - totalPaidNetPaise. */
  val outstandingPaise: Long,
  val confirmedPurchaseCount: Int,
  val draftPurchaseCount: Int,
  val paymentCount: Int,
  val billCount: Int,
  val isArchived: Boolean,
  val archivedAt: Long? = null,
) {
  val hasPayable: Boolean
    get() = outstandingPaise > 0L

  val hasAdvance: Boolean
    get() = outstandingPaise < 0L

  fun matchesSearchQuery(rawQuery: String): Boolean {
    val q = rawQuery.trim().lowercase()
    if (q.isEmpty()) return true
    return name.lowercase().contains(q) ||
      contactPerson.lowercase().contains(q) ||
      phone.lowercase().contains(q) ||
      gstin.lowercase().contains(q) ||
      cityState.lowercase().contains(q) ||
      notes.lowercase().contains(q)
  }
}

data class PurchaseItem(
  val id: String,
  val purchaseId: String,
  val productId: String,
  val productNameSnapshot: String,
  val productUnitSnapshot: String,
  val wasTracked: Boolean,
  val quantity: Int,
  val unitRatePaise: Long,
  val discountPaise: Long,
  val taxRatePercent: Int,
  val taxAmountPaise: Long,
  val lineTotalPaise: Long,
  val note: String,
)

data class PurchaseItemDraft(
  val productId: String,
  val quantity: Int,
  val unitRatePaise: Long,
  val discountPaise: Long = 0L,
  val taxRatePercent: Int = 0,
  val note: String = "",
)

data class CalculatedPurchaseLine(
  val lineSubtotalPaise: Long,
  val lineDiscountPaise: Long,
  val lineTaxablePaise: Long,
  val lineTaxPaise: Long,
  val lineTotalPaise: Long,
)

data class CalculatedPurchaseTotals(
  val lines: List<CalculatedPurchaseLine>,
  val subtotalPaise: Long,
  val itemDiscountsPaise: Long,
  val overallDiscountPaise: Long,
  val taxableAmountPaise: Long,
  val taxAmountPaise: Long,
  val extraChargesPaise: Long,
  val totalAmountPaise: Long,
)

data class SupplierPayment(
  val id: String,
  val supplierId: String,
  val supplierName: String = "",
  val purchaseId: String?,
  val purchaseInvoiceRef: String = "",
  val entryType: SupplierPaymentType,
  val amountPaise: Long,
  val paymentMethod: PaymentMethod,
  val referenceNumber: String,
  val note: String,
  val reason: String,
  val referencePaymentId: String?,
  val isReversed: Boolean,
  val reversedByPaymentId: String?,
  val reversedAt: Long?,
  val paidAt: Long,
) {
  val canReverse: Boolean
    get() = !isReversed && entryType == SupplierPaymentType.PAYMENT
}

data class BillAttachment(
  val id: String,
  val supplierId: String?,
  val supplierName: String = "",
  val purchaseId: String?,
  val purchaseInvoiceRef: String = "",
  val localFilePath: String,
  val displayName: String,
  val mimeType: String,
  val fileType: AttachmentFileType,
  val fileSizeBytes: Long,
  val sha256Checksum: String,
  val storageProvider: BillStorageProvider,
  val driveFileId: String?,
  val driveFolderId: String?,
  val driveWebViewLink: String?,
  val driveSyncStatus: DriveSyncStatus,
  val driveUploadedAt: Long? = null,
  val driveUploadedByEmail: String = "",
  val driveUploadError: String = "",
  val driveUploadAttempts: Int = 0,
  val localCacheCleaned: Boolean = false,
  val documentCategory: SharedDocumentCategory = SharedDocumentCategory.PURCHASE_BILL,
  val isVerified: Boolean,
  val verifiedAt: Long?,
  val verificationNote: String,
  val recordedAt: Long,
) {
  val isLinkedToPurchase: Boolean
    get() = !purchaseId.isNullOrBlank()
}

data class BillAttachmentDraft(
  val localFilePath: String,
  val displayName: String,
  val mimeType: String,
  val fileType: AttachmentFileType,
  val fileSizeBytes: Long = 0L,
  val sha256Checksum: String = "",
  val documentCategory: SharedDocumentCategory = SharedDocumentCategory.PURCHASE_BILL,
)

data class PurchaseSummary(
  val id: String,
  val supplierId: String?,
  val supplierName: String,
  val invoiceNumber: String,
  val status: PurchaseStatus,
  val subtotalPaise: Long,
  val itemDiscountsPaise: Long,
  val overallDiscountPaise: Long,
  val taxAmountPaise: Long,
  val billTaxOverridePaise: Long?,
  val extraChargesPaise: Long,
  val extraChargesNote: String,
  val totalAmountPaise: Long,
  val paidNetPaise: Long,
  val duePaise: Long,
  val itemCount: Int,
  val billCount: Int,
  val notes: String,
  val purchasedAt: Long,
  val confirmedAt: Long? = null,
  val cancelledAt: Long? = null,
  val cancelReason: String = "",
) {
  val isPaid: Boolean
    get() = status == PurchaseStatus.CONFIRMED && duePaise <= 0L

  val isPartiallyPaid: Boolean
    get() = status == PurchaseStatus.CONFIRMED && paidNetPaise > 0L && duePaise > 0L

  fun matchesSearchQuery(rawQuery: String): Boolean {
    val q = rawQuery.trim().lowercase()
    if (q.isEmpty()) return true
    return supplierName.lowercase().contains(q) ||
      invoiceNumber.lowercase().contains(q) ||
      notes.lowercase().contains(q)
  }
}

data class PurchaseDetail(
  val summary: PurchaseSummary,
  val items: List<PurchaseItem>,
  val payments: List<SupplierPayment>,
  val bills: List<BillAttachment>,
)

data class SupplierDetail(
  val summary: SupplierSummary,
  val purchases: List<PurchaseSummary>,
  val payments: List<SupplierPayment>,
  val bills: List<BillAttachment>,
)

data class PurchasesOverviewStats(
  val confirmedCount: Int = 0,
  val draftCount: Int = 0,
  val totalConfirmedPaise: Long = 0L,
  val totalPaidNetPaise: Long = 0L,
  val totalPayableDuePaise: Long = 0L,
  val unlinkedBillCount: Int = 0,
  val activeSupplierCount: Int = 0,
)

data class SupplierDraft(
  val existingSupplierId: String? = null,
  val name: String,
  val contactPerson: String = "",
  val phone: String = "",
  val email: String = "",
  val gstin: String = "",
  val address: String = "",
  val cityState: String = "",
  val notes: String = "",
  /** Used ONLY when creating a supplier; locked on edit. */
  val openingBalancePaise: Long = 0L,
)

data class PurchaseDraft(
  val existingPurchaseId: String? = null,
  val supplierId: String,
  val invoiceNumber: String = "",
  val items: List<PurchaseItemDraft>,
  val overallDiscountPaise: Long = 0L,
  val billTaxOverridePaise: Long? = null,
  val extraChargesPaise: Long = 0L,
  val extraChargesNote: String = "",
  val notes: String = "",
  val purchasedAt: Long = System.currentTimeMillis(),
  val confirmImmediately: Boolean = false,
  val newBills: List<BillAttachmentDraft> = emptyList(),
  val existingBillIdsToLink: List<String> = emptyList(),
)

data class SupplierPaymentDraft(
  val supplierId: String,
  val purchaseId: String? = null,
  val amountPaise: Long,
  val paymentMethod: PaymentMethod = PaymentMethod.CASH,
  val referenceNumber: String = "",
  val note: String = "",
  val paidAt: Long = System.currentTimeMillis(),
)

enum class PurchaseField {
  SUPPLIER_NAME,
  SUPPLIER_PHONE,
  PURCHASE_SUPPLIER,
  ITEMS,
  DISCOUNT,
  TAX,
  CHARGES,
  PAYMENT_AMOUNT,
  REASON,
  BILL,
  GENERAL,
}

sealed interface PurchaseResult<out T> {
  data class Success<out T>(val data: T) : PurchaseResult<T>

  data class ValidationError(val field: PurchaseField, val message: String) :
    PurchaseResult<Nothing>
}
