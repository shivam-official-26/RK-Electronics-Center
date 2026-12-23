package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.drive.DriveApiResult
import com.example.data.drive.DriveUploadQueueManager
import com.example.data.drive.SharedDocumentSource
import com.example.data.local.PurchaseBillStore
import com.example.data.model.AttachmentFileType
import com.example.data.model.BillAttachment
import java.io.File
import com.example.data.model.PurchaseStatus
import com.example.data.model.SupplierPayment
import com.example.ui.components.BillAttachmentCard
import com.example.ui.components.BillCaptureButtonsRow
import com.example.ui.components.BillPreviewAndVerifyDialog
import com.example.ui.components.ledgerPalette
import com.example.ui.components.openBillPdf
import com.example.ui.util.formatInrFromPaise
import com.example.ui.util.formatShortTimestamp
import com.example.ui.viewmodel.PurchaseDetailUiState
import com.example.ui.viewmodel.PurchaseDetailViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchaseDetailScreen(
  state: PurchaseDetailUiState,
  viewModel: PurchaseDetailViewModel,
  billStore: PurchaseBillStore,
  driveQueueManager: DriveUploadQueueManager,
  onEditDraft: (String) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val scope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }
  val palette = ledgerPalette()

  var showPayDialog by remember { mutableStateOf(false) }
  var showCancelDialog by remember { mutableStateOf(false) }
  var reversingPayment by remember { mutableStateOf<SupplierPayment?>(null) }
  var previewingBill by remember { mutableStateOf<BillAttachment?>(null) }
  var previewResolvedFile by remember { mutableStateOf<File?>(null) }
  var previewIsDownloading by remember { mutableStateOf(false) }
  var previewDownloadError by remember { mutableStateOf<String?>(null) }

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
      val s = state.detail?.summary
      TopAppBar(
        title = {
          Column {
            Text(s?.supplierName ?: "Purchase", style = MaterialTheme.typography.titleLarge)
            if (s != null) {
              Text(
                text =
                  (s.invoiceNumber.takeIf { it.isNotBlank() }?.let { "Bill #$it · " }.orEmpty()) +
                    s.status.label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("purchase_detail_back")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
          }
        },
        actions = {
          if (s?.status == PurchaseStatus.DRAFT) {
            IconButton(onClick = { onEditDraft(s.id) }) {
              Icon(Icons.Outlined.Edit, contentDescription = "Edit draft")
            }
          }
        },
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
          ),
      )
    },
  ) { innerPadding ->
    if (state.isLoading) {
      Box(modifier = Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
      }
      return@Scaffold
    }

    val detail = state.detail
    if (detail == null) {
      Box(modifier = Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
        Text("Purchase not found")
      }
      return@Scaffold
    }

    val s = detail.summary

    Box(modifier = Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.TopCenter) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
        contentPadding = PaddingValues(16.dp),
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
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column {
                  Text("Total Amount", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                  Text(
                    formatInrFromPaise(s.totalAmountPaise),
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                  )
                }
                if (s.status == PurchaseStatus.CONFIRMED) {
                  Column(horizontalAlignment = Alignment.End) {
                    Text(
                      text = if (s.duePaise > 0L) "Due ${formatInrFromPaise(s.duePaise)}" else "Fully Paid",
                      style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                      color = if (s.duePaise > 0L) palette.debit else palette.credit,
                    )
                    Text(
                      text = "Paid: ${formatInrFromPaise(s.paidNetPaise)}",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
              }
              HorizontalDivider()
              DetailMoneyRow("Subtotal", formatInrFromPaise(s.subtotalPaise))
              if (s.itemDiscountsPaise > 0L) DetailMoneyRow("Item Discounts", "−${formatInrFromPaise(s.itemDiscountsPaise)}")
              if (s.overallDiscountPaise > 0L) DetailMoneyRow("Bill Discount", "−${formatInrFromPaise(s.overallDiscountPaise)}")
              DetailMoneyRow("GST / Tax", formatInrFromPaise(s.taxAmountPaise))
              if (s.extraChargesPaise > 0L) {
                DetailMoneyRow(
                  s.extraChargesNote.ifBlank { "Extra Charges" },
                  formatInrFromPaise(s.extraChargesPaise),
                )
              }
              Text(
                text = "Recorded: ${formatShortTimestamp(s.purchasedAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              if (s.cancelReason.isNotBlank()) {
                Text(
                  text = "Cancel reason: ${s.cancelReason}",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.error,
                )
              }
            }
          }
        }

        // Action row
        if (s.status == PurchaseStatus.DRAFT) {
          item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              OutlinedButton(onClick = { showCancelDialog = true }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Cancel Draft")
              }
              Button(
                onClick = viewModel::confirmPurchase,
                enabled = !state.isBusy,
                modifier = Modifier.weight(1f).testTag("purchase_detail_confirm_button"),
              ) {
                Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Confirm Purchase")
              }
            }
          }
        } else if (s.status == PurchaseStatus.CONFIRMED) {
          item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              OutlinedButton(onClick = { showCancelDialog = true }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Cancel Bill")
              }
              Button(
                onClick = { showPayDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = palette.credit),
                modifier = Modifier.weight(1f).testTag("purchase_detail_pay_button"),
              ) {
                Icon(Icons.Outlined.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Record Payment")
              }
            }
          }
        }

        // Items
        item {
          Text("Line Items (${detail.items.size})", style = MaterialTheme.typography.titleMedium)
        }
        items(detail.items, key = { it.id }) { item ->
          Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(item.productNameSnapshot, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(formatInrFromPaise(item.lineTotalPaise), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
              }
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                  text = "${item.quantity} ${item.productUnitSnapshot} × ${formatInrFromPaise(item.unitRatePaise)}",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                  shape = RoundedCornerShape(4.dp),
                  color =
                    if (item.wasTracked) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                  Text(
                    text = if (item.wasTracked) "Tracked Stock" else "Not Tracked",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                  )
                }
              }
              if (item.discountPaise > 0L || item.taxRatePercent > 0) {
                Text(
                  text = "Disc: ${formatInrFromPaise(item.discountPaise)} · GST ${item.taxRatePercent}% (${formatInrFromPaise(item.taxAmountPaise)})",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }

        // Payments
        item {
          Text("Payments (${detail.payments.size})", style = MaterialTheme.typography.titleMedium)
        }
        if (detail.payments.isEmpty()) {
          item {
            Text(
              "No payments recorded against this bill yet.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        } else {
          items(detail.payments, key = { it.id }) { payment ->
            SupplierPaymentRowCard(
              payment = payment,
              onReverse = { reversingPayment = payment },
            )
          }
        }

        // Bill Attachments
        item {
          Text("Bill Attachments (${detail.bills.size})", style = MaterialTheme.typography.titleMedium)
        }
        item {
          BillCaptureButtonsRow(
            billStore = billStore,
            onBillCaptured = { draft -> viewModel.attachBill(draft, s.supplierId) },
            onError = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
          )
        }
        items(detail.bills, key = { it.id }) { bill ->
          BillAttachmentCard(
            bill = bill,
            onPreview = { openBillPreview(bill) },
            onVerifyClick = { openBillPreview(bill) },
            onRetryUpload = { driveQueueManager.triggerImmediateUploadAsync() },
          )
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
      }
    }
  }

  if (showPayDialog && state.detail != null && state.detail.summary.supplierId != null) {
    SupplierPaymentDialog(
      title = "Pay Against Bill",
      currentDuePaise = state.detail.summary.duePaise,
      isBusy = state.isBusy,
      onConfirm = { amountPaise, method, ref, note, onErr ->
        viewModel.recordPayment(state.detail.summary.supplierId, amountPaise, method, ref, note, onErr)
      },
      onDismiss = { showPayDialog = false },
    )
  }

  if (showCancelDialog) {
    var reason by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
      onDismissRequest = { showCancelDialog = false },
      title = { Text("Cancel Purchase") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            "Cancelling a confirmed purchase appends negative stock reversal movements for TRACKED items only.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = reason,
            onValueChange = {
              reason = it
              err = null
            },
            label = { Text("Reason *") },
            isError = err != null,
            supportingText = err?.let { { Text(it) } },
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.cancelPurchase(reason) { msg ->
              if (msg != null) err = msg else showCancelDialog = false
            }
          }
        ) { Text("Confirm Cancel") }
      },
      dismissButton = { TextButton(onClick = { showCancelDialog = false }) { Text("Back") } },
    )
  }

  reversingPayment?.let { payment ->
    ReverseSupplierPaymentDialog(
      payment = payment,
      isBusy = state.isBusy,
      onConfirm = { reason, onErr -> viewModel.reversePayment(payment.id, reason, onErr) },
      onDismiss = { reversingPayment = null },
    )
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
}

@Composable
private fun DetailMoneyRow(label: String, value: String) {
  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium))
  }
}
