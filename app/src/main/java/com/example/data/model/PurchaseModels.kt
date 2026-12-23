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
  LOCAL("LOCAL", "Local On-Device"),
  GOOGLE_DRIVE("GOOGLE_DRIVE", "Google Drive (Free OAuth)");

  companion object {
    fun fromStorageValue(value: String): BillStorageProvider {
      return if (value.equals("GOOGLE_DRIVE", ignoreCase = true)) GOOGLE_DRIVE else LOCAL
    }
  }
}

enum class DriveSyncStatus(val storageValue: String, val label: String) {
  LOCAL_ONLY("LOCAL_ONLY", "Saved Locally"),
  PENDING_UPLOAD("PENDING_UPLOAD", "Queued for Drive"),
  SYNCED("SYNCED", "Synced to Drive"),
  FAILED("FAILED", "Upload Failed");

  companion object {
    fun fromStorageValue(value: String): DriveSyncStatus {
      return entries.firstOrNull { it.storageValue.equals(value, ignoreCase = true) }
        ?: LOCAL_ONLY
    }
  }
}

/**
 * Documents the planned zero-paid-billing Google Drive OAuth architecture for bill files.
 * Local internal storage is used as the active fallback until Android OAuth Client ID
 * (package name + SHA-1) is registered in Google Cloud Console for the shop's free Drive account.
 */
object GoogleDriveBillStoragePlan {
  const val OAUTH_SCOPE = "https://www.googleapis.com/auth/drive.file"
  const val ROOT_FOLDER_NAME = "RK Electronics Center"
  const val BILLS_SUBFOLDER_NAME = "Purchase Bills"
  const val ACTIVE_FALLBACK_LABEL = "Local On-Device Storage (Active Fallback)"
  const val PLAN_SUMMARY =
    "Uses least-privilege drive.file OAuth scope so bills upload to the shop's free Google Drive (15 GB included, zero Firebase Storage or paid billing). Room stores only drive_file_id, drive_web_view_link, and SHA-256 checksums for two-phone sharing."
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
