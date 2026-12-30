package com.ivy.data.sheets

import com.ivy.base.model.TransactionType
import com.ivy.base.threading.DispatchersProvider
import com.ivy.base.time.TimeConverter
import com.ivy.base.time.TimeProvider
import com.ivy.data.db.dao.read.CategoryDao
import com.ivy.data.db.dao.read.TransactionDao
import com.ivy.data.drive.DriveAccess
import com.ivy.data.drive.DriveAuth
import com.ivy.data.drive.DriveException
import com.ivy.data.drive.DriveProblem
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.IOException
import java.util.UUID
import javax.inject.Inject

/** Keeps the chosen spreadsheet up to date with the entries of the chosen category. */
class SheetSyncUseCase @Inject constructor(
    private val auth: DriveAuth,
    private val store: SheetStore,
    private val transactionDao: TransactionDao,
    private val categoryDao: CategoryDao,
    private val timeProvider: TimeProvider,
    private val timeConverter: TimeConverter,
    private val dispatchers: DispatchersProvider,
) {
    /**
     * Starts syncing a category into a spreadsheet, from the next entry on.
     * @return the spreadsheet's name, or null if it couldn't be opened.
     */
    suspend fun connect(spreadsheetId: String, categoryId: UUID): String? =
        withContext(dispatchers.io) {
            var name: String? = null
            val problem = call(spreadsheetId) { name = it.title() }
            if (problem == null) {
                lock.withLock {
                    store.reset()
                    store.ignored = transactionDao.findAll().mapTo(HashSet()) { it.id.toString() }
                    store.spreadsheetId = spreadsheetId
                    store.spreadsheetName = name
                    store.categoryId = categoryId
                }
            }
            name.takeIf { problem == null }
        }

    /** Null on success. [onChange] is told about every row as it's written. */
    suspend fun sync(onChange: (SheetChange) -> Unit = {}): DriveProblem? = lock.withLock {
        withContext(dispatchers.io) {
            val spreadsheetId = store.spreadsheetId ?: return@withContext null
            val categoryId = store.categoryId ?: return@withContext null
            val transactions = transactionDao.findAll()
            // if the category or all data is gone, leave the sheet as it is
            val problem = if (categoryDao.findById(categoryId) == null || transactions.isEmpty()) {
                DriveProblem.Failed
            } else {
                val ignored = store.ignored
                val entries = transactions.filterNot { it.id.toString() in ignored }.mapNotNull {
                    // planned payments which aren't paid yet have no date
                    val time = it.dateTime ?: return@mapNotNull null
                    val title = it.title.orEmpty()
                    val notes = it.description.orEmpty()
                    val destination = SheetRouting.route(
                        title = title,
                        description = notes,
                        isTransfer = it.type == TransactionType.TRANSFER,
                        inGroceryCategory = it.categoryId == categoryId
                    ) ?: return@mapNotNull null
                    SheetEntry(
                        id = it.id.toString(),
                        destination = destination,
                        date = with(timeConverter) { time.toLocalDate() },
                        description = title,
                        // money received, e.g. a refund, reduces the total
                        amount = if (it.type == TransactionType.INCOME) -it.amount else it.amount,
                        notes = notes
                    )
                }
                call(spreadsheetId) {
                    SheetSync(it).sync(
                        entries = entries,
                        synced = store.synced,
                        save = { rows -> store.synced = rows },
                        onChange = onChange
                    )
                }
            }
            if (problem == null) store.lastSync = timeProvider.utcNow().toEpochMilli()
            store.problem = problem
            problem
        }
    }

    private suspend fun call(
        spreadsheetId: String,
        block: suspend (Sheets) -> Unit
    ): DriveProblem? = when (val access = auth.authorize()) {
        is DriveAccess.Granted -> request(access.token, spreadsheetId, block)
        is DriveAccess.NeedsConsent -> DriveProblem.NeedsSignIn
        DriveAccess.Unavailable -> DriveProblem.Failed
    }

    private suspend fun request(
        token: String,
        spreadsheetId: String,
        block: suspend (Sheets) -> Unit
    ): DriveProblem? {
        // Not the app's shared client: that one logs requests, which would leak the data.
        val client = HttpClient(OkHttp) {
            install(HttpTimeout) { requestTimeoutMillis = TIMEOUT_MS }
        }
        return try {
            client.use { block(SheetsApi(it, token, spreadsheetId)) }
            null
        } catch (e: DriveException) {
            Timber.w(e)
            // a rejected token is dropped, so that the next attempt gets a new one
            if (e.status == UNAUTHORIZED) auth.forget(token)
            DriveProblem.Failed
        } catch (e: IOException) {
            Timber.w(e)
            DriveProblem.Network
        } catch (e: IllegalStateException) {
            Timber.w(e)
            DriveProblem.Failed
        } catch (e: IllegalArgumentException) {
            Timber.w(e)
            DriveProblem.Failed
        }
    }

    companion object {
        private const val TIMEOUT_MS = 30_000L
        private const val UNAUTHORIZED = 401
        private val lock = Mutex()
    }
}
