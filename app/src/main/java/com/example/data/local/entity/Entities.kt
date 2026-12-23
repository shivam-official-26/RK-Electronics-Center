package com.example.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.local.SyncMetadata

@Entity(tableName = "shop_settings")
data class ShopSettingsEntity(
  @PrimaryKey val id: Int = SINGLETON_ID,
  @ColumnInfo(name = "shop_name") val shopName: String = "RK Electronics Center",
  @ColumnInfo(name = "owner_name") val ownerName: String = "",
  @ColumnInfo(name = "phone_number") val phoneNumber: String = "",
  @ColumnInfo(name = "gstin") val gstin: String = "",
  @ColumnInfo(name = "street_address") val streetAddress: String = "",
  @ColumnInfo(name = "city_state") val cityState: String = "",
  @ColumnInfo(name = "low_stock_threshold") val lowStockThreshold: Int = 5,
  @ColumnInfo(name = "currency_code") val currencyCode: String = "INR",
  @ColumnInfo(name = "currency_symbol") val currencySymbol: String = "₹",
  @ColumnInfo(name = "device_label") val deviceLabel: String = "Admin Phone 1",
  @ColumnInfo(name = "device_id") val deviceId: String,
  @ColumnInfo(name = "theme_mode") val themeMode: String = "SYSTEM",
  @ColumnInfo(name = "updated_at") val updatedAt: Long = System.currentTimeMillis(),
) {
  companion object {
    const val SINGLETON_ID = 1
  }
}

@Entity(tableName = "categories")
data class CategoryEntity(
  @PrimaryKey val id: String,
  val name: String,
  val description: String = "",
  @ColumnInfo(name = "is_archived") val isArchived: Boolean = false,
  @ColumnInfo(name = "archived_at") val archivedAt: Long? = null,
  @Embedded val sync: SyncMetadata = SyncMetadata(),
)

@Entity(tableName = "products")
data class ProductEntity(
  @PrimaryKey val id: String,
  val sku: String = "",
  val barcode: String = "",
  @ColumnInfo(name = "manufacturer_part_number") val manufacturerPartNumber: String = "",
  val name: String,
  val brand: String = "",
  val model: String = "",
  val description: String = "",
  @ColumnInfo(name = "category_id") val categoryId: String? = null,
  val unit: String = "PCS",
  @ColumnInfo(name = "purchase_price_paise") val purchasePricePaise: Long = 0L,
  @ColumnInfo(name = "wholesale_price_paise") val wholesalePricePaise: Long = 0L,
  @ColumnInfo(name = "selling_price_paise") val sellingPricePaise: Long = 0L,
  @ColumnInfo(name = "mrp_paise") val mrpPaise: Long? = null,
  @ColumnInfo(name = "gst_rate_percent") val gstRatePercent: Int = 18,
  @ColumnInfo(name = "stock_tracking_mode") val stockTrackingMode: String = "TRACKED",
  @ColumnInfo(name = "stock_quantity") val stockQuantity: Int = 0,
  @ColumnInfo(name = "opening_stock") val openingStock: Int = 0,
  @ColumnInfo(name = "reorder_level") val reorderLevel: Int = 5,
  @ColumnInfo(name = "supplier_name") val supplierName: String = "",
  val aliases: String = "",
  val notes: String = "",
  @ColumnInfo(name = "image_path") val imagePath: String? = null,
  @ColumnInfo(name = "is_archived") val isArchived: Boolean = false,
  @ColumnInfo(name = "archived_at") val archivedAt: Long? = null,
  @Embedded val sync: SyncMetadata = SyncMetadata(),
)

@Entity(tableName = "purchase_price_history")
data class PurchasePriceHistoryEntity(
  @PrimaryKey val id: String,
  @ColumnInfo(name = "product_id") val productId: String,
  @ColumnInfo(name = "price_paise") val pricePaise: Long,
  @ColumnInfo(name = "supplier_name") val supplierName: String = "",
  val note: String = "",
  @ColumnInfo(name = "recorded_at") val recordedAt: Long = System.currentTimeMillis(),
  @Embedded val sync: SyncMetadata = SyncMetadata(),
)

