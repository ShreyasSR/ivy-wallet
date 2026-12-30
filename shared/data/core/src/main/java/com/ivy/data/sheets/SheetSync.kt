package com.ivy.data.sheets

import java.time.LocalDate

/** A transaction as it goes into the sheet. */
@Suppress("DataClassTypedIDs") // text, as it's written to the sheet
data class SheetEntry(
    val id: String,
    val destination: Destination,
    val date: LocalDate,
    val description: String,
    val amount: Double,
    val notes: String,
)

enum class ChangeKind { Added, Updated, Removed }

data class SheetChange(val kind: ChangeKind, val tab: String)

/** The sheet's layout isn't the one expected, so nothing can be written. */
class SheetLayoutException(message: String) : IllegalStateException(message)

/**
 * Brings the spreadsheet's tabs in line with the app's entries.
 * Rows are recognised by the id column, so rows added by others are never touched.
 */
class SheetSync(private val sheets: Sheets) {
    /**
     * @param entries all entries for the spreadsheet, without the ignored ones
     * @param synced what was written before
     * @param save called after every change, so that an interrupted sync can carry on
     * @param onChange told about every row added, updated or removed
     */
    suspend fun sync(
        entries: List<SheetEntry>,
        synced: Map<String, SyncedRow>,
        save: (Map<String, SyncedRow>) -> Unit,
        onChange: (SheetChange) -> Unit = {},
    ) {
        // fails before anything is changed, if this isn't the expected spreadsheet
        val tabs = sheets.tabs().map { it.title }
        if (Destination.Grocery.tab !in tabs) {
            throw SheetLayoutException("No '${Destination.Grocery.tab}' tab")
        }
        val state = synced.toMutableMap()
        val current = entries.associateBy { it.id }
        (state.keys - current.keys).forEach { id ->
            val tab = state.getValue(id).tab
            val removed = remove(tab, id)
            state.remove(id)
            save(state)
            if (removed) onChange(SheetChange(ChangeKind.Removed, tab))
        }
        entries.sortedBy { it.date }.forEach { entry ->
            val before = state[entry.id]
            val hash = entry.hashCode()
            if (before?.hash == hash) return@forEach

            val tab = entry.destination.tab
            val moved = before != null && before.tab != tab
            if (before != null && moved && remove(before.tab, entry.id)) {
                onChange(SheetChange(ChangeKind.Removed, before.tab))
            }
            // a row which was deleted by hand in the sheet isn't added again
            val written = put(entry, addIfMissing = before == null || moved)
            state[entry.id] = SyncedRow(hash, tab)
            save(state)
            written?.let { onChange(SheetChange(it, tab)) }
        }
    }

    private suspend fun put(entry: SheetEntry, addIfMissing: Boolean): ChangeKind? {
        val destination = entry.destination
        val tab = destination.tab
        val table = table(tab)
        val existing = table.rowOf(entry.id)
        if (existing == null && !addIfMissing) return null

        val date = entry.date.toString()
        val values: List<Any> = when (destination) {
            is Destination.Travel -> listOf(
                date,
                text(destination.who),
                text(subCategory(destination.subCategory)),
                text(entry.description),
                entry.amount,
                text(entry.notes)
            )

            else -> listOf(date, text(entry.description), entry.amount, text(entry.notes))
        }
        val row = (existing ?: table.nextRow(values.size)) + 1
        sheets.write(
            listOf(
                CellWrite(tab, "A$row", values),
                CellWrite(tab, "${column(table.idColumn)}$row", listOf(text(entry.id)))
            )
        )
        return if (existing == null) ChangeKind.Added else ChangeKind.Updated
    }

    private suspend fun remove(tab: String, id: String): Boolean {
        val table = if (sheets.tabs().any { it.title == tab }) table(tab) else null
        val found = table?.rowOf(id) ?: return false
        val row = found + 1
        val last = column(width(tab) - 1)
        sheets.clear(tab, listOf("A$row:$last$row", "${column(table.idColumn)}$row"))
        return true
    }

    /** The sub category as listed, adding it to the list if it's new. */
    private suspend fun subCategory(name: String): String {
        if (sheets.tabs().none { it.title == CATEGORIES }) return name
        val grid = sheets.read(CATEGORIES)
        val listed = grid.drop(1).map { it.firstOrNull().orEmpty() }
        val known = listed.firstOrNull { it.equals(name, ignoreCase = true) }
        if (known == null) {
            val row = listed.indexOfLast { it.isNotBlank() } + BELOW_LIST
            sheets.write(listOf(CellWrite(CATEGORIES, "A$row", listOf(text(name)))))
        }
        return known ?: name
    }

    /** The entries of a tab. An id column is put before "Month" if there's none yet. */
    private suspend fun table(tab: String): Table {
        val grid = sheets.read(tab)
        val header = grid.indexOfFirst { it.firstOrNull()?.trim() == FIRST_HEADER }
        if (header < 0) throw SheetLayoutException("No header row in $tab")

        val id = grid[header].indexOfFirst { it.trim() == ID_HEADER }
        if (id >= 0) return Table(grid, header, id)

        val month = grid[header].indexOfFirst { it.trim() == MONTH_HEADER }
        if (month < 0) throw SheetLayoutException("No '$MONTH_HEADER' column in $tab")
        // inside the filtered columns, so that sorting keeps the id with its row
        sheets.insertColumn(sheets.tabs().first { it.title == tab }, month)
        sheets.write(listOf(CellWrite(tab, "${column(month)}${header + 1}", listOf(ID_HEADER))))
        return Table(sheets.read(tab), header, month)
    }

    /** Where the entries are. Rows and columns count from 0. */
    private class Table(val grid: List<List<String>>, val header: Int, val idColumn: Int) {
        fun rowOf(id: String): Int? =
            (header + 1 until grid.size).firstOrNull { grid[it].getOrNull(idColumn) == id }

        /** The row after the last one with anything in its first [width] columns. */
        fun nextRow(width: Int): Int {
            val last = (header + 1 until grid.size).lastOrNull { row ->
                grid[row].take(width).any { it.isNotBlank() }
            }
            return (last ?: header) + 1
        }
    }

    companion object {
        const val ID_HEADER = "Ivy Wallet ID"
        const val CATEGORIES = "Categories"
        private const val FIRST_HEADER = "Date"
        private const val MONTH_HEADER = "Month"
        private const val TRAVEL_WIDTH = 6
        private const val WIDTH = 4
        private const val BELOW_LIST = 3 // from an index in the list to the next row, 1-based

        /** How many columns an entry of a tab fills. */
        private fun width(tab: String): Int =
            if (tab == Destination.Travel.TAB) TRAVEL_WIDTH else WIDTH

        fun column(index: Int): String = ('A' + index).toString()

        /** Keeps the sheet from reading typed text as a number, date or formula. */
        fun text(value: String): String = if (value.isEmpty()) "" else "'$value"
    }
}
