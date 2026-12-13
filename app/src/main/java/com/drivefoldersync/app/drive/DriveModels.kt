package com.drivefoldersync.app.drive

import com.google.gson.annotations.SerializedName
import java.time.Instant

data class DriveFileDto(
    @SerializedName("id") val id: String,
    @SerializedName("name") val name: String,
    @SerializedName("mimeType") val mimeType: String,
    @SerializedName("modifiedTime") val modifiedTime: String? = null,
    @SerializedName("size") val size: String? = null,
    @SerializedName("md5Checksum") val md5Checksum: String? = null,
    @SerializedName("parents") val parents: List<String>? = null,
    @SerializedName("trashed") val trashed: Boolean? = null
) {
    val isFolder: Boolean
        get() = mimeType == FOLDER_MIME_TYPE

    val isGoogleWorkspaceDoc: Boolean
        get() = mimeType.startsWith("application/vnd.google-apps.") && !isFolder

    val modifiedTimeMs: Long
        get() = try {
            modifiedTime?.let { Instant.parse(it).toEpochMilli() } ?: 0L
        } catch (_: Exception) {
            0L
        }

    val sizeBytes: Long
        get() = size?.toLongOrNull() ?: 0L

    companion object {
        const val FOLDER_MIME_TYPE = "application/vnd.google-apps.folder"
    }
}

data class DriveFileListResponse(
    @SerializedName("nextPageToken") val nextPageToken: String? = null,
    @SerializedName("files") val files: List<DriveFileDto> = emptyList()
)

data class RemoteFileRecord(
    val id: String,
    val relativePath: String,
    val name: String,
    val mimeType: String,
    val modifiedTimeMs: Long,
    val sizeBytes: Long,
    val md5Checksum: String?
)
