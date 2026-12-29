package com.ivy.data.drive

import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.time.Instant

@Suppress("DataClassTypedIDs") // Drive's own file id
data class DriveBackup(
    val id: String,
    val name: String,
    val created: Instant,
    val transactions: Int,
)

class DriveException(val status: Int) : IOException("Drive request failed: $status")

/** The few calls of the Drive API which backups need. */
class DriveApi(
    private val client: HttpClient,
    private val token: String,
) {
    /** The id of the backup folder, which is created if it's missing. */
    suspend fun folder(): String {
        val found = json(
            client.get(FILES) {
                authorized()
                parameter("q", "name='$FOLDER' and mimeType='$FOLDER_TYPE' and trashed=false")
                parameter("fields", "files(id)")
            }
        ).getValue("files").jsonArray.firstOrNull()
        if (found != null) return found.jsonObject.id()

        val metadata = buildJsonObject {
            put("name", FOLDER)
            put("mimeType", FOLDER_TYPE)
        }
        return json(
            client.post(FILES) {
                authorized()
                contentType(ContentType.Application.Json)
                setBody(metadata.toString())
            }
        ).id()
    }

    /** Newest first. */
    suspend fun list(folder: String): List<DriveBackup> {
        val backups = mutableListOf<DriveBackup>()
        var page: String? = null
        do {
            val response = json(
                client.get(FILES) {
                    authorized()
                    parameter("q", "'$folder' in parents and trashed=false")
                    parameter("fields", "nextPageToken,files(id,name,createdTime,appProperties)")
                    parameter("pageSize", PAGE_SIZE)
                    page?.let { parameter("pageToken", it) }
                }
            )
            response.getValue("files").jsonArray.map { it.jsonObject }.forEach { file ->
                backups += DriveBackup(
                    id = file.id(),
                    name = file.getValue("name").jsonPrimitive.content,
                    created = Instant.parse(file.getValue("createdTime").jsonPrimitive.content),
                    transactions = file["appProperties"]?.jsonObject
                        ?.get(TRANSACTIONS)?.jsonPrimitive?.content?.toIntOrNull() ?: 0
                )
            }
            page = response["nextPageToken"]?.jsonPrimitive?.content
        } while (page != null)
        return backups.sortedByDescending { it.created }
    }

    suspend fun upload(folder: String, name: String, zip: ByteArray, transactions: Int) {
        val metadata = buildJsonObject {
            put("name", name)
            putJsonArray("parents") { add(folder) }
            putJsonObject("appProperties") { put(TRANSACTIONS, transactions.toString()) }
        }
        val body = buildString {
            append("--$BOUNDARY\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n")
            append(metadata)
            append("\r\n--$BOUNDARY\r\nContent-Type: application/zip\r\n\r\n")
        }.toByteArray() + zip + "\r\n--$BOUNDARY--\r\n".toByteArray()

        check(
            client.post(UPLOAD) {
                authorized()
                parameter("uploadType", "multipart")
                setBody(
                    ByteArrayContent(
                        body,
                        ContentType("multipart", "related").withParameter("boundary", BOUNDARY)
                    )
                )
            }
        )
    }

    suspend fun download(id: String): ByteArray = check(
        client.get("$FILES/$id") {
            authorized()
            parameter("alt", "media")
        }
    ).readBytes()

    suspend fun delete(id: String) {
        check(client.delete("$FILES/$id") { authorized() })
    }

    private fun HttpRequestBuilder.authorized() {
        header(HttpHeaders.Authorization, "Bearer $token")
    }

    private fun check(response: HttpResponse): HttpResponse {
        if (!response.status.isSuccess()) throw DriveException(response.status.value)
        return response
    }

    private suspend fun json(response: HttpResponse): JsonObject =
        Json.parseToJsonElement(check(response).bodyAsText()).jsonObject

    private fun JsonObject.id(): String = getValue("id").jsonPrimitive.content

    companion object {
        const val FOLDER = "Ivy Wallet Backups"
        private const val FOLDER_TYPE = "application/vnd.google-apps.folder"
        private const val FILES = "https://www.googleapis.com/drive/v3/files"
        private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3/files"
        private const val BOUNDARY = "ivy-wallet-backup-boundary"
        private const val TRANSACTIONS = "transactions"
        private const val PAGE_SIZE = 100
    }
}
