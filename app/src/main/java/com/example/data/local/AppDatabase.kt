package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.local.dao.AiImportDao
import com.example.data.local.dao.NoteDao
import com.example.data.local.dao.NoteDocumentDao
import com.example.data.local.dao.NoteFolderDao
import com.example.data.local.dao.PaperDao
import com.example.data.local.dao.PaperFolderDao
import com.example.data.local.dao.QuestionAttemptDao
import com.example.data.local.dao.QuestionCompletionDao
import com.example.data.local.dao.QuestionDao
import com.example.data.local.dao.QuizResultDao
import com.example.data.local.dao.ReferenceSheetDao
import com.example.data.local.dao.StatsDao
import com.example.data.local.dao.SubjectDao
import com.example.data.local.dao.TopicDao
import com.example.data.local.entity.AiCachedDocumentEntity
import com.example.data.local.entity.AiCachedGeminiRequestEntity
import com.example.data.local.entity.AiImportJobEntity
import com.example.data.local.entity.AiImportPaperEntity
import com.example.data.local.entity.AiImportResultEntity
import com.example.data.local.entity.NoteAttachment
import com.example.data.local.entity.NoteDocumentEntity
import com.example.data.local.entity.NoteEntity
import com.example.data.local.entity.NoteFolderEntity
import com.example.data.local.entity.PaperEntity
import com.example.data.local.entity.PaperFolderEntity
import com.example.data.local.entity.QuestionAttemptEntity
import com.example.data.local.entity.QuestionCompletionEntity
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.QuizResultEntity
import com.example.data.local.entity.ReferenceSheetEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.util.DbSafetyManager
import com.example.ui.theme.SubjectColorPalette

