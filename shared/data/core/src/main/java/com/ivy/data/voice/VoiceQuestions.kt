package com.ivy.data.voice

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

internal const val Half = 0.5
private const val KeyDigits = 3

internal fun optionKey(index: Int, prefix: String = "n"): String =
    prefix + index.toString().padStart(KeyDigits, '0')

/** Null for an option which isn't a numbered one, e.g. "none". */
internal fun optionIndex(key: String): Int? = key.drop(1).toIntOrNull()

internal fun JsonObjectBuilder.choiceQuestion(
    key: String,
    instructions: String,
    options: Map<String, String>
) {
    // the API rejects a choice between less than two options
    if (options.size < 2) return
    putJsonObject(key) {
        put("type", "choice")
        put("instructions", instructions)
        putJsonObject("criteria") {
            options.forEach { (option, description) -> put(option, description) }
        }
    }
}

// A question isn't asked when there's nothing to choose from, so its answer may be missing.
internal fun JsonObject.choice(key: String): String? =
    get(key)?.jsonObject?.get("choice")?.jsonPrimitive?.content

internal fun JsonObject.confidence(key: String): Double =
    get(key)?.jsonObject?.get("confidence")?.jsonPrimitive?.doubleOrNull ?: 0.0

internal fun JsonObject.probability(key: String): Double =
    get(key)?.jsonObject?.get("noul")?.jsonPrimitive?.doubleOrNull ?: 0.0
