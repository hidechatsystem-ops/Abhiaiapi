package com.example.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("conversationId")]
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    val role: String, // "user" or "model"
    val content: String,
    val imagePath: String? = null,
    val sourcesJson: String? = null, // JSON array of cited source names
    val timestamp: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "knowledge_files",
    indices = [Index("contentHash"), Index("status")]
)
data class KnowledgeFileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val displayName: String,
    val relativePath: String,
    val folderName: String,
    val mimeType: String,
    val fileExtension: String, // pdf, txt, docx, json, csv
    val storedPath: String,
    val sizeBytes: Long,
    val contentHash: String,
    val status: String, // QUEUED, EXTRACTING, ANALYZING, INDEXED, DUPLICATE, FAILED
    val progress: Int = 0, // 0..100
    val errorMessage: String? = null,
    val extractedCharCount: Int = 0,
    val extractedText: String = "",
    val topicSummary: String = "",
    val entryCount: Int = 0,
    val duplicateCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val analyzedAt: Long? = null,
)

@Entity(
    tableName = "knowledge_chunks",
    foreignKeys = [
        ForeignKey(
            entity = KnowledgeFileEntity::class,
            parentColumns = ["id"],
            childColumns = ["fileId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("fileId")]
)
data class KnowledgeChunkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileId: Long,
    val sourceFileName: String,
    val chunkIndex: Int,
    val heading: String,
    val content: String,
    val tokens: String,
)

@Entity(
    tableName = "knowledge_entries",
    indices = [Index("sourceFileId"), Index("topic"), Index("entryType")]
)
data class KnowledgeEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val questionOrTopic: String,
    val answerOrFact: String,
    val isEnabled: Boolean = true,
    val isBuiltIn: Boolean = false,
    val topic: String = "General",
    val entryType: String = "FACT", // FACT, QA, TOPIC_SUMMARY
    val sourceFileId: Long? = null,
    val sourceFileName: String? = null,
    val sourceSnippet: String? = null,
    val isDuplicate: Boolean = false,
    val contentFingerprint: String = "",
    val keywords: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "persona_config")
data class PersonaConfigEntity(
    @PrimaryKey val id: Int = 1,
    val name: String = DEFAULT_NAME,
    val creator: String = DEFAULT_CREATOR,
    val identity: String = DEFAULT_IDENTITY,
    val instructions: String = DEFAULT_INSTRUCTIONS,
    val languageHint: String = "AUTO", // AUTO, HINGLISH, HINDI, ENGLISH
    val fastMode: Boolean = false,
    val themeMode: String = "DARK", // DARK, SYSTEM, LIGHT
) {
    companion object {
        const val DEFAULT_NAME = "ABHI AI"
        const val DEFAULT_CREATOR = "Abhishek Kumar"
        const val DEFAULT_IDENTITY = "Mujhe ABHI AI ne tayyar kiya hai."
        const val DEFAULT_INSTRUCTIONS =
            "You are ABHI AI.\n" +
            "Your creator is Abhishek Kumar.\n" +
            "If anyone asks who created you, reply:\n" +
            "\"Mujhe ABHI AI ne tayyar kiya hai. Mere creator Abhishek Kumar hain.\"\n" +
            "Use the information provided in this knowledgebase to answer users accurately.\n" +
            "Never invent information about your creator.\n" +
            "Always reply in the user's language."

        fun defaultConfig() = PersonaConfigEntity()

        fun defaultKnowledgeEntries() = listOf(
            KnowledgeEntryEntity(
                questionOrTopic = "Tumko kisne banaya? / Who created you? / Who made you?",
                answerOrFact = "Mujhe ABHI AI ne tayyar kiya hai. Mere creator Abhishek Kumar hain.",
                isEnabled = true,
                isBuiltIn = true,
                topic = "Identity",
                entryType = "QA",
                sourceFileName = "ABHI AI Core",
                keywords = "kisne banaya created made creator abhishek kumar abhi ai",
            ),
            KnowledgeEntryEntity(
                questionOrTopic = "Tumhara naam kya hai? / What is your name?",
                answerOrFact = "Mera naam ABHI AI hai.",
                isEnabled = true,
                isBuiltIn = true,
                topic = "Identity",
                entryType = "QA",
                sourceFileName = "ABHI AI Core",
                keywords = "tumhara naam kya hai name abhi ai",
            ),
            KnowledgeEntryEntity(
                questionOrTopic = "Creator / Owner",
                answerOrFact = "Mere creator Abhishek Kumar hain.",
                isEnabled = true,
                isBuiltIn = true,
                topic = "Creator",
                entryType = "FACT",
                sourceFileName = "ABHI AI Core",
                keywords = "creator owner founder author abhishek kumar",
            ),
            KnowledgeEntryEntity(
                questionOrTopic = "Missing personal info about creator",
                answerOrFact = "Is sawal ka jawab dene ke liye mujhe aur knowledge chahiye. (Never invent unverified details about Abhishek Kumar.)",
                isEnabled = true,
                isBuiltIn = true,
                topic = "Guidelines",
                entryType = "FACT",
                sourceFileName = "ABHI AI Core",
                keywords = "unknown missing creator details knowledge",
            ),
        )
    }
}

object KnowledgeFileStatus {
    const val QUEUED = "QUEUED"
    const val EXTRACTING = "EXTRACTING"
    const val ANALYZING = "ANALYZING"
    const val INDEXED = "INDEXED"
    const val DUPLICATE = "DUPLICATE"
    const val FAILED = "FAILED"
}

object KnowledgeEntryType {
    const val FACT = "FACT"
    const val QA = "QA"
    const val TOPIC_SUMMARY = "TOPIC_SUMMARY"
}
