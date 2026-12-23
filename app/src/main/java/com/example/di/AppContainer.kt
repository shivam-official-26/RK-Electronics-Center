package com.example.di

import android.content.Context
import com.example.R
import com.example.data.local.AppDatabase
import com.example.data.local.CustomerAttachmentStore
import com.example.data.local.ProductImageStore
import com.example.data.local.PurchaseBillStore
import com.example.data.export.LocalBackupManager
import com.example.data.repository.CatalogRepository
import com.example.data.repository.CustomerUdhaarRepository
import com.example.data.repository.InventoryRepository
import com.example.data.repository.OfflineFirstCatalogRepository
import com.example.data.repository.OfflineFirstCustomerUdhaarRepository
import com.example.data.repository.OfflineFirstInventoryRepository
import com.example.data.repository.OfflineFirstPurchaseSupplierRepository
import com.example.data.repository.OfflineFirstReportsRepository
import com.example.data.repository.OfflineFirstShopRepository
import com.example.data.repository.PurchaseSupplierRepository
import com.example.data.repository.ReportsRepository
import com.example.data.repository.ShopRepository
import com.example.data.sync.ConnectivityMonitor
import com.example.data.sync.FirestoreSyncEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Lightweight manual dependency injection container scoped to the application lifecycle.
 * Keeps ViewModels testable without heavy DI framework overhead.
 */
class AppContainer(context: Context) {
  private val appContext: Context = context.applicationContext
  private val database: AppDatabase = AppDatabase.getInstance(appContext)

  val productImageStore: ProductImageStore = ProductImageStore(appContext)
  val customerAttachmentStore: CustomerAttachmentStore = CustomerAttachmentStore(appContext)
  val purchaseBillStore: PurchaseBillStore = PurchaseBillStore(appContext)

  val shopRepository: ShopRepository =
    OfflineFirstShopRepository(
      settingsDao = database.shopSettingsDao(),
      dashboardCountsDao = database.dashboardCountsDao(),
    )

  val catalogRepository: CatalogRepository =
    OfflineFirstCatalogRepository(
      categoryDao = database.categoryDao(),
      productDao = database.productDao(),
      settingsDao = database.shopSettingsDao(),
    )

  val inventoryRepository: InventoryRepository =
    OfflineFirstInventoryRepository(
      productDao = database.productDao(),
      quickSaleDao = database.quickSaleDao(),
      settingsDao = database.shopSettingsDao(),
    )

  val customerUdhaarRepository: CustomerUdhaarRepository =
    OfflineFirstCustomerUdhaarRepository(
      customerDao = database.customerDao(),
      udhaarDao = database.udhaarDao(),
      attachmentDao = database.customerAttachmentDao(),
      productDao = database.productDao(),
      settingsDao = database.shopSettingsDao(),
    )

  val purchaseSupplierRepository: PurchaseSupplierRepository =
    OfflineFirstPurchaseSupplierRepository(
      supplierDao = database.supplierDao(),
      purchaseDao = database.purchaseDao(),
      paymentDao = database.supplierPaymentDao(),
      billDao = database.billAttachmentDao(),
      productDao = database.productDao(),
      settingsDao = database.shopSettingsDao(),
    )

  val reportsRepository: ReportsRepository =
    OfflineFirstReportsRepository(
      categoryDao = database.categoryDao(),
      productDao = database.productDao(),
      quickSaleDao = database.quickSaleDao(),
      customerDao = database.customerDao(),
      udhaarDao = database.udhaarDao(),
      supplierDao = database.supplierDao(),
      purchaseDao = database.purchaseDao(),
      supplierPaymentDao = database.supplierPaymentDao(),
      reportsDao = database.reportsDao(),
    )

  val backupManager: LocalBackupManager by lazy { LocalBackupManager(database) }

  val connectivityMonitor: ConnectivityMonitor by lazy { ConnectivityMonitor(appContext) }

  /**
   * Lazily initialized so local Room Robolectric tests do not require a live FirebaseApp.
   * Always binds to the named applet Firestore database ID.
   */
  val syncEngine: FirestoreSyncEngine by lazy {
    val dbId = appContext.getString(R.string.firestore_database_id)
    val firestore = FirebaseFirestore.getInstance(dbId)
    FirestoreSyncEngine(
      firestore = firestore,
      auth = Firebase.auth,
      syncDao = database.syncDao(),
      outboxDao = database.syncOutboxDao(),
      settingsDao = database.shopSettingsDao(),
      connectivityMonitor = connectivityMonitor,
    )
  }
}
