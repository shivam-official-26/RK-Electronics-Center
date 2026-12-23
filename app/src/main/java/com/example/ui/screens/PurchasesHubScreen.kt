package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.drive.DriveApiResult
import com.example.data.drive.DriveUploadQueueManager
import com.example.data.drive.SharedDocumentSource
import com.example.data.local.PurchaseBillStore
import com.example.data.model.AttachmentFileType
import com.example.data.model.BillAttachment
import java.io.File
import com.example.data.model.SupplierPayment
import com.example.data.model.SupplierSummary
import com.example.ui.components.BillAttachmentCard
import com.example.ui.components.BillCaptureButtonsRow
import com.example.ui.components.BillPreviewAndVerifyDialog
import com.example.ui.components.GoogleDriveStoragePlanCard
import com.example.ui.components.ledgerPalette
import com.example.ui.components.openBillPdf
import com.example.ui.util.formatInrFromPaise
import com.example.ui.viewmodel.PurchaseFilter
import com.example.ui.viewmodel.PurchasesHubUiState
import com.example.ui.viewmodel.PurchasesHubViewModel
import kotlin.math.abs
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchasesHubScreen(
  state: PurchasesHubUiState,
  viewModel: PurchasesHubViewModel,
  billStore: PurchaseBillStore,
  driveQueueManager: DriveUploadQueueManager,
  onOpenSharedDocuments: () -> Unit,
  onCreatePurchase: (supplierId: String?, billId: String?) -> Unit,
  onOpenPurchase: (purchaseId: String) -> Unit,
  onCreateSupplier: () -> Unit,
  onOpenSupplier: (supplierId: String) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val scope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }
  val palette = ledgerPalette()

  var selectedTab by remember { mutableIntStateOf(0) }
  var previewingBill by remember { mutableStateOf<BillAttachment?>(null) }
  var previewResolvedFile by remember { mutableStateOf<File?>(null) }
  var previewIsDownloading by remember { mutableStateOf(false) }
  var previewDownloadError by remember { mutableStateOf<String?>(null) }
  var reversingPayment by remember { mutableStateOf<SupplierPayment?>(null) }
  var isReversing by remember { mutableStateOf(false) }

  val openBillPreview: (BillAttachment) -> Unit = { bill ->
    previewingBill = bill
    previewDownloadError = null
    val local = File(bill.localFilePath).takeIf { it.exists() && it.length() > 0L }
    previewResolvedFile = local
    if (local == null && !bill.driveFileId.isNullOrBlank()) {
      previewIsDownloading = true
      scope.launch {
        when (
          val res =
            driveQueueManager.resolveOrDownloadFile(
              driveFileId = bill.driveFileId,
              localPath = bill.localFilePath,
              mimeType = bill.mimeType,
              displayName = bill.displayName,
              expectedSizeBytes = bill.fileSizeBytes,
              source = SharedDocumentSource.BILL_ATTACHMENT,
              attachmentId = bill.id,
            )
        ) {
          is DriveApiResult.Success -> previewResolvedFile = res.data
          is DriveApiResult.Failure -> previewDownloadError = res.message
        }
        previewIsDownloading = false
      }
    }
  }

  LaunchedEffect(Unit) {
    viewModel.events.collect { msg -> snackbarHostState.showSnackbar(msg) }
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text(
              text = stringResource(R.string.module_purchases),
              style = MaterialTheme.typography.titleLarge,
            )
            Text(
              text =
                "${state.stats.activeSupplierCount} suppliers · ${state.stats.confirmedCount} confirmed bills",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("purchases_back_button")) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.cd_back),
            )
          }
        },
        actions = {
          IconButton(
            onClick = onCreateSupplier,
            modifier = Modifier.testTag("purchases_add_supplier_action"),
          ) {
            Icon(
              imageVector = Icons.Outlined.PersonAdd,
              contentDescription = "Add supplier",
            )
          }
        },
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
          ),
      )
    },
    floatingActionButton = {
      if (selectedTab == 1) {
        ExtendedFloatingActionButton(
          onClick = onCreateSupplier,
          icon = { Icon(Icons.Outlined.PersonAdd, contentDescription = null) },
          text = { Text("New Supplier") },
          modifier = Modifier.testTag("purchases_fab_new_supplier"),
        )
      } else {
        ExtendedFloatingActionButton(
          onClick = { onCreatePurchase(null, null) },
          icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
          text = { Text("New Purchase") },
          modifier = Modifier.testTag("purchases_fab_new_purchase"),
        )
      }
    },
  ) { innerPadding ->
    if (state.isLoading) {
      Box(
        modifier = Modifier.fillMaxSize().padding(innerPadding),
        contentAlignment = Alignment.Center,
      ) {
        CircularProgressIndicator()
      }
      return@Scaffold
    }

    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        item {
          Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(horizontalAlignment = Alignment.Start) {
                  Text(
                    text = "Payable Due",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text = formatInrFromPaise(state.stats.totalPayableDuePaise.coerceAtLeast(0L)),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color =
                      if (state.stats.totalPayableDuePaise > 0L) palette.debit
                      else palette.credit,
                    modifier = Modifier.testTag("purchases_kpi_payable"),
                  )
                }
                Column(horizontalAlignment = Alignment.End) {
                  Text(
                    text = "Confirmed Purchases",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text = formatInrFromPaise(state.stats.totalConfirmedPaise),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                  )
                }
              }

              HorizontalDivider()

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                KpiMiniStat(
                  label = "Paid",
                  value = formatInrFromPaise(state.stats.totalPaidNetPaise, false),
                  valueColor = palette.credit,
                )
                KpiMiniStat(
                  label = "Drafts",
                  value = state.stats.draftCount.toString(),
                )
                KpiMiniStat(
                  label = "Unlinked Bills",
                  value = state.stats.unlinkedBillCount.toString(),
                )
              }
            }
          }
        }

        if (selectedTab == 0 || selectedTab == 1) {
          item {
            OutlinedTextField(
              value = state.searchQuery,
              onValueChange = viewModel::onSearchQueryChanged,
              placeholder = {
                Text(
                  if (selectedTab == 0) "Search supplier, bill #, notes"
                  else "Search supplier name, phone, GSTIN, city"
                )
              },
              leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
              trailingIcon = {
                if (state.searchQuery.isNotEmpty()) {
                  IconButton(onClick = { viewModel.onSearchQueryChanged("") }) {
                    Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                  }
                }
              },
              singleLine = true,
              shape = MaterialTheme.shapes.medium,
              modifier = Modifier.fillMaxWidth().testTag("purchases_search_input"),
            )
          }
        }

        item {
          PrimaryTabRow(
            selectedTabIndex = selectedTab,
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)),
          ) {
            Tab(
              selected = selectedTab == 0,
              onClick = { selectedTab = 0 },
              text = { Text("Purchases", maxLines = 1, overflow = TextOverflow.Ellipsis) },
              modifier = Modifier.testTag("purchases_tab_purchases"),
            )
            Tab(
              selected = selectedTab == 1,
              onClick = { selectedTab = 1 },
              text = { Text("Suppliers", maxLines = 1, overflow = TextOverflow.Ellipsis) },
              modifier = Modifier.testTag("purchases_tab_suppliers"),
            )
            Tab(
              selected = selectedTab == 2,
              onClick = { selectedTab = 2 },
              text = { Text("Payments", maxLines = 1, overflow = TextOverflow.Ellipsis) },
              modifier = Modifier.testTag("purchases_tab_payments"),
            )
            Tab(
              selected = selectedTab == 3,
              onClick = { selectedTab = 3 },
              text = { Text("Bills", maxLines = 1, overflow = TextOverflow.Ellipsis) },
              modifier = Modifier.testTag("purchases_tab_bills"),
            )
          }
        }

        when (selectedTab) {
          0 -> {
            item {
              Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                PurchaseFilter.entries.forEach { f ->
                  FilterChip(
                    selected = state.filter == f,
                    onClick = { viewModel.onFilterSelected(f) },
                    label = { Text(f.label) },
                    modifier = Modifier.testTag("purchase_filter_${f.name.lowercase()}"),
                  )
                }
              }
            }

            if (state.purchases.isEmpty()) {
              item {
                PurchasesEmptyStateCard(
                  icon = Icons.Outlined.AddShoppingCart,
                  title =
                    if (state.searchQuery.isNotBlank() || state.filter != PurchaseFilter.ALL)
                      "No matching purchases"
                    else "No purchases recorded yet",
                  message =
                    "Add a supplier, then save a draft or confirm a purchase. Only confirmed purchases add stock for Tracked products.",
                  actionLabel = "Create Purchase",
                  onAction = { onCreatePurchase(null, null) },
                )
              }
            } else {
              items(state.purchases, key = { it.id }) { purchase ->
                PurchaseRowCard(purchase = purchase, onClick = { onOpenPurchase(purchase.id) })
              }
            }
          }

          1 -> {
            if (state.suppliers.isEmpty()) {
              item {
                PurchasesEmptyStateCard(
                  icon = Icons.Outlined.Storefront,
                  title =
                    if (state.searchQuery.isNotBlank()) "No matching suppliers"
                    else "No suppliers added yet",
                  message =
                    "Create supplier profiles with phone, GSTIN, address, notes, and optional opening payable/advance balance.",
                  actionLabel = "Add Supplier",
                  onAction = onCreateSupplier,
                )
              }
            } else {
              items(state.suppliers, key = { it.id }) { supplier ->
                SupplierSummaryCard(
                  supplier = supplier,
                  onClick = { onOpenSupplier(supplier.id) },
                )
              }
            }
          }

          2 -> {
            if (state.payments.isEmpty()) {
              item {
                PurchasesEmptyStateCard(
                  icon = Icons.Outlined.Payments,
                  title = "No supplier payments yet",
                  message =
                    "Record full or partial payments via Cash, UPI, Bank, or Other inside any supplier profile or confirmed purchase.",
                  actionLabel = "View Suppliers",
                  onAction = { selectedTab = 1 },
                )
              }
            } else {
              items(state.payments, key = { it.id }) { payment ->
                SupplierPaymentRowCard(
                  payment = payment,
                  showSupplierName = true,
                  onReverse = { reversingPayment = payment },
                )
              }
            }
          }

          else -> {
            item { GoogleDriveStoragePlanCard(onOpenSharedDocs = onOpenSharedDocuments) }

            item {
              Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(12.dp),
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                  verticalAlignment = Alignment.Top,
                ) {
                  Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp),
                  )
                  Text(
                    text =
                      "Uploading a bill photo or PDF never creates a purchase or changes stock or money balances. Preview it, verify details manually, then tap Create Purchase when ready.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                  )
                }
              }
            }

            item {
              BillCaptureButtonsRow(
                billStore = billStore,
                onBillCaptured = { draft -> viewModel.addStandaloneBill(draft) },
                onError = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
              )
            }

            if (state.bills.isEmpty()) {
              item {
                PurchasesEmptyStateCard(
                  icon = Icons.Outlined.Description,
                  title = "No supplier bills saved yet",
                  message =
                    "Snap a photo with the camera, pick from gallery, or attach a PDF bill for safekeeping and manual verification.",
                  actionLabel = null,
                  onAction = null,
                )
              }
            } else {
              items(state.bills, key = { it.id }) { bill ->
                BillAttachmentCard(
                  bill = bill,
                  onPreview = { openBillPreview(bill) },
                  onVerifyClick = { openBillPreview(bill) },
                  onLinkToPurchase =
                    if (!bill.isLinkedToPurchase) {
                      { onCreatePurchase(bill.supplierId, bill.id) }
                    } else null,
                  onRetryUpload = { driveQueueManager.triggerImmediateUploadAsync() },
                )
              }
            }
          }
        }
      }
    }
  }

  previewingBill?.let { bill ->
    BillPreviewAndVerifyDialog(
      bill = bill,
      onSaveVerification = { verified, note -> viewModel.setBillVerified(bill.id, verified, note) },
      onDismiss = {
        previewingBill = null
        previewResolvedFile = null
        previewDownloadError = null
      },
      resolvedFile = previewResolvedFile,
      isDownloading = previewIsDownloading,
      downloadError = previewDownloadError,
      onDownloadFromDrive = {
        previewDownloadError = null
        previewIsDownloading = true
        scope.launch {
          when (
            val res =
              driveQueueManager.resolveOrDownloadFile(
                driveFileId = bill.driveFileId,
                localPath = bill.localFilePath,
                mimeType = bill.mimeType,
                displayName = bill.displayName,
                expectedSizeBytes = bill.fileSizeBytes,
                source = SharedDocumentSource.BILL_ATTACHMENT,
                attachmentId = bill.id,
              )
          ) {
            is DriveApiResult.Success -> previewResolvedFile = res.data
            is DriveApiResult.Failure -> previewDownloadError = res.message
          }
          previewIsDownloading = false
        }
      },
      onRetryUpload = {
        driveQueueManager.triggerImmediateUploadAsync()
        previewingBill = null
        previewResolvedFile = null
      },
    )
  }

  reversingPayment?.let { payment ->
    ReverseSupplierPaymentDialog(
      payment = payment,
      isBusy = isReversing,
      onConfirm = { reason, onErr ->
        isReversing = true
        viewModel.reversePayment(payment.id, reason) { err ->
          isReversing = false
          onErr(err)
        }
      },
      onDismiss = { reversingPayment = null },
    )
  }
}

