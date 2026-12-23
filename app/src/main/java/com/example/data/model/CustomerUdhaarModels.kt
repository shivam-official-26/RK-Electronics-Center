package com.example.data.model

enum class CustomerType(val storageValue: String, val label: String) {
  RETAIL("RETAIL", "Retail"),
  WHOLESALE("WHOLESALE", "Wholesale"),
  TECHNICIAN("TECHNICIAN", "Technician / Electrician"),
  CONTRACTOR("CONTRACTOR", "Contractor"),
  DEALER("DEALER", "Shop / Dealer"),
  OTHER("OTHER", "Other");

  companion object {
    fun fromStorageValue(value: String): CustomerType {
      return entries.firstOrNull { it.storageValue.equals(value, ignoreCase = true) } ?: RETAIL
    }
  }
}

enum class LedgerEntryType(val storageValue: String, val label: String) {
  DEBIT("DEBIT", "Debit"),
  CREDIT("CREDIT", "Credit");

  companion object {
    fun fromStorageValue(value: String): LedgerEntryType {
      return if (value.equals("CREDIT", ignoreCase = true)) CREDIT else DEBIT
    }
  }
}

enum class LedgerEntryKind(val storageValue: String, val label: String) {
  MANUAL_DEBIT("MANUAL_DEBIT", "Manual Debit"),
  PRODUCT_CREDIT_SALE("PRODUCT_CREDIT_SALE", "Credit Sale"),
  PAYMENT("PAYMENT", "Payment Received"),
  REVERSAL("REVERSAL", "Reversal"),
  ADJUSTMENT("ADJUSTMENT", "Adjustment");

  companion object {
    fun fromStorageValue(value: String): LedgerEntryKind {
      return entries.firstOrNull { it.storageValue.equals(value, ignoreCase = true) }
        ?: MANUAL_DEBIT
    }
  }
}

enum class PaymentMethod(val storageValue: String, val label: String) {
  CASH("CASH", "Cash"),
  UPI("UPI", "UPI"),
  BANK("BANK", "Bank Transfer"),
  OTHER("OTHER", "Other");

  companion object {
    fun fromStorageValue(value: String?): PaymentMethod? {
      if (value.isNullOrBlank()) return null
      return entries.firstOrNull { it.storageValue.equals(value, ignoreCase = true) } ?: OTHER
    }
  }
}

enum class AttachmentFileType(val storageValue: String, val label: String) {
  IMAGE("IMAGE", "Photo"),
  PDF("PDF", "PDF");

  companion object {
    fun fromStorageValue(value: String): AttachmentFileType {
      return if (value.equals("PDF", ignoreCase = true)) PDF else IMAGE
    }
  }
}

data class CustomerAttachment(
  val id: String,
  val customerId: String,
  val udhaarEntryId: String?,
  val filePath: String,
  val displayName: String,
  val mimeType: String,
  val fileType: AttachmentFileType,
  val fileSizeBytes: Long,
  val sha256Checksum: String = "",
  val storageProvider: BillStorageProvider = BillStorageProvider.GOOGLE_DRIVE,
  val driveFileId: String? = null,
  val driveFolderId: String? = null,
  val driveWebViewLink: String? = null,
  val driveSyncStatus: DriveSyncStatus = DriveSyncStatus.PENDING_UPLOAD,
  val driveUploadedAt: Long? = null,
  val driveUploadedByEmail: String = "",
  val driveUploadError: String = "",
  val driveUploadAttempts: Int = 0,
  val localCacheCleaned: Boolean = false,
  val caption: String,
  val recordedAt: Long,
  val syncState: String = "",
)

data class CustomerAttachmentDraft(
  val filePath: String,
  val displayName: String,
  val mimeType: String,
  val fileType: AttachmentFileType,
  val fileSizeBytes: Long = 0L,
  val sha256Checksum: String = "",
  val caption: String = "",
)

data class UdhaarSaleItem(
  val id: String,
  val udhaarEntryId: String,
  val customerId: String,
  val productId: String,
  val productNameSnapshot: String,
  val productUnitSnapshot: String,
  val wasTracked: Boolean,
  val quantity: Int,
  val unitPricePaise: Long,
  val lineTotalPaise: Long,
  val note: String,
)

data class UdhaarSaleItemDraft(
  val productId: String,
  val quantity: Int,
  val unitPricePaise: Long,
  val note: String = "",
)

data class LedgerEntry(
  val id: String,
  val customerId: String,
  val customerName: String = "",
  val entryType: LedgerEntryType,
  val entryKind: LedgerEntryKind,
  val amountPaise: Long,
  val runningBalanceAfterPaise: Long,
  val paymentMethod: PaymentMethod? = null,
  val referenceNumber: String = "",
  val note: String = "",
  val reason: String = "",
  val referenceEntryId: String? = null,
  val isReversed: Boolean = false,
  val reversedByEntryId: String? = null,
  val reversedAt: Long? = null,
  val recordedAt: Long = 0L,
  val items: List<UdhaarSaleItem> = emptyList(),
  val attachments: List<CustomerAttachment> = emptyList(),
  val syncState: String = "",
) {
  val isDebit: Boolean
    get() = entryType == LedgerEntryType.DEBIT

  val isCredit: Boolean
    get() = entryType == LedgerEntryType.CREDIT

  val canReverse: Boolean
    get() = !isReversed && entryKind != LedgerEntryKind.REVERSAL
}

