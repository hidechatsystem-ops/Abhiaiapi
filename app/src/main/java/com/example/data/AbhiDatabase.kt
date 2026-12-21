package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        KnowledgeFileEntity::class,
        KnowledgeChunkEntity::class,
        KnowledgeEntryEntity::class,
        PersonaConfigEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class AbhiDatabase : RoomDatabase() {
    abstract fun abhiDao(): AbhiDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN sourcesJson TEXT")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS knowledge_files (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        displayName TEXT NOT NULL,
                        relativePath TEXT NOT NULL,
                        folderName TEXT NOT NULL,
                        mimeType TEXT NOT NULL,
                        fileExtension TEXT NOT NULL,
                        storedPath TEXT NOT NULL,
                        sizeBytes INTEGER NOT NULL,
                        contentHash TEXT NOT NULL,
                        status TEXT NOT NULL,
                        progress INTEGER NOT NULL,
                        errorMessage TEXT,
                        extractedCharCount INTEGER NOT NULL,
                        extractedText TEXT NOT NULL,
                        topicSummary TEXT NOT NULL,
                        entryCount INTEGER NOT NULL,
                        duplicateCount INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        analyzedAt INTEGER
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_knowledge_files_contentHash ON knowledge_files(contentHash)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_knowledge_files_status ON knowledge_files(status)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS knowledge_chunks (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        fileId INTEGER NOT NULL,
                        sourceFileName TEXT NOT NULL,
                        chunkIndex INTEGER NOT NULL,
                        heading TEXT NOT NULL,
                        content TEXT NOT NULL,
                        tokens TEXT NOT NULL,
                        FOREIGN KEY(fileId) REFERENCES knowledge_files(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_knowledge_chunks_fileId ON knowledge_chunks(fileId)")

                db.execSQL("ALTER TABLE knowledge_entries ADD COLUMN topic TEXT NOT NULL DEFAULT 'General'")
                db.execSQL("ALTER TABLE knowledge_entries ADD COLUMN entryType TEXT NOT NULL DEFAULT 'FACT'")
                db.execSQL("ALTER TABLE knowledge_entries ADD COLUMN sourceFileId INTEGER")
                db.execSQL("ALTER TABLE knowledge_entries ADD COLUMN sourceFileName TEXT")
                db.execSQL("ALTER TABLE knowledge_entries ADD COLUMN sourceSnippet TEXT")
                db.execSQL("ALTER TABLE knowledge_entries ADD COLUMN isDuplicate INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE knowledge_entries ADD COLUMN contentFingerprint TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE knowledge_entries ADD COLUMN keywords TEXT NOT NULL DEFAULT ''")

                db.execSQL("CREATE INDEX IF NOT EXISTS index_knowledge_entries_sourceFileId ON knowledge_entries(sourceFileId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_knowledge_entries_topic ON knowledge_entries(topic)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_knowledge_entries_entryType ON knowledge_entries(entryType)")
            }
        }

        @Volatile
        private var instance: AbhiDatabase? = null

        fun getInstance(context: Context): AbhiDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AbhiDatabase::class.java,
                    "abhi_ai.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
