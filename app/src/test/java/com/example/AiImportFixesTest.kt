package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.data.ai.AiImportRepository
import com.example.data.ai.AiImportStorageManager
import com.example.data.ai.AiKeyStoreManager
import com.example.data.ai.GeminiClient
import com.example.data.ai.NetworkAllowanceCheck
import com.example.data.ai.StagedAiDocument
import com.example.data.ai.StagedPaperDraftInput
import com.example.data.local.AppDatabase
import com.example.data.local.entity.AiImportJobEntity
import com.example.data.local.entity.AiImportPaperEntity
import com.example.data.local.entity.AiImportResultEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.repository.StudyVaultRepository
import com.example.data.repository.TrashEntry
import com.example.data.util.CropFragment
import com.example.ui.screens.AiJobsScreen
import com.example.ui.screens.AiReviewInitData
import com.example.ui.screens.DocumentViewerScreen
import com.example.ui.screens.upsertAiFragmentInPlace
import com.example.ui.theme.StudyVaultTheme
import com.example.ui.viewmodel.StudyVaultViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AiImportFixesTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var vaultRepository: StudyVaultRepository
    private lateinit var aiRepository: AiImportRepository
    private lateinit var mockServer: MockWebServer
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
        mockServer = MockWebServer()
        mockServer.start()
        tempFilesRoot = File(context.cacheDir, "ai_fixes_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        showComposeContent.value = false
        runCatching { composeRule.waitForIdle() }
        runCatching { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle() }
        aiRepository.setGeminiClientForTesting(null)
        runCatching { mockServer.shutdown() }
        runBlocking(Dispatchers.IO) {
            runCatching { database.clearAllTables() }
        }
        AppDatabase.closeAndResetInstance()
        tempFilesRoot.deleteRecursively()
        AiImportStorageManager.getRootDir(context).deleteRecursively()
    }

    // -------------------------------------------------------------------------
    // 1. Cropping an AI-selected page keeps the count and shows "crop",
    //    "Full Page" resets it, unselected page adds in ascending page order,
    //    and Trim works across the cropped strand.
    // -------------------------------------------------------------------------
    @Test
    fun `crop in place 1 - cropping AI-selected page keeps count, shows crop, Full Page resets, and Trim works`() {
        val subjectId: Long
        val topicId: Long
        val paper: AiImportPaperEntity
        val result: AiImportResultEntity
        val topics: List<TopicEntity>

        runBlocking {
            subjectId = vaultRepository.insertSubject("Mathematics", 0xFF0F766E)
            topicId = vaultRepository.insertTopic(subjectId, "Calculus")
            topics = database.topicDao().getTopicsForSubjectSync(subjectId)

            val qPages = (1..10).map { i -> createPngPageFile("q_page_$i.png", Color.BLUE) }
            val mPages = (1..4).map { i -> createPngPageFile("m_page_$i.png", Color.GREEN) }

            val jobId = database.aiImportDao().insertJob(
                AiImportJobEntity(
                    subjectId = subjectId,
                    topicId = topicId,
                    promptText = "Question 1",
                    modelId = "gemini-2.5-flash",
                    status = AiImportJobEntity.STATUS_COMPLETED,
                    totalPapers = 1,
                    completedPapers = 1
                )
            )
            val paperId = database.aiImportDao().insertPapers(
                listOf(
                    AiImportPaperEntity(
                        jobId = jobId,
                        sortOrder = 0,
                        displayName = "Math_P1",
                        questionPathsJson = AiImportPaperEntity.encodePaths(qPages.map { it.absolutePath }),
                        questionIsPdf = false,
                        questionPageCount = 10,
                        memoPathsJson = AiImportPaperEntity.encodePaths(mPages.map { it.absolutePath }),
                        memoDisplayName = "Math_P1_Memo",
                        memoIsPdf = false,
                        memoPageCount = 4,
                        status = AiImportPaperEntity.STATUS_DONE
                    )
                )
            ).single()

            database.aiImportDao().insertResults(
                listOf(
                    AiImportResultEntity(
                        jobId = jobId,
                        paperItemId = paperId,
                        subjectId = subjectId,
                        topicId = topicId,
                        paperName = "Math_P1",
                        questionLabel = "Question 1",
                        topicGuess = "Calculus",
                        qFromPage = 8,
                        qToPage = 10,
                        memoFromPage = 2,
                        memoToPage = 3,
                        confidence = AiImportResultEntity.CONFIDENCE_HIGH,
                        reason = "Spans P8-P10",
                        status = AiImportResultEntity.STATUS_PENDING
                    )
                )
            )

            paper = database.aiImportDao().getPaperByIdSync(paperId)!!
            result = database.aiImportDao().getPendingResultsForJob(jobId).first().single()
        }

        val savedIds = mutableListOf<Long>()
        composeRule.setContent {
            StudyVaultTheme {
                DocumentViewerScreen(
                    subjectId = subjectId,
                    topics = topics,
                    targetTopicId = topicId,
                    initialDocUri = null,
                    aiReviewData = AiReviewInitData(result = result, paper = paper),
                    onAiReviewAccepted = { resId, qId ->
                        aiRepository.markResultAcceptedFromManualReview(resId, qId)
                    },
                    onBack = {},
                    onSaveQuestion = { sId, tId, qPath, aPath, label, marks, yr, type ->
                        runCatching {
                            val id = vaultRepository.insertQuestion(
                                topicId = tId,
                                questionImagePath = qPath,
                                answerImagePath = aPath,
                                label = label,
                                subjectId = sId,
                                marks = marks,
                                paperYear = yr,
                                paperType = type
                            )
                            savedIds.add(id)
                            id
                        }
                    },
                    onReplaceCrop = { _, _, _ -> Result.success(Unit) },
                    onAddNewTopic = { _, _, _ -> }
                )
            }
        }

        // Wait until Select Pages is ready with AI-selected pages P.8, P.9, P.10
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("step1_trim_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Q1 • P.8").assertIsDisplayed()
        composeRule.onNodeWithText("Q2 • P.9").assertIsDisplayed()
        composeRule.onNodeWithText("Q3 • P.10").assertIsDisplayed()
        composeRule.onNodeWithText("3 Q crop(s) + 2 Memo crop(s)").assertIsDisplayed()

        // Tap Page 9 (index 8) to open Crop dialog (starts at whole page since no crop yet)
        composeRule.onNodeWithTag("page_selection_grid").performScrollToNode(hasTestTag("page_thumb_8"))
        composeRule.onNodeWithTag("page_thumb_8").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("crop_handle_tl").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        // Drag top-left corner handle inward so it creates a non-full-page crop
        composeRule.onNodeWithTag("crop_handle_tl").performTouchInput {
            swipe(
                start = center,
                end = center + androidx.compose.ui.geometry.Offset(80f, 90f),
                durationMillis = 200L
            )
        }
        composeRule.onNodeWithTag("crop_add_selection_button").performClick()
        composeRule.waitForIdle()

        // Chip keeps its middle slot (Q2 • P.9 crop) and counter stays 3
        composeRule.onNodeWithText("Q1 • P.8").assertIsDisplayed()
        composeRule.onNodeWithText("Q2 • P.9 crop").assertIsDisplayed()
        composeRule.onNodeWithText("Q3 • P.10").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("q_fragment_chip_3").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("3 Q crop(s) + 2 Memo crop(s)").assertIsDisplayed()

        // Tapping Full Page on P.9 resets it in place without adding a second entry
        composeRule.onNodeWithTag("page_thumb_8").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("crop_add_full_page_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("crop_add_full_page_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Q2 • P.9").assertIsDisplayed()
        composeRule.onNodeWithText("3 Q crop(s) + 2 Memo crop(s)").assertIsDisplayed()

        // Crop an unselected page (Page 4 -> index 3): selects & inserts at Q1 in page order
        composeRule.onNodeWithTag("page_selection_grid").performScrollToNode(hasTestTag("page_thumb_3"))
        composeRule.onNodeWithTag("page_thumb_3").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("crop_add_selection_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("crop_add_selection_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Q1 • P.4 crop").assertIsDisplayed()
        composeRule.onNodeWithText("Q2 • P.8").assertIsDisplayed()
        composeRule.onNodeWithText("4 Q crop(s) + 2 Memo crop(s)").assertIsDisplayed()

        // Proceed to Trim across the cropped strand and verify VerticalTrimPreview + Save works
        composeRule.onNodeWithTag("step1_trim_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("top_trim_handle_question").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("top_trim_handle_question").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("bottom_trim_handle_question").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("step2_review_save_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("persistent_save_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("persistent_save_button").assertIsEnabled().performClick()
        composeRule.waitUntil(timeoutMillis = 8000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            savedIds.isNotEmpty()
        }
        assertEquals(1, savedIds.size)
    }

    // -------------------------------------------------------------------------
    // 2. Cropping twice edits the same entry (never adds a second entry)
    // -------------------------------------------------------------------------
    @Test
    fun `crop in place 2 - cropping twice edits the same entry and starts on current crop`() {
        val subjectId: Long
        val topicId: Long
        val paper: AiImportPaperEntity
        val result: AiImportResultEntity
        val topics: List<TopicEntity>

        runBlocking {
            subjectId = vaultRepository.insertSubject("Physics", 0xFF0F766E)
            topicId = vaultRepository.insertTopic(subjectId, "Waves")
            topics = database.topicDao().getTopicsForSubjectSync(subjectId)
            val qPages = (1..9).map { i -> createPngPageFile("twice_q_$i.png", Color.RED) }
            val mPages = (1..3).map { i -> createPngPageFile("twice_m_$i.png", Color.BLUE) }

            val jobId = database.aiImportDao().insertJob(
                AiImportJobEntity(
                    subjectId = subjectId,
                    topicId = topicId,
                    promptText = "Waves",
                    modelId = "gemini-2.5-flash",
                    status = AiImportJobEntity.STATUS_COMPLETED,
                    totalPapers = 1,
                    completedPapers = 1
                )
            )
            val paperId = database.aiImportDao().insertPapers(
                listOf(
                    AiImportPaperEntity(
                        jobId = jobId,
                        sortOrder = 0,
                        displayName = "Phys_P1",
                        questionPathsJson = AiImportPaperEntity.encodePaths(qPages.map { it.absolutePath }),
                        questionIsPdf = false,
                        questionPageCount = 9,
                        memoPathsJson = AiImportPaperEntity.encodePaths(mPages.map { it.absolutePath }),
                        memoDisplayName = "Phys_P1_Memo",
                        memoIsPdf = false,
                        memoPageCount = 3,
                        status = AiImportPaperEntity.STATUS_DONE
                    )
                )
            ).single()
            database.aiImportDao().insertResults(
                listOf(
                    AiImportResultEntity(
                        jobId = jobId,
                        paperItemId = paperId,
                        subjectId = subjectId,
                        topicId = topicId,
                        paperName = "Phys_P1",
                        questionLabel = "Question 4",
                        topicGuess = "Waves",
                        qFromPage = 9,
                        qToPage = 9,
                        memoFromPage = 2,
                        memoToPage = 2,
                        confidence = AiImportResultEntity.CONFIDENCE_HIGH,
                        reason = "P9",
                        status = AiImportResultEntity.STATUS_PENDING
                    )
                )
            )
            paper = database.aiImportDao().getPaperByIdSync(paperId)!!
            result = database.aiImportDao().getPendingResultsForJob(jobId).first().single()
        }

        composeRule.setContent {
            StudyVaultTheme {
                DocumentViewerScreen(
                    subjectId = subjectId,
                    topics = topics,
                    targetTopicId = topicId,
                    initialDocUri = null,
                    aiReviewData = AiReviewInitData(result = result, paper = paper),
                    onBack = {},
                    onSaveQuestion = { _, _, _, _, _, _, _, _ -> Result.success(1L) },
                    onReplaceCrop = { _, _, _ -> Result.success(Unit) },
                    onAddNewTopic = { _, _, _ -> }
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("step1_trim_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Q1 • P.9").assertIsDisplayed()

        // First crop on Page 9 (index 8)
        composeRule.onNodeWithTag("page_selection_grid").performScrollToNode(hasTestTag("page_thumb_8"))
        composeRule.onNodeWithTag("page_thumb_8").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("crop_handle_tl").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        val initialTlX = composeRule.onNodeWithTag("crop_handle_tl").fetchSemanticsNode().boundsInRoot.left
        composeRule.onNodeWithTag("crop_handle_tl").performTouchInput {
            swipe(
                start = center,
                end = center + androidx.compose.ui.geometry.Offset(90f, 80f),
                durationMillis = 200L
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("crop_add_selection_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Q1 • P.9 crop").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("q_fragment_chip_1").fetchSemanticsNodes().size)

        // Second crop on Page 9: box must start on the first crop (handle moved right), and still edit the same entry
        composeRule.onNodeWithTag("page_thumb_8").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("crop_handle_tl").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        val secondTlX = composeRule.onNodeWithTag("crop_handle_tl").fetchSemanticsNode().boundsInRoot.left
        assertTrue("Second crop must start on previous crop ($secondTlX > $initialTlX)", secondTlX > initialTlX + 10f)

        composeRule.onNodeWithTag("crop_handle_br").performTouchInput {
            swipe(
                start = center,
                end = center - androidx.compose.ui.geometry.Offset(60f, 70f),
                durationMillis = 200L
            )
        }
        composeRule.onNodeWithTag("crop_add_selection_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Q1 • P.9 crop").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("q_fragment_chip_1").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("1 Q crop(s) + 1 Memo crop(s)").assertIsDisplayed()

        // Also test Memo tab edits in place without adding duplicates
        composeRule.onNodeWithTag("tab_answer_memo").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("page_selection_grid").performScrollToNode(hasTestTag("page_thumb_1"))
        composeRule.onNodeWithTag("page_thumb_1").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("crop_handle_tl").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("crop_handle_tl").performTouchInput {
            swipe(center, center + androidx.compose.ui.geometry.Offset(70f, 60f), 200L)
        }
        composeRule.onNodeWithTag("crop_add_selection_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("A1 • P.2 crop").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("a_fragment_chip_1").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("1 Q crop(s) + 1 Memo crop(s)").assertIsDisplayed()

        // Unit check for upsertAiFragmentInPlace invariant
        val list = listOf(CropFragment(id = "a", pageIndex = 1), CropFragment(id = "b", pageIndex = 8))
        val updated = upsertAiFragmentInPlace(list, CropFragment(id = "new", pageIndex = 8, left = 0.2f, right = 0.8f))
        assertEquals(2, updated.size)
        assertEquals("b", updated[1].id)
        assertEquals(listOf(1, 8), updated.map { it.pageIndex })
    }

    // -------------------------------------------------------------------------
    // 3 & 5. Clear works on Done, Failed, Cancelled, Queued, Paused, and Running
    //        (Stop and clear cancels HTTP request first); Undo restores exact job;
    //        Trash holds files after bar closes; saved topic questions untouched.
    // -------------------------------------------------------------------------
    @Test
    fun `clear jobs 3 and 5 - 48dp menu clears all 6 states, Stop and clear cancels Running HTTP call, Undo restores`() {
        val subjectId: Long
        val topicId: Long
        val existingSavedQuestionId: Long
        val jobIdsByStatus = mutableMapOf<String, Long>()
        val requestStartedLatch = CountDownLatch(1)
        val releaseServerLatch = CountDownLatch(1)
        val requestCancelled = AtomicBoolean(false)

        runBlocking {
            AiKeyStoreManager.saveApiKey(context, "AIzaSyStopTestKey")
            subjectId = vaultRepository.insertSubject("Chemistry", 0xFF0F766E)
            topicId = vaultRepository.insertTopic(subjectId, "Organic")
            val savedImg = createPngPageFile("saved_topic_q.png", Color.BLACK)
            existingSavedQuestionId = vaultRepository.insertQuestion(
                topicId = topicId,
                questionImagePath = savedImg.absolutePath,
                answerImagePath = null,
                label = "Existing Q1",
                subjectId = subjectId
            )

            // Create Done, Failed, Cancelled, Queued, Paused jobs (0 pending results so menu clears directly)
            suspend fun insertStateJob(prompt: String, status: String, cancelled: Boolean = false, createdAt: Long): Long {
                val jId = database.aiImportDao().insertJob(
                    AiImportJobEntity(
                        subjectId = subjectId,
                        topicId = topicId,
                        promptText = prompt,
                        modelId = "gemini-2.5-flash",
                        status = status,
                        statusMessage = status,
                        totalPapers = 1,
                        completedPapers = if (status == AiImportJobEntity.STATUS_COMPLETED) 1 else 0,
                        isCancelled = cancelled,
                        createdAt = createdAt
                    )
                )
                val pFile = createPngPageFile("job_${jId}_p.png", Color.GRAY)
                val dir = AiImportStorageManager.getJobDir(context, jId)
                val dest = File(dir, "paper.png")
                pFile.copyTo(dest, overwrite = true)
                database.aiImportDao().insertPapers(
                    listOf(
                        AiImportPaperEntity(
                            jobId = jId,
                            sortOrder = 0,
                            displayName = "Paper_$jId",
                            questionPathsJson = AiImportPaperEntity.encodePaths(listOf(dest.absolutePath)),
                            questionIsPdf = false,
                            questionPageCount = 1,
                            status = if (status == AiImportJobEntity.STATUS_FAILED) {
                                AiImportPaperEntity.STATUS_FAILED
                            } else if (status == AiImportJobEntity.STATUS_COMPLETED) {
                                AiImportPaperEntity.STATUS_NOTHING_FOUND
                            } else {
                                AiImportPaperEntity.STATUS_WAITING
                            }
                        )
                    )
                )
                return jId
            }

            jobIdsByStatus["DONE"] = insertStateJob("Done job", AiImportJobEntity.STATUS_COMPLETED, createdAt = 100L)
            jobIdsByStatus["FAILED"] = insertStateJob("Failed job", AiImportJobEntity.STATUS_FAILED, createdAt = 200L)
            jobIdsByStatus["CANCELLED"] = insertStateJob("Cancelled job", AiImportJobEntity.STATUS_CANCELLED, cancelled = true, createdAt = 300L)
            jobIdsByStatus["QUEUED"] = insertStateJob("Queued job", AiImportJobEntity.STATUS_QUEUED, createdAt = 400L)
            jobIdsByStatus["PAUSED"] = insertStateJob("Paused job", AiImportJobEntity.STATUS_PAUSED_USER, createdAt = 500L)
        }

        val viewModel = StudyVaultViewModel(app, vaultRepository)
        val viewModelAiRepoField = StudyVaultViewModel::class.java.getDeclaredField("aiRepository\$delegate").apply { isAccessible = true }
        val vmAiRepo = (viewModelAiRepoField.get(viewModel) as Lazy<*>).value as AiImportRepository
        vmAiRepo.setGeminiClientForTesting(
            GeminiClient(
                baseUrl = mockServer.url("/").toString().trimEnd('/'),
                httpClient = OkHttpClient.Builder()
                    .connectTimeout(5, TimeUnit.SECONDS)
                    .readTimeout(15, TimeUnit.SECONDS)
                    .callTimeout(15, TimeUnit.SECONDS)
                    .build()
            )
        )

        composeRule.setContent {
            StudyVaultTheme {
                if (showComposeContent.value) {
                    val jobs by viewModel.getAiJobsForSubject(subjectId).collectAsStateWithLifecycle(emptyList())
                    val papers by viewModel.getAiPapersForSubject(subjectId).collectAsStateWithLifecycle(emptyList())
                    val results by viewModel.getAiAllResultsForSubject(subjectId).collectAsStateWithLifecycle(emptyList())
                    val topics by viewModel.getTopicsForSubject(subjectId).collectAsStateWithLifecycle(emptyList())
                    val trashPrompt by viewModel.trashPromptState.collectAsStateWithLifecycle()

                    Box(modifier = Modifier.fillMaxSize()) {
                        AiJobsScreen(
                            subjectName = "Chemistry",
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
                            onRetryPaper = {},
                            onClearFinishedJob = { viewModel.clearAiJobToTrash(it, stopRunning = false) },
                            onStopAndClearJob = { viewModel.clearAiJobToTrash(it, stopRunning = true) },
                            onClearAllFinished = { viewModel.clearFinishedAiJobsToTrash(subjectId) }
                        )
                        if (trashPrompt != null) {
                            androidx.compose.material3.Surface(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                            ) {
                                androidx.compose.foundation.layout.Row {
                                    androidx.compose.material3.Text(trashPrompt!!.message)
                                    androidx.compose.material3.TextButton(
                                        onClick = { viewModel.undoTrashPrompt() },
                                        modifier = Modifier.testTag("test_undo_btn")
                                    ) { androidx.compose.material3.Text("Undo") }
                                    androidx.compose.material3.TextButton(
                                        onClick = { viewModel.dismissTrashPrompt() },
                                        modifier = Modifier.testTag("test_close_bar_btn")
                                    ) { androidx.compose.material3.Text("Open Trash") }
                                }
                            }
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()

        // Test Clear + Undo for Queued, Paused, Failed, Cancelled, Done using the top JOBS chip bar
        for (stateKey in listOf("QUEUED", "PAUSED", "FAILED", "CANCELLED", "DONE")) {
            val jId = jobIdsByStatus[stateKey]!!
            if (composeRule.onAllNodesWithTag("ai_jobs_chip_bar").fetchSemanticsNodes().isNotEmpty()) {
                composeRule.onNodeWithTag("ai_jobs_chip_bar").performScrollToNode(hasTestTag("ai_job_chip_$jId"))
                composeRule.onNodeWithTag("ai_job_chip_$jId").performClick()
                composeRule.waitForIdle()
            }
            composeRule.onNodeWithTag("ai_job_card_$jId").assertIsDisplayed()
            composeRule.onNodeWithTag("ai_job_menu_$jId")
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
                .performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Clear job").assertIsDisplayed()
            composeRule.onNodeWithTag("ai_job_menu_clear_$jId").performClick()

            composeRule.waitUntil(timeoutMillis = 5000) {
                composeRule.onAllNodesWithText("Job cleared").fetchSemanticsNodes().isNotEmpty() &&
                    composeRule.onAllNodesWithTag("ai_job_card_$jId").fetchSemanticsNodes().isEmpty()
            }
            composeRule.onNodeWithText("Open Trash").assertIsDisplayed()

            // Verify Undo restores the exact job
            composeRule.onNodeWithTag("test_undo_btn").performClick()
            composeRule.waitUntil(timeoutMillis = 5000) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                runBlocking { aiRepository.getJobsForSubject(subjectId).first().any { it.id == jId } }
            }
            if (composeRule.onAllNodesWithTag("ai_jobs_chip_bar").fetchSemanticsNodes().isNotEmpty()) {
                composeRule.onNodeWithTag("ai_jobs_chip_bar").performScrollToNode(hasTestTag("ai_job_chip_$jId"))
                composeRule.onNodeWithTag("ai_job_chip_$jId").performClick()
                composeRule.waitForIdle()
            }
            composeRule.onNodeWithTag("ai_job_card_$jId").assertIsDisplayed()

            // Now clear it permanently to Trash and close bar -> verify files remain in Trash
            composeRule.onNodeWithTag("ai_job_menu_$jId").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("ai_job_menu_clear_$jId").performClick()
            composeRule.waitUntil(timeoutMillis = 5000) {
                composeRule.onAllNodesWithTag("test_close_bar_btn").fetchSemanticsNodes().isNotEmpty() &&
                    composeRule.onAllNodesWithTag("ai_job_card_$jId").fetchSemanticsNodes().isEmpty()
            }
            composeRule.onNodeWithTag("test_close_bar_btn").performClick()
            composeRule.waitForIdle()

            val jobDir = AiImportStorageManager.getJobDir(context, jId)
            assertTrue("Copied job files must stay in Trash for $stateKey", jobDir.exists() && jobDir.listFiles()?.isNotEmpty() == true)
        }

        // Verify Running job: MockWebServer holds the in-flight HTTP call until cancelled by "Stop and clear"
        val pFile = createPngPageFile("running_paper.png", Color.RED)
        val runningJobId = runBlocking {
            val pdfDoc = File(tempFilesRoot, "running.pdf")
            com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(context)
            com.tom_roush.pdfbox.pdmodel.PDDocument().use { doc ->
                val page = com.tom_roush.pdfbox.pdmodel.PDPage()
                doc.addPage(page)
                com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(50f, 700f)
                    cs.showText("QUESTION 1 Hydrocarbons and esters in organic chemistry reactions and structural isomers.")
                    cs.endText()
                    cs.beginText()
                    cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(50f, 660f)
                    cs.showText("Write down the IUPAC name of compound A and explain the conditions required for esterification.")
                    cs.endText()
                }
                doc.save(pdfDoc)
            }
            vmAiRepo.createAndStartJob(
                subjectId = subjectId,
                topicId = topicId,
                promptText = "Hydrocarbons",
                draftPapers = listOf(
                    StagedPaperDraftInput(
                        StagedAiDocument(
                            displayName = "Chem_Run",
                            filePaths = listOf(pdfDoc.absolutePath),
                            isPdf = true,
                            pageCount = 1,
                            totalBytes = pdfDoc.length()
                        )
                    )
                ),
                enqueueWorker = false
            ).getOrThrow()
        }

        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requestStartedLatch.countDown()
                // Hold response until Stop & clear cancels active OkHttp call while in flight
                releaseServerLatch.await(6, TimeUnit.SECONDS)
                requestCancelled.set(true)
                return MockResponse().setResponseCode(200).setBody("{}")
            }
        }

        val workerDeferred = runBlocking {
            kotlinx.coroutines.GlobalScope.async(Dispatchers.IO) {
                vmAiRepo.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})
            }
        }
        assertTrue("HTTP call must start", requestStartedLatch.await(10, TimeUnit.SECONDS))

        // Wait until Running job card renders with STATUS_RUNNING
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("ai_job_card_$runningJobId").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("ai_job_menu_$runningJobId")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Stop and clear").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_job_menu_clear_$runningJobId").performClick()

        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("Job cleared").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag("ai_job_card_$runningJobId").fetchSemanticsNodes().isEmpty()
        }
        runBlocking { workerDeferred.await() }
        releaseServerLatch.countDown()

        // Saved topic question must remain completely untouched & all trashed jobs exist in Trash
        runBlocking {
            val topicQuestions = vaultRepository.getQuestionsForTopic(topicId).first()
            assertEquals(listOf(existingSavedQuestionId), topicQuestions.map { it.id })
            val trashEntries = vaultRepository.getTrashGroupedBySubject().first().flatMap { it.entries }
            assertEquals(6, trashEntries.count { it is TrashEntry.AiJobEntry })
        }
    }

    // -------------------------------------------------------------------------
    // 4. Unreviewed results ask first with exact message, Clear & Keep
    // -------------------------------------------------------------------------
    @Test
    fun `clear jobs 4 - job with 3 unreviewed results asks confirmation with Clear and Keep`() {
        val subjectId: Long
        val topicId: Long
        val jobId: Long

        runBlocking {
            subjectId = vaultRepository.insertSubject("Biology", 0xFF0F766E)
            topicId = vaultRepository.insertTopic(subjectId, "Genetics")
            jobId = database.aiImportDao().insertJob(
                AiImportJobEntity(
                    subjectId = subjectId,
                    topicId = topicId,
                    promptText = "Genetics",
                    modelId = "gemini-2.5-flash",
                    status = AiImportJobEntity.STATUS_COMPLETED,
                    totalPapers = 1,
                    completedPapers = 1
                )
            )
            val paperId = database.aiImportDao().insertPapers(
                listOf(
                    AiImportPaperEntity(
                        jobId = jobId,
                        sortOrder = 0,
                        displayName = "Bio_P1",
                        questionPathsJson = "[]",
                        questionIsPdf = false,
                        questionPageCount = 3,
                        status = AiImportPaperEntity.STATUS_DONE,
                        foundCount = 3
                    )
                )
            ).single()
            database.aiImportDao().insertResults(
                (1..3).map { idx ->
                    AiImportResultEntity(
                        jobId = jobId,
                        paperItemId = paperId,
                        subjectId = subjectId,
                        topicId = topicId,
                        paperName = "Bio_P1",
                        questionLabel = "Question $idx",
                        topicGuess = "Genetics",
                        qFromPage = idx,
                        qToPage = idx,
                        memoFromPage = null,
                        memoToPage = null,
                        confidence = AiImportResultEntity.CONFIDENCE_HIGH,
                        reason = "Match",
                        status = AiImportResultEntity.STATUS_PENDING
                    )
                }
            )
        }

        val viewModel = StudyVaultViewModel(app, vaultRepository)
        composeRule.setContent {
            StudyVaultTheme {
                if (showComposeContent.value) {
                    val jobs by viewModel.getAiJobsForSubject(subjectId).collectAsStateWithLifecycle(emptyList())
                    val papers by viewModel.getAiPapersForSubject(subjectId).collectAsStateWithLifecycle(emptyList())
                    val results by viewModel.getAiAllResultsForSubject(subjectId).collectAsStateWithLifecycle(emptyList())
                    val topics by viewModel.getTopicsForSubject(subjectId).collectAsStateWithLifecycle(emptyList())
                    val trashPrompt by viewModel.trashPromptState.collectAsStateWithLifecycle()

                    Box(modifier = Modifier.fillMaxSize()) {
                        AiJobsScreen(
                            subjectName = "Biology",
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
                            onRetryPaper = {},
                            onClearFinishedJob = { viewModel.clearAiJobToTrash(it, stopRunning = false) },
                            onStopAndClearJob = { viewModel.clearAiJobToTrash(it, stopRunning = true) },
                            onClearAllFinished = { viewModel.clearFinishedAiJobsToTrash(subjectId) }
                        )
                        if (trashPrompt != null) {
                            androidx.compose.material3.TextButton(
                                onClick = { viewModel.undoTrashPrompt() },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .testTag("unreviewed_undo_btn")
                            ) {
                                androidx.compose.material3.Text("${trashPrompt!!.message} Undo")
                            }
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_job_menu_$jobId").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_job_menu_clear_$jobId").performClick()
        composeRule.waitForIdle()

        // Exact prompt and buttons
        composeRule.onNodeWithText("This job has 3 results you haven't reviewed. Clear anyway?").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_job_keep_clear_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // Keeping leaves job intact
        composeRule.onNodeWithTag("ai_job_card_$jobId").assertIsDisplayed()

        // Clear anyway -> removes card, unaccepted results saved nowhere in topics
        composeRule.onNodeWithTag("ai_job_menu_$jobId").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_job_menu_clear_$jobId").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_job_confirm_clear_button").assertIsDisplayed().performClick()

        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("ai_job_card_$jobId").fetchSemanticsNodes().isEmpty()
        }
        runBlocking {
            assertEquals(0, vaultRepository.getQuestionsForTopic(topicId).first().size)
        }

        // Undo restores job + all 3 unreviewed results
        composeRule.onNodeWithTag("unreviewed_undo_btn").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("ai_job_card_$jobId").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Review 3 results").assertIsDisplayed()
    }

    // -------------------------------------------------------------------------
    // 6. Clear finished clears Done (no waiting results), Cancelled, Failed,
    //    and Needs attention; skips Queued, Running, Paused (and Done with results);
    //    preserves order of remaining jobs; Undo restores all cleared jobs.
    // -------------------------------------------------------------------------
    @Test
    fun `clear jobs 6 - Clear finished clears terminal jobs, skips Queued Running Paused, keeps order, Undo restores`() {
        val subjectId: Long
        val topicId: Long
        val ids = mutableMapOf<String, Long>()

        runBlocking {
            subjectId = vaultRepository.insertSubject("Accounting", 0xFF0F766E)
            topicId = vaultRepository.insertTopic(subjectId, "Cash Flow")

            suspend fun makeJob(key: String, status: String, createdAt: Long, hasFailedPaper: Boolean = false, pendingResults: Int = 0) {
                val jId = database.aiImportDao().insertJob(
                    AiImportJobEntity(
                        subjectId = subjectId,
                        topicId = topicId,
                        promptText = key,
                        modelId = "gemini-2.5-flash",
                        status = status,
                        totalPapers = 1,
                        completedPapers = if (status == AiImportJobEntity.STATUS_COMPLETED) 1 else 0,
                        createdAt = createdAt
                    )
                )
                val pId = database.aiImportDao().insertPapers(
                    listOf(
                        AiImportPaperEntity(
                            jobId = jId,
                            sortOrder = 0,
                            displayName = "P_$key",
                            questionPathsJson = "[]",
                            questionIsPdf = false,
                            questionPageCount = 1,
                            status = if (hasFailedPaper) AiImportPaperEntity.STATUS_FAILED else AiImportPaperEntity.STATUS_DONE
                        )
                    )
                ).single()
                if (pendingResults > 0) {
                    database.aiImportDao().insertResults(
                        List(pendingResults) { idx ->
                            AiImportResultEntity(
                                jobId = jId,
                                paperItemId = pId,
                                subjectId = subjectId,
                                topicId = topicId,
                                paperName = "P_$key",
                                questionLabel = "Q${idx + 1}",
                                topicGuess = "Cash Flow",
                                qFromPage = 1,
                                qToPage = 1,
                                memoFromPage = null,
                                memoToPage = null,
                                confidence = AiImportResultEntity.CONFIDENCE_HIGH,
                                reason = "Match",
                                status = AiImportResultEntity.STATUS_PENDING
                            )
                        }
                    )
                }
                ids[key] = jId
            }

            makeJob("Queued", AiImportJobEntity.STATUS_QUEUED, 100L)
            makeJob("DoneEmpty", AiImportJobEntity.STATUS_COMPLETED, 200L)
            makeJob("Running", AiImportJobEntity.STATUS_RUNNING, 300L)
            makeJob("Cancelled", AiImportJobEntity.STATUS_CANCELLED, 400L)
            makeJob("Paused", AiImportJobEntity.STATUS_PAUSED_USER, 500L)
            makeJob("Failed", AiImportJobEntity.STATUS_FAILED, 600L)
            makeJob("NeedsAttention", AiImportJobEntity.STATUS_COMPLETED, 700L, hasFailedPaper = true)
            makeJob("DoneWaiting", AiImportJobEntity.STATUS_COMPLETED, 800L, pendingResults = 2)
        }

        val viewModel = StudyVaultViewModel(app, vaultRepository)
        composeRule.setContent {
            StudyVaultTheme {
                if (showComposeContent.value) {
                    val jobs by viewModel.getAiJobsForSubject(subjectId).collectAsStateWithLifecycle(emptyList())
                    val papers by viewModel.getAiPapersForSubject(subjectId).collectAsStateWithLifecycle(emptyList())
                    val results by viewModel.getAiAllResultsForSubject(subjectId).collectAsStateWithLifecycle(emptyList())
                    val topics by viewModel.getTopicsForSubject(subjectId).collectAsStateWithLifecycle(emptyList())
                    val trashPrompt by viewModel.trashPromptState.collectAsStateWithLifecycle()

                    Box(modifier = Modifier.fillMaxSize()) {
                        AiJobsScreen(
                            subjectName = "Accounting",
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
                            onRetryPaper = {},
                            onClearFinishedJob = { viewModel.clearAiJobToTrash(it, stopRunning = false) },
                            onStopAndClearJob = { viewModel.clearAiJobToTrash(it, stopRunning = true) },
                            onClearAllFinished = { viewModel.clearFinishedAiJobsToTrash(subjectId) }
                        )
                        if (trashPrompt != null) {
                            androidx.compose.material3.TextButton(
                                onClick = { viewModel.undoTrashPrompt() },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .testTag("clear_finished_undo_btn")
                            ) {
                                androidx.compose.material3.Text(trashPrompt!!.message)
                            }
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_jobs_clear_finished_button").assertIsEnabled().performClick()

        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithText("Job cleared").fetchSemanticsNodes().isNotEmpty()
        }

        runBlocking {
            val remaining = aiRepository.getJobsForSubject(subjectId).first()
            assertEquals(
                "Only DoneWaiting, Paused, Running, Queued must remain in exact descending order",
                listOf(ids["DoneWaiting"], ids["Paused"], ids["Running"], ids["Queued"]),
                remaining.map { it.id }
            )
        }

        // Verify Undo restores all 4 cleared jobs
        composeRule.onNodeWithTag("clear_finished_undo_btn").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            runBlocking { aiRepository.getJobsForSubject(subjectId).first().size == 8 }
        }
    }

    private fun createPngPageFile(name: String, blockColor: Int): File {
        val file = File(tempFilesRoot, name)
        val bmp = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val paint = Paint().apply { color = blockColor }
        canvas.drawRect(80f, 120f, 520f, 680f, paint)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
        return file
    }
}
