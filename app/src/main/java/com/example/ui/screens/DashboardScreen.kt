package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.DashboardSummary
import com.example.data.model.EnhancedDashboardData
import com.example.data.model.LowStockPreviewItem
import com.example.data.model.ModuleAccent
import com.example.data.model.ModuleType
import com.example.data.model.RecentTransactionItem
import com.example.data.model.RecentTransactionType
import com.example.data.model.ShopSettings
import com.example.data.sync.SyncStatusSnapshot
import com.example.ui.components.MetricSummaryCard
import com.example.ui.components.ModuleGridCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.BannerDeepNavy
import com.example.ui.theme.BannerScrimEnd
import com.example.ui.theme.BannerTextPrimary
import com.example.ui.theme.BannerTextSecondary
import com.example.ui.util.formatIndianInteger
import com.example.ui.util.formatInrFromPaise
import com.example.ui.util.formatShortTimestamp
import com.example.ui.viewmodel.DashboardUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
  uiState: DashboardUiState,
  syncSnapshot: SyncStatusSnapshot,
  onOpenModule: (ModuleType) -> Unit,
  onOpenQuickStockOut: () -> Unit,
  onOpenSettings: () -> Unit,
  onOpenSyncCenter: () -> Unit,
  onOpenProductDetail: (String) -> Unit,
  onOpenCustomerDetail: (String) -> Unit,
  onOpenSupplierDetail: (String) -> Unit,
  onOpenPurchaseDetail: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    TopAppBar(
      title = {
        val appTitle =
          when (uiState) {
            is DashboardUiState.Ready -> uiState.settings.shopName.ifBlank {
              stringResource(R.string.app_name)
            }
            DashboardUiState.Loading -> stringResource(R.string.app_name)
          }
        Column {
          Text(
            text = appTitle,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = stringResource(R.string.app_tagline),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
          )
        }
      },
      actions = {
        IconButton(
          onClick = { onOpenModule(ModuleType.REPORTS) },
          modifier = Modifier.testTag("dashboard_reports_icon_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Assessment,
            contentDescription = stringResource(R.string.module_reports),
          )
        }
        IconButton(
          onClick = onOpenSettings,
          modifier = Modifier.testTag("dashboard_settings_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Settings,
            contentDescription = stringResource(R.string.cd_open_settings),
          )
        }
      },
      colors =
        TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.surface,
          titleContentColor = MaterialTheme.colorScheme.onSurface,
        ),
    )

    when (uiState) {
      DashboardUiState.Loading -> {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          CircularProgressIndicator()
        }
      }
      is DashboardUiState.Ready -> {
        DashboardContent(
          settings = uiState.settings,
          summary = uiState.summary,
          enhanced = uiState.enhanced,
          syncSnapshot = syncSnapshot,
          onOpenModule = onOpenModule,
          onOpenQuickStockOut = onOpenQuickStockOut,
          onOpenSyncCenter = onOpenSyncCenter,
          onOpenProductDetail = onOpenProductDetail,
          onOpenCustomerDetail = onOpenCustomerDetail,
          onOpenSupplierDetail = onOpenSupplierDetail,
          onOpenPurchaseDetail = onOpenPurchaseDetail,
        )
      }
    }
  }
}

