package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.local.dao.BillAttachmentDao
import com.example.data.local.dao.CategoryDao
import com.example.data.local.dao.CustomerAttachmentDao
import com.example.data.local.dao.CustomerDao
import com.example.data.local.dao.DashboardCountsDao
import com.example.data.local.dao.ProductDao
import com.example.data.local.dao.PurchaseDao
import com.example.data.local.dao.QuickSaleDao
import com.example.data.local.dao.ReportsDao
import com.example.data.local.dao.ShopSettingsDao
import com.example.data.local.dao.SupplierDao
import com.example.data.local.dao.SupplierPaymentDao
import com.example.data.local.dao.SyncDao
import com.example.data.local.dao.SyncOutboxDao
import com.example.data.local.dao.UdhaarDao
import com.example.data.local.entity.BillAttachmentEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.CustomerAttachmentEntity
import com.example.data.local.entity.CustomerEntity
import com.example.data.local.entity.ProductEntity
import com.example.data.local.entity.PurchaseEntity
import com.example.data.local.entity.PurchaseItemEntity
import com.example.data.local.entity.PurchasePriceHistoryEntity
import com.example.data.local.entity.QuickSaleAuditLogEntity
import com.example.data.local.entity.QuickSaleEntity
import com.example.data.local.entity.QuickSaleItemEntity
import com.example.data.local.entity.SaleEntity
import com.example.data.local.entity.ShopSettingsEntity
import com.example.data.local.entity.StockMovementEntity
import com.example.data.local.entity.SupplierEntity
import com.example.data.local.entity.SupplierPaymentEntity
import com.example.data.local.entity.SyncConflictEntity
import com.example.data.local.entity.SyncEntityVersionEntity
import com.example.data.local.entity.SyncFailureEntity
import com.example.data.local.entity.SyncMetaEntity
import com.example.data.local.entity.UdhaarEntryEntity
import com.example.data.local.entity.UdhaarSaleItemEntity