@Entity(tableName = "customers")
data class CustomerEntity(
  @PrimaryKey val id: String,
  val name: String,
  val phone: String = "",
  val address: String = "",
  val gstin: String = "",
  @ColumnInfo(name = "customer_type") val customerType: String = "RETAIL",
  val notes: String = "",
  @ColumnInfo(name = "opening_balance_paise") val openingBalancePaise: Long = 0L,
  @ColumnInfo(name = "udhaar_balance_paise") val udhaarBalancePaise: Long = 0L,
  @ColumnInfo(name = "is_archived") val isArchived: Boolean = false,
  @ColumnInfo(name = "archived_at") val archivedAt: Long? = null,
  @Embedded val sync: SyncMetadata = SyncMetadata(),
)

@Entity(tableName = "stock_movements")
data class StockMovementEntity(
  @PrimaryKey val id: String,
  @ColumnInfo(name = "product_id") val productId: String,
  @ColumnInfo(name = "movement_type") val movementType: String,
  @ColumnInfo(name = "quantity_delta") val quantityDelta: Int,
  @ColumnInfo(name = "previous_quantity") val previousQuantity: Int? = null,
  @ColumnInfo(name = "counted_quantity") val countedQuantity: Int? = null,
  @ColumnInfo(name = "reference_id") val referenceId: String? = null,
  val note: String = "",
  @ColumnInfo(name = "recorded_at") val recordedAt: Long = System.currentTimeMillis(),
  @Embedded val sync: SyncMetadata = SyncMetadata(),
)

@Entity(tableName = "quick_sales")
data class QuickSaleEntity(
  @PrimaryKey val id: String,
  @ColumnInfo(name = "transaction_code") val transactionCode: String,
  val status: String = "COMPLETED",
  @ColumnInfo(name = "total_amount_paise") val totalAmountPaise: Long = 0L,
  @ColumnInfo(name = "has_priced_items") val hasPricedItems: Boolean = false,
  @ColumnInfo(name = "item_count") val itemCount: Int = 0,
  @ColumnInfo(name = "total_quantity") val totalQuantity: Int = 0,
  val notes: String = "",
  @ColumnInfo(name = "recorded_at") val recordedAt: Long = System.currentTimeMillis(),
  @ColumnInfo(name = "audit_note") val auditNote: String = "",
  @ColumnInfo(name = "replaces_transaction_id") val replacesTransactionId: String? = null,
  @ColumnInfo(name = "replaced_by_transaction_id") val replacedByTransactionId: String? = null,
  @ColumnInfo(name = "undone_at") val undoneAt: Long? = null,
  @Embedded val sync: SyncMetadata = SyncMetadata(),
)

@Entity(tableName = "quick_sale_items")
data class QuickSaleItemEntity(
  @PrimaryKey val id: String,
  @ColumnInfo(name = "quick_sale_id") val quickSaleId: String,
  @ColumnInfo(name = "product_id") val productId: String,
  @ColumnInfo(name = "product_name_snapshot") val productNameSnapshot: String,
  @ColumnInfo(name = "product_unit_snapshot") val productUnitSnapshot: String,
  @ColumnInfo(name = "was_tracked") val wasTracked: Boolean,
  val quantity: Int,
  @ColumnInfo(name = "unit_price_paise") val unitPricePaise: Long? = null,
  @ColumnInfo(name = "line_total_paise") val lineTotalPaise: Long? = null,
  val note: String = "",
  @Embedded val sync: SyncMetadata = SyncMetadata(),
)

@Entity(tableName = "quick_sale_audit_logs")
data class QuickSaleAuditLogEntity(
  @PrimaryKey val id: String,
  @ColumnInfo(name = "quick_sale_id") val quickSaleId: String,
  val action: String,
  val summary: String,
  val reason: String = "",
  @ColumnInfo(name = "recorded_at") val recordedAt: Long = System.currentTimeMillis(),
  @Embedded val sync: SyncMetadata = SyncMetadata(),
)

@Entity(tableName = "suppliers")
data class SupplierEntity(
  @PrimaryKey val id: String,
  val name: String,
  @ColumnInfo(name = "contact_person") val contactPerson: String = "",
  val phone: String = "",
  val email: String = "",
  val gstin: String = "",
  val address: String = "",
  @ColumnInfo(name = "city_state") val cityState: String = "",
  val notes: String = "",
  /** Positive = shop owes supplier; negative = advance paid to supplier. Locked after creation. */
  @ColumnInfo(name = "opening_balance_paise") val openingBalancePaise: Long = 0L,
  @ColumnInfo(name = "is_archived") val isArchived: Boolean = false,
  @ColumnInfo(name = "archived_at") val archivedAt: Long? = null,
  @Embedded val sync: SyncMetadata = SyncMetadata(),
)

