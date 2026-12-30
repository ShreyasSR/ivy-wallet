package com.ivy.data.sheets

import com.ivy.data.drive.DriveException
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** [Sheets] over Google's Sheets API. */
class SheetsApi(
    private val client: HttpClient,
    private val token: String,
    spreadsheetId: String,
) : Sheets {
    private val base = "https://sheets.googleapis.com/v4/spreadsheets/$spreadsheetId"

    override suspend fun title(): String = metadata("properties.title")
        .getValue("properties").jsonObject.getValue("title").jsonPrimitive.content

    override suspend fun tabs(): List<Tab> = metadata("sheets.properties(sheetId,title,index)")
        .getValue("sheets").jsonArray.map { sheet ->
            val properties = sheet.jsonObject.getValue("properties").jsonObject
            Tab(
                sheetId = properties.getValue("sheetId").jsonPrimitive.int,
                title = properties.getValue("title").jsonPrimitive.content,
                index = properties.getValue("index").jsonPrimitive.int
            )
        }

    override suspend fun read(tab: String): List<List<String>> {
        val range = range(tab, "A1:Z10000").encodeURLPathPart()
        val values = json(client.get("$base/values/$range") { authorized() })["values"]
        return values?.jsonArray?.map { row ->
            row.jsonArray.map { it.jsonPrimitive.content }
        }.orEmpty()
    }

    override suspend fun write(cells: List<CellWrite>) {
        send(
            "$base/values:batchUpdate",
            buildJsonObject {
                put("valueInputOption", "USER_ENTERED")
                putJsonArray("data") {
                    cells.forEach { write ->
                        addJsonObject {
                            put("range", range(write.tab, write.cell))
                            putJsonArray("values") {
                                addJsonArray {
                                    write.values.forEach {
                                        add(
                                            if (it is Number) {
                                                JsonPrimitive(it)
                                            } else {
                                                JsonPrimitive(it.toString())
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        )
    }

    override suspend fun clear(tab: String, ranges: List<String>) {
        send(
            "$base/values:batchClear",
            buildJsonObject {
                putJsonArray("ranges") { ranges.forEach { add(range(tab, it)) } }
            }
        )
    }

    override suspend fun insertColumn(tab: Tab, index: Int) {
        send(
            "$base:batchUpdate",
            buildJsonObject {
                putJsonArray("requests") {
                    addJsonObject {
                        putJsonObject("insertDimension") {
                            putJsonObject("range") {
                                put("sheetId", tab.sheetId)
                                put("dimension", "COLUMNS")
                                put("startIndex", index)
                                put("endIndex", index + 1)
                            }
                            put("inheritFromBefore", true)
                        }
                    }
                }
            }
        )
    }

    private fun range(tab: String, cells: String): String = "'${tab.replace("'", "''")}'!$cells"

    private suspend fun metadata(fields: String): JsonObject =
        json(
            client.get(base) {
                authorized()
                parameter("fields", fields)
            }
        )

    private suspend fun send(url: String, body: JsonObject) {
        json(
            client.post(url) {
                authorized()
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
        )
    }

    private fun HttpRequestBuilder.authorized() {
        header(HttpHeaders.Authorization, "Bearer $token")
    }

    private suspend fun json(response: HttpResponse): JsonObject {
        if (!response.status.isSuccess()) throw DriveException(response.status.value)
        return Json.parseToJsonElement(response.bodyAsText()).jsonObject
    }
}
