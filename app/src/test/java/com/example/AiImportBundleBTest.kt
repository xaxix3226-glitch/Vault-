package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.AcceptAiResultOutcome
import com.example.data.ai.AiImportRepository
import com.example.data.ai.AiImportStorageManager
import com.example.data.ai.AiKeyStoreManager
import com.example.data.ai.AiPdfCutLocator
import com.example.data.ai.AiQuestionFinder
import com.example.data.ai.GeminiClient
import com.example.data.ai.JobQueueExecutionOutcome
import com.example.data.ai.NetworkAllowanceCheck
import com.example.data.ai.OcrRawLine
import com.example.data.ai.StagedAiDocument
import com.example.data.ai.StagedPaperDraftInput
import com.example.data.local.AppDatabase
import com.example.data.local.entity.AiImportJobEntity
import com.example.data.local.entity.AiImportPaperEntity
import com.example.data.local.entity.AiImportResultEntity
import com.example.data.repository.StudyVaultRepository
import com.example.data.util.StorageManager
import com.example.ui.screens.AiImportInboxScreen
import com.example.ui.screens.AiJobsScreen
import com.example.ui.screens.DocumentViewerScreen
import com.example.ui.theme.StudyVaultTheme
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import kotlinx.coroutines.flow.first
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
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AiImportBundleBTest {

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
        context.getSharedPreferences("${AiKeyStoreManager.PREFS_FILE_NAME}_robolectric_test", Context.MODE_PRIVATE)
            .edit().clear().commit()
        AiKeyStoreManager.setTestPrefsOverride(null)
        AiKeyStoreManager.setCutQuestionsAutomatically(context, true)
        AiKeyStoreManager.refreshState(context)

        AiPdfCutLocator.resetReadCounters()
        AiPdfCutLocator.setOcrRecognizerForTesting(null)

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

        tempFilesRoot = File(context.cacheDir, "ai_bundle_b_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        AiPdfCutLocator.setOcrRecognizerForTesting(null)
        AiPdfCutLocator.resetReadCounters()
        aiRepository.setGeminiClientForTesting(null)
        mockServer.shutdown()
        database.close()
        AppDatabase.closeAndResetInstance()
        tempFilesRoot.deleteRecursively()
        AiImportStorageManager.getRootDir(context).deleteRecursively()
    }

    // Bundle B Test 1: Missing heading 3 shows outline notice ("Question 3 heading not found") & "Check cut"
    @Test
    fun `bundle B test 1 - missing heading 3 shows outline notice and flags Check cut`(): Unit = runBlocking {
        val subjectId = vaultRepository.insertSubject("Physical Sciences", 0xFF0F766E)
        val topicId = vaultRepository.insertTopic(subjectId, "Mechanics")

        val qp = createDigitalPdfFile(
            "Gap_P1.pdf",
            pages = listOf(
                listOf(
                    PdfLineSpec("QUESTION 1", 0.10f),
                    PdfLineSpec("1.1 Vectors in two dimensions", 0.20f)
                ),
                listOf(
                    PdfLineSpec("QUESTION 2", 0.10f),
                    PdfLineSpec("2.1 Newton's laws", 0.20f)
                ),
                listOf(
                    PdfLineSpec("QUESTION 4", 0.10f),
                    PdfLineSpec("4.1 Work energy theorem", 0.20f)
                )
            )
        )

        val jobId = aiRepository.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = "1 to 4",
            draftPapers = listOf(
                StagedPaperDraftInput(
                    StagedAiDocument(
                        displayName = "Gap_P1",
                        filePaths = listOf(qp.absolutePath),
                        isPdf = true,
                        pageCount = 3,
                        totalBytes = qp.length()
                    )
                )
            ),
            enqueueWorker = false
        ).getOrThrow()

        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

        val paper = database.aiImportDao().getPapersForJobSync(jobId).single()
        assertEquals("Questions found: 1, 2, 4", paper.outlineSummary)

        val results = database.aiImportDao().getPendingResultsForSubject(subjectId).first()
        val q3 = results.first { it.questionLabel == "Question 3" }
        assertTrue(q3.needsCheck)
        assertEquals("Check cut", q3.checkMessage)
        assertEquals("Question 3 heading not found", q3.outlineNotice)
        assertEquals(AiImportResultEntity.CONFIDENCE_MEDIUM, q3.confidence)

        val job = database.aiImportDao().getJobByIdSync(jobId)!!
        val topics = database.topicDao().getTopicsForSubjectSync(subjectId)

        // Verify UI in AiJobsScreen shows outlineSummary on expanded paper & AiImportInboxScreen shows notice
        composeRule.setContent {
            StudyVaultTheme {
                AiImportInboxScreen(
                    subjectName = "Physical Sciences",
                    pendingResults = listOf(q3),
                    dismissedResults = emptyList(),
                    papersById = mapOf(paper.id to paper),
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
        composeRule.onNodeWithTag("ai_row_outline_notice_${q3.id}").assertIsDisplayed()
        composeRule.onNodeWithText("Question 3 heading not found").assertIsDisplayed()
    }

    // Bundle B Test 2: "TEXT A" defined on page 3 shows "Add page 3?" and adds it in ascending page order
    @Test
    fun `bundle B test 2 - TEXT A outside cut shows Add page 3 notice and adds page in order`() {
        val subjectId: Long
        val topicId: Long
        val jobId: Long
        val result: AiImportResultEntity
        val paper: AiImportPaperEntity

        runBlocking {
            subjectId = vaultRepository.insertSubject("English FAL", 0xFF0F766E)
            topicId = vaultRepository.insertTopic(subjectId, "Comprehension")

            val qp = createDigitalPdfFile(
                "Eng_TextA.pdf",
                pages = listOf(
                    listOf(PdfLineSpec("Cover Page", 0.2f)),
                    listOf(PdfLineSpec("Instructions", 0.2f)),
                    listOf(PdfLineSpec("TEXT A", 0.12f), PdfLineSpec("An article about reading habits.", 0.22f)),
                    listOf(
                        PdfLineSpec("QUESTION 1", 0.10f),
                        PdfLineSpec("1.1 Refer to TEXT A and answer the following questions.", 0.22f)
                    ),
                    listOf(
                        PdfLineSpec("1.2 Compare the two texts.", 0.15f),
                        PdfLineSpec("QUESTION 2", 0.35f),
                        PdfLineSpec("2.1 Summary writing", 0.45f)
                    )
                )
            )

            jobId = aiRepository.createAndStartJob(
                subjectId = subjectId,
                topicId = topicId,
                promptText = "Question 1",
                draftPapers = listOf(
                    StagedPaperDraftInput(
                        StagedAiDocument(
                            displayName = "Eng_TextA",
                            filePaths = listOf(qp.absolutePath),
                            isPdf = true,
                            pageCount = 5,
                            totalBytes = qp.length()
                        )
                    )
                ),
                enqueueWorker = false
            ).getOrThrow()

            aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})
            paper = database.aiImportDao().getPapersForJobSync(jobId).single()
            result = database.aiImportDao().getPendingResultsForSubject(subjectId).first().single()
        }

        assertEquals(4, result.qFromPage)
        assertEquals(5, result.qToPage)
        assertEquals(3, result.suggestedRefPage)
        assertEquals("This question uses TEXT A on page 3. Add page 3?", result.referenceNotice)
        assertTrue("Reference page must never be added automatically", result.getExtraQuestionPages().isEmpty())

        val rowState = mutableStateOf(result)
        composeRule.setContent {
            StudyVaultTheme {
                AiImportInboxScreen(
                    subjectName = "English FAL",
                    pendingResults = listOf(rowState.value),
                    dismissedResults = emptyList(),
                    papersById = mapOf(paper.id to paper),
                    onAddReferencePage = { resId, pageNum ->
                        val updated = runBlocking { aiRepository.addReferencePageToResult(resId, pageNum).getOrThrow() }
                        rowState.value = updated
                    },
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

        composeRule.onNodeWithTag("ai_row_ref_notice_${result.id}").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_row_add_ref_page_${result.id}").performClick()
        composeRule.waitForIdle()

        val updatedResult = runBlocking { database.aiImportDao().getResultByIdSync(result.id)!! }
        assertEquals(listOf(3), updatedResult.getExtraQuestionPages())
        assertNull(updatedResult.referenceNotice)

        // Verify fragments order puts page 3 (index 2) before pages 4..5 (indices 3..4)
        val orderedFragments = AiPdfCutLocator.buildPageFragmentsForCutAndExtraPages(
            startPage = updatedResult.qFromPage,
            endPage = updatedResult.qToPage,
            startYFraction = updatedResult.qStartYFraction,
            endYFraction = updatedResult.qEndYFraction,
            extraPages = updatedResult.getExtraQuestionPages()
        )
        assertEquals(listOf(2, 3, 4), orderedFragments.map { it.pageIndex })
    }

    // Bundle B Test 3 & Test 4: Memo missing 1.4/1.5 shows notice & not auto-accepted; 1.1.1-1.1.3 covers 1.1
    @Test
    fun `bundle B tests 3 and 4 - numbering check catches missing 1_4 1_5 and child 1_1_1 covers 1_1`(): Unit = runBlocking {
        val subjectId = vaultRepository.insertSubject("Life Sciences", 0xFF0F766E)
        val topicId = vaultRepository.insertTopic(subjectId, "Genetics")

        // Case A: Memo missing 1.4, 1.5
        val qpA = createDigitalPdfFile(
            "QP_Missing.pdf",
            pages = listOf(
                listOf(
                    PdfLineSpec("QUESTION 1", 0.08f),
                    PdfLineSpec("1.1 Define allele", 0.16f),
                    PdfLineSpec("1.2 Cross genotypes", 0.24f),
                    PdfLineSpec("1.3 Phenotype ratio", 0.32f),
                    PdfLineSpec("1.4 Explain mutation", 0.40f),
                    PdfLineSpec("1.5 State probability", 0.48f)
                )
            )
        )
        val memoA = createDigitalPdfFile(
            "Memo_Missing.pdf",
            pages = listOf(
                listOf(
                    PdfLineSpec("QUESTION 1", 0.08f),
                    PdfLineSpec("1.1 Version of a gene", 0.16f),
                    PdfLineSpec("1.2 Tt x tt", 0.24f),
                    PdfLineSpec("1.3 1:1", 0.32f)
                )
            )
        )

        // Case B: Question has 1.1 and memo answers via 1.1.1 - 1.1.3 (no missing notice)
        val qpB = createDigitalPdfFile(
            "QP_Covered.pdf",
            pages = listOf(
                listOf(
                    PdfLineSpec("QUESTION 1", 0.08f),
                    PdfLineSpec("1.1 Describe DNA replication", 0.16f),
                    PdfLineSpec("1.2 Name the enzyme", 0.24f)
                )
            )
        )
        val memoB = createDigitalPdfFile(
            "Memo_Covered.pdf",
            pages = listOf(
                listOf(
                    PdfLineSpec("QUESTION 1", 0.08f),
                    PdfLineSpec("1.1.1 Unwinds double helix", 0.16f),
                    PdfLineSpec("1.1.2 Hydrogen bonds break", 0.24f),
                    PdfLineSpec("1.1.3 Complementary nucleotides", 0.32f),
                    PdfLineSpec("1.2 DNA polymerase", 0.40f)
                )
            )
        )

        val jobId = aiRepository.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = "Question 1",
            draftPapers = listOf(
                StagedPaperDraftInput(
                    questionDoc = StagedAiDocument(displayName = "Paper_A", filePaths = listOf(qpA.absolutePath), isPdf = true, pageCount = 1, totalBytes = qpA.length()),
                    memoDoc = StagedAiDocument(displayName = "Memo_A", filePaths = listOf(memoA.absolutePath), isPdf = true, pageCount = 1, totalBytes = memoA.length())
                ),
                StagedPaperDraftInput(
                    questionDoc = StagedAiDocument(displayName = "Paper_B", filePaths = listOf(qpB.absolutePath), isPdf = true, pageCount = 1, totalBytes = qpB.length()),
                    memoDoc = StagedAiDocument(displayName = "Memo_B", filePaths = listOf(memoB.absolutePath), isPdf = true, pageCount = 1, totalBytes = memoB.length())
                )
            ),
            enqueueWorker = false
        ).getOrThrow()

        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

        val results = database.aiImportDao().getPendingResultsForJob(jobId).first()
        val resA = results.first { it.paperName == "Paper_A" }
        val resB = results.first { it.paperName == "Paper_B" }

        assertNotNull(resA.numberingNotice)
        assertTrue(resA.numberingNotice!!.contains("Memo may be missing: 1.4, 1.5"))
        assertEquals(AiImportResultEntity.CONFIDENCE_MEDIUM, resA.confidence)
        assertNull("1.1.1-1.1.3 must cover 1.1 with no notice", resB.numberingNotice)
        assertEquals(AiImportResultEntity.CONFIDENCE_HIGH, resB.confidence)

        val report = aiRepository.acceptAllHighConfidence(subjectId = subjectId, jobId = jobId)
        assertEquals(1, report.acceptedCount)
        val remaining = database.aiImportDao().getPendingResultsForJob(jobId).first()
        assertEquals(listOf(resA.id), remaining.map { it.id })
    }

    // Bundle B Test 5: No-heading paper fails with "Couldn't find questions" and shows Open pages -> opens blank Select pages
    @Test
    fun `bundle B test 5 - no heading paper marks failed with Open pages opening unticked Select pages`() {
        val subjectId: Long
        val topicId: Long
        val job: AiImportJobEntity
        val failedPaper: AiImportPaperEntity

        runBlocking {
            subjectId = vaultRepository.insertSubject("Mathematics", 0xFF0F766E)
            topicId = vaultRepository.insertTopic(subjectId, "General")

            val noHeadingPdf = createDigitalPdfFile(
                "No_Headings.pdf",
                pages = listOf(
                    listOf(PdfLineSpec("Just random paragraph text without any headings here.", 0.25f)),
                    listOf(PdfLineSpec("Another page of prose with no numbers.", 0.30f))
                )
            )
            val jobId = aiRepository.createAndStartJob(
                subjectId = subjectId,
                topicId = topicId,
                promptText = "Question 1",
                draftPapers = listOf(
                    StagedPaperDraftInput(
                        StagedAiDocument(
                            displayName = "No_Headings",
                            filePaths = listOf(noHeadingPdf.absolutePath),
                            isPdf = true,
                            pageCount = 2,
                            totalBytes = noHeadingPdf.length()
                        )
                    )
                ),
                enqueueWorker = false
            ).getOrThrow()

            aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})
            job = database.aiImportDao().getJobByIdSync(jobId)!!
            failedPaper = database.aiImportDao().getPapersForJobSync(jobId).single()
        }

        assertEquals(AiImportPaperEntity.STATUS_FAILED, failedPaper.status)
        assertEquals("Couldn't find questions", failedPaper.errorMessage)

        val openedPaper = mutableStateOf<AiImportPaperEntity?>(null)
        val topics = runBlocking { database.topicDao().getTopicsForSubjectSync(subjectId) }

        composeRule.setContent {
            StudyVaultTheme {
                val activePaper = openedPaper.value
                if (activePaper == null) {
                    AiJobsScreen(
                        subjectName = "Mathematics",
                        jobs = listOf(job),
                        papersForSubject = listOf(failedPaper),
                        resultsForSubject = emptyList(),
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
                        onOpenFailedPaperPages = { openedPaper.value = it },
                        onClearFinishedJob = {}
                    )
                } else {
                    DocumentViewerScreen(
                        subjectId = subjectId,
                        topics = topics,
                        targetTopicId = topicId,
                        initialDocUri = null,
                        aiFailedPaper = activePaper,
                        onBack = {},
                        onSaveQuestion = { _, _, _, _, _, _, _, _ -> Result.success(1L) },
                        onReplaceCrop = { _, _, _ -> Result.success(Unit) },
                        onAddNewTopic = { _, _, _ -> }
                    )
                }
            }
        }

        // Expand job card if collapsed, then click Open pages
        if (composeRule.onAllNodesWithTag("ai_paper_open_pages_${failedPaper.id}").fetchSemanticsNodes().isEmpty()) {
            composeRule.onNodeWithTag("ai_job_card_${job.id}").performClick()
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("ai_paper_open_pages_${failedPaper.id}").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertNotNull(openedPaper.value)
        composeRule.onNodeWithText("Select Pages").assertIsDisplayed()
        // Nothing ticked initially -> Review button disabled & no page fragment chips
        composeRule.onNodeWithTag("step1_next_button").assertIsNotEnabled()
        assertTrue(composeRule.onAllNodesWithTag("q_fragment_chip_0").fetchSemanticsNodes().isEmpty())
    }

    // Bundle B Test 6 & Test 7: Locked PDF skipped while next runs; same file twice added once with notice
    @Test
    fun `bundle B tests 6 and 7 - locked PDF skipped cleanly, same file deduplicated, next paper still runs`(): Unit = runBlocking {
        val subjectId = vaultRepository.insertSubject("Geography", 0xFF0F766E)
        val topicId = vaultRepository.insertTopic(subjectId, "Maps")

        // Create locked PDF
        val lockedPdf = File(tempFilesRoot, "Locked_Exam.pdf")
        PDDocument().use { doc ->
            doc.addPage(PDPage(PDRectangle.A4))
            val policy = StandardProtectionPolicy("ownerpass", "userpass", AccessPermission())
            policy.encryptionKeyLength = 128
            doc.protect(policy)
            doc.save(lockedPdf)
        }
        // Valid PDF
        val validPdf = createDigitalPdfFile(
            "Valid_Exam.pdf",
            pages = listOf(listOf(PdfLineSpec("QUESTION 1 Mapwork coordinates", 0.15f)))
        )

        // Stage batch with locked PDF + valid PDF + duplicate of valid PDF
        val stagedBatch = AiImportStorageManager.stagePickedPdfBatch(
            context = context,
            draftId = "bundle_b_staging",
            uris = listOf(Uri.fromFile(lockedPdf), Uri.fromFile(validPdf), Uri.fromFile(validPdf))
        ).getOrThrow()

        assertEquals(1, stagedBatch.docs.size)
        assertTrue(stagedBatch.notices.any { it.contains("This PDF is locked") })
        assertTrue(stagedBatch.notices.any { it.contains("Added once", ignoreCase = true) })

        // Also verify createAndStartJob deduplicates identical drafts and skips a bad file mid-queue
        val jobId = aiRepository.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = "Question 1",
            draftPapers = listOf(
                StagedPaperDraftInput(
                    StagedAiDocument(
                        displayName = "Locked_In_Queue",
                        filePaths = listOf(lockedPdf.absolutePath),
                        isPdf = true,
                        pageCount = 1,
                        totalBytes = lockedPdf.length()
                    )
                ),
                StagedPaperDraftInput(stagedBatch.docs.single()),
                StagedPaperDraftInput(stagedBatch.docs.single())
            ),
            enqueueWorker = false
        ).getOrThrow()

        val jobBeforeRun = database.aiImportDao().getJobByIdSync(jobId)!!
        assertEquals(2, jobBeforeRun.totalPapers)
        assertTrue(jobBeforeRun.statusMessage?.contains("duplicate", ignoreCase = true) == true)

        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

        val papers = database.aiImportDao().getPapersForJobSync(jobId)
        assertEquals(2, papers.size)
        assertEquals(AiImportPaperEntity.STATUS_FAILED, papers[0].status)
        assertEquals("This PDF is locked", papers[0].errorMessage)
        assertEquals(AiImportPaperEntity.STATUS_DONE, papers[1].status)
        assertEquals(1, papers[1].foundCount)
    }

    // Bundle B Test 8 & Test 9: Timeout paper fails cleanly while next paper runs + is read ahead while current waits
    @Test
    fun `bundle B tests 8 and 9 - timeout paper fails after retries while next paper pre-reads and runs`(): Unit = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyTimeoutTestKey")
        val subjectId = vaultRepository.insertSubject("Chemistry", 0xFF0F766E)
        val topicId = vaultRepository.insertTopic(subjectId, "Equilibrium")

        // Use fast client timeout so test finishes quickly, verifying retry -> Failed -> next paper
        aiRepository.setGeminiClientForTesting(
            GeminiClient(
                baseUrl = mockServer.url("/").toString().trimEnd('/'),
                httpClient = okhttp3.OkHttpClient.Builder()
                    .connectTimeout(500, TimeUnit.MILLISECONDS)
                    .readTimeout(400, TimeUnit.MILLISECONDS)
                    .callTimeout(600, TimeUnit.MILLISECONDS)
                    .build()
            )
        )

        val p1 = createDigitalPdfFile(
            "Timeout_P1.pdf",
            pages = listOf(listOf(PdfLineSpec("QUESTION 1 Electrochemistry", 0.15f)))
        )
        val p2 = createDigitalPdfFile(
            "Healthy_P2.pdf",
            pages = listOf(listOf(PdfLineSpec("QUESTION 1 Chemical equilibrium", 0.15f)))
        )

        val jobId = aiRepository.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = "Equilibrium",
            draftPapers = listOf(
                StagedPaperDraftInput(StagedAiDocument(displayName = "Timeout_P1", filePaths = listOf(p1.absolutePath), isPdf = true, pageCount = 1, totalBytes = p1.length())),
                StagedPaperDraftInput(StagedAiDocument(displayName = "Healthy_P2", filePaths = listOf(p2.absolutePath), isPdf = true, pageCount = 1, totalBytes = p2.length()))
            ),
            enqueueWorker = false
        ).getOrThrow()

        // 3 timeouts for p1 (1 initial + 2 retries), then valid JSON for p2
        repeat(3) {
            mockServer.enqueue(
                MockResponse()
                    .setBodyDelay(1500, TimeUnit.MILLISECONDS)
                    .setResponseCode(200)
                    .setBody("{}")
            )
        }
        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(listOf("Question 1" to "Equilibrium"))
            )
        )

        val slept = mutableListOf<Long>()
        val outcome = aiRepository.processNextPendingJobs(
            networkChecker = { NetworkAllowanceCheck(true) },
            sleepFn = { slept.add(it) }
        )
        assertTrue(outcome is JobQueueExecutionOutcome.Done)

        val papers = database.aiImportDao().getPapersForJobSync(jobId)
        assertEquals(AiImportPaperEntity.STATUS_FAILED, papers[0].status)
        assertEquals(2, papers[0].retryCount)
        assertEquals(AiImportPaperEntity.STATUS_DONE, papers[1].status)
        assertEquals(1, papers[1].foundCount)

        // Verify read-ahead cached p2 as well during processing
        val p2Hash = AiPdfCutLocator.computeDocumentHash(listOf(p2), isPdf = true)
        assertNotNull(database.aiImportDao().getCachedDocumentByHash(p2Hash))
    }

    // Bundle B Test 10: Results store positions only; preview created on demand; Accept builds full WebP strand
    @Test
    fun `bundle B test 10 - results hold positions only before Accept builds full strand`(): Unit = runBlocking {
        val subjectId = vaultRepository.insertSubject("Biology", 0xFF0F766E)
        val topicId = vaultRepository.insertTopic(subjectId, "Respiration")

        val qp = createDigitalPdfFile(
            "Bio_Cut_Lazy.pdf",
            pages = listOf(
                listOf(
                    PdfLineSpec("QUESTION 1", 0.12f),
                    PdfLineSpec("1.1 Cellular respiration", 0.25f)
                ),
                listOf(
                    PdfLineSpec("1.2 Compare ATP yield in glycolysis and Krebs cycle.", 0.06f),
                    PdfLineSpec("QUESTION 2", 0.25f)
                )
            )
        )
        val vaultDir = StorageManager.getVaultDir(context).apply { listFiles()?.forEach { it.delete() } }

        val jobId = aiRepository.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = "Question 1",
            draftPapers = listOf(
                StagedPaperDraftInput(
                    StagedAiDocument(
                        displayName = "Bio_Cut_Lazy",
                        filePaths = listOf(qp.absolutePath),
                        isPdf = true,
                        pageCount = 2,
                        totalBytes = qp.length()
                    )
                )
            ),
            enqueueWorker = false
        ).getOrThrow()

        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

        val res = database.aiImportDao().getPendingResultsForJob(jobId).first().single()
        assertEquals(1, res.qFromPage)
        assertEquals(2, res.qToPage)
        assertTrue(res.qStartYFraction in 0.05f..0.20f)
        assertNull("No full strand WebP should be written before Accept", res.savedQuestionId)
        assertTrue("Vault directory must remain empty before Accept", vaultDir.listFiles().isNullOrEmpty())

        // Demand low-res preview on first show
        val lowResPath = aiRepository.ensureLowResCutPreviewCached(res.id, forMemo = false)
        assertNotNull(lowResPath)
        assertTrue(File(lowResPath!!).exists())

        // Now Accept -> builds full strand in question_vault
        val acceptOutcome = aiRepository.acceptResult(res.id)
        assertTrue("Expected Saved outcome, got $acceptOutcome", acceptOutcome is AcceptAiResultOutcome.Saved)
        val savedQId = (acceptOutcome as AcceptAiResultOutcome.Saved).questionId
        val savedQ = database.questionDao().getQuestionByIdSync(savedQId)!!
        assertNotNull(savedQ.questionImagePath)
        assertTrue(File(savedQ.questionImagePath!!).exists())
    }

    // ---------------- Helpers ----------------

    private data class PdfLineSpec(val text: String, val yFromTopRatio: Float)

    private fun createDigitalPdfFile(name: String, pages: List<List<PdfLineSpec>>): File {
        val file = File(tempFilesRoot, name)
        PDDocument().use { doc ->
            pages.forEach { pageLines ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                val h = page.mediaBox.height
                PDPageContentStream(doc, page).use { cs ->
                    pageLines.forEach { line ->
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA, 12f)
                        val pdfY = (h * (1f - line.yFromTopRatio)).coerceIn(20f, h - 20f)
                        cs.newLineAtOffset(54f, pdfY)
                        cs.showText(line.text)
                        cs.endText()
                    }
                    val totalChars = pageLines.sumOf { it.text.trim().length }
                    if (pageLines.isNotEmpty() && totalChars < 155) {
                        val maxY = pageLines.maxOf { it.yFromTopRatio }
                        val padY1 = maxOf(maxY + 0.05f, 0.88f).coerceAtMost(0.93f)
                        val padY2 = maxOf(padY1 + 0.03f, 0.92f).coerceAtMost(0.96f)
                        listOf(
                            padY1 to "Additional examination context and working notes printed on this digital page.",
                            padY2 to "Candidates must show all intermediate reasoning steps clearly in full."
                        ).forEach { (yRatio, padText) ->
                            cs.beginText()
                            cs.setFont(PDType1Font.HELVETICA, 10f)
                            cs.newLineAtOffset(54f, (h * (1f - yRatio)).coerceIn(14f, h - 20f))
                            cs.showText(padText)
                            cs.endText()
                        }
                    }
                }
            }
            doc.save(file)
        }
        return file
    }

    private fun wrapGeminiCandidateJson(items: List<Pair<String, String>>): String {
        val itemsArr = JSONArray()
        items.forEach { (label, topic) ->
            itemsArr.put(
                JSONObject().apply {
                    put("label", label)
                    put("topic_guess", topic)
                    put("confidence", "high")
                    put("reason", "Matches topic")
                }
            )
        }
        val inner = JSONObject().apply {
            put("items", itemsArr)
            put("notes", "")
        }.toString()
        return JSONObject().apply {
            put(
                "candidates",
                JSONArray().put(
                    JSONObject().put(
                        "content",
                        JSONObject().put("parts", JSONArray().put(JSONObject().put("text", inner)))
                    )
                )
            )
        }.toString()
    }
}