@Entity(tableName = "purchases")
data class PurchaseEntity(
  @PrimaryKey val id: String,
  @ColumnInfo(name = "supplier_id") val supplierId: String? = null,
  @ColumnInfo(name = "supplier_name") val supplierName: String,
  @ColumnInfo(name = "invoice_number") val invoiceNumber: String = "",
  /** DRAFT, CONFIRMED, or CANCELLED. Only CONFIRMED adds tracked stock and affects supplier balance. */
  val status: String = "DRAFT",
  @ColumnInfo(name = "subtotal_paise") val subtotalPaise: Long = 0L,
  @ColumnInfo(name = "item_discounts_paise") val itemDiscountsPaise: Long = 0L,
  @ColumnInfo(name = "overall_discount_paise") val overallDiscountPaise: Long = 0L,
  @ColumnInfo(name = "tax_amount_paise") val taxAmountPaise: Long = 0L,
  @ColumnInfo(name = "bill_tax_override_paise") val billTaxOverridePaise: Long? = null,
  @ColumnInfo(name = "extra_charges_paise") val extraChargesPaise: Long = 0L,
  @ColumnInfo(name = "extra_charges_note") val extraChargesNote: String = "",
  @ColumnInfo(name = "total_amount_paise") val totalAmountPaise: Long = 0L,
  val notes: String = "",
  @ColumnInfo(name = "purchased_at") val purchasedAt: Long = System.currentTimeMillis(),
  @ColumnInfo(name = "confirmed_at") val confirmedAt: Long? = null,
  @ColumnInfo(name = "cancelled_at") val cancelledAt: Long? = null,
  @ColumnInfo(name = "cancel_reason") val cancelReason: String = "",
  @Embedded val sync: SyncMetadata = SyncMetadata(),
)

@Entity(tableName = "purchase_items")
data class PurchaseItemEntity(
  @PrimaryKey val id: String,
  @ColumnInfo(name = "purchase_id") val purchaseId: String,
  @ColumnInfo(name = "product_id") val productId: String,
  @ColumnInfo(name = "product_name_snapshot") val productNameSnapshot: String,
  @ColumnInfo(name = "product_unit_snapshot") val productUnitSnapshot: String,
  @ColumnInfo(name = "was_tracked") val wasTracked: Boolean,
  val quantity: Int,
  @ColumnInfo(name = "unit_rate_paise") val unitRatePaise: Long,
  @ColumnInfo(name = "discount_paise") val discountPaise: Long = 0L,
  @ColumnInfo(name = "tax_rate_percent") val taxRatePercent: Int = 0,
  @ColumnInfo(name = "tax_amount_paise") val taxAmountPaise: Long = 0L,
  @ColumnInfo(name = "line_total_paise") val lineTotalPaise: Long,
  val note: String = "",
  @Embedded val sync: SyncMetadata = SyncMetadata(),
)

@Entity(tableName = "supplier_payments")
data class SupplierPaymentEntity(
  @PrimaryKey val id: String,
  @ColumnInfo(name = "supplier_id") val supplierId: String,
  /** Optional: links payment to a specific purchase bill, or null for on-account payment. */
  @ColumnInfo(name = "purchase_id") val purchaseId: String? = null,
  /** PAYMENT (reduces payable) or REVERSAL (restores payable with mandatory reason). */
  @ColumnInfo(name = "entry_type") val entryType: String = "PAYMENT",
  @ColumnInfo(name = "amount_paise") val amountPaise: Long,
  @ColumnInfo(name = "payment_mode") val paymentMode: String = "CASH",
  @ColumnInfo(name = "reference_number") val referenceNumber: String = "",
  val note: String = "",
  val reason: String = "",
  @ColumnInfo(name = "reference_payment_id") val referencePaymentId: String? = null,
  @ColumnInfo(name = "is_reversed") val isReversed: Boolean = false,
  @ColumnInfo(name = "reversed_by_payment_id") val reversedByPaymentId: String? = null,
  @ColumnInfo(name = "reversed_at") val reversedAt: Long? = null,
  @ColumnInfo(name = "paid_at") val paidAt: Long = System.currentTimeMillis(),
  @Embedded val sync: SyncMetadata = SyncMetadata(),
)

