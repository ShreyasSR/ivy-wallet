package com.ivy.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ivy.ui.R

@Composable
fun SheetSyncSetting() {
    val viewModel: SheetSyncViewModel = viewModel()
    val state = viewModel.state
    var dialogVisible by remember { mutableStateOf(false) }
    var choosingCategory by remember { mutableStateOf(false) }

    val picking = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { viewModel.onPicked(it.data) }
    val picker = viewModel.picker
    LaunchedEffect(picker) {
        if (picker != null) {
            picking.launch(IntentSenderRequest.Builder(picker.intentSender).build())
            viewModel.pickerOpened()
        }
    }

    SettingsDefaultButton(
        icon = R.drawable.ic_sync,
        text = stringResource(R.string.sheet_sync),
        iconPadding = 6.dp,
        description = if (state.connected) {
            stringResource(
                R.string.sheet_status,
                state.category?.name.orEmpty(),
                state.spreadsheet
            )
        } else {
            stringResource(R.string.sheet_off)
        }
    ) {
        viewModel.refresh()
        dialogVisible = true
    }

    if (choosingCategory) {
        CategoryDialog(
            categories = state.categories,
            onChoose = {
                viewModel.choose(it)
                choosingCategory = false
            },
            dismiss = { choosingCategory = false }
        )
    } else if (dialogVisible) {
        AlertDialog(
            onDismissRequest = { dialogVisible = false },
            title = { Text(stringResource(R.string.sheet_sync)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SheetDetails(
                        state = state,
                        onChooseCategory = { choosingCategory = true },
                        onSync = viewModel::sync,
                        onDisconnect = viewModel::disconnect
                    )
                }
            },
            confirmButton = {
                if (!state.connected) {
                    TextButton(
                        onClick = viewModel::openPicker,
                        enabled = !state.busy && state.category != null
                    ) {
                        Text(stringResource(R.string.sheet_choose))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { dialogVisible = false }) {
                    Text(stringResource(R.string.voice_close))
                }
            }
        )
    }
}

@Composable
private fun ColumnScope.SheetDetails(
    state: SheetUiState,
    onChooseCategory: () -> Unit,
    onSync: () -> Unit,
    onDisconnect: () -> Unit,
) {
    if (state.connected) {
        Text(
            stringResource(
                R.string.sheet_status,
                state.category?.name.orEmpty(),
                state.spreadsheet
            )
        )
        Text(
            state.lastSync?.let { stringResource(R.string.sheet_last, it) }
                ?: stringResource(R.string.sheet_never)
        )
    } else {
        Text(stringResource(R.string.sheet_explanation))
        TextButton(onClick = onChooseCategory) {
            Text(stringResource(R.string.sheet_category, state.category?.name ?: "-"))
        }
    }
    if (state.busy) {
        LinearProgressIndicator(Modifier.padding(top = 16.dp).fillMaxWidth())
    }
    state.message?.let { Text(modifier = Modifier.padding(top = 16.dp), text = it) }
    if (state.connected) {
        TextButton(onClick = onSync, enabled = !state.busy) {
            Text(stringResource(R.string.sheet_now))
        }
        TextButton(onClick = onDisconnect, enabled = !state.busy) {
            Text(stringResource(R.string.drive_disconnect))
        }
    }
}

@Suppress("UnstableCollections")
@Composable
private fun CategoryDialog(
    categories: List<SheetCategory>,
    onChoose: (SheetCategory) -> Unit,
    dismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = dismiss,
        text = {
            LazyColumn(Modifier.heightIn(max = 400.dp).testTag("sheet_categories")) {
                items(categories, key = { it.id }) {
                    Text(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onChoose(it) }
                            .padding(vertical = 12.dp),
                        text = it.name
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = dismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
