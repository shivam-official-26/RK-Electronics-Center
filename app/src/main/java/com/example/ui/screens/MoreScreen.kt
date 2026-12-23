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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.FolderShared
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.DashboardSummary
import com.example.data.model.ModuleType
import com.example.ui.components.SectionHeader
import com.example.ui.components.accentContainerColor
import com.example.ui.components.accentContentColor
import com.example.ui.components.icon

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreScreen(
  summary: DashboardSummary,
  sharedDocsAttentionCount: Int = 0,
  onOpenModule: (ModuleType) -> Unit,
  onOpenQuickStockOut: () -> Unit,
  onOpenSharedDocuments: () -> Unit,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val operationalModules =
    listOf(ModuleType.CATEGORIES, ModuleType.CUSTOMERS, ModuleType.STOCK, ModuleType.PURCHASES)

  Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    TopAppBar(
      title = {
        Text(
          text = stringResource(R.string.more_title),
          style = MaterialTheme.typography.titleLarge,
        )
      },
      colors =
        TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.surface,
          titleContentColor = MaterialTheme.colorScheme.onSurface,
        ),
    )

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 760.dp),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        item {
          Text(
            text = stringResource(R.string.more_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        item {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeader(title = stringResource(R.string.more_section_operations))
            MoreListCard(
              title = "Quick Stock Out / No-Bill Sale",
              subtitle = "Fast multi-item counter deduction without GST or customer",
              badgeText = summary.completedQuickSaleCount.toString(),
              icon = Icons.Outlined.FlashOn,
              iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
              iconTint = MaterialTheme.colorScheme.primary,
              onClick = onOpenQuickStockOut,
              testTag = "more_item_quick_stock_out",
            )
            operationalModules.forEach { module ->
              MoreListCard(
                title = stringResource(module.titleRes),
                subtitle = module.shortSubtitle,
                badgeText = summary.recordCountFor(module).toString(),
                icon = module.icon(),
                iconContainerColor = accentContainerColor(module.accent),
                iconTint = accentContentColor(module.accent),
                onClick = { onOpenModule(module) },
                testTag = "more_item_${module.name.lowercase()}",
              )
            }
          }
        }

        item {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeader(title = stringResource(R.string.more_section_analytics))
            MoreListCard(
              title = stringResource(ModuleType.REPORTS.titleRes),
              subtitle = ModuleType.REPORTS.shortSubtitle,
              badgeText = summary.recordCountFor(ModuleType.REPORTS).toString(),
              icon = ModuleType.REPORTS.icon(),
              iconContainerColor = accentContainerColor(ModuleType.REPORTS.accent),
              iconTint = accentContentColor(ModuleType.REPORTS.accent),
              onClick = { onOpenModule(ModuleType.REPORTS) },
              testTag = "more_item_reports",
            )
            MoreListCard(
              title = stringResource(R.string.shared_docs_title),
              subtitle = stringResource(R.string.shared_docs_subtitle),
              badgeText =
                if (sharedDocsAttentionCount > 0) "$sharedDocsAttentionCount queued" else null,
              icon = Icons.Outlined.FolderShared,
              iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
              iconTint = MaterialTheme.colorScheme.primary,
              onClick = onOpenSharedDocuments,
              testTag = "more_item_shared_documents",
            )
            MoreListCard(
              title = stringResource(R.string.settings_title),
              subtitle = "Shop profile, device label, theme & local Room status",
              badgeText = null,
              icon = Icons.Outlined.Settings,
              iconContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
              iconTint = MaterialTheme.colorScheme.onSurface,
              onClick = onOpenSettings,
              testTag = "more_item_settings",
            )
          }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
      }
    }
  }
}

@Composable
private fun MoreListCard(
  title: String,
  subtitle: String,
  badgeText: String?,
  icon: ImageVector,
  iconContainerColor: Color,
  iconTint: Color,
  onClick: () -> Unit,
  testTag: String,
) {
  Card(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth().testTag(testTag),
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
            .background(iconContainerColor),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = title,
          tint = iconTint,
          modifier = Modifier.size(22.dp),
        )
      }
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (badgeText != null) {
        Surface(
          shape = RoundedCornerShape(50),
          color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
          Text(
            text = badgeText,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
          )
        }
      }
      Icon(
        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
