package com.ivy.legacy.utils

import com.ivy.base.number.NumberFormatting
import com.ivy.wallet.domain.data.IvyCurrency
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.truncate

const val MILLION = 1000000
const val THOUSAND = 1000

fun String.amountToDoubleOrNull(): Double? {
    return this.normalizeAmount().toDoubleOrNull()
}

fun String.amountToDouble(): Double {
    return this.normalizeAmount().toDouble()
}

fun String.normalizeAmount(): String {
    return this.removeGroupingSeparator()
        .normalizeDecimalSeparator()
}

fun String.normalizeExpression(): String {
    return this.removeGroupingSeparator()
        .normalizeDecimalSeparator()
}

fun String.removeGroupingSeparator(): String {
    return replace(localGroupingSeparator(), "")
}

fun String.normalizeDecimalSeparator(): String {
    return replace(localDecimalSeparator(), ".")
}

fun localDecimalSeparator(): String {
    return NumberFormatting.decimalSeparator().toString()
}

fun localGroupingSeparator(): String {
    return NumberFormatting.groupingSeparator().toString()
}

// Display Formatting
fun Double.format(digits: Int) = NumberFormatting.number(this, decimals = digits, grouped = false)

fun Double.format(currencyCode: String): String {
    return this.format(IvyCurrency.fromCode(currencyCode))
}

fun Double.format(currency: IvyCurrency?): String {
    return if (currency?.isCrypto == true) formatCrypto() else NumberFormatting.amount(this)
}

/** For text fields: it's read back, so the decimals setting mustn't round it. */
fun Double.formatEditable(currencyCode: String): String {
    return if (IvyCurrency.fromCode(currencyCode)?.isCrypto == true) {
        formatCrypto()
    } else {
        NumberFormatting.editableAmount(this)
    }
}

fun Double.formatCrypto(): String = NumberFormatting.crypto(this)

fun shortenAmount(amount: Double): String = NumberFormatting.short(amount)

fun shouldShortAmount(amount: Double): Boolean = NumberFormatting.isShortened(amount)

fun formatInt(number: Int): String = NumberFormatting.number(number.toDouble(), decimals = 0)

fun Long.length() = when (this) {
    0L -> 1
    else -> log10(abs(toDouble())).toInt() + 1
}

fun formatInputAmount(
    currency: String,
    amount: String,
    newSymbol: String,
    decimalCountMax: Int = 2,
): String? {
    val newlyEnteredNumberString = amount + newSymbol

    val decimalPartString = newlyEnteredNumberString
        .split(localDecimalSeparator())
        .getOrNull(1)
    val decimalCount = decimalPartString?.length ?: 0

    val amountDouble = newlyEnteredNumberString.amountToDoubleOrNull()

    val decimalCountOkay = IvyCurrency.fromCode(currency)?.isCrypto == true ||
            decimalCount <= decimalCountMax
    if (amountDouble != null && decimalCountOkay) {
        val intPart = truncate(amountDouble).toInt()
        val decimalPartFormatted = if (decimalPartString != null) {
            "${localDecimalSeparator()}$decimalPartString"
        } else {
            ""
        }

        return formatInt(intPart) + decimalPartFormatted
    }

    return null
}