@Composable
private fun DashboardContent(
  settings: ShopSettings,
  summary: DashboardSummary,
  enhanced: EnhancedDashboardData,
  syncSnapshot: SyncStatusSnapshot,
  onOpenModule: (ModuleType) -> Unit,
  onOpenQuickStockOut: () -> Unit,
  onOpenSyncCenter: () -> Unit,
  onOpenProductDetail: (String) -> Unit,
  onOpenCustomerDetail: (String) -> Unit,
  onOpenSupplierDetail: (String) -> Unit,
  onOpenPurchaseDetail: (String) -> Unit,
) {
  Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
      item {
        HeroBannerCard(
          settings = settings,
          syncSnapshot = syncSnapshot,
          onOpenSyncCenter = onOpenSyncCenter,
        )
      }

      item {
        QuickStockOutActionCard(
          completedCount = summary.completedQuickSaleCount,
          onClick = onOpenQuickStockOut,
        )
      }

      // Recorded Sales KPIs (explicitly labeled as recorded sales, not total shop turnover)
      item {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            SectionHeader(
              title = stringResource(R.string.dashboard_recorded_sales_title),
              subtitle = stringResource(R.string.recorded_sales_disclaimer_short),
              modifier = Modifier.weight(1f),
            )
            TextButton(
              onClick = { onOpenModule(ModuleType.REPORTS) },
              modifier = Modifier.testTag("dashboard_view_reports_button"),
            ) {
              Text(text = stringResource(R.string.dashboard_view_reports))
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            MetricSummaryCard(
              label = stringResource(R.string.metric_today_recorded_sales),
              value = formatInrFromPaise(enhanced.todayRecordedSalesPaise),
              icon = Icons.Outlined.Today,
              accent = ModuleAccent.EMERALD,
              modifier = Modifier.weight(1f),
            )
            MetricSummaryCard(
              label = stringResource(R.string.metric_month_recorded_sales),
              value = formatInrFromPaise(enhanced.monthRecordedSalesPaise),
              icon = Icons.AutoMirrored.Outlined.TrendingUp,
              accent = ModuleAccent.COBALT,
              modifier = Modifier.weight(1f),
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            MetricSummaryCard(
              label = stringResource(R.string.metric_udhaar_due),
              value = formatInrFromPaise(enhanced.customerUdhaarDuePaise),
              icon = Icons.Outlined.AccountBalanceWallet,
              accent = ModuleAccent.COPPER,
              modifier = Modifier.weight(1f),
            )
            MetricSummaryCard(
              label = stringResource(R.string.metric_supplier_due),
              value = formatInrFromPaise(enhanced.supplierOutstandingPaise),
              icon = Icons.Outlined.LocalShipping,
              accent = ModuleAccent.COPPER,
              modifier = Modifier.weight(1f),
            )
          }
        }
      }

      // Catalog & Tracking Breakdown (total products, categories, tracked, untracked)
      item {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          SectionHeader(title = stringResource(R.string.dashboard_catalog_title))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            CompactCountTile(
              label = stringResource(R.string.metric_products),
              count = enhanced.totalProducts,
              icon = Icons.Outlined.Memory,
              onClick = { onOpenModule(ModuleType.PRODUCTS) },
              modifier = Modifier.weight(1f),
            )
            CompactCountTile(
              label = stringResource(R.string.module_categories),
              count = enhanced.totalCategories,
              icon = Icons.Outlined.Category,
              onClick = { onOpenModule(ModuleType.CATEGORIES) },
              modifier = Modifier.weight(1f),
            )
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            CompactCountTile(
              label = stringResource(R.string.metric_tracked),
              count = enhanced.trackedProducts,
              icon = Icons.Outlined.Inventory2,
              onClick = { onOpenModule(ModuleType.STOCK) },
              modifier = Modifier.weight(1f),
            )
            CompactCountTile(
              label = stringResource(R.string.metric_not_tracked),
              count = enhanced.untrackedProducts,
              icon = Icons.AutoMirrored.Outlined.HelpOutline,
              onClick = { onOpenModule(ModuleType.STOCK) },
              modifier = Modifier.weight(1f),
            )
          }

          if (summary.totalBusinessRecords == 0) {
            EmptyDatabaseNoticeCard()
          }
        }
      }

      // Low-stock & Out-of-stock tracked products preview
      if (enhanced.outOfStockCount > 0 || enhanced.lowStockCount > 0) {
        item {
          LowStockPreviewCard(
            outOfStockCount = enhanced.outOfStockCount,
            lowStockCount = enhanced.lowStockCount,
            items = enhanced.lowStockPreview,
            onOpenStock = { onOpenModule(ModuleType.STOCK) },
            onOpenProduct = onOpenProductDetail,
          )
        }
      }

      // Recent Transactions Feed
      if (enhanced.recentTransactions.isNotEmpty()) {
        item {
          RecentTransactionsCard(
            transactions = enhanced.recentTransactions,
            onClickTransaction = { tx ->
              when {
                tx.targetPurchaseId != null -> onOpenPurchaseDetail(tx.targetPurchaseId)
                tx.targetCustomerId != null -> onOpenCustomerDetail(tx.targetCustomerId)
                tx.targetSupplierId != null -> onOpenSupplierDetail(tx.targetSupplierId)
              }
            },
          )
        }
      }

      // Sync Status Card
      item {
        SyncReadinessCard(
          deviceLabel = settings.deviceLabel,
          syncSnapshot = syncSnapshot,
          onClick = onOpenSyncCenter,
        )
      }

      // Shop Modules Grid
      item {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          SectionHeader(
            title = stringResource(R.string.dashboard_modules_title),
            subtitle = stringResource(R.string.dashboard_modules_subtitle),
          )

          val modules = ModuleType.entries
          Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            modules.chunked(2).forEach { pair ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                pair.forEach { module ->
                  ModuleGridCard(
                    module = module,
                    recordCount = summary.recordCountFor(module),
                    onClick = { onOpenModule(module) },
                    modifier = Modifier.weight(1f),
                  )
                }
                if (pair.size == 1) {
                  Spacer(modifier = Modifier.weight(1f))
                }
              }
            }
          }
        }
      }

      item { Spacer(modifier = Modifier.height(8.dp)) }
    }
  }
}

