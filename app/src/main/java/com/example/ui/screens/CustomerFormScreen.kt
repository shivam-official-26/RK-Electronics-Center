package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.CustomerType
import com.example.ui.util.formatSignedBalanceInr
import com.example.ui.viewmodel.CustomerFormUiState
import com.example.ui.viewmodel.CustomerFormViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CustomerFormScreen(
  state: CustomerFormUiState,
  viewModel: CustomerFormViewModel,
  onSaved: (customerId: String, isEdit: Boolean) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = if (state.isEditMode) "Edit Customer" else "New Customer",
            style = MaterialTheme.typography.titleLarge,
          )
        },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("customer_form_back_button")) {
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
      Column(
        modifier =
          Modifier.fillMaxSize()
            .widthIn(max = 720.dp)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        if (state.generalError != null) {
          Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = state.generalError,
              color = MaterialTheme.colorScheme.onErrorContainer,
              style = MaterialTheme.typography.bodySmall,
              modifier = Modifier.padding(12.dp),
            )
          }
        }

        // Identity section
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(text = "Customer Profile", style = MaterialTheme.typography.titleMedium)

            OutlinedTextField(
              value = state.name,
              onValueChange = viewModel::onNameChanged,
              label = { Text("Customer Name *") },
              isError = state.nameError != null,
              supportingText = state.nameError?.let { { Text(it) } },
              singleLine = true,
              keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
              modifier = Modifier.fillMaxWidth().testTag("customer_name_input"),
            )

            OutlinedTextField(
              value = state.phone,
              onValueChange = viewModel::onPhoneChanged,
              label = { Text("Phone Number *") },
              placeholder = { Text("e.g., 9876543210") },
              isError = state.phoneError != null,
              supportingText = state.phoneError?.let { { Text(it) } },
              singleLine = true,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
              modifier = Modifier.fillMaxWidth().testTag("customer_phone_input"),
            )

            OutlinedTextField(
              value = state.address,
              onValueChange = viewModel::onAddressChanged,
              label = { Text("Address (Optional)") },
              maxLines = 3,
              keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
              modifier = Modifier.fillMaxWidth().testTag("customer_address_input"),
            )
          }
        }

        // Customer Type
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(text = "Customer Type", style = MaterialTheme.typography.titleMedium)
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              CustomerType.entries.forEach { type ->
                FilterChip(
                  selected = state.customerType == type,
                  onClick = { viewModel.onCustomerTypeSelected(type) },
                  label = { Text(type.label) },
                  modifier = Modifier.testTag("customer_type_${type.name.lowercase()}"),
                )
              }
            }
          }
        }

        // Opening Balance
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(text = "Opening Balance", style = MaterialTheme.typography.titleMedium)
            if (state.isEditMode) {
              Row(
                modifier =
                  Modifier.fillMaxWidth()
                    .background(
                      MaterialTheme.colorScheme.surfaceContainer,
                      RoundedCornerShape(10.dp),
                    )
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                  imageVector = Icons.Outlined.Lock,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = formatSignedBalanceInr(state.existingOpeningBalancePaise),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                  )
                  Text(
                    text =
                      "Opening balance is locked after creation to protect financial history. Use a Debit or Credit Adjustment inside the ledger to change a balance.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            } else {
              SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                  selected = !state.openingIsAdvance,
                  onClick = { viewModel.onOpeningDirectionChanged(false) },
                  shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                ) {
                  Text("Owes Shop (Dr)")
                }
                SegmentedButton(
                  selected = state.openingIsAdvance,
                  onClick = { viewModel.onOpeningDirectionChanged(true) },
                  shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                ) {
                  Text("Advance (Cr)")
                }
              }
              OutlinedTextField(
                value = state.openingBalanceInput,
                onValueChange = viewModel::onOpeningBalanceChanged,
                label = { Text("Opening Balance (₹, Optional)") },
                placeholder = { Text("0.00") },
                isError = state.openingBalanceError != null,
                supportingText =
                  state.openingBalanceError?.let { { Text(it) } }
                    ?: {
                      Text("Leave blank if starting from ₹0.00. Locked once saved.")
                    },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth().testTag("customer_opening_balance_input"),
              )
            }
          }
        }

        // Notes
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(text = "Notes (Optional)", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
              value = state.notes,
              onValueChange = viewModel::onNotesChanged,
              label = { Text("Credit terms, landmarks, or remarks") },
              minLines = 2,
              maxLines = 4,
              keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
              modifier = Modifier.fillMaxWidth().testTag("customer_notes_input"),
            )
          }
        }

        Button(
          onClick = { viewModel.save(onSaved) },
          enabled = !state.isSaving,
          modifier = Modifier.fillMaxWidth().height(52.dp).testTag("customer_save_button"),
        ) {
          if (state.isSaving) {
            CircularProgressIndicator(
              modifier = Modifier.size(20.dp),
              color = MaterialTheme.colorScheme.onPrimary,
              strokeWidth = 2.dp,
            )
          } else {
            Text(if (state.isEditMode) "Save Changes" else "Create Customer & Open Ledger")
          }
        }

        Spacer(modifier = Modifier.height(16.dp))
      }
    }
  }
}
