package com.ivy.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ivy.data.drive.BackupFrequency
import com.ivy.data.drive.DriveBackup
import com.ivy.ui.R
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun DriveBackupSetting() {
    val viewModel: DriveBackupViewModel = viewModel()
    val state = viewModel.state
    var dialogVisible by remember { mutableStateOf(false) }

    val notifications = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { viewModel.connect() }
    val consent = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { viewModel.onConsent(it.data) }

    val pendingConsent = viewModel.consent
    LaunchedEffect(pendingConsent) {
        if (pendingConsent != null) {
            consent.launch(IntentSenderRequest.Builder(pendingConsent.intentSender).build())
            viewModel.consentOpened()
        }
    }

    SettingsDefaultButton(
        icon = R.drawable.ic_vue_brands_drive,
        text = stringResource(R.string.drive_backup),
        iconPadding = 6.dp,
        description = status(state)
    ) {
        viewModel.refresh()
        dialogVisible = true
    }

    val backups = state.backups
    if (backups != null) {
        RestoreDialog(
            backups = backups,
            onRestore = viewModel::restore,
            dismiss = viewModel::closeBackups
        )
    } else if (dialogVisible) {
        DriveDialog(
            state = state,
            onConnect = {
                // notifications tell about failed backups; connect whatever the answer
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    viewModel.connect()
                }
            },
            onBackUp = viewModel::backUpNow,
            onRestore = viewModel::chooseBackup,
            onWifiOnlyChange = viewModel::setWifiOnly,
            onFrequencyChange = viewModel::setFrequency,
            onDisconnect = viewModel::disconnect,
            dismiss = { dialogVisible = false }
        )
    }
}

@Composable
private fun status(state: DriveUiState): String = when {
    !state.connected -> stringResource(R.string.drive_off)
    else -> {
        val auto = stringResource(R.string.drive_auto_status, label(state.frequency))
        val last = state.lastBackup?.let { stringResource(R.string.drive_last, it) }
            ?: stringResource(R.string.drive_never)
        "$auto\n$last"
    }
}

@Composable
private fun label(frequency: BackupFrequency): String = stringResource(
    when (frequency) {
        BackupFrequency.Off -> R.string.drive_off
        BackupFrequency.Daily -> R.string.drive_daily
        BackupFrequency.Weekly -> R.string.drive_weekly
        BackupFrequency.Monthly -> R.string.drive_monthly
    }
)

@Composable
private fun DriveDialog(
    state: DriveUiState,
    onConnect: () -> Unit,
    onBackUp: () -> Unit,
    onRestore: () -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit,
    onFrequencyChange: (BackupFrequency) -> Unit,
    onDisconnect: () -> Unit,
    dismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.drive_backup)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    if (state.connected) status(state) else stringResource(R.string.drive_explanation)
                )
                if (state.busy) {
                    LinearProgressIndicator(Modifier.padding(top = 16.dp).fillMaxWidth())
                }
                state.message?.let { Text(modifier = Modifier.padding(top = 16.dp), text = it) }
                if (state.connected) {
                    ConnectedActions(
                        state = state,
                        onBackUp = onBackUp,
                        onRestore = onRestore,
                        onWifiOnlyChange = onWifiOnlyChange,
                        onFrequencyChange = onFrequencyChange,
                        onDisconnect = onDisconnect
                    )
                }
            }
        },
        confirmButton = {
            if (!state.connected) {
                TextButton(onClick = onConnect, enabled = !state.busy) {
                    Text(stringResource(R.string.drive_connect))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = dismiss) {
                Text(stringResource(R.string.voice_close))
            }
        }
    )
}

@Composable
private fun ColumnScope.ConnectedActions(
    state: DriveUiState,
    onBackUp: () -> Unit,
    onRestore: () -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit,
    onFrequencyChange: (BackupFrequency) -> Unit,
    onDisconnect: () -> Unit,
) {
    Text(
        modifier = Modifier.padding(top = 16.dp),
        text = stringResource(R.string.drive_auto),
        fontWeight = FontWeight.Bold
    )
    BackupFrequency.entries.forEach {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectable(selected = it == state.frequency) { onFrequencyChange(it) }
                .testTag("drive_frequency_${it.name}")
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = it == state.frequency, onClick = null)
            Text(modifier = Modifier.padding(start = 12.dp), text = label(it))
        }
    }
    if (state.frequency != BackupFrequency.Off) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(stringResource(R.string.drive_wifi_only))
            Switch(checked = state.wifiOnly, onCheckedChange = onWifiOnlyChange)
        }
    }
    TextButton(onClick = onBackUp, enabled = !state.busy) {
        Text(stringResource(R.string.drive_back_up_now))
    }
    TextButton(onClick = onRestore, enabled = !state.busy) {
        Text(stringResource(R.string.drive_restore))
    }
    TextButton(onClick = onDisconnect, enabled = !state.busy) {
        Text(stringResource(R.string.drive_disconnect))
    }
}

@Suppress("UnstableCollections")
@Composable
private fun RestoreDialog(
    backups: List<DriveBackup>,
    onRestore: (DriveBackup) -> Unit,
    dismiss: () -> Unit,
) {
    var chosen by remember { mutableStateOf<DriveBackup?>(null) }
    val format = remember {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withZone(ZoneId.systemDefault())
    }
    val selected = chosen

    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.drive_restore)) },
        text = {
            if (selected == null) {
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(backups, key = { it.id }) {
                        Text(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { chosen = it }
                                .padding(vertical = 12.dp),
                            text = stringResource(
                                R.string.drive_backup_entry,
                                format.format(it.created),
                                it.transactions
                            )
                        )
                    }
                }
            } else {
                Text(
                    stringResource(R.string.drive_restore_confirm, format.format(selected.created))
                )
            }
        },
        confirmButton = {
            if (selected != null) {
                TextButton(onClick = { onRestore(selected) }) {
                    Text(stringResource(R.string.drive_restore))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = dismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
