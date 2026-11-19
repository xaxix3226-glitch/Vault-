package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.local.dao.NoteDao
import com.example.data.local.dao.NoteDocumentDao
import com.example.data.local.dao.NoteFolderDao
import com.example.data.local.dao.QuestionDao
import com.example.data.local.dao.QuizResultDao
import com.example.data.local.dao.StatsDao
import com.example.data.local.dao.SubjectDao
import com.example.data.local.dao.TopicDao
import com.example.data.local.entity.NoteAttachment
import com.example.data.local.entity.NoteDocumentEntity
import com.example.data.local.entity.NoteEntity
import com.example.data.local.entity.NoteFolderEntity
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.QuizResultEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.ui.theme.SubjectColorPalette

@Database(
    entities = [
        SubjectEntity::class,
        TopicEntity::class,
        NoteEntity::class,
        NoteFolderEntity::class,
        NoteDocumentEntity::class,
        QuestionEntity::class,
        QuizResultEntity::class
    ],
    version = 7,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun subjectDao(): SubjectDao
    abstract fun topicDao(): TopicDao
    abstract fun noteDao(): NoteDao
    abstract fun noteFolderDao(): NoteFolderDao
    abstract fun noteDocumentDao(): NoteDocumentDao
    abstract fun questionDao(): QuestionDao
    abstract fun quizResultDao(): QuizResultDao
    abstract fun statsDao(): StatsDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE questions ADD COLUMN label TEXT DEFAULT NULL")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS quiz_results (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        subjectId INTEGER NOT NULL,
                        score INTEGER NOT NULL,
                        total INTEGER NOT NULL,
                        takenAt INTEGER NOT NULL,
                        FOREIGN KEY (subjectId) REFERENCES subjects(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_quiz_results_subjectId ON quiz_results(subjectId)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notes ADD COLUMN attachmentsJson TEXT NOT NULL DEFAULT '[]'")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE questions ADD COLUMN subjectId INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "UPDATE questions SET subjectId = COALESCE((SELECT topics.subjectId FROM topics WHERE topics.id = questions.topicId), 0)"
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val defaultColor = SubjectColorPalette.first()
                db.execSQL("ALTER TABLE topics ADD COLUMN color INTEGER NOT NULL DEFAULT $defaultColor")

                // Assign a distinct unused colour per subject to every pre-existing topic
                val usedPerSubject = mutableMapOf<Long, MutableSet<Long>>()
                val updates = mutableListOf<Pair<Long, Long>>()

                db.query("SELECT id, subjectId FROM topics ORDER BY subjectId ASC, id ASC").use { cursor ->
                    val idIdx = cursor.getColumnIndex("id")
                    val subjectIdx = cursor.getColumnIndex("subjectId")
                    while (cursor.moveToNext()) {
                        val topicId = cursor.getLong(idIdx)
                        val subjectId = cursor.getLong(subjectIdx)
                        val used = usedPerSubject.getOrPut(subjectId) { mutableSetOf() }
                        val chosen = SubjectColorPalette.firstOrNull { it !in used }
                            ?: SubjectColorPalette[used.size % SubjectColorPalette.size]
                        used.add(chosen)
                        updates.add(topicId to chosen)
                    }
                }

                for ((topicId, chosenColor) in updates) {
                    db.execSQL(
                        "UPDATE topics SET color = ? WHERE id = ?",
                        arrayOf<Any>(chosenColor, topicId)
                    )
                }
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `note_folders` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `subjectId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_note_folders_subjectId` ON `note_folders` (`subjectId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `note_documents` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `subjectId` INTEGER NOT NULL,
                        `folderId` INTEGER,
                        `displayName` TEXT NOT NULL,
                        `filePath` TEXT NOT NULL,
                        `pageCount` INTEGER NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `coverPath` TEXT,
                        `sha256Hash` TEXT NOT NULL DEFAULT '',
                        `addedAt` INTEGER NOT NULL,
                        `lastOpenedAt` INTEGER NOT NULL,
                        `lastPage` INTEGER NOT NULL,
                        FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`folderId`) REFERENCES `note_folders`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_note_documents_subjectId` ON `note_documents` (`subjectId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_note_documents_folderId` ON `note_documents` (`folderId`)")

                // Carry forward any pre-existing PDF attachments from notes.attachmentsJson
                val legacyDocs = mutableListOf<Array<Any?>>()
                db.query("SELECT id, subjectId, attachmentsJson, updatedAt FROM notes").use { cursor ->
                    val subjIdx = cursor.getColumnIndex("subjectId")
                    val attIdx = cursor.getColumnIndex("attachmentsJson")
                    val updIdx = cursor.getColumnIndex("updatedAt")
                    while (cursor.moveToNext()) {
                        val subjectId = cursor.getLong(subjIdx)
                        val json = cursor.getString(attIdx)
                        val addedAt = cursor.getLong(updIdx)
                        val pdfs = NoteAttachment.listFromJsonString(json).filter { it.isPdf() }
                        pdfs.forEach { pdf ->
                            legacyDocs.add(
                                arrayOf(
                                    subjectId,
                                    null,
                                    pdf.displayName,
                                    pdf.filePath,
                                    1,
                                    pdf.sizeBytes,
                                    null,
                                    "",
                                    addedAt,
                                    0L,
                                    0
                                )
                            )
                        }
                    }
                }
                for (args in legacyDocs) {
                    db.execSQL(
                        """
                        INSERT INTO note_documents
                        (subjectId, folderId, displayName, filePath, pageCount, sizeBytes, coverPath, sha256Hash, addedAt, lastOpenedAt, lastPage)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """.trimIndent(),
                        args
                    )
                }
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE questions ADD COLUMN marks INTEGER DEFAULT NULL")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "study_vault.db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7
                    )
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }

        fun closeAndResetInstance() {
            synchronized(this) {
                runCatching {
                    if (INSTANCE?.isOpen == true) {
                        INSTANCE?.close()
                    }
                }
                INSTANCE = null
            }
        }
    }
}
