package com.ivy.data.voice

import com.ivy.base.model.TransactionType
import com.ivy.data.model.AccountId
import com.ivy.data.model.CategoryId
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.util.UUID

/** A category or account which voice entry may choose. */
class VoiceOption(val id: UUID, val name: String)

class VoiceCandidates(val categories: List<VoiceOption>, val accounts: List<VoiceOption>)

enum class VoiceField { Type, Category, Account, ToAccount, Amount }

@Suppress("DataClassTypedIDs") // the IDs are typed, only nullable
data class VoiceSelection(
    val type: TransactionType,
    val categoryId: CategoryId?,
    val accountId: AccountId?,
    val toAccountId: AccountId?,
    val amount: Double?,
    /** Fields which the model wasn't sure about. */
    val uncertain: Set<VoiceField>,
    /** Fields which the speaker named but which matched none of the options. */
    val unmatched: Set<VoiceField>,
)

/** Fills what didn't match from the answer to a request with more options. */
fun VoiceSelection.completedBy(wider: VoiceSelection): VoiceSelection {
    val filled = unmatched - wider.unmatched
    fun <T> pick(field: VoiceField, mine: T, other: T): T =
        if (field in filled) other else mine
    val account = pick(VoiceField.Account, accountId, wider.accountId)
    return copy(
        categoryId = pick(VoiceField.Category, categoryId, wider.categoryId),
        accountId = account,
        toAccountId = pick(VoiceField.ToAccount, toAccountId, wider.toAccountId)
            .takeIf { it != account },
        uncertain = uncertain - filled + wider.uncertain.intersect(filled),
        unmatched = unmatched - filled
    )
}

/** Builds the request for, and reads the answer of, Gemini's Decisions API. */
object VoiceDecision {
    private const val MODEL = "gemini-decision-2"
    private const val NONE = "none"
    private const val MIN_CONFIDENCE = 0.6

    /** A choice question takes at most 255 options, one of which is [NONE]. */
    const val MAX_OPTIONS = 254

    private const val INTRO = "A person says which transaction to record in their money " +
        "tracking app: whether it's an expense, income or a transfer between their own " +
        "accounts, its category and the account.\n" +
        "Speakers rarely say a name in full: they may say only some of its words or a part " +
        "of a word, shorten it, change the word order or mispronounce it. Choose the name " +
        "which is nearest to what was said. Choose none only if no name is close.\n"

    private const val NEAREST = " The name may be said only partly, shortened or " +
        "mispronounced: choose the nearest name. If several names share a word, choose the " +
        "one matching most of the words said."

    fun request(audioBase64: String, candidates: VoiceCandidates): JsonObject = buildJsonObject {
        put("model", MODEL)
        putJsonArray("input") {
            addJsonObject {
                put("type", "text")
                put("text", INTRO)
            }
            addJsonObject {
                put("type", "audio")
                put("data", audioBase64)
                put("mime_type", "audio/wav")
            }
        }
        putJsonObject("questions") {
            putJsonObject("is_entry") {
                put("type", "noul")
                put(
                    "instructions",
                    "Does the speaker describe a transaction, naming a kind of transaction, " +
                        "a purchase, a category or an account?"
                )
            }
            said(
                "category_said",
                "Does the speaker name a category, or say what the money was for?"
            )
            said(
                "account_said",
                "Does the speaker name the account, card, bank or wallet used, " +
                    "the source one for a transfer?"
            )
            said(
                "to_account_said",
                "Does the speaker name an account, card or wallet the money is moved into?"
            )
            choiceQuestion(
                key = "type",
                instructions = "What kind of transaction does the speaker describe?",
                options = mapOf(
                    "expense" to "Money spent or paid to someone else.",
                    "income" to "Money received.",
                    "transfer" to "Money moved between two of the speaker's own accounts, " +
                        "e.g. paying a credit card bill or topping up a wallet.",
                )
            )
            choiceQuestion(
                key = "category",
                instructions = "Which category does the transaction belong to?" + NEAREST,
                options = options("c", candidates.categories, "category") +
                    (NONE to "No category is named or implied.")
            )
            choiceQuestion(
                key = "account",
                instructions = "Which account is used: the account paid from for an expense, " +
                    "received into for income, or the source account of a transfer?" + NEAREST,
                options = options("a", candidates.accounts, "account") +
                    (NONE to "This account isn't named.")
            )
            choiceQuestion(
                key = "to_account",
                instructions = "If this is a transfer, which account does the money move into?" +
                    NEAREST,
                options = options("a", candidates.accounts, "account") +
                    (NONE to "Not a transfer, or the destination account isn't named.")
            )
            with(VoiceAmount) { amountQuestions() }
        }
    }

    /** Null if the speaker didn't describe a transaction. */
    fun parse(response: JsonObject, candidates: VoiceCandidates): VoiceSelection? {
        val answers = response.getValue("answers").jsonObject
        if (answers.probability("is_entry") < Half) return null

        val type = when (answers.choice("type")) {
            "income" -> TransactionType.INCOME
            "transfer" -> TransactionType.TRANSFER
            else -> TransactionType.EXPENSE
        }
        fun chosen(key: String, from: List<VoiceOption>): UUID? =
            answers.choice(key)?.let(::optionIndex)?.let(from::getOrNull)?.id

        val categoryId = chosen("category", candidates.categories)
        val accountId = chosen("account", candidates.accounts)
        val toAccountId = chosen("to_account", candidates.accounts)
            .takeIf { type == TransactionType.TRANSFER && it != accountId }
        val amount = VoiceAmount.read(answers)

        // Anything may be left empty: it's only a problem if it was said and not found.
        val unmatched = buildSet {
            fun check(field: VoiceField, question: String, id: UUID?) {
                if (id == null && answers.probability(question) >= Half) add(field)
            }
            check(VoiceField.Category, "category_said", categoryId)
            check(VoiceField.Account, "account_said", accountId)
            if (type == TransactionType.TRANSFER) {
                check(VoiceField.ToAccount, "to_account_said", toAccountId)
            }
        }
        val uncertain = buildSet {
            fun check(field: VoiceField, question: String, id: UUID?) {
                if (id != null && answers.confidence(question) < MIN_CONFIDENCE) add(field)
            }
            if (answers.confidence("type") < MIN_CONFIDENCE) add(VoiceField.Type)
            check(VoiceField.Category, "category", categoryId)
            check(VoiceField.Account, "account", accountId)
            check(VoiceField.ToAccount, "to_account", toAccountId)
            if (!amount.sure) add(VoiceField.Amount)
        }
        return VoiceSelection(
            type = type,
            categoryId = categoryId?.let(::CategoryId),
            accountId = accountId?.let(::AccountId),
            toAccountId = toAccountId?.let(::AccountId),
            amount = amount.value,
            uncertain = uncertain + unmatched,
            unmatched = unmatched
        )
    }

    private fun options(
        prefix: String,
        options: List<VoiceOption>,
        kind: String
    ): Map<String, String> = options.take(MAX_OPTIONS)
        .mapIndexed { index, option ->
            optionKey(index, prefix) to "The $kind named ${option.name}."
        }
        .toMap()

    private fun JsonObjectBuilder.said(key: String, instructions: String) {
        putJsonObject(key) {
            put("type", "noul")
            put("instructions", instructions)
        }
    }
}
