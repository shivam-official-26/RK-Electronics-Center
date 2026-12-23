package com.example.ui.navigation

import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.R
import com.example.data.model.ModuleType

object AppRoutes {
  const val DASHBOARD = "dashboard"
  const val MORE = "more"
  const val SETTINGS = "settings"
  const val SYNC_CENTER = "sync_center"
  const val SHARED_DOCUMENTS = "shared_documents"
  const val QUICK_STOCK_OUT = "quick_stock_out"

  const val PRODUCT_DETAIL = "product_detail/{productId}"
  const val PRODUCT_FORM_CREATE = "product_form"
  const val PRODUCT_FORM_EDIT = "product_form?productId={productId}"

  const val CUSTOMER_DETAIL = "customer_detail/{customerId}"
  const val CUSTOMER_FORM_CREATE = "customer_form"
  const val CUSTOMER_FORM_EDIT = "customer_form?customerId={customerId}"

  const val SUPPLIER_DETAIL = "supplier_detail/{supplierId}"
  const val SUPPLIER_FORM_CREATE = "supplier_form"
  const val SUPPLIER_FORM_EDIT = "supplier_form?supplierId={supplierId}"

  const val PURCHASE_DETAIL = "purchase_detail/{purchaseId}"
  const val PURCHASE_FORM_CREATE = "purchase_form"
  const val PURCHASE_FORM = "purchase_form?purchaseId={purchaseId}&supplierId={supplierId}&billId={billId}"

  fun routeFor(module: ModuleType): String = module.route

  fun productDetail(productId: String): String = "product_detail/${Uri.encode(productId)}"

  fun productFormEdit(productId: String): String = "product_form?productId=${Uri.encode(productId)}"

  fun customerDetail(customerId: String): String = "customer_detail/${Uri.encode(customerId)}"

  fun customerFormEdit(customerId: String): String =
    "customer_form?customerId=${Uri.encode(customerId)}"

  fun supplierDetail(supplierId: String): String = "supplier_detail/${Uri.encode(supplierId)}"

  fun supplierFormEdit(supplierId: String): String =
    "supplier_form?supplierId=${Uri.encode(supplierId)}"

  fun purchaseDetail(purchaseId: String): String = "purchase_detail/${Uri.encode(purchaseId)}"

  fun purchaseForm(
    purchaseId: String? = null,
    supplierId: String? = null,
    billId: String? = null,
  ): String {
    val params =
      buildList {
        if (!purchaseId.isNullOrBlank()) add("purchaseId=${Uri.encode(purchaseId)}")
        if (!supplierId.isNullOrBlank()) add("supplierId=${Uri.encode(supplierId)}")
        if (!billId.isNullOrBlank()) add("billId=${Uri.encode(billId)}")
      }
    return if (params.isEmpty()) PURCHASE_FORM_CREATE
    else "$PURCHASE_FORM_CREATE?${params.joinToString("&")}"
  }
}

data class TopLevelDestination(
  val route: String,
  @StringRes val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
)

val topLevelDestinations =
  listOf(
    TopLevelDestination(
      route = AppRoutes.DASHBOARD,
      labelRes = R.string.nav_dashboard,
      selectedIcon = Icons.Filled.Dashboard,
      unselectedIcon = Icons.Outlined.Dashboard,
      testTag = "nav_dashboard",
    ),
    TopLevelDestination(
      route = ModuleType.PRODUCTS.route,
      labelRes = R.string.nav_products,
      selectedIcon = Icons.Filled.Memory,
      unselectedIcon = Icons.Outlined.Memory,
      testTag = "nav_products",
    ),
    TopLevelDestination(
      route = ModuleType.SALES.route,
      labelRes = R.string.nav_sales,
      selectedIcon = Icons.AutoMirrored.Filled.ReceiptLong,
      unselectedIcon = Icons.AutoMirrored.Outlined.ReceiptLong,
      testTag = "nav_sales",
    ),
    TopLevelDestination(
      route = ModuleType.UDHAAR.route,
      labelRes = R.string.nav_udhaar,
      selectedIcon = Icons.Filled.AccountBalanceWallet,
      unselectedIcon = Icons.Outlined.AccountBalanceWallet,
      testTag = "nav_udhaar",
    ),
    TopLevelDestination(
      route = AppRoutes.MORE,
      labelRes = R.string.nav_more,
      selectedIcon = Icons.Filled.GridView,
      unselectedIcon = Icons.Outlined.GridView,
      testTag = "nav_more",
    ),
  )
