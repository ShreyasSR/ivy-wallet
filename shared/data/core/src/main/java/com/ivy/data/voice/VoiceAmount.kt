package com.ivy.data.voice

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.math.pow

/** [value] is null when no amount was said or it couldn't be made out. */
class HeardAmount(val value: Double?, val sure: Boolean)

/**
 * The Decisions API can only choose between options, so an amount is asked for twice in
 * parts: grouped (lakhs, thousands, ...) and digit by digit. The two make different
 * mistakes, so agreement between them is a good sign that the amount is right.
 */
internal object VoiceAmount {
    private const val MIN_CONFIDENCE = 0.6
    private const val DIGITS = 7 // up to 99,99,999
    private const val TEN = 10
    private const val HUNDRED = 100

    private const val RUPEES = "Write the spoken amount of money as a number in the Indian system. "
    private const val PAISE = "The speaker dictates an amount of money, possibly with a " +
        "fraction of a rupee. "
    private val PLACES =
        "ones,tens,hundreds,thousands,ten thousands,lakhs,ten lakhs".split(",")

    private class Part(val key: String, val multiplier: Int)

    private val grouped = listOf(
        Part("lakhs", 100_000),
        Part("thousands", 1_000),
        Part("hundreds", HUNDRED),
        Part("units", 1),
    )

    fun JsonObjectBuilder.amountQuestions() {
        putJsonObject("has_amount") {
            put("type", "noul")
            put("instructions", "Does the speaker say an amount of money?")
        }
        number(
            "lakhs",
            RUPEES + "How many whole lakhs (100,000s) are in it? 0 if it is below one lakh.",
            HUNDRED
        )
        number(
            "thousands",
            RUPEES + "After removing the lakhs, how many whole thousands remain (0 to 99)?",
            HUNDRED
        )
        number(
            "hundreds",
            RUPEES + "What is its hundreds digit, the third digit from the right of the " +
                "whole rupees?",
            TEN
        )
        number(
            "units",
            RUPEES + "What are the last two digits of the whole rupees (0 to 99)?",
            HUNDRED
        )
        repeat(DIGITS) { place ->
            number(
                "d$place",
                "Write the spoken amount of rupees as digits. Which digit is in the " +
                    "${PLACES[place]} place? 0 if the amount is smaller than that.",
                TEN
            )
        }
        number(
            "paise_tens",
            PAISE + "What is the first digit of the fraction (the tens of paise)? " +
                "'ninety paise' is 9, 'point 5' is 5. 0 if there is no fraction.",
            TEN
        )
        number(
            "paise_ones",
            PAISE + "What is the second digit of the fraction (the ones of paise)? " +
                "'ninety paise' is 0, 'twenty five paise' is 5. 0 if there is no fraction.",
            TEN
        )
        choiceQuestion(
            "paise",
            PAISE + "Which fraction of a rupee is said?",
            (0 until HUNDRED).associate {
                optionKey(it) to if (it == 0) {
                    "No paise or decimal part is said."
                } else {
                    "$it paise, or point ${it.toString().padStart(2, '0')}"
                }
            }
        )
    }

    fun read(answers: JsonObject): HeardAmount {
        if (answers.probability("has_amount") < Half) return HeardAmount(null, sure = true)

        val rupees = best(
            first = grouped.sumOf { answers.number(it.key) * it.multiplier } to
                grouped.minOf { answers.confidence(it.key) },
            second = (0 until DIGITS)
                .sumOf { answers.number("d$it") * TEN.toDouble().pow(it).toInt() } to
                (0 until DIGITS).minOf { answers.confidence("d$it") }
        )
        val paise = best(
            first = answers.number("paise_tens") * TEN + answers.number("paise_ones") to
                minOf(answers.confidence("paise_tens"), answers.confidence("paise_ones")),
            second = answers.number("paise") to answers.confidence("paise")
        )
        val value = rupees.value?.let { it + (paise.value ?: 0) / HUNDRED.toDouble() }
            ?.takeIf { it > 0 }
        return HeardAmount(value, sure = value != null && rupees.agreed && paise.agreed)
    }

    private class Reading(val value: Int?, val agreed: Boolean)

    /** The more confident of two readings, or nothing if neither is confident. */
    private fun best(first: Pair<Int, Double>, second: Pair<Int, Double>): Reading {
        val (value, confidence) = if (first.second >= second.second) first else second
        return Reading(
            value = value.takeIf { confidence >= MIN_CONFIDENCE },
            agreed = first.first == second.first
        )
    }

    private fun JsonObjectBuilder.number(key: String, instructions: String, count: Int) {
        choiceQuestion(key, instructions, (0 until count).associate { optionKey(it) to "$it" })
    }

    private fun JsonObject.number(key: String): Int = choice(key)?.let(::optionIndex) ?: 0
}
