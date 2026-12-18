package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToString
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.AiImportRepository
import com.example.data.ai.AiImportStorageManager
import com.example.data.ai.AiKeyStoreManager
import com.example.data.ai.AiSettingsState
import com.example.data.ai.StagedAiDocument
import com.example.data.ai.StagedPaperDraftInput
import com.example.data.local.AppDatabase
import com.example.data.local.entity.AiImportJobEntity
import com.example.data.local.entity.AiImportPaperEntity
import com.example.data.local.entity.AiImportResultEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.repository.StudyVaultRepository
import com.example.data.repository.SubjectStudyMeta
import com.example.ui.components.AiImportSettingsCard
import com.example.ui.components.AiKeyTestUiState
import com.example.ui.screens.AiImportFlowScreen
import com.example.ui.screens.AiImportInboxScreen
import com.example.ui.screens.AiReviewInitData
import com.example.ui.screens.DocumentViewerScreen
import com.example.ui.screens.SubjectHomeScreen
import com.example.ui.theme.StudyVaultTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AiImportCutUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var vaultRepository: StudyVaultRepository
    private lateinit var aiRepository: AiImportRepository
    private lateinit var tempFilesRoot: File

    @Before
    fun setup() {
        AppDatabase.closeAndResetInstance()
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        vaultRepository = StudyVaultRepository(database)
        aiRepository = AiImportRepository(context, database, vaultRepository)
        tempFilesRoot = File(context.cacheDir, "ai_cut_ui_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        database.close()
        AppDatabase.closeAndResetInstance()
        tempFilesRoot.deleteRecursively()
        AiImportStorageManager.getRootDir(context).deleteRecursively()
    }

    // -------------------------------------------------------------------------
    // SPEC TEST (9): Review opens Select pages (ticked), then Trim (at cut or
    // full height when Whole pages), then Review and save (saving accepts result).
    // Back returns to inbox with nothing changed. Same 3 steps work for memo.
    // -------------------------------------------------------------------------
    @Test
    fun `spec 9 - Inbox Memo tab and Review 3 prefilled steps Back discards and Save accepts`() {
        val subjectId: Long
        val topicId: Long
        val paper: AiImportPaperEntity
        val result: AiImportResultEntity
        val topics: List<TopicEntity>

        runBlocking {
            subjectId = vaultRepository.insertSubject("Physics", 0xFF0F766E)
            topicId = vaultRepository.insertTopic(subjectId, "Dynamics")
            topics = database.topicDao().getTopicsForSubjectSync(subjectId)

            val qPages = (1..3).map { i -> createPngPageFile("rev_q_$i.png", Color.GREEN) }
            val mPages = (1..2).map { i -> createPngPageFile("rev_m_$i.png", Color.BLUE) }
            val qPreview = createPngPageFile("rev_preview_q.png", Color.GREEN)
            val mPreview = createPngPageFile("rev_preview_m.png", Color.BLUE)

            val jobId = database.aiImportDao().insertJob(
                AiImportJobEntity(
                    subjectId = jobSubjectId(subjectId),
                    topicId = topicId,
                    promptText = "Question 2",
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
                        displayName = "Nov_2024_P1",
                        questionPathsJson = AiImportPaperEntity.encodePaths(qPages.map { it.absolutePath }),
                        questionIsPdf = false,
                        questionPageCount = 3,
                        memoPathsJson = AiImportPaperEntity.encodePaths(mPages.map { it.absolutePath }),
                        memoDisplayName = "Nov_2024_P1_Memo",
                        memoIsPdf = false,
                        memoPageCount = 2,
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
                        paperName = "Nov_2024_P1",
                        questionLabel = "Question 2",
                        topicGuess = "Dynamics",
                        qFromPage = 1,
                        qToPage = 2,
                        memoFromPage = 1,
                        memoToPage = 1,
                        confidence = AiImportResultEntity.CONFIDENCE_HIGH,
                        reason = "Spans pages 1-2",
                        needsCheck = false,
                        checkMessage = null,
                        status = AiImportResultEntity.STATUS_PENDING,
                        trimTop = 0.25f,
                        trimBottom = 0.85f,
                        memoTrimTop = 0.15f,
                        memoTrimBottom = 0.70f,
                        qStartYFraction = 0.25f,
                        qEndYFraction = 0.85f,
                        memoStartYFraction = 0.15f,
                        memoEndYFraction = 0.70f,
                        hasPageError = false,
                        isCutUncertain = false,
                        qCutPreviewPath = qPreview.absolutePath,
                        memoCutPreviewPath = mPreview.absolutePath,
                        qStartLineId = "p1-l2",
                        qNextLineId = "p2-l5",
                        memoStartLineId = "p1-l1",
                        memoNextLineId = "p1-l4",
                        isWholePages = false
                    )
                )
            )

            paper = database.aiImportDao().getPaperByIdSync(paperId)!!
            result = database.aiImportDao().getPendingResultsForSubject(subjectId).first().single()
        }

        // Part A: Verify Inbox row displays paper name, label, guessed topic, Question/Memo tabs, Review & Accept buttons
        var reviewClickedFor: AiImportResultEntity? = null
        val showInbox = mutableStateOf(true)
        var backCalls = 0
        val savedIds = mutableStateListOf<Long>()

        composeRule.setContent {
            StudyVaultTheme {
                if (showInbox.value) {
                    AiImportInboxScreen(
                        subjectName = "Physics",
                        pendingResults = listOf(result),
                        dismissedResults = emptyList(),
                        papersById = mapOf(paper.id to paper),
                        onBack = {},
                        onAcceptResult = { _, _, _ -> },
                        onAcceptAllHighConfidence = {},
                        onReviewResult = { item ->
                            reviewClickedFor = item
                            showInbox.value = false
                        },
                        onDismissResult = {},
                        onRestoreResult = {},
                        onDeleteDismissedForever = {},
                        onClearAllDismissed = {}
                    )
                } else {
                    DocumentViewerScreen(
                        subjectId = subjectId,
                        topics = topics,
                        targetTopicId = topicId,
                        initialDocUri = null,
                        aiReviewData = AiReviewInitData(result = result, paper = paper),
                        onAiReviewAccepted = { resId, qId ->
                            aiRepository.markResultAcceptedFromManualReview(resId, qId)
                        },
                        onBack = { backCalls++ },
                        onSaveQuestion = { sId, tId, qCropPath, aCropPath, label, marks, paperYear, paperType ->
                            runCatching {
                                val qId = vaultRepository.insertQuestion(
                                    topicId = tId,
                                    questionImagePath = qCropPath,
                                    answerImagePath = aCropPath,
                                    label = label,
                                    subjectId = sId,
                                    marks = marks,
                                    paperYear = paperYear,
                                    paperType = paperType
                                )
                                savedIds.add(qId)
                                qId
                            }
                        },
                        onReplaceCrop = { _, _, _ -> Result.success(Unit) },
                        onAddNewTopic = { _, _, _ -> }
                    )
                }
            }
        }

        composeRule.onNodeWithText("Nov_2024_P1").assertIsDisplayed()
        composeRule.onNodeWithText("Question 2 · pages 1 to 2").assertIsDisplayed()
        composeRule.onNodeWithText("Topic: Dynamics").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_row_tab_question_${result.id}").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("ai_row_tab_memo_${result.id}").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithContentDescription("Cut memo preview").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("ai_row_accept_${result.id}").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("ai_row_review_${result.id}").performScrollTo().assertIsDisplayed().performClick()

        composeRule.waitForIdle()
        assertNotNull(reviewClickedFor)

        // Part B: Verify Step 1 (Select pages) is open with pages 1..2 ticked and Back preserves Inbox unchanged
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("step1_trim_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("page_selection_grid").performScrollToNode(hasTestTag("quick_add_page_0"))
        composeRule.onNodeWithTag("quick_add_page_0").assertIsDisplayed()
        composeRule.onNodeWithTag("page_selection_grid").performScrollToNode(hasTestTag("quick_add_page_1"))
        composeRule.onNodeWithTag("quick_add_page_1").assertIsDisplayed()
        composeRule.onNodeWithTag("doc_viewer_back_button").performClick()
        assertEquals(1, backCalls)
        runBlocking {
            assertEquals(1, database.aiImportDao().getPendingResultsForSubject(subjectId).first().size)
            assertEquals(0, vaultRepository.getQuestionsForTopic(topicId).first().size)
        }

        // Part C: Advance to Step 2 (Trim) -> top & bottom trim handles + Memo tab already visible
        composeRule.onNodeWithTag("step1_trim_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("top_trim_handle_question").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("ai_review_trim_step").assertExists()
        composeRule.onNodeWithTag("top_trim_handle_question").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("bottom_trim_handle_question").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("trim_tab_memo").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("top_trim_handle_answer").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("top_trim_handle_answer").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("bottom_trim_handle_answer").performScrollTo().assertIsDisplayed()

        // Part D: Advance to Step 3 (Review & Save) and Save -> accepts AI result and returns via onBack
        composeRule.onNodeWithTag("step2_review_save_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5000) {
            composeRule.onAllNodesWithTag("persistent_save_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("review_save_scroll").assertIsDisplayed()
        composeRule.onNodeWithTag("persistent_save_button").assertIsEnabled().performClick()

        composeRule.waitUntil(timeoutMillis = 8000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            savedIds.isNotEmpty() && backCalls >= 2
        }

        runBlocking {
            val savedQuestions = vaultRepository.getQuestionsForTopic(topicId).first()
            assertEquals(1, savedQuestions.size)
            assertTrue(File(savedQuestions.single().questionImagePath!!).exists())
            assertTrue(File(savedQuestions.single().answerImagePath!!).exists())

            val remainingPending = database.aiImportDao().getPendingResultsForSubject(subjectId).first()
            assertEquals("Saving in Step 3 must accept and remove the result from Inbox", 0, remainingPending.size)
            val updatedEntity = database.aiImportDao().getResultByIdSync(result.id)!!
            assertEquals(AiImportResultEntity.STATUS_ACCEPTED, updatedEntity.status)
            assertEquals(savedQuestions.single().id, updatedEntity.savedQuestionId)
        }
    }

    // -------------------------------------------------------------------------
    // SPEC TEST (3 UI): Settings switch "Cut questions automatically" + exact
    // privacy text + Inbox "Whole pages" badge when switch was OFF.
    // -------------------------------------------------------------------------
    @Test
    fun `spec 3 UI - settings switch default ON, exact privacy text, and Whole pages badge in inbox`() {
        var toggledTo: Boolean? = null
        val wholePagesResult = AiImportResultEntity(
            id = 42L,
            jobId = 1L,
            paperItemId = 1L,
            subjectId = 1L,
            topicId = 1L,
            paperName = "Physics_Nov_2023",
            questionLabel = "Question 4",
            topicGuess = "Momentum",
            qFromPage = 4,
            qToPage = 5,
            memoFromPage = null,
            memoToPage = null,
            confidence = AiImportResultEntity.CONFIDENCE_HIGH,
            reason = "Whole pages preserved",
            needsCheck = false,
            checkMessage = null,
            status = AiImportResultEntity.STATUS_PENDING,
            trimTop = 0f,
            trimBottom = 1f,
            isWholePages = true
        )

        val showSettings = mutableStateOf(true)
        composeRule.setContent {
            StudyVaultTheme {
                if (showSettings.value) {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        AiImportSettingsCard(
                            aiSettings = AiSettingsState(
                                hasApiKey = false,
                                cutQuestionsAutomatically = true
                            ),
                            initialKeyText = "",
                            keyTestState = AiKeyTestUiState.Idle,
                            onSaveKey = {},
                            onTestKey = {},
                            onSelectModel = {},
                            onToggleWifiOnly = {},
                            onToggleCutAutomatically = { toggledTo = it },
                            onRemoveKey = {},
                            onDismissModelSwitchedNotice = {}
                        )
                    }
                } else {
                    AiImportInboxScreen(
                        subjectName = "Physics",
                        pendingResults = listOf(wholePagesResult),
                        dismissedResults = emptyList(),
                        papersById = emptyMap(),
                        onBack = {},
                        onAcceptResult = { _, _, _ -> },
                        onAcceptAllHighConfidence = {},
                        onReviewResult = {},
                        onDismissResult = {},
                        onRestoreResult = {},
                        onDeleteDismissedForever = {},
                        onClearAllDismissed = {}
                    )
                }
            }
        }

        composeRule.onNodeWithText("Cut questions automatically").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(
            "On: cut to the exact question. Off: whole pages, you trim."
        ).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("ai_cut_automatically_switch").assertIsOn().performClick()
        assertEquals(false, toggledTo)

        composeRule.onNodeWithText(
            AiKeyStoreManager.PRIVACY_NOTICE_TEXT
        ).performScrollTo().assertIsDisplayed()

        // Switch view to Inbox and verify "Whole pages" tag is displayed
        showSettings.value = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_row_whole_pages_42").assertIsDisplayed()
        composeRule.onNodeWithText("Whole pages").assertIsDisplayed()
    }

    // -------------------------------------------------------------------------
    // SPEC TEST (10) + Multi-Job Requirements (1), (3), (8):
    // - One "Import with AI" card and one inbox remain.
    // - AI jobs row on Subject Home is hidden when empty, shown with badge when active/waiting.
    // - Flow ends with "Generate", returns to Subject Home with "Added to AI jobs" bar + "Open".
    // - Multiple generated jobs appear as full-width newest-first cards on AI jobs screen.
    // -------------------------------------------------------------------------
    @Test
    fun `spec 10 and reqs 1 3 8 - one Import with AI card, hidden AI jobs row when empty, Generate and multiple job cards`() {
        val showAiJobsRow = mutableStateOf(false)
        val showAddedBanner = mutableStateOf(false)
        val pendingCount = mutableStateOf(0)
        val currentUiScreen = mutableStateOf("subject") // "subject", "flow", "jobs", "inbox"

        val topic = TopicEntity(id = 10L, subjectId = 1L, name = "Calculus", color = 0xFF0F766EL)
        val jobsState = mutableStateListOf<AiImportJobEntity>()
        val resultsState = mutableStateListOf<AiImportResultEntity>()
        val openedJobId = mutableStateOf<Long?>(null)

        composeRule.setContent {
            StudyVaultTheme {
                when (currentUiScreen.value) {
                    "subject" -> SubjectHomeScreen(
                        subject = SubjectEntity(id = 1L, name = "Mathematics", color = 0xFF0F766EL),
                        studyMeta = SubjectStudyMeta(topicCount = 1, questionCount = 5),
                        onBack = {},
                        onNavigateToPractice = {},
                        onNavigateToNotes = {},
                        onNavigateToFavourites = {},
                        onNavigateToImportPaper = {},
                        hasAiApiKey = true,
                        pendingAiInboxCount = pendingCount.value,
                        showAiJobsRow = showAiJobsRow.value,
                        showAddedToAiJobsBanner = showAddedBanner.value,
                        onDismissAddedToAiJobsBanner = { showAddedBanner.value = false },
                        onNavigateToAiImport = { currentUiScreen.value = "flow" },
                        onNavigateToAiJobs = { currentUiScreen.value = "jobs" }
                    )
                    "flow" -> AiImportFlowScreen(
                        subjectId = 1L,
                        subject = SubjectEntity(id = 1L, name = "Mathematics", color = 0xFF0F766EL),
                        topics = listOf(topic),
                        initialTopicId = 10L,
                        aiSettings = AiSettingsState(
                            hasApiKey = true,
                            selectedModelId = "gemini-2.5-flash",
                            consentAccepted = true,
                            notificationPermissionAsked = true
                        ),
                        onBack = { currentUiScreen.value = "subject" },
                        onAddNewTopic = { _, _, _ -> },
                        onAcceptPrivacyConsent = {},
                        onStartJob = { _, _, _, _, cb -> cb(Result.success(99L)) },
                        onJobGenerated = {
                            showAddedBanner.value = true
                            showAiJobsRow.value = true
                            currentUiScreen.value = "subject"
                        }
                    )
                    "jobs" -> com.example.ui.screens.AiJobsScreen(
                        subjectName = "Mathematics",
                        jobs = jobsState.toList(),
                        papersForSubject = emptyList(),
                        resultsForSubject = resultsState.toList(),
                        topics = listOf(topic),
                        onBack = { currentUiScreen.value = "subject" },
                        onNewAiJob = { currentUiScreen.value = "flow" },
                        onPauseJob = {},
                        onResumeJob = {},
                        onTryNowDailyPaused = {},
                        onOpenSettings = {},
                        onCancelJob = {},
                        onReviewJobResults = { jId ->
                            openedJobId.value = jId
                            currentUiScreen.value = "inbox"
                        },
                        onRetryPaper = {},
                        onClearFinishedJob = {}
                    )
                    "inbox" -> AiImportInboxScreen(
                        subjectName = "Mathematics",
                        jobPromptSubtitle = jobsState.firstOrNull { it.id == openedJobId.value }?.promptText,
                        pendingResults = resultsState.filter { it.jobId == openedJobId.value },
                        dismissedResults = emptyList(),
                        papersById = emptyMap(),
                        onBack = { currentUiScreen.value = "jobs" },
                        onAcceptResult = { _, _, _ -> },
                        onAcceptAllHighConfidence = {},
                        onReviewResult = {},
                        onDismissResult = {},
                        onRestoreResult = {},
                        onDeleteDismissedForever = {},
                        onClearAllDismissed = {}
                    )
                }
            }
        }

        // Req 3 & 8: Only ONE "Import with AI" card and AI jobs row is HIDDEN when empty
        composeRule.onNodeWithTag("subject_grid").performScrollToNode(hasTestTag("grid_card_import_ai"))
        assertEquals(1, composeRule.onAllNodesWithTag("grid_card_import_ai").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("subject_ai_jobs_row").fetchSemanticsNodes().size)

        // Tap Import with AI -> Run job button exists on flow screen (and no Start or tabs)
        composeRule.onNodeWithTag("grid_card_import_ai").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_flow_lazy_list").performScrollToNode(hasTestTag("ai_start_job_button"))
        composeRule.onNodeWithText("Run job").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("ai_flow_tab_queue").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("ai_import_back_button").performClick()
        composeRule.waitForIdle()

        // Req 1 & 2: Two jobs generated -> Subject Home shows AI jobs row with badge + Added to AI jobs bar with Open
        jobsState.addAll(
            listOf(
                AiImportJobEntity(
                    id = 5L,
                    subjectId = 1L,
                    topicId = 10L,
                    promptText = "Question 2",
                    modelId = "gemini-2.5-flash",
                    status = AiImportJobEntity.STATUS_RUNNING,
                    statusMessage = "Reading on your phone, paper 1 of 2",
                    totalPapers = 2,
                    completedPapers = 0,
                    createdAt = 1000L
                ),
                AiImportJobEntity(
                    id = 6L,
                    subjectId = 1L,
                    topicId = 10L,
                    promptText = "Differential equations",
                    modelId = "gemini-2.5-flash",
                    status = AiImportJobEntity.STATUS_QUEUED,
                    statusMessage = AiImportJobEntity.MESSAGE_WAITING_IN_LINE,
                    totalPapers = 3,
                    completedPapers = 0,
                    createdAt = 2000L
                )
            )
        )
        resultsState.add(
            AiImportResultEntity(
                id = 501L,
                jobId = 5L,
                paperItemId = 1L,
                subjectId = 1L,
                topicId = 10L,
                paperName = "Math_P1",
                questionLabel = "Question 2",
                topicGuess = "Calculus",
                qFromPage = 1,
                qToPage = 1,
                memoFromPage = null,
                memoToPage = null,
                confidence = AiImportResultEntity.CONFIDENCE_HIGH,
                reason = "Exact match",
                needsCheck = false,
                checkMessage = null,
                status = AiImportResultEntity.STATUS_PENDING,
                trimTop = 0f,
                trimBottom = 1f
            )
        )
        pendingCount.value = 1
        showAiJobsRow.value = true
        showAddedBanner.value = true
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("subject_grid").performScrollToNode(hasTestTag("subject_ai_jobs_row"))
        composeRule.onNodeWithTag("subject_ai_jobs_row").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_jobs_waiting_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("subject_ai_added_bar").assertIsDisplayed()
        composeRule.onNodeWithText("Added to AI jobs").assertIsDisplayed()

        // Tap "Open" -> navigates to AiJobsScreen with top JOBS bar (Job 1 = job 6 newest, Job 2 = job 5)
        composeRule.onNodeWithTag("subject_ai_added_open_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("AI jobs").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_jobs_chip_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_job_card_6").assertIsDisplayed()
        composeRule.onNodeWithText("Waiting in line").assertIsDisplayed()
        composeRule.onNodeWithText("3 papers").assertIsDisplayed()

        // Switch to Job 2 (job 5) via top job chip
        composeRule.onNodeWithTag("ai_job_chip_5").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_job_card_5").assertIsDisplayed()
        composeRule.onNodeWithText("Reading on your phone, paper 1 of 2").assertIsDisplayed()
        composeRule.onNodeWithText("2 papers").assertIsDisplayed()

        // Tap "Review 1 result" on Job 5 -> opens single-job Inbox with Job 5 subtitle
        composeRule.onNodeWithTag("ai_jobs_list").performScrollToNode(hasTestTag("ai_job_review_5"))
        composeRule.onNodeWithTag("ai_job_review_5").performClick()
        composeRule.waitForIdle()
        assertEquals(5L, openedJobId.value)
        composeRule.onNodeWithText("Question 2").assertIsDisplayed()
        composeRule.onNodeWithText("1 result · Mathematics").assertIsDisplayed()
    }

    @Test
    fun `redesign UI - Check memos, Consent sheet, Daily limit banner, and Settings AI import sub-screen render`() {
        val topic = TopicEntity(id = 10L, subjectId = 1L, name = "Mechanics", color = 0xFF0F766EL)
        val dailyJob = AiImportJobEntity(
            id = 77L,
            subjectId = 1L,
            topicId = 10L,
            promptText = "Question 2",
            modelId = "gemini-2.5-flash",
            status = AiImportJobEntity.STATUS_PAUSED_DAILY,
            statusMessage = "Daily limit reached. Continues at 10:00",
            totalPapers = 12,
            completedPapers = 2,
            createdAt = 3000L
        )

        val panel = mutableStateOf("flow") // "flow", "jobs", "settings"
        composeRule.setContent {
            StudyVaultTheme {
                when (panel.value) {
                    "flow" -> AiImportFlowScreen(
                        subjectId = 1L,
                        subject = SubjectEntity(id = 1L, name = "Life Sciences", color = 0xFF0F766EL),
                        topics = listOf(topic),
                        initialTopicId = 10L,
                        aiSettings = AiSettingsState(hasApiKey = true, consentAccepted = false),
                        onBack = {},
                        onAddNewTopic = { _, _, _ -> },
                        onAcceptPrivacyConsent = {},
                        onStartJob = { _, _, _, _, _ -> }
                    )
                    "jobs" -> com.example.ui.screens.AiJobsScreen(
                        subjectName = "Life Sciences",
                        jobs = listOf(dailyJob),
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
                    "settings" -> com.example.ui.screens.SettingsScreen(
                        storageSummary = com.example.data.util.StorageSummary(),
                        compressionQuality = com.example.data.util.CompressionQuality.BALANCED,
                        onRefreshStorage = {},
                        onBack = {},
                        onOpenStorageSettings = {},
                        onExportBackup = { _, _ -> },
                        onImportBackup = { _, _ -> },
                        aiSettings = AiSettingsState(
                            hasApiKey = true,
                            maskedKeyHint = "AIza...3f9a",
                            selectedModelId = "gemini-2.5-flash",
                            selectedModelDisplayName = "Newest Flash model",
                            availableModels = listOf(
                                com.example.data.ai.GeminiModelOption("gemini-2.5-flash", "Newest Flash model")
                            )
                        ),
                        initialAiKeyText = "AIzaSyExampleKey3f9a",
                        aiKeyTestState = AiKeyTestUiState.Success(3),
                        focusAiImport = true
                    )
                }
            }
        }

        // Verify Flow -> Check memos sub-screen
        composeRule.onNodeWithText("Question papers").assertIsDisplayed()
        composeRule.onNodeWithText("Memos").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_flow_lazy_list").performScrollToNode(hasTestTag("ai_check_memos_row"))
        composeRule.onNodeWithTag("ai_check_memos_row").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Check memos").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_check_memos_looks_right_button").performClick()
        composeRule.waitForIdle()

        // Verify Daily limit AI jobs banner
        panel.value = "jobs"
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_jobs_daily_limit_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Daily limit reached").assertIsDisplayed()
        composeRule.onNodeWithText("All jobs continue at 10:00").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_jobs_daily_try_now_button").assertIsDisplayed()

        // Verify Settings > AI import sub-screen
        panel.value = "settings"
        composeRule.waitForIdle()
        composeRule.onNodeWithText("GEMINI KEY").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("MODEL").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("OPTIONS").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Key works").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Remove key").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `inline multi-pair pairing on same screen shows queue banner, pairs memo, and submits all pairs directly`() {
        val topic = TopicEntity(id = 10L, subjectId = 1L, name = "Mechanics", color = 0xFF0F766EL)
        val p1 = createPngPageFile("pair_p1.png", Color.RED)
        val m1 = createPngPageFile("pair_m1.png", Color.BLUE)
        val p2 = createPngPageFile("pair_p2.png", Color.GREEN)
        val m2 = createPngPageFile("pair_m2.png", Color.YELLOW)

        var capturedSubjectId: Long? = null
        var capturedTopicId: Long? = null
        var capturedPrompt: String? = null
        var capturedPairs: List<StagedPaperDraftInput> = emptyList()
        var generatedJobId: Long? = null

        composeRule.setContent {
            StudyVaultTheme {
                AiImportFlowScreen(
                    subjectId = 1L,
                    subject = SubjectEntity(id = 1L, name = "Physics", color = 0xFF0F766EL),
                    topics = listOf(topic),
                    initialTopicId = 10L,
                    aiSettings = AiSettingsState(
                        hasApiKey = true,
                        selectedModelId = "gemini-2.5-flash",
                        consentAccepted = true,
                        notificationPermissionAsked = true
                    ),
                    activeQueueCount = 1,
                    initialDraftPapers = listOf(
                        StagedPaperDraftInput(
                            questionDoc = StagedAiDocument(
                                id = "doc-q1",
                                displayName = "Nov 2024 Paper 1",
                                filePaths = listOf(p1.absolutePath),
                                isPdf = false,
                                pageCount = 1,
                                totalBytes = p1.length()
                            ),
                            memoDoc = StagedAiDocument(
                                id = "doc-m1",
                                displayName = "Nov 2024 Memo 1",
                                filePaths = listOf(m1.absolutePath),
                                isPdf = false,
                                pageCount = 1,
                                totalBytes = m1.length()
                            )
                        ),
                        StagedPaperDraftInput(
                            questionDoc = StagedAiDocument(
                                id = "doc-q2",
                                displayName = "June 2024 Paper 2",
                                filePaths = listOf(p2.absolutePath),
                                isPdf = false,
                                pageCount = 1,
                                totalBytes = p2.length()
                            ),
                            memoDoc = null
                        )
                    ),
                    initialUnattachedMemos = listOf(
                        StagedAiDocument(
                            id = "doc-m2",
                            displayName = "June 2024 Memo 2",
                            filePaths = listOf(m2.absolutePath),
                            isPdf = false,
                            pageCount = 1,
                            totalBytes = m2.length()
                        )
                    ),
                    onBack = {},
                    onAddNewTopic = { _, _, _ -> },
                    onAcceptPrivacyConsent = {},
                    onStartJob = { sId, tId, prompt, drafts, cb ->
                        capturedSubjectId = sId
                        capturedTopicId = tId
                        capturedPrompt = prompt
                        capturedPairs = drafts
                        cb(Result.success(404L))
                    },
                    onJobGenerated = { jobId -> generatedJobId = jobId }
                )
            }
        }

        // Queue status banner informs user that batch will start next in line
        composeRule.onNodeWithTag("ai_flow_queue_status_banner").assertIsDisplayed()
        composeRule.onNodeWithText("1 AI job is running right now").assertIsDisplayed()

        // Inline pair cards & unmatched memo card render directly on the same screen
        composeRule.onNodeWithTag("ai_flow_lazy_list").performScrollToNode(hasTestTag("ai_inline_pair_row_0"))
        composeRule.onNodeWithTag("ai_inline_pair_row_0").assertIsDisplayed()
        composeRule.onNodeWithText("Nov 2024 Paper 1").assertIsDisplayed()
        composeRule.onNodeWithText("Nov 2024 Memo 1").assertIsDisplayed()

        composeRule.onNodeWithTag("ai_flow_lazy_list").performScrollToNode(hasTestTag("ai_inline_pair_row_1"))
        composeRule.onNodeWithTag("ai_inline_pair_row_1").assertIsDisplayed()
        composeRule.onNodeWithText("June 2024 Paper 2").assertIsDisplayed()
        composeRule.onNodeWithText("No memo attached").assertIsDisplayed()

        // Pair the unmatched memo to Paper 2 right on screen
        composeRule.onNodeWithTag("ai_flow_lazy_list").performScrollToNode(hasTestTag("ai_unmatched_memos_card"))
        composeRule.onNodeWithTag("ai_unmatched_pair_button_0").performClick()
        composeRule.waitForIdle()

        assertEquals(0, composeRule.onAllNodesWithTag("ai_unmatched_memos_card").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("ai_flow_lazy_list").performScrollToNode(hasTestTag("ai_inline_pair_row_1"))
        composeRule.onNodeWithText("June 2024 Memo 2").assertIsDisplayed()

        // Enter shared prompt and tap Generate -> queues directly with both pairs attached
        composeRule.onNodeWithTag("ai_flow_lazy_list").performScrollToNode(hasTestTag("ai_request_text_field"))
        composeRule.onNodeWithTag("ai_request_text_field").performTextInput("Question 3")
        composeRule.onNodeWithTag("ai_flow_lazy_list").performScrollToNode(hasTestTag("ai_start_job_button"))
        composeRule.onNodeWithTag("ai_start_job_button").performClick()
        composeRule.waitForIdle()

        assertEquals(1L, capturedSubjectId)
        assertEquals(10L, capturedTopicId)
        assertEquals("Question 3", capturedPrompt)
        assertEquals(2, capturedPairs.size)
        assertEquals("Nov 2024 Paper 1", capturedPairs[0].questionDoc.displayName)
        assertEquals("Nov 2024 Memo 1", capturedPairs[0].memoDoc?.displayName)
        assertEquals("June 2024 Paper 2", capturedPairs[1].questionDoc.displayName)
        assertEquals("June 2024 Memo 2", capturedPairs[1].memoDoc?.displayName)
        assertEquals(404L, generatedJobId)
    }

    private fun jobSubjectId(id: Long): Long = id

    private fun createPngPageFile(name: String, blockColor: Int): File {
        val file = File(tempFilesRoot, name)
        val bmp = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val paint = Paint().apply { color = blockColor }
        canvas.drawRect(60f, 120f, 540f, 680f, paint)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
        return file
    }
}
