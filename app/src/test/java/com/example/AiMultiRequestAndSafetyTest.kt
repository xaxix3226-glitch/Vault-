package com.example

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.data.ai.AiImportRepository
import com.example.data.ai.AiImportStorageManager
import com.example.data.ai.AiKeyStoreManager
import com.example.data.ai.AiNumberingChecker
import com.example.data.ai.AiPdfCutLocator
import com.example.data.ai.AiQuestionFinder
import com.example.data.ai.AiSettingsState
import com.example.data.ai.ExtractedPaperDocument
import com.example.data.ai.GeminiClient
import com.example.data.ai.LocatedQuestionSpan
import com.example.data.ai.NetworkAllowanceCheck
import com.example.data.ai.PaperPageText
import com.example.data.ai.PaperTextLine
import com.example.data.ai.StagedAiDocument
import com.example.data.ai.StagedPaperDraftInput
import com.example.data.local.AppDatabase
import com.example.data.local.entity.AiImportJobEntity
import com.example.data.local.entity.AiImportPaperEntity
import com.example.data.local.entity.AiImportResultEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.repository.StudyVaultRepository
import com.example.ui.screens.AiImportFlowScreen
import com.example.ui.screens.AiJobsScreen
import com.example.ui.theme.StudyVaultTheme
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class AiMultiRequestAndSafetyTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var vaultRepository: StudyVaultRepository
    private lateinit var aiRepository: AiImportRepository
    private lateinit var mockServer: MockWebServer
    private lateinit var tempFilesRoot: File

    @Before
    fun setup() {
        AppDatabase.closeAndResetInstance()
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        AiKeyStoreManager.setTestPrefsOverride(null)
        AiKeyStoreManager.setCutQuestionsAutomatically(context, true)
        AiKeyStoreManager.refreshState(context)

        AiPdfCutLocator.resetReadCounters()
        AiPdfCutLocator.setOcrRecognizerForTesting(null)
        AiPdfCutLocator.setTesseractRecognizerForTesting(null)

        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().build()
        )

        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        vaultRepository = StudyVaultRepository(database)
        aiRepository = AiImportRepository(context, database, vaultRepository)

        mockServer = MockWebServer()
        mockServer.start()
        aiRepository.setGeminiClientForTesting(
            GeminiClient(baseUrl = mockServer.url("/").toString().trimEnd('/'))
        )

        tempFilesRoot = File(context.cacheDir, "ai_multi_req_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        AiPdfCutLocator.setOcrRecognizerForTesting(null)
        AiPdfCutLocator.setTesseractRecognizerForTesting(null)
        AiPdfCutLocator.resetReadCounters()
        aiRepository.setGeminiClientForTesting(null)
        mockServer.shutdown()
        database.close()
        AppDatabase.closeAndResetInstance()
        tempFilesRoot.deleteRecursively()
        AiImportStorageManager.getRootDir(context).deleteRecursively()
    }

    private fun createTextPdf(fileName: String, pagesLines: List<List<String>>): File {
        val file = File(tempFilesRoot, fileName)
        PDDocument().use { doc ->
            for (lines in pagesLines) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    var y = 760f
                    cs.setFont(PDType1Font.HELVETICA, 11f)
                    for (line in lines) {
                        cs.beginText()
                        cs.newLineAtOffset(50f, y)
                        cs.showText(line)
                        cs.endText()
                        y -= 28f
                    }
                }
            }
            doc.save(file)
        }
        return file
    }

    private fun stagedDoc(file: File, pageCount: Int, isMemo: Boolean = false): StagedAiDocument {
        return StagedAiDocument(
            id = "doc_${file.nameWithoutExtension}_${System.nanoTime()}",
            displayName = file.name,
            filePaths = listOf(file.absolutePath),
            isPdf = true,
            pageCount = pageCount,
            totalBytes = file.length()
        )
    }

    private fun geminiQuestionResponse(
        label: String,
        @Suppress("UNUSED_PARAMETER") qFromPage: Int = 1,
        @Suppress("UNUSED_PARAMETER") qToPage: Int = 1,
        @Suppress("UNUSED_PARAMETER") qStartLineId: String = "",
        @Suppress("UNUSED_PARAMETER") qNextLineId: String? = null,
        @Suppress("UNUSED_PARAMETER") mFromPage: Int? = null,
        @Suppress("UNUSED_PARAMETER") mToPage: Int? = null,
        @Suppress("UNUSED_PARAMETER") mStartLineId: String? = null,
        @Suppress("UNUSED_PARAMETER") mNextLineId: String? = null,
        topicGuess: String = label
    ): MockResponse {
        val item = JSONObject().apply {
            put("label", label)
            put("topic_guess", topicGuess)
            put("confidence", "high")
            put("reason", "Matched $label ($topicGuess)")
        }
        val innerJson = JSONObject()
            .put("items", JSONArray().put(item))
            .put("notes", "")
            .toString()
        val envelope = JSONObject().put(
            "candidates",
            JSONArray().put(
                JSONObject().put(
                    "content",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", innerJson))
                    )
                )
            )
        ).toString()
        return MockResponse().setResponseCode(200).setBody(envelope)
    }

    @Test
    fun `new AI job screen adds and removes question chips and keeps single-request flow working`() {
        val capturedPrompt = mutableStateOf<String?>(null)
        val capturedRequests = mutableStateOf<List<String>?>(null)

        val dummyPdf = createTextPdf("dummy_ui.pdf", listOf(listOf("QUESTION 1", "Body")))
        val draft = StagedPaperDraftInput(questionDoc = stagedDoc(dummyPdf, 1))
        val subject = SubjectEntity(id = 1L, name = "Physics", color = 0xFF0F766E)
        val topic = TopicEntity(id = 10L, subjectId = 1L, name = "Mechanics", color = 0xFF0F766E)
        val settings = AiSettingsState(
            consentAccepted = true,
            tesseractPromptHandled = true,
            notificationPermissionAsked = true
        )

        composeRule.setContent {
            StudyVaultTheme {
                AiImportFlowScreen(
                    subjectId = 1L,
                    subject = subject,
                    topics = listOf(topic),
                    initialTopicId = 10L,
                    aiSettings = settings,
                    initialDraftPapers = listOf(draft),
                    onBack = {},
                    onAddNewTopic = { _, _, _ -> },
                    onAcceptPrivacyConsent = {},
                    onStartJob = { _, _, prompt, _, cb ->
                        capturedPrompt.value = prompt
                        capturedRequests.value = listOf(prompt)
                        cb(Result.success(1L))
                    },
                    onStartJobWithRequests = { _, _, prompt, requests, _, cb ->
                        capturedPrompt.value = prompt
                        capturedRequests.value = requests
                        cb(Result.success(1L))
                    },
                    onJobGenerated = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_flow_lazy_list").performScrollToNode(hasTestTag("ai_start_job_button"))
        composeRule.onNodeWithText("Run job").assertIsDisplayed()

        // Type Question 1 -> tap Add
        composeRule.onNodeWithTag("ai_request_text_field").performTextInput("Question 1")
        composeRule.onNodeWithTag("ai_add_question_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_request_chip_0").assertIsDisplayed()

        // Type Question 2 -> tap Add
        composeRule.onNodeWithTag("ai_request_text_field").performTextInput("Question 2")
        composeRule.onNodeWithTag("ai_add_question_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_request_chip_1").assertIsDisplayed()

        // Type Question 3 -> tap Add
        composeRule.onNodeWithTag("ai_request_text_field").performTextInput("Question 3")
        composeRule.onNodeWithTag("ai_add_question_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_request_chip_2").assertIsDisplayed()

        // Remove Question 2 (index 1)
        composeRule.onNodeWithTag("ai_request_chip_remove_1").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithText("Question 2").fetchSemanticsNodes().size)

        // Tap Run job -> receives the 2 remaining separate requests
        composeRule.onNodeWithTag("ai_start_job_button").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("Question 1", "Question 3"), capturedRequests.value)
        assertEquals("Question 1, Question 3", capturedPrompt.value)
    }

    @Test
    fun `single-request flow still launches when user types without tapping Add`() {
        val capturedPrompt = mutableStateOf<String?>(null)
        val capturedRequests = mutableStateOf<List<String>?>(null)

        val dummyPdf = createTextPdf("single_ui.pdf", listOf(listOf("QUESTION 1", "Body")))
        val draft = StagedPaperDraftInput(questionDoc = stagedDoc(dummyPdf, 1))
        val subject = SubjectEntity(id = 1L, name = "Maths", color = 0xFF0F766E)
        val topic = TopicEntity(id = 10L, subjectId = 1L, name = "Calculus", color = 0xFF0F766E)
        val settings = AiSettingsState(
            consentAccepted = true,
            tesseractPromptHandled = true,
            notificationPermissionAsked = true
        )

        composeRule.setContent {
            StudyVaultTheme {
                AiImportFlowScreen(
                    subjectId = 1L,
                    subject = subject,
                    topics = listOf(topic),
                    initialTopicId = 10L,
                    aiSettings = settings,
                    initialDraftPapers = listOf(draft),
                    onBack = {},
                    onAddNewTopic = { _, _, _ -> },
                    onAcceptPrivacyConsent = {},
                    onStartJob = { _, _, _, _, _ -> },
                    onStartJobWithRequests = { _, _, prompt, requests, _, cb ->
                        capturedPrompt.value = prompt
                        capturedRequests.value = requests
                        cb(Result.success(2L))
                    },
                    onJobGenerated = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ai_flow_lazy_list").performScrollToNode(hasTestTag("ai_start_job_button"))
        composeRule.onNodeWithTag("ai_request_text_field").performTextInput("Differential equations")
        composeRule.onNodeWithTag("ai_start_job_button").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("Differential equations"), capturedRequests.value)
        assertEquals("Differential equations", capturedPrompt.value)
    }

    @Test
    fun `multi-topic request runs request 1 across all papers before request 2 and never joins titles`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaTestMultiSequential12345")
        val subjectId = vaultRepository.insertSubject("Physical Sciences", 0xFF0F766E)
        val topicId = vaultRepository.insertTopic(subjectId, "Paper 1")

        val p1 = createTextPdf(
            "Nov 2023 P1.pdf",
            listOf(
                listOf(
                    "QUESTION 1",
                    "1.1 Multiple choice question about Newton first law of motion and inertia of objects.",
                    "QUESTION 2",
                    "2.1 A block slides across a rough horizontal surface with constant kinetic friction force."
                ),
                listOf(
                    "QUESTION 3",
                    "3.1 A ball is projected vertically upwards from a balcony at 12 m/s ignoring air resistance.",
                    "QUESTION 4",
                    "4.1 Two trolleys collide inelastically on a frictionless linear air track and stick together."
                )
            )
        )
        val p2 = createTextPdf(
            "June 2024 P1.pdf",
            listOf(
                listOf(
                    "QUESTION 2",
                    "2.1 Projectile motion: a stone is dropped from the top of a 45 m cliff onto flat ground.",
                    "QUESTION 3",
                    "3.1 Impulse and momentum: calculate the net average force exerted during the 0.04 s impact."
                )
            )
        )

        // Expected Gemini call order:
        // Call 1: Request 1 ("Projectile motion") on Paper 1 ("Nov 2023 P1.pdf")
        mockServer.enqueue(geminiQuestionResponse("Question 3", 2, 2, "p2_l1", "p2_l3", topicGuess = "Projectile motion"))
        // Call 2: Request 1 ("Projectile motion") on Paper 2 ("June 2024 P1.pdf")
        mockServer.enqueue(geminiQuestionResponse("Question 2", 1, 1, "p1_l1", "p1_l3", topicGuess = "Projectile motion"))
        // Call 3: Request 2 ("Momentum") on Paper 1 ("Nov 2023 P1.pdf")
        mockServer.enqueue(geminiQuestionResponse("Question 4", 2, 2, "p2_l3", null, topicGuess = "Momentum"))
        // Call 4: Request 2 ("Momentum") on Paper 2 ("June 2024 P1.pdf")
        mockServer.enqueue(geminiQuestionResponse("Question 3", 1, 1, "p1_l3", null, topicGuess = "Momentum"))

        val drafts = listOf(
            StagedPaperDraftInput(questionDoc = stagedDoc(p1, 2)),
            StagedPaperDraftInput(questionDoc = stagedDoc(p2, 1))
        )
        val jobId = aiRepository.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = "Projectile motion, Momentum",
            draftPapers = drafts,
            promptRequests = listOf("Projectile motion", "Momentum"),
            enqueueWorker = false
        ).getOrThrow()

        aiRepository.processNextPendingJobs(
            networkChecker = { NetworkAllowanceCheck(true) },
            sleepFn = {}
        )

        assertEquals(4, mockServer.requestCount)
        val reqBodies = (0 until 4).map { mockServer.takeRequest().body.readUtf8() }

        // Request 1 must finish across both papers BEFORE Request 2 begins on Paper 1
        assertTrue(reqBodies[0].contains("Projectile motion") && reqBodies[0].contains("Newton first law"))
        assertFalse(JSONObject(reqBodies[0]).getJSONObject("systemInstruction").toString().contains("Momentum"))
        assertTrue(reqBodies[1].contains("Projectile motion") && reqBodies[1].contains("45 m cliff"))
        assertFalse(JSONObject(reqBodies[1]).getJSONObject("systemInstruction").toString().contains("Momentum"))
        assertTrue(reqBodies[2].contains("Momentum") && reqBodies[2].contains("Newton first law"))
        assertFalse(JSONObject(reqBodies[2]).getJSONObject("systemInstruction").toString().contains("Projectile motion"))
        assertTrue(reqBodies[3].contains("Momentum") && reqBodies[3].contains("45 m cliff"))
        assertFalse(JSONObject(reqBodies[3]).getJSONObject("systemInstruction").toString().contains("Projectile motion"))

        val results = database.aiImportDao().getPendingResultsForJobSync(jobId)
        assertEquals(4, results.size)
        // Never joined titles or request texts
        results.forEach { res ->
            assertFalse("Combined prompt leaked into questionLabel: ${res.questionLabel}", res.questionLabel.contains("Projectile motion, Momentum"))
            assertFalse("Combined prompt leaked into topicGuess: ${res.topicGuess}", res.topicGuess.contains("Projectile motion, Momentum"))
        }
        assertEquals(
            setOf("Projectile motion", "Momentum"),
            results.mapNotNull { it.requestText }.toSet()
        )
    }

    @Test
    fun `multi-topic chip job renders question chips in AiJobsScreen while single topic hides them`() {
        val subjectId = 1L
        val topic = TopicEntity(id = 10L, subjectId = subjectId, name = "Mechanics", color = 0xFF0F766E)
        val multiTopicJob = AiImportJobEntity(
            id = 50L,
            subjectId = subjectId,
            topicId = 10L,
            promptText = "Projectile motion, Momentum",
            promptRequestsJson = AiImportJobEntity.encodePromptRequests(listOf("Projectile motion", "Momentum")),
            modelId = "gemini-2.5-flash",
            status = AiImportJobEntity.STATUS_COMPLETED,
            totalPapers = 1,
            completedPapers = 1,
            createdAt = 1000L
        )
        val paper = AiImportPaperEntity(
            id = 60L,
            jobId = 50L,
            displayName = "Nov 2023 P1",
            questionPathsJson = AiImportPaperEntity.encodePaths(listOf("/tmp/q.pdf")),
            questionIsPdf = true,
            questionPageCount = 4,
            status = AiImportPaperEntity.STATUS_DONE
        )
        val r1 = AiImportResultEntity(
            id = 70L,
            jobId = 50L,
            paperItemId = 60L,
            subjectId = subjectId,
            topicId = 10L,
            paperName = "Nov 2023 P1",
            questionLabel = "Question 3",
            topicGuess = "Projectile motion",
            requestText = "Projectile motion",
            qFromPage = 2,
            qToPage = 2,
            confidence = AiImportResultEntity.CONFIDENCE_HIGH,
            reason = "Matched",
            status = AiImportResultEntity.STATUS_PENDING
        )
        val r2 = AiImportResultEntity(
            id = 71L,
            jobId = 50L,
            paperItemId = 60L,
            subjectId = subjectId,
            topicId = 10L,
            paperName = "Nov 2023 P1",
            questionLabel = "Question 4",
            topicGuess = "Momentum",
            requestText = "Momentum",
            qFromPage = 3,
            qToPage = 3,
            confidence = AiImportResultEntity.CONFIDENCE_HIGH,
            reason = "Matched",
            status = AiImportResultEntity.STATUS_PENDING
        )

        val jobsState = mutableStateOf(listOf(multiTopicJob))
        val papersState = mutableStateOf(listOf(paper))
        val resultsState = mutableStateOf(listOf(r1, r2))

        composeRule.setContent {
            StudyVaultTheme {
                AiJobsScreen(
                    subjectName = "Physics",
                    jobs = jobsState.value,
                    papersForSubject = papersState.value,
                    resultsForSubject = resultsState.value,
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
        composeRule.onNodeWithTag("ai_questions_chip_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_question_chip_Projectile motion").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_question_chip_Momentum").assertIsDisplayed()

        // Switch to single-topic job -> no QUESTIONS bar
        jobsState.value = listOf(
            AiImportJobEntity(
                id = 51L,
                subjectId = subjectId,
                topicId = 10L,
                promptText = "Vertical projectile motion",
                modelId = "gemini-2.5-flash",
                status = AiImportJobEntity.STATUS_COMPLETED,
                totalPapers = 1,
                completedPapers = 1,
                createdAt = 2000L
            )
        )
        resultsState.value = emptyList()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("ai_questions_chip_bar").fetchSemanticsNodes().size)
    }

    private fun buildDoc(pages: List<PaperPageText>): ExtractedPaperDocument {
        val lineMap = pages.flatMap { it.lines }.associateBy { it.id }
        return ExtractedPaperDocument(
            contentHash = "hash_${pages.size}",
            isPdf = true,
            pageCount = pages.size,
            usedOcr = false,
            pages = pages,
            lineById = lineMap
        )
    }

    @Test
    fun `safety check cuts memo before foreign question heading Question 5 and flags Needs attention when not cuttable`() {
        val memoDoc = buildDoc(
            listOf(
                PaperPageText(
                    pageNumber = 1,
                    usedOcr = false,
                    lines = listOf(
                        PaperTextLine("p1_l1", 1, 1, "QUESTION 4", 0.10f, 0.13f),
                        PaperTextLine("p1_l2", 1, 2, "4.1 Correct formula F = ma", 0.16f, 0.19f),
                        PaperTextLine("p1_l3", 1, 3, "4.2 Answer = 12 N", 0.24f, 0.27f)
                    )
                ),
                PaperPageText(
                    pageNumber = 2,
                    usedOcr = false,
                    lines = listOf(
                        PaperTextLine("p2_l1", 2, 1, "QUESTION 5", 0.10f, 0.13f),
                        PaperTextLine("p2_l2", 2, 2, "5.1 Energy conservation", 0.16f, 0.19f),
                        PaperTextLine("p2_l3", 2, 3, "5.2 Work = 40 J", 0.24f, 0.27f)
                    )
                )
            )
        )

        // 1. Over-wide Q4 memo span bleeding onto page 2 where QUESTION 5 begins -> trimmed cleanly before QUESTION 5!
        val overWideMemoSpan = LocatedQuestionSpan(
            label = "Question 4",
            startLine = memoDoc.pages[0].lines[0],
            endLine = memoDoc.pages[1].lines[1],
            nextLine = memoDoc.pages[1].lines[2],
            startPage = 1,
            endPage = 2,
            startYFraction = 0.08f,
            endYFraction = 0.22f,
            isWholePages = false
        )
        val trimmed = AiQuestionFinder.verifyAndTrimForeignQuestionHeading(
            doc = memoDoc,
            span = overWideMemoSpan,
            targetLabel = "Question 4",
            cutAutomatically = true
        )
        assertEquals(1, trimmed.startPage)
        assertEquals(1, trimmed.endPage)
        assertEquals("p2_l1", trimmed.nextLine?.id)
        assertFalse(trimmed.isCutUncertain)

        // 2. When cutting before foreign heading is not possible (whole pages on a shared page), mark "Contains Question 5"
        val wholePageOverlap = LocatedQuestionSpan(
            label = "Question 4",
            startLine = memoDoc.pages[0].lines[0],
            endLine = memoDoc.pages[1].lines[2],
            nextLine = null,
            startPage = 1,
            endPage = 2,
            startYFraction = 0f,
            endYFraction = 1f,
            isWholePages = true
        )
        val flagged = AiQuestionFinder.verifyAndTrimForeignQuestionHeading(
            doc = memoDoc,
            span = wholePageOverlap,
            targetLabel = "Question 4",
            cutAutomatically = false
        )
        assertTrue(flagged.isCutUncertain)
        assertEquals("Contains Question 5", flagged.uncertainReason)
    }

    @Test
    fun `numbering checker finds sub-numbers anywhere in memo line and inside tables without hiding real missing items`() {
        val qDoc = buildDoc(
            listOf(
                PaperPageText(
                    pageNumber = 1,
                    usedOcr = false,
                    lines = listOf(
                        PaperTextLine("q_l1", 1, 1, "QUESTION 4", 0.10f, 0.13f),
                        PaperTextLine("q_l2", 1, 2, "4.3 Calculate the following:", 0.16f, 0.19f),
                        PaperTextLine("q_l3", 1, 3, "4.3.1 Velocity at B", 0.22f, 0.25f),
                        PaperTextLine("q_l4", 1, 4, "4.3.2 Acceleration", 0.28f, 0.31f),
                        PaperTextLine("q_l5", 1, 5, "4.3.3 Final force", 0.34f, 0.37f)
                    )
                )
            )
        )

        // Case A: 4.3.1 appears mid-line, 4.3.2 inside a pipe-delimited marking table, 4.3.3 at start -> ZERO missing!
        val completeMemoDoc = buildDoc(
            listOf(
                PaperPageText(
                    pageNumber = 1,
                    usedOcr = false,
                    lines = listOf(
                        PaperTextLine("m_l1", 1, 1, "QUESTION 4", 0.10f, 0.13f),
                        PaperTextLine("m_l2", 1, 2, "4.3  4.3.1 Final velocity = 9.8 m/s  (2)", 0.16f, 0.19f),
                        PaperTextLine("m_l3", 1, 3, "| 4.3.2 | a = F / m = 2.5 m/s^2 | 3 marks |", 0.22f, 0.25f),
                        PaperTextLine("m_l4", 1, 4, "4.3.3 F = 10 N", 0.28f, 0.31f)
                    )
                )
            )
        )

        val cleanReport = AiNumberingChecker.checkResultNumbering(
            qDoc = qDoc,
            qStartLineId = "q_l1",
            qNextLineId = null,
            mDoc = completeMemoDoc,
            mStartLineId = "m_l1",
            mNextLineId = null
        )
        assertTrue(
            "Expected no missing items when 4.3.1 is mid-line and 4.3.2 is in table, got ${cleanReport.missingFromMemo}",
            cleanReport.missingFromMemo.isEmpty()
        )
        assertNull(cleanReport.notice)

        // Case B: 4.3.3 genuinely absent -> still flagged as missing while 4.3.1 & 4.3.2 are NOT flagged
        val partialMemoDoc = buildDoc(
            listOf(
                PaperPageText(
                    pageNumber = 1,
                    usedOcr = false,
                    lines = listOf(
                        PaperTextLine("m2_l1", 1, 1, "QUESTION 4", 0.10f, 0.13f),
                        PaperTextLine("m2_l2", 1, 2, "4.3  4.3.1 Final velocity = 9.8 m/s", 0.16f, 0.19f),
                        PaperTextLine("m2_l3", 1, 3, "| 4.3.2 | a = 2.5 m/s^2 |", 0.22f, 0.25f)
                    )
                )
            )
        )

        val missingReport = AiNumberingChecker.checkResultNumbering(
            qDoc = qDoc,
            qStartLineId = "q_l1",
            qNextLineId = null,
            mDoc = partialMemoDoc,
            mStartLineId = "m2_l1",
            mNextLineId = null
        )
        assertEquals(listOf("4.3.3"), missingReport.missingFromMemo)
        assertNotNull(missingReport.notice)
        assertTrue(missingReport.notice!!.contains("4.3.3"))
    }

    @Test
    fun `on-device multi-question request Question 1, Question 2, Question 3 produces separate cuts without Gemini or merged titles`() = runBlocking {
        val subjectId = vaultRepository.insertSubject("Physical Sciences", 0xFF0F766E)
        val topicId = vaultRepository.insertTopic(subjectId, "All Questions")

        val qPdf = createTextPdf(
            "Nov 2024 P2.pdf",
            listOf(
                listOf(
                    "QUESTION 1",
                    "1.1 Multiple choice question on functional groups in organic molecules and homologous series.",
                    "QUESTION 2",
                    "2.1 Chemical bonding and electronegativity differences in polar covalent hydrogen halides."
                ),
                listOf(
                    "QUESTION 3",
                    "3.1 Compare the boiling points of propan-1-ol and butane in terms of intermolecular forces.",
                    "QUESTION 4",
                    "4.1 Organic reactions: draw the structural formula of the ester formed from ethanol and ethanoic acid."
                )
            )
        )
        val mPdf = createTextPdf(
            "Nov 2024 P2 Memo.pdf",
            listOf(
                listOf(
                    "QUESTION 1",
                    "1.1 Correct option is A because alkanes are saturated hydrocarbons with single C-C bonds only.",
                    "QUESTION 2",
                    "2.1 Hydrogen chloride has polar covalent bonding due to the electronegativity difference."
                ),
                listOf(
                    "QUESTION 3",
                    "3.1 Propan-1-ol has strong hydrogen bonding between molecules whereas butane has weak London forces.",
                    "QUESTION 4",
                    "4.1 Ethyl ethanoate is produced during the acid-catalysed esterification condensation reaction."
                )
            )
        )

        val drafts = listOf(
            StagedPaperDraftInput(
                questionDoc = stagedDoc(qPdf, 2),
                memoDoc = stagedDoc(mPdf, 2, isMemo = true)
            )
        )

        val jobId = aiRepository.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = "Question 1, Question 2, Question 3",
            draftPapers = drafts,
            enqueueWorker = false
        ).getOrThrow()

        aiRepository.processNextPendingJobs()

        // Must never hit Gemini for number-only requests
        assertEquals(0, mockServer.requestCount)

        val results = database.aiImportDao().getPendingResultsForJobSync(jobId)
        assertEquals(3, results.size)
        assertEquals(
            listOf("Question 1", "Question 2", "Question 3"),
            results.sortedBy { it.id }.map { it.questionLabel }
        )
        results.forEach { res ->
            assertFalse("Merged prompt appeared in questionLabel", res.questionLabel.contains("Question 1, Question 2"))
            assertFalse("Merged prompt appeared in topicGuess", res.topicGuess.contains("Question 1, Question 2"))
            assertTrue("Expected on-device marker in reason", res.reason.contains("Found on your phone"))
        }
        assertEquals(1 to 1, results[0].qFromPage to results[0].qToPage)
        assertEquals(1 to 1, results[1].qFromPage to results[1].qToPage)
        assertEquals(2 to 2, results[2].qFromPage to results[2].qToPage)
    }

    @Test
    fun `AiJobsScreen surfaces Contains Question 5 warning as Needs attention on the paper row`() {
        val subjectId = 1L
        val topic = TopicEntity(id = 10L, subjectId = subjectId, name = "Organic", color = 0xFF0F766E)
        val job = AiImportJobEntity(
            id = 80L,
            subjectId = subjectId,
            topicId = 10L,
            promptText = "Question 4, Question 5",
            modelId = "gemini-2.5-flash",
            status = AiImportJobEntity.STATUS_COMPLETED,
            totalPapers = 1,
            completedPapers = 1,
            createdAt = 1000L
        )
        val paper = AiImportPaperEntity(
            id = 81L,
            jobId = 80L,
            displayName = "DBE P2 Nov 2023",
            questionPathsJson = AiImportPaperEntity.encodePaths(listOf("/tmp/p2.pdf")),
            questionIsPdf = true,
            questionPageCount = 10,
            status = AiImportPaperEntity.STATUS_NEEDS_CHECK
        )
        val q4Result = AiImportResultEntity(
            id = 82L,
            jobId = 80L,
            paperItemId = 81L,
            subjectId = subjectId,
            topicId = 10L,
            paperName = "DBE P2 Nov 2023",
            questionLabel = "Question 4",
            topicGuess = "Organic",
            requestText = "Question 4",
            qFromPage = 7,
            qToPage = 8,
            confidence = AiImportResultEntity.CONFIDENCE_MEDIUM,
            reason = "Foreign question heading overlap",
            needsCheck = true,
            checkMessage = "Contains Question 5",
            status = AiImportResultEntity.STATUS_PENDING
        )

        composeRule.setContent {
            StudyVaultTheme {
                AiJobsScreen(
                    subjectName = "Chemistry",
                    jobs = listOf(job),
                    papersForSubject = listOf(paper),
                    resultsForSubject = listOf(q4Result),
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
        composeRule.onNodeWithText("Contains Question 5").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Needs attention").fetchSemanticsNodes().isNotEmpty())
    }
}
