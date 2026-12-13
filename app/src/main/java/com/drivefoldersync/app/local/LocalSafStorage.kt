package com.drivefoldersync.app.local

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest

data class LocalFileRecord(
    val relativePath: String,
    val name: String,
    val uri: Uri,
    val mimeType: String,
    val lastModifiedMs: Long,
    val sizeBytes: Long,
    val md5Checksum: String?
)

class LocalSafStorage(private val context: Context) {

    /**
     * Recursively enumerates all files inside a SAF tree URI.
     */
    suspend fun listFilesRecursively(treeUri: Uri): Map<String, LocalFileRecord> =
        withContext(Dispatchers.IO) {
            val root = DocumentFile.fromTreeUri(context, treeUri)
                ?: throw IOException("Cannot access local folder URI: $treeUri")
            val result = linkedMapOf<String, LocalFileRecord>()
            walkTree(root, "", result)
            result
        }

    private fun walkTree(
        dir: DocumentFile,
        prefix: String,
        output: MutableMap<String, LocalFileRecord>
    ) {
        for (child in dir.listFiles()) {
            val name = child.name ?: continue
            val relPath = if (prefix.isEmpty()) name else "$prefix/$name"
            if (child.isDirectory) {
                walkTree(child, relPath, output)
            } else if (child.isFile) {
                val mime = child.type ?: guessMimeType(name)
                output[relPath] = LocalFileRecord(
                    relativePath = relPath,
                    name = name,
                    uri = child.uri,
                    mimeType = mime,
                    lastModifiedMs = child.lastModified(),
                    sizeBytes = child.length(),
                    md5Checksum = computeMd5(child.uri)
                )
            }
        }
    }

    suspend fun readBytes(uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IOException("Unable to read local file: $uri")
    }

    /**
     * Opens an OutputStream for writing or overwriting a file at [relativePath] under [treeUri],
     * creating intermediate directories if needed.
     */
    suspend fun writeFile(
        treeUri: Uri,
        relativePath: String,
        mimeType: String,
        writer: suspend (OutputStream) -> Unit
    ): LocalFileRecord = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IOException("Cannot access local folder URI: $treeUri")
        val segments = relativePath.split('/').filter { it.isNotEmpty() }
        require(segments.isNotEmpty()) { "Invalid relative path: $relativePath" }

        var currentDir = root
        for (i in 0 until segments.size - 1) {
            val folderName = segments[i]
            currentDir = currentDir.findFile(folderName)?.takeIf { it.isDirectory }
                ?: currentDir.createDirectory(folderName)
                ?: throw IOException("Failed to create local subfolder: $folderName")
        }

        val fileName = segments.last()
        val targetDoc = currentDir.findFile(fileName)?.takeIf { it.isFile }
            ?: currentDir.createFile(mimeType, fileName)
            ?: throw IOException("Failed to create local file: $relativePath")

        // Use "wt" mode to truncate existing content cleanly before writing.
        context.contentResolver.openOutputStream(targetDoc.uri, "wt")?.use { out ->
            writer(out)
        } ?: throw IOException("Unable to open output stream for $relativePath")

        LocalFileRecord(
            relativePath = relativePath,
            name = fileName,
            uri = targetDoc.uri,
            mimeType = targetDoc.type ?: mimeType,
            lastModifiedMs = targetDoc.lastModified(),
            sizeBytes = targetDoc.length(),
            md5Checksum = computeMd5(targetDoc.uri)
        )
    }

    suspend fun deleteFile(treeUri: Uri, relativePath: String): Boolean = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext false
        val segments = relativePath.split('/').filter { it.isNotEmpty() }
        var current: DocumentFile = root
        for (segment in segments) {
            current = current.findFile(segment) ?: return@withContext false
        }
        current.delete()
    }

    private fun computeMd5(uri: Uri): String? {
        return try {
            val digest = MessageDigest.getInstance("MD5")
            context.contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(8192)
                var read: Int
                while (input.read(buffer).also { read = it } != -1) {
                    digest.update(buffer, 0, read)
                }
            } ?: return null
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            null
        }
    }

    private fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: "application/octet-stream"
    }
}
