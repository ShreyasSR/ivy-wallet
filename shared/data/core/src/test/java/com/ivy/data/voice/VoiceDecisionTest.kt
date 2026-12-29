package com.ivy.data.voice

import com.ivy.base.model.TransactionType
import com.ivy.data.model.AccountId
import com.ivy.data.model.CategoryId
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Test
import java.util.UUID

class VoiceDecisionTest {
    private val food = VoiceOption(UUID.randomUUID(), "Food")
    private val bank = VoiceOption(UUID.randomUUID(), "Bank")
    private val card = VoiceOption(UUID.randomUUID(), "Card")
    private val candidates = VoiceCandidates(listOf(food), listOf(bank, card))

    @Test
    fun `offers every candidate and a none option`() {
        val questions = VoiceDecision.request("", candidates).getValue("questions").jsonObject

        questions.criteria("category") shouldBe setOf("c000", "none")
        questions.criteria("account") shouldBe setOf("a000", "a001", "none")
        questions.criteria("to_account") shouldBe setOf("a000", "a001", "none")
    }

    @Test
    fun `does not ask about categories when there are none`() {
        val request = VoiceDecision.request("", VoiceCandidates(emptyList(), listOf(bank)))

        request.getValue("questions").jsonObject.containsKey("category") shouldBe false
    }

    @Test
    fun `reads a transfer`() {
        val selection = VoiceDecision.parse(
            response(type = "transfer", category = "none", account = "a000", to = "a001"),
            candidates
        )

        selection shouldBe VoiceSelection(
            type = TransactionType.TRANSFER,
            categoryId = null,
            accountId = AccountId(bank.id),
            toAccountId = AccountId(card.id),
            amount = null,
            uncertain = emptySet(),
            unmatched = emptySet()
        )
    }

    @Test
    fun `ignores the destination account of an expense`() {
        val selection = VoiceDecision.parse(
            response(type = "expense", category = "c000", account = "a001", to = "a000"),
            candidates
        )

        selection?.categoryId shouldBe CategoryId(food.id)
        selection?.toAccountId shouldBe null
    }

    @Test
    fun `marks low confidence answers`() {
        val selection = VoiceDecision.parse(
            response("expense", "c000", "a000", "none", confidence = 0.3),
            candidates
        )

        selection?.uncertain shouldBe setOf(VoiceField.Type, VoiceField.Category, VoiceField.Account)
    }

    @Test
    fun `rejects speech which is not a transaction`() {
        val response = response("expense", "none", "none", "none", isEntry = 0.1)

        VoiceDecision.parse(response, candidates) shouldBe null
    }

    @Test
    fun `leaving out the category is not a miss`() {
        val selection = VoiceDecision.parse(response("expense", "none", "a000", "none"), candidates)

        selection?.categoryId shouldBe null
        selection?.unmatched shouldBe emptySet()
        selection?.uncertain shouldBe emptySet()
    }

    @Test
    fun `a named but unknown item is filled from a wider request`() {
        val first = VoiceDecision.parse(
            response("expense", "none", "a000", "none", said = listOf("category_said")),
            candidates
        )!!
        val second = VoiceDecision.parse(response("expense", "c000", "a001", "none"), candidates)!!

        first.unmatched shouldBe setOf(VoiceField.Category)
        val merged = first.completedBy(second)
        merged.categoryId shouldBe CategoryId(food.id)
        merged.accountId shouldBe AccountId(bank.id)
        merged.unmatched shouldBe emptySet()
        merged.uncertain shouldBe emptySet()
    }

    @Test
    fun `takes the amount when both readings agree`() {
        val selection = VoiceDecision.parse(
            response(
                "expense",
                "c000",
                "a000",
                "none",
                amount = amount(1299, digits = 1299)
            ),
            candidates
        )

        selection?.amount shouldBe 1299.0
        selection?.uncertain shouldBe emptySet()
    }

    @Test
    fun `takes the more confident amount and asks to check it`() {
        val selection = VoiceDecision.parse(
            response(
                "expense",
                "c000",
                "a000",
                "none",
                amount = amount(1115, digits = 115, groupedConfidence = 0.3)
            ),
            candidates
        )

        selection?.amount shouldBe 115.0
        selection?.uncertain shouldBe setOf(VoiceField.Amount)
    }

    @Test
    fun `leaves the amount empty when neither reading is confident`() {
        val selection = VoiceDecision.parse(
            response(
                "expense",
                "c000",
                "a000",
                "none",
                amount = amount(12088, 12088, groupedConfidence = 0.2, digitConfidence = 0.4)
            ),
            candidates
        )

        selection?.amount shouldBe null
        selection?.uncertain shouldBe setOf(VoiceField.Amount)
    }

    private fun amount(
        grouped: Int,
        digits: Int,
        groupedConfidence: Double = 0.9,
        digitConfidence: Double = 0.9,
    ): Map<String, Pair<Int, Double>> = buildMap {
        put("lakhs", grouped / 100_000 to groupedConfidence)
        put("thousands", grouped / 1000 % 100 to groupedConfidence)
        put("hundreds", grouped / 100 % 10 to groupedConfidence)
        put("units", grouped % 100 to groupedConfidence)
        "$digits".padStart(7, '0').reversed().forEachIndexed { place, digit ->
            put("d$place", digit.digitToInt() to digitConfidence)
        }
        listOf("paise_tens", "paise_ones", "paise").forEach { put(it, 0 to 0.9) }
    }

    private fun JsonObject.criteria(question: String): Set<String> =
        getValue(question).jsonObject.getValue("criteria").jsonObject.keys

    private fun response(
        type: String,
        category: String,
        account: String,
        to: String,
        confidence: Double = 0.9,
        isEntry: Double = 0.9,
        said: List<String> = emptyList(),
        amount: Map<String, Pair<Int, Double>>? = null,
    ): JsonObject {
        fun choice(value: String) = """{"choice":"$value","confidence":$confidence}"""
        return Json.parseToJsonElement(
            """{"answers":{"is_entry":{"noul":$isEntry},"type":${choice(type)},
            "category":${choice(category)},"account":${choice(account)},
            "to_account":${choice(to)}${extra(said, amount)}}}"""
        ).jsonObject
    }

    private fun extra(said: List<String>, amount: Map<String, Pair<Int, Double>>?): String {
        val heard = said.joinToString("") { ""","$it":{"noul":0.9}""" }
        if (amount == null) return heard
        val parts = amount.entries.joinToString("") { (key, part) ->
            ""","$key":{"choice":"n${part.first}","confidence":${part.second}}"""
        }
        return heard + ""","has_amount":{"noul":0.9}""" + parts
    }
}