@Entity(tableName = "bill_attachments")
data class BillAttachmentEntity(
  @PrimaryKey val id: String,
  @ColumnInfo(name = "supplier_id") val supplierId: String? = null,
  /** Nullable: uploading a bill photo/PDF alone NEVER creates a purchase or alters stock/balances. */
  @ColumnInfo(name = "purchase_id") val purchaseId: String? = null,
  @ColumnInfo(name = "local_file_path") val localFilePath: String,
  @ColumnInfo(name = "display_name") val displayName: String,
  @ColumnInfo(name = "mime_type") val mimeType: String,
  /** IMAGE or PDF. */
  @ColumnInfo(name = "file_type") val fileType: String,
  @ColumnInfo(name = "file_size_bytes") val fileSizeBytes: Long = 0L,
  @ColumnInfo(name = "sha256_checksum") val sha256Checksum: String = "",
  /** GOOGLE_DRIVE (shared permanent storage) or legacy LOCAL. */
  @ColumnInfo(name = "storage_provider") val storageProvider: String = "GOOGLE_DRIVE",
  @ColumnInfo(name = "drive_file_id") val driveFileId: String? = null,
  @ColumnInfo(name = "drive_folder_id") val driveFolderId: String? = null,
  @ColumnInfo(name = "drive_web_view_link") val driveWebViewLink: String? = null,
  /** PENDING_UPLOAD, UPLOADING, UPLOADED, or FAILED. */
  @ColumnInfo(name = "drive_sync_status") val driveSyncStatus: String = "PENDING_UPLOAD",
  @ColumnInfo(name = "drive_uploaded_at") val driveUploadedAt: Long? = null,
  @ColumnInfo(name = "drive_uploaded_by_email") val driveUploadedByEmail: String = "",
  @ColumnInfo(name = "drive_upload_error") val driveUploadError: String = "",
  @ColumnInfo(name = "drive_upload_attempts") val driveUploadAttempts: Int = 0,
  @ColumnInfo(name = "local_cache_cleaned") val localCacheCleaned: Boolean = false,
  /** PURCHASE_BILL, CUSTOMER_BILL, SCANNED_DOCUMENT, or OTHER. */
  @ColumnInfo(name = "document_category") val documentCategory: String = "PURCHASE_BILL",
  @ColumnInfo(name = "is_verified") val isVerified: Boolean = false,
  @ColumnInfo(name = "verified_at") val verifiedAt: Long? = null,
  @ColumnInfo(name = "verification_note") val verificationNote: String = "",
  @ColumnInfo(name = "recorded_at") val recordedAt: Long = System.currentTimeMillis(),
  @Embedded val sync: SyncMetadata = SyncMetadata(),
)

@Entity(tableName = "sales")
data class SaleEntity(
  @PrimaryKey val id: String,
  @ColumnInfo(name = "customer_id") val customerId: String? = null,
  @ColumnInfo(name = "invoice_number") val invoiceNumber: String = "",
  @ColumnInfo(name = "total_amount_paise") val totalAmountPaise: Long = 0L,
  @ColumnInfo(name = "paid_amount_paise") val paidAmountPaise: Long = 0L,
  @ColumnInfo(name = "payment_mode") val paymentMode: String = "CASH",
  @ColumnInfo(name = "sold_at") val soldAt: Long = System.currentTimeMillis(),
  @Embedded val sync: SyncMetadata = SyncMetadata(),
)

