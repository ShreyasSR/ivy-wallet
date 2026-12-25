package com.ivy.base.number

import io.kotest.matchers.shouldBe
import org.junit.Test
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols

class NumberFormattingTest {
    private val default = NumberFormat(separators = NumberSeparators.CommaDot)
    private val indian = default.copy(grouping = DigitGrouping.Indian, shortStyle = ShortStyle.Indian)

    @Test
    fun `defaults match the previous format`() {
        val previous = DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance())

        listOf(0.0, 5.005, 999.999, 1000.0, -1234567.891, 12345678.5).forEach {
            NumberFormatting.amount(it, NumberFormat()) shouldBe previous.format(it)
        }
    }

    @Test
    fun `indian grouping`() {
        NumberFormatting.amount(999.0, indian) shouldBe "999.00"
        NumberFormatting.amount(1000.0, indian) shouldBe "1,000.00"
        NumberFormatting.amount(123456.0, indian) shouldBe "1,23,456.00"
        NumberFormatting.amount(-12345678.9, indian) shouldBe "-1,23,45,678.90"
    }

    @Test
    fun `separators and grouping`() {
        val dotComma = default.copy(separators = NumberSeparators.DotComma)
        val none = default.copy(grouping = DigitGrouping.None)

        NumberFormatting.amount(1234567.5, dotComma) shouldBe "1.234.567,50"
        NumberFormatting.amount(1234567.5, none) shouldBe "1234567.50"
    }

    @Test
    fun `decimals only change what is displayed`() {
        val never = default.copy(decimals = DecimalsMode.Never)
        val hideZero = default.copy(decimals = DecimalsMode.HideZero)

        NumberFormatting.amount(1234.75, never) shouldBe "1,235"
        NumberFormatting.editableAmount(1234.75, never) shouldBe "1,234.75"
        NumberFormatting.amount(1234.0, hideZero) shouldBe "1,234"
        NumberFormatting.amount(1234.5, hideZero) shouldBe "1,234.50"
    }

    @Test
    fun `crypto keeps its precision`() {
        val never = default.copy(decimals = DecimalsMode.Never)

        NumberFormatting.crypto(0.000012, never) shouldBe "0.000012"
        NumberFormatting.crypto(2.0, never) shouldBe "2"
    }

    @Test
    fun `short styles`() {
        NumberFormatting.short(150_000.0, default) shouldBe "150k"
        NumberFormatting.short(2_500_000.0, default) shouldBe "2.50m"
        NumberFormatting.short(150_000.0, indian) shouldBe "1.50L"
        NumberFormatting.short(-25_000_000.0, indian) shouldBe "-2.50Cr"
        NumberFormatting.short(150_000.0, default.copy(shortStyle = ShortStyle.Off)) shouldBe
            "150,000.00"
    }
}
