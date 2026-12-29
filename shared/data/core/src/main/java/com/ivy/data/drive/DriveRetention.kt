package com.ivy.data.drive

import java.time.YearMonth
import java.time.ZoneId

/** Which backups to keep: the newest of each recent day and of each recent month. */
object DriveRetention {
    private const val DAYS = 30
    private const val MONTHS = 12

    fun toDelete(backups: List<DriveBackup>, zone: ZoneId): List<DriveBackup> {
        // If the newest one holds far less than an older one, something may have gone wrong
        // with the data, so nothing is removed.
        val newestFirst = backups.sortedByDescending { it.created }
        val newest = newestFirst.firstOrNull()
        if (newest == null || newest.transactions * 2 < backups.maxOf { it.transactions }) {
            return emptyList()
        }

        fun dayOf(backup: DriveBackup) = backup.created.atZone(zone).toLocalDate()
        val daily = newestFirst.distinctBy(::dayOf).take(DAYS)
        val monthly = newestFirst.distinctBy { YearMonth.from(dayOf(it)) }.take(MONTHS)
        val keep = (daily + monthly).mapTo(HashSet()) { it.id }
        return newestFirst.filterNot { it.id in keep }
    }
}