@Entity(tableName = "udhaar_entries")
data class UdhaarEntryEntity(
  @PrimaryKey val id: String,
  @ColumnInfo(name = "customer_id") val customerId: String,
  /** DEBIT (RED - customer owes more) or CREDIT (GREEN - payment/credit received). */
  @ColumnInfo(name = "entry_type") val entryType: String,
  /**
   * MANUAL_DEBIT, PRODUCT_CREDIT_SALE, PAYMENT, REVERSAL, or ADJUSTMENT.
   */
  @ColumnInfo(name = "entry_kind") val entryKind: String = "MANUAL_DEBIT",
  @ColumnInfo(name = "amount_paise") val amountPaise: Long = 0L,
  /** Payment method for CREDIT payment entries: CASH, UPI, BANK, OTHER (nullable for debits). */
  @ColumnInfo(name = "payment_mode") val paymentMode: String? = null,
  @ColumnInfo(name = "reference_number") val referenceNumber: String = "",
  val note: String = "",
  /** Mandatory explanation for reversals and adjustments. */
  val reason: String = "",
  /** Points to the original entry ID when this row is a REVERSAL or ADJUSTMENT. */
  @ColumnInfo(name = "reference_entry_id") val referenceEntryId: String? = null,
  @ColumnInfo(name = "is_reversed") val isReversed: Boolean = false,
  @ColumnInfo(name = "reversed_by_entry_id") val reversedByEntryId: String? = null,
  @ColumnInfo(name = "reversed_at") val reversedAt: Long? = null,
  @ColumnInfo(name = "recorded_at") val recordedAt: Long = System.currentTimeMillis(),
  @Embedded val sync: SyncMetadata = SyncMetadata(),
)

@Entity(tableName = "udhaar_sale_items")
data class UdhaarSaleItemEntity(
  @PrimaryKey val id: String,
  @ColumnInfo(name = "udhaar_entry_id") val udhaarEntryId: String,
  @ColumnInfo(name = "customer_id") val customerId: String,
  @ColumnInfo(name = "product_id") val productId: String,
  @ColumnInfo(name = "product_name_snapshot") val productNameSnapshot: String,
  @ColumnInfo(name = "product_unit_snapshot") val productUnitSnapshot: String,
  @ColumnInfo(name = "was_tracked") val wasTracked: Boolean,
  val quantity: Int,
  @ColumnInfo(name = "unit_price_paise") val unitPricePaise: Long,
  @ColumnInfo(name = "line_total_paise") val lineTotalPaise: Long,
  val note: String = "",
  @Embedded val sync: SyncMetadata = SyncMetadata(),
)

@Entity(tableName = "customer_attachments")
data class CustomerAttachmentEntity(
  @PrimaryKey val id: String,
  @ColumnInfo(name = "customer_id") val customerId: String,
  /** Null for customer profile-level documents; non-null when tied to a specific ledger entry. */
  @ColumnInfo(name = "udhaar_entry_id") val udhaarEntryId: String? = null,
  @ColumnInfo(name = "file_path") val filePath: String,
  @ColumnInfo(name = "display_name") val displayName: String,
  @ColumnInfo(name = "mime_type") val mimeType: String,
  /** IMAGE or PDF. */
  @ColumnInfo(name = "file_type") val fileType: String,
  @ColumnInfo(name = "file_size_bytes") val fileSizeBytes: Long = 0L,
  @ColumnInfo(name = "sha256_checksum") val sha256Checksum: String = "",
  /** GOOGLE_DRIVE (shared permanent storage) or legacy LOCAL. */
  @ColumnInfo(name = "storage_provider") val storageProvider: String = "GOOGLE_DRIVE",
  @ColumnInfo(name = "drive_file_id") val driveFileId: String? = null,
  @ColumnInfo(name = "drive_folder_id") val driveFolderId: String? = null,
  @ColumnInfo(name = "drive_web_view_link") val driveWebViewLink: String? = null,
  /** PENDING_UPLOAD, UPLOADING, UPLOADED, or FAILED. */
  @ColumnInfo(name = "drive_sync_status") val driveSyncStatus: String = "PENDING_UPLOAD",
  @ColumnInfo(name = "drive_uploaded_at") val driveUploadedAt: Long? = null,
  @ColumnInfo(name = "drive_uploaded_by_email") val driveUploadedByEmail: String = "",
  @ColumnInfo(name = "drive_upload_error") val driveUploadError: String = "",
  @ColumnInfo(name = "drive_upload_attempts") val driveUploadAttempts: Int = 0,
  @ColumnInfo(name = "local_cache_cleaned") val localCacheCleaned: Boolean = false,
  val caption: String = "",
  @ColumnInfo(name = "recorded_at") val recordedAt: Long = System.currentTimeMillis(),
  @Embedded val sync: SyncMetadata = SyncMetadata(),
)
