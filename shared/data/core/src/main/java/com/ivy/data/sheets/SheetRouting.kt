package com.ivy.data.sheets

/** The tab a transaction goes to. */
sealed interface Destination {
    val tab: String

    data object Grocery : Destination {
        override val tab = "Home & Grocery"
    }

    data object Raghu : Destination {
        override val tab = "Raghu"
    }

    data class Travel(val who: String, val subCategory: String) : Destination {
        override val tab get() = TAB

        companion object {
            const val TAB = "Travel - Temple - Misc"
        }
    }
}

object SheetRouting {
    private val raghu = word("Raghu")
    private val parents = listOf("Appa", "Amma").map { it to word(it) }

    // something in brackets with a letter in it, so that "(77)" isn't a sub category
    private val tag = Regex("""\(([^()]*\p{L}[^()]*)\)""")

    /**
     * Transfers are matched by their text first: to Travel if they mention Appa or Amma and
     * the title has a sub category in brackets, else to Raghu if they mention Raghu.
     * Otherwise the chosen category decides. Null if the transaction isn't for the sheet.
     */
    fun route(
        title: String,
        description: String,
        isTransfer: Boolean,
        inGroceryCategory: Boolean
    ): Destination? {
        val text = "$title\n$description"
        val who = parents.filter { it.second.containsMatchIn(text) }.map { it.first }
        val subCategory = tag.find(title)?.groupValues?.get(1)?.trim()
        return when {
            isTransfer && who.isNotEmpty() && subCategory != null ->
                Destination.Travel(who.joinToString(" & "), subCategory)

            isTransfer && raghu.containsMatchIn(text) -> Destination.Raghu
            inGroceryCategory -> Destination.Grocery
            else -> null
        }
    }

    private fun word(word: String): Regex = Regex("""(?<!\p{L})$word(?!\p{L})""", RegexOption.IGNORE_CASE)
}
