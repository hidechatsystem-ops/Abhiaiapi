package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AbhiDao {
    // Conversations
    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    fun observeConversations(): Flow<List<ConversationEntity>>

    @Insert
    suspend fun insertConversation(conversation: ConversationEntity): Long

    @Query("UPDATE conversations SET updatedAt = :timestamp, title = :title WHERE id = :id")
    suspend fun updateConversation(id: Long, title: String, timestamp: Long)

    @Query("UPDATE conversations SET updatedAt = :timestamp WHERE id = :id")
    suspend fun touchConversation(id: Long, timestamp: Long)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteConversation(id: Long)

    @Query("DELETE FROM conversations")
    suspend fun deleteAllConversations()

    // Messages
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp ASC, id ASC")
    fun observeMessages(conversationId: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp ASC, id ASC")
    suspend fun getMessages(conversationId: Long): List<MessageEntity>

    @Insert
    suspend fun insertMessage(message: MessageEntity): Long

    // Knowledge files
    @Query("SELECT * FROM knowledge_files ORDER BY createdAt DESC, id DESC")
    fun observeKnowledgeFiles(): Flow<List<KnowledgeFileEntity>>

    @Query("SELECT * FROM knowledge_files WHERE id = :id")
    suspend fun getKnowledgeFile(id: Long): KnowledgeFileEntity?

    @Query("SELECT * FROM knowledge_files WHERE contentHash = :hash AND id != :excludeId LIMIT 1")
    suspend fun findFileByHash(hash: String, excludeId: Long = -1L): KnowledgeFileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertKnowledgeFile(file: KnowledgeFileEntity): Long

    @Update
    suspend fun updateKnowledgeFile(file: KnowledgeFileEntity)

    @Query(
        "UPDATE knowledge_files SET status = :status, progress = :progress, errorMessage = :errorMessage WHERE id = :id"
    )
    suspend fun updateFileStatus(id: Long, status: String, progress: Int, errorMessage: String? = null)

    @Delete
    suspend fun deleteKnowledgeFile(file: KnowledgeFileEntity)

    // Knowledge chunks (RAG index)
    @Query("SELECT * FROM knowledge_chunks")
    suspend fun getAllKnowledgeChunks(): List<KnowledgeChunkEntity>

    @Query("SELECT COUNT(*) FROM knowledge_chunks")
    fun observeChunkCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertKnowledgeChunks(chunks: List<KnowledgeChunkEntity>)

    @Query("DELETE FROM knowledge_chunks WHERE fileId = :fileId")
    suspend fun deleteChunksForFile(fileId: Long)

    // Knowledge entries
    @Query("SELECT * FROM knowledge_entries ORDER BY isBuiltIn DESC, updatedAt DESC")
    fun observeKnowledgeEntries(): Flow<List<KnowledgeEntryEntity>>

    @Query("SELECT * FROM knowledge_entries")
    suspend fun getAllKnowledgeEntries(): List<KnowledgeEntryEntity>

    @Query("SELECT COUNT(*) FROM knowledge_entries")
    suspend fun countKnowledgeEntries(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertKnowledgeEntry(entry: KnowledgeEntryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertKnowledgeEntries(entries: List<KnowledgeEntryEntity>)

    @Update
    suspend fun updateKnowledgeEntry(entry: KnowledgeEntryEntity)

    @Delete
    suspend fun deleteKnowledgeEntry(entry: KnowledgeEntryEntity)

    @Query("DELETE FROM knowledge_entries WHERE sourceFileId = :fileId")
    suspend fun deleteEntriesForFile(fileId: Long)

    // Persona config
    @Query("SELECT * FROM persona_config WHERE id = 1")
    fun observePersonaConfig(): Flow<PersonaConfigEntity?>

    @Query("SELECT * FROM persona_config WHERE id = 1")
    suspend fun getPersonaConfig(): PersonaConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun savePersonaConfig(config: PersonaConfigEntity)
}
