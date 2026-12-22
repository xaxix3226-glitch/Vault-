package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.data.ai.AiImportQueueManager
import com.example.data.ai.AiImportRepository
import com.example.data.ai.AiImportStorageManager
import com.example.data.ai.AiKeyStoreManager
import com.example.data.ai.AiPdfCutLocator
import com.example.data.ai.AiQuestionFinder
import com.example.data.ai.AiSettingsState
import com.example.data.ai.ExtractedPaperDocument
import com.example.data.ai.NetworkAllowanceCheck
import com.example.data.ai.PaperPageText
import com.example.data.ai.PaperTextLine
import com.example.data.local.AppDatabase
import com.example.data.local.entity.AiImportJobEntity
import com.example.data.local.entity.AiImportPaperEntity
import com.example.data.local.entity.AiImportResultEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.repository.StudyVaultRepository
import com.example.data.util.ImageProcessingUtils
import com.example.ui.components.AiImportSettingsCard
import com.example.ui.components.AiKeyTestUiState
import com.example.ui.screens.AiImportInboxScreen
import com.example.ui.theme.StudyVaultTheme
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class OfflineNumberJobsAndSmartTrimTest {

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
        PDFBoxResourceLoader.init(context)
        AiKeyStoreManager.setTestPrefsOverride(null)
        AiKeyStoreManager.saveApiKey(context, "")
        AiKeyStoreManager.setWifiOnly(context, false)
        AiKeyStoreManager.setCutQuestionsAutomatically(context, true)
        AiKeyStoreManager.setTrimEmptySpaceAutomatically(context, true)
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
        tempFilesRoot = File(context.cacheDir, "offline_smart_trim_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        AiPdfCutLocator.setOcrRecognizerForTesting(null)
        AiPdfCutLocator.setTesseractRecognizerForTesting(null)
        AiPdfCutLocator.resetReadCounters()
        AiKeyStoreManager.setTestPrefsOverride(null)
        database.close()
        AppDatabase.closeAndResetInstance()
        tempFilesRoot.deleteRecursively()
    }

    @Test
    fun `isNumberOnlyJob distinguishes pure number jobs from topic and mixed jobs`() {
        assertTrue(AiQuestionFinder.isNumberOnlyJob("Question 1"))
        assertTrue(AiQuestionFinder.isNumberOnlyJob("1.2"))
        assertTrue(AiQuestionFinder.isNumberOnlyJob("1 to 3"))
        assertTrue(AiQuestionFinder.isNumberOnlyJob("Question 1, Question 2", """["Question 1","Question 2"]"""))

        assertFalse(AiQuestionFinder.isNumberOnlyJob("Newtons laws"))
        assertFalse(AiQuestionFinder.isNumberOnlyJob("Question 1, Optics", """["Question 1","Optics"]"""))
        assertFalse(AiQuestionFinder.isNumberOnlyJob(""))
    }

    @Test
    fun `enqueueProcessing queues number-only jobs with no network requirement and respects wifi-only for topic jobs`() {
        val appDb = AppDatabase.getInstance(context)
        val wm = WorkManager.getInstance(context)

        runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            val subjectId = appDb.subjectDao().insertSubject(SubjectEntity(name = "Physics", color = 0xFF00695C))
            val topicId = appDb.topicDao().insertTopic(TopicEntity(subjectId = subjectId, name = "Mechanics"))

            // Queue ONLY a number-only job while Wi-Fi-only is ON
            AiKeyStoreManager.setWifiOnly(context, true)
            appDb.aiImportDao().insertJob(
                AiImportJobEntity(
                    subjectId = subjectId,
                    topicId = topicId,
                    promptText = "Question 1",
                    modelId = "gemini-2.5-flash",
                    status = AiImportJobEntity.STATUS_QUEUED,
                    statusMessage = AiImportJobEntity.MESSAGE_WAITING_IN_LINE,
                    totalPapers = 1
                )
            )
            AiImportQueueManager.enqueueProcessing(context, replaceExisting = true)

            val offlineWork = wm.getWorkInfosForUniqueWork(AiImportQueueManager.UNIQUE_OFFLINE_WORK_NAME).get()
            val networkWorkBefore = wm.getWorkInfosForUniqueWork(AiImportQueueManager.UNIQUE_WORK_NAME).get()
            assertEquals(1, offlineWork.size)
            assertEquals(NetworkType.NOT_REQUIRED, offlineWork.first().constraints.requiredNetworkType)
            assertTrue("Number-only job must not schedule network work", networkWorkBefore.isEmpty())

            // Now add a topic job while Wi-Fi-only is ON -> UNMETERED constraint
            appDb.aiImportDao().insertJob(
                AiImportJobEntity(
                    subjectId = subjectId,
                    topicId = topicId,
                    promptText = "Projectile motion",
                    modelId = "gemini-2.5-flash",
                    status = AiImportJobEntity.STATUS_QUEUED,
                    statusMessage = AiImportJobEntity.MESSAGE_WAITING_IN_LINE,
                    totalPapers = 1
                )
            )
            AiImportQueueManager.enqueueProcessing(context, replaceExisting = true)
            val networkWorkWifi = wm.getWorkInfosForUniqueWork(AiImportQueueManager.UNIQUE_WORK_NAME).get()
            assertEquals(1, networkWorkWifi.size)
            assertEquals(NetworkType.UNMETERED, networkWorkWifi.first().constraints.requiredNetworkType)

            // Disable Wi-Fi-only -> CONNECTED constraint for topic job
            AiKeyStoreManager.setWifiOnly(context, false)
            AiImportQueueManager.enqueueProcessing(context, replaceExisting = true)
            val networkWorkAny = wm.getWorkInfosForUniqueWork(AiImportQueueManager.UNIQUE_WORK_NAME).get()
            assertEquals(1, networkWorkAny.size)
            assertEquals(NetworkType.CONNECTED, networkWorkAny.first().constraints.requiredNetworkType)
        }
    }

    @Test
    fun `offline queue runs number-only job first even if topic job was queued earlier and ignores missing api key`() {
        val pdfFile = createMultiQuestionPdf("offline_q1_q2.pdf")
        runBlocking {
            val subjectId = database.subjectDao().insertSubject(SubjectEntity(name = "Maths", color = 0xFF1565C0))
            val topicId = database.topicDao().insertTopic(TopicEntity(subjectId = subjectId, name = "Algebra"))

            // Topic job queued FIRST
            val topicJobId = database.aiImportDao().insertJob(
                AiImportJobEntity(
                    subjectId = subjectId,
                    topicId = topicId,
                    promptText = "Quadratics",
                    modelId = "gemini-2.5-flash",
                    status = AiImportJobEntity.STATUS_QUEUED,
                    statusMessage = AiImportJobEntity.MESSAGE_WAITING_IN_LINE,
                    totalPapers = 1,
                    createdAt = 1000L
                )
            )
            database.aiImportDao().insertPapers(
                listOf(
                    AiImportPaperEntity(
                        jobId = topicJobId,
                        displayName = "Paper Topic",
                        questionPathsJson = AiImportPaperEntity.encodePaths(listOf(pdfFile.absolutePath)),
                        questionIsPdf = true,
                        questionPageCount = 2
                    )
                )
            )

            // Number-only job queued SECOND
            val numberJobId = database.aiImportDao().insertJob(
                AiImportJobEntity(
                    subjectId = subjectId,
                    topicId = topicId,
                    promptText = "Question 1",
                    modelId = "gemini-2.5-flash",
                    status = AiImportJobEntity.STATUS_QUEUED,
                    statusMessage = AiImportJobEntity.MESSAGE_WAITING_IN_LINE,
                    totalPapers = 1,
                    createdAt = 2000L
                )
            )
            database.aiImportDao().insertPapers(
                listOf(
                    AiImportPaperEntity(
                        jobId = numberJobId,
                        displayName = "Paper Number",
                        questionPathsJson = AiImportPaperEntity.encodePaths(listOf(pdfFile.absolutePath)),
                        questionIsPdf = true,
                        questionPageCount = 2
                    )
                )
            )

            // Offline AND no API key
            AiKeyStoreManager.saveApiKey(context, "")
            val outcome = aiRepository.processNextPendingJobs(
                networkChecker = { NetworkAllowanceCheck(allowed = false, reason = "Waiting for internet") }
            )

            val numberJob = database.aiImportDao().getJobByIdSync(numberJobId)!!
            val topicJob = database.aiImportDao().getJobByIdSync(topicJobId)!!
            val numberResults = database.aiImportDao().getAllResultsForJobSync(numberJobId)

            assertEquals(AiImportJobEntity.STATUS_COMPLETED, numberJob.status)
            assertTrue("Number-only job must produce results offline", numberResults.isNotEmpty())
            assertEquals(AiImportJobEntity.STATUS_PAUSED_NETWORK, topicJob.status)
            assertEquals("Waiting for internet", topicJob.statusMessage)
            assertTrue(outcome is com.example.data.ai.JobQueueExecutionOutcome.RetryWhenNetworkAvailable)
        }
    }

    @Test
    fun `computeTrimBounds ignores light grey watermark keeps 12px margin preserves internal gap and marks uncertain when clipping content`() {
        val w = 300
        val h = 500
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)

        // Light-grey watermark at top and bottom (should be ignored)
        val watermarkPaint = Paint().apply { color = Color.rgb(210, 210, 210) }
        canvas.drawRect(20f, 15f, 280f, 45f, watermarkPaint)
        canvas.drawRect(20f, 455f, 280f, 485f, watermarkPaint)

        // Real dark ink: Question line at y=120..140, internal gap 140..300, mark "[10]" at y=300..320 bottom-right
        val inkPaint = Paint().apply { color = Color.rgb(20, 20, 20) }
        canvas.drawRect(30f, 120f, 220f, 140f, inkPaint)
        canvas.drawRect(230f, 300f, 275f, 320f, inkPaint)

        val bounds = ImageProcessingUtils.computeTrimBounds(
            source = bmp,
            paddingPx = 12,
            enforceSafetyCheck = true
        )
        assertFalse(bounds.isUncertain)
        assertEquals(108, bounds.topPx) // 120 - 12px margin
        assertEquals(333, bounds.bottomPx) // drawRect includes row 320 -> 320 + 1 + 12px margin (preserves [10] and internal gap!)

        // Protected band that lies in an excluded window triggers "Check trim" safe fallback
        val unsafeBounds = ImageProcessingUtils.computeTrimBounds(
            source = bmp,
            paddingPx = 12,
            minAllowedTopFraction = 0.40f, // would cut off real ink at y=120..140 (0.24..0.28)!
            protectedBands = listOf(ImageProcessingUtils.PageBand(top = 0.24f, bottom = 0.28f)),
            enforceSafetyCheck = true
        )
        assertTrue(unsafeBounds.isUncertain)
        assertEquals("Check trim", unsafeBounds.uncertainReason)
        assertEquals(0f, unsafeBounds.topFraction, 0.001f)
        assertEquals(1f, unsafeBounds.bottomFraction, 0.001f)

        // Public trimWhiteMargins delegates to computeTrimBounds and produces identical cropped height
        val trimmed = ImageProcessingUtils.trimWhiteMargins(bmp, paddingPx = 12)
        assertEquals(bounds.bottomPx - bounds.topPx, trimmed.height)

        bmp.recycle()
        if (trimmed !== bmp) trimmed.recycle()
    }

    @Test
    fun `computeRepeatingHeaderFooterBands removes repeating junk without touching headings or mark allocations`() {
        fun pageLines(page: Int, extraLine: String): PaperPageText {
            return PaperPageText(
                pageNumber = page,
                usedOcr = false,
                lines = listOf(
                    PaperTextLine("p$page-l1", page, 1, "Downloaded from Stanmorephysics.com", 0.02f, 0.045f),
                    PaperTextLine("p$page-l2", page, 2, "QUESTION $page", 0.12f, 0.15f),
                    PaperTextLine("p$page-l3", page, 3, extraLine, 0.30f, 0.33f),
                    PaperTextLine("p$page-l4", page, 4, "[10]", 0.85f, 0.88f),
                    PaperTextLine("p$page-l5", page, 5, "Copyright reserved", 0.93f, 0.95f),
                    PaperTextLine("p$page-l6", page, 6, "Please turn over", 0.955f, 0.975f)
                )
            )
        }
        val pagesList = listOf(
            pageLines(1, "Calculate the velocity."),
            pageLines(2, "Determine the acceleration."),
            pageLines(3, "Draw a free-body diagram.")
        )
        val doc = ExtractedPaperDocument(
            contentHash = "hash_hdr_ftr",
            isPdf = true,
            pageCount = 3,
            usedOcr = false,
            pages = pagesList,
            lineById = pagesList.flatMap { it.lines }.associateBy { it.id }
        )

        val bands = AiPdfCutLocator.computeRepeatingHeaderFooterBands(doc)
        val (p1Hdr, p1Ftr) = bands[1]!!
        assertTrue("Header junk band should exclude Downloaded from...", p1Hdr >= 0.045f)
        assertTrue("Header junk band must NOT reach QUESTION 1 heading", p1Hdr < 0.12f)
        assertTrue("Footer junk band should exclude Copyright / PTO", p1Ftr <= 0.93f)
        assertTrue("Footer junk band must preserve [10] mark allocation", p1Ftr > 0.88f)
    }

    @Test
    fun `smart trim runs during number-only job and caches trimmed preview immediately`() {
        val pdfFile = createMultiQuestionPdf("smart_trim_preview.pdf")
        runBlocking {
            val subjectId = database.subjectDao().insertSubject(SubjectEntity(name = "Physics", color = 0xFF00695C))
            val topicId = database.topicDao().insertTopic(TopicEntity(subjectId = subjectId, name = "Forces"))

            assertTrue("Trim empty space automatically must default ON", AiKeyStoreManager.isTrimEmptySpaceAutomatically(context))

            val jobId = database.aiImportDao().insertJob(
                AiImportJobEntity(
                    subjectId = subjectId,
                    topicId = topicId,
                    promptText = "Question 1",
                    modelId = "gemini-2.5-flash",
                    status = AiImportJobEntity.STATUS_QUEUED,
                    statusMessage = AiImportJobEntity.MESSAGE_WAITING_IN_LINE,
                    totalPapers = 1
                )
            )
            database.aiImportDao().insertPapers(
                listOf(
                    AiImportPaperEntity(
                        jobId = jobId,
                        displayName = "Trim Test Paper",
                        questionPathsJson = AiImportPaperEntity.encodePaths(listOf(pdfFile.absolutePath)),
                        questionIsPdf = true,
                        questionPageCount = 2
                    )
                )
            )

            aiRepository.processNextPendingJobs(
                networkChecker = { NetworkAllowanceCheck(allowed = false, reason = "Waiting for internet") }
            )

            val results = database.aiImportDao().getAllResultsForJobSync(jobId)
            assertEquals(1, results.size)
            val res = results.first()
            assertTrue(
                "Trimmed bounds must be computed during job execution (got trimTop=${res.trimTop}, trimBottom=${res.trimBottom}, needsCheck=${res.needsCheck}, checkMessage=${res.checkMessage}, qFrom=${res.qFromPage}, qTo=${res.qToPage}, qStartY=${res.qStartYFraction}, qEndY=${res.qEndYFraction})",
                res.trimTop > 0f || res.trimBottom < 1f
            )

            val cachedPath = aiRepository.ensureLowResCutPreviewCached(res.id, forMemo = false)
            assertNotNull("Trimmed preview must be generated on demand from precomputed trim bounds", cachedPath)
            assertTrue("Cached preview file must exist on disk", File(cachedPath!!).exists())

            // Toggle OFF persists false
            AiKeyStoreManager.setTrimEmptySpaceAutomatically(context, false)
            assertFalse(AiKeyStoreManager.isTrimEmptySpaceAutomatically(context))
        }
    }

    @Test
    fun `inbox sorts Check trim results first and displays Needs attention badge`() {
        val normalRes = AiImportResultEntity(
            id = 1L,
            jobId = 10L,
            paperItemId = 100L,
            subjectId = 1L,
            topicId = 2L,
            paperName = "Paper Normal",
            questionLabel = "Question 1",
            topicGuess = "",
            qFromPage = 1,
            qToPage = 1,
            confidence = AiImportResultEntity.CONFIDENCE_HIGH,
            reason = "Found on your phone",
            needsCheck = false
        )
        val checkTrimRes = AiImportResultEntity(
            id = 2L,
            jobId = 10L,
            paperItemId = 100L,
            subjectId = 1L,
            topicId = 2L,
            paperName = "Paper Check Trim",
            questionLabel = "Question 2",
            topicGuess = "",
            qFromPage = 1,
            qToPage = 1,
            confidence = AiImportResultEntity.CONFIDENCE_HIGH,
            reason = "Found on your phone",
            needsCheck = true,
            checkMessage = "Check trim",
            isCutUncertain = true
        )

        composeRule.setContent {
            StudyVaultTheme {
                AiImportInboxScreen(
                    subjectName = "Physics",
                    pendingResults = listOf(normalRes, checkTrimRes),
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
        composeRule.waitForIdle()

        val checkTrimBounds = composeRule.onNodeWithTag("ai_inbox_row_2").fetchSemanticsNode().boundsInRoot
        val normalBounds = composeRule.onNodeWithTag("ai_inbox_row_1").fetchSemanticsNode().boundsInRoot
        assertTrue("Check trim card must appear above normal card", checkTrimBounds.top < normalBounds.top)
        composeRule.onNodeWithTag("ai_inbox_needs_attention_2").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_inbox_check_trim_2").assertIsDisplayed()
    }

    @Test
    fun `settings card shows Trim empty space automatically ON by default and toggles`() {
        var latestValue: Boolean? = null
        composeRule.setContent {
            StudyVaultTheme {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    AiImportSettingsCard(
                        aiSettings = AiSettingsState(),
                        initialKeyText = "",
                        keyTestState = AiKeyTestUiState.Idle,
                        onSaveKey = {},
                        onTestKey = {},
                        onSelectModel = {},
                        onToggleWifiOnly = {},
                        onToggleTrimEmptySpaceAutomatically = { latestValue = it },
                        onRemoveKey = {},
                        onDismissModelSwitchedNotice = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Trim empty space automatically").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("ai_trim_empty_space_switch").assertIsOn().performClick()
        assertEquals(false, latestValue)
    }

    private fun createMultiQuestionPdf(name: String): File {
        val file = File(tempFilesRoot, name)
        PDDocument().use { doc ->
            val p1 = PDPage(PDRectangle.A4)
            doc.addPage(p1)
            PDPageContentStream(doc, p1).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 10f)
                cs.newLineAtOffset(50f, 820f)
                cs.showText("Downloaded from Stanmorephysics.com")
                cs.endText()

                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 14f)
                cs.newLineAtOffset(50f, 700f)
                cs.showText("QUESTION 1")
                cs.endText()

                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 11f)
                cs.newLineAtOffset(50f, 670f)
                cs.showText("1.1 Define velocity in words and state its SI unit clearly. [4]")
                cs.endText()

                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 11f)
                cs.newLineAtOffset(50f, 645f)
                cs.showText("1.2 A car accelerates uniformly from rest to 20 m/s in 5 s. Calculate distance. [6]")
                cs.endText()

                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 10f)
                cs.newLineAtOffset(50f, 35f)
                cs.showText("Please turn over")
                cs.endText()
            }

            val p2 = PDPage(PDRectangle.A4)
            doc.addPage(p2)
            PDPageContentStream(doc, p2).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 10f)
                cs.newLineAtOffset(50f, 820f)
                cs.showText("Downloaded from Stanmorephysics.com")
                cs.endText()

                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 14f)
                cs.newLineAtOffset(50f, 700f)
                cs.showText("QUESTION 2")
                cs.endText()

                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 11f)
                cs.newLineAtOffset(50f, 670f)
                cs.showText("2.1 Calculate the net acceleration of the trolley on the rough slope. [6]")
                cs.endText()

                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 11f)
                cs.newLineAtOffset(50f, 645f)
                cs.showText("2.2 Draw a labelled free-body diagram showing all forces acting on the block. [4]")
                cs.endText()

                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 10f)
                cs.newLineAtOffset(50f, 35f)
                cs.showText("Please turn over")
                cs.endText()
            }
            doc.save(file)
        }
        return file
    }
}
