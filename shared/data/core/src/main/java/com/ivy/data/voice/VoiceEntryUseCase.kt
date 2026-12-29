package com.ivy.data.voice

import android.util.Base64
import com.ivy.base.threading.DispatchersProvider
import com.ivy.base.time.TimeProvider
import com.ivy.data.model.Expense
import com.ivy.data.model.Income
import com.ivy.data.model.Transfer
import com.ivy.data.repository.AccountRepository
import com.ivy.data.repository.CategoryRepository
import com.ivy.data.repository.TransactionRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.io.IOException
import java.time.ZoneOffset
import java.util.UUID
import javax.inject.Inject

sealed interface VoiceResult {
    data class Success(val selection: VoiceSelection) : VoiceResult
    data class Failure(val error: VoiceError) : VoiceResult
}

enum class VoiceError { NoKey, BadKey, NoSpeech, NotATransaction, NoAccounts, Busy, Network, Service }

/** Turns a recording into a pre-selection for a new transaction. */
class VoiceEntryUseCase @Inject constructor(
    private val keyStore: GeminiKeyStore,
    private val transactionRepository: TransactionRepository,
    private val categoryRepository: CategoryRepository,
    private val accountRepository: AccountRepository,
    private val timeProvider: TimeProvider,
    private val dispatchers: DispatchersProvider,
) {
    suspend operator fun invoke(recording: Recording): VoiceResult = withContext(dispatchers.io) {
        val apiKey = keyStore.load() ?: return@withContext failure(VoiceError.NoKey)
        if (recording.seconds < MIN_SECONDS || recording.peak < SILENCE_PEAK) {
            return@withContext failure(VoiceError.NoSpeech)
        }
        val all = allCandidates()
        if (all.accounts.isEmpty()) return@withContext failure(VoiceError.NoAccounts)
        val recent = all.recent()

        try {
            // nothing recent at all: there's no point in asking with an empty list
            if (recent.accounts.isEmpty()) {
                return@withContext ask(apiKey, recording, all.full())
            }

            val first = ask(apiKey, recording, recent)
            val hasMore = all.categories.size > recent.categories.size ||
                all.accounts.size > recent.accounts.size
            val missed = first is VoiceResult.Success && first.selection.unmatched.isNotEmpty()
            if (!missed || !hasMore) return@withContext first

            // Something was named which isn't in the recent lists: try with everything.
            val selection = (first as VoiceResult.Success).selection
            when (val second = widen(apiKey, recording, all)) {
                is VoiceResult.Success ->
                    VoiceResult.Success(selection.completedBy(second.selection))

                is VoiceResult.Failure -> first
            }
        } catch (e: CancellationException) {
            throw e
        } catch (ignored: IOException) {
            failure(VoiceError.Network)
        } catch (ignored: IllegalArgumentException) {
            failure(VoiceError.Service) // the answer isn't the JSON expected
        } catch (ignored: NoSuchElementException) {
            failure(VoiceError.Service)
        }
    }

    /** A failed second attempt mustn't lose the result of the first. */
    private suspend fun widen(
        apiKey: String,
        recording: Recording,
        all: AllCandidates
    ): VoiceResult = try {
        ask(apiKey, recording, all.full())
    } catch (ignored: IOException) {
        failure(VoiceError.Network)
    }

    private class AllCandidates(
        /** Most used first, so that the limit on options drops the least used. */
        val categories: List<VoiceOption>,
        val accounts: List<VoiceOption>,
        val recentCategories: Set<UUID>,
        val recentAccounts: Set<UUID>,
    ) {
        fun full(): VoiceCandidates = VoiceCandidates(categories, accounts)

        fun recent(): VoiceCandidates = VoiceCandidates(
            categories = categories.filter { it.id in recentCategories },
            accounts = accounts.filter { it.id in recentAccounts }
        )
    }

    private suspend fun allCandidates(): AllCandidates {
        val now = timeProvider.utcNow()
        val since = now.atOffset(ZoneOffset.UTC)
            .minusMonths(keyStore.activeMonths.toLong()).toInstant()
        val recent = transactionRepository.findAllBetween(
            startDate = since,
            endDate = now.atOffset(ZoneOffset.UTC).plusYears(1).toInstant()
        )
        val categoryUse = recent.mapNotNull { it.category?.value }.groupingBy { it }.eachCount()
        val accountUse = recent.flatMap {
            when (it) {
                is Expense -> listOf(it.account.value)
                is Income -> listOf(it.account.value)
                is Transfer -> listOf(it.fromAccount.value, it.toAccount.value)
            }
        }.groupingBy { it }.eachCount()

        return AllCandidates(
            categories = categoryRepository.findAll()
                .sortedByDescending { categoryUse[it.id.value] ?: 0 }
                .map { VoiceOption(it.id.value, it.name.value) },
            accounts = accountRepository.findAll()
                .sortedByDescending { accountUse[it.id.value] ?: 0 }
                .map { VoiceOption(it.id.value, it.name.value) },
            recentCategories = categoryUse.keys,
            recentAccounts = accountUse.keys
        )
    }

    private suspend fun ask(
        apiKey: String,
        recording: Recording,
        candidates: VoiceCandidates
    ): VoiceResult {
        val audio = Base64.encodeToString(recording.wav, Base64.NO_WRAP)
        // Not the app's shared client: that one logs requests, which would leak the key.
        val client = HttpClient(OkHttp) {
            install(HttpTimeout) { requestTimeoutMillis = TIMEOUT_MS }
        }
        return client.use {
            val response = it.post(URL) {
                header("x-goog-api-key", apiKey)
                contentType(ContentType.Application.Json)
                setBody(VoiceDecision.request(audio, candidates).toString())
            }
            val body = response.bodyAsText()
            when (val status = response.status.value) {
                in SUCCESS -> {
                    val json = Json.parseToJsonElement(body).jsonObject
                    VoiceDecision.parse(json, candidates)
                        ?.let(VoiceResult::Success)
                        ?: failure(VoiceError.NotATransaction)
                }

                else -> failure(errorFor(status, body))
            }
        }
    }

    @Suppress("MagicNumber") // HTTP status codes
    private fun errorFor(status: Int, body: String): VoiceError = when {
        status == 401 || status == 403 -> VoiceError.BadKey
        // an invalid key is reported as a bad request
        status == 400 && body.contains("API_KEY_INVALID") -> VoiceError.BadKey
        status == 429 -> VoiceError.Busy
        else -> VoiceError.Service
    }

    private fun failure(error: VoiceError): VoiceResult = VoiceResult.Failure(error)

    companion object {
        @Suppress("MagicNumber")
        private val SUCCESS = 200..299

        private const val URL = "https://generativelanguage.googleapis.com/v1beta/decisions"
        private const val TIMEOUT_MS = 10_000L
        private const val MIN_SECONDS = 0.5
        private const val SILENCE_PEAK = 400 // out of 32768
    }
}
