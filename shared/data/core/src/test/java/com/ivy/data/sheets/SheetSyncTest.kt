package com.ivy.data.sheets

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.LocalDate

class SheetSyncTest {
    /** A spreadsheet in memory. */
    private class FakeSheets : Sheets {
        val grids = linkedMapOf<String, MutableList<MutableList<String>>>()

        override suspend fun title(): String = "Finances"
        override suspend fun tabs(): List<Tab> =
            grids.keys.mapIndexed { i, title -> Tab(i, title, i) }
        override suspend fun read(tab: String): List<List<String>> =
            grids.getValue(tab).map { it.toList() }

        override suspend fun write(cells: List<CellWrite>): Unit = cells.forEach { write ->
            val (row, column) = position(write.cell)
            write.values.forEachIndexed { i, value ->
                set(write.tab, row, column + i, value.toString().removePrefix("'"))
            }
        }

        override suspend fun clear(tab: String, ranges: List<String>): Unit = ranges.forEach { range ->
            val (top, left) = position(range.substringBefore(":"))
            val (bottom, right) = position(range.substringAfter(":"))
            grids.getValue(tab).forEachIndexed { r, row ->
                row.indices.filter { r in top..bottom && it in left..right }
                    .forEach { row[it] = "" }
            }
        }

        override suspend fun insertColumn(tab: Tab, index: Int) {
            grids.getValue(tab.title).forEach { if (it.size > index) it.add(index, "") }
        }

        fun set(tab: String, row: Int, column: Int, value: String) {
            val grid = grids.getValue(tab)
            while (grid.size <= row) grid.add(mutableListOf())
            while (grid[row].size <= column) grid[row].add("")
            grid[row][column] = value
        }

        fun row(tab: String, row: Int): List<String> = grids.getValue(tab)[row - 1]

        private fun position(cell: String): Pair<Int, Int> = cell.drop(1).toInt() - 1 to (cell[0] - 'A')
    }

    private val today = LocalDate.of(2026, 12, 30)
    private var synced = emptyMap<String, SyncedRow>()

    private fun sheets() = FakeSheets().apply {
        grids[TAB] = mutableListOf(
            mutableListOf("Total shown", "", "54"),
            mutableListOf("Date", "Title", "Amount", "Description", "Ivy Wallet ID", "Month"),
            mutableListOf("2-Dec-26", "Milk", "54", "", "", "2026-12 Dec"),
            // the month formula leaves unused rows blank
            mutableListOf("", "", "", "", "", ""),
        )
    }

    private val changes = mutableListOf<SheetChange>()

    private fun entry(
        id: String,
        amount: Double = 100.0,
        destination: Destination = Destination.Grocery
    ) = SheetEntry(id, destination, today, "Instamart - Sh", amount, "Eggs")

    private suspend fun FakeSheets.sync(vararg entries: SheetEntry) {
        SheetSync(this).sync(
            entries = entries.toList(),
            synced = synced,
            save = { synced = it.toMap() },
            onChange = { changes.add(it) }
        )
    }

    private fun FakeSheets.addOtherTabs() {
        grids["Raghu"] = mutableListOf(
            mutableListOf("Total shown"),
            mutableListOf("Date", "Title", "Amount", "Description", "Month"),
        )
        grids[Destination.Travel.TAB] = mutableListOf(
            mutableListOf("Total shown"),
            mutableListOf("Date", "Who", "Sub category", "Title", "Amount", "Description", "Month"),
        )
        grids["Categories"] = mutableListOf(mutableListOf("Sub categories"), mutableListOf("Temple"))
    }

    @Test
    fun `adds an id column inside the other tabs`() = runTest {
        val sheets = sheets().apply { addOtherTabs() }

        sheets.sync(entry("a", destination = Destination.Raghu))

        sheets.row("Raghu", 2) shouldBe
            listOf("Date", "Title", "Amount", "Description", "Ivy Wallet ID", "Month")
        sheets.row("Raghu", 3)[4] shouldBe "a"
        changes shouldBe listOf(SheetChange(ChangeKind.Added, "Raghu"))
    }

    @Test
    fun `lists a new sub category and reuses a listed one`() = runTest {
        val sheets = sheets().apply { addOtherTabs() }

        sheets.sync(
            entry("a", destination = Destination.Travel("Appa", "temple")),
            entry("b", destination = Destination.Travel("Amma", "Medical")),
        )

        val travel = Destination.Travel.TAB
        sheets.row(travel, 3).take(3) shouldBe listOf("2026-12-30", "Appa", "Temple")
        sheets.row(travel, 4).take(3) shouldBe listOf("2026-12-30", "Amma", "Medical")
        sheets.row("Categories", 3) shouldBe listOf("Medical")
    }

    @Test
    fun `moves a row whose destination changes`() = runTest {
        val sheets = sheets().apply { addOtherTabs() }
        sheets.sync(entry("a"))

        sheets.sync(entry("a", destination = Destination.Raghu))

        sheets.row(TAB, 4).take(5).all { it.isEmpty() } shouldBe true
        sheets.row("Raghu", 3)[4] shouldBe "a"
        changes.map { it.kind } shouldBe
            listOf(ChangeKind.Added, ChangeKind.Removed, ChangeKind.Added)
    }

    @Test
    fun `appends below the last entry`() = runTest {
        val sheets = sheets()

        sheets.sync(entry("a"))

        sheets.row(TAB, 4).take(5) shouldBe
            listOf("2026-12-30", "Instamart - Sh", "100.0", "Eggs", "a")
    }

    @Test
    fun `updates and removes only its own row`() = runTest {
        val sheets = sheets()
        sheets.sync(entry("a"))

        sheets.sync(entry("a", amount = 120.0))
        sheets.row(TAB, 4)[2] shouldBe "120.0"

        sheets.sync()
        sheets.row(TAB, 4).take(5).all { it.isEmpty() } shouldBe true
        sheets.row(TAB, 3)[1] shouldBe "Milk"
    }

    @Test
    fun `does not add back a row deleted in the sheet`() = runTest {
        val sheets = sheets()
        sheets.sync(entry("a"))
        sheets.clear(TAB, listOf("A4:F4"))

        sheets.sync(entry("a", amount = 120.0))

        sheets.row(TAB, 4).all { it.isEmpty() } shouldBe true
    }

    @Test
    fun `changes nothing in a spreadsheet without the tab`() = runTest {
        val sheets = FakeSheets().apply { grids["Dec 26"] = mutableListOf() }
        synced = mapOf("a" to SyncedRow(1))

        shouldThrow<SheetLayoutException> { sheets.sync() }

        synced.keys shouldBe setOf("a")
    }

    private companion object {
        const val TAB = "Home & Grocery"
    }
}