@Database(
    entities = [
        SubjectEntity::class,
        TopicEntity::class,
        NoteEntity::class,
        NoteFolderEntity::class,
        NoteDocumentEntity::class,
        QuestionEntity::class,
        QuestionAttemptEntity::class,
        QuestionCompletionEntity::class,
        QuizResultEntity::class,
        PaperEntity::class,
        PaperFolderEntity::class,
        ReferenceSheetEntity::class,
        AiImportJobEntity::class,
        AiImportPaperEntity::class,
        AiImportResultEntity::class,
        AiCachedDocumentEntity::class,
        AiCachedGeminiRequestEntity::class
    ],
    version = 29,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun subjectDao(): SubjectDao
    abstract fun topicDao(): TopicDao
    abstract fun noteDao(): NoteDao
    abstract fun noteFolderDao(): NoteFolderDao
    abstract fun noteDocumentDao(): NoteDocumentDao
    abstract fun questionDao(): QuestionDao
    abstract fun questionAttemptDao(): QuestionAttemptDao
    abstract fun questionCompletionDao(): QuestionCompletionDao
    abstract fun quizResultDao(): QuizResultDao
    abstract fun statsDao(): StatsDao
    abstract fun paperDao(): PaperDao
    abstract fun paperFolderDao(): PaperFolderDao
    abstract fun referenceSheetDao(): ReferenceSheetDao
    abstract fun aiImportDao(): AiImportDao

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

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE questions ADD COLUMN timeTakenSeconds INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE questions ADD COLUMN lastAttemptAt INTEGER DEFAULT NULL")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `question_attempts` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `questionId` INTEGER NOT NULL,
                        `timeTakenSeconds` INTEGER NOT NULL,
                        `targetSeconds` INTEGER,
                        `marks` INTEGER,
                        `completedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`questionId`) REFERENCES `questions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_question_attempts_questionId` ON `question_attempts` (`questionId`)")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `subjects` ADD COLUMN `deletedAt` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `topics` ADD COLUMN `deletedAt` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `questions` ADD COLUMN `deletedAt` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `deletedAt` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `note_folders` ADD COLUMN `deletedAt` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `note_documents` ADD COLUMN `deletedAt` INTEGER DEFAULT NULL")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `subjects` ADD COLUMN `lastPractisedAt` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `questions` ADD COLUMN `questionHash` TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `questions` ADD COLUMN `isRevisit` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `questions` ADD COLUMN `practisedAt` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `questions` ADD COLUMN `paperYear` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `questions` ADD COLUMN `paperType` TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `subjects` ADD COLUMN `sortOrder` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `subjects` ADD COLUMN `isArchived` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `topics` ADD COLUMN `sortOrder` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE `subjects` SET `sortOrder` = `id`")
                db.execSQL("UPDATE `topics` SET `sortOrder` = `id`")
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `questions` ADD COLUMN `sortIndex` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE `questions` SET `sortIndex` = `id`")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `papers` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `subjectId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `paperYear` INTEGER DEFAULT NULL,
                        `paperType` TEXT DEFAULT NULL,
                        `totalMarks` INTEGER NOT NULL DEFAULT 150,
                        `paperPdfPath` TEXT NOT NULL,
                        `memoPdfPath` TEXT DEFAULT NULL,
                        `coverPath` TEXT DEFAULT NULL,
                        `pageCount` INTEGER NOT NULL,
                        `memoPageCount` INTEGER NOT NULL DEFAULT 0,
                        `paperSizeBytes` INTEGER NOT NULL,
                        `memoSizeBytes` INTEGER NOT NULL DEFAULT 0,
                        `sha256Hash` TEXT NOT NULL DEFAULT '',
                        `lastTimeTakenSeconds` INTEGER DEFAULT NULL,
                        `lastAttemptAt` INTEGER DEFAULT NULL,
                        `lastPage` INTEGER NOT NULL DEFAULT 0,
                        `addedAt` INTEGER NOT NULL,
                        `deletedAt` INTEGER DEFAULT NULL,
                        FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_papers_subjectId` ON `papers` (`subjectId`)")
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `paper_folders` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `subjectId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `deletedAt` INTEGER DEFAULT NULL,
                        FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_paper_folders_subjectId` ON `paper_folders` (`subjectId`)")

                val subjectIdsWithPapers = mutableListOf<Long>()
                db.query("SELECT DISTINCT `subjectId` FROM `papers` ORDER BY `subjectId` ASC").use { cursor ->
                    while (cursor.moveToNext()) {
                        subjectIdsWithPapers.add(cursor.getLong(0))
                    }
                }
                val now = System.currentTimeMillis()
                for (subjectId in subjectIdsWithPapers) {
                    db.execSQL(
                        "INSERT INTO `paper_folders` (`subjectId`, `name`, `createdAt`, `deletedAt`) VALUES (?, ?, ?, NULL)",
                        arrayOf<Any>(subjectId, "My papers", now)
                    )
                }

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `papers_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `subjectId` INTEGER NOT NULL,
                        `folderId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `paperYear` INTEGER DEFAULT NULL,
                        `paperType` TEXT DEFAULT NULL,
                        `totalMarks` INTEGER NOT NULL,
                        `paperPdfPath` TEXT NOT NULL,
                        `memoPdfPath` TEXT DEFAULT NULL,
                        `coverPath` TEXT DEFAULT NULL,
                        `pageCount` INTEGER NOT NULL,
                        `memoPageCount` INTEGER NOT NULL,
                        `paperSizeBytes` INTEGER NOT NULL,
                        `memoSizeBytes` INTEGER NOT NULL,
                        `sha256Hash` TEXT NOT NULL,
                        `lastTimeTakenSeconds` INTEGER DEFAULT NULL,
                        `lastAttemptAt` INTEGER DEFAULT NULL,
                        `lastPage` INTEGER NOT NULL,
                        `addedAt` INTEGER NOT NULL,
                        `deletedAt` INTEGER DEFAULT NULL,
                        FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`folderId`) REFERENCES `paper_folders`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    INSERT INTO `papers_new` (
                        `id`, `subjectId`, `folderId`, `name`, `paperYear`, `paperType`, `totalMarks`,
                        `paperPdfPath`, `memoPdfPath`, `coverPath`, `pageCount`, `memoPageCount`,
                        `paperSizeBytes`, `memoSizeBytes`, `sha256Hash`, `lastTimeTakenSeconds`,
                        `lastAttemptAt`, `lastPage`, `addedAt`, `deletedAt`
                    )
                    SELECT
                        p.`id`, p.`subjectId`, pf.`id`, p.`name`, p.`paperYear`, p.`paperType`, p.`totalMarks`,
                        p.`paperPdfPath`, p.`memoPdfPath`, p.`coverPath`, p.`pageCount`, p.`memoPageCount`,
                        p.`paperSizeBytes`, p.`memoSizeBytes`, p.`sha256Hash`, p.`lastTimeTakenSeconds`,
                        p.`lastAttemptAt`, p.`lastPage`, p.`addedAt`, p.`deletedAt`
                    FROM `papers` p
                    INNER JOIN `paper_folders` pf ON pf.`subjectId` = p.`subjectId`
                    """.trimIndent()
                )

                db.execSQL("DROP TABLE `papers`")
                db.execSQL("ALTER TABLE `papers_new` RENAME TO `papers`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_papers_subjectId` ON `papers` (`subjectId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_papers_folderId` ON `papers` (`folderId`)")
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE questions ADD COLUMN sourceText TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE questions ADD COLUMN answerSourceText TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE questions ADD COLUMN rendererVersion INTEGER NOT NULL DEFAULT 1")
            }
        }

        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ai_import_jobs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `subjectId` INTEGER NOT NULL,
                        `topicId` INTEGER NOT NULL,
                        `promptText` TEXT NOT NULL,
                        `modelId` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `statusMessage` TEXT DEFAULT NULL,
                        `totalPapers` INTEGER NOT NULL,
                        `completedPapers` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `isCancelled` INTEGER NOT NULL,
                        FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_import_jobs_subjectId` ON `ai_import_jobs` (`subjectId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_import_jobs_topicId` ON `ai_import_jobs` (`topicId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ai_import_papers` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `jobId` INTEGER NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `questionPathsJson` TEXT NOT NULL,
                        `questionIsPdf` INTEGER NOT NULL,
                        `questionPageCount` INTEGER NOT NULL,
                        `memoPathsJson` TEXT DEFAULT NULL,
                        `memoDisplayName` TEXT DEFAULT NULL,
                        `memoIsPdf` INTEGER NOT NULL,
                        `memoPageCount` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `errorMessage` TEXT DEFAULT NULL,
                        `notes` TEXT DEFAULT NULL,
                        `retryCount` INTEGER NOT NULL,
                        FOREIGN KEY(`jobId`) REFERENCES `ai_import_jobs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_import_papers_jobId` ON `ai_import_papers` (`jobId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ai_import_results` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `jobId` INTEGER NOT NULL,
                        `paperItemId` INTEGER NOT NULL,
                        `subjectId` INTEGER NOT NULL,
                        `topicId` INTEGER NOT NULL,
                        `paperName` TEXT NOT NULL,
                        `questionLabel` TEXT NOT NULL,
                        `topicGuess` TEXT NOT NULL,
                        `qFromPage` INTEGER NOT NULL,
                        `qToPage` INTEGER NOT NULL,
                        `memoFromPage` INTEGER DEFAULT NULL,
                        `memoToPage` INTEGER DEFAULT NULL,
                        `confidence` TEXT NOT NULL,
                        `reason` TEXT NOT NULL,
                        `needsCheck` INTEGER NOT NULL,
                        `checkMessage` TEXT DEFAULT NULL,
                        `status` TEXT NOT NULL,
                        `trimTop` REAL NOT NULL,
                        `trimBottom` REAL NOT NULL,
                        `memoTrimTop` REAL NOT NULL,
                        `memoTrimBottom` REAL NOT NULL,
                        `savedQuestionId` INTEGER DEFAULT NULL,
                        `createdAt` INTEGER NOT NULL,
                        FOREIGN KEY(`jobId`) REFERENCES `ai_import_jobs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`paperItemId`) REFERENCES `ai_import_papers`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_import_results_jobId` ON `ai_import_results` (`jobId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_import_results_paperItemId` ON `ai_import_results` (`paperItemId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_import_results_subjectId` ON `ai_import_results` (`subjectId`)")
            }
        }

        val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `qStartLine` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `qStartYPercent` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `qNextLine` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `qEndYPercent` REAL NOT NULL DEFAULT 100.0")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `qStartYFraction` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `qEndYFraction` REAL NOT NULL DEFAULT 1.0")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `memoStartLine` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `memoStartYPercent` REAL DEFAULT NULL")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `memoNextLine` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `memoEndYPercent` REAL DEFAULT NULL")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `memoStartYFraction` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `memoEndYFraction` REAL NOT NULL DEFAULT 1.0")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `hasPageError` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `isCutUncertain` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `qCutPreviewPath` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `memoCutPreviewPath` TEXT DEFAULT NULL")
                db.execSQL("UPDATE `ai_import_results` SET `hasPageError` = `needsCheck`")
            }
        }

        val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ai_cached_documents` (
                        `contentHash` TEXT NOT NULL,
                        `isPdf` INTEGER NOT NULL,
                        `pageCount` INTEGER NOT NULL,
                        `usedOcr` INTEGER NOT NULL,
                        `pagesJson` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`contentHash`)
                    )
                    """.trimIndent()
                )
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `qStartLineId` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `qNextLineId` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `memoStartLineId` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `memoNextLineId` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `isWholePages` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `ai_import_jobs` ADD COLUMN `pauseRequested` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `ai_import_jobs` ADD COLUMN `pausedUntilEpochMs` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `ai_import_jobs` ADD COLUMN `deletedAt` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `ai_import_papers` ADD COLUMN `foundCount` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE `ai_import_jobs` SET `status` = 'PAUSED_DAILY' WHERE `status` = 'PAUSED_QUOTA'")
            }
        }

        val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `numberingNotice` TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ai_cached_gemini_requests` (
                        `paperHash` TEXT NOT NULL,
                        `requestText` TEXT NOT NULL,
                        `labelsJson` TEXT NOT NULL,
                        `notes` TEXT DEFAULT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`paperHash`, `requestText`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_22_23 = object : Migration(22, 23) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `questions` ADD COLUMN `isDone` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `ai_import_papers` ADD COLUMN `outlineSummary` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `outlineNotice` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `referenceNotice` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `suggestedRefPage` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `extraQuestionPagesCsv` TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_23_24 = object : Migration(23, 24) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `ai_import_papers` ADD COLUMN `readEngineLabel` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `ai_import_papers` ADD COLUMN `secondsPerPage` REAL DEFAULT NULL")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `ocrTag` TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_24_25 = object : Migration(24, 25) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `ai_import_jobs` ADD COLUMN `promptRequestsJson` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `requestText` TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_25_26 = object : Migration(25, 26) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `ai_import_jobs` ADD COLUMN `fullPaperFolderId` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `ai_import_jobs` ADD COLUMN `savedFullPapersCount` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `ai_import_jobs` ADD COLUMN `skippedFullPapersCount` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `ai_import_papers` ADD COLUMN `saveAsFullPaper` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `ai_import_papers` ADD COLUMN `saveFolderId` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `ai_import_papers` ADD COLUMN `customPaperName` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `ai_import_papers` ADD COLUMN `fullPaperSaveStatus` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `ai_import_papers` ADD COLUMN `savedFullPaperId` INTEGER DEFAULT NULL")
            }
        }

        val MIGRATION_26_27 = object : Migration(26, 27) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `topics` ADD COLUMN `lastQuestionId` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `topics` ADD COLUMN `lastOpenedAt` INTEGER DEFAULT NULL")
            }
        }

        val MIGRATION_27_28 = object : Migration(27, 28) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `notes` ADD COLUMN `blocksJson` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_28_29 = object : Migration(28, 29) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `question_completions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `questionId` INTEGER NOT NULL,
                        `completedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`questionId`) REFERENCES `questions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_question_completions_questionId` ON `question_completions` (`questionId`)")
                db.execSQL(
                    """
                    INSERT INTO `question_completions` (`questionId`, `completedAt`)
                    SELECT `id`, (CAST(strftime('%s', 'now') AS INTEGER) * 1000)
                    FROM `questions`
                    WHERE `isDone` = 1
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reference_sheets` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `subjectId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `allTopics` INTEGER NOT NULL,
                        `topicIdsJson` TEXT NOT NULL,
                        `imagePathsJson` TEXT NOT NULL,
                        `lastViewedIndex` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `deletedAt` INTEGER,
                        FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reference_sheets_subjectId` ON `reference_sheets` (`subjectId`)")
            }
        }

        val ALL_MIGRATIONS = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
            MIGRATION_11_12,
            MIGRATION_12_13,
            MIGRATION_13_14,
            MIGRATION_14_15,
            MIGRATION_15_16,
            MIGRATION_16_17,
            MIGRATION_17_18,
            MIGRATION_18_19,
            MIGRATION_19_20,
            MIGRATION_20_21,
            MIGRATION_21_22,
            MIGRATION_22_23,
            MIGRATION_23_24,
            MIGRATION_24_25,
            MIGRATION_25_26,
            MIGRATION_26_27,
            MIGRATION_27_28,
            MIGRATION_28_29
        )

        const val DATABASE_VERSION = 29

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val appContext = context.applicationContext
                DbSafetyManager.backupDatabaseBeforeMigrationIfNeeded(
                    context = appContext,
                    targetVersion = DATABASE_VERSION
                )
                val instance = Room.databaseBuilder(
                    appContext,
                    AppDatabase::class.java,
                    "study_vault.db"
                )
                    .addMigrations(*ALL_MIGRATIONS)
                    .build()
                INSTANCE = instance
                instance
            }
        }

        /**
         * Opens the writable SQLite database so any pending Room migration executes now.
         * If migration fails, keeps the original study_vault.db completely untouched on disk
         * and records the error instead of wiping user data.
         */
        fun verifyMigrationSafe(context: Context): Result<Unit> {
            val appContext = context.applicationContext
            val updatePending = DbSafetyManager.isDatabaseUpdatePending(appContext, DATABASE_VERSION)
            if (updatePending) {
                DbSafetyManager.setDatabaseUpdating(true)
            }
            return try {
                val db = getInstance(appContext)
                db.openHelper.writableDatabase
                DbSafetyManager.clearMigrationError()
                Result.success(Unit)
            } catch (t: Throwable) {
                closeAndResetInstance()
                val detail = t.localizedMessage ?: t.javaClass.simpleName
                DbSafetyManager.recordMigrationError(
                    "Database update failed ($detail). Your existing data file was kept untouched."
                )
                Result.failure(t)
            } finally {
                if (updatePending) {
                    DbSafetyManager.setDatabaseUpdating(false)
                }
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
