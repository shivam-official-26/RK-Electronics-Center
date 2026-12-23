package com.example.data.repository

import com.example.data.local.dao.DashboardCountsDao
import com.example.data.local.dao.ShopSettingsDao
import com.example.data.local.entity.ShopSettingsEntity
import com.example.data.model.DashboardSummary
import com.example.data.model.ShopSettings
import com.example.data.model.ThemeMode
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

interface ShopRepository {
  val settings: Flow<ShopSettings>
  val dashboardSummary: Flow<DashboardSummary>

  suspend fun ensureInitialized()

  suspend fun saveSettings(updated: ShopSettings)
}

class OfflineFirstShopRepository(
  private val settingsDao: ShopSettingsDao,
  private val dashboardCountsDao: DashboardCountsDao,
) : ShopRepository {

  override val settings: Flow<ShopSettings> =
    settingsDao
      .observeSettings()
      .onStart { ensureInitialized() }
      .map { entity -> entity?.toDomain() ?: ShopSettings() }

  override val dashboardSummary: Flow<DashboardSummary> =
    combine(
      combine(
        dashboardCountsDao.observeProductCount(),
        dashboardCountsDao.observeCategoryCount(),
        dashboardCountsDao.observeCustomerCount(),
        dashboardCountsDao.observeStockMovementCount(),
      ) { products, categories, customers, movements ->
        CoreCounts(products, categories, customers, movements)
      },
      combine(
        dashboardCountsDao.observePurchaseCount(),
        dashboardCountsDao.observeSaleCount(),
        dashboardCountsDao.observeCompletedQuickSaleCount(),
        dashboardCountsDao.observeUdhaarEntryCount(),
      ) { purchases, sales, quickSales, udhaarEntries ->
        TransactionCounts(purchases, sales, quickSales, udhaarEntries)
      },
      combine(
        dashboardCountsDao.observeLowStockCount(),
        dashboardCountsDao.observeOutOfStockCount(),
      ) { lowStock, outOfStock ->
        lowStock to outOfStock
      },
      combine(
        dashboardCountsDao.observeTotalSalesPaise(),
        dashboardCountsDao.observeCompletedQuickSalesPaise(),
        dashboardCountsDao.observeTotalUdhaarDuePaise(),
      ) { salesPaise, quickSalesPaise, udhaarPaise ->
        MoneyTotals(salesPaise, quickSalesPaise, udhaarPaise)
      },
    ) { core, tx, alerts, money ->
      DashboardSummary(
        productCount = core.products,
        categoryCount = core.categories,
        customerCount = core.customers,
        stockMovementCount = core.movements,
        purchaseCount = tx.purchases,
        saleCount = tx.sales,
        completedQuickSaleCount = tx.quickSales,
        udhaarEntryCount = tx.udhaarEntries,
        lowStockCount = alerts.first,
        outOfStockCount = alerts.second,
        totalSalesPaise = money.salesPaise,
        completedQuickSalesPaise = money.quickSalesPaise,
        totalUdhaarDuePaise = money.udhaarPaise,
      )
    }

  override suspend fun ensureInitialized() {
    val existing = settingsDao.getSettingsOnce()
    if (existing == null) {
      settingsDao.upsertSettings(
        ShopSettingsEntity(
          id = ShopSettingsEntity.SINGLETON_ID,
          deviceId = generateDeviceId(),
        )
      )
    }
  }

  override suspend fun saveSettings(updated: ShopSettings) {
    val existingDeviceId =
      settingsDao.getSettingsOnce()?.deviceId?.ifBlank { null }
        ?: updated.deviceId.ifBlank { generateDeviceId() }

    settingsDao.upsertSettings(
      ShopSettingsEntity(
        id = ShopSettingsEntity.SINGLETON_ID,
        shopName = updated.shopName.trim(),
        ownerName = updated.ownerName.trim(),
        phoneNumber = updated.phoneNumber.trim(),
        gstin = updated.gstin.trim().uppercase(),
        streetAddress = updated.streetAddress.trim(),
        cityState = updated.cityState.trim(),
        lowStockThreshold = updated.lowStockThreshold.coerceAtLeast(0),
        currencyCode = "INR",
        currencySymbol = "₹",
        deviceLabel = updated.deviceLabel.trim().ifEmpty { "Admin Phone 1" },
        deviceId = existingDeviceId,
        themeMode = updated.themeMode.storageValue,
        updatedAt = System.currentTimeMillis(),
      )
    )
  }

  private fun generateDeviceId(): String {
    return "rk-${UUID.randomUUID().toString().take(8)}"
  }

  private fun ShopSettingsEntity.toDomain(): ShopSettings =
    ShopSettings(
      shopName = shopName,
      ownerName = ownerName,
      phoneNumber = phoneNumber,
      gstin = gstin,
      streetAddress = streetAddress,
      cityState = cityState,
      lowStockThreshold = lowStockThreshold,
      currencyCode = currencyCode,
      currencySymbol = currencySymbol,
      deviceLabel = deviceLabel,
      deviceId = deviceId,
      themeMode = ThemeMode.fromStorageValue(themeMode),
      updatedAt = updatedAt,
    )

  private data class CoreCounts(
    val products: Int,
    val categories: Int,
    val customers: Int,
    val movements: Int,
  )

  private data class TransactionCounts(
    val purchases: Int,
    val sales: Int,
    val quickSales: Int,
    val udhaarEntries: Int,
  )

  private data class MoneyTotals(
    val salesPaise: Long,
    val quickSalesPaise: Long,
    val udhaarPaise: Long,
  )
}
