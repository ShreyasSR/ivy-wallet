package com.ivy.data.sheets

import android.content.Context
import com.ivy.data.drive.DriveProblem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject

/** What the sheet holds for a transaction. */
@Suppress("DataClassDefaultValues") // for what was saved before
@Serializable
data class SyncedRow(
    val hash: Int,
    // rows written before there were several tabs have none
    val tab: String = Destination.Grocery.tab
)

/** State of the sheet sync. Kept apart from other preferences, so it isn't part of a backup. */
class SheetStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences("sheet_sync", Context.MODE_PRIVATE)

    var spreadsheetId: String?
        get() = prefs.getString(SPREADSHEET, null)
        set(value) = prefs.edit().putString(SPREADSHEET, value).apply()

    var spreadsheetName: String?
        get() = prefs.getString(NAME, null)
        set(value) = prefs.edit().putString(NAME, value).apply()

    var categoryId: UUID?
        get() = prefs.getString(CATEGORY, null)?.let(UUID::fromString)
        set(value) = prefs.edit().putString(CATEGORY, value?.toString()).apply()

    /** Transactions which existed when syncing started. They're left alone. */
    var ignored: Set<String>
        get() = prefs.getStringSet(IGNORED, null).orEmpty()
        set(value) = prefs.edit().putStringSet(IGNORED, value).apply()

    var synced: Map<String, SyncedRow>
        get() = prefs.getString(SYNCED, null)
            ?.let { json.decodeFromString<Map<String, SyncedRow>>(it) }
            .orEmpty()
        set(value) = prefs.edit().putString(SYNCED, json.encodeToString(value)).apply()

    var lastSync: Long
        get() = prefs.getLong(LAST_SYNC, 0)
        set(value) = prefs.edit().putLong(LAST_SYNC, value).apply()

    var problem: DriveProblem?
        get() = DriveProblem.entries.firstOrNull { it.name == prefs.getString(PROBLEM, null) }
        set(value) = prefs.edit().putString(PROBLEM, value?.name).apply()

    val connected: Boolean get() = spreadsheetId != null && categoryId != null

    fun reset() {
        prefs.edit().clear().apply()
    }

    private val json = Json { ignoreUnknownKeys = true }

    companion object {
        private const val SPREADSHEET = "spreadsheet_id"
        private const val NAME = "spreadsheet_name"
        private const val CATEGORY = "category_id"
        private const val IGNORED = "ignored"
        private const val SYNCED = "synced"
        private const val LAST_SYNC = "last_sync"
        private const val PROBLEM = "problem"
    }
}
