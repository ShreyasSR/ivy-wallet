package com.ivy.settings

import android.content.Context
import androidx.room.InvalidationTracker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ivy.data.db.IvyRoomDatabase
import com.ivy.data.drive.DriveProblem
import com.ivy.data.sheets.SheetStore
import com.ivy.data.sheets.SheetSyncUseCase
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Syncs the sheet shortly after transactions change, and once a day so that a new month's
 * tab appears and missed changes are caught up.
 */
@Singleton
class SheetSyncScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: IvyRoomDatabase,
    private val store: SheetStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var pause: Job? = null

    /** Call once per process. */
    fun start() {
        database.invalidationTracker.addObserver(
            object : InvalidationTracker.Observer("transactions") {
                override fun onInvalidated(tables: Set<String>) {
                    if (store.connected) syncSoon()
                }
            }
        )
        if (store.connected) scheduleDaily()
    }

    fun syncSoon() {
        // waits for a pause, as the edit screen saves with every change
        pause?.cancel()
        pause = scope.launch {
            delay(PAUSE_MILLIS)
            syncNow()
        }
    }

    private fun syncNow() {
        val request = OneTimeWorkRequestBuilder<SheetSyncWorker>()
            .setConstraints(online())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_MINUTES, TimeUnit.MINUTES)
            .build()
        // appended, so that a sync which is running isn't interrupted
        WorkManager.getInstance(context)
            .enqueueUniqueWork(SOON, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    fun scheduleDaily() {
        val request = PeriodicWorkRequestBuilder<SheetSyncWorker>(1, TimeUnit.DAYS)
            .setConstraints(online())
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(DAILY, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun cancel() {
        WorkManager.getInstance(context).cancelUniqueWork(SOON)
        WorkManager.getInstance(context).cancelUniqueWork(DAILY)
    }

    private fun online(): Constraints =
        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    companion object {
        private const val SOON = "sheet_sync_soon"
        private const val DAILY = "sheet_sync_daily"
        private const val PAUSE_MILLIS = 1_500L
        private const val BACKOFF_MINUTES = 5L
    }
}

class SheetSyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun sheetSync(): SheetSyncUseCase
    }

    override suspend fun doWork(): Result {
        val sync = EntryPointAccessors
            .fromApplication(applicationContext, Dependencies::class.java)
            .sheetSync()
        val problem = sync.sync { showSheetChange(applicationContext, it) }
        val retry = problem == DriveProblem.Network && runAttemptCount < MAX_RETRIES
        return if (retry) Result.retry() else Result.success()
    }

    companion object {
        private const val MAX_RETRIES = 5
    }
}
