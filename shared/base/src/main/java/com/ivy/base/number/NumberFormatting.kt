package com.ivy.base.number

import com.ivy.base.legacy.SharedPrefs
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormatSymbols
import kotlin.math.abs

private const val Thousand = 1_000.0
private const val Lakh = 100_000.0
private const val Million = 1_000_000.0
private const val Crore = 10_000_000.0
private const val GroupSize = 3
private const val IndianGroupSize = 2
private const val ShortDecimals = 2
private const val CryptoDecimals = 9

enum class DigitGrouping { Thousands, Indian, None }

/** [Device] follows the language and region of the phone. */
enum class NumberSeparators(val grouping: Char?, val decimal: Char?) {
    Device(null, null),
    CommaDot(',', '.'),
    DotComma('.', ','),
    SpaceDot(' ', '.'),
}

enum class DecimalsMode { Always, HideZero, Never }

/** How large amounts are abbreviated where space is tight. */
enum class ShortStyle { Thousands, Indian, Off }

@Suppress("DataClassDefaultValues")
data class NumberFormat(
    val grouping: DigitGrouping = DigitGrouping.Thousands,
    val separators: NumberSeparators = NumberSeparators.Device,
    val decimals: DecimalsMode = DecimalsMode.Always,
    val shortStyle: ShortStyle = ShortStyle.Thousands,
)

/**
 * The one place which turns numbers into text, following the user's [current] format.
 * It only changes how numbers look, never what is stored.
 */
object NumberFormatting {
    @Volatile
    var current = NumberFormat()

    fun decimalSeparator(format: NumberFormat = current): Char =
        format.separators.decimal ?: DecimalFormatSymbols.getInstance().decimalSeparator

    fun groupingSeparator(format: NumberFormat = current): Char =
        format.separators.grouping ?: DecimalFormatSymbols.getInstance().groupingSeparator

    /** A money amount for display. */
    fun amount(value: Double, format: NumberFormat = current): String = when (format.decimals) {
        DecimalsMode.Always -> number(value, decimals = 2, format = format)
        DecimalsMode.Never -> number(value, decimals = 0, format = format)
        DecimalsMode.HideZero -> number(value, decimals = 2, format = format)
            .removeSuffix("${decimalSeparator(format)}00")
    }

    /** Text which will be edited and read back, so it must never lose decimals. */
    fun editableAmount(value: Double, format: NumberFormat = current): String =
        number(value, decimals = 2, format = format)

    /** Up to 9 decimals without trailing zeros, the decimals setting doesn't apply. */
    fun crypto(value: Double, format: NumberFormat = current): String {
        val text = number(value, decimals = CryptoDecimals, format = format)
        return text.trimEnd('0').removeSuffix(decimalSeparator(format).toString())
    }

    fun number(
        value: Double,
        decimals: Int,
        grouped: Boolean = true,
        format: NumberFormat = current,
    ): String {
        if (value.isNaN() || value.isInfinite()) return value.toString()

        val rounded = BigDecimal(value).setScale(decimals, RoundingMode.HALF_EVEN)
        val digits = rounded.abs().toPlainString()
        val integer = digits.substringBefore('.')
        val fraction = digits.substringAfter('.', "")

        return buildString {
            if (rounded.signum() < 0) append('-')
            append(if (grouped) group(integer, format) else integer)
            if (fraction.isNotEmpty()) {
                append(decimalSeparator(format))
                append(fraction)
            }
        }
    }

    /** Groups a string of digits, e.g. 12345678 into 12,345,678 or 1,23,45,678. */
    private fun group(digits: String, format: NumberFormat): String {
        if (format.grouping == DigitGrouping.None || digits.length <= GroupSize) return digits

        val size = if (format.grouping == DigitGrouping.Indian) IndianGroupSize else GroupSize
        val head = digits.dropLast(GroupSize)
        val groups = head.reversed().chunked(size).reversed().map { it.reversed() }
        return (groups + digits.takeLast(GroupSize))
            .joinToString(groupingSeparator(format).toString())
    }

    fun isShortened(value: Double, format: NumberFormat = current): Boolean =
        format.shortStyle != ShortStyle.Off && abs(value) >= Lakh

    fun short(value: Double, format: NumberFormat = current): String {
        val size = abs(value)
        val (divisor, suffix) = when {
            format.shortStyle == ShortStyle.Off || size < Thousand -> return amount(value, format)
            format.shortStyle == ShortStyle.Indian && size >= Crore -> Crore to "Cr"
            format.shortStyle == ShortStyle.Indian && size >= Lakh -> Lakh to "L"
            format.shortStyle == ShortStyle.Thousands && size >= Million -> Million to "m"
            else -> Thousand to "k"
        }
        val text = number(value / divisor, ShortDecimals, format = format)
            .removeSuffix("${decimalSeparator(format)}00")
        return "$text$suffix"
    }
}

object NumberFormatStore {
    val keys = listOf(
        SharedPrefs.NUMBER_GROUPING,
        SharedPrefs.NUMBER_SEPARATORS,
        SharedPrefs.NUMBER_DECIMALS,
        SharedPrefs.NUMBER_SHORT_STYLE,
    )

    fun load(prefs: SharedPrefs): NumberFormat {
        val default = NumberFormat()
        return NumberFormat(
            grouping = prefs.enum(SharedPrefs.NUMBER_GROUPING, default.grouping),
            separators = prefs.enum(SharedPrefs.NUMBER_SEPARATORS, default.separators),
            decimals = prefs.enum(SharedPrefs.NUMBER_DECIMALS, default.decimals),
            shortStyle = prefs.enum(SharedPrefs.NUMBER_SHORT_STYLE, default.shortStyle),
        )
    }

    fun save(prefs: SharedPrefs, format: NumberFormat) {
        prefs.putString(SharedPrefs.NUMBER_GROUPING, format.grouping.name)
        prefs.putString(SharedPrefs.NUMBER_SEPARATORS, format.separators.name)
        prefs.putString(SharedPrefs.NUMBER_DECIMALS, format.decimals.name)
        prefs.putString(SharedPrefs.NUMBER_SHORT_STYLE, format.shortStyle.name)
    }

    private inline fun <reified T : Enum<T>> SharedPrefs.enum(key: String, default: T): T {
        val name = getString(key, null)
        return enumValues<T>().firstOrNull { it.name == name } ?: default
    }
}
