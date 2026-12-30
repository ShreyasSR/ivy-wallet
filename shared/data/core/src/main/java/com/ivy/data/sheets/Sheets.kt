package com.ivy.data.sheets

/** A tab of a spreadsheet. */
@Suppress("DataClassTypedIDs") // the API's own number
data class Tab(val sheetId: Int, val title: String, val index: Int)

/** Cells to write, starting at [cell] (e.g. "A9") of a tab. */
data class CellWrite(val tab: String, val cell: String, val values: List<Any>)

/** The few things the sync needs from a spreadsheet. */
interface Sheets {
    suspend fun title(): String
    suspend fun tabs(): List<Tab>

    /** The shown values of a tab, row by row from A1. Trailing blanks are left out. */
    suspend fun read(tab: String): List<List<String>>

    /** Writes values as if they were typed into the cells. */
    suspend fun write(cells: List<CellWrite>)

    /** Empties ranges such as "A9:D9" of a tab, keeping their formatting. */
    suspend fun clear(tab: String, ranges: List<String>)

    /** Inserts an empty column at [index], counting from 0. */
    suspend fun insertColumn(tab: Tab, index: Int)
}
