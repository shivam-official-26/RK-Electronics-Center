package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import com.example.ui.util.formatSignedBalanceInr
import com.example.ui.viewmodel.SupplierFormUiState
import com.example.ui.viewmodel.SupplierFormViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupplierFormScreen(
  state: SupplierFormUiState,
  viewModel: SupplierFormViewModel,
  onSaved: (supplierId: String, isEdit: Boolean) -> Unit,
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
            text = if (state.isEditMode) "Edit Supplier" else "New Supplier",
            style = MaterialTheme.typography.titleLarge,
          )
        },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("supplier_form_back")) {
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
            Text("Supplier Details", style = MaterialTheme.typography.titleMedium)

            OutlinedTextField(
              value = state.name,
              onValueChange = viewModel::onNameChanged,
              label = { Text("Supplier / Firm Name *") },
              isError = state.nameError != null,
              supportingText = state.nameError?.let { { Text(it) } },
              singleLine = true,
              keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
              modifier = Modifier.fillMaxWidth().testTag("supplier_name_input"),
            )

            OutlinedTextField(
              value = state.contactPerson,
              onValueChange = viewModel::onContactPersonChanged,
              label = { Text("Contact Person (Optional)") },
              singleLine = true,
              keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
              modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
              value = state.phone,
              onValueChange = viewModel::onPhoneChanged,
              label = { Text("Phone Number (Optional)") },
              isError = state.phoneError != null,
              supportingText = state.phoneError?.let { { Text(it) } },
              singleLine = true,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
              modifier = Modifier.fillMaxWidth().testTag("supplier_phone_input"),
            )

            OutlinedTextField(
              value = state.gstin,
              onValueChange = viewModel::onGstinChanged,
              label = { Text("GSTIN (Optional)") },
              singleLine = true,
              keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
              modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
              value = state.email,
              onValueChange = viewModel::onEmailChanged,
              label = { Text("Email (Optional)") },
              singleLine = true,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
              modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
              value = state.address,
              onValueChange = viewModel::onAddressChanged,
              label = { Text("Address (Optional)") },
              maxLines = 2,
              modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
              value = state.cityState,
              onValueChange = viewModel::onCityStateChanged,
              label = { Text("City & State (Optional)") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }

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
            Text("Opening Payable Balance", style = MaterialTheme.typography.titleMedium)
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
                Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(20.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = formatSignedBalanceInr(state.existingOpeningBalancePaise),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                  )
                  Text(
                    text = "Opening balance is locked after creation to preserve accounting history.",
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
                  Text("We Owe Supplier")
                }
                SegmentedButton(
                  selected = state.openingIsAdvance,
                  onClick = { viewModel.onOpeningDirectionChanged(true) },
                  shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                ) {
                  Text("Advance Paid")
                }
              }
              OutlinedTextField(
                value = state.openingBalanceInput,
                onValueChange = viewModel::onOpeningBalanceChanged,
                label = { Text("Opening Balance (₹, Optional)") },
                placeholder = { Text("0.00") },
                isError = state.openingBalanceError != null,
                supportingText = state.openingBalanceError?.let { { Text(it) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth().testTag("supplier_opening_balance_input"),
              )
            }
          }
        }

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
            Text("Notes (Optional)", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
              value = state.notes,
              onValueChange = viewModel::onNotesChanged,
              label = { Text("Payment terms, credit period, bank info") },
              minLines = 2,
              maxLines = 4,
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }

        Button(
          onClick = { viewModel.save(onSaved) },
          enabled = !state.isSaving,
          modifier = Modifier.fillMaxWidth().height(52.dp).testTag("supplier_save_button"),
        ) {
          if (state.isSaving) {
            CircularProgressIndicator(
              modifier = Modifier.size(20.dp),
              color = MaterialTheme.colorScheme.onPrimary,
              strokeWidth = 2.dp,
            )
          } else {
            Text(if (state.isEditMode) "Save Changes" else "Create Supplier")
          }
        }

        Spacer(modifier = Modifier.height(16.dp))
      }
    }
  }
}
