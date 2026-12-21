package com.example.data

import android.content.Context
import android.util.Log
import com.example.ai.KnowledgeAnalyzer
import kotlinx.coroutines.CancellationException

private const val TAG = "KnowledgeIngestion"

data class UploadProgressSnapshot(
    val isActive: Boolean = false,
    val totalFiles: Int = 0,
    val completedFiles: Int = 0,
    val currentFileName: String = "",
    val stageLabel: String = "",
)

class KnowledgeIngestionEngine(
    private val context: Context,
    private val repository: AbhiRepository,
    private val analyzer: KnowledgeAnalyzer = KnowledgeAnalyzer(),
) {

    suspend fun ingestUploads(
        uploads: List<DiscoveredUpload>,
        onProgress: (UploadProgressSnapshot) -> Unit,
    ): String {
        if (uploads.isEmpty()) {
            return "No supported PDF, TXT, DOCX, JSON, or CSV files found."
        }

        var indexed = 0
        var duplicates = 0
        var failed = 0
        var aiNotesCount = 0

        uploads.forEachIndexed { index, upload ->
            onProgress(
                UploadProgressSnapshot(
                    isActive = true,
                    totalFiles = uploads.size,
                    completedFiles = index,
                    currentFileName = upload.displayName,
                    stageLabel = "Saving securely…"
                )
            )

            var createdFileId: Long? = null
            try {
                val stored = KnowledgeFileManager.saveToPrivateStorage(
                    context = context,
                    uri = upload.uri,
                    extension = upload.extension,
                )

                val existingDup = repository.findDuplicateFile(stored.contentHash)
                if (existingDup != null) {
                    duplicates++
                    KnowledgeFileManager.deletePrivateFile(stored.storedPath)
                    repository.insertKnowledgeFile(
                        KnowledgeFileEntity(
                            displayName = upload.displayName,
                            relativePath = upload.relativePath,
                            folderName = upload.folderName,
                            mimeType = upload.mimeType,
                            fileExtension = upload.extension,
                            storedPath = "",
                            sizeBytes = stored.sizeBytes,
                            contentHash = stored.contentHash,
                            status = KnowledgeFileStatus.DUPLICATE,
                            progress = 100,
                            errorMessage = "Duplicate of \"${existingDup.displayName}\"",
                            extractedCharCount = existingDup.extractedCharCount,
                            topicSummary = existingDup.topicSummary,
                            entryCount = 0,
                            duplicateCount = 1,
                        )
                    )
                    return@forEachIndexed
                }

                val fileId = repository.insertKnowledgeFile(
                    KnowledgeFileEntity(
                        displayName = upload.displayName,
                        relativePath = upload.relativePath,
                        folderName = upload.folderName,
                        mimeType = upload.mimeType,
                        fileExtension = upload.extension,
                        storedPath = stored.storedPath,
                        sizeBytes = stored.sizeBytes,
                        contentHash = stored.contentHash,
                        status = KnowledgeFileStatus.EXTRACTING,
                        progress = 20,
                    )
                )
                createdFileId = fileId

                onProgress(
                    UploadProgressSnapshot(
                        isActive = true,
                        totalFiles = uploads.size,
                        completedFiles = index,
                        currentFileName = upload.displayName,
                        stageLabel = "Extracting text…"
                    )
                )

                val extractedText = DocumentTextExtractor.extractText(
                    context = context,
                    storedPath = stored.storedPath,
                    extension = upload.extension,
                )

                if (extractedText.isBlank()) {
                    failed++
                    repository.updateFileStatus(
                        id = fileId,
                        status = KnowledgeFileStatus.FAILED,
                        progress = 100,
                        errorMessage = "No readable text found in this file."
                    )
                    return@forEachIndexed
                }

                val savedFile = repository.getKnowledgeFile(fileId) ?: return@forEachIndexed
                val hasAiNote = indexAndAnalyzeFile(
                    file = savedFile,
                    extractedText = extractedText,
                    onStage = { stage, pct ->
                        repository.updateFileStatus(fileId, KnowledgeFileStatus.ANALYZING, pct)
                        onProgress(
                            UploadProgressSnapshot(
                                isActive = true,
                                totalFiles = uploads.size,
                                completedFiles = index,
                                currentFileName = upload.displayName,
                                stageLabel = stage
                            )
                        )
                    }
                )
                if (hasAiNote) aiNotesCount++
                indexed++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed++
                Log.e(TAG, "Failed ingesting ${upload.displayName}", e)
                if (createdFileId != null) {
                    repository.updateFileStatus(
                        id = createdFileId,
                        status = KnowledgeFileStatus.FAILED,
                        progress = 100,
                        errorMessage = e.localizedMessage ?: "Failed to process file."
                    )
                }
            }
        }

        onProgress(UploadProgressSnapshot(isActive = false))

        return buildString {
            append("Processed ${uploads.size} file(s): $indexed indexed")
            if (duplicates > 0) append(", $duplicates duplicate")
            if (failed > 0) append(", $failed failed")
            if (aiNotesCount > 0) append(" (text indexed; AI analysis needs retry)")
        }
    }

    suspend fun reanalyzeExistingFile(
        file: KnowledgeFileEntity,
        onProgress: (UploadProgressSnapshot) -> Unit,
    ): String {
        onProgress(
            UploadProgressSnapshot(
                isActive = true,
                totalFiles = 1,
                completedFiles = 0,
                currentFileName = file.displayName,
                stageLabel = "Reading stored file…"
            )
        )
        return try {
            val extracted = file.extractedText.ifBlank {
                if (file.storedPath.isNotBlank()) {
                    repository.updateFileStatus(file.id, KnowledgeFileStatus.EXTRACTING, 25)
                    DocumentTextExtractor.extractText(context, file.storedPath, file.fileExtension)
                } else {
                    ""
                }
            }
            if (extracted.isBlank()) {
                repository.updateFileStatus(
                    file.id,
                    KnowledgeFileStatus.FAILED,
                    100,
                    "No readable text available to re-analyze."
                )
                onProgress(UploadProgressSnapshot(isActive = false))
                return "No readable text found for ${file.displayName}."
            }

            val hasAiNote = indexAndAnalyzeFile(
                file = file,
                extractedText = extracted,
                onStage = { stage, pct ->
                    repository.updateFileStatus(file.id, KnowledgeFileStatus.ANALYZING, pct)
                    onProgress(
                        UploadProgressSnapshot(
                            isActive = true,
                            totalFiles = 1,
                            completedFiles = 0,
                            currentFileName = file.displayName,
                            stageLabel = stage
                        )
                    )
                }
            )
            onProgress(UploadProgressSnapshot(isActive = false))
            if (hasAiNote) {
                "${file.displayName} re-indexed locally; AI enrichment unavailable right now."
            } else {
                "Re-analyzed ${file.displayName} successfully."
            }
        } catch (e: CancellationException) {
            onProgress(UploadProgressSnapshot(isActive = false))
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Re-analyze failed for ${file.displayName}", e)
            repository.updateFileStatus(
                file.id,
                KnowledgeFileStatus.FAILED,
                100,
                e.localizedMessage ?: "Re-analysis failed."
            )
            onProgress(UploadProgressSnapshot(isActive = false))
            "Re-analyze failed: ${e.localizedMessage ?: "Unknown error"}"
        }
    }

    /**
     * Chunks text into searchable DB index immediately, then runs AI analysis to extract topics,
     * facts, Q&A pairs, and duplicates. Returns true if an AI warning/error note was attached.
     */
    private suspend fun indexAndAnalyzeFile(
        file: KnowledgeFileEntity,
        extractedText: String,
        onStage: suspend (String, Int) -> Unit,
    ): Boolean {
        onStage("Indexing searchable chunks…", 50)
        val chunks = KnowledgeRetriever.chunkDocument(
            fileId = file.id,
            sourceFileName = file.displayName,
            text = extractedText,
        )
        repository.replaceChunksForFile(file.id, chunks)

        onStage("Running AI analysis…", 75)
        val existingOtherEntries = repository.getAllKnowledgeEntries()
            .filter { it.sourceFileId != file.id }

        val analysis = analyzer.analyzeDocument(
            fileId = file.id,
            fileName = file.displayName,
            extractedText = extractedText,
            existingEntries = existingOtherEntries,
        )

        repository.replaceEntriesForFile(file.id, analysis.entries)

        val uniqueEntriesCount = analysis.entries.count { !it.isDuplicate }
        val topicLine = analysis.topics.joinToString(", ")
            .ifBlank { file.folderName }

        repository.updateKnowledgeFile(
            file.copy(
                status = KnowledgeFileStatus.INDEXED,
                progress = 100,
                errorMessage = analysis.aiErrorNote,
                extractedCharCount = extractedText.length,
                extractedText = extractedText,
                topicSummary = topicLine,
                entryCount = uniqueEntriesCount,
                duplicateCount = analysis.duplicateCount,
                analyzedAt = System.currentTimeMillis(),
            )
        )
        return analysis.aiErrorNote != null
    }
}
