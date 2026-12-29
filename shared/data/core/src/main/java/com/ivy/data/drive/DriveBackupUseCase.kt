package com.ivy.data.drive

import android.content.Context
import androidx.core.net.toUri
import com.ivy.base.threading.DispatchersProvider
import com.ivy.base.time.TimeProvider
import com.ivy.data.backup.BackupDataUseCase
import com.ivy.data.backup.ImportResult
import com.ivy.data.db.dao.read.TransactionDao
import dagger.hilt.android.qualifiers.ApplicationContext
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import javax.inject.Inject

sealed interface DriveResult<out T> {
    data class Success<T>(val value: T) : DriveResult<T>
    data class Failure(val problem: DriveProblem) : DriveResult<Nothing>
}

enum class BackupOutcome { Uploaded, Unchanged, NothingToBackUp }

class DriveBackupUseCase @Inject constructor(
    private val auth: DriveAuth,
    private val store: DriveStore,
    private val backup: BackupDataUseCase,
    private val transactionDao: TransactionDao,
    private val timeProvider: TimeProvider,
    private val dispatchers: DispatchersProvider,
    @ApplicationContext private val context: Context,
) {
    /** Uploads the current data. Unless [force]d, only if it changed since the last upload. */
    suspend fun backUp(force: Boolean): DriveResult<BackupOutcome> = lock.withLock {
        val transactions = withContext(dispatchers.io) { transactionDao.findAll().size }
        // an empty app (new install, deleted data) mustn't push real backups out
        if (transactions == 0) {
            return@withLock DriveResult.Success(BackupOutcome.NothingToBackUp)
        }

        val result = drive { api ->
            val hash = hash(backup.generateJsonBackup())
            val folder = api.folder()
            val existing = api.list(folder)
            val outcome = if (!force && hash == store.lastHash && existing.isNotEmpty()) {
                BackupOutcome.Unchanged
            } else {
                api.upload(folder, fileName(), zip(), transactions)
                store.lastHash = hash
                DriveRetention.toDelete(api.list(folder), ZoneId.systemDefault())
                    .forEach { api.delete(it.id) }
                BackupOutcome.Uploaded
            }
            store.lastSuccess = timeProvider.utcNow().toEpochMilli()
            outcome
        }
        store.problem = (result as? DriveResult.Failure)?.problem
        result
    }

    suspend fun backups(): DriveResult<List<DriveBackup>> = drive { api -> api.list(api.folder()) }

    /** Imports a backup into the app's data. It adds to the data, it doesn't replace it. */
    suspend fun restore(id: String): DriveResult<ImportResult> = lock.withLock {
        drive { api ->
            withTempFile { file ->
                file.writeBytes(api.download(id))
                backup.importBackupFile(file.toUri(), onProgress = {})
            }
        }
    }

    private suspend fun <T> drive(block: suspend (DriveApi) -> T): DriveResult<T> =
        withContext(dispatchers.io) {
            var result = attempt(block)
            // a cached token may have expired or been revoked: try once with a new one
            if (result == null) result = attempt(block)
            result ?: DriveResult.Failure(DriveProblem.NeedsSignIn)
        }

    /** Null if Drive rejected the token. */
    private suspend fun <T> attempt(block: suspend (DriveApi) -> T): DriveResult<T>? =
        when (val access = auth.authorize()) {
            is DriveAccess.Granted -> call(access.token, block)
            is DriveAccess.NeedsConsent -> DriveResult.Failure(DriveProblem.NeedsSignIn)
            DriveAccess.Unavailable -> DriveResult.Failure(DriveProblem.Failed)
        }

    private suspend fun <T> call(
        token: String,
        block: suspend (DriveApi) -> T
    ): DriveResult<T>? {
        // Not the app's shared client: that one logs requests, which would leak the data.
        val client = HttpClient(OkHttp) {
            install(HttpTimeout) { requestTimeoutMillis = TIMEOUT_MS }
        }
        return try {
            client.use { DriveResult.Success(block(DriveApi(it, token))) }
        } catch (e: DriveException) {
            Timber.w(e)
            if (e.status == UNAUTHORIZED) {
                auth.forget(token)
                null
            } else {
                DriveResult.Failure(DriveProblem.Failed)
            }
        } catch (e: IOException) {
            Timber.w(e)
            DriveResult.Failure(DriveProblem.Network)
        } catch (e: IllegalArgumentException) {
            Timber.w(e) // not the JSON expected
            DriveResult.Failure(DriveProblem.Failed)
        }
    }

    private suspend fun zip(): ByteArray = withTempFile { file ->
        backup.exportToFile(file.toUri())
        file.readBytes()
    }

    private suspend fun <T> withTempFile(block: suspend (File) -> T): T {
        val file = File(context.cacheDir, "drive-${UUID.randomUUID()}.zip")
        return try {
            file.createNewFile()
            block(file)
        } finally {
            file.delete()
        }
    }

    private fun fileName(): String {
        val time = timeProvider.utcNow().atZone(ZoneId.systemDefault())
        return "IvyWalletBackup_${DateTimeFormatter.ofPattern("yyyyMMdd-HHmm").format(time)}.zip"
    }

    private fun hash(text: String): String = MessageDigest.getInstance("SHA-256")
        .digest(text.toByteArray())
        .joinToString("") { "%02x".format(it) }

    companion object {
        private const val TIMEOUT_MS = 60_000L
        private const val UNAUTHORIZED = 401

        // one backup or restore at a time, across the app's screens and its worker
        private val lock = Mutex()
    }
}
