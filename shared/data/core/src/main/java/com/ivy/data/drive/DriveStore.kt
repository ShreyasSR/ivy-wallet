package com.ivy.data.drive

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

enum class DriveProblem { NeedsSignIn, Network, Failed }

/** How often the data is backed up automatically. */
@Suppress("MagicNumber") // days
enum class BackupFrequency(val days: Long) { Off(0), Daily(1), Weekly(7), Monthly(30) }

/** State of the Drive backup. Kept apart from other preferences, so it isn't part of a backup. */
class DriveStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences("drive_backup", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean(ENABLED, false)
        set(value) = prefs.edit().putBoolean(ENABLED, value).apply()

    var frequency: BackupFrequency
        get() = BackupFrequency.entries.firstOrNull { it.name == prefs.getString(FREQUENCY, null) }
            ?: BackupFrequency.Daily
        set(value) = prefs.edit().putString(FREQUENCY, value.name).apply()

    var wifiOnly: Boolean
        get() = prefs.getBoolean(WIFI_ONLY, false)
        set(value) = prefs.edit().putBoolean(WIFI_ONLY, value).apply()

    /** Epoch millis of the last time Drive was known to hold the current data. Zero if never. */
    var lastSuccess: Long
        get() = prefs.getLong(LAST_SUCCESS, 0)
        set(value) = prefs.edit().putLong(LAST_SUCCESS, value).apply()

    var lastHash: String?
        get() = prefs.getString(LAST_HASH, null)
        set(value) = prefs.edit().putString(LAST_HASH, value).apply()

    var problem: DriveProblem?
        get() = DriveProblem.entries.firstOrNull { it.name == prefs.getString(PROBLEM, null) }
        set(value) = prefs.edit().putString(PROBLEM, value?.name).apply()

    fun reset() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val ENABLED = "enabled"
        private const val FREQUENCY = "frequency"
        private const val WIFI_ONLY = "wifi_only"
        private const val LAST_SUCCESS = "last_success"
        private const val LAST_HASH = "last_hash"
        private const val PROBLEM = "problem"
    }
}
