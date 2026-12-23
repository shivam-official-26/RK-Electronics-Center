package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.Product
import com.example.data.model.ProductUnit
import com.example.data.model.QuickSaleAuditRecord
import com.example.data.model.QuickSaleRecord
import com.example.data.model.QuickSaleStatus
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.StockStatusBadge
import com.example.ui.util.formatIndianInteger
import com.example.ui.util.formatInrFromPaise
import com.example.ui.util.formatShortTimestamp
import com.example.ui.viewmodel.QuickOutCartItem
import com.example.ui.viewmodel.QuickStockOutEvent
import com.example.ui.viewmodel.QuickStockOutUiState
import com.example.ui.viewmodel.QuickStockOutViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickStockOutScreen(
  state: QuickStockOutUiState,
  viewModel: QuickStockOutViewModel,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val snackbarHostState = remember { SnackbarHostState() }

  LaunchedEffect(viewModel.events) {
    viewModel.events.collect { event ->
      when (event) {
        is QuickStockOutEvent.Message -> snackbarHostState.showSnackbar(event.text)
      }
    }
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
              text = "Quick Stock Out",
              style = MaterialTheme.typography.titleLarge,
            )
            Text(
              text = "No-Bill Sale · No customer or GST required",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        navigationIcon = {
          IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("quick_out_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.cd_back),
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
  ) { innerPadding ->
    Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
      PrimaryTabRow(
        selectedTabIndex = state.selectedTab,
        containerColor = MaterialTheme.colorScheme.surface,
      ) {
        Tab(
          selected = state.selectedTab == 0,
          onClick = { viewModel.onTabSelected(0) },
          text = { Text("Quick Out (${state.cartItems.size})") },
          modifier = Modifier.testTag("quick_out_tab_new"),
        )
        Tab(
          selected = state.selectedTab == 1,
          onClick = { viewModel.onTabSelected(1) },
          text = { Text("History (${state.history.size})") },
          modifier = Modifier.testTag("quick_out_tab_history"),
        )
      }

      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        if (state.selectedTab == 0) {
          QuickOutEntryTab(state = state, viewModel = viewModel)
        } else {
          QuickOutHistoryTab(state = state, viewModel = viewModel)
        }
      }
    }
  }

  state.undoDialog.transaction?.let { tx ->
    AlertDialog(
      onDismissRequest = { if (!state.undoDialog.isSubmitting) viewModel.dismissUndoDialog() },
      title = { Text("Undo ${tx.transactionCode}?") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text =
              "This marks the transaction as Undone (kept in audit history) and adds reversal stock movements for all TRACKED items. NOT TRACKED items remain unchanged.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = state.undoDialog.reason,
            onValueChange = viewModel::onUndoReasonChanged,
            label = { Text("Reason (Optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("quick_out_undo_reason_input"),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = viewModel::confirmUndo,
          enabled = !state.undoDialog.isSubmitting,
          modifier = Modifier.testTag("quick_out_undo_confirm_button"),
        ) {
          Text("Undo Transaction")
        }
      },
      dismissButton = {
        TextButton(
          onClick = viewModel::dismissUndoDialog,
          enabled = !state.undoDialog.isSubmitting,
        ) {
          Text("Cancel")
        }
      },
    )
  }
}

@Composable
private fun QuickOutEntryTab(
  state: QuickStockOutUiState,
  viewModel: QuickStockOutViewModel,
) {
  LazyColumn(
    modifier = Modifier.fillMaxSize().widthIn(max = 840.dp).imePadding(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    state.correctingTransaction?.let { original ->
      item {
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.secondaryContainer,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Correcting ${original.transactionCode}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
              )
              Text(
                text = "Saving reverses the original and logs a linked correction record.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
              )
            }
            TextButton(onClick = viewModel::cancelCorrection) {
              Text("Cancel")
            }
          }
        }
      }
    }

    item {
      OutlinedTextField(
        value = state.searchQuery,
        onValueChange = viewModel::onSearchQueryChanged,
        placeholder = { Text("Search name, SKU, barcode, brand, model, alias") },
        leadingIcon = { Icon(imageVector = Icons.Outlined.Search, contentDescription = null) },
        trailingIcon = {
          if (state.searchQuery.isNotEmpty()) {
            IconButton(onClick = { viewModel.onSearchQueryChanged("") }) {
              Icon(imageVector = Icons.Outlined.Close, contentDescription = "Clear search")
            }
          }
        },
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().testTag("quick_out_search_input"),
      )
    }

    // Selected Cart Items
    if (state.cartItems.isNotEmpty()) {
      item {
        SectionHeader(
          title = "Selected Items (${state.cartItems.size})",
          subtitle = "Total qty: ${state.totalQuantity} · No invoice or GST created",
        )
      }
      items(items = state.cartItems, key = { "cart_${it.productId}" }) { item ->
        QuickOutCartCard(
          item = item,
          onDecrement = { viewModel.adjustQuantity(item.productId, -1) },
          onIncrement = { viewModel.adjustQuantity(item.productId, 1) },
          onAddFive = { viewModel.adjustQuantity(item.productId, 5) },
          onAddTen = { viewModel.adjustQuantity(item.productId, 10) },
          onQuantityTextChanged = { viewModel.setQuantity(item.productId, it) },
          onPriceChanged = { viewModel.onItemPriceChanged(item.productId, it) },
          onRemove = { viewModel.removeItem(item.productId) },
        )
      }

      item {
        OutlinedTextField(
          value = state.notes,
          onValueChange = viewModel::onNotesChanged,
          label = { Text("Notes (Optional)") },
          placeholder = { Text("e.g., Counter cash sale, technician pickup") },
          maxLines = 2,
          modifier = Modifier.fillMaxWidth().testTag("quick_out_notes_input"),
        )
      }

      if (state.correctingTransaction != null) {
        item {
          OutlinedTextField(
            value = state.correctionReason,
            onValueChange = viewModel::onCorrectionReasonChanged,
            label = { Text("Correction Reason (Optional)") },
            placeholder = { Text("e.g., Wrong quantity entered") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("quick_out_correction_reason_input"),
          )
        }
      }

      item {
        if (state.error != null) {
          Text(
            text = state.error,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
          Spacer(modifier = Modifier.height(6.dp))
        }

        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = MaterialTheme.shapes.medium,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column {
                Text(
                  text = "${state.cartItems.size} item(s) · Qty ${state.totalQuantity}",
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = "Deducts stock for Tracked items only",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Text(
                text =
                  if (state.hasAnyPricedItem) formatInrFromPaise(state.totalPricedAmountPaise)
                  else "No price",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
              )
            }

            Button(
              onClick = viewModel::submitQuickStockOut,
              enabled = !state.isSaving,
              modifier = Modifier.fillMaxWidth().height(50.dp).testTag("quick_out_submit_button"),
              shape = MaterialTheme.shapes.medium,
            ) {
              if (state.isSaving) {
                CircularProgressIndicator(
                  modifier = Modifier.size(18.dp),
                  strokeWidth = 2.dp,
                  color = MaterialTheme.colorScheme.onPrimary,
                )
              } else {
                Icon(
                  imageVector = Icons.Outlined.FlashOn,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
              }
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                if (state.correctingTransaction != null) "Save Correction"
                else "Record Quick Stock Out"
              )
            }
          }
        }
      }
    }

    // Product picker list
    item {
      SectionHeader(
        title = "Tap to Add Product",
        subtitle = "Supports both Tracked and Not Tracked products",
      )
    }

    if (state.availableProducts.isEmpty()) {
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = MaterialTheme.shapes.medium,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Text(
            text =
              if (state.searchQuery.isBlank()) "No active products yet. Add products first to use Quick Stock Out."
              else "No products match your search.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
          )
        }
      }
    } else {
      items(items = state.availableProducts, key = { "pick_${it.id}" }) { product ->
        val inCartQty = state.cartItems.firstOrNull { it.productId == product.id }?.quantity ?: 0
        QuickPickProductRow(
          product = product,
          inCartQty = inCartQty,
          onClick = { viewModel.addOrIncrementProduct(product) },
        )
      }
    }

    item { Spacer(modifier = Modifier.height(16.dp)) }
  }
}

