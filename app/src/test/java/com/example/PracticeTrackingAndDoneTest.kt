package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.entity.PaperEntity
import com.example.data.local.entity.QuestionEntity
import com.example.data.repository.StudyVaultRepository
import com.example.data.util.BackupManager
import com.example.data.util.BackupRestoreMode
import com.example.ui.screens.PaperViewerScreen
import com.example.ui.screens.QuestionListScreen
import com.example.ui.screens.QuestionViewerScreen
import com.example.ui.theme.StudyVaultTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PracticeTrackingAndDoneTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: AppDatabase

    @Before
    fun setup() {
        AppDatabase.closeAndResetInstance()
        context = ApplicationProvider.getApplicationContext()
        database = AppDatabase.getInstance(context)
        runBlocking(Dispatchers.IO) {
            database.clearAllTables()
        }
        context.getSharedPreferences("studyvault_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("studyvault_practice_done_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun tearDown() {
        runCatching {
            runBlocking(Dispatchers.IO) {
                database.clearAllTables()
            }
        }
        AppDatabase.closeAndResetInstance()
    }

    @Test
    fun `1a viewing answer in QuestionViewerScreen never changes practisedAt or lastPractisedAt`() {
        val repo = StudyVaultRepository(database)
        val (sId, q1Id, q2Id) = runBlocking(Dispatchers.IO) {
            val s = repo.insertSubject("Mathematics", 0xFF0F766E)
            val t = repo.insertTopic(s, "Algebra")
            val q1 = repo.insertQuestion(t, null, null, "Q1 Unpractised", subjectId = s)
            val q2 = repo.insertQuestion(t, null, null, "Q2 Existing", subjectId = s)
            database.questionDao().markQuestionPractisedAt(q2, 1_700_000_000_000L)
            database.subjectDao().updateLastPractisedAt(s, 1_700_000_000_000L)
            Triple(s, q1, q2)
        }
        val questions = runBlocking(Dispatchers.IO) { database.questionDao().getAllQuestionsSync() }

        composeRule.setContent {
            StudyVaultTheme {
                QuestionViewerScreen(
                    title = "Algebra",
                    questions = questions,
                    tappedQuestionId = q1Id,
                    onBack = {},
                    onToggleFavourite = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toggle_answer_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("answer_strand_container").assertExists()

        // Existing values must remain untouched and q1 must remain unpractised
        runBlocking(Dispatchers.IO) {
            val q1After = database.questionDao().getQuestionByIdSync(q1Id)!!
            val q2After = database.questionDao().getQuestionByIdSync(q2Id)!!
            val sAfter = database.subjectDao().getSubjectByIdSync(sId)!!
            assertNull(q1After.practisedAt)
            assertFalse(q1After.isDone)
            assertEquals(1_700_000_000_000L, q2After.practisedAt)
            assertEquals(1_700_000_000_000L, sAfter.lastPractisedAt)
        }
    }

    @Test
    fun `1b expanding answer in QuestionListScreen changes nothing and marking Done sets completion and practisedAt`() {
        val repo = StudyVaultRepository(database)
        val (sId, tId, qId) = runBlocking(Dispatchers.IO) {
            val s = repo.insertSubject("Physics", 0xFF2563EB)
            val t = repo.insertTopic(s, "Mechanics")
            val q = repo.insertQuestion(t, null, null, "Q1 Mechanics", subjectId = s)
            Triple(s, t, q)
        }
        val initialQ = runBlocking(Dispatchers.IO) { database.questionDao().getQuestionByIdSync(qId)!! }
        val summariesState = androidx.compose.runtime.mutableStateOf<Map<Long, com.example.data.repository.QuestionCompletionSummary>>(emptyMap())

        composeRule.setContent {
            StudyVaultTheme {
                QuestionListScreen(
                    topicName = "Mechanics",
                    currentTopicId = tId,
                    allTopics = emptyList(),
                    questions = listOf(initialQ),
                    completionSummaries = summariesState.value,
                    onMarkQuestionDone = { id ->
                        val insertedId = runBlocking(Dispatchers.IO) { repo.markQuestionDoneManually(id) }
                        val all = runBlocking(Dispatchers.IO) { database.questionCompletionDao().getAllCompletionsSync() }
                        summariesState.value = com.example.data.repository.computeQuestionCompletionSummaries(
                            all,
                            com.example.data.util.DoneMarkerDuration.ONE_MONTH
                        )
                        insertedId
                    },
                    onUndoMarkQuestionDone = { id, compId ->
                        runBlocking(Dispatchers.IO) { repo.undoManualDoneCompletion(id, compId) }
                        val all = runBlocking(Dispatchers.IO) { database.questionCompletionDao().getAllCompletionsSync() }
                        summariesState.value = com.example.data.repository.computeQuestionCompletionSummaries(
                            all,
                            com.example.data.util.DoneMarkerDuration.ONE_MONTH
                        )
                    },
                    onBack = {},
                    onQuestionClick = { _, _ -> },
                    onOpenImportEngine = {},
                    onReplaceQuestionCrop = {},
                    onReplaceAnswerCrop = {},
                    onToggleFavourite = {},
                    onUpdateLabel = { _, _ -> },
                    onMoveTopic = { _, _ -> },
                    onDeleteQuestion = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Expanding View Answers changes nothing
        composeRule.onNodeWithTag("view_answers_button_$qId").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("inline_answer_container_$qId").assertExists()

        runBlocking(Dispatchers.IO) {
            val qMid = database.questionDao().getQuestionByIdSync(qId)!!
            val sMid = database.subjectDao().getSubjectByIdSync(sId)!!
            assertNull(qMid.practisedAt)
            assertFalse(qMid.isDone)
            assertEquals(0, database.questionCompletionDao().countCompletionsForQuestionSync(qId))
            assertNull(sMid.lastPractisedAt)
        }

        // Tapping "Mark as done" below the memo sets completion, isDone, practisedAt, and subject.lastPractisedAt
        composeRule.onNodeWithTag("mark_done_button_$qId").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("question_done_badge_$qId").assertExists()

        runBlocking(Dispatchers.IO) {
            val qAfter = database.questionDao().getQuestionByIdSync(qId)!!
            val sAfter = database.subjectDao().getSubjectByIdSync(sId)!!
            assertTrue(qAfter.isDone)
            assertNotNull(qAfter.practisedAt)
            assertNotNull(sAfter.lastPractisedAt)
            val completions = database.questionCompletionDao().getCompletionsForQuestionSync(qId)
            assertEquals(1, completions.size)

            // Undoing removes that completion and clears isDone while preserving existing practisedAt
            val savedPractisedAt = qAfter.practisedAt
            repo.undoManualDoneCompletion(qId, completions.single().id)
            val qUnmarked = database.questionDao().getQuestionByIdSync(qId)!!
            assertFalse(qUnmarked.isDone)
            assertEquals(0, database.questionCompletionDao().countCompletionsForQuestionSync(qId))
            assertEquals(savedPractisedAt, qUnmarked.practisedAt)
        }
    }

    @Test
    fun `1c and 2 PaperViewerScreen opening memo tab records nothing while Save attempt and Mark with memo record attempt`() {
        val repo = StudyVaultRepository(database)
        val paperPdf = File(context.cacheDir, "test_paper_${System.nanoTime()}.pdf").apply { writeText("%PDF-1.4\n%%EOF") }
        val memoPdf = File(context.cacheDir, "test_memo_${System.nanoTime()}.pdf").apply { writeText("%PDF-1.4\n%%EOF") }
        val (sId, paper) = runBlocking(Dispatchers.IO) {
            val s = repo.insertSubject("Chemistry", 0xFF059669)
            val folderId = repo.ensureDefaultPaperFolderForSubject(s)
            val pId = database.paperDao().insertPaper(
                PaperEntity(
                    subjectId = s,
                    folderId = folderId,
                    name = "Nov 2024 P2",
                    paperPdfPath = paperPdf.absolutePath,
                    memoPdfPath = memoPdf.absolutePath,
                    pageCount = 1,
                    memoPageCount = 1,
                    paperSizeBytes = paperPdf.length(),
                    memoSizeBytes = memoPdf.length()
                )
            )
            s to database.paperDao().getPaperByIdSync(pId)!!
        }

        var recordedCalls = 0
        composeRule.setContent {
            StudyVaultTheme {
                PaperViewerScreen(
                    paper = paper,
                    onBack = {},
                    onRecordAttempt = { pId, sec ->
                        recordedCalls++
                        runBlocking(Dispatchers.IO) { repo.recordPaperAttempt(pId, sec) }
                    },
                    onUpdateLastPage = { _, _ -> },
                    onDeletePaper = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Switching to Memo tab via top pill AND bottom View memo button must NOT record an attempt
        composeRule.onNodeWithTag("memo_tab_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("paper_toggle_memo_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("paper_toggle_memo_button").performClick()
        composeRule.waitForIdle()

        assertEquals(0, recordedCalls)
        runBlocking(Dispatchers.IO) {
            assertNull(database.paperDao().getPaperByIdSync(paper.id)!!.lastAttemptAt)
            assertNull(database.subjectDao().getSubjectByIdSync(sId)!!.lastPractisedAt)
        }

        // Open timer panel -> "Done, I finished" -> "Save attempt" records attempt & updates subject.lastPractisedAt
        composeRule.onNodeWithTag("paper_timer_pill").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("paper_done_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("completion_save_attempt_button").performClick()
        composeRule.waitForIdle()

        assertEquals(1, recordedCalls)
        runBlocking(Dispatchers.IO) {
            assertNotNull(database.paperDao().getPaperByIdSync(paper.id)!!.lastAttemptAt)
            assertNotNull(database.subjectDao().getSubjectByIdSync(sId)!!.lastPractisedAt)
        }

        // "Mark with the memo" also records attempt
        composeRule.onNodeWithTag("paper_timer_pill").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("paper_done_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("completion_mark_memo_button").performClick()
        composeRule.waitForIdle()

        assertEquals(2, recordedCalls)

        paperPdf.delete()
        memoPdf.delete()
    }

    @Test
    fun `3 legacy SharedPreferences Done ticks migrate once on launch and stop reading old setting`(): Unit = runBlocking(Dispatchers.IO) {
        val repo = StudyVaultRepository(database)
        val sId = repo.insertSubject("Biology", 0xFF16A34A)
        val tId = repo.insertTopic(sId, "Genetics")
        val q1 = repo.insertQuestion(tId, null, null, "Q1", subjectId = sId)
        val q2 = repo.insertQuestion(tId, null, null, "Q2", subjectId = sId)
        val q3 = repo.insertQuestion(tId, null, null, "Q3", subjectId = sId)

        val legacyPrefs = context.getSharedPreferences("studyvault_practice_done_prefs", Context.MODE_PRIVATE)
        legacyPrefs.edit().putStringSet("done_question_ids", setOf(q1.toString(), q3.toString())).commit()

        // First launch copies stored IDs into questions.isDone
        repo.migrateLegacyDonePrefsIfNeeded(context)
        assertTrue(database.questionDao().getQuestionByIdSync(q1)!!.isDone)
        assertFalse(database.questionDao().getQuestionByIdSync(q2)!!.isDone)
        assertTrue(database.questionDao().getQuestionByIdSync(q3)!!.isDone)

        // Subsequent updates/launches ignore the legacy pref even if changed or un-ticked in Room
        repo.setQuestionDone(q1, false)
        legacyPrefs.edit().putStringSet("done_question_ids", setOf(q1.toString(), q2.toString())).commit()
        repo.migrateLegacyDonePrefsIfNeeded(context)
        assertFalse(database.questionDao().getQuestionByIdSync(q1)!!.isDone)
        assertFalse(database.questionDao().getQuestionByIdSync(q2)!!.isDone)
    }

    @Test
    fun `4 backup and restore carry isDone across Replace and Add-to-existing with ID remapping`(): Unit = runBlocking(Dispatchers.IO) {
        val repo = StudyVaultRepository(database)
        val sBackup = repo.insertSubject("Accounting", 0xFF0F766E)
        val tBackup = repo.insertTopic(sBackup, "Ratios")
        val bQ1 = repo.insertQuestion(tBackup, null, null, "Acc Q1", subjectId = sBackup)
        val bQ2 = repo.insertQuestion(tBackup, null, null, "Acc Q2", subjectId = sBackup)
        val bQ3 = repo.insertQuestion(tBackup, null, null, "Acc Q3", subjectId = sBackup)
        repo.setQuestionDone(bQ1, true)
        repo.setQuestionDone(bQ2, false)
        repo.setQuestionDone(bQ3, true)

        val backupZip = File(context.cacheDir, "done_remap_backup_${System.nanoTime()}.zip")
        assertTrue(BackupManager.exportBackup(context, Uri.fromFile(backupZip)).isSuccess)

        // Populate live DB with colliding low IDs (id=1 false, id=2 true, id=3 false)
        AppDatabase.closeAndResetInstance()
        val liveDbFile = context.getDatabasePath("study_vault.db")
        liveDbFile.delete()
        File(liveDbFile.absolutePath + "-wal").delete()
        File(liveDbFile.absolutePath + "-shm").delete()
        database = AppDatabase.getInstance(context)
        val liveRepo = StudyVaultRepository(database)

        val sLive = liveRepo.insertSubject("Live Maths", 0xFF2563EB)
        val tLive = liveRepo.insertTopic(sLive, "Vectors")
        val lQ1 = liveRepo.insertQuestion(tLive, null, null, "Live Q1", subjectId = sLive)
        val lQ2 = liveRepo.insertQuestion(tLive, null, null, "Live Q2", subjectId = sLive)
        val lQ3 = liveRepo.insertQuestion(tLive, null, null, "Live Q3", subjectId = sLive)
        liveRepo.setQuestionDone(lQ2, true)
        assertEquals(bQ1, lQ1) // Verify actual ID collision

        // Add-to-existing remaps IDs and keeps Done on exact right questions
        val addRes = BackupManager.importBackup(
            context,
            Uri.fromFile(backupZip),
            BackupRestoreMode.ADD_TO_EXISTING,
            createSafetyCopy = false
        )
        assertTrue("ADD_TO_EXISTING failed: ${addRes.exceptionOrNull()}", addRes.isSuccess)

        val liveQsAfterAdd = database.questionDao().getQuestionsForSubject(sLive).first()
        assertFalse(liveQsAfterAdd.first { it.label == "Live Q1" }.isDone)
        assertTrue(liveQsAfterAdd.first { it.label == "Live Q2" }.isDone)
        assertFalse(liveQsAfterAdd.first { it.label == "Live Q3" }.isDone)

        val importedSubj = database.subjectDao().getAllSubjectsSync().first { it.name == "Accounting" }
        val importedQs = database.questionDao().getQuestionsForSubject(importedSubj.id).first()
        assertEquals(3, importedQs.size)
        assertNotEquals(lQ1, importedQs.first { it.label == "Acc Q1" }.id)
        assertTrue(importedQs.first { it.label == "Acc Q1" }.isDone)
        assertFalse(importedQs.first { it.label == "Acc Q2" }.isDone)
        assertTrue(importedQs.first { it.label == "Acc Q3" }.isDone)

        // Replace restore also carries isDone cleanly
        val replaceRes = BackupManager.importBackup(
            context,
            Uri.fromFile(backupZip),
            BackupRestoreMode.REPLACE,
            createSafetyCopy = false
        )
        assertTrue("REPLACE failed: ${replaceRes.exceptionOrNull()}", replaceRes.isSuccess)
        database = AppDatabase.getInstance(context)
        val replacedQs = database.questionDao().getAllQuestionsSync()
        assertEquals(3, replacedQs.size)
        assertTrue(replacedQs.first { it.label == "Acc Q1" }.isDone)
        assertFalse(replacedQs.first { it.label == "Acc Q2" }.isDone)
        assertTrue(replacedQs.first { it.label == "Acc Q3" }.isDone)

        backupZip.delete()
    }

    @Test
    fun `5 MIGRATION_22_23 and older backup without isDone restore cleanly with Done off`(): Unit = runBlocking(Dispatchers.IO) {
        val dbFile = File(context.cacheDir, "migration_v22_test_${System.nanoTime()}.db")
        val oldBackupDbFile = File(context.cacheDir, "old_backup_v22_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()
        if (oldBackupDbFile.exists()) oldBackupDbFile.delete()

        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { raw ->
            raw.execSQL("CREATE TABLE IF NOT EXISTS `subjects` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `lastPractisedAt` INTEGER, `deletedAt` INTEGER, `sortOrder` INTEGER NOT NULL DEFAULT 0, `isArchived` INTEGER NOT NULL DEFAULT 0)")
            raw.execSQL("CREATE TABLE IF NOT EXISTS `topics` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL, `deletedAt` INTEGER, `sortOrder` INTEGER NOT NULL DEFAULT 0, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_topics_subjectId` ON `topics` (`subjectId`)")
            raw.execSQL("CREATE TABLE IF NOT EXISTS `notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `title` TEXT NOT NULL, `body` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, `attachmentsJson` TEXT NOT NULL DEFAULT '[]', `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_notes_subjectId` ON `notes` (`subjectId`)")
            raw.execSQL("CREATE TABLE IF NOT EXISTS `note_folders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_note_folders_subjectId` ON `note_folders` (`subjectId`)")
            raw.execSQL("CREATE TABLE IF NOT EXISTS `note_documents` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `folderId` INTEGER, `displayName` TEXT NOT NULL, `filePath` TEXT NOT NULL, `coverPath` TEXT, `pageCount` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `sha256Hash` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, `lastOpenedAt` INTEGER NOT NULL, `lastPage` INTEGER NOT NULL, `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`folderId`) REFERENCES `note_folders`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_note_documents_subjectId` ON `note_documents` (`subjectId`)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_note_documents_folderId` ON `note_documents` (`folderId`)")
            raw.execSQL("CREATE TABLE IF NOT EXISTS `questions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL DEFAULT 0, `topicId` INTEGER NOT NULL, `questionImagePath` TEXT, `answerImagePath` TEXT, `isFavourite` INTEGER NOT NULL, `label` TEXT, `marks` INTEGER, `timeTakenSeconds` INTEGER, `lastAttemptAt` INTEGER, `questionHash` TEXT, `deletedAt` INTEGER, `isRevisit` INTEGER NOT NULL DEFAULT 0, `practisedAt` INTEGER, `paperYear` INTEGER, `paperType` TEXT, `sortIndex` INTEGER NOT NULL DEFAULT 0, `sourceText` TEXT, `answerSourceText` TEXT, `rendererVersion` INTEGER NOT NULL DEFAULT 1, FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_questions_topicId` ON `questions` (`topicId`)")
            raw.execSQL("CREATE TABLE IF NOT EXISTS `question_attempts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `questionId` INTEGER NOT NULL, `timeTakenSeconds` INTEGER NOT NULL, `targetSeconds` INTEGER, `marks` INTEGER, `completedAt` INTEGER NOT NULL, FOREIGN KEY(`questionId`) REFERENCES `questions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_question_attempts_questionId` ON `question_attempts` (`questionId`)")
            raw.execSQL("CREATE TABLE IF NOT EXISTS `quiz_results` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `score` INTEGER NOT NULL, `total` INTEGER NOT NULL, `takenAt` INTEGER NOT NULL, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_quiz_results_subjectId` ON `quiz_results` (`subjectId`)")
            raw.execSQL("CREATE TABLE IF NOT EXISTS `paper_folders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_paper_folders_subjectId` ON `paper_folders` (`subjectId`)")
            raw.execSQL("CREATE TABLE IF NOT EXISTS `papers` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `folderId` INTEGER NOT NULL, `name` TEXT NOT NULL, `paperYear` INTEGER DEFAULT NULL, `paperType` TEXT DEFAULT NULL, `totalMarks` INTEGER NOT NULL, `paperPdfPath` TEXT NOT NULL, `memoPdfPath` TEXT DEFAULT NULL, `coverPath` TEXT DEFAULT NULL, `pageCount` INTEGER NOT NULL, `memoPageCount` INTEGER NOT NULL, `paperSizeBytes` INTEGER NOT NULL, `memoSizeBytes` INTEGER NOT NULL, `sha256Hash` TEXT NOT NULL, `lastTimeTakenSeconds` INTEGER DEFAULT NULL, `lastAttemptAt` INTEGER DEFAULT NULL, `lastPage` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, `deletedAt` INTEGER DEFAULT NULL, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`folderId`) REFERENCES `paper_folders`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_papers_subjectId` ON `papers` (`subjectId`)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_papers_folderId` ON `papers` (`folderId`)")
            raw.execSQL("CREATE TABLE IF NOT EXISTS `ai_import_jobs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `topicId` INTEGER NOT NULL, `promptText` TEXT NOT NULL, `modelId` TEXT NOT NULL, `status` TEXT NOT NULL, `statusMessage` TEXT DEFAULT NULL, `totalPapers` INTEGER NOT NULL, `completedPapers` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `isCancelled` INTEGER NOT NULL, `pauseRequested` INTEGER NOT NULL DEFAULT 0, `pausedUntilEpochMs` INTEGER DEFAULT NULL, `deletedAt` INTEGER DEFAULT NULL, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_import_jobs_subjectId` ON `ai_import_jobs` (`subjectId`)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_import_jobs_topicId` ON `ai_import_jobs` (`topicId`)")
            raw.execSQL("CREATE TABLE IF NOT EXISTS `ai_import_papers` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `jobId` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, `displayName` TEXT NOT NULL, `questionPathsJson` TEXT NOT NULL, `questionIsPdf` INTEGER NOT NULL, `questionPageCount` INTEGER NOT NULL, `memoPathsJson` TEXT DEFAULT NULL, `memoDisplayName` TEXT DEFAULT NULL, `memoIsPdf` INTEGER NOT NULL, `memoPageCount` INTEGER NOT NULL, `status` TEXT NOT NULL, `errorMessage` TEXT DEFAULT NULL, `notes` TEXT DEFAULT NULL, `retryCount` INTEGER NOT NULL, `foundCount` INTEGER NOT NULL DEFAULT 0, FOREIGN KEY(`jobId`) REFERENCES `ai_import_jobs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_import_papers_jobId` ON `ai_import_papers` (`jobId`)")
            raw.execSQL("CREATE TABLE IF NOT EXISTS `ai_import_results` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `jobId` INTEGER NOT NULL, `paperItemId` INTEGER NOT NULL, `subjectId` INTEGER NOT NULL, `topicId` INTEGER NOT NULL, `paperName` TEXT NOT NULL, `questionLabel` TEXT NOT NULL, `topicGuess` TEXT NOT NULL, `qFromPage` INTEGER NOT NULL, `qToPage` INTEGER NOT NULL, `memoFromPage` INTEGER DEFAULT NULL, `memoToPage` INTEGER DEFAULT NULL, `confidence` TEXT NOT NULL, `reason` TEXT NOT NULL, `needsCheck` INTEGER NOT NULL, `checkMessage` TEXT DEFAULT NULL, `status` TEXT NOT NULL, `trimTop` REAL NOT NULL, `trimBottom` REAL NOT NULL, `memoTrimTop` REAL NOT NULL, `memoTrimBottom` REAL NOT NULL, `savedQuestionId` INTEGER DEFAULT NULL, `createdAt` INTEGER NOT NULL, `qStartLine` TEXT NOT NULL DEFAULT '', `qStartYPercent` REAL NOT NULL DEFAULT 0.0, `qNextLine` TEXT DEFAULT NULL, `qEndYPercent` REAL NOT NULL DEFAULT 100.0, `qStartYFraction` REAL NOT NULL DEFAULT 0.0, `qEndYFraction` REAL NOT NULL DEFAULT 1.0, `memoStartLine` TEXT DEFAULT NULL, `memoStartYPercent` REAL DEFAULT NULL, `memoNextLine` TEXT DEFAULT NULL, `memoEndYPercent` REAL DEFAULT NULL, `memoStartYFraction` REAL NOT NULL DEFAULT 0.0, `memoEndYFraction` REAL NOT NULL DEFAULT 1.0, `hasPageError` INTEGER NOT NULL DEFAULT 0, `isCutUncertain` INTEGER NOT NULL DEFAULT 0, `qCutPreviewPath` TEXT DEFAULT NULL, `memoCutPreviewPath` TEXT DEFAULT NULL, `qStartLineId` TEXT DEFAULT NULL, `qNextLineId` TEXT DEFAULT NULL, `memoStartLineId` TEXT DEFAULT NULL, `memoNextLineId` TEXT DEFAULT NULL, `isWholePages` INTEGER NOT NULL DEFAULT 0, `numberingNotice` TEXT DEFAULT NULL, FOREIGN KEY(`jobId`) REFERENCES `ai_import_jobs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`paperItemId`) REFERENCES `ai_import_papers`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_import_results_jobId` ON `ai_import_results` (`jobId`)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_import_results_paperItemId` ON `ai_import_results` (`paperItemId`)")
            raw.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_import_results_subjectId` ON `ai_import_results` (`subjectId`)")
            raw.execSQL("CREATE TABLE IF NOT EXISTS `ai_cached_documents` (`contentHash` TEXT NOT NULL, `isPdf` INTEGER NOT NULL, `pageCount` INTEGER NOT NULL, `usedOcr` INTEGER NOT NULL, `pagesJson` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`contentHash`))")
            raw.execSQL("CREATE TABLE IF NOT EXISTS `ai_cached_gemini_requests` (`paperHash` TEXT NOT NULL, `requestText` TEXT NOT NULL, `labelsJson` TEXT NOT NULL, `notes` TEXT DEFAULT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`paperHash`, `requestText`))")

            raw.execSQL("INSERT INTO subjects (id, name, color, createdAt) VALUES (1, 'Geography', 4279203438, 100)")
            raw.execSQL("INSERT INTO topics (id, subjectId, name, color) VALUES (1, 1, 'Climatology', 4279203438)")
            raw.execSQL("INSERT INTO questions (id, subjectId, topicId, isFavourite, label, practisedAt) VALUES (5, 1, 1, 1, 'Old v22 Q5', 1650000000000)")
            raw.version = 22
        }

        // Snapshot genuine unmigrated v22 DB before opening Room migration on dbFile
        dbFile.copyTo(oldBackupDbFile, overwrite = true)

        // Direct Room migration 22 -> 23 preserves practisedAt and defaults isDone = false
        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val migratedQ = migratedDb.questionDao().getQuestionByIdSync(5L)!!
            assertEquals("Old v22 Q5", migratedQ.label)
            assertEquals(1650000000000L, migratedQ.practisedAt)
            assertFalse(migratedQ.isDone)
        } finally {
            migratedDb.close()
        }

        // Old v22 backup (without isDone column) restores via both ADD_TO_EXISTING and REPLACE with Done off
        val oldBackupZip = File(context.cacheDir, "old_v22_backup_${System.nanoTime()}.zip")
        ZipOutputStream(FileOutputStream(oldBackupZip)).use { zout ->
            zout.putNextEntry(ZipEntry("backup_manifest.json"))
            zout.write("""{"formatVersion":2,"dbVersion":22,"appVersionCode":1,"createdAt":1700000000000}""".toByteArray(Charsets.UTF_8))
            zout.closeEntry()
            zout.putNextEntry(ZipEntry("database/study_vault.db"))
            oldBackupDbFile.inputStream().use { it.copyTo(zout) }
            zout.closeEntry()
        }

        assertTrue(BackupManager.importBackup(context, Uri.fromFile(oldBackupZip), BackupRestoreMode.ADD_TO_EXISTING, createSafetyCopy = false).isSuccess)
        val mergedGeoSubj = database.subjectDao().getAllSubjectsSync().first { it.name == "Geography" }
        val mergedGeoQ = database.questionDao().getQuestionsForSubject(mergedGeoSubj.id).first().single()
        assertFalse(mergedGeoQ.isDone)
        assertEquals(1650000000000L, mergedGeoQ.practisedAt)

        assertTrue(BackupManager.importBackup(context, Uri.fromFile(oldBackupZip), BackupRestoreMode.REPLACE, createSafetyCopy = false).isSuccess)
        database = AppDatabase.getInstance(context)
        val replacedGeoQ = database.questionDao().getAllQuestionsSync().single()
        assertEquals("Old v22 Q5", replacedGeoQ.label)
        assertFalse(replacedGeoQ.isDone)
        assertEquals(1650000000000L, replacedGeoQ.practisedAt)

        dbFile.delete()
        oldBackupDbFile.delete()
        oldBackupZip.delete()
    }
}
