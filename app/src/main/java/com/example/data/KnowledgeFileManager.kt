package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID

data class DiscoveredUpload(
    val uri: Uri,
    val displayName: String,
    val relativePath: String,
    val folderName: String,
    val mimeType: String,
    val extension: String,
    val sizeBytes: Long,
)

data class StoredFileInfo(
    val storedPath: String,
    val sizeBytes: Long,
    val contentHash: String,
)

object KnowledgeFileManager {
    val SUPPORTED_EXTENSIONS = setOf("pdf", "txt", "docx", "json", "csv")
    val SUPPORTED_MIME_TYPES = arrayOf(
        "application/pdf",
        "text/plain",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/json",
        "text/json",
        "text/csv",
        "text/comma-separated-values",
        "application/csv",
        "application/octet-stream",
    )

    const val MAX_FILE_SIZE_BYTES = 25L * 1024L * 1024L // 25 MB safety limit
    const val MAX_FOLDER_FILES = 50

    suspend fun discoverFilesFromTree(context: Context, treeUri: Uri): List<DiscoveredUpload> =
        withContext(Dispatchers.IO) {
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext emptyList()
            val rootName = sanitizeDisplayName(rootDoc.name ?: "Uploaded Folder")
            val results = mutableListOf<DiscoveredUpload>()
            walkDirectory(rootDoc, rootName, rootName, results)
            results
        }

    private fun walkDirectory(
        dir: DocumentFile,
        rootFolderName: String,
        currentPath: String,
        results: MutableList<DiscoveredUpload>,
    ) {
        if (results.size >= MAX_FOLDER_FILES) return
        val children = dir.listFiles()
        for (child in children) {
            if (results.size >= MAX_FOLDER_FILES) break
            val name = sanitizeDisplayName(child.name ?: continue)
            if (child.isDirectory) {
                walkDirectory(child, rootFolderName, "$currentPath/$name", results)
            } else if (child.isFile) {
                val ext = extractExtension(name, child.type)
                if (ext in SUPPORTED_EXTENSIONS) {
                    val size = child.length().coerceAtLeast(0L)
                    if (size <= MAX_FILE_SIZE_BYTES) {
                        results.add(
                            DiscoveredUpload(
                                uri = child.uri,
                                displayName = name,
                                relativePath = "$currentPath/$name",
                                folderName = rootFolderName,
                                mimeType = child.type ?: mimeForExtension(ext),
                                extension = ext,
                                sizeBytes = size,
                            )
                        )
                    }
                }
            }
        }
    }

    suspend fun resolveSingleFileUris(context: Context, uris: List<Uri>): List<DiscoveredUpload> =
        withContext(Dispatchers.IO) {
            uris.mapNotNull { uri ->
                val meta = queryUriMetadata(context, uri) ?: return@mapNotNull null
                val (name, size) = meta
                val safeName = sanitizeDisplayName(name)
                val mime = context.contentResolver.getType(uri)
                val ext = extractExtension(safeName, mime)
                if (ext !in SUPPORTED_EXTENSIONS) return@mapNotNull null
                if (size > MAX_FILE_SIZE_BYTES) return@mapNotNull null
                DiscoveredUpload(
                    uri = uri,
                    displayName = safeName,
                    relativePath = safeName,
                    folderName = "Direct Upload",
                    mimeType = mime ?: mimeForExtension(ext),
                    extension = ext,
                    sizeBytes = size,
                )
            }
        }

    private fun queryUriMetadata(context: Context, uri: Uri): Pair<String, Long>? {
        return try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return null
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                val name = if (nameIndex >= 0) cursor.getString(nameIndex) ?: "document" else "document"
                val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else 0L
                name to size
            } ?: run {
                val fallbackName = uri.lastPathSegment?.substringAfterLast('/') ?: "document"
                fallbackName to 0L
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun saveToPrivateStorage(
        context: Context,
        uri: Uri,
        extension: String,
    ): StoredFileInfo = withContext(Dispatchers.IO) {
        val safeExt = extension.lowercase(Locale.US).takeIf { it in SUPPORTED_EXTENSIONS } ?: "txt"
        val folder = File(context.filesDir, "knowledge_files").apply { mkdirs() }
        val target = File(folder, "kb_${UUID.randomUUID()}.$safeExt")
        val digest = MessageDigest.getInstance("SHA-256")
        var totalBytes = 0L

        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Could not open selected file.")

        input.use { stream ->
            FileOutputStream(target).use { out ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = stream.read(buffer)
                    if (read <= 0) break
                    totalBytes += read
                    if (totalBytes > MAX_FILE_SIZE_BYTES) {
                        out.close()
                        target.delete()
                        throw IllegalArgumentException("File exceeds 25 MB limit.")
                    }
                    digest.update(buffer, 0, read)
                    out.write(buffer, 0, read)
                }
            }
        }

        val hashHex = digest.digest().joinToString("") { "%02x".format(it) }
        StoredFileInfo(
            storedPath = target.absolutePath,
            sizeBytes = totalBytes,
            contentHash = hashHex,
        )
    }

    fun deletePrivateFile(storedPath: String) {
        if (storedPath.isBlank()) return
        try {
            val file = File(storedPath)
            if (file.exists() && file.parentFile?.name == "knowledge_files") {
                file.delete()
            }
        } catch (_: Exception) {
            // Safe ignore
        }
    }

    fun extractExtension(fileName: String, mimeType: String?): String {
        val dotExt = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        if (dotExt in SUPPORTED_EXTENSIONS) return dotExt
        return when (mimeType?.lowercase(Locale.US)) {
            "application/pdf" -> "pdf"
            "text/plain" -> "txt"
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
            "application/json", "text/json" -> "json"
            "text/csv", "text/comma-separated-values", "application/csv" -> "csv"
            else -> ""
        }
    }

    private fun mimeForExtension(ext: String): String = when (ext) {
        "pdf" -> "application/pdf"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "json" -> "application/json"
        "csv" -> "text/csv"
        else -> "text/plain"
    }

    private fun sanitizeDisplayName(raw: String): String {
        return raw.replace(Regex("[\\\\/\\u0000-\\u001F]"), "_").trim().ifBlank { "document" }
    }

    fun sha256Text(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }
}