@Composable
private fun KpiMiniStat(
  label: String,
  value: String,
  valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
) {
  Column(horizontalAlignment = Alignment.Start) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
      color = valueColor,
    )
  }
}

@Composable
private fun SupplierSummaryCard(
  supplier: SupplierSummary,
  onClick: () -> Unit,
) {
  val palette = ledgerPalette()
  Card(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth().testTag("supplier_card_${supplier.id}"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
          text = supplier.name,
          style = MaterialTheme.typography.titleMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        val contact =
          listOfNotNull(
            supplier.phone.takeIf { it.isNotBlank() },
            supplier.cityState.takeIf { it.isNotBlank() },
          ).joinToString(" · ")
        if (contact.isNotBlank()) {
          Text(
            text = contact,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        val meta =
          buildList {
            add("${supplier.confirmedPurchaseCount} bill(s)")
            if (supplier.draftPurchaseCount > 0) add("${supplier.draftPurchaseCount} draft")
            if (supplier.billCount > 0) add("${supplier.billCount} doc(s)")
          }.joinToString(" · ")
        Text(
          text = meta,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Spacer(modifier = Modifier.width(12.dp))
      Column(horizontalAlignment = Alignment.End) {
        Text(
          text =
            when {
              supplier.hasPayable -> "Payable"
              supplier.hasAdvance -> "Advance"
              else -> "Settled"
            },
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = formatInrFromPaise(abs(supplier.outstandingPaise)),
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          color = if (supplier.hasPayable) palette.debit else palette.credit,
        )
      }
    }
  }
}

@Composable
private fun PurchasesEmptyStateCard(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  title: String,
  message: String,
  actionLabel: String?,
  onAction: (() -> Unit)?,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(34.dp),
      )
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        textAlign = TextAlign.Center,
      )
      Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
      if (actionLabel != null && onAction != null) {
        Spacer(modifier = Modifier.height(4.dp))
        OutlinedButton(onClick = onAction) { Text(actionLabel) }
      }
    }
  }
}
