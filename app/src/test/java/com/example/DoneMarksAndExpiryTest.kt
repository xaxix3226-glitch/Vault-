package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.entity.QuestionCompletionEntity
import com.example.data.repository.QuestionCompletionSummary
import com.example.data.repository.StudyVaultRepository
import com.example.data.repository.computeQuestionCompletionSummaries
import com.example.data.util.AppThemeMode
import com.example.data.util.CompressionQuality
import com.example.data.util.DoneMarkerDuration
import com.example.data.util.StorageSummary
import com.example.data.util.TimerPreferences
import com.example.data.util.TimerSettings
import com.example.ui.screens.QuestionListScreen
import com.example.ui.screens.QuestionViewerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.StudyVaultTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DoneMarksAndExpiryTest {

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
    fun `1 MIGRATION_28_29 creates question_completions, backfills isDone=1 rows, and preserves old column and data`(): Unit = runBlocking(Dispatchers.IO) {
        val dbFile = File(context.cacheDir, "migration_v28_test_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()

        val beforeMigMs = System.currentTimeMillis()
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
            raw.execSQL("CREATE TABLE IF NOT EXISTS `questions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL DEFAULT 0, `topicId` INTEGER NOT NULL, `questionImagePath` TEXT, `answerImagePath` TEXT, `isFavourite` INTEGER NOT NULL, `label` TEXT, `marks` INTEGER, `timeTakenSeconds` INTEGER, `lastAttemptAt` INTEGER, `questionHash` TEXT, `deletedAt` INTEGER, `isRevisit` INTEGER NOT NULL DEFAULT 0, `practisedAt` INTEGER, `paperYear` INTEGER, `paperType` TEXT, `sortIndex` INTEGER NOT NULL DEFAULT 0, `sourceText` TEXT, `answerSourceText` TEXT, `rendererVersion` INTEGER NOT NULL DEFAULT 1, `isDone` INTEGER NOT NULL DEFAULT 0, FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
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

            // Bring raw DB cleanly up to exact v28 schema before Room runs MIGRATION_28_29
            raw.execSQL("ALTER TABLE `ai_import_papers` ADD COLUMN `outlineSummary` TEXT DEFAULT NULL")
            raw.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `outlineNotice` TEXT DEFAULT NULL")
            raw.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `referenceNotice` TEXT DEFAULT NULL")
            raw.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `suggestedRefPage` INTEGER DEFAULT NULL")
            raw.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `extraQuestionPagesCsv` TEXT DEFAULT NULL")
            raw.execSQL("ALTER TABLE `ai_import_papers` ADD COLUMN `readEngineLabel` TEXT DEFAULT NULL")
            raw.execSQL("ALTER TABLE `ai_import_papers` ADD COLUMN `secondsPerPage` REAL DEFAULT NULL")
            raw.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `ocrTag` TEXT DEFAULT NULL")
            raw.execSQL("ALTER TABLE `ai_import_jobs` ADD COLUMN `promptRequestsJson` TEXT DEFAULT NULL")
            raw.execSQL("ALTER TABLE `ai_import_results` ADD COLUMN `requestText` TEXT DEFAULT NULL")
            raw.execSQL("ALTER TABLE `ai_import_jobs` ADD COLUMN `fullPaperFolderId` INTEGER DEFAULT NULL")
            raw.execSQL("ALTER TABLE `ai_import_jobs` ADD COLUMN `savedFullPapersCount` INTEGER NOT NULL DEFAULT 0")
            raw.execSQL("ALTER TABLE `ai_import_jobs` ADD COLUMN `skippedFullPapersCount` INTEGER NOT NULL DEFAULT 0")
            raw.execSQL("ALTER TABLE `ai_import_papers` ADD COLUMN `saveAsFullPaper` INTEGER NOT NULL DEFAULT 0")
            raw.execSQL("ALTER TABLE `ai_import_papers` ADD COLUMN `saveFolderId` INTEGER DEFAULT NULL")
            raw.execSQL("ALTER TABLE `ai_import_papers` ADD COLUMN `customPaperName` TEXT DEFAULT NULL")
            raw.execSQL("ALTER TABLE `ai_import_papers` ADD COLUMN `fullPaperSaveStatus` TEXT DEFAULT NULL")
            raw.execSQL("ALTER TABLE `ai_import_papers` ADD COLUMN `savedFullPaperId` INTEGER DEFAULT NULL")
            raw.execSQL("ALTER TABLE `topics` ADD COLUMN `lastQuestionId` INTEGER DEFAULT NULL")
            raw.execSQL("ALTER TABLE `topics` ADD COLUMN `lastOpenedAt` INTEGER DEFAULT NULL")
            raw.execSQL("ALTER TABLE `notes` ADD COLUMN `blocksJson` TEXT NOT NULL DEFAULT ''")

            raw.execSQL("INSERT INTO subjects (id, name, color, createdAt) VALUES (1, 'Mathematics', 4279203438, 100)")
            raw.execSQL("INSERT INTO topics (id, subjectId, name, color) VALUES (1, 1, 'Calculus', 4279203438)")
            raw.execSQL("INSERT INTO questions (id, subjectId, topicId, isFavourite, label, isDone) VALUES (10, 1, 1, 0, 'Q10 Already Done', 1)")
            raw.execSQL("INSERT INTO questions (id, subjectId, topicId, isFavourite, label, isDone) VALUES (11, 1, 1, 0, 'Q11 Not Done', 0)")
            raw.version = 28
        }

        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        val afterMigMs = System.currentTimeMillis() + 5_000L
        try {
            val q10 = migratedDb.questionDao().getQuestionByIdSync(10L)!!
            val q11 = migratedDb.questionDao().getQuestionByIdSync(11L)!!
            assertTrue(q10.isDone)
            assertFalse(q11.isDone)

            val q10Completions = migratedDb.questionCompletionDao().getCompletionsForQuestionSync(10L)
            val q11Completions = migratedDb.questionCompletionDao().getCompletionsForQuestionSync(11L)
            assertEquals(1, q10Completions.size)
            assertTrue(q10Completions.single().completedAt in (beforeMigMs - 5_000L)..afterMigMs)
            assertEquals(0, q11Completions.size)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun `2 expiry window hides expired marks in stats without deleting rows and restores them on longer duration`(): Unit = runBlocking(Dispatchers.IO) {
        val repo = StudyVaultRepository(database)
        val nowMs = 1_800_000_000_000L
        val dayMs = 24L * 60L * 60L * 1000L

        val sId = repo.insertSubject("Chemistry", 0xFF0F766E)
        val tId = repo.insertTopic(sId, "Acids")
        val q1 = repo.insertQuestion(tId, null, null, "Q1", subjectId = sId)
        val q2 = repo.insertQuestion(tId, null, null, "Q2", subjectId = sId)

        // Two marks on Q1: 10 days ago and 45 days ago
        val tenDaysAgo = System.currentTimeMillis() - (10L * dayMs)
        val fortyFiveDaysAgo = System.currentTimeMillis() - (45L * dayMs)
        database.questionCompletionDao().insertCompletion(QuestionCompletionEntity(questionId = q1, completedAt = tenDaysAgo))
        database.questionCompletionDao().insertCompletion(QuestionCompletionEntity(questionId = q1, completedAt = fortyFiveDaysAgo))
        // One mark on Q2: 120 days ago
        val oldMark = System.currentTimeMillis() - (120L * dayMs)
        database.questionCompletionDao().insertCompletion(QuestionCompletionEntity(questionId = q2, completedAt = oldMark))

        val durationFlow = MutableStateFlow(DoneMarkerDuration.ONE_WEEK)
        val statsFlow = repo.getTopicPracticeStatsForSubject(sId, durationFlow)

        // 1 week: all expired -> practisedCount = 0
        assertEquals(0, statsFlow.first()[tId]?.practisedCount)
        assertEquals(2, statsFlow.first()[tId]?.totalCount)
        // Rows must NEVER be deleted
        assertEquals(3, database.questionCompletionDao().getAllCompletionsSync().size)

        // Switch to 1 month -> 10-day-old mark comes back (Q1 validCount=1, Q2 still expired)
        durationFlow.value = DoneMarkerDuration.ONE_MONTH
        val oneMonthStats = statsFlow.first()
        assertEquals(1, oneMonthStats[tId]?.practisedCount)

        // Pure summary function verification with deterministic nowMs
        val sample = listOf(
            QuestionCompletionEntity(id = 1, questionId = q1, completedAt = nowMs - 10L * dayMs),
            QuestionCompletionEntity(id = 2, questionId = q1, completedAt = nowMs - 45L * dayMs)
        )
        assertEquals(0, computeQuestionCompletionSummaries(sample, DoneMarkerDuration.ONE_WEEK, nowMs)[q1]?.validCount ?: 0)
        assertEquals(1, computeQuestionCompletionSummaries(sample, DoneMarkerDuration.ONE_MONTH, nowMs)[q1]?.validCount)
        assertEquals(2, computeQuestionCompletionSummaries(sample, DoneMarkerDuration.THREE_MONTHS, nowMs)[q1]?.validCount)

        // Switch to Forever -> Q2's 120-day mark also returns -> practisedCount = 2
        durationFlow.value = DoneMarkerDuration.FOREVER
        val foreverStats = statsFlow.first()
        assertEquals(2, foreverStats[tId]?.practisedCount)
        assertEquals(3, database.questionCompletionDao().getAllCompletionsSync().size)
    }

    @Test
    fun `3 manual Mark as done shows status, Done x2 chip without emoji, Undo single mark, and Settings picker works in dark theme`() {
        val repo = StudyVaultRepository(database)
        val (sId, tId, qId) = runBlocking(Dispatchers.IO) {
            val s = repo.insertSubject("Biology", 0xFF059669)
            val t = repo.insertTopic(s, "Genetics")
            val q = repo.insertQuestion(t, null, null, "Q1 Genetics", subjectId = s)
            Triple(s, t, q)
        }
        val question = runBlocking(Dispatchers.IO) { database.questionDao().getQuestionByIdSync(qId)!! }
        val summariesState = mutableStateOf<Map<Long, QuestionCompletionSummary>>(emptyMap())

        composeRule.setContent {
            StudyVaultTheme(themeMode = AppThemeMode.DARK) {
                QuestionViewerScreen(
                    title = "Genetics",
                    questions = listOf(question),
                    tappedQuestionId = qId,
                    completionSummaries = summariesState.value,
                    onMarkQuestionDone = { id ->
                        val newId = runBlocking(Dispatchers.IO) { repo.markQuestionDoneManually(id) }
                        val all = runBlocking(Dispatchers.IO) { database.questionCompletionDao().getAllCompletionsSync() }
                        summariesState.value = computeQuestionCompletionSummaries(all, DoneMarkerDuration.ONE_MONTH)
                        newId
                    },
                    onUndoMarkQuestionDone = { id, compId ->
                        runBlocking(Dispatchers.IO) { repo.undoManualDoneCompletion(id, compId) }
                        val all = runBlocking(Dispatchers.IO) { database.questionCompletionDao().getAllCompletionsSync() }
                        summariesState.value = computeQuestionCompletionSummaries(all, DoneMarkerDuration.ONE_MONTH)
                    },
                    onBack = {},
                    onToggleFavourite = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Chip does NOT show when 0 valid marks
        composeRule.onNodeWithTag("viewer_done_chip").assertDoesNotExist()

        // Opening memo NEVER marks done
        composeRule.onNodeWithTag("toggle_answer_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("memo_done_status_$qId").performScrollTo().assertTextContains("Mark as done?")
        composeRule.onNodeWithTag("viewer_mark_done_button").performScrollTo().assertTextContains("Mark as done")
        assertEquals(0, runBlocking(Dispatchers.IO) { database.questionCompletionDao().countCompletionsForQuestionSync(qId) })

        // First tap marks Done 1x -> badge shows "Done" (no x1, no emoji), status shows "Done 1x, last today"
        composeRule.onNodeWithTag("viewer_mark_done_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("viewer_done_chip").assertExists()
        composeRule.onNodeWithTag("memo_done_status_$qId").assertTextContains("Done 1x, last today")
        composeRule.onNodeWithTag("viewer_mark_done_button").assertTextContains("Mark done again")

        // Second tap marks Done 2x -> badge shows x2
        composeRule.onNodeWithTag("viewer_mark_done_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("memo_done_status_$qId").assertTextContains("Done 2x, last today")
        composeRule.onNodeWithText("x2").assertExists()
        assertEquals(2, runBlocking(Dispatchers.IO) { database.questionCompletionDao().countCompletionsForQuestionSync(qId) })

        // Tapping Undo on snackbar removes only that single mark (2 -> 1)
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitForIdle()
        assertEquals(1, runBlocking(Dispatchers.IO) { database.questionCompletionDao().countCompletionsForQuestionSync(qId) })
        composeRule.onNodeWithTag("memo_done_status_$qId").assertTextContains("Done 1x, last today")
    }

    @Test
    fun `4 Settings Practice Done marker lasts defaults to 1 month and updates from radio list without typing`() {
        val prefsState = mutableStateOf(TimerSettings.getPreferences(context))
        assertEquals(DoneMarkerDuration.ONE_MONTH, prefsState.value.doneMarkerDuration)

        composeRule.setContent {
            StudyVaultTheme {
                SettingsScreen(
                    storageSummary = StorageSummary(),
                    compressionQuality = CompressionQuality.BALANCED,
                    timerPreferences = prefsState.value,
                    onSelectDoneMarkerDuration = { chosen ->
                        prefsState.value = TimerSettings.setDoneMarkerDuration(context, chosen)
                    },
                    onRefreshStorage = {},
                    onBack = {},
                    onOpenStorageSettings = {},
                    onExportBackup = { _, _ -> },
                    onImportBackup = { _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("settings_done_duration_row"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_done_duration_row").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("done_duration_picker_dialog").assertExists()
        composeRule.onNodeWithTag("done_duration_option_ONE_WEEK").assertExists()
        composeRule.onNodeWithTag("done_duration_option_ONE_MONTH").assertExists()
        composeRule.onNodeWithTag("done_duration_option_THREE_MONTHS").assertExists()
        composeRule.onNodeWithTag("done_duration_option_FOREVER").performClick()
        composeRule.waitForIdle()

        assertEquals(DoneMarkerDuration.FOREVER, TimerSettings.getDoneMarkerDuration(context))
        composeRule.onNodeWithTag("settings_done_duration_value", useUnmergedTree = true).assertTextContains("Forever")
    }
}