@Composable
private fun QuickPickProductRow(
  product: Product,
  inCartQty: Int,
  onClick: () -> Unit,
) {
  Card(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth().testTag("quick_out_pick_${product.id}"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border =
      BorderStroke(
        width = if (inCartQty > 0) 1.5.dp else 1.dp,
        color =
          if (inCartQty > 0) MaterialTheme.colorScheme.primary
          else MaterialTheme.colorScheme.outlineVariant,
      ),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
          text = product.name,
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        val meta =
          listOf(product.categoryName, product.brand, product.sku)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
        if (meta.isNotBlank()) {
          Text(
            text = meta,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        StockStatusBadge(product = product)
      }
      if (inCartQty > 0) {
        Surface(
          shape = RoundedCornerShape(50),
          color = MaterialTheme.colorScheme.primary,
        ) {
          Text(
            text = "×$inCartQty",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      } else {
        Icon(
          imageVector = Icons.Filled.Add,
          contentDescription = "Add ${product.name}",
          tint = MaterialTheme.colorScheme.primary,
        )
      }
    }
  }
}

@Composable
private fun QuickOutCartCard(
  item: QuickOutCartItem,
  onDecrement: () -> Unit,
  onIncrement: () -> Unit,
  onAddFive: () -> Unit,
  onAddTen: () -> Unit,
  onQuantityTextChanged: (String) -> Unit,
  onPriceChanged: (String) -> Unit,
  onRemove: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth().testTag("quick_out_cart_${item.productId}"),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = item.productName,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text =
              if (item.isTracked) {
                val stockInfo = item.currentCalculatedStock?.let { "Current: $it" } ?: "Tracked"
                "$stockInfo · Deducts on save (${ProductUnit.displayLabel(item.productUnit)})"
              } else {
                "Not Tracked · History only (no stock deduction)"
              },
            style = MaterialTheme.typography.labelSmall,
            color =
              if (item.isTracked) MaterialTheme.colorScheme.primary
              else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(
          onClick = onRemove,
          modifier = Modifier.testTag("quick_out_remove_${item.productId}"),
        ) {
          Icon(imageVector = Icons.Outlined.Delete, contentDescription = "Remove item")
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        IconButton(
          onClick = onDecrement,
          modifier = Modifier.testTag("quick_out_dec_${item.productId}"),
        ) {
          Icon(imageVector = Icons.Filled.Remove, contentDescription = "Decrease quantity")
        }
        OutlinedTextField(
          value = item.quantity.toString(),
          onValueChange = onQuantityTextChanged,
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          modifier = Modifier.width(68.dp).testTag("quick_out_qty_${item.productId}"),
        )
        IconButton(
          onClick = onIncrement,
          modifier = Modifier.testTag("quick_out_inc_${item.productId}"),
        ) {
          Icon(imageVector = Icons.Filled.Add, contentDescription = "Increase quantity")
        }
        OutlinedButton(
          onClick = onAddFive,
          contentPadding = PaddingValues(horizontal = 8.dp),
          modifier = Modifier.height(48.dp).testTag("quick_out_plus5_${item.productId}"),
        ) {
          Text("+5")
        }
        OutlinedButton(
          onClick = onAddTen,
          contentPadding = PaddingValues(horizontal = 8.dp),
          modifier = Modifier.height(48.dp).testTag("quick_out_plus10_${item.productId}"),
        ) {
          Text("+10")
        }
      }

      OutlinedTextField(
        value = item.priceText,
        onValueChange = onPriceChanged,
        label = { Text("Selling Price per Unit (Optional)") },
        prefix = { Text("₹ ") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth().testTag("quick_out_price_${item.productId}"),
      )
    }
  }
}

@Composable
private fun QuickOutHistoryTab(
  state: QuickStockOutUiState,
  viewModel: QuickStockOutViewModel,
) {
  LazyColumn(
    modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    if (state.history.isEmpty()) {
      item {
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = MaterialTheme.shapes.large,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Outlined.History,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(32.dp),
            )
            Text("No Quick Stock Out records yet", style = MaterialTheme.typography.titleMedium)
            Text(
              "Both tracked and untracked quick sales appear here with full transaction IDs and undo/correction audit logs.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    } else {
      items(items = state.history, key = { it.id }) { record ->
        QuickSaleHistoryCard(
          record = record,
          onCorrect = { viewModel.startCorrection(record) },
          onUndo = { viewModel.requestUndo(record) },
        )
      }
    }

    if (state.auditLogs.isNotEmpty()) {
      item {
        Spacer(modifier = Modifier.height(6.dp))
        SectionHeader(title = "Audit Trail")
      }
      items(items = state.auditLogs, key = { it.id }) { log ->
        AuditLogRow(log = log)
      }
    }

    item { Spacer(modifier = Modifier.height(16.dp)) }
  }
}

@Composable
private fun QuickSaleHistoryCard(
  record: QuickSaleRecord,
  onCorrect: () -> Unit,
  onUndo: () -> Unit,
) {
  val (pillBg, pillFg) =
    when (record.status) {
      QuickSaleStatus.COMPLETED ->
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.tertiary
      QuickSaleStatus.UNDONE ->
        MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.error
      QuickSaleStatus.CORRECTED ->
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.secondary
    }

  Card(
    modifier = Modifier.fillMaxWidth().testTag("quick_out_history_${record.id}"),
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
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column {
          Text(
            text = record.transactionCode,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = formatShortTimestamp(record.recordedAt),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        StatusPill(text = record.status.label, containerColor = pillBg, contentColor = pillFg)
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      record.items.forEach { item ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "${formatIndianInteger(item.quantity)}× ${item.productName}",
              style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text =
                if (item.wasTracked) "Tracked (stock deducted)"
                else "Not Tracked (history only)",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (item.lineTotalPaise != null) {
            Text(
              text = formatInrFromPaise(item.lineTotalPaise),
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
        }
      }

      if (record.notes.isNotBlank()) {
        Text(
          text = "Note: ${record.notes}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      if (record.auditNote.isNotBlank() && record.status != QuickSaleStatus.COMPLETED) {
        Text(
          text = "Audit: ${record.auditNote}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.secondary,
        )
      }

      if (record.hasPricedItems) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("Recorded Total", style = MaterialTheme.typography.labelMedium)
          Text(
            text = formatInrFromPaise(record.totalAmountPaise),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
          )
        }
      }

      if (record.status == QuickSaleStatus.COMPLETED) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = onCorrect,
            modifier = Modifier.weight(1f).height(48.dp).testTag("quick_out_correct_${record.id}"),
          ) {
            Icon(imageVector = Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Correct")
          }
          OutlinedButton(
            onClick = onUndo,
            modifier = Modifier.weight(1f).height(48.dp).testTag("quick_out_undo_${record.id}"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.Undo,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Undo")
          }
        }
      }
    }
  }
}

@Composable
private fun AuditLogRow(log: QuickSaleAuditRecord) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.small,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = log.action,
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
          color = MaterialTheme.colorScheme.primary,
        )
        Text(
          text = formatShortTimestamp(log.recordedAt),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Text(text = log.summary, style = MaterialTheme.typography.bodySmall)
      if (log.reason.isNotBlank()) {
        Text(
          text = "Reason: ${log.reason}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}