@Composable
private fun CompactCountTile(
  label: String,
  count: Int,
  icon: ImageVector,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Card(
    onClick = onClick,
    modifier = modifier,
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Box(
        modifier =
          Modifier.size(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(18.dp),
        )
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = formatIndianInteger(count),
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = label,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun HeroBannerCard(
  settings: ShopSettings,
  syncSnapshot: SyncStatusSnapshot,
  onOpenSyncCenter: () -> Unit,
) {
  val (_, _, syncIcon) = syncStatusVisuals(syncSnapshot.overallStatus)
  Card(
    onClick = onOpenSyncCenter,
    modifier = Modifier.fillMaxWidth().height(152.dp).testTag("dashboard_hero_sync_card"),
    shape = MaterialTheme.shapes.large,
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
  ) {
    Box(modifier = Modifier.fillMaxSize()) {
      Image(
        painter = painterResource(id = R.drawable.img_dashboard_banner_1798039452951),
        contentDescription = stringResource(R.string.cd_dashboard_banner),
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
      Box(
        modifier =
          Modifier.fillMaxSize()
            .background(
              Brush.horizontalGradient(
                0.0f to BannerDeepNavy.copy(alpha = 0.96f),
                0.62f to BannerDeepNavy.copy(alpha = 0.84f),
                1.0f to BannerScrimEnd,
              )
            )
      )

      Column(
        modifier = Modifier.fillMaxSize().padding(18.dp),
        verticalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          StatusPill(
            text = syncSnapshot.overallStatus.label,
            containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.32f),
            contentColor = BannerTextPrimary,
            leadingIcon = syncIcon,
          )
          Surface(
            shape = RoundedCornerShape(50),
            color = BannerTextPrimary.copy(alpha = 0.14f),
          ) {
            Text(
              text =
                if (syncSnapshot.pendingCount > 0) "${syncSnapshot.pendingCount} pending"
                else if (syncSnapshot.openConflictCount > 0) "${syncSnapshot.openConflictCount} conflict"
                else "Two-Admin Sync",
              style = MaterialTheme.typography.labelSmall,
              color = BannerTextSecondary,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            )
          }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            text = settings.shopName.ifBlank { stringResource(R.string.app_name) },
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = BannerTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          val metaLine = buildString {
            append(settings.deviceLabel.ifBlank { "Admin Phone 1" })
            if (settings.cityState.isNotBlank()) {
              append(" · ")
              append(settings.cityState)
            } else {
              append(" · INR (₹)")
            }
          }
          Text(
            text = metaLine,
            style = MaterialTheme.typography.bodySmall,
            color = BannerTextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
private fun QuickStockOutActionCard(
  completedCount: Int,
  onClick: () -> Unit,
) {
  Card(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth().testTag("dashboard_quick_out_card"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier =
          Modifier.size(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.primary),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Outlined.FlashOn,
          contentDescription = "Quick Stock Out",
          tint = MaterialTheme.colorScheme.onPrimary,
          modifier = Modifier.size(22.dp),
        )
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Quick Stock Out / No-Bill Sale",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Text(
          text =
            if (completedCount > 0) "$completedCount recorded · No customer or GST needed"
            else "Fast counter deduction · No customer or GST needed",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
        )
      }
      Icon(
        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onPrimaryContainer,
      )
    }
  }
}

@Composable
private fun LowStockPreviewCard(
  outOfStockCount: Int,
  lowStockCount: Int,
  items: List<LowStockPreviewItem>,
  onOpenStock: () -> Unit,
  onOpenProduct: (String) -> Unit,
) {
  val accentColor =
    if (outOfStockCount > 0) MaterialTheme.colorScheme.error
    else MaterialTheme.colorScheme.secondary
  val bg =
    if (outOfStockCount > 0) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
    else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)

  Card(
    modifier = Modifier.fillMaxWidth().testTag("dashboard_stock_alert_card"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Surface(color = bg, onClick = onOpenStock, modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.WarningAmber,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(20.dp),
          )
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.dashboard_low_stock_title),
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
              color = accentColor,
            )
            val details =
              buildList {
                if (outOfStockCount > 0) add("$outOfStockCount out of stock")
                if (lowStockCount > 0) add("$lowStockCount low stock")
              }.joinToString(" · ")
            Text(
              text = "$details (Not Tracked excluded)",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = accentColor,
          )
        }
      }

      items.forEachIndexed { idx, item ->
        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Surface(onClick = { onOpenProduct(item.productId) }, modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = item.name,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = "Reorder at ${item.reorderLevel} ${item.unit}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            StatusPill(
              text = if (item.isOutOfStock) "0 ${item.unit}" else "${item.currentQty} ${item.unit}",
              containerColor =
                if (item.isOutOfStock) MaterialTheme.colorScheme.errorContainer
                else MaterialTheme.colorScheme.secondaryContainer,
              contentColor =
                if (item.isOutOfStock) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.secondary,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun RecentTransactionsCard(
  transactions: List<RecentTransactionItem>,
  onClickTransaction: (RecentTransactionItem) -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth().testTag("dashboard_recent_transactions_card"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      SectionHeader(
        title = stringResource(R.string.dashboard_recent_tx_title),
        subtitle = stringResource(R.string.dashboard_recent_tx_subtitle),
      )
      transactions.forEachIndexed { idx, tx ->
        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        val icon =
          when (tx.type) {
            RecentTransactionType.QUICK_SALE -> Icons.Outlined.FlashOn
            RecentTransactionType.UDHAAR_DEBIT -> Icons.AutoMirrored.Filled.ReceiptLong
            RecentTransactionType.UDHAAR_PAYMENT -> Icons.Outlined.Payments
            RecentTransactionType.PURCHASE -> Icons.Outlined.ShoppingCart
            RecentTransactionType.SUPPLIER_PAYMENT -> Icons.Outlined.LocalShipping
          }
        val clickable =
          tx.targetCustomerId != null || tx.targetPurchaseId != null || tx.targetSupplierId != null
        Surface(
          onClick = { if (clickable) onClickTransaction(tx) },
          enabled = clickable,
          color = MaterialTheme.colorScheme.surface,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Box(
              modifier =
                Modifier.size(34.dp)
                  .clip(CircleShape)
                  .background(
                    if (tx.isIncomingMoney) MaterialTheme.colorScheme.tertiaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh
                  ),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = icon,
                contentDescription = null,
                tint =
                  if (tx.isIncomingMoney) MaterialTheme.colorScheme.tertiary
                  else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
              )
            }
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = tx.title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = "${tx.subtitle} · ${formatShortTimestamp(tx.timestampMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Text(
              text = formatInrFromPaise(tx.amountPaise),
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              color =
                if (tx.isIncomingMoney) MaterialTheme.colorScheme.tertiary
                else MaterialTheme.colorScheme.onSurface,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun EmptyDatabaseNoticeCard() {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.small,
    color = MaterialTheme.colorScheme.surfaceContainer,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        imageVector = Icons.Outlined.Info,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = stringResource(R.string.dashboard_empty_db_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun SyncReadinessCard(
  deviceLabel: String,
  syncSnapshot: SyncStatusSnapshot,
  onClick: () -> Unit,
) {
  val (pillBg, pillFg, pillIcon) = syncStatusVisuals(syncSnapshot.overallStatus)
  Card(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth().testTag("dashboard_sync_card"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalAlignment = Alignment.Top,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier =
          Modifier.size(40.dp)
            .clip(CircleShape)
            .background(pillBg),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = pillIcon,
          contentDescription = null,
          tint = pillFg,
          modifier = Modifier.size(21.dp),
        )
      }
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.sync_center_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          StatusPill(
            text = syncSnapshot.overallStatus.label,
            containerColor = pillBg,
            contentColor = pillFg,
          )
        }
        val statusDetail =
          buildString {
            append(deviceLabel.ifBlank { "Phone 1" })
            if (syncSnapshot.pendingCount > 0) append(" · ${syncSnapshot.pendingCount} pending")
            if (syncSnapshot.openConflictCount > 0) {
              append(" · ${syncSnapshot.openConflictCount} conflict(s)")
            }
            if (syncSnapshot.failedCount > 0) append(" · ${syncSnapshot.failedCount} failed")
            append(" · Tap to manage sync")
          }
        Text(
          text = statusDetail,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}
