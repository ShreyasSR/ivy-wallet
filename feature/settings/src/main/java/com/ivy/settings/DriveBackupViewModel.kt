package com.ivy.settings

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ivy.data.drive.BackupFrequency
import com.ivy.data.drive.BackupOutcome
import com.ivy.data.drive.DriveAccess
import com.ivy.data.drive.DriveAuth
import com.ivy.data.drive.DriveBackup
import com.ivy.data.drive.DriveBackupUseCase
import com.ivy.data.drive.DriveProblem
import com.ivy.data.drive.DriveResult
import com.ivy.data.drive.DriveStore
import com.ivy.ui.R
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject

@Suppress("DataClassDefaultValues") // the state before anything is loaded
data class DriveUiState(
    val connected: Boolean = false,
    val wifiOnly: Boolean = false,
    val frequency: BackupFrequency = BackupFrequency.Daily,
    /** Null if there's no backup yet. */
    val lastBackup: String? = null,
    val busy: Boolean = false,
    val message: String? = null,
    /** The backups to choose from while restoring. */
    val backups: List<DriveBackup>? = null,
)

@HiltViewModel
class DriveBackupViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val auth: DriveAuth,
    private val store: DriveStore,
    private val driveBackup: DriveBackupUseCase,
) : ViewModel() {
    var state by mutableStateOf(DriveUiState())
        private set

    /** Set when the user has to approve access. The screen opens it. */
    var consent by mutableStateOf<PendingIntent?>(null)
        private set

    init {
        refresh()
    }

    fun refresh() {
        state = state.copy(
            connected = store.enabled,
            wifiOnly = store.wifiOnly,
            frequency = store.frequency,
            lastBackup = store.lastSuccess.takeIf { it > 0 }?.let(::formatTime),
            message = store.problem?.let(::describe) ?: state.message
        )
    }

    fun connect() {
        run {
            when (val access = auth.authorize()) {
                is DriveAccess.Granted -> connected()
                is DriveAccess.NeedsConsent -> consent = access.consent
                DriveAccess.Unavailable -> show(R.string.drive_problem_failed)
            }
        }
    }

    fun consentOpened() {
        consent = null
    }

    fun onConsent(data: Intent?) {
        run {
            if (auth.fromConsent(data) is DriveAccess.Granted) {
                connected()
            } else {
                show(R.string.drive_not_granted)
            }
        }
    }

    fun backUpNow() {
        run {
            // ask for access again first, if it was lost
            val access = auth.authorize()
            if (access is DriveAccess.NeedsConsent) consent = access.consent else backUp()
        }
    }

    fun setWifiOnly(wifiOnly: Boolean) {
        store.wifiOnly = wifiOnly
        DriveBackupWorker.schedule(context, store)
        refresh()
    }

    fun setFrequency(frequency: BackupFrequency) {
        store.frequency = frequency
        DriveBackupWorker.schedule(context, store)
        refresh()
    }

    fun disconnect() {
        DriveBackupWorker.cancel(context)
        store.reset()
        state = DriveUiState()
    }

    fun chooseBackup() {
        run {
            when (val result = driveBackup.backups()) {
                is DriveResult.Success -> if (result.value.isEmpty()) {
                    show(R.string.drive_no_backups)
                } else {
                    state = state.copy(backups = result.value)
                }

                is DriveResult.Failure -> state = state.copy(message = describe(result.problem))
            }
        }
    }

    fun closeBackups() {
        state = state.copy(backups = null)
    }

    fun restore(backup: DriveBackup) {
        closeBackups()
        run {
            state = when (val result = driveBackup.restore(backup.id)) {
                is DriveResult.Success -> state.copy(
                    message = context.getString(
                        if (result.value.transactionsImported > 0) {
                            R.string.drive_restored
                        } else {
                            R.string.drive_restore_failed
                        },
                        result.value.transactionsImported
                    )
                )

                is DriveResult.Failure -> state.copy(message = describe(result.problem))
            }
        }
    }

    private suspend fun connected() {
        store.enabled = true
        DriveBackupWorker.schedule(context, store)
        refresh()
        backUp()
    }

    private suspend fun backUp() {
        val result = driveBackup.backUp(force = true)
        refresh()
        state = state.copy(
            message = when (result) {
                is DriveResult.Success -> context.getString(
                    if (result.value == BackupOutcome.NothingToBackUp) {
                        R.string.drive_nothing
                    } else {
                        R.string.drive_done
                    }
                )

                is DriveResult.Failure -> describe(result.problem)
            }
        )
    }

    private fun run(block: suspend () -> Unit) {
        if (state.busy) return
        state = state.copy(busy = true, message = null)
        viewModelScope.launch {
            try {
                block()
            } finally {
                state = state.copy(busy = false)
            }
        }
    }

    private fun show(message: Int) {
        state = state.copy(message = context.getString(message))
    }

    private fun describe(problem: DriveProblem): String = context.getString(
        when (problem) {
            DriveProblem.NeedsSignIn -> R.string.drive_problem_sign_in
            DriveProblem.Network -> R.string.drive_problem_network
            DriveProblem.Failed -> R.string.drive_problem_failed
        }
    )

    private fun formatTime(millis: Long): String =
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))
}
