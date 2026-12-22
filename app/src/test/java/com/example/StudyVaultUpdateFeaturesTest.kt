package com.example

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.repository.StudyVaultRepository
import com.example.data.util.AppThemeMode
import com.example.data.util.AppearanceSettings
import com.example.data.util.BackupManager
import com.example.data.util.BackupRestoreMode
import com.example.data.util.CrashRecoveryManager
import com.example.data.util.DbSafetyManager
import com.example.data.util.DeviceCapabilityUtils
import com.example.data.util.InsufficientStorageException
import com.example.data.util.PaperDisplayMode
import com.example.data.util.PersistedQuestionTimer
import com.example.data.util.QuestionShareManager
import com.example.data.util.QuestionTimerStatus
import com.example.data.util.StorageManager
import com.example.data.util.TimerSettings
import com.example.timer.ExamTimerNotificationManager
import com.example.timer.TimerAlarmReceiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StudyVaultUpdateFeaturesTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase

    @Before
    fun setup() {
        AppDatabase.closeAndResetInstance()
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
        AppDatabase.closeAndResetInstance()
    }

    @Test
    fun `MIGRATION_10_11 adds isRevisit practisedAt paperYear paperType and preserves rows`(): Unit = runBlocking {
        val dbFile = File(context.cacheDir, "migration_v10_test_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()

        val rawDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `subjects` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `deletedAt` INTEGER, `lastPractisedAt` INTEGER)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `topics` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL DEFAULT 4279203438, `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_topics_subjectId` ON `topics` (`subjectId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `title` TEXT NOT NULL, `body` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, `attachmentsJson` TEXT NOT NULL DEFAULT '[]', `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_notes_subjectId` ON `notes` (`subjectId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `note_folders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_note_folders_subjectId` ON `note_folders` (`subjectId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `note_documents` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `folderId` INTEGER, `displayName` TEXT NOT NULL, `filePath` TEXT NOT NULL, `coverPath` TEXT, `pageCount` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `sha256Hash` TEXT NOT NULL DEFAULT '', `addedAt` INTEGER NOT NULL, `lastOpenedAt` INTEGER NOT NULL DEFAULT 0, `lastPage` INTEGER NOT NULL DEFAULT 0, `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`folderId`) REFERENCES `note_folders`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_note_documents_subjectId` ON `note_documents` (`subjectId`)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_note_documents_folderId` ON `note_documents` (`folderId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `questions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `topicId` INTEGER NOT NULL, `questionImagePath` TEXT, `answerImagePath` TEXT, `isFavourite` INTEGER NOT NULL, `label` TEXT, `subjectId` INTEGER NOT NULL DEFAULT 0, `marks` INTEGER, `timeTakenSeconds` INTEGER, `lastAttemptAt` INTEGER, `questionHash` TEXT, `deletedAt` INTEGER, FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_questions_topicId` ON `questions` (`topicId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `question_attempts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `questionId` INTEGER NOT NULL, `timeTakenSeconds` INTEGER NOT NULL, `targetSeconds` INTEGER, `marks` INTEGER, `completedAt` INTEGER NOT NULL, FOREIGN KEY(`questionId`) REFERENCES `questions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_question_attempts_questionId` ON `question_attempts` (`questionId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `quiz_results` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `score` INTEGER NOT NULL, `total` INTEGER NOT NULL, `takenAt` INTEGER NOT NULL, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_quiz_results_subjectId` ON `quiz_results` (`subjectId`)")

        rawDb.execSQL("INSERT INTO subjects (id, name, color, createdAt) VALUES (1, 'Mathematics', 4279203438, 100)")
        rawDb.execSQL("INSERT INTO topics (id, subjectId, name, color) VALUES (10, 1, 'Algebra', 4279203438)")
        rawDb.execSQL("INSERT INTO questions (id, topicId, questionImagePath, answerImagePath, isFavourite, label, subjectId, marks) VALUES (81, 10, '/q.webp', '/a.webp', 1, 'Q3', 1, 25)")
        rawDb.version = 10
        rawDb.close()

        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val q = migratedDb.questionDao().getQuestionByIdSync(81L)!!
            assertEquals("Q3", q.label)
            assertEquals(25, q.marks)
            assertEquals(true, q.isFavourite)
            assertEquals(false, q.isRevisit)
            assertNull(q.practisedAt)
            assertNull(q.paperYear)
            assertNull(q.paperType)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun `revisit flag is separate from favourite and reveal marks question practised and updates topic stats`(): Unit = runBlocking {
        val repo = StudyVaultRepository(database)
        val sId = repo.insertSubject("Physics", 0xFF2563EB)
        val tId = repo.insertTopic(sId, "Waves")
        val q1 = repo.insertQuestion(
            topicId = tId,
            questionImagePath = null,
            answerImagePath = null,
            label = "Q1",
            isFavourite = false,
            marks = 12,
            paperYear = 2024,
            paperType = "1",
            subjectId = sId
        )
        val q2 = repo.insertQuestion(
            topicId = tId,
            questionImagePath = null,
            answerImagePath = null,
            label = "Q2",
            isFavourite = true,
            marks = 18,
            paperYear = 2023,
            paperType = "Other",
            subjectId = sId
        )

        // Toggle Revisit without changing Favourite
        repo.setQuestionRevisit(q1, true)
        val q1Entity = database.questionDao().getQuestionByIdSync(q1)!!
        val q2Entity = database.questionDao().getQuestionByIdSync(q2)!!
        assertTrue(q1Entity.isRevisit)
        assertEquals(false, q1Entity.isFavourite)
        assertEquals(false, q2Entity.isRevisit)
        assertEquals(true, q2Entity.isFavourite)

        // Check Year/Paper tag formatting & details update
        assertEquals("2024 - P1", q1Entity.formattedPaperTag())
        assertEquals("2023 - Other", q2Entity.formattedPaperTag())
        assertEquals("2022", QuestionEntity.formatPaperTag(2022, null))
        assertEquals("P2", QuestionEntity.formatPaperTag(null, "2"))

        repo.updateQuestionDetails(q1, "Q1 Revised", 15, 2025, "2")
        val updatedQ1 = database.questionDao().getQuestionByIdSync(q1)!!
        assertEquals("Q1 Revised", updatedQ1.label)
        assertEquals(15, updatedQ1.marks)
        assertEquals("2025 - P2", updatedQ1.formattedPaperTag())

        // Initial topic practice stats: 0 of 2 practised
        val statsBefore = repo.getTopicPracticeStatsForSubject(sId).first()[tId]!!
        assertEquals(2, statsBefore.totalCount)
        assertEquals(0, statsBefore.practisedCount)

        // Bundle A Test 1: Viewing an answer/memo does NOT change practisedAt or subject.lastPractisedAt
        // (markQuestionAnswerRevealed is removed; reading question/subject keeps practisedAt null)
        val q1Before = database.questionDao().getQuestionByIdSync(q1)!!
        val subjBefore = database.subjectDao().getSubjectByIdSync(sId)!!
        assertNull(q1Before.practisedAt)
        assertNull(subjBefore.lastPractisedAt)
        assertEquals(false, q1Before.isDone)

        // Bundle A Test 2: Ticking Done sets isDone, practisedAt, and subject.lastPractisedAt
        repo.setQuestionDone(q1, true)
        val afterDone = database.questionDao().getQuestionByIdSync(q1)!!
        assertEquals(true, afterDone.isDone)
        assertNotNull(afterDone.practisedAt)
        val firstPractisedAt = afterDone.practisedAt!!
        val subjAfter = database.subjectDao().getSubjectByIdSync(sId)!!
        assertNotNull(subjAfter.lastPractisedAt)

        // Recording an attempt on q2 also marks practisedAt and updates subject.lastPractisedAt
        repo.recordQuestionAttempt(q2, timeTakenSeconds = 90, targetSeconds = 120, marks = 18)
        val q2AfterAttempt = database.questionDao().getQuestionByIdSync(q2)!!
        assertNotNull(q2AfterAttempt.practisedAt)
        assertTrue(database.subjectDao().getSubjectByIdSync(sId)!!.lastPractisedAt!! >= firstPractisedAt)

        val statsAfterAttemptOnly = repo.getTopicPracticeStatsForSubject(sId).first()[tId]!!
        assertEquals(2, statsAfterAttemptOnly.totalCount)
        assertEquals(1, statsAfterAttemptOnly.practisedCount)

        // Marking q2 Done counts toward topic "x of N practised"
        repo.markQuestionDoneManually(q2)
        val statsAfter = repo.getTopicPracticeStatsForSubject(sId).first()[tId]!!
        assertEquals(2, statsAfter.totalCount)
        assertEquals(2, statsAfter.practisedCount)
    }

    @Test
    fun `bundle A tests 1 to 5 - done migration from prefs, practice tracking, and backup restore compatibility`(): Unit = runBlocking(Dispatchers.IO) {
        val db = AppDatabase.getInstance(context)
        db.clearAllTables()
        val vaultDir = StorageManager.getVaultDir(context).apply { listFiles()?.forEach { it.delete() } }
        val repo = StudyVaultRepository(db)

        // Reset migration prefs state
        context.getSharedPreferences("studyvault_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        val legacyPrefs = context.getSharedPreferences("studyvault_practice_done_prefs", Context.MODE_PRIVATE)
        legacyPrefs.edit().clear().commit()

        val sId = repo.insertSubject("Maths", 0xFF0F766E)
        val tId = repo.insertTopic(sId, "Calculus")
        val q1 = repo.insertQuestion(tId, null, null, "Q1", subjectId = sId)
        val q2 = repo.insertQuestion(tId, null, null, "Q2", subjectId = sId)
        val folderId = repo.ensureDefaultPaperFolderForSubject(sId)
        val pId = db.paperDao().insertPaper(
            com.example.data.local.entity.PaperEntity(
                subjectId = sId,
                folderId = folderId,
                name = "Nov 2024 P1",
                paperPdfPath = "/tmp/p1.pdf",
                pageCount = 12,
                paperSizeBytes = 1024L
            )
        )

        // Seed legacy SharedPreferences done ticks for q1 only -> Bundle A Test 3
        legacyPrefs.edit().putStringSet("done_question_ids", setOf(q1.toString())).commit()
        repo.migrateLegacyDonePrefsIfNeeded(context)
        assertEquals(true, db.questionDao().getQuestionByIdSync(q1)!!.isDone)
        assertEquals(false, db.questionDao().getQuestionByIdSync(q2)!!.isDone)

        // Subsequent launch does NOT re-read prefs even if prefs is mutated
        legacyPrefs.edit().putStringSet("done_question_ids", setOf(q2.toString())).commit()
        repo.migrateLegacyDonePrefsIfNeeded(context)
        assertEquals(false, db.questionDao().getQuestionByIdSync(q2)!!.isDone)

        // Bundle A Test 1 & 2 (paper attempt): updating lastPage (viewing paper/memo) creates no attempt;
        // saving attempt does.
        repo.updatePaperLastPage(pId, 4)
        assertNull(db.paperDao().getPaperByIdSync(pId)!!.lastAttemptAt)
        repo.recordPaperAttempt(pId, 300)
        assertNotNull(db.paperDao().getPaperByIdSync(pId)!!.lastAttemptAt)
        assertEquals(300, db.paperDao().getPaperByIdSync(pId)!!.lastTimeTakenSeconds)

        // Bundle A Test 4: Export backup and test both REPLACE and ADD_TO_EXISTING preserve isDone
        val backupZip = File(context.cacheDir, "bundle_a_backup_${System.nanoTime()}.zip")
        val expRes = BackupManager.exportBackup(context, Uri.fromFile(backupZip))
        assertTrue(expRes.isSuccess)

        // REPLACE restore
        db.clearAllTables()
        val replaceRes1 = BackupManager.importBackup(context, Uri.fromFile(backupZip), BackupRestoreMode.REPLACE, createSafetyCopy = false)
        assertTrue("REPLACE restore failed: ${replaceRes1.exceptionOrNull()?.stackTraceToString()}", replaceRes1.isSuccess)
        val dbAfterReplace = AppDatabase.getInstance(context)
        val restoredReplaceQs = dbAfterReplace.questionDao().getQuestionsForTopic(tId).first()
        assertEquals(true, restoredReplaceQs.first { it.label == "Q1" }.isDone)
        assertEquals(false, restoredReplaceQs.first { it.label == "Q2" }.isDone)

        // ADD_TO_EXISTING restore into DB containing another subject
        dbAfterReplace.clearAllTables()
        val repoAfterReplace = StudyVaultRepository(dbAfterReplace)
        val sOther = repoAfterReplace.insertSubject("Biology", 0xFF2563EB)
        val tOther = repoAfterReplace.insertTopic(sOther, "Genetics")
        repoAfterReplace.insertQuestion(tOther, null, null, "Bio Q1", subjectId = sOther)
        val mergeRes1 = BackupManager.importBackup(context, Uri.fromFile(backupZip), BackupRestoreMode.ADD_TO_EXISTING, createSafetyCopy = false)
        assertTrue("ADD_TO_EXISTING restore failed: ${mergeRes1.exceptionOrNull()?.stackTraceToString()}", mergeRes1.isSuccess)
        val addedMathsSubj = dbAfterReplace.subjectDao().getAllSubjectsSync().first { it.name == "Maths" }
        val addedMathsQs = dbAfterReplace.questionDao().getQuestionsForSubject(addedMathsSubj.id).first()
        assertEquals(true, addedMathsQs.first { it.label == "Q1" }.isDone)
        assertEquals(false, addedMathsQs.first { it.label == "Q2" }.isDone)

        // Bundle A Test 5: Older backup (v10 DB without isDone column) restores cleanly via both REPLACE and ADD_TO_EXISTING with isDone=false
        val legacyJsonZip = File(context.cacheDir, "bundle_a_legacy_${System.nanoTime()}.zip")
        val legacySqlFile = File(context.cacheDir, "legacy_v10_${System.nanoTime()}.db")
        SQLiteDatabase.openOrCreateDatabase(legacySqlFile, null).use { raw ->
            raw.execSQL("CREATE TABLE IF NOT EXISTS `subjects` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `deletedAt` INTEGER, `lastPractisedAt` INTEGER)")
            raw.execSQL("CREATE TABLE IF NOT EXISTS `topics` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL DEFAULT 4279203438, `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_topics_subjectId` ON `topics` (`subjectId`)")
            raw.execSQL("CREATE TABLE IF NOT EXISTS `notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `title` TEXT NOT NULL, `body` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, `attachmentsJson` TEXT NOT NULL DEFAULT '[]', `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_notes_subjectId` ON `notes` (`subjectId`)")
            raw.execSQL("CREATE TABLE IF NOT EXISTS `note_folders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_note_folders_subjectId` ON `note_folders` (`subjectId`)")
            raw.execSQL("CREATE TABLE IF NOT EXISTS `note_documents` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `folderId` INTEGER, `displayName` TEXT NOT NULL, `filePath` TEXT NOT NULL, `coverPath` TEXT, `pageCount` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `sha256Hash` TEXT NOT NULL DEFAULT '', `addedAt` INTEGER NOT NULL, `lastOpenedAt` INTEGER NOT NULL DEFAULT 0, `lastPage` INTEGER NOT NULL DEFAULT 0, `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`folderId`) REFERENCES `note_folders`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_note_documents_subjectId` ON `note_documents` (`subjectId`)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_note_documents_folderId` ON `note_documents` (`folderId`)")
            raw.execSQL("CREATE TABLE IF NOT EXISTS `questions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `topicId` INTEGER NOT NULL, `questionImagePath` TEXT, `answerImagePath` TEXT, `isFavourite` INTEGER NOT NULL, `label` TEXT, `subjectId` INTEGER NOT NULL DEFAULT 0, `marks` INTEGER, `timeTakenSeconds` INTEGER, `lastAttemptAt` INTEGER, `questionHash` TEXT, `deletedAt` INTEGER, FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_questions_topicId` ON `questions` (`topicId`)")
            raw.execSQL("CREATE TABLE IF NOT EXISTS `question_attempts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `questionId` INTEGER NOT NULL, `timeTakenSeconds` INTEGER NOT NULL, `targetSeconds` INTEGER, `marks` INTEGER, `completedAt` INTEGER NOT NULL, FOREIGN KEY(`questionId`) REFERENCES `questions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_question_attempts_questionId` ON `question_attempts` (`questionId`)")
            raw.execSQL("CREATE TABLE IF NOT EXISTS `quiz_results` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `score` INTEGER NOT NULL, `total` INTEGER NOT NULL, `takenAt` INTEGER NOT NULL, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_quiz_results_subjectId` ON `quiz_results` (`subjectId`)")
            raw.execSQL("INSERT INTO subjects (id, name, color, createdAt) VALUES (1, 'History', 4279203438, 100)")
            raw.execSQL("INSERT INTO topics (id, subjectId, name, color) VALUES (1, 1, 'Essays', 4279203438)")
            raw.execSQL("INSERT INTO questions (id, topicId, questionImagePath, answerImagePath, isFavourite, label, subjectId) VALUES (1, 1, NULL, NULL, 0, 'Old Q1', 1)")
            raw.version = 10
        }
        ZipOutputStream(FileOutputStream(legacyJsonZip)).use { zout ->
            zout.putNextEntry(ZipEntry("backup_manifest.json"))
            zout.write("""{"formatVersion":2,"dbVersion":10,"appVersionCode":1,"createdAt":1700000000000}""".toByteArray(Charsets.UTF_8))
            zout.closeEntry()
            zout.putNextEntry(ZipEntry("database/study_vault.db"))
            legacySqlFile.inputStream().use { it.copyTo(zout) }
            zout.closeEntry()
        }
        val legacyAddRes = BackupManager.importBackup(context, Uri.fromFile(legacyJsonZip), BackupRestoreMode.ADD_TO_EXISTING, createSafetyCopy = false)
        assertTrue("Legacy ADD_TO_EXISTING restore failed: ${legacyAddRes.exceptionOrNull()?.stackTraceToString()}", legacyAddRes.isSuccess)
        val mergedHistorySubj = dbAfterReplace.subjectDao().getAllSubjectsSync().first { it.name == "History" }
        val mergedOldQ = dbAfterReplace.questionDao().getQuestionsForSubject(mergedHistorySubj.id).first().single()
        assertEquals("Old Q1", mergedOldQ.label)
        assertEquals(false, mergedOldQ.isDone)

        val legacyRes = BackupManager.importBackup(context, Uri.fromFile(legacyJsonZip), BackupRestoreMode.REPLACE, createSafetyCopy = false)
        assertTrue("Legacy REPLACE restore failed: ${legacyRes.exceptionOrNull()?.stackTraceToString()}", legacyRes.isSuccess)
        val dbAfterLegacy = AppDatabase.getInstance(context)
        val legacyRestored = dbAfterLegacy.questionDao().getAllQuestionsSync()
        assertEquals(1, legacyRestored.size)
        assertEquals("Old Q1", legacyRestored.single().label)
        assertEquals(false, legacyRestored.single().isDone)

        backupZip.delete()
        legacyJsonZip.delete()
        legacySqlFile.delete()
    }

    @Test
    fun `StorageManager checkFreeSpace 2x rule message and deletePartialFiles cleans only new files`() {
        val checkShort = StorageManager.checkFreeSpace(
            context = context,
            estimatedBytes = 40L * 1024L * 1024L,
            multiplier = 2L,
            availableBytesOverride = 30L * 1024L * 1024L
        )
        assertEquals(false, checkShort.hasEnoughSpace)
        assertEquals(80L * 1024L * 1024L, checkShort.neededBytes)
        assertEquals("Not enough space: need about 80 MB, 30 MB free", checkShort.buildMessage())

        val checkOk = StorageManager.checkFreeSpace(
            context = context,
            estimatedBytes = 40L * 1024L * 1024L,
            multiplier = 2L,
            availableBytesOverride = 80L * 1024L * 1024L
        )
        assertEquals(true, checkOk.hasEnoughSpace)

        val existingFile = File(context.filesDir, "existing_keep_${System.nanoTime()}.webp").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val partialNewFile = File(context.filesDir, "partial_new_${System.nanoTime()}.webp").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        StorageManager.deletePartialFiles(listOf(partialNewFile.absolutePath))

        assertTrue(existingFile.exists())
        assertEquals(false, partialNewFile.exists())
        existingFile.delete()
    }

    @Test
    fun `BackupManager inspectBackupArchive summarizes counts and rejects newer db version without modifying live db`(): Unit = runBlocking(Dispatchers.IO) {
        val db = AppDatabase.getInstance(context)
        db.clearAllTables()
        val vaultDir = StorageManager.getVaultDir(context).apply { listFiles()?.forEach { it.delete() } }
        val qImg = File(vaultDir, "bak_q_${System.nanoTime()}.webp").apply { writeBytes(ByteArray(1024) { 7 }) }

        val repo = StudyVaultRepository(db)
        val sId = repo.insertSubject("Chemistry", 0xFF0F766E)
        val tId = repo.insertTopic(sId, "Acids")
        repo.insertQuestion(
            topicId = tId,
            questionImagePath = qImg.absolutePath,
            answerImagePath = null,
            label = "Q4",
            marks = 14,
            paperYear = 2024,
            paperType = "1",
            subjectId = sId
        )
        repo.insertNote(sId, "Formulas", "pH = -log[H+]")

        val backupZip = File(context.cacheDir, "inspect_valid_${System.nanoTime()}.zip")
        assertTrue(BackupManager.exportBackup(context, Uri.fromFile(backupZip)).isSuccess)

        val info = BackupManager.inspectBackupArchive(context, Uri.fromFile(backupZip)).getOrThrow()
        assertEquals(1, info.subjectCount)
        assertEquals(1, info.topicCount)
        assertEquals(1, info.questionCount)
        assertEquals(1, info.totalNotesAndPdfsCount())
        assertTrue(info.archiveSizeBytes > 0L)
        assertNotNull(info.createdAt)
        assertEquals(AppDatabase.DATABASE_VERSION, info.dbVersion)

        // Rewrite manifest with future dbVersion -> inspect & import must fail cleanly without altering live DB
        val futureZip = File(context.cacheDir, "future_ver_${System.nanoTime()}.zip")
        ZipInputStream(backupZip.inputStream()).use { zin ->
            ZipOutputStream(FileOutputStream(futureZip)).use { zout ->
                var entry = zin.nextEntry
                while (entry != null) {
                    val outEntry = ZipEntry(entry.name)
                    zout.putNextEntry(outEntry)
                    if (entry.name == "backup_manifest.json") {
                        val rewritten = """{"formatVersion":2,"dbVersion":999,"appVersionCode":1,"createdAt":1700000000000}"""
                        zout.write(rewritten.toByteArray(Charsets.UTF_8))
                    } else {
                        zin.copyTo(zout)
                    }
                    zout.closeEntry()
                    zin.closeEntry()
                    entry = zin.nextEntry
                }
            }
        }

        val futureInspect = BackupManager.inspectBackupArchive(context, Uri.fromFile(futureZip))
        assertTrue(futureInspect.isFailure)
        val futureImport = BackupManager.importBackup(context, Uri.fromFile(futureZip), BackupRestoreMode.REPLACE)
        assertTrue(futureImport.isFailure)
        assertEquals("Chemistry", db.subjectDao().getAllSubjectsSync().single().name)

        backupZip.delete()
        futureZip.delete()
        qImg.delete()
    }

    @Test
    fun `BackupManager ADD_TO_EXISTING merges subjects collision-safely and REPLACE creates safety backup`(): Unit = runBlocking(Dispatchers.IO) {
        val safetyDir = DbSafetyManager.getSafetyDir(context)
        safetyDir.listFiles { f -> f.name.startsWith("before_restore_") }?.forEach { it.delete() }

        val db = AppDatabase.getInstance(context)
        db.clearAllTables()
        val vaultDir = StorageManager.getVaultDir(context).apply { listFiles()?.forEach { it.delete() } }

        val imgA = File(vaultDir, "shared_name.webp").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val repo = StudyVaultRepository(db)
        val sA = repo.insertSubject("Biology", 0xFF0F766E)
        val tA = repo.insertTopic(sA, "Cells")
        repo.insertQuestion(
            topicId = tA,
            questionImagePath = imgA.absolutePath,
            answerImagePath = null,
            label = "Q1 Cells",
            marks = 10,
            paperYear = 2023,
            paperType = "2",
            subjectId = sA
        )

        val backupZipA = File(context.cacheDir, "merge_source_${System.nanoTime()}.zip")
        assertTrue(BackupManager.exportBackup(context, Uri.fromFile(backupZipA)).isSuccess)

        // Replace live DB with different subject & a same-named image file having different bytes
        db.clearAllTables()
        imgA.writeBytes(byteArrayOf(9, 8, 7, 6))
        val sB = repo.insertSubject("History", 0xFF7C3AED)
        val tB = repo.insertTopic(sB, "Modern")
        repo.insertQuestion(tB, imgA.absolutePath, null, "Q1 History", subjectId = sB)

        val mergeRes = BackupManager.importBackup(
            context = context,
            sourceUri = Uri.fromFile(backupZipA),
            mode = BackupRestoreMode.ADD_TO_EXISTING
        )
        assertTrue(mergeRes.isSuccess)

        val mergedSubjects = db.subjectDao().getAllSubjectsSync()
        assertEquals(2, mergedSubjects.size)
        assertEquals(setOf("Biology", "History"), mergedSubjects.map { it.name }.toSet())

        val bioQ = db.questionDao().getQuestionsForSubject(
            mergedSubjects.first { it.name == "Biology" }.id
        ).first().single()
        assertEquals(2023, bioQ.paperYear)
        assertEquals("2", bioQ.paperType)
        assertNotEquals(imgA.absolutePath, bioQ.questionImagePath)
        assertTrue(File(bioQ.questionImagePath!!).exists())
        // Existing image bytes untouched
        assertTrue(imgA.readBytes().contentEquals(byteArrayOf(9, 8, 7, 6)))

        // Now test REPLACE creates a safety zip snapshot
        val replaceRes = BackupManager.importBackup(
            context = context,
            sourceUri = Uri.fromFile(backupZipA),
            mode = BackupRestoreMode.REPLACE,
            createSafetyCopy = true
        )
        assertTrue(replaceRes.isSuccess)
        val safetyZips = safetyDir.listFiles { f -> f.name.startsWith("before_restore_") && f.name.endsWith(".zip") }
        assertTrue(!safetyZips.isNullOrEmpty())

        val replacedDb = AppDatabase.getInstance(context)
        assertEquals(listOf("Biology"), replacedDb.subjectDao().getAllSubjectsSync().map { it.name })

        backupZipA.delete()
        vaultDir.listFiles()?.forEach { it.delete() }
        safetyZips?.forEach { it.delete() }
    }

    @Test
    fun `Timer alarm receiver transitions running timer to FINISHED and intent targets exact question`() {
        TimerSettings.clearPersistedTimer(context)

        assertEquals(false, TimerSettings.hasRequestedNotificationPermission(context))
        TimerSettings.setNotificationPermissionRequested(context, true)
        assertEquals(true, TimerSettings.hasRequestedNotificationPermission(context))

        val now = System.currentTimeMillis()
        TimerSettings.savePersistedTimer(
            context,
            PersistedQuestionTimer(
                questionId = 77L,
                marks = 10,
                totalDurationMs = 720_000L,
                endEpochMs = now,
                status = QuestionTimerStatus.RUNNING
            )
        )

        val alarmIntent = Intent(context, TimerAlarmReceiver::class.java).apply {
            putExtra(ExamTimerNotificationManager.EXTRA_QUESTION_ID, 77L)
            putExtra(ExamTimerNotificationManager.EXTRA_QUESTION_LABEL, "Q7 Integration")
        }
        TimerAlarmReceiver().onReceive(context, alarmIntent)

        val updated = TimerSettings.getPersistedTimer(context)
        assertEquals(QuestionTimerStatus.FINISHED, updated.status)
        assertEquals(0L, updated.pausedRemainingMs)
        assertEquals(true, updated.completionAlerted)

        val openIntent = ExamTimerNotificationManager.buildOpenQuestionIntent(context, 77L)
        assertEquals(77L, openIntent.getLongExtra(ExamTimerNotificationManager.EXTRA_OPEN_QUESTION_ID, -1L))

        TimerSettings.clearPersistedTimer(context)
    }

    @Test
    fun `MIGRATION_11_12 adds sortOrder and isArchived and initializes sortOrder from id while preserving rows`(): Unit = runBlocking {
        val dbFile = File(context.cacheDir, "migration_v11_test_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()

        val rawDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `subjects` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `deletedAt` INTEGER, `lastPractisedAt` INTEGER)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `topics` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL DEFAULT 4279203438, `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_topics_subjectId` ON `topics` (`subjectId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `title` TEXT NOT NULL, `body` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, `attachmentsJson` TEXT NOT NULL DEFAULT '[]', `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_notes_subjectId` ON `notes` (`subjectId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `note_folders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_note_folders_subjectId` ON `note_folders` (`subjectId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `note_documents` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `folderId` INTEGER, `displayName` TEXT NOT NULL, `filePath` TEXT NOT NULL, `coverPath` TEXT, `pageCount` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `sha256Hash` TEXT NOT NULL DEFAULT '', `addedAt` INTEGER NOT NULL, `lastOpenedAt` INTEGER NOT NULL DEFAULT 0, `lastPage` INTEGER NOT NULL DEFAULT 0, `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`folderId`) REFERENCES `note_folders`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_note_documents_subjectId` ON `note_documents` (`subjectId`)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_note_documents_folderId` ON `note_documents` (`folderId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `questions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `topicId` INTEGER NOT NULL, `questionImagePath` TEXT, `answerImagePath` TEXT, `isFavourite` INTEGER NOT NULL, `label` TEXT, `subjectId` INTEGER NOT NULL DEFAULT 0, `marks` INTEGER, `timeTakenSeconds` INTEGER, `lastAttemptAt` INTEGER, `questionHash` TEXT, `deletedAt` INTEGER, `isRevisit` INTEGER NOT NULL DEFAULT 0, `practisedAt` INTEGER, `paperYear` INTEGER, `paperType` TEXT, FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_questions_topicId` ON `questions` (`topicId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `question_attempts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `questionId` INTEGER NOT NULL, `timeTakenSeconds` INTEGER NOT NULL, `targetSeconds` INTEGER, `marks` INTEGER, `completedAt` INTEGER NOT NULL, FOREIGN KEY(`questionId`) REFERENCES `questions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_question_attempts_questionId` ON `question_attempts` (`questionId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `quiz_results` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `score` INTEGER NOT NULL, `total` INTEGER NOT NULL, `takenAt` INTEGER NOT NULL, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_quiz_results_subjectId` ON `quiz_results` (`subjectId`)")

        rawDb.execSQL("INSERT INTO subjects (id, name, color, createdAt) VALUES (3, 'Accounting', 4279203438, 100)")
        rawDb.execSQL("INSERT INTO topics (id, subjectId, name, color) VALUES (15, 3, 'Ratios', 4279203438)")
        rawDb.version = 11
        rawDb.close()

        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val s = migratedDb.subjectDao().getSubjectByIdSync(3L)!!
            assertEquals("Accounting", s.name)
            assertEquals(3, s.sortOrder)
            assertEquals(false, s.isArchived)

            val t = migratedDb.topicDao().getTopicByIdSync(15L)!!
            assertEquals("Ratios", t.name)
            assertEquals(15, t.sortOrder)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun `reorderSubjects reorderTopics and archiveSubject unarchiveSubject persist properly`(): Unit = runBlocking {
        val repo = StudyVaultRepository(database)
        val s1 = repo.insertSubject("Math", 0xFF0F766E)
        val s2 = repo.insertSubject("Physics", 0xFF2563EB)
        val s3 = repo.insertSubject("Biology", 0xFF059669)

        // Drag reorder: put s3 first, s1 second, s2 last
        repo.reorderSubjects(listOf(s3, s1, s2))
        val homeOrder = repo.allSubjects.first().map { it.id }
        assertEquals(listOf(s3, s1, s2), homeOrder)

        // Archive s1 -> disappears from home list, appears in archived list, no data lost
        repo.setSubjectArchived(s1, true)
        assertEquals(listOf(s3, s2), repo.allSubjects.first().map { it.id })
        assertEquals(listOf(s1), repo.archivedSubjects.first().map { it.id })
        assertEquals(1, repo.archivedSubjectCount.first())

        // Unarchive restores it to home
        repo.setSubjectArchived(s1, false)
        assertEquals(listOf(s3, s1, s2), repo.allSubjects.first().map { it.id })
        assertEquals(0, repo.archivedSubjectCount.first())

        // Drag reorder topics
        val t1 = repo.insertTopic(s1, "Calculus")
        val t2 = repo.insertTopic(s1, "Vectors")
        repo.reorderTopics(listOf(t2, t1))
        assertEquals(listOf(t2, t1), repo.getTopicsForSubject(s1).first().map { it.id })
    }

    @Test
    fun `multi-select bulk operations move favourite revisit and soft-delete without deleting files`(): Unit = runBlocking {
        val repo = StudyVaultRepository(database)
        val vaultDir = StorageManager.getVaultDir(context)
        val imgFile = File(vaultDir, "bulk_q_${System.nanoTime()}.webp").apply { writeBytes(byteArrayOf(5, 6, 7)) }

        val sId = repo.insertSubject("History", 0xFF7C3AED)
        val t1 = repo.insertTopic(sId, "Europe")
        val t2 = repo.insertTopic(sId, "Asia")

        val q1 = repo.insertQuestion(t1, imgFile.absolutePath, null, "Q1", isFavourite = false, subjectId = sId)
        val q2 = repo.insertQuestion(t1, null, null, "Q2", isFavourite = false, subjectId = sId)

        repo.setQuestionsFavourite(listOf(q1, q2), true)
        repo.setQuestionsRevisit(listOf(q1, q2), true)
        repo.moveQuestionsToTopic(listOf(q1, q2), t2)

        val moved = repo.getQuestionsForTopic(t2).first()
        assertEquals(2, moved.size)
        assertTrue(moved.all { it.isFavourite && it.isRevisit && it.topicId == t2 })

        repo.deleteQuestionsByIds(listOf(q1, q2))
        assertEquals(0, repo.getQuestionsForTopic(t2).first().size)
        assertTrue(imgFile.exists())
        val trashedQ1 = database.questionDao().getQuestionByIdIncludingTrashSync(q1)!!
        assertNotNull(trashedQ1.deletedAt)

        imgFile.delete()
    }

    @Test
    fun `QuestionShareManager shares original images without recompression and builds PDF intents cleanly`() {
        // Clear AndroidX FileProvider static path-strategy cache across Robolectric tests
        runCatching {
            val cacheField = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache")
            cacheField.isAccessible = true
            (cacheField.get(null) as? MutableMap<*, *>)?.clear()
        }

        val vaultDir = StorageManager.getVaultDir(context)
        val qFile = File(vaultDir, "share_q_${System.nanoTime()}.png")
        val aFile = File(vaultDir, "share_a_${System.nanoTime()}.png")

        val bmp = android.graphics.Bitmap.createBitmap(120, 120, android.graphics.Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.WHITE)
        FileOutputStream(qFile).use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        bmp.eraseColor(android.graphics.Color.LTGRAY)
        FileOutputStream(aFile).use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()

        val origQBytes = qFile.readBytes()
        val origABytes = aFile.readBytes()

        val q = QuestionEntity(
            id = 5L,
            topicId = 1L,
            subjectId = 1L,
            questionImagePath = qFile.absolutePath,
            answerImagePath = aFile.absolutePath,
            label = "Q1 Share",
            marks = 8,
            paperYear = 2024,
            paperType = "1"
        )

        // 1. Raw image sharing via FileProvider preserves exact bytes and MIME type
        val qShareIntent = QuestionShareManager.buildRawImageShareIntent(
            context = context,
            imagePath = qFile.absolutePath,
            chooserTitle = "Share Question"
        ).getOrThrow()
        assertEquals(Intent.ACTION_CHOOSER, qShareIntent.action)
        @Suppress("DEPRECATION")
        val innerQSend = qShareIntent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals("image/png", innerQSend.type)
        assertTrue((innerQSend.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        @Suppress("DEPRECATION")
        val qUri = innerQSend.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertTrue(qUri.toString().startsWith("content://${context.packageName}.provider/"))

        val aShareIntent = QuestionShareManager.buildRawImageShareIntent(
            context = context,
            imagePath = aFile.absolutePath,
            chooserTitle = "Share Answer"
        ).getOrThrow()
        @Suppress("DEPRECATION")
        val innerASend = aShareIntent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals("image/png", innerASend.type)
        @Suppress("DEPRECATION")
        val aUri = innerASend.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertTrue(aUri.toString().startsWith("content://${context.packageName}.provider/"))

        // 2. PDF space estimation follows 2x rule
        val spaceCheck = QuestionShareManager.estimatePdfFreeSpace(context, listOf(q))
        assertEquals(spaceCheck.estimatedBytes * 2L, spaceCheck.neededBytes)

        // 3. PDF share intent builder produces application/pdf chooser
        val sharePdfDir = File(context.cacheDir, "shared_pdfs").apply { mkdirs() }
        val dummyPdf = File(sharePdfDir, "sample_share.pdf").apply { writeText("%PDF-1.4\n%%EOF") }
        val pdfShareIntent = QuestionShareManager.buildPdfShareIntent(
            context = context,
            pdfFile = dummyPdf,
            chooserTitle = "Share Q1 PDF"
        ).getOrThrow()
        @Suppress("DEPRECATION")
        val innerPdfSend = pdfShareIntent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals("application/pdf", innerPdfSend.type)
        @Suppress("DEPRECATION")
        val pdfUri = innerPdfSend.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertTrue(pdfUri.toString().startsWith("content://${context.packageName}.provider/"))
        dummyPdf.delete()

        // 4. PDF generation leaves original images untouched (and cleans up temp file if PdfDocument unavailable)
        val pdfResult = QuestionShareManager.generateQuestionsPdf(context, listOf(q), titleHint = "Share_Test")
        if (android.os.Build.FINGERPRINT != "robolectric") {
            assertTrue("Expected PDF generation success, got ${pdfResult.exceptionOrNull()}", pdfResult.isSuccess)
            val pdfFile = pdfResult.getOrThrow()
            assertTrue(pdfFile.exists() && pdfFile.length() > 100L)
            pdfFile.delete()
        } else {
            pdfResult.getOrNull()?.delete()
            // On failure, partial temp files in cache/shared_pdfs must be cleaned up cleanly
            val leftover = sharePdfDir.listFiles { f -> f.name.startsWith("Share_Test_") }
            assertTrue(leftover == null || leftover.isEmpty())
        }

        // Underlying stored images must remain byte-for-byte untouched
        assertTrue(origQBytes.contentEquals(qFile.readBytes()))
        assertTrue(origABytes.contentEquals(aFile.readBytes()))

        qFile.delete()
        aFile.delete()
    }

    @Test
    fun `AppearanceSettings and DeviceCapabilityUtils enforce display-only modes and low-RAM caps`() {
        AppearanceSettings.setAppThemeMode(context, AppThemeMode.DARK)
        AppearanceSettings.setPaperDisplayMode(context, PaperDisplayMode.INVERT)
        assertEquals(AppThemeMode.DARK, AppearanceSettings.getAppThemeMode(context))
        assertEquals(PaperDisplayMode.INVERT, AppearanceSettings.getPaperDisplayMode(context))
        assertNotNull(AppearanceSettings.paperColorFilter(PaperDisplayMode.DIM))
        assertNotNull(AppearanceSettings.paperColorFilter(PaperDisplayMode.INVERT))
        assertNull(AppearanceSettings.paperColorFilter(PaperDisplayMode.NORMAL))

        val lowRamProfile = DeviceCapabilityUtils.computeProfile(isLowRamFlag = true, memoryClassMb = 256)
        assertTrue(lowRamProfile.lowRamMode)
        assertEquals(false, lowRamProfile.enablePreloading)
        assertEquals(1024, lowRamProfile.maxTileDimension)
        assertEquals(6 * 1024 * 1024, lowRamProfile.pdfCacheSizeBytes)

        val lowClassProfile = DeviceCapabilityUtils.computeProfile(isLowRamFlag = false, memoryClassMb = 96)
        assertTrue(lowClassProfile.lowRamMode)
        assertEquals(false, lowClassProfile.enablePreloading)

        val normalProfile = DeviceCapabilityUtils.computeProfile(isLowRamFlag = false, memoryClassMb = 256)
        assertEquals(false, normalProfile.lowRamMode)
        assertTrue(normalProfile.enablePreloading)
    }

    @Test
    fun `CrashRecoveryManager saves crash report builds email draft to support and dismisses cleanly`() {
        CrashRecoveryManager.dismissPendingCrashReport(context)
        assertNull(CrashRecoveryManager.getPendingCrashReport(context))

        CrashRecoveryManager.setCurrentScreenSummary(context, "Viewer: Calculus")
        val fakeException = IllegalStateException("Test unexpected crash")
        val file = CrashRecoveryManager.writeCrashReportSynchronously(
            context = context,
            thread = Thread.currentThread(),
            throwable = fakeException,
            timestampMs = 1700000000000L
        )
        assertTrue(file.exists() && file.length() > 0L)

        val pending = CrashRecoveryManager.getPendingCrashReport(context)!!
        assertEquals("Viewer: Calculus", pending.lastScreenSummary)
        assertTrue(pending.exceptionSummary.contains("IllegalStateException"))

        val emailIntent = CrashRecoveryManager.buildCrashReportEmailIntent(context, pending)
        val recipients = emailIntent.getStringArrayExtra(Intent.EXTRA_EMAIL)
        assertNotNull(recipients)
        assertEquals("spja095@gmail.com", recipients!![0])

        CrashRecoveryManager.dismissPendingCrashReport(context)
        assertNull(CrashRecoveryManager.getPendingCrashReport(context))
    }
}
