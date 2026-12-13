package com.drivefoldersync.app.drive

import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.TimeUnit

class DriveApiClient(
    private val tokenProvider: suspend () -> String
) {
    private val gson = Gson()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    companion object {
        private const val FILES_BASE_URL = "https://www.googleapis.com/drive/v3/files"
        private const val UPLOAD_BASE_URL = "https://www.googleapis.com/upload/drive/v3/files"
        private const val FILE_FIELDS = "id,name,mimeType,modifiedTime,size,md5Checksum,parents,trashed"
    }

    suspend fun listFolders(parentId: String = "root"): List<DriveFileDto> = withContext(Dispatchers.IO) {
        val query = "'$parentId' in parents and mimeType = '${DriveFileDto.FOLDER_MIME_TYPE}' and trashed = false"
        listQuery(query)
    }

    suspend fun createFolder(name: String, parentId: String = "root"): DriveFileDto = withContext(Dispatchers.IO) {
        val token = tokenProvider()
        val payload = mapOf(
            "name" to name,
            "mimeType" to DriveFileDto.FOLDER_MIME_TYPE,
            "parents" to listOf(parentId)
        )
        val url = FILES_BASE_URL.toHttpUrl().newBuilder()
            .addQueryParameter("fields", FILE_FIELDS)
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .post(gson.toJson(payload).toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        executeJson(request, DriveFileDto::class.java)
    }

    /**
     * Recursively lists all non-Google-Workspace binary files inside a Drive folder,
     * returning a map keyed by normalized relative path (e.g. "notes/todo.txt").
     */
    suspend fun listFilesRecursively(rootFolderId: String): Map<String, RemoteFileRecord> =
        withContext(Dispatchers.IO) {
            val result = linkedMapOf<String, RemoteFileRecord>()
            walkFolder(rootFolderId, "", result)
            result
        }

    private suspend fun walkFolder(
        folderId: String,
        prefix: String,
        output: MutableMap<String, RemoteFileRecord>
    ) {
        val children = listQuery("'$folderId' in parents and trashed = false")
        for (item in children) {
            val relPath = if (prefix.isEmpty()) item.name else "$prefix/${item.name}"
            when {
                item.isFolder -> walkFolder(item.id, relPath, output)
                item.isGoogleWorkspaceDoc -> {
                    // Native Google Docs/Sheets/Slides have no direct binary stream without export;
                    // skip to avoid corrupting cloud-only collaborative documents.
                }
                else -> {
                    output[relPath] = RemoteFileRecord(
                        id = item.id,
                        relativePath = relPath,
                        name = item.name,
                        mimeType = item.mimeType,
                        modifiedTimeMs = item.modifiedTimeMs,
                        sizeBytes = item.sizeBytes,
                        md5Checksum = item.md5Checksum
                    )
                }
            }
        }
    }

    /**
     * Ensures nested Drive subfolders exist for a relative path like "sub/dir/file.txt"
     * and returns the immediate parent folder ID.
     */
    suspend fun ensureRemoteParentFolder(
        rootFolderId: String,
        relativePath: String,
        folderIdCache: MutableMap<String, String>
    ): String {
        val segments = relativePath.split('/').filter { it.isNotEmpty() }
        if (segments.size <= 1) return rootFolderId

        var currentParentId = rootFolderId
        var currentPath = ""
        for (i in 0 until segments.size - 1) {
            val folderName = segments[i]
            currentPath = if (currentPath.isEmpty()) folderName else "$currentPath/$folderName"
            val cached = folderIdCache[currentPath]
            if (cached != null) {
                currentParentId = cached
                continue
            }
            val escapedName = folderName.replace("'", "\\'")
            val existing = listQuery(
                "'$currentParentId' in parents and name = '$escapedName' " +
                    "and mimeType = '${DriveFileDto.FOLDER_MIME_TYPE}' and trashed = false"
            ).firstOrNull()
            val folderId = existing?.id ?: createFolder(folderName, currentParentId).id
            folderIdCache[currentPath] = folderId
            currentParentId = folderId
        }
        return currentParentId
    }

    suspend fun uploadNewFile(
        parentFolderId: String,
        fileName: String,
        mimeType: String,
        modifiedTimeMs: Long,
        contentBytes: ByteArray
    ): DriveFileDto = withContext(Dispatchers.IO) {
        val token = tokenProvider()
        val boundary = "drive_sync_${UUID.randomUUID()}"
        val metadataJson = gson.toJson(
            mapOf(
                "name" to fileName,
                "parents" to listOf(parentFolderId),
                "modifiedTime" to DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(modifiedTimeMs))
            )
        )
        val multipartBody = buildMultipartBody(boundary, metadataJson, mimeType, contentBytes)
        val url = UPLOAD_BASE_URL.toHttpUrl().newBuilder()
            .addQueryParameter("uploadType", "multipart")
            .addQueryParameter("fields", FILE_FIELDS)
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .post(multipartBody.toRequestBody("multipart/related; boundary=$boundary".toMediaType()))
            .build()
        executeJson(request, DriveFileDto::class.java)
    }

    suspend fun updateFile(
        fileId: String,
        mimeType: String,
        modifiedTimeMs: Long,
        contentBytes: ByteArray
    ): DriveFileDto = withContext(Dispatchers.IO) {
        val token = tokenProvider()
        val boundary = "drive_sync_${UUID.randomUUID()}"
        val metadataJson = gson.toJson(
            mapOf(
                "modifiedTime" to DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(modifiedTimeMs))
            )
        )
        val multipartBody = buildMultipartBody(boundary, metadataJson, mimeType, contentBytes)
        val url = "$UPLOAD_BASE_URL/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("uploadType", "multipart")
            .addQueryParameter("fields", FILE_FIELDS)
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .patch(multipartBody.toRequestBody("multipart/related; boundary=$boundary".toMediaType()))
            .build()
        executeJson(request, DriveFileDto::class.java)
    }

    suspend fun downloadFile(fileId: String, outputStream: OutputStream) = withContext(Dispatchers.IO) {
        val token = tokenProvider()
        val url = "$FILES_BASE_URL/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("alt", "media")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Drive download failed (${response.code}): ${response.body?.string()}")
            }
            val input: InputStream = response.body?.byteStream()
                ?: throw IOException("Empty response body while downloading $fileId")
            input.use { stream ->
                stream.copyTo(outputStream)
            }
        }
    }

    /**
     * Safely moves a Drive file to Trash rather than permanently deleting it.
     */
    suspend fun trashFile(fileId: String) = withContext(Dispatchers.IO) {
        val token = tokenProvider()
        val url = "$FILES_BASE_URL/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("fields", "id,trashed")
            .build()
        val body = gson.toJson(mapOf("trashed" to true))
            .toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .patch(body)
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Failed to trash Drive file $fileId (${response.code})")
            }
        }
    }

    private suspend fun listQuery(query: String): List<DriveFileDto> {
        val allFiles = mutableListOf<DriveFileDto>()
        var pageToken: String? = null
        do {
            val token = tokenProvider()
            val urlBuilder = FILES_BASE_URL.toHttpUrl().newBuilder()
                .addQueryParameter("q", query)
                .addQueryParameter("fields", "nextPageToken,files($FILE_FIELDS)")
                .addQueryParameter("pageSize", "1000")
            if (pageToken != null) {
                urlBuilder.addQueryParameter("pageToken", pageToken)
            }
            val request = Request.Builder()
                .url(urlBuilder.build())
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            val page = executeJson(request, DriveFileListResponse::class.java)
            allFiles += page.files
            pageToken = page.nextPageToken
        } while (!pageToken.isNullOrEmpty())
        return allFiles
    }

    private fun <T> executeJson(request: Request, clazz: Class<T>): T {
        httpClient.newCall(request).execute().use { response ->
            val bodyStr = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException("Google Drive API error ${response.code}: $bodyStr")
            }
            return gson.fromJson(bodyStr, clazz)
        }
    }

    private fun buildMultipartBody(
        boundary: String,
        metadataJson: String,
        mimeType: String,
        contentBytes: ByteArray
    ): ByteArray {
        val header = buildString {
            append("--").append(boundary).append("\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(metadataJson).append("\r\n")
            append("--").append(boundary).append("\r\n")
            append("Content-Type: ").append(mimeType).append("\r\n\r\n")
        }.toByteArray(Charsets.UTF_8)
        val footer = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)
        return header + contentBytes + footer
    }
}
