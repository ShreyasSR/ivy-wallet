package com.ivy.settings

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ivy.data.drive.BackupFrequency
import com.ivy.data.drive.DriveBackupUseCase
import com.ivy.data.drive.DriveProblem
import com.ivy.data.drive.DriveResult
import com.ivy.data.drive.DriveStore
import com.ivy.domain.AppStarter
import com.ivy.ui.R
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

/** Backs the data up to Drive as often as chosen. */
class DriveBackupWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    // Looked up by hand, so that no code generation for workers is needed.
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun driveBackup(): DriveBackupUseCase
        fun driveStore(): DriveStore
        fun appStarter(): AppStarter
    }

    private val dependencies
        get() = EntryPointAccessors.fromApplication(applicationContext, Dependencies::class.java)

    override suspend fun doWork(): Result {
        val store = dependencies.driveStore()
        if (!store.enabled || store.frequency == BackupFrequency.Off) return Result.success()

        return when (val result = dependencies.driveBackup().backUp(force = false)) {
            is DriveResult.Success -> Result.success()
            is DriveResult.Failure -> failed(result, store)
        }
    }

    private fun failed(result: DriveResult.Failure, store: DriveStore): Result {
        val allowed = TimeUnit.DAYS.toMillis(store.frequency.days + OVERDUE_GRACE_DAYS)
        val overdue = System.currentTimeMillis() - store.lastSuccess > allowed
        if (result.problem == DriveProblem.NeedsSignIn || overdue) notifyUser(result.problem)

        val retry = result.problem == DriveProblem.Network && runAttemptCount < MAX_RETRIES
        return if (retry) Result.retry() else Result.success()
    }

    private fun notifyUser(problem: DriveProblem) {
        val allowed = ContextCompat.checkSelfPermission(
            applicationContext,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        val manager = NotificationManagerCompat.from(applicationContext)
        if (!allowed && !manager.areNotificationsEnabled()) return

        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                applicationContext.getString(R.string.drive_backup),
                NotificationManager.IMPORTANCE_DEFAULT
            )
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(applicationContext.getString(R.string.drive_backup))
            .setContentText(
                applicationContext.getString(
                    if (problem == DriveProblem.NeedsSignIn) {
                        R.string.drive_notify_sign_in
                    } else {
                        R.string.drive_notify_overdue
                    }
                )
            )
            .setContentIntent(
                PendingIntent.getActivity(
                    applicationContext,
                    0,
                    dependencies.appStarter().getRootIntent(),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .setAutoCancel(true)
            .build()
        @Suppress("MissingPermission") // checked above
        manager.notify(NOTIFICATION_ID, notification)
    }

    companion object {
        private const val NAME = "drive_backup"
        private const val CHANNEL = "drive_backup"
        private const val NOTIFICATION_ID = 4201
        private const val MAX_RETRIES = 3
        private const val BACKOFF_MINUTES = 30L
        private const val OVERDUE_GRACE_DAYS = 2L

        /** Starts, changes or stops the automatic backup according to the settings. */
        fun schedule(context: Context, store: DriveStore) {
            val frequency = store.frequency
            if (frequency == BackupFrequency.Off) {
                cancel(context)
                return
            }
            val wifiOnly = store.wifiOnly
            val request =
                PeriodicWorkRequestBuilder<DriveBackupWorker>(frequency.days, TimeUnit.DAYS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(
                            if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
                        )
                        .build()
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_MINUTES, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(NAME)
        }
    }
}
