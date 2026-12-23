package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.PeriodChartPoint
import com.example.ui.components.SectionHeader

@Composable
fun ReportSectionCard(
  title: String,
  subtitle: String? = null,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  Card(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      SectionHeader(title = title, subtitle = subtitle)
      content()
    }
  }
}

@Composable
fun ReportKeyValueRow(
  label: String,
  value: String,
  valueColor: Color = MaterialTheme.colorScheme.onSurface,
  emphasize: Boolean = false,
) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style =
        if (emphasize) MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
        else MaterialTheme.typography.bodySmall,
      color =
        if (emphasize) MaterialTheme.colorScheme.onSurface
        else MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    Spacer(modifier = Modifier.width(12.dp))
    Text(
      text = value,
      style =
        if (emphasize) MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
        else MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
      color = valueColor,
    )
  }
}

@Composable
fun SalesPurchasesBarChart(
  series: List<PeriodChartPoint>,
  modifier: Modifier = Modifier,
) {
  val salesColor = MaterialTheme.colorScheme.primary
  val purchaseColor = MaterialTheme.colorScheme.secondary
  val baselineColor = MaterialTheme.colorScheme.outlineVariant
  val maxPaise = series.maxOfOrNull { maxOf(it.recordedSalesPaise, it.purchasesPaise) } ?: 0L

  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
      LegendDot(color = salesColor, label = "Recorded Sales")
      LegendDot(color = purchaseColor, label = "Confirmed Purchases")
    }

    if (series.isEmpty() || maxPaise <= 0L) {
      Text(
        text = "No recorded sales or confirmed purchases in this trend window yet.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 18.dp),
      )
      return@Column
    }

    Canvas(modifier = Modifier.fillMaxWidth().height(148.dp)) {
      val count = series.size
      val groupWidth = size.width / count
      val chartBottom = size.height - 6.dp.toPx()
      val chartHeight = chartBottom - 8.dp.toPx()

      // Baseline & midpoint guide
      drawLine(
        color = baselineColor,
        start = Offset(0f, chartBottom),
        end = Offset(size.width, chartBottom),
        strokeWidth = 1.dp.toPx(),
      )
      drawLine(
        color = baselineColor.copy(alpha = 0.45f),
        start = Offset(0f, chartBottom - chartHeight / 2f),
        end = Offset(size.width, chartBottom - chartHeight / 2f),
        strokeWidth = 1.dp.toPx(),
      )

      val barWidth = (groupWidth * 0.28f).coerceAtMost(24.dp.toPx())
      val gap = 3.dp.toPx()
      val radius = CornerRadius(4.dp.toPx(), 4.dp.toPx())

      series.forEachIndexed { index, pt ->
        val centerX = index * groupWidth + groupWidth / 2f
        val salesH =
          if (pt.recordedSalesPaise > 0L) {
            ((pt.recordedSalesPaise.toFloat() / maxPaise.toFloat()) * chartHeight).coerceAtLeast(3.dp.toPx())
          } else 0f
        val purH =
          if (pt.purchasesPaise > 0L) {
            ((pt.purchasesPaise.toFloat() / maxPaise.toFloat()) * chartHeight).coerceAtLeast(3.dp.toPx())
          } else 0f

        if (salesH > 0f) {
          drawRoundRect(
            color = salesColor,
            topLeft = Offset(centerX - barWidth - gap / 2f, chartBottom - salesH),
            size = Size(barWidth, salesH),
            cornerRadius = radius,
          )
        }
        if (purH > 0f) {
          drawRoundRect(
            color = purchaseColor,
            topLeft = Offset(centerX + gap / 2f, chartBottom - purH),
            size = Size(barWidth, purH),
            cornerRadius = radius,
          )
        }
      }
    }

    Row(modifier = Modifier.fillMaxWidth()) {
      series.forEach { pt ->
        Text(
          text = pt.label,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Clip,
          modifier = Modifier.weight(1f),
          textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
      }
    }
  }
}

@Composable
private fun LegendDot(color: Color, label: String) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(color))
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}