@Database(
  entities = [
    ShopSettingsEntity::class,
    CategoryEntity::class,
    ProductEntity::class,
    PurchasePriceHistoryEntity::class,
    CustomerEntity::class,
    StockMovementEntity::class,
    QuickSaleEntity::class,
    QuickSaleItemEntity::class,
    QuickSaleAuditLogEntity::class,
    SupplierEntity::class,
    PurchaseEntity::class,
    PurchaseItemEntity::class,
    SupplierPaymentEntity::class,
    BillAttachmentEntity::class,
    SaleEntity::class,
    UdhaarEntryEntity::class,
    UdhaarSaleItemEntity::class,
    CustomerAttachmentEntity::class,
    SyncMetaEntity::class,
    SyncEntityVersionEntity::class,
    SyncFailureEntity::class,
    SyncConflictEntity::class,
  ],
  version = 7,
  exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
  abstract fun shopSettingsDao(): ShopSettingsDao

  abstract fun categoryDao(): CategoryDao

  abstract fun productDao(): ProductDao

  abstract fun quickSaleDao(): QuickSaleDao

  abstract fun customerDao(): CustomerDao

  abstract fun udhaarDao(): UdhaarDao

  abstract fun customerAttachmentDao(): CustomerAttachmentDao

  abstract fun supplierDao(): SupplierDao

  abstract fun purchaseDao(): PurchaseDao

  abstract fun supplierPaymentDao(): SupplierPaymentDao

  abstract fun billAttachmentDao(): BillAttachmentDao

  abstract fun dashboardCountsDao(): DashboardCountsDao

  abstract fun syncDao(): SyncDao

  abstract fun syncOutboxDao(): SyncOutboxDao

  abstract fun reportsDao(): ReportsDao

  companion object {
    private const val DATABASE_NAME = "rk_electronics_center.db"

    val MIGRATION_1_2: Migration =
      object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            "ALTER TABLE categories ADD COLUMN is_archived INTEGER NOT NULL DEFAULT 0"
          )
          db.execSQL("ALTER TABLE categories ADD COLUMN archived_at INTEGER")

          db.execSQL("ALTER TABLE products ADD COLUMN barcode TEXT NOT NULL DEFAULT ''")
          db.execSQL(
            "ALTER TABLE products ADD COLUMN manufacturer_part_number TEXT NOT NULL DEFAULT ''"
          )
          db.execSQL("ALTER TABLE products ADD COLUMN brand TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE products ADD COLUMN model TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE products ADD COLUMN description TEXT NOT NULL DEFAULT ''")
          db.execSQL(
            "ALTER TABLE products ADD COLUMN wholesale_price_paise INTEGER NOT NULL DEFAULT 0"
          )
          db.execSQL("ALTER TABLE products ADD COLUMN mrp_paise INTEGER")
          db.execSQL("ALTER TABLE products ADD COLUMN opening_stock INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE products ADD COLUMN supplier_name TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE products ADD COLUMN aliases TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE products ADD COLUMN notes TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE products ADD COLUMN image_path TEXT")
          db.execSQL("ALTER TABLE products ADD COLUMN is_archived INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE products ADD COLUMN archived_at INTEGER")

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS purchase_price_history (
              id TEXT NOT NULL PRIMARY KEY,
              product_id TEXT NOT NULL,
              price_paise INTEGER NOT NULL,
              supplier_name TEXT NOT NULL DEFAULT '',
              note TEXT NOT NULL DEFAULT '',
              recorded_at INTEGER NOT NULL,
              created_at INTEGER NOT NULL,
              updated_at INTEGER NOT NULL,
              is_deleted INTEGER NOT NULL,
              sync_state TEXT NOT NULL,
              last_modified_device_id TEXT NOT NULL
            )
            """
              .trimIndent()
          )
        }
      }

    val MIGRATION_2_3: Migration =
      object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            "ALTER TABLE products ADD COLUMN stock_tracking_mode TEXT NOT NULL DEFAULT 'TRACKED'"
          )

          db.execSQL("ALTER TABLE stock_movements ADD COLUMN previous_quantity INTEGER")
          db.execSQL("ALTER TABLE stock_movements ADD COLUMN counted_quantity INTEGER")
          db.execSQL("ALTER TABLE stock_movements ADD COLUMN reference_id TEXT")
          db.execSQL(
            "ALTER TABLE stock_movements ADD COLUMN recorded_at INTEGER NOT NULL DEFAULT 0"
          )
          db.execSQL("UPDATE stock_movements SET recorded_at = created_at WHERE recorded_at = 0")

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS quick_sales (
              id TEXT NOT NULL PRIMARY KEY,
              transaction_code TEXT NOT NULL,
              status TEXT NOT NULL,
              total_amount_paise INTEGER NOT NULL,
              has_priced_items INTEGER NOT NULL,
              item_count INTEGER NOT NULL,
              total_quantity INTEGER NOT NULL,
              notes TEXT NOT NULL,
              recorded_at INTEGER NOT NULL,
              audit_note TEXT NOT NULL,
              replaces_transaction_id TEXT,
              replaced_by_transaction_id TEXT,
              undone_at INTEGER,
              created_at INTEGER NOT NULL,
              updated_at INTEGER NOT NULL,
              is_deleted INTEGER NOT NULL,
              sync_state TEXT NOT NULL,
              last_modified_device_id TEXT NOT NULL
            )
            """
              .trimIndent()
          )

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS quick_sale_items (
              id TEXT NOT NULL PRIMARY KEY,
              quick_sale_id TEXT NOT NULL,
              product_id TEXT NOT NULL,
              product_name_snapshot TEXT NOT NULL,
              product_unit_snapshot TEXT NOT NULL,
              was_tracked INTEGER NOT NULL,
              quantity INTEGER NOT NULL,
              unit_price_paise INTEGER,
              line_total_paise INTEGER,
              note TEXT NOT NULL,
              created_at INTEGER NOT NULL,
              updated_at INTEGER NOT NULL,
              is_deleted INTEGER NOT NULL,
              sync_state TEXT NOT NULL,
              last_modified_device_id TEXT NOT NULL
            )
            """
              .trimIndent()
          )

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS quick_sale_audit_logs (
              id TEXT NOT NULL PRIMARY KEY,
              quick_sale_id TEXT NOT NULL,
              action TEXT NOT NULL,
              summary TEXT NOT NULL,
              reason TEXT NOT NULL,
              recorded_at INTEGER NOT NULL,
              created_at INTEGER NOT NULL,
              updated_at INTEGER NOT NULL,
              is_deleted INTEGER NOT NULL,
              sync_state TEXT NOT NULL,
              last_modified_device_id TEXT NOT NULL
            )
            """
              .trimIndent()
          )
        }
      }

    val MIGRATION_3_4: Migration =
      object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE customers ADD COLUMN customer_type TEXT NOT NULL DEFAULT 'RETAIL'")
          db.execSQL("ALTER TABLE customers ADD COLUMN notes TEXT NOT NULL DEFAULT ''")
          db.execSQL(
            "ALTER TABLE customers ADD COLUMN opening_balance_paise INTEGER NOT NULL DEFAULT 0"
          )
          db.execSQL(
            "UPDATE customers SET opening_balance_paise = udhaar_balance_paise WHERE opening_balance_paise = 0"
          )
          db.execSQL("ALTER TABLE customers ADD COLUMN is_archived INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE customers ADD COLUMN archived_at INTEGER")

          db.execSQL(
            "ALTER TABLE udhaar_entries ADD COLUMN entry_kind TEXT NOT NULL DEFAULT 'MANUAL_DEBIT'"
          )
          db.execSQL(
            "UPDATE udhaar_entries SET entry_kind = CASE WHEN entry_type = 'CREDIT' THEN 'PAYMENT' ELSE 'MANUAL_DEBIT' END"
          )
          db.execSQL("ALTER TABLE udhaar_entries ADD COLUMN payment_mode TEXT")
          db.execSQL("ALTER TABLE udhaar_entries ADD COLUMN reference_number TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE udhaar_entries ADD COLUMN reason TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE udhaar_entries ADD COLUMN reference_entry_id TEXT")
          db.execSQL("ALTER TABLE udhaar_entries ADD COLUMN is_reversed INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE udhaar_entries ADD COLUMN reversed_by_entry_id TEXT")
          db.execSQL("ALTER TABLE udhaar_entries ADD COLUMN reversed_at INTEGER")

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS udhaar_sale_items (
              id TEXT NOT NULL PRIMARY KEY,
              udhaar_entry_id TEXT NOT NULL,
              customer_id TEXT NOT NULL,
              product_id TEXT NOT NULL,
              product_name_snapshot TEXT NOT NULL,
              product_unit_snapshot TEXT NOT NULL,
              was_tracked INTEGER NOT NULL,
              quantity INTEGER NOT NULL,
              unit_price_paise INTEGER NOT NULL,
              line_total_paise INTEGER NOT NULL,
              note TEXT NOT NULL,
              created_at INTEGER NOT NULL,
              updated_at INTEGER NOT NULL,
              is_deleted INTEGER NOT NULL,
              sync_state TEXT NOT NULL,
              last_modified_device_id TEXT NOT NULL
            )
            """
              .trimIndent()
          )

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS customer_attachments (
              id TEXT NOT NULL PRIMARY KEY,
              customer_id TEXT NOT NULL,
              udhaar_entry_id TEXT,
              file_path TEXT NOT NULL,
              display_name TEXT NOT NULL,
              mime_type TEXT NOT NULL,
              file_type TEXT NOT NULL,
              file_size_bytes INTEGER NOT NULL,
              caption TEXT NOT NULL,
              recorded_at INTEGER NOT NULL,
              created_at INTEGER NOT NULL,
              updated_at INTEGER NOT NULL,
              is_deleted INTEGER NOT NULL,
              sync_state TEXT NOT NULL,
              last_modified_device_id TEXT NOT NULL
            )
            """
              .trimIndent()
          )
        }
      }

    val MIGRATION_4_5: Migration =
      object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS suppliers (
              id TEXT NOT NULL PRIMARY KEY,
              name TEXT NOT NULL,
              contact_person TEXT NOT NULL,
              phone TEXT NOT NULL,
              email TEXT NOT NULL,
              gstin TEXT NOT NULL,
              address TEXT NOT NULL,
              city_state TEXT NOT NULL,
              notes TEXT NOT NULL,
              opening_balance_paise INTEGER NOT NULL,
              is_archived INTEGER NOT NULL,
              archived_at INTEGER,
              created_at INTEGER NOT NULL,
              updated_at INTEGER NOT NULL,
              is_deleted INTEGER NOT NULL,
              sync_state TEXT NOT NULL,
              last_modified_device_id TEXT NOT NULL
            )
            """
              .trimIndent()
          )

          db.execSQL("ALTER TABLE purchases ADD COLUMN supplier_id TEXT")
          db.execSQL("ALTER TABLE purchases ADD COLUMN status TEXT NOT NULL DEFAULT 'DRAFT'")
          db.execSQL("ALTER TABLE purchases ADD COLUMN subtotal_paise INTEGER NOT NULL DEFAULT 0")
          db.execSQL(
            "ALTER TABLE purchases ADD COLUMN item_discounts_paise INTEGER NOT NULL DEFAULT 0"
          )
          db.execSQL(
            "ALTER TABLE purchases ADD COLUMN overall_discount_paise INTEGER NOT NULL DEFAULT 0"
          )
          db.execSQL("ALTER TABLE purchases ADD COLUMN tax_amount_paise INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE purchases ADD COLUMN bill_tax_override_paise INTEGER")
          db.execSQL(
            "ALTER TABLE purchases ADD COLUMN extra_charges_paise INTEGER NOT NULL DEFAULT 0"
          )
          db.execSQL(
            "ALTER TABLE purchases ADD COLUMN extra_charges_note TEXT NOT NULL DEFAULT ''"
          )
          db.execSQL("ALTER TABLE purchases ADD COLUMN notes TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE purchases ADD COLUMN confirmed_at INTEGER")
          db.execSQL("ALTER TABLE purchases ADD COLUMN cancelled_at INTEGER")
          db.execSQL("ALTER TABLE purchases ADD COLUMN cancel_reason TEXT NOT NULL DEFAULT ''")

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS purchase_items (
              id TEXT NOT NULL PRIMARY KEY,
              purchase_id TEXT NOT NULL,
              product_id TEXT NOT NULL,
              product_name_snapshot TEXT NOT NULL,
              product_unit_snapshot TEXT NOT NULL,
              was_tracked INTEGER NOT NULL,
              quantity INTEGER NOT NULL,
              unit_rate_paise INTEGER NOT NULL,
              discount_paise INTEGER NOT NULL,
              tax_rate_percent INTEGER NOT NULL,
              tax_amount_paise INTEGER NOT NULL,
              line_total_paise INTEGER NOT NULL,
              note TEXT NOT NULL,
              created_at INTEGER NOT NULL,
              updated_at INTEGER NOT NULL,
              is_deleted INTEGER NOT NULL,
              sync_state TEXT NOT NULL,
              last_modified_device_id TEXT NOT NULL
            )
            """
              .trimIndent()
          )

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS supplier_payments (
              id TEXT NOT NULL PRIMARY KEY,
              supplier_id TEXT NOT NULL,
              purchase_id TEXT,
              entry_type TEXT NOT NULL,
              amount_paise INTEGER NOT NULL,
              payment_mode TEXT NOT NULL,
              reference_number TEXT NOT NULL,
              note TEXT NOT NULL,
              reason TEXT NOT NULL,
              reference_payment_id TEXT,
              is_reversed INTEGER NOT NULL,
              reversed_by_payment_id TEXT,
              reversed_at INTEGER,
              paid_at INTEGER NOT NULL,
              created_at INTEGER NOT NULL,
              updated_at INTEGER NOT NULL,
              is_deleted INTEGER NOT NULL,
              sync_state TEXT NOT NULL,
              last_modified_device_id TEXT NOT NULL
            )
            """
              .trimIndent()
          )

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS bill_attachments (
              id TEXT NOT NULL PRIMARY KEY,
              supplier_id TEXT,
              purchase_id TEXT,
              local_file_path TEXT NOT NULL,
              display_name TEXT NOT NULL,
              mime_type TEXT NOT NULL,
              file_type TEXT NOT NULL,
              file_size_bytes INTEGER NOT NULL,
              sha256_checksum TEXT NOT NULL,
              storage_provider TEXT NOT NULL,
              drive_file_id TEXT,
              drive_folder_id TEXT,
              drive_web_view_link TEXT,
              drive_sync_status TEXT NOT NULL,
              is_verified INTEGER NOT NULL,
              verified_at INTEGER,
              verification_note TEXT NOT NULL,
              recorded_at INTEGER NOT NULL,
              created_at INTEGER NOT NULL,
              updated_at INTEGER NOT NULL,
              is_deleted INTEGER NOT NULL,
              sync_state TEXT NOT NULL,
              last_modified_device_id TEXT NOT NULL
            )
            """
              .trimIndent()
          )
        }
      }

    val MIGRATION_5_6: Migration =
      object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS sync_meta (
              id INTEGER NOT NULL PRIMARY KEY,
              last_synced_at INTEGER,
              last_attempt_at INTEGER,
              last_error TEXT NOT NULL,
              co_admin_email TEXT NOT NULL,
              co_admin_name TEXT NOT NULL,
              owner_name TEXT NOT NULL
            )
            """
              .trimIndent()
          )
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS sync_entity_versions (
              entity_key TEXT NOT NULL PRIMARY KEY,
              record_type TEXT NOT NULL,
              record_id TEXT NOT NULL,
              synced_version INTEGER NOT NULL,
              last_remote_device_id TEXT NOT NULL,
              last_synced_at INTEGER NOT NULL
            )
            """
              .trimIndent()
          )
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS sync_failures (
              record_key TEXT NOT NULL PRIMARY KEY,
              record_type TEXT NOT NULL,
              record_id TEXT NOT NULL,
              record_label TEXT NOT NULL,
              is_immutable_event INTEGER NOT NULL,
              retry_count INTEGER NOT NULL,
              last_error TEXT NOT NULL,
              last_attempt_at INTEGER NOT NULL
            )
            """
              .trimIndent()
          )
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS sync_conflicts (
              id TEXT NOT NULL PRIMARY KEY,
              record_type TEXT NOT NULL,
              record_id TEXT NOT NULL,
              record_label TEXT NOT NULL,
              status TEXT NOT NULL,
              local_device_id TEXT NOT NULL,
              remote_device_id TEXT NOT NULL,
              local_updated_at INTEGER NOT NULL,
              remote_updated_at INTEGER NOT NULL,
              local_summary TEXT NOT NULL,
              remote_summary TEXT NOT NULL,
              local_payload_json TEXT NOT NULL,
              remote_payload_json TEXT NOT NULL,
              remote_version INTEGER NOT NULL,
              resolution_note TEXT NOT NULL,
              resolved_by_email TEXT NOT NULL,
              created_at INTEGER NOT NULL,
              resolved_at INTEGER
            )
            """
              .trimIndent()
          )
        }
      }

    val MIGRATION_6_7: Migration =
      object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE bill_attachments ADD COLUMN drive_uploaded_at INTEGER")
          db.execSQL("ALTER TABLE bill_attachments ADD COLUMN drive_uploaded_by_email TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE bill_attachments ADD COLUMN drive_upload_error TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE bill_attachments ADD COLUMN drive_upload_attempts INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE bill_attachments ADD COLUMN local_cache_cleaned INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE bill_attachments ADD COLUMN document_category TEXT NOT NULL DEFAULT 'PURCHASE_BILL'")
          // Existing un-uploaded local bills move to PENDING_UPLOAD (never falsely marked uploaded).
          db.execSQL(
            "UPDATE bill_attachments SET drive_sync_status = 'PENDING_UPLOAD', storage_provider = 'GOOGLE_DRIVE' WHERE drive_file_id IS NULL OR drive_file_id = ''"
          )

          db.execSQL("ALTER TABLE customer_attachments ADD COLUMN sha256_checksum TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE customer_attachments ADD COLUMN storage_provider TEXT NOT NULL DEFAULT 'GOOGLE_DRIVE'")
          db.execSQL("ALTER TABLE customer_attachments ADD COLUMN drive_file_id TEXT")
          db.execSQL("ALTER TABLE customer_attachments ADD COLUMN drive_folder_id TEXT")
          db.execSQL("ALTER TABLE customer_attachments ADD COLUMN drive_web_view_link TEXT")
          db.execSQL("ALTER TABLE customer_attachments ADD COLUMN drive_sync_status TEXT NOT NULL DEFAULT 'PENDING_UPLOAD'")
          db.execSQL("ALTER TABLE customer_attachments ADD COLUMN drive_uploaded_at INTEGER")
          db.execSQL("ALTER TABLE customer_attachments ADD COLUMN drive_uploaded_by_email TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE customer_attachments ADD COLUMN drive_upload_error TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE customer_attachments ADD COLUMN drive_upload_attempts INTEGER NOT NULL DEFAULT 0")
          db.execSQL("ALTER TABLE customer_attachments ADD COLUMN local_cache_cleaned INTEGER NOT NULL DEFAULT 0")

          db.execSQL("ALTER TABLE sync_meta ADD COLUMN drive_root_folder_id TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE sync_meta ADD COLUMN drive_purchase_folder_id TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE sync_meta ADD COLUMN drive_customer_folder_id TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE sync_meta ADD COLUMN drive_scanned_folder_id TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE sync_meta ADD COLUMN drive_shared_with_email TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE sync_meta ADD COLUMN drive_connected_email TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE sync_meta ADD COLUMN drive_last_error TEXT NOT NULL DEFAULT ''")
          db.execSQL("ALTER TABLE sync_meta ADD COLUMN drive_authorized INTEGER NOT NULL DEFAULT 0")
        }
      }

    @Volatile private var instance: AppDatabase? = null

    fun getInstance(context: Context): AppDatabase {
      return instance
        ?: synchronized(this) {
          instance
            ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                DATABASE_NAME,
              )
              .addMigrations(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
              )
              .build()
              .also { instance = it }
        }
    }
  }
}
