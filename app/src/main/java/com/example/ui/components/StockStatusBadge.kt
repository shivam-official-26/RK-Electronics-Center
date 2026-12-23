package com.example.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.Product
import com.example.data.model.ProductUnit
import com.example.data.model.StockAlertStatus
import com.example.ui.util.formatIndianInteger

/**
 * Single consistent stock badge across Products, Stock, and Quick Stock Out.
 * CRITICAL INVARIANT: NOT_TRACKED products NEVER show 0, Low Stock, or Out of Stock.
 */
@Composable
fun StockStatusBadge(
  product: Product,
  modifier: Modifier = Modifier,
) {
  val status = product.stockAlertStatus
  val unitLabel = ProductUnit.displayLabel(product.unit)

  val (text, bg, fg) =
    when {
      product.isArchived ->
        Triple(
          "Archived",
          MaterialTheme.colorScheme.surfaceContainerHigh,
          MaterialTheme.colorScheme.onSurfaceVariant,
        )
      status == StockAlertStatus.NOT_TRACKED ->
        Triple(
          "Not Tracked",
          MaterialTheme.colorScheme.surfaceContainerHigh,
          MaterialTheme.colorScheme.onSurfaceVariant,
        )
      status == StockAlertStatus.OUT_OF_STOCK ->
        Triple(
          "Out of Stock (${formatIndianInteger(product.calculatedStock ?: 0)})",
          MaterialTheme.colorScheme.errorContainer,
          MaterialTheme.colorScheme.error,
        )
      status == StockAlertStatus.LOW_STOCK ->
        Triple(
          "Low · ${formatIndianInteger(product.calculatedStock ?: 0)} $unitLabel",
          MaterialTheme.colorScheme.secondaryContainer,
          MaterialTheme.colorScheme.secondary,
        )
      else ->
        Triple(
          "${formatIndianInteger(product.calculatedStock ?: 0)} $unitLabel",
          MaterialTheme.colorScheme.tertiaryContainer,
          MaterialTheme.colorScheme.tertiary,
        )
    }

  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(50),
    color = bg,
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
      color = fg,
      maxLines = 1,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
    )
  }
}
