package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.data.ai.AiImportRepository
import com.example.data.ai.AiImportStorageManager
import com.example.data.ai.AiKeyStoreManager
import com.example.data.ai.AiPdfCutLocator
import com.example.data.ai.AiQuestionFinder
import com.example.data.ai.NetworkAllowanceCheck
import com.example.data.ai.OcrRawLine
import com.example.data.ai.ScannedPageReaderMode
import com.example.data.ai.StagedAiDocument
import com.example.data.ai.StagedPaperDraftInput
import com.example.data.ai.TesseractLanguage
import com.example.data.ai.TesseractOcrManager
import com.example.data.local.AppDatabase
import com.example.data.local.entity.AiImportJobEntity
import com.example.data.local.entity.AiImportPaperEntity
import com.example.data.local.entity.AiImportResultEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.repository.StudyVaultRepository
import com.example.ui.screens.AiImportInboxScreen
import com.example.ui.screens.AiJobsScreen
import com.example.ui.theme.StudyVaultTheme
import com.example.ui.viewmodel.StudyVaultViewModel
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.Dispatchers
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
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class AiJobsMultiQuestionBarTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var vaultRepository: StudyVaultRepository
    private lateinit var aiRepository: AiImportRepository
    private lateinit var tempFilesRoot: File
    private val showComposeContent = mutableStateOf(true)

    @Before
    fun setup() {
        showComposeContent.value = true
        AppDatabase.closeAndResetInstance()
        app = ApplicationProvider.getApplicationContext()
        context = app
        AiKeyStoreManager.setTestPrefsOverride(null)
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().build()
        )
        database = AppDatabase.getInstance(context)
        runBlocking(Dispatchers.IO) {
            database.clearAllTables()
        }
        vaultRepository = StudyVaultRepository(database)
        aiRepository = AiImportRepository(context, database, vaultRepository)
        tempFilesRoot = File(context.cacheDir, "ai_jobs_bar_test_${System.nanoTime()}").apply { mkdirs() }
        PDFBoxResourceLoader.init(context)
        AiPdfCutLocator.setOcrRecognizerForTesting(null)
        AiPdfCutLocator.setTesseractRecognizerForTesting(null)
        TesseractOcrManager.getTessdataDir(context).deleteRecursively()
        TesseractOcrManager.refreshState(context)
        AiKeyStoreManager.refreshState(context)
    }

    @After
    fun tearDown() {
        showComposeContent.value = false
        runCatching { composeRule.waitForIdle() }
        runCatching { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle() }
        AiPdfCutLocator.setOcrRecognizerForTesting(null)
        AiPdfCutLocator.setTesseractRecognizerForTesting(null)
        TesseractOcrManager.getTessdataDir(context).deleteRecursively()
        TesseractOcrManager.refreshState(context)
        AiKeyStoreManager.refreshState(context)
        runBlocking(Dispatchers.IO) {
            runCatching { database.clearAllTables() }
        }
        AppDatabase.closeAndResetInstance()
        tempFilesRoot.deleteRecursively()
        AiImportStorageManager.getRootDir(context).deleteRecursively()
    }

    @Test
    fun `single job hides JOBS bar, while 10 jobs render scrollable bar with tap and swipe selection`() {
        val subjectId = runBlocking { vaultRepository.insertSubject("Physics", 0xFF0F766E) }
        val topicId = runBlocking { vaultRepository.insertTopic(subjectId, "Mechanics") }
        val topic = TopicEntity(id = topicId, subjectId = subjectId, name = "Mechanics", color = 0xFF0F766E)

        val jobsState = mutableStateOf<List<AiImportJobEntity>>(
            listOf(
                AiImportJobEntity(
                    id = 101L,
                    subjectId = subjectId,
                    topicId = topicId,
                    promptText = "Question 1",
                    modelId = "gemini-2.5-flash",
                    status = AiImportJobEntity.STATUS_COMPLETED,
                    totalPapers = 1,
                    completedPapers = 1,
                    createdAt = 10_000L
                )
            )
        )

        composeRule.setContent {
            StudyVaultTheme {
                AiJobsScreen(
                    subjectName = "Physics",
                    jobs = jobsState.value,
                    papersForSubject = emptyList(),
                    resultsForSubject = emptyList(),
                    topics = listOf(topic),
                    onBack = {},
                    onNewAiJob = {},
                    onPauseJob = {},
                    onResumeJob = {},
                    onTryNowDailyPaused = {},
                    onOpenSettings = {},
                    onCancelJob = {},
                    onReviewJobResults = {},
                    onRetryPaper = {},
                    onClearFinishedJob = {}
                )
            }
        }

        composeRule.waitForIdle()
        // 1 job -> JOBS bar MUST be hidden
        assertTrue(composeRule.onAllNodesWithTag("ai_jobs_chip_bar").fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag("ai_job_card_101").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_jobs_new_job_button").assertIsDisplayed()

        // Add 9 more jobs -> 10 jobs total -> JOBS bar renders unsqueezed scrollable chips
        jobsState.value = (1..10).map { n ->
            val jobId = 200L + n
            val status = when (n) {
                10 -> AiImportJobEntity.STATUS_RUNNING
                9 -> AiImportJobEntity.STATUS_PAUSED_DAILY
                8 -> AiImportJobEntity.STATUS_QUEUED
                else -> AiImportJobEntity.STATUS_COMPLETED
            }
            AiImportJobEntity(
                id = jobId,
                subjectId = subjectId,
                topicId = topicId,
                promptText = "Job prompt #$n",
                modelId = "gemini-2.5-flash",
                status = status,
                totalPapers = 2,
                completedPapers = if (status == AiImportJobEntity.STATUS_COMPLETED) 2 else 0,
                createdAt = n * 1000L
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("ai_jobs_chip_bar").assertIsDisplayed()
        // First chip (newest: id 210) is "Job 1" and has >= 48dp touch height
        composeRule.onNodeWithTag("ai_job_chip_210")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp)
        composeRule.onNodeWithTag("ai_job_card_210").assertIsDisplayed()
        composeRule.onNodeWithText("Job prompt #10").assertIsDisplayed()

        // Swiping left on pager moves from Job 1 (id 210) to Job 2 (id 209)
        composeRule.onNodeWithTag("ai_jobs_pager").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_job_card_209").assertIsDisplayed()
        composeRule.onNodeWithText("Job prompt #9").assertIsDisplayed()

        // Scrolling the horizontal JOBS bar reaches Job 10 (oldest: id 201) without squeezing chips
        composeRule.onNodeWithTag("ai_jobs_chip_bar").performScrollToNode(hasTestTag("ai_job_chip_201"))
        composeRule.onNodeWithText("Job 10").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_job_chip_201").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_job_card_201").assertIsDisplayed()
        composeRule.onNodeWithText("Job prompt #1").assertIsDisplayed()

        // Swipe right moves back to Job 9 (id 202)
        composeRule.onNodeWithTag("ai_jobs_pager").performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_job_card_202").assertIsDisplayed()
    }

    @Test
    fun `multi-question job shows QUESTIONS bar for 16 papers, filters Review and Accept all high confidence per question`() {
        val subjectId: Long
        val topicId: Long
        val jobId: Long

        runBlocking {
            subjectId = vaultRepository.insertSubject("Physics", 0xFF0F766E)
            topicId = vaultRepository.insertTopic(subjectId, "Multiple choice")

            jobId = database.aiImportDao().insertJob(
                AiImportJobEntity(
                    subjectId = subjectId,
                    topicId = topicId,
                    promptText = "Question 1 and Question 2 and Question 3 and Question 4",
                    modelId = "gemini-2.5-flash",
                    status = AiImportJobEntity.STATUS_COMPLETED,
                    totalPapers = 16,
                    completedPapers = 16,
                    statusMessage = "64 results to review",
                    createdAt = 5000L
                )
            )
            val paperIds = database.aiImportDao().insertPapers(
                (1..16).map { idx ->
                    val pageFiles = createTintedScannedImages(
                        prefix = "Paper_$idx",
                        pageCount = 4,
                        redChannel = 40 + idx * 10,
                        sizePx = 400 + idx * 4
                    )
                    AiImportPaperEntity(
                        jobId = jobId,
                        sortOrder = idx - 1,
                        displayName = "Physics Paper $idx",
                        questionPathsJson = AiImportPaperEntity.encodePaths(pageFiles.map { it.absolutePath }),
                        questionIsPdf = false,
                        questionPageCount = 4,
                        status = AiImportPaperEntity.STATUS_DONE,
                        foundCount = 4
                    )
                }
            )
            val allResults = buildList {
                paperIds.forEachIndexed { pIdx, paperId ->
                    for (qNum in 1..4) {
                        val lowConfidence = qNum == 1 && pIdx >= 14 // 14 high, 2 medium for Q1
                        add(
                            AiImportResultEntity(
                                jobId = jobId,
                                paperItemId = paperId,
                                subjectId = subjectId,
                                topicId = topicId,
                                paperName = "Physics Paper ${pIdx + 1}",
                                questionLabel = "Question $qNum",
                                topicGuess = "Question 1 and Question 2 and Question 3 and Question 4",
                                qFromPage = qNum,
                                qToPage = qNum,
                                memoFromPage = null,
                                memoToPage = null,
                                confidence = if (lowConfidence) AiImportResultEntity.CONFIDENCE_MEDIUM else AiImportResultEntity.CONFIDENCE_HIGH,
                                reason = "Found on your phone",
                                needsCheck = lowConfidence,
                                checkMessage = if (lowConfidence) "Check cut" else null,
                                status = AiImportResultEntity.STATUS_PENDING
                            )
                        )
                    }
                }
            }
            database.aiImportDao().insertResults(allResults)
        }

        val viewModel = StudyVaultViewModel(app, vaultRepository)
        val activeInboxFilter = mutableStateOf<String?>(null)
        val acceptClicked = mutableStateOf(false)
        val lastBulkReport = mutableStateOf<com.example.data.ai.BulkAcceptReport?>(null)

        composeRule.setContent {
            if (!showComposeContent.value) return@setContent
            StudyVaultTheme {
                val jobs by viewModel.getAiJobsForSubject(subjectId).collectAsStateWithLifecycle(emptyList())
                val papers by viewModel.getAiPapersForSubject(subjectId).collectAsStateWithLifecycle(emptyList())
                val allResults by viewModel.getAiAllResultsForSubject(subjectId).collectAsStateWithLifecycle(emptyList())
                val topics by viewModel.getTopicsForSubject(subjectId).collectAsStateWithLifecycle(emptyList())
                val acceptProgress by viewModel.aiAcceptProgress.collectAsStateWithLifecycle()

                val qFilter = activeInboxFilter.value
                if (qFilter == null) {
                    AiJobsScreen(
                        subjectName = "Physics",
                        jobs = jobs,
                        papersForSubject = papers,
                        resultsForSubject = allResults,
                        topics = topics,
                        acceptProgress = acceptProgress,
                        onBack = {},
                        onNewAiJob = {},
                        onPauseJob = {},
                        onResumeJob = {},
                        onTryNowDailyPaused = {},
                        onOpenSettings = {},
                        onCancelJob = {},
                        onReviewJobResults = {},
                        onReviewQuestionResults = { _, qLabel ->
                            activeInboxFilter.value = qLabel
                        },
                        onAcceptAllHighConfidenceQuestion = { jId, qLabel, onReport ->
                            acceptClicked.value = true
                            viewModel.acceptAllHighConfidenceAiResults(subjectId, jId, qLabel) { report ->
                                lastBulkReport.value = report
                                onReport(report)
                            }
                        },
                        onRetryPaper = {},
                        onClearFinishedJob = {}
                    )
                } else {
                    val pendingFiltered = remember(allResults, qFilter) {
                        allResults.filter {
                            it.status == AiImportResultEntity.STATUS_PENDING &&
                                AiQuestionFinder.matchesRequestedQuestionLabel(it.questionLabel, qFilter)
                        }
                    }
                    AiImportInboxScreen(
                        subjectName = "Physics",
                        jobPromptSubtitle = qFilter,
                        topicNameSubtitle = "Multiple choice",
                        pendingResults = pendingFiltered,
                        dismissedResults = emptyList(),
                        papersById = papers.associateBy { it.id },
                        onBack = { activeInboxFilter.value = null },
                        onAcceptResult = { _, _, _ -> },
                        onAcceptAllHighConfidence = { onReport ->
                            viewModel.acceptAllHighConfidenceAiResults(subjectId, jobId, qFilter, onReport)
                        },
                        onReviewResult = {},
                        onDismissResult = {},
                        onRestoreResult = {},
                        onDeleteDismissedForever = {},
                        onClearAllDismissed = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        // Multi-question job renders QUESTIONS bar and NO JOBS bar (since 1 job)
        assertTrue(composeRule.onAllNodesWithTag("ai_jobs_chip_bar").fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag("ai_jobs_list").performScrollToNode(hasTestTag("ai_questions_chip_bar"))
        composeRule.onNodeWithTag("ai_questions_chip_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_question_chip_Question 1").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("ai_question_chip_Question 2").assertIsDisplayed()

        // Scroll to Question detail card
        composeRule.onNodeWithTag("ai_question_detail_card").performScrollTo()
        composeRule.onNodeWithText("16 of 16 found").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("ai_question_review_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Review 16 results").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("ai_question_accept_high_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Accept all high confidence (14)").performScrollTo().assertIsDisplayed()

        // First & last paper listed with Found p.1
        composeRule.onNodeWithText("Physics Paper 1").performScrollTo().assertIsDisplayed()
        repeat(4) {
            composeRule.onNodeWithTag("ai_jobs_list").performTouchInput { swipeUp() }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithText("Physics Paper 16").assertIsDisplayed()

        // Scroll back up to Review & Accept buttons on Question 1
        repeat(4) {
            composeRule.onNodeWithTag("ai_jobs_list").performTouchInput { swipeDown() }
            composeRule.waitForIdle()
        }
        // Tapping "Review 16 results" opens Inbox scoped to Question 1 only (16 pending results, not 64)
        composeRule.onNodeWithTag("ai_question_review_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("16 results · Multiple choice").assertIsDisplayed()

        // Back to AiJobsScreen and bulk-accept high confidence ONLY for Question 1
        composeRule.onNodeWithTag("ai_inbox_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_question_accept_high_button").performScrollTo().performClick()
        assertTrue("Expected click to trigger accept callback", acceptClicked.value)

        // Wait until bulk accept finishes, then assert accepted & pending counts
        val deadline = System.currentTimeMillis() + 15_000L
        while (lastBulkReport.value == null && System.currentTimeMillis() < deadline) {
            composeRule.waitForIdle()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(50)
        }
        val report = lastBulkReport.value
        assertTrue(
            "Expected BulkAcceptReport within 15s, acceptClicked=${acceptClicked.value}, progress=${viewModel.aiAcceptProgress.value}",
            report != null
        )
        assertEquals(14, report!!.acceptedCount)
        runBlocking {
            val pending = database.aiImportDao().getPendingResultsForJobSync(jobId)
            assertEquals(2, pending.count { it.questionLabel == "Question 1" })
            assertEquals(16, pending.count { it.questionLabel == "Question 2" })
            assertEquals(16, pending.count { it.questionLabel == "Question 3" })
            assertEquals(16, pending.count { it.questionLabel == "Question 4" })
        }

        // Switching to Question 2 via chip still shows all 16 of 16 found & Found p.2
        composeRule.onNodeWithTag("ai_jobs_list").performScrollToNode(hasTestTag("ai_questions_chip_bar"))
        composeRule.onNodeWithTag("ai_question_chip_Question 2").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("16 of 16 found").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Review 16 results").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Accept all high confidence (16)").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `topic job shows no QUESTIONS bar and preserves daily limit banner, Resume, Cancel, Clear, and pinned New AI job`() {
        val subjectId = runBlocking { vaultRepository.insertSubject("Physics", 0xFF0F766E) }
        val topicId = runBlocking { vaultRepository.insertTopic(subjectId, "Topic 4: Motion") }
        val topic = TopicEntity(id = topicId, subjectId = subjectId, name = "Topic 4: Motion", color = 0xFF0F766E)

        val jobs = listOf(
            AiImportJobEntity(
                id = 1L,
                subjectId = subjectId,
                topicId = topicId,
                promptText = "Vertical projectile motion",
                modelId = "gemini-2.5-flash",
                status = AiImportJobEntity.STATUS_PAUSED_DAILY,
                statusMessage = "Daily limit reached. Continues at 10:00",
                totalPapers = 8,
                completedPapers = 3,
                createdAt = 3000L
            ),
            AiImportJobEntity(
                id = 2L,
                subjectId = subjectId,
                topicId = topicId,
                promptText = "Electrodynamics",
                modelId = "gemini-2.5-flash",
                status = AiImportJobEntity.STATUS_COMPLETED,
                totalPapers = 4,
                completedPapers = 4,
                createdAt = 1000L
            )
        )

        var tryNowClicked = false
        var cancelConfirmClicked = false

        composeRule.setContent {
            StudyVaultTheme {
                AiJobsScreen(
                    subjectName = "Physics",
                    jobs = jobs,
                    papersForSubject = emptyList(),
                    resultsForSubject = emptyList(),
                    topics = listOf(topic),
                    onBack = {},
                    onNewAiJob = {},
                    onPauseJob = {},
                    onResumeJob = {},
                    onTryNowDailyPaused = { tryNowClicked = true },
                    onOpenSettings = {},
                    onCancelJob = { cancelConfirmClicked = true },
                    onReviewJobResults = {},
                    onRetryPaper = {},
                    onClearFinishedJob = {}
                )
            }
        }

        composeRule.waitForIdle()
        // Topic job has NO QUESTIONS bar, keeps daily-limit banner, Resume, Cancel, Clear finished, pinned New AI job
        assertTrue(composeRule.onAllNodesWithTag("ai_questions_chip_bar").fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag("ai_jobs_daily_limit_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Daily limit reached").assertIsDisplayed()
        composeRule.onNodeWithText("All jobs continue at 10:00").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_jobs_chip_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_job_card_1").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_job_try_now_1").performScrollTo().assertIsDisplayed().performClick()
        assertTrue(tryNowClicked)
        composeRule.onNodeWithTag("ai_job_cancel_1").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_job_confirm_cancel_button").performClick()
        assertTrue(cancelConfirmClicked)
        composeRule.onNodeWithTag("ai_jobs_clear_finished_button").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_jobs_new_job_button").assertIsDisplayed()
    }

    @Test
    fun `unreadable paper after ML Kit and Tesseract shows Needs attention with reason, Open pages, and Retry and multi-question keeps all checks`() {
        val subjectId: Long
        val topicId: Long
        val jobId: Long
        val unreadablePaperId: Long
        val goodPaperId: Long

        // Enable Tesseract traineddata file on disk + fake ML Kit & Tesseract OCR recognizers
        TesseractOcrManager.getTrainedDataFile(context, TesseractLanguage.ENGLISH).apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(32) { 1 })
        }
        TesseractOcrManager.refreshState(context)
        AiKeyStoreManager.setScannedPageReaderMode(context, ScannedPageReaderMode.ML_KIT_THEN_TESSERACT)

        // Create two scanned image-page papers (deterministic pixel RGB metadata per page & paper):
        // 1) June_2024_P1 has Q1, Q2, Q4 + ANNEXURE A on p.5 + Q3 found by Tesseract on p.3
        // 2) Nov_2023_P2 has Q1 & Q2 found by ML Kit, Q3 missing in BOTH ML Kit & Tesseract
        val goodPages = createTintedScannedImages("June_2024_P1", pageCount = 5, redChannel = 245)
        val badPages = createTintedScannedImages("Nov_2023_P2", pageCount = 4, redChannel = 80)

        AiPdfCutLocator.setOcrRecognizerForTesting { bmp ->
            val pixel = bmp.getPixel(10, 10)
            val isGoodPaper = Color.red(pixel) > 200
            val pageNum = Color.green(pixel) // 1..5
            if (isGoodPaper) {
                when (pageNum) {
                    1 -> listOf(
                        OcrRawLine("QUESTION 1 Mechanics", 0.05f, 0.06f, 0.8f, 0.09f),
                        OcrRawLine("1.1 Refer to ANNEXURE A on page 5 for velocity table.", 0.05f, 0.14f, 0.9f, 0.18f)
                    )
                    2 -> listOf(OcrRawLine("QUESTION 2 Momentum", 0.05f, 0.10f, 0.8f, 0.13f))
                    4 -> listOf(OcrRawLine("QUESTION 4 Electrodynamics", 0.05f, 0.10f, 0.8f, 0.13f))
                    5 -> listOf(
                        OcrRawLine("ANNEXURE A", 0.05f, 0.08f, 0.6f, 0.11f),
                        OcrRawLine("Velocity data table", 0.05f, 0.15f, 0.7f, 0.19f)
                    )
                    else -> listOf(OcrRawLine("Blurred formula text", 0.05f, 0.15f, 0.6f, 0.18f))
                }
            } else {
                when (pageNum) {
                    1 -> listOf(OcrRawLine("QUESTION 1 Mechanics", 0.05f, 0.06f, 0.8f, 0.09f))
                    2 -> listOf(
                        OcrRawLine("QUESTION 2 Momentum", 0.05f, 0.15f, 0.8f, 0.18f),
                        OcrRawLine("2.1 Calculate impulse", 0.05f, 0.22f, 0.8f, 0.25f)
                    )
                    else -> listOf(OcrRawLine("Blurred question page", 0.05f, 0.12f, 0.7f, 0.16f))
                }
            }
        }
        val tesseractFixedGood = mutableStateOf(false)
        val retryFixedBad = mutableStateOf(false)
        AiPdfCutLocator.setTesseractRecognizerForTesting { bmp ->
            val pixel = bmp.getPixel(10, 10)
            val isGoodPaper = Color.red(pixel) > 200
            val pageNum = Color.green(pixel)
            if (isGoodPaper) {
                tesseractFixedGood.value = true
                when (pageNum) {
                    3 -> listOf(
                        OcrRawLine("QUESTION 3 Projectile motion", 0.05f, 0.12f, 0.8f, 0.15f),
                        OcrRawLine("3.1 Calculate vertical height.", 0.05f, 0.20f, 0.8f, 0.23f)
                    )
                    else -> emptyList()
                }
            } else if (retryFixedBad.value && pageNum == 3) {
                listOf(OcrRawLine("QUESTION 3 Work energy", 0.05f, 0.15f, 0.8f, 0.18f))
            } else {
                // Still cannot find Question 3 or Question 4 on first run
                listOf(OcrRawLine("Unreadable scan", 0.05f, 0.20f, 0.5f, 0.23f))
            }
        }

        runBlocking {
            subjectId = vaultRepository.insertSubject("Physics", 0xFF0F766E)
            topicId = vaultRepository.insertTopic(subjectId, "Mechanics")
            jobId = aiRepository.createAndStartJob(
                subjectId = subjectId,
                topicId = topicId,
                promptText = "Question 1 and Question 2 and Question 3 and Question 4",
                draftPapers = listOf(
                    StagedPaperDraftInput(
                        StagedAiDocument(
                            displayName = "June 2024 Paper 1",
                            filePaths = goodPages.map { it.absolutePath },
                            isPdf = false,
                            pageCount = goodPages.size,
                            totalBytes = goodPages.sumOf { it.length() }
                        )
                    ),
                    StagedPaperDraftInput(
                        StagedAiDocument(
                            displayName = "Nov 2023 Paper 2",
                            filePaths = badPages.map { it.absolutePath },
                            isPdf = false,
                            pageCount = badPages.size,
                            totalBytes = badPages.sumOf { it.length() }
                        )
                    )
                ),
                enqueueWorker = false
            ).getOrThrow()

            aiRepository.processNextPendingJobs(
                networkChecker = { NetworkAllowanceCheck(true) },
                sleepFn = {}
            )

            val papers = database.aiImportDao().getPapersForJobSync(jobId)
            goodPaperId = papers.first { it.displayName == "June 2024 Paper 1" }.id
            unreadablePaperId = papers.first { it.displayName == "Nov 2023 Paper 2" }.id
            val badPaper = papers.first { it.id == unreadablePaperId }
            assertEquals("Read by ML Kit and Tesseract", badPaper.readEngineLabel)

            // Verify multi-question job ran full checks (reference notice on Question 1, Tesseract fallback on Question 3)
            val allRes = database.aiImportDao().getAllResultsForJobSync(jobId)
            val goodQ1 = allRes.first { it.paperItemId == goodPaperId && it.questionLabel == "Question 1" }
            assertTrue(
                "Multi-question must still detect outside reference",
                goodQ1.referenceNotice?.contains("ANNEXURE", ignoreCase = true) == true
            )
            assertEquals("Read by Tesseract", allRes.first { it.paperItemId == goodPaperId && it.questionLabel == "Question 3" }.ocrTag)
        }

        val viewModel = StudyVaultViewModel(app, vaultRepository)
        val openedManualPaper = mutableStateOf<AiImportPaperEntity?>(null)
        val retriedPaperId = mutableStateOf<Long?>(null)

        composeRule.setContent {
            if (!showComposeContent.value) return@setContent
            StudyVaultTheme {
                val jobs by viewModel.getAiJobsForSubject(subjectId).collectAsStateWithLifecycle(emptyList())
                val papers by viewModel.getAiPapersForSubject(subjectId).collectAsStateWithLifecycle(emptyList())
                val results by viewModel.getAiAllResultsForSubject(subjectId).collectAsStateWithLifecycle(emptyList())
                val topics by viewModel.getTopicsForSubject(subjectId).collectAsStateWithLifecycle(emptyList())

                AiJobsScreen(
                    subjectName = "Physics",
                    jobs = jobs,
                    papersForSubject = papers,
                    resultsForSubject = results,
                    topics = topics,
                    onBack = {},
                    onNewAiJob = {},
                    onPauseJob = {},
                    onResumeJob = {},
                    onTryNowDailyPaused = {},
                    onOpenSettings = {},
                    onCancelJob = {},
                    onReviewJobResults = {},
                    onRetryPaper = { pId -> retriedPaperId.value = pId },
                    onOpenFailedPaperPages = { p -> openedManualPaper.value = p },
                    onClearFinishedJob = {}
                )
            }
        }

        composeRule.waitForIdle()
        // Job card pill shows Needs attention
        composeRule.onNodeWithText("Needs attention").assertIsDisplayed()

        // Switch to Question 3 tab -> June 2024 Paper 1 found (1 of 2 found), Nov 2023 Paper 2 needs attention!
        composeRule.onNodeWithTag("ai_question_chip_Question 3").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("1 of 2 found").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_jobs_list").performScrollToNode(hasTestTag("ai_paper_open_pages_$unreadablePaperId"))
        composeRule.onNodeWithText("Couldn't find Question 3. Read by ML Kit and Tesseract.").assertIsDisplayed()

        // Click Open pages -> invokes manual picker callback with exact paper
        composeRule.onNodeWithTag("ai_paper_open_pages_$unreadablePaperId")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(unreadablePaperId, openedManualPaper.value?.id)

        // Click Retry -> triggers retryPaper without duplicating already-accepted results
        composeRule.onNodeWithTag("ai_paper_retry_$unreadablePaperId")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(unreadablePaperId, retriedPaperId.value)

        // Verify backend retryFailedPaper cleans pending results without duplicating Q1 if Q1 was accepted
        runBlocking {
            val q1Bad = database.aiImportDao().getPendingResultsForJobSync(jobId)
                .first { it.paperItemId == unreadablePaperId && it.questionLabel == "Question 1" }
            database.aiImportDao().markResultAccepted(q1Bad.id, savedQuestionId = 999L)
            retryFixedBad.value = true
            aiRepository.retryFailedPaper(unreadablePaperId, enqueueWorker = false)
            aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

            val afterRetry = database.aiImportDao().getAllResultsForJobSync(jobId)
                .filter { it.paperItemId == unreadablePaperId }
            assertEquals(1, afterRetry.count { it.questionLabel == "Question 1" && it.status == AiImportResultEntity.STATUS_ACCEPTED })
            assertEquals(1, afterRetry.count { it.questionLabel == "Question 3" && !it.hasPageError })
        }
    }

    private fun createFourQuestionPdf(name: String): File {
        val file = File(tempFilesRoot, name)
        PDDocument().use { doc ->
            for (q in 1..4) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 14f)
                    cs.newLineAtOffset(50f, 750f)
                    cs.showText("QUESTION $q")
                    cs.endText()
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(50f, 710f)
                    cs.showText("Solve the physics problem $q.1 cleanly and show all working steps in detail.")
                    cs.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    private fun createTintedScannedImages(
        prefix: String,
        pageCount: Int,
        redChannel: Int,
        sizePx: Int = 400
    ): List<File> {
        return (1..pageCount).map { pageIdx ->
            val file = File(tempFilesRoot, "${prefix}_p$pageIdx.png")
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.rgb(redChannel, pageIdx, 180))
            }
            try {
                FileOutputStream(file).use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
            file
        }
    }
}