data class CustomerSummary(
  val id: String,
  val name: String,
  val phone: String,
  val address: String,
  val customerType: CustomerType,
  val notes: String,
  /** Positive = customer owes shop (debit opening balance); negative = advance credit. */
  val openingBalancePaise: Long,
  val totalDebitsPaise: Long,
  val totalCreditsPaise: Long,
  /** Strictly computed: openingBalancePaise + totalDebitsPaise - totalCreditsPaise. */
  val outstandingPaise: Long,
  val entryCount: Int,
  val purchaseCount: Int,
  val paymentCount: Int,
  val attachmentCount: Int,
  val lastTransactionAt: Long?,
  val isArchived: Boolean,
  val archivedAt: Long? = null,
  val createdAt: Long = 0L,
  val updatedAt: Long = 0L,
  val syncState: String = "",
) {
  val hasDue: Boolean
    get() = outstandingPaise > 0L

  val hasAdvance: Boolean
    get() = outstandingPaise < 0L

  fun matchesSearchQuery(rawQuery: String): Boolean {
    val q = rawQuery.trim().lowercase()
    if (q.isEmpty()) return true
    return name.lowercase().contains(q) ||
      phone.lowercase().contains(q) ||
      address.lowercase().contains(q) ||
      customerType.label.lowercase().contains(q) ||
      notes.lowercase().contains(q)
  }
}

data class CustomerLedgerDetail(
  val customer: CustomerSummary,
  /** Entries ordered chronologically (oldest first) with running balance after each transaction. */
  val entriesChronological: List<LedgerEntry>,
  val attachments: List<CustomerAttachment>,
) {
  val entriesNewestFirst: List<LedgerEntry>
    get() = entriesChronological.asReversed()

  val purchaseEntries: List<LedgerEntry>
    get() =
      entriesChronological
        .filter {
          it.entryKind == LedgerEntryKind.PRODUCT_CREDIT_SALE ||
            it.entryKind == LedgerEntryKind.MANUAL_DEBIT
        }
        .asReversed()

  val paymentEntries: List<LedgerEntry>
    get() = entriesChronological.filter { it.entryKind == LedgerEntryKind.PAYMENT }.asReversed()
}

data class UdhaarOverviewStats(
  val totalReceivableDuePaise: Long = 0L,
  val totalDebitsPaise: Long = 0L,
  val totalCreditsPaise: Long = 0L,
  val customersWithDueCount: Int = 0,
  val activeCustomerCount: Int = 0,
  val totalEntriesCount: Int = 0,
)

data class CustomerDraft(
  val existingCustomerId: String? = null,
  val name: String,
  val phone: String,
  val address: String = "",
  val customerType: CustomerType = CustomerType.RETAIL,
  val notes: String = "",
  /** Used ONLY when creating a new customer; never silently overwrites an existing opening balance. */
  val openingBalancePaise: Long = 0L,
)

data class ManualDebitDraft(
  val customerId: String,
  val amountPaise: Long,
  val referenceNumber: String = "",
  val note: String = "",
  val recordedAt: Long = System.currentTimeMillis(),
  val attachments: List<CustomerAttachmentDraft> = emptyList(),
)

data class ProductCreditSaleDraft(
  val customerId: String,
  val items: List<UdhaarSaleItemDraft>,
  val referenceNumber: String = "",
  val note: String = "",
  val recordedAt: Long = System.currentTimeMillis(),
  /**
   * Financial ledger entries and stock movements stay strictly separate by default.
   * Only if explicitly enabled by the admin will separate StockMovement rows be appended for tracked items.
   */
  val alsoDeductTrackedStock: Boolean = false,
  val attachments: List<CustomerAttachmentDraft> = emptyList(),
)

data class PaymentDraft(
  val customerId: String,
  val amountPaise: Long,
  val paymentMethod: PaymentMethod = PaymentMethod.CASH,
  val referenceNumber: String = "",
  val note: String = "",
  val recordedAt: Long = System.currentTimeMillis(),
  val attachments: List<CustomerAttachmentDraft> = emptyList(),
)

data class LedgerAdjustmentDraft(
  val customerId: String,
  val entryType: LedgerEntryType,
  val amountPaise: Long,
  val reason: String,
  val referenceEntryId: String? = null,
  val note: String = "",
  val recordedAt: Long = System.currentTimeMillis(),
  val attachments: List<CustomerAttachmentDraft> = emptyList(),
)

enum class LedgerField {
  CUSTOMER_NAME,
  CUSTOMER_PHONE,
  OPENING_BALANCE,
  AMOUNT,
  ITEMS,
  REASON,
  PAYMENT_METHOD,
  ATTACHMENT,
  GENERAL,
}

sealed interface LedgerResult<out T> {
  data class Success<out T>(val data: T) : LedgerResult<T>

  data class ValidationError(val field: LedgerField, val message: String) : LedgerResult<Nothing>
}
