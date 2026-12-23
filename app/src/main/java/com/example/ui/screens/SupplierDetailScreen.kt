package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AddShoppingCart
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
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
import com.example.data.model.PaymentMethod
import com.example.data.model.PurchaseStatus
import com.example.data.model.PurchaseSummary
import com.example.data.model.SupplierPayment
import com.example.data.model.SupplierPaymentType
import com.example.ui.components.BillAttachmentCard
import com.example.ui.components.BillCaptureButtonsRow
import com.example.ui.components.BillPreviewAndVerifyDialog
import com.example.ui.components.ledgerPalette
import com.example.ui.components.openBillPdf
import com.example.ui.util.formatInrFromPaise
import com.example.ui.util.formatPaiseForInput
import com.example.ui.util.formatShortTimestamp
import com.example.ui.util.parseRupeesToPaise
import com.example.ui.viewmodel.SupplierDetailUiState
import com.example.ui.viewmodel.SupplierDetailViewModel
import kotlin.math.abs
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupplierDetailScreen(
  state: SupplierDetailUiState,
  viewModel: SupplierDetailViewModel,
  billStore: PurchaseBillStore,
  driveQueueManager: DriveUploadQueueManager,
  onEditSupplier: (String) -> Unit,
  onCreatePurchase: (String) -> Unit,
  onOpenPurchase: (String) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val scope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }
  val palette = ledgerPalette()

  var selectedTab by remember { mutableIntStateOf(0) }
  var showPaymentDialog by remember { mutableStateOf(false) }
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
            Text(
              text = s?.name ?: "Supplier",
              style = MaterialTheme.typography.titleLarge,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (s != null) {
              val sub =
                listOfNotNull(
                  s.phone.takeIf { it.isNotBlank() },
                  s.gstin.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
              if (sub.isNotBlank()) {
                Text(
                  text = sub,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                )
              }
            }
          }
        },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("supplier_detail_back")) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.cd_back),
            )
          }
        },
        actions = {
          if (s != null) {
            IconButton(onClick = { onEditSupplier(s.id) }) {
              Icon(Icons.Outlined.Edit, contentDescription = "Edit supplier")
            }
            IconButton(onClick = { viewModel.setArchived(!s.isArchived) }) {
              Icon(
                if (s.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                contentDescription = if (s.isArchived) "Restore supplier" else "Archive supplier",
              )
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
        Text("Supplier not found")
      }
      return@Scaffold
    }

    val s = detail.summary

    Box(modifier = Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.TopCenter) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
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
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column {
                  Text(
                    text = if (s.hasAdvance) "Advance Paid to Supplier" else "Payable Balance",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text = formatInrFromPaise(abs(s.outstandingPaise)),
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (s.hasPayable) palette.debit else palette.credit,
                    modifier = Modifier.testTag("supplier_outstanding_amount"),
                  )
                }
              }
              HorizontalDivider()
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                  Text("Opening", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                  Text(formatInrFromPaise(s.openingBalancePaise, false), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                  Text("+ Confirmed", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                  Text(formatInrFromPaise(s.confirmedPurchasesPaise, false), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = palette.debit)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                  Text("− Paid", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                  Text(formatInrFromPaise(s.totalPaidNetPaise, false), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = palette.credit)
                }
              }
            }
          }
        }

        item {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
              onClick = { onCreatePurchase(s.id) },
              modifier = Modifier.weight(1f).height(48.dp).testTag("supplier_new_purchase_button"),
            ) {
              Icon(Icons.Outlined.AddShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("New Purchase", maxLines = 1)
            }
            Button(
              onClick = { showPaymentDialog = true },
              colors = ButtonDefaults.buttonColors(containerColor = palette.credit),
              modifier = Modifier.weight(1f).height(48.dp).testTag("supplier_pay_button"),
            ) {
              Icon(Icons.Outlined.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Record Pay", maxLines = 1)
            }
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
              text = { Text("Purchases (${detail.purchases.size})") },
            )
            Tab(
              selected = selectedTab == 1,
              onClick = { selectedTab = 1 },
              text = { Text("Payments (${detail.payments.size})") },
            )
            Tab(
              selected = selectedTab == 2,
              onClick = { selectedTab = 2 },
              text = { Text("Bills (${detail.bills.size})") },
            )
          }
        }

        when (selectedTab) {
          0 -> {
            if (detail.purchases.isEmpty()) {
              item {
                Text(
                  text = "No purchases recorded for this supplier yet.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(16.dp),
                )
              }
            } else {
              items(detail.purchases, key = { it.id }) { purchase ->
                PurchaseRowCard(purchase = purchase, onClick = { onOpenPurchase(purchase.id) })
              }
            }
          }
          1 -> {
            if (detail.payments.isEmpty()) {
              item {
                Text(
                  text = "No payments recorded yet.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(16.dp),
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
          }
          else -> {
            item {
              BillCaptureButtonsRow(
                billStore = billStore,
                onBillCaptured = { draft -> viewModel.addBill(draft) },
                onError = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
              )
            }
            if (detail.bills.isEmpty()) {
              item {
                Text(
                  text = "No bill photos or PDFs uploaded yet. Uploaded bills alone never change stock or money balances.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(12.dp),
                )
              }
            } else {
              items(detail.bills, key = { it.id }) { bill ->
                BillAttachmentCard(
                  bill = bill,
                  onPreview = { openBillPreview(bill) },
                  onVerifyClick = { openBillPreview(bill) },
                  onRetryUpload = { driveQueueManager.triggerImmediateUploadAsync() },
                )
              }
            }
          }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
      }
    }
  }

  if (showPaymentDialog && state.detail != null) {
    SupplierPaymentDialog(
      title = "Pay ${state.detail.summary.name}",
      currentDuePaise = state.detail.summary.outstandingPaise,
      isBusy = state.isBusy,
      onConfirm = { amountPaise, method, ref, note, onErr ->
        viewModel.recordPayment(null, amountPaise, method, ref, note, onErr)
      },
      onDismiss = { showPaymentDialog = false },
    )
  }

  reversingPayment?.let { payment ->
    ReverseSupplierPaymentDialog(
      payment = payment,
      isBusy = state.isBusy,
      onConfirm = { reason, onErr ->
        viewModel.reversePayment(payment.id, reason, onErr)
      },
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
fun PurchaseRowCard(
  purchase: PurchaseSummary,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = ledgerPalette()
  val (statusBg, statusFg, statusText) =
    when (purchase.status) {
      PurchaseStatus.DRAFT ->
        Triple(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.secondary, "Draft")
      PurchaseStatus.CANCELLED ->
        Triple(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurfaceVariant, "Cancelled")
      PurchaseStatus.CONFIRMED ->
        when {
          purchase.isPaid -> Triple(palette.creditContainer, palette.credit, "Confirmed · Paid")
          purchase.isPartiallyPaid -> Triple(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.secondary, "Partial")
          else -> Triple(palette.debitContainer, palette.debit, "Confirmed · Unpaid")
        }
    }

  Card(
    onClick = onClick,
    modifier = modifier.fillMaxWidth().testTag("purchase_card_${purchase.id}"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
      ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = purchase.supplierName,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          val meta =
            buildList {
              if (purchase.invoiceNumber.isNotBlank()) add("Bill #${purchase.invoiceNumber}")
              add("${purchase.itemCount} item(s)")
              if (purchase.billCount > 0) add("${purchase.billCount} doc(s)")
            }.joinToString(" · ")
          Text(
            text = "$meta · ${formatShortTimestamp(purchase.purchasedAt)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Column(horizontalAlignment = Alignment.End) {
          Text(
            text = formatInrFromPaise(purchase.totalAmountPaise),
            style =
              MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                textDecoration =
                  if (purchase.status == PurchaseStatus.CANCELLED) TextDecoration.LineThrough
                  else TextDecoration.None,
              ),
          )
          if (purchase.status == PurchaseStatus.CONFIRMED && purchase.duePaise > 0L) {
            Text(
              text = "Due: ${formatInrFromPaise(purchase.duePaise, false)}",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = palette.debit,
            )
          }
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(shape = RoundedCornerShape(50), color = statusBg) {
          Text(
            text = statusText,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = statusFg,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
          )
        }
      }
    }
  }
}

@Composable
fun SupplierPaymentRowCard(
  payment: SupplierPayment,
  onReverse: (() -> Unit)? = null,
  showSupplierName: Boolean = false,
) {
  val palette = ledgerPalette()
  val isPayment = payment.entryType == SupplierPaymentType.PAYMENT
  val accent = if (isPayment) palette.credit else palette.debit

  Card(
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = if (isPayment) "Payment · ${payment.paymentMethod.label}" else "Payment Reversal",
            style = MaterialTheme.typography.titleSmall,
            color = accent,
          )
          if (payment.isReversed) {
            Surface(
              shape = RoundedCornerShape(4.dp),
              color = MaterialTheme.colorScheme.surfaceContainerHighest,
            ) {
              Text(
                text = "Reversed",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
              )
            }
          }
        }
        val details =
          buildList {
            if (showSupplierName && payment.supplierName.isNotBlank()) add(payment.supplierName)
            if (payment.purchaseInvoiceRef.isNotBlank()) add("Bill #${payment.purchaseInvoiceRef}")
            if (payment.referenceNumber.isNotBlank()) add("Ref: ${payment.referenceNumber}")
            add(formatShortTimestamp(payment.paidAt))
          }
        Text(
          text = details.joinToString(" · "),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (payment.note.isNotBlank()) {
          Text(payment.note, style = MaterialTheme.typography.bodySmall)
        }
        if (payment.reason.isNotBlank()) {
          Text(
            "Reason: ${payment.reason}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      Column(horizontalAlignment = Alignment.End) {
        Text(
          text = formatInrFromPaise(payment.amountPaise),
          style =
            MaterialTheme.typography.titleMedium.copy(
              fontWeight = FontWeight.Bold,
              textDecoration = if (payment.isReversed) TextDecoration.LineThrough else TextDecoration.None,
            ),
          color = accent,
        )
        if (onReverse != null && payment.canReverse) {
          IconButton(onClick = onReverse) {
            Icon(
              Icons.AutoMirrored.Outlined.Undo,
              contentDescription = "Reverse payment",
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SupplierPaymentDialog(
  title: String,
  currentDuePaise: Long,
  isBusy: Boolean,
  onConfirm: (
    amountPaise: Long,
    method: PaymentMethod,
    ref: String,
    note: String,
    onError: (String?) -> Unit,
  ) -> Unit,
  onDismiss: () -> Unit,
) {
  var amountInput by remember { mutableStateOf("") }
  var selectedMethod by remember { mutableStateOf(PaymentMethod.UPI) }
  var reference by remember { mutableStateOf("") }
  var note by remember { mutableStateOf("") }
  var errorText by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = "Due: ${formatInrFromPaise(currentDuePaise.coerceAtLeast(0L))}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = amountInput,
          onValueChange = {
            amountInput = it
            errorText = null
          },
          label = { Text("Payment Amount (₹) *") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          modifier = Modifier.fillMaxWidth().testTag("supplier_payment_amount_input"),
        )
        if (currentDuePaise > 0L) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(
              onClick = { amountInput = formatPaiseForInput(currentDuePaise) },
              label = { Text("Full Due") },
            )
            AssistChip(
              onClick = { amountInput = formatPaiseForInput(currentDuePaise / 2L) },
              label = { Text("50% Partial") },
            )
          }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          PaymentMethod.entries.forEach { method ->
            FilterChip(
              selected = selectedMethod == method,
              onClick = { selectedMethod = method },
              label = { Text(method.label) },
            )
          }
        }
        OutlinedTextField(
          value = reference,
          onValueChange = { reference = it },
          label = { Text("UTR / Cheque / Ref (Optional)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = note,
          onValueChange = { note = it },
          label = { Text("Note (Optional)") },
          maxLines = 2,
          modifier = Modifier.fillMaxWidth(),
        )
        if (errorText != null) {
          Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val parsed = parseRupeesToPaise(amountInput)
          if (parsed == null || parsed <= 0L) {
            errorText = "Enter a valid amount greater than ₹0"
            return@Button
          }
          onConfirm(parsed, selectedMethod, reference, note) { err ->
            if (err != null) errorText = err else onDismiss()
          }
        },
        enabled = !isBusy,
        modifier = Modifier.testTag("supplier_payment_save_button"),
      ) {
        Text("Save Payment")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
fun ReverseSupplierPaymentDialog(
  payment: SupplierPayment,
  isBusy: Boolean,
  onConfirm: (reason: String, onError: (String?) -> Unit) -> Unit,
  onDismiss: () -> Unit,
) {
  var reason by remember { mutableStateOf("") }
  var errorText by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Reverse Supplier Payment") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text =
            "Keeps original payment (${formatInrFromPaise(payment.amountPaise)}) intact and appends a reversal record.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = reason,
          onValueChange = {
            reason = it
            errorText = null
          },
          label = { Text("Reason for reversal *") },
          isError = errorText != null,
          supportingText = errorText?.let { { Text(it) } },
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onConfirm(reason) { err -> if (err != null) errorText = err else onDismiss() }
        },
        enabled = !isBusy,
      ) {
        Text("Reverse Payment")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}
