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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.ledgerPalette
import com.example.ui.util.formatInrFromPaise
import com.example.ui.viewmodel.UdhaarFilter
import com.example.ui.viewmodel.UdhaarOverviewUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UdhaarOverviewScreen(
  state: UdhaarOverviewUiState,
  onSearchQueryChanged: (String) -> Unit,
  onFilterSelected: (UdhaarFilter) -> Unit,
  onOpenCustomerLedger: (String) -> Unit,
  onAddCustomer: () -> Unit,
  onOpenCustomersList: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = ledgerPalette()
  var selectedTab by remember { mutableIntStateOf(0) }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text(
              text = stringResource(R.string.module_udhaar),
              style = MaterialTheme.typography.titleLarge,
            )
            Text(
              text = "${state.stats.customersWithDueCount} with due · ${state.stats.totalEntriesCount} entries",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        actions = {
          IconButton(
            onClick = onOpenCustomersList,
            modifier = Modifier.testTag("udhaar_open_customers_button"),
          ) {
            Icon(Icons.Outlined.Group, contentDescription = "Open all customers")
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
      FloatingActionButton(
        onClick = onAddCustomer,
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        modifier = Modifier.testTag("udhaar_add_customer_fab"),
      ) {
        Icon(Icons.Outlined.PersonAdd, contentDescription = "Add customer")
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
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 92.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        // KPI Summary Card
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
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column {
                  Text(
                    text = "Total Receivable Udhaar",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text = formatInrFromPaise(state.stats.totalReceivableDuePaise),
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color =
                      if (state.stats.totalReceivableDuePaise > 0L) palette.debit
                      else palette.credit,
                    modifier = Modifier.testTag("udhaar_total_receivable"),
                  )
                }
                Box(
                  modifier =
                    Modifier.size(44.dp)
                      .clip(CircleShape)
                      .background(palette.debitContainer),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector = Icons.Outlined.AccountBalanceWallet,
                    contentDescription = null,
                    tint = palette.debit,
                  )
                }
              }

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Box(
                  modifier =
                    Modifier.weight(1f)
                      .background(palette.debitContainer, RoundedCornerShape(10.dp))
                      .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                  Column {
                    Text(
                      text = "Total Debits (Red)",
                      style = MaterialTheme.typography.labelSmall,
                      color = palette.onDebitContainer,
                    )
                    Text(
                      text = formatInrFromPaise(state.stats.totalDebitsPaise, includeDecimals = false),
                      style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                      color = palette.debit,
                    )
                  }
                }
                Box(
                  modifier =
                    Modifier.weight(1f)
                      .background(palette.creditContainer, RoundedCornerShape(10.dp))
                      .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                  Column {
                    Text(
                      text = "Total Credits (Green)",
                      style = MaterialTheme.typography.labelSmall,
                      color = palette.onCreditContainer,
                    )
                    Text(
                      text = formatInrFromPaise(state.stats.totalCreditsPaise, includeDecimals = false),
                      style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                      color = palette.credit,
                    )
                  }
                }
              }
            }
          }
        }

        item {
          OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onSearchQueryChanged,
            placeholder = { Text("Search customer, phone, or note") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
              if (state.searchQuery.isNotEmpty()) {
                IconButton(onClick = { onSearchQueryChanged("") }) {
                  Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                }
              }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().testTag("udhaar_search_input"),
          )
        }

        item {
          PrimaryTabRow(
            selectedTabIndex = selectedTab,
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)),
          ) {
            androidx.compose.material3.Tab(
              selected = selectedTab == 0,
              onClick = { selectedTab = 0 },
              text = { Text("Balances (${state.stats.activeCustomerCount})") },
              modifier = Modifier.testTag("udhaar_tab_balances"),
            )
            androidx.compose.material3.Tab(
              selected = selectedTab == 1,
              onClick = { selectedTab = 1 },
              text = { Text("Activity (${state.recentEntries.size})") },
              modifier = Modifier.testTag("udhaar_tab_activity"),
            )
          }
        }

        if (selectedTab == 0) {
          item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              items(UdhaarFilter.entries) { filter ->
                FilterChip(
                  selected = state.filter == filter,
                  onClick = { onFilterSelected(filter) },
                  label = { Text(filter.label) },
                  modifier = Modifier.testTag("udhaar_filter_${filter.name.lowercase()}"),
                )
              }
            }
          }

          if (state.customers.isEmpty()) {
            item {
              Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Icon(
                  imageVector = Icons.Outlined.AccountBalanceWallet,
                  contentDescription = null,
                  modifier = Modifier.size(34.dp),
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                  text =
                    if (state.filter == UdhaarFilter.WITH_DUE) "No pending Udhaar dues"
                    else "No matching customers",
                  style = MaterialTheme.typography.titleMedium,
                )
                Text(
                  text = "Tap + to add a customer and manage their debit/credit ledger.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          } else {
            items(state.customers, key = { it.id }) { customer ->
              CustomerListCard(
                customer = customer,
                onClick = { onOpenCustomerLedger(customer.id) },
              )
            }
          }
        } else {
          if (state.recentEntries.isEmpty()) {
            item {
              Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text(
                  text = "No Udhaar transactions yet",
                  style = MaterialTheme.typography.titleMedium,
                )
                Text(
                  text = "Open any customer profile to record debits, credit sales, or payments.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          } else {
            items(state.recentEntries, key = { it.id }) { entry ->
              LedgerEntryCard(
                entry = entry,
                showCustomerName = true,
                onClick = { onOpenCustomerLedger(entry.customerId) },
              )
            }
          }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
      }
    }
  }
}
