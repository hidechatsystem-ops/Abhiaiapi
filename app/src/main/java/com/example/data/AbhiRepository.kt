package com.example.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray

class AbhiRepository(private val dao: AbhiDao) {

    val conversations: Flow<List<ConversationEntity>> = dao.observeConversations()

    val knowledgeEntries: Flow<List<KnowledgeEntryEntity>> = dao.observeKnowledgeEntries()

    val knowledgeFiles: Flow<List<KnowledgeFileEntity>> = dao.observeKnowledgeFiles()

    val chunkCount: Flow<Int> = dao.observeChunkCount()

    val personaConfig: Flow<PersonaConfigEntity> = dao.observePersonaConfig()
        .map { it ?: PersonaConfigEntity.defaultConfig() }

    fun observeMessages(conversationId: Long): Flow<List<MessageEntity>> =
        dao.observeMessages(conversationId)

    suspend fun ensureSeeded() {
        if (dao.getPersonaConfig() == null) {
            dao.savePersonaConfig(PersonaConfigEntity.defaultConfig())
        }
        if (dao.countKnowledgeEntries() == 0) {
            dao.insertKnowledgeEntries(PersonaConfigEntity.defaultKnowledgeEntries())
        }
    }

    suspend fun getMessages(conversationId: Long): List<MessageEntity> =
        dao.getMessages(conversationId)

    suspend fun getAllKnowledgeEntries(): List<KnowledgeEntryEntity> =
        dao.getAllKnowledgeEntries()

    suspend fun getAllKnowledgeChunks(): List<KnowledgeChunkEntity> =
        dao.getAllKnowledgeChunks()

    suspend fun createConversation(firstPrompt: String): Long {
        val cleanTitle = firstPrompt.trim()
            .replace(Regex("\\s+"), " ")
            .take(42)
            .ifBlank { "New Chat" }
        val now = System.currentTimeMillis()
        return dao.insertConversation(
            ConversationEntity(
                title = cleanTitle,
                createdAt = now,
                updatedAt = now,
            )
        )
    }

    suspend fun addMessage(
        conversationId: Long,
        role: String,
        content: String,
        imagePath: String? = null,
        sources: List<String> = emptyList(),
    ): Long {
        val now = System.currentTimeMillis()
        val sourcesJson = if (sources.isNotEmpty()) JSONArray(sources.distinct()).toString() else null
        val id = dao.insertMessage(
            MessageEntity(
                conversationId = conversationId,
                role = role,
                content = content,
                imagePath = imagePath,
                sourcesJson = sourcesJson,
                timestamp = now,
            )
        )
        dao.touchConversation(conversationId, now)
        return id
    }

    suspend fun deleteConversation(id: Long) = dao.deleteConversation(id)

    suspend fun clearAllConversations() = dao.deleteAllConversations()

    suspend fun savePersona(config: PersonaConfigEntity) = dao.savePersonaConfig(config)

    suspend fun resetPersonaToDefault(current: PersonaConfigEntity) {
        val defaults = PersonaConfigEntity.defaultConfig()
        dao.savePersonaConfig(
            defaults.copy(
                languageHint = current.languageHint,
                fastMode = current.fastMode,
                themeMode = current.themeMode,
            )
        )
    }

    // Knowledge Files & Chunks
    suspend fun insertKnowledgeFile(file: KnowledgeFileEntity): Long =
        dao.insertKnowledgeFile(file)

    suspend fun updateKnowledgeFile(file: KnowledgeFileEntity) =
        dao.updateKnowledgeFile(file)

    suspend fun updateFileStatus(id: Long, status: String, progress: Int, errorMessage: String? = null) =
        dao.updateFileStatus(id, status, progress, errorMessage)

    suspend fun getKnowledgeFile(id: Long): KnowledgeFileEntity? =
        dao.getKnowledgeFile(id)

    suspend fun findDuplicateFile(hash: String, excludeId: Long = -1L): KnowledgeFileEntity? =
        dao.findFileByHash(hash, excludeId)

    suspend fun replaceChunksForFile(fileId: Long, chunks: List<KnowledgeChunkEntity>) {
        dao.deleteChunksForFile(fileId)
        if (chunks.isNotEmpty()) {
            dao.insertKnowledgeChunks(chunks)
        }
    }

    suspend fun replaceEntriesForFile(fileId: Long, entries: List<KnowledgeEntryEntity>) {
        dao.deleteEntriesForFile(fileId)
        if (entries.isNotEmpty()) {
            dao.insertKnowledgeEntries(entries)
        }
    }

    suspend fun deleteKnowledgeFile(file: KnowledgeFileEntity) {
        dao.deleteEntriesForFile(file.id)
        dao.deleteChunksForFile(file.id)
        dao.deleteKnowledgeFile(file)
        KnowledgeFileManager.deletePrivateFile(file.storedPath)
    }

    // Knowledge Entries
    suspend fun saveKnowledgeEntry(entry: KnowledgeEntryEntity) {
        val fp = KnowledgeRetriever.normalizedFingerprint(entry.questionOrTopic, entry.answerOrFact)
        val kw = KnowledgeRetriever.tokenizeUnique("${entry.questionOrTopic} ${entry.answerOrFact} ${entry.topic}")
            .joinToString(" ")
        val updated = entry.copy(
            contentFingerprint = fp,
            keywords = kw,
            updatedAt = System.currentTimeMillis()
        )
        if (updated.id == 0L) {
            dao.insertKnowledgeEntry(updated)
        } else {
            dao.updateKnowledgeEntry(updated)
        }
    }

    suspend fun insertBulkEntries(entries: List<KnowledgeEntryEntity>) {
        if (entries.isNotEmpty()) dao.insertKnowledgeEntries(entries)
    }

    suspend fun toggleKnowledgeEntry(entry: KnowledgeEntryEntity) {
        dao.updateKnowledgeEntry(
            entry.copy(
                isEnabled = !entry.isEnabled,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteKnowledgeEntry(entry: KnowledgeEntryEntity) =
        dao.deleteKnowledgeEntry(entry)
}
