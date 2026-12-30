package com.ivy.settings

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ivy.data.db.dao.read.CategoryDao
import com.ivy.data.drive.DriveAuth
import com.ivy.data.drive.DriveProblem
import com.ivy.data.sheets.SheetStore
import com.ivy.data.sheets.SheetSyncUseCase
import com.ivy.ui.R
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import javax.inject.Inject

class SheetCategory(val id: UUID, val name: String)

@Suppress("DataClassDefaultValues") // the state before anything is loaded
data class SheetUiState(
    val connected: Boolean = false,
    val spreadsheet: String = "",
    val categories: List<SheetCategory> = emptyList(),
    val category: SheetCategory? = null,
    val lastSync: String? = null,
    val busy: Boolean = false,
    val message: String? = null,
)

@HiltViewModel
class SheetSyncViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val auth: DriveAuth,
    private val store: SheetStore,
    private val sheetSync: SheetSyncUseCase,
    private val scheduler: SheetSyncScheduler,
    private val categoryDao: CategoryDao,
) : ViewModel() {
    var state by mutableStateOf(SheetUiState())
        private set

    /** Set when the spreadsheet picker is to be opened. */
    var picker by mutableStateOf<PendingIntent?>(null)
        private set

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { load() }
    }

    fun choose(category: SheetCategory) {
        state = state.copy(category = category)
    }

    fun openPicker() {
        run {
            picker = auth.spreadsheetPicker()
            if (picker == null) show(R.string.sheet_connect_failed)
        }
    }

    fun pickerOpened() {
        picker = null
    }

    fun onPicked(data: Intent?) {
        val category = state.category ?: return
        val spreadsheet = auth.pickedFile(data) ?: return
        run {
            if (sheetSync.connect(spreadsheet, category.id) == null) {
                show(R.string.sheet_connect_failed)
            } else {
                scheduler.scheduleDaily()
                syncNow()
            }
        }
    }

    fun sync() {
        run { syncNow() }
    }

    fun disconnect() {
        scheduler.cancel()
        store.reset()
        state = state.copy(message = null)
        refresh()
    }

    private suspend fun syncNow() {
        val problem = sheetSync.sync { showSheetChange(context, it) }
        load()
        state = state.copy(
            message = context.getString(problem?.let(::describe) ?: R.string.sheet_done)
        )
    }

    private suspend fun load() {
        val categories = categoryDao.findAll()
            .map { SheetCategory(it.id, it.name) }
            .sortedBy { it.name.lowercase() }
        val chosen = store.categoryId
        state = state.copy(
            connected = store.connected,
            spreadsheet = store.spreadsheetName.orEmpty(),
            categories = categories,
            category = categories.firstOrNull { it.id == chosen }
                ?: state.category
                ?: categories.firstOrNull { it.name.contains("Grocer", ignoreCase = true) },
            lastSync = store.lastSync.takeIf { it > 0 }?.let {
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it))
            },
            message = store.problem?.let { context.getString(describe(it)) } ?: state.message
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

    private fun describe(problem: DriveProblem): Int = when (problem) {
        DriveProblem.NeedsSignIn -> R.string.sheet_problem_sign_in
        DriveProblem.Network -> R.string.sheet_problem_network
        DriveProblem.Failed -> R.string.sheet_problem_failed
    }
}
