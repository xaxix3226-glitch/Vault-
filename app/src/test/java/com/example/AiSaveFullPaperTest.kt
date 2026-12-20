package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.data.ai.AiImportRepository
import com.example.data.ai.AiKeyStoreManager
import com.example.data.ai.AiPdfCutLocator
import com.example.data.ai.AiSettingsState
import com.example.data.ai.GeminiClient
import com.example.data.ai.NetworkAllowanceCheck
import com.example.data.ai.StagedAiDocument
import com.example.data.ai.StagedPaperDraftInput
import com.example.data.local.AppDatabase
import com.example.data.local.entity.AiImportJobEntity
import com.example.data.local.entity.AiImportPaperEntity
import com.example.data.local.entity.PaperEntity
import com.example.data.local.entity.PaperFolderEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.repository.StudyVaultRepository
import com.example.data.util.ImageProcessingUtils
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
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [36],
    qualifiers = "w411dp-h891dp",
    shadows = [TestShadowPdfRenderer::class, TestShadowPdfRendererPage::class]
)
class AiSaveFullPaperTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var vaultRepository: StudyVaultRepository
    private lateinit var aiRepository: AiImportRepository
    private lateinit var mockServer: MockWebServer
    private lateinit var tempRoot: File

    @Before
    fun setup() {
        AppDatabase.closeAndResetInstance()
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        AiKeyStoreManager.setTestPrefsOverride(null)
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

        tempRoot = File(context.cacheDir, "ai_save_full_paper_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        runCatching { mockServer.shutdown() }
        runCatching { database.close() }
        runCatching { tempRoot.deleteRecursively() }
        AppDatabase.closeAndResetInstance()
    }

    private fun createSyntheticPdf(fileName: String, lines: List<String>): StagedAiDocument {
        val file = File(tempRoot, fileName)
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(50f, 750f)
                lines.forEach { line ->
                    cs.showText(line)
                    cs.newLineAtOffset(0f, -18f)
                }
                cs.endText()
            }
            doc.save(file)
        }
        val hash = ImageProcessingUtils.computeFileSha256(file.absolutePath).orEmpty()
        return StagedAiDocument(
            displayName = fileName,
            filePaths = listOf(file.absolutePath),
            isPdf = true,
            pageCount = 1,
            totalBytes = file.length(),
            sha256Hash = hash
        )
    }

    private suspend fun seedSubjectAndTopic(): Triple<Long, Long, Long> {
        val subjectId = database.subjectDao().insertSubject(
            SubjectEntity(name = "Physical Sciences", color = 0xFF006D77)
        )
        val topicId = database.topicDao().insertTopic(
            TopicEntity(subjectId = subjectId, name = "Mechanics", color = 0xFF2A9D8F)
        )
        val folderId = database.paperFolderDao().insertFolder(
            PaperFolderEntity(subjectId = subjectId, name = "Finals", createdAt = 100L)
        )
        return Triple(subjectId, topicId, folderId)
    }

    @Test
    fun `check memos shows switches off by default, select all, clear, and shared folder picker once`() {
        val subject = SubjectEntity(id = 1L, name = "Maths", color = 0xFF006D77)
        val topic = TopicEntity(id = 10L, subjectId = 1L, name = "Algebra", color = 0xFF2A9D8F)
        val f1 = PaperFolderEntity(id = 100L, subjectId = 1L, name = "June exams", createdAt = 1L)
        val f2 = PaperFolderEntity(id = 101L, subjectId = 1L, name = "Finals", createdAt = 2L)

        val p1 = createSyntheticPdf("Maths_2023_P1.pdf", listOf("QUESTION 1", "Solve for x in the quadratic equation below for 4 marks."))
        val m1 = createSyntheticPdf("Maths_2023_P1_Memo.pdf", listOf("QUESTION 1", "x = 2 or x = -3."))
        val p2 = createSyntheticPdf("Maths_2022_P2.pdf", listOf("QUESTION 1", "Find the gradient of line AB passing through the given points."))

        var capturedFolderId: Long? = null
        var capturedDrafts: List<StagedPaperDraftInput> = emptyList()

        composeRule.setContent {
            StudyVaultTheme {
                AiImportFlowScreen(
                    subjectId = subject.id,
                    subject = subject,
                    topics = listOf(topic),
                    initialTopicId = topic.id,
                    aiSettings = AiSettingsState(consentAccepted = true, tesseractPromptHandled = true, notificationPermissionAsked = true),
                    initialDraftPapers = listOf(
                        StagedPaperDraftInput(questionDoc = p1, memoDoc = m1),
                        StagedPaperDraftInput(questionDoc = p2, memoDoc = null)
                    ),
                    paperFolders = listOf(f1, f2),
                    initialPaperFolderId = f1.id,
                    onBack = {},
                    onAddNewTopic = { _, _, _ -> },
                    onAcceptPrivacyConsent = {},
                    onStartJob = { _, _, _, _, cb -> cb(Result.success(1L)) },
                    onStartJobWithFullPaperSave = { _, _, _, _, drafts, folderId, cb ->
                        capturedDrafts = drafts
                        capturedFolderId = folderId
                        cb(Result.success(1L))
                    }
                )
            }
        }

        // Open Check memos screen
        composeRule.onNodeWithTag("ai_flow_lazy_list").performScrollToNode(hasTestTag("ai_check_memos_row"))
        composeRule.onNodeWithTag("ai_check_memos_row").performClick()

        composeRule.onNodeWithText("Check memos").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_save_full_paper_switch_0").assertIsOff()
        composeRule.onNodeWithTag("ai_check_memos_list").performScrollToNode(hasTestTag("ai_save_full_paper_switch_1"))
        composeRule.onNodeWithTag("ai_save_full_paper_switch_1").assertIsOff()

        // Select all enables both switches (matched and no-memo)
        composeRule.onNodeWithTag("ai_check_memos_list").performScrollToNode(hasTestTag("ai_check_memos_select_all"))
        composeRule.onNodeWithTag("ai_check_memos_select_all").performClick()
        composeRule.onNodeWithTag("ai_save_full_paper_switch_0").assertIsOn()
        composeRule.onNodeWithTag("ai_check_memos_list").performScrollToNode(hasTestTag("ai_save_full_paper_switch_1"))
        composeRule.onNodeWithTag("ai_save_full_paper_switch_1").assertIsOn()

        // Clear turns both off
        composeRule.onNodeWithTag("ai_check_memos_list").performScrollToNode(hasTestTag("ai_check_memos_clear_all"))
        composeRule.onNodeWithTag("ai_check_memos_clear_all").performClick()
        composeRule.onNodeWithTag("ai_save_full_paper_switch_0").assertIsOff()

        // Turn ON only pair 0, edit its name, and select folder "Finals" once
        composeRule.onNodeWithTag("ai_check_memos_list").performScrollToNode(hasTestTag("ai_save_full_paper_switch_0"))
        composeRule.onNodeWithTag("ai_save_full_paper_switch_0").performClick()
        composeRule.onNodeWithTag("ai_save_full_paper_name_0").performTextClearance()
        composeRule.onNodeWithTag("ai_save_full_paper_name_0").performTextInput("My 2023 Algebra Paper")

        composeRule.onNodeWithTag("ai_check_memos_list").performScrollToNode(hasTestTag("ai_check_memos_folder_picker_card"))
        composeRule.onNodeWithTag("ai_paper_folder_chip_${f2.id}").performClick()
        composeRule.onAllNodesWithText("New folder").fetchSemanticsNodes().let { assertEquals(1, it.size) }

        composeRule.onNodeWithTag("ai_check_memos_looks_right_button").performClick()

        // Enter request & run job
        composeRule.onNodeWithTag("ai_flow_lazy_list").performScrollToNode(hasTestTag("ai_request_text_field"))
        composeRule.onNodeWithTag("ai_request_text_field").performTextInput("Question 1")
        composeRule.onNodeWithTag("ai_flow_lazy_list").performScrollToNode(hasTestTag("ai_start_job_button"))
        composeRule.onNodeWithTag("ai_start_job_button").performClick()

        assertEquals(f2.id, capturedFolderId)
        assertEquals(2, capturedDrafts.size)
        assertTrue(capturedDrafts[0].saveAsFullPaper)
        assertEquals("My 2023 Algebra Paper", capturedDrafts[0].customPaperName)
        assertEquals(2023, capturedDrafts[0].paperYear)
        assertFalse(capturedDrafts[1].saveAsFullPaper)
    }

    @Test
    fun `background job saves selected full papers with and without memo for number request`() {
        runBlocking {
        val (subjectId, topicId, folderId) = seedSubjectAndTopic()

        val p1 = createSyntheticPdf(
            "Physics_2023_P1.pdf",
            listOf(
                "QUESTION 1",
                "A 5 kg object rests on a smooth horizontal surface. Calculate the acceleration when a horizontal force of 20 N is applied to the object for 10 seconds along the track."
            )
        )
        val m1 = createSyntheticPdf(
            "Physics_2023_P1_Memo.pdf",
            listOf(
                "QUESTION 1",
                "Fnet = ma, therefore 20 = 5a and acceleration a = 4 m/s^2 to the right. Marking guideline awards 1 mark for formula, 1 mark for substitution and 1 mark for the final answer."
            )
        )
        val p2 = createSyntheticPdf(
            "Physics_2022_P2.pdf",
            listOf(
                "QUESTION 1",
                "Define the term oxidation in terms of electron transfer and write down the balanced half-reaction for the reduction of copper ions in an aqueous solution during electrolysis."
            )
        )
        val p3 = createSyntheticPdf(
            "Physics_2021_P1.pdf",
            listOf(
                "QUESTION 1",
                "State Newton's second law of motion in words and explain why a passenger leans forward when a moving bus suddenly applies its brakes on a straight horizontal road."
            )
        )
        val m3 = createSyntheticPdf(
            "Physics_2021_P1_Memo.pdf",
            listOf(
                "QUESTION 1",
                "When a net force acts on an object, the object accelerates in the direction of the net force. Acceleration is directly proportional to net force and inversely proportional to mass."
            )
        )
        val p4 = createSyntheticPdf(
            "Physics_2020_P1.pdf",
            listOf(
                "QUESTION 1",
                "This paper is only used for the AI job and should NOT be saved into the Papers section because its switch was left off by the user."
            )
        )

        val jobId = aiRepository.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = "Question 1",
            draftPapers = listOf(
                StagedPaperDraftInput(questionDoc = p1, memoDoc = m1, saveAsFullPaper = true),
                StagedPaperDraftInput(questionDoc = p2, memoDoc = null, saveAsFullPaper = true, customPaperName = "Custom 2022 Chemistry"),
                StagedPaperDraftInput(questionDoc = p3, memoDoc = m3, saveAsFullPaper = true),
                StagedPaperDraftInput(questionDoc = p4, memoDoc = null, saveAsFullPaper = false)
            ),
            fullPaperFolderId = folderId,
            enqueueWorker = false
        ).getOrThrow()

        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) })

        val savedPapers = database.paperDao().getPapersForSubjectSync(subjectId)
        assertEquals(3, savedPapers.size)

        val saved2023 = savedPapers.first { it.paperYear == 2023 }
        assertEquals(folderId, saved2023.folderId)
        assertEquals("Physics 2023 P1", saved2023.name)
        assertTrue(saved2023.hasMemo())
        assertTrue(File(saved2023.paperPdfPath).exists())
        assertTrue(File(saved2023.memoPdfPath!!).exists())

        val saved2022 = savedPapers.first { it.paperYear == 2022 }
        assertEquals("Custom 2022 Chemistry", saved2022.name)
        assertFalse(saved2022.hasMemo())
        assertNull(saved2022.memoPdfPath)

        val saved2021 = savedPapers.first { it.paperYear == 2021 }
        assertTrue(saved2021.hasMemo())

        val updatedJob = database.aiImportDao().getJobByIdSync(jobId)!!
        assertEquals(3, updatedJob.savedFullPapersCount)
        assertEquals(0, updatedJob.skippedFullPapersCount)

        // Verify AiJobsScreen displays "3 papers saved"
        val jobPapers = database.aiImportDao().getPapersForJobSync(jobId)
        composeRule.setContent {
            StudyVaultTheme {
                AiJobsScreen(
                    subjectName = "Physical Sciences",
                    jobs = listOf(updatedJob),
                    papersForSubject = jobPapers,
                    resultsForSubject = emptyList(),
                    topics = listOf(TopicEntity(id = topicId, subjectId = subjectId, name = "Mechanics", color = 0xFF2A9D8F)),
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
        composeRule.onNodeWithText("3 papers saved").assertIsDisplayed()
        }
    }

    @Test
    fun `topic job saves full papers even when offline and when Gemini finds nothing`() {
        runBlocking {
        val (subjectId, topicId, folderId) = seedSubjectAndTopic()
        AiKeyStoreManager.saveApiKey(context, "fake-key-for-test")

        val p1 = createSyntheticPdf(
            "Science_2024_P1.pdf",
            listOf(
                "QUESTION 1",
                "Write down the definition of impulse and calculate the average net force exerted on a cricket ball of mass 0.16 kg that is brought to rest in 0.04 seconds from 25 m/s."
            )
        )

        // 1. Offline topic job: networkChecker returns false, yet full paper STILL saves in background!
        val offlineJobId = aiRepository.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = "Nuclear physics",
            draftPapers = listOf(
                StagedPaperDraftInput(questionDoc = p1, memoDoc = null, saveAsFullPaper = true)
            ),
            fullPaperFolderId = folderId,
            enqueueWorker = false
        ).getOrThrow()

        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(false, "Offline") })

        val afterOffline = database.paperDao().getPapersForSubjectSync(subjectId)
        assertEquals(1, afterOffline.size)
        assertEquals(2024, afterOffline.first().paperYear)
        val offlineJob = database.aiImportDao().getJobByIdSync(offlineJobId)!!
        assertEquals(1, offlineJob.savedFullPapersCount)
        assertEquals(AiImportJobEntity.STATUS_PAUSED_NETWORK, offlineJob.status)

        // Cancel offline job so the second processNextPendingJobs call only executes zeroFoundJobId
        aiRepository.cancelJob(offlineJobId)

        // 2. Online topic job with Gemini returning 0 items still saves the full paper!
        mockServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"candidates":[{"content":{"parts":[{"text":"{\"items\":[],\"notes\":\"None found\"}"}]}}]}""")
        )
        val p2 = createSyntheticPdf(
            "Science_2023_P2.pdf",
            listOf(
                "QUESTION 1",
                "Explain Le Chatelier's principle and predict what happens to the equilibrium yield of ammonia when the pressure inside a closed reaction vessel is increased at constant temperature."
            )
        )
        val zeroFoundJobId = aiRepository.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = "Quantum optics",
            draftPapers = listOf(
                StagedPaperDraftInput(questionDoc = p2, memoDoc = null, saveAsFullPaper = true)
            ),
            fullPaperFolderId = folderId,
            enqueueWorker = false
        ).getOrThrow()

        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) })

        assertEquals(2, database.paperDao().getPapersForSubjectSync(subjectId).size)
        assertEquals(1, database.aiImportDao().getJobByIdSync(zeroFoundJobId)!!.savedFullPapersCount)
        }
    }

    @Test
    fun `duplicate paper and memo are skipped as Already in Papers without overwriting or deleting`() {
        runBlocking {
        val (subjectId, topicId, folderId) = seedSubjectAndTopic()

        val p1 = createSyntheticPdf(
            "Maths_2023_P1.pdf",
            listOf("QUESTION 1", "Solve the following algebraic equation for x and verify both solutions by substituting back into the original quadratic expression shown above.")
        )
        val m1 = createSyntheticPdf(
            "Maths_2023_P1_Memo.pdf",
            listOf("QUESTION 1", "Factorise cleanly as (x - 4)(x + 2) = 0, so x = 4 or x = -2. Allocate one mark for standard form, one mark for factors and one mark for both roots.")
        )

        // Save first time
        val job1Id = aiRepository.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = "Question 1",
            draftPapers = listOf(StagedPaperDraftInput(questionDoc = p1, memoDoc = m1, saveAsFullPaper = true, customPaperName = "Original Saved Name")),
            fullPaperFolderId = folderId,
            enqueueWorker = false
        ).getOrThrow()
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) })

        val firstSaved = database.paperDao().getPapersForSubjectSync(subjectId).single()
        val firstId = firstSaved.id

        // Simulate that the active paper was compressed (active hash changed, original hash retained in Trash)
        val originalHash = firstSaved.sha256Hash
        database.paperDao().insertPaper(
            firstSaved.copy(
                id = 0,
                name = "${firstSaved.name} (Original uncompressed)",
                deletedAt = System.currentTimeMillis()
            )
        )
        database.paperDao().updatePaperPdfFile(
            id = firstSaved.id,
            path = firstSaved.paperPdfPath,
            sizeBytes = firstSaved.paperSizeBytes - 10,
            pageCount = firstSaved.pageCount,
            hash = "compressed_fake_hash_123456"
        )

        // Try saving the exact same paper + memo again in a second job
        val p1Copy = createSyntheticPdf("Maths_2023_P1_copy.pdf", listOf("QUESTION 1", "Different text just placeholder")).let {
            val copyFile = File(tempRoot, "Maths_2023_P1_exact_copy.pdf")
            File(p1.filePaths.first()).copyTo(copyFile, overwrite = true)
            it.copy(
                displayName = copyFile.name,
                filePaths = listOf(copyFile.absolutePath),
                sha256Hash = originalHash
            )
        }
        val m1Copy = m1.let {
            val copyFile = File(tempRoot, "Maths_2023_P1_Memo_exact_copy.pdf")
            File(m1.filePaths.first()).copyTo(copyFile, overwrite = true)
            it.copy(displayName = copyFile.name, filePaths = listOf(copyFile.absolutePath))
        }

        val job2Id = aiRepository.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = "Question 1",
            draftPapers = listOf(StagedPaperDraftInput(questionDoc = p1Copy, memoDoc = m1Copy, saveAsFullPaper = true, customPaperName = "Should Not Overwrite")),
            fullPaperFolderId = folderId,
            enqueueWorker = false
        ).getOrThrow()
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) })

        val activeAfter = database.paperDao().getPapersForSubjectSync(subjectId)
        assertEquals(1, activeAfter.size)
        assertEquals(firstId, activeAfter.single().id)
        assertEquals("Original Saved Name", activeAfter.single().name)

        val job2 = database.aiImportDao().getJobByIdSync(job2Id)!!
        assertEquals(0, job2.savedFullPapersCount)
        assertEquals(1, job2.skippedFullPapersCount)
        val job2Papers = database.aiImportDao().getPapersForJobSync(job2Id)
        assertEquals(AiImportPaperEntity.SAVE_STATUS_ALREADY_IN_PAPERS, job2Papers.single().fullPaperSaveStatus)

        // Verify AiJobsScreen displays "Already in Papers"
        composeRule.setContent {
            StudyVaultTheme {
                AiJobsScreen(
                    subjectName = "Physical Sciences",
                    jobs = listOf(job2),
                    papersForSubject = job2Papers,
                    resultsForSubject = emptyList(),
                    topics = listOf(TopicEntity(id = topicId, subjectId = subjectId, name = "Mechanics", color = 0xFF2A9D8F)),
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
        composeRule.onNodeWithTag("ai_job_full_papers_summary_$job2Id").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_job_full_papers_summary_$job2Id").assertTextContains("Already in Papers")

        // If user deletes the active paper to Trash, saving it again succeeds cleanly
        database.paperDao().softDeletePaperById(firstId, System.currentTimeMillis())
        val job3Id = aiRepository.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = "Question 1",
            draftPapers = listOf(StagedPaperDraftInput(questionDoc = p1Copy, memoDoc = m1Copy, saveAsFullPaper = true)),
            fullPaperFolderId = folderId,
            enqueueWorker = false
        ).getOrThrow()
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) })
        assertEquals(1, database.paperDao().getPapersForSubjectSync(subjectId).size)
        assertEquals(1, database.aiImportDao().getJobByIdSync(job3Id)!!.savedFullPapersCount)
        }
    }

    @Test
    fun `migration 25 to 26 adds full paper columns cleanly`() {
        val dbFile = File(tempRoot, "migration_25_26_test.db")
        val callback = object : SupportSQLiteOpenHelper.Callback(25) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE `ai_import_jobs` (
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
                        `pauseRequested` INTEGER NOT NULL DEFAULT 0,
                        `pausedUntilEpochMs` INTEGER DEFAULT NULL,
                        `deletedAt` INTEGER DEFAULT NULL,
                        `promptRequestsJson` TEXT DEFAULT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE `ai_import_papers` (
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
                        `foundCount` INTEGER NOT NULL DEFAULT 0,
                        `outlineSummary` TEXT DEFAULT NULL,
                        `readEngineLabel` TEXT DEFAULT NULL,
                        `secondsPerPage` REAL DEFAULT NULL
                    )
                    """.trimIndent()
                )
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbFile.absolutePath)
                .callback(callback)
                .build()
        )
        val rawDb = helper.writableDatabase
        AppDatabase.MIGRATION_25_26.migrate(rawDb)
        rawDb.close()

        val verify = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        val jobCols = verify.rawQuery("PRAGMA table_info(ai_import_jobs)", null).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(1)) }
        }
        val paperCols = verify.rawQuery("PRAGMA table_info(ai_import_papers)", null).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(1)) }
        }
        verify.close()

        assertTrue(jobCols.containsAll(listOf("fullPaperFolderId", "savedFullPapersCount", "skippedFullPapersCount")))
        assertTrue(paperCols.containsAll(listOf("saveAsFullPaper", "saveFolderId", "customPaperName", "fullPaperSaveStatus", "savedFullPaperId")))
    }
}

@Implements(android.graphics.pdf.PdfRenderer::class)
class TestShadowPdfRenderer {
    private var pages: Int = 1

    @Implementation
    fun __constructor__(input: android.os.ParcelFileDescriptor) {
        pages = 1
    }

    @Implementation
    fun getPageCount(): Int = pages

    @Implementation
    fun openPage(index: Int): android.graphics.pdf.PdfRenderer.Page {
        return Shadow.newInstanceOf(android.graphics.pdf.PdfRenderer.Page::class.java)
    }

    @Implementation
    fun close() = Unit
}

@Implements(android.graphics.pdf.PdfRenderer.Page::class)
class TestShadowPdfRendererPage {
    @Implementation
    fun getWidth(): Int = 595

    @Implementation
    fun getHeight(): Int = 842

    @Implementation
    fun render(
        destination: android.graphics.Bitmap,
        destClip: android.graphics.Rect?,
        transform: android.graphics.Matrix?,
        renderMode: Int
    ) {
        destination.eraseColor(android.graphics.Color.WHITE)
    }

    @Implementation
    fun close() = Unit
}
