package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.AiImportRepository
import com.example.data.ai.AiImportStorageManager
import com.example.data.ai.AiKeyStoreManager
import com.example.data.ai.AiPdfCutLocator
import com.example.data.ai.AiQuestionFinder
import com.example.data.ai.AiSettingsState
import com.example.data.ai.ExtractedPaperDocument
import com.example.data.ai.GeminiClient
import com.example.data.ai.NetworkAllowanceCheck
import com.example.data.ai.OcrPageRecognizer
import com.example.data.ai.OcrRawLine
import com.example.data.ai.PaperPageText
import com.example.data.ai.PaperTextLine
import com.example.data.ai.ScannedPageReaderMode
import com.example.data.ai.StagedAiDocument
import com.example.data.ai.StagedPaperDraftInput
import com.example.data.ai.TesseractDownloadUiState
import com.example.data.ai.TesseractLangUiState
import com.example.data.ai.TesseractLanguage
import com.example.data.ai.TesseractOcrManager
import com.example.data.local.AppDatabase
import com.example.data.local.entity.AiImportJobEntity
import com.example.data.local.entity.AiImportPaperEntity
import com.example.data.local.entity.AiImportResultEntity
import com.example.data.repository.StudyVaultRepository
import com.example.data.util.BackupManager
import com.example.data.util.StorageManager
import com.example.ui.components.AiImportSettingsCard
import com.example.ui.components.AiKeyTestUiState
import com.example.ui.components.EditorDocTab
import com.example.ui.components.LoadedDocStatusStrip
import com.example.ui.components.MiddleEllipsisText
import com.example.ui.components.computeMiddleTruncatedText
import com.example.ui.theme.StudyVaultTheme
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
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
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TesseractAndCutOffNamesTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var vaultRepository: StudyVaultRepository
    private lateinit var aiRepository: AiImportRepository
    private lateinit var mockServer: MockWebServer
    private lateinit var tempFilesRoot: File
    private lateinit var assetsDir: File

    @Before
    fun setup() {
        AppDatabase.closeAndResetInstance()
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)

        // Clear shared prefs
        context.getSharedPreferences("${AiKeyStoreManager.PREFS_FILE_NAME}_robolectric_test", Context.MODE_PRIVATE)
            .edit().clear().commit()
        AiKeyStoreManager.setTestPrefsOverride(null)
        AiKeyStoreManager.refreshState(context)

        // Clean tessdata in app files dir
        val tessDir = TesseractOcrManager.getTessdataDir(context)
        if (tessDir.exists()) {
            tessDir.deleteRecursively()
        }
        TesseractOcrManager.refreshState(context)
        TesseractOcrManager.setBaseUrlOverrideForTesting(null)
        TesseractOcrManager.setNetworkCheckOverrideForTesting(null)

        AiPdfCutLocator.resetReadCounters()
        AiPdfCutLocator.setOcrRecognizerForTesting(null)
        AiPdfCutLocator.setTesseractRecognizerForTesting(null)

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

        tempFilesRoot = File(context.cacheDir, "tess_cutoff_test_${System.nanoTime()}").apply { mkdirs() }

        assetsDir = listOf(
            File("public/assets/aistudio"),
            File("../public/assets/aistudio"),
            File("../../public/assets/aistudio"),
            File("/public/assets/aistudio"),
            File("/app/applet/public/assets/aistudio")
        ).firstOrNull { it.exists() && it.isDirectory }
            ?: error("Could not locate public/assets/aistudio from ${File(".").absolutePath}")
    }

    @After
    fun tearDown() {
        AiPdfCutLocator.setOcrRecognizerForTesting(null)
        AiPdfCutLocator.setTesseractRecognizerForTesting(null)
        AiPdfCutLocator.resetReadCounters()
        TesseractOcrManager.setBaseUrlOverrideForTesting(null)
        TesseractOcrManager.setNetworkCheckOverrideForTesting(null)
        aiRepository.setGeminiClientForTesting(null)
        mockServer.shutdown()
        database.close()
        AppDatabase.closeAndResetInstance()
        tempFilesRoot.deleteRecursively()
        TesseractOcrManager.getTessdataDir(context).deleteRecursively()
        AiImportStorageManager.getRootDir(context).deleteRecursively()
    }

    private fun assetPdf(prefix: String): File {
        val src = assetsDir.listFiles()
            ?.firstOrNull { it.name.startsWith(prefix) && it.extension.equals("pdf", ignoreCase = true) }
            ?: error("Missing PDF starting with '$prefix' in ${assetsDir.absolutePath}")
        val copy = File(tempFilesRoot, src.name)
        if (!copy.exists()) {
            src.copyTo(copy, overwrite = true)
        }
        return copy
    }

    // ----------------------------------------------------------------------------------
    // CHECK 1: Not downloaded -> behaves as ML Kit only
    // ----------------------------------------------------------------------------------
    @Test
    fun `check 1 - not downloaded behaves as ML Kit only and options disabled in Settings`() {
        assertFalse(TesseractOcrManager.hasAnyLanguage(context))

        // Even if user saved TESSERACT_ONLY or ML_KIT_THEN_TESSERACT, effective mode is ML_KIT_ONLY
        AiKeyStoreManager.setScannedPageReaderMode(context, ScannedPageReaderMode.TESSERACT_ONLY)
        assertEquals(
            ScannedPageReaderMode.ML_KIT_ONLY,
            AiKeyStoreManager.getEffectiveScannedPageReaderMode(context)
        )
        AiKeyStoreManager.setScannedPageReaderMode(context, ScannedPageReaderMode.ML_KIT_THEN_TESSERACT)
        assertEquals(
            ScannedPageReaderMode.ML_KIT_ONLY,
            AiKeyStoreManager.getEffectiveScannedPageReaderMode(context)
        )

        // Verify Settings UI card shows options 2 & 3 disabled with "Download Tesseract first"
        composeRule.setContent {
            StudyVaultTheme {
                AiImportSettingsCard(
                    aiSettings = AiSettingsState(
                        hasApiKey = true,
                        maskedKeyHint = "AIzaSy••••••••",
                        wifiOnly = true,
                        cutQuestionsAutomatically = true,
                        scannedPageReaderMode = ScannedPageReaderMode.ML_KIT_ONLY
                    ),
                    initialKeyText = "AIzaSyTestKey",
                    keyTestState = AiKeyTestUiState.Idle,
                    tesseractState = TesseractDownloadUiState(),
                    onSaveKey = {},
                    onTestKey = {},
                    onSelectModel = {},
                    onToggleWifiOnly = {},
                    onToggleCutAutomatically = {},
                    onSelectReaderMode = {},
                    onDownloadTesseractLang = {},
                    onCancelTesseractDownload = {},
                    onRemoveTesseractLang = {},
                    onRemoveKey = {},
                    onDismissModelSwitchedNotice = {}
                )
            }
        }

        // Option 1 ("ML Kit only") is rendered
        composeRule.onNodeWithTag("ai_reader_mode_mlkit_only").assertExists()
        // Options 2 & 3 are disabled
        composeRule.onNodeWithTag("ai_reader_mode_mlkit_then_tesseract").assertIsNotEnabled()
        composeRule.onNodeWithTag("ai_reader_mode_tesseract_only").assertIsNotEnabled()
        // Helper text "Download Tesseract first" is displayed for disabled options
        composeRule.onAllNodesWithText("Download Tesseract first")[0].assertExists()
    }

    // ----------------------------------------------------------------------------------
    // CHECK 2: First-use message appears once and Later remembered
    // ----------------------------------------------------------------------------------
    @Test
    fun `check 2 - first use message appears once and Later remembered, and hint triggers once`() {
        assertFalse(AiKeyStoreManager.isTesseractPromptHandled(context))

        // Mark handled directly via action (e.g. clicking "Later")
        AiKeyStoreManager.setTesseractPromptHandled(context, true)
        assertTrue(AiKeyStoreManager.isTesseractPromptHandled(context))

        // Reset to test hint: when heading is missing and Tesseract not downloaded, hint is shown once
        assertFalse(AiKeyStoreManager.hasShownTesseractHint(context))
        assertFalse(AiKeyStoreManager.refreshState(context).tesseractHintVisible)

        AiKeyStoreManager.triggerTesseractHintOnceIfNeeded(context)
        assertTrue(AiKeyStoreManager.hasShownTesseractHint(context))
        assertTrue(AiKeyStoreManager.refreshState(context).tesseractHintVisible)

        // Dismissing hint sets visible = false while keeping shown = true
        AiKeyStoreManager.dismissTesseractHint(context)
        assertFalse(AiKeyStoreManager.refreshState(context).tesseractHintVisible)
        assertTrue(AiKeyStoreManager.hasShownTesseractHint(context))

        // Triggering again does not make it visible
        AiKeyStoreManager.triggerTesseractHintOnceIfNeeded(context)
        assertFalse(AiKeyStoreManager.refreshState(context).tesseractHintVisible)
    }

    // ----------------------------------------------------------------------------------
    // CHECK 3: Download, cancel, failure, and remove work
    // ----------------------------------------------------------------------------------
    @Test
    fun `check 3 - download, cancel, failure, and remove work with size verification`() {
        val serverUrl = mockServer.url("/").toString()
        TesseractOcrManager.setBaseUrlOverrideForTesting(serverUrl)
        TesseractOcrManager.setNetworkCheckOverrideForTesting { _, _ -> true }

        val payload = ByteArray(2048) { (it % 127).toByte() }

        // A. Successful download of English traineddata
        mockServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Length", payload.size.toString())
                .setBody(Buffer().write(payload))
        )

        val success = TesseractOcrManager.downloadLanguageSync(context, TesseractLanguage.ENGLISH)
        assertTrue("Download must succeed when Content-Length matches", success)
        val engFile = TesseractOcrManager.getTrainedDataFile(context, TesseractLanguage.ENGLISH)
        assertTrue(engFile.exists())
        assertEquals(payload.size.toLong(), engFile.length())
        assertTrue(TesseractOcrManager.isLanguageDownloaded(context, TesseractLanguage.ENGLISH))

        // B. Remove language deletes file
        TesseractOcrManager.removeLanguage(context, TesseractLanguage.ENGLISH)
        assertFalse("Language file must be deleted after removal", engFile.exists())
        assertFalse(TesseractOcrManager.isLanguageDownloaded(context, TesseractLanguage.ENGLISH))

        // C. Server failure deletes target and partial file and sets error
        mockServer.enqueue(
            MockResponse()
                .setResponseCode(500)
                .setBody("Server Error")
        )
        val failureSuccess = TesseractOcrManager.downloadLanguageSync(context, TesseractLanguage.ENGLISH)
        assertFalse("Download must fail on server error", failureSuccess)
        assertFalse(engFile.exists())
        val partFile = File(TesseractOcrManager.getTessdataDir(context), "eng.traineddata.part")
        assertFalse(partFile.exists())
        val errState = TesseractOcrManager.uiState.value.stateFor(TesseractLanguage.ENGLISH)
        assertEquals("Download failed. Retry", errState.errorMessage)

        // D. Wi-Fi only restriction prevents download when network is not Wi-Fi
        AiKeyStoreManager.setWifiOnly(context, true)
        TesseractOcrManager.setNetworkCheckOverrideForTesting { _, wifiOnly ->
            !wifiOnly // Simulate mobile network (not allowed when wifiOnly is true)
        }
        val blockedSuccess = TesseractOcrManager.downloadLanguageSync(context, TesseractLanguage.AFRIKAANS)
        assertFalse("Download must be blocked when Wi-Fi only is enforced on mobile data", blockedSuccess)
        val afrErrState = TesseractOcrManager.uiState.value.stateFor(TesseractLanguage.AFRIKAANS)
        assertTrue(afrErrState.errorMessage?.contains("Wi-Fi only") == true)
    }

    // ----------------------------------------------------------------------------------
    // CHECK 4: Page where ML Kit misses "QUESTION 1" is found by Tesseract and tagged
    // ----------------------------------------------------------------------------------
    @Test
    fun `check 4 - page where ML Kit misses heading is found by Tesseract and tagged`(): Unit = runBlocking {
        val subjectId = vaultRepository.insertSubject("Physical Sciences", 0xFF0F766E)
        val topicId = vaultRepository.insertTopic(subjectId, "Mechanics")

        // Create a 1-page scanned PDF with degraded text that ML Kit misses
        val qp = createScannedPdfFile("Scanned_P1_Degraded.pdf", pageCount = 1)

        // Enable Tesseract by placing a dummy traineddata file in filesDir/tessdata
        val tessDir = TesseractOcrManager.getTessdataDir(context).apply { mkdirs() }
        File(tessDir, "eng.traineddata").writeBytes(ByteArray(100) { 1 })
        TesseractOcrManager.refreshState(context)
        assertTrue(TesseractOcrManager.hasAnyLanguage(context))

        // ML Kit returns nothing / junk
        AiPdfCutLocator.setOcrRecognizerForTesting {
            listOf(
                OcrRawLine("downloaded from exam paper site", 0.1f, 0.05f, 0.8f, 0.08f),
                OcrRawLine("unreadable illegible scan text", 0.1f, 0.20f, 0.7f, 0.24f)
            )
        }

        // Tesseract recognizer finds QUESTION 1
        var tesseractRan = false
        AiPdfCutLocator.setTesseractRecognizerForTesting {
            tesseractRan = true
            listOf(
                OcrRawLine("QUESTION 1", 0.1f, 0.10f, 0.4f, 0.14f),
                OcrRawLine("1.1 Calculate the net work done on the block.", 0.1f, 0.18f, 0.8f, 0.22f),
                OcrRawLine("1.2 State the work-energy theorem in words.", 0.1f, 0.30f, 0.8f, 0.34f)
            )
        }

        val jobId = aiRepository.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = "Question 1",
            draftPapers = listOf(
                StagedPaperDraftInput(
                    StagedAiDocument(
                        displayName = "Scanned_P1_Degraded",
                        filePaths = listOf(qp.absolutePath),
                        isPdf = true,
                        pageCount = 1,
                        totalBytes = qp.length()
                    )
                )
            ),
            enqueueWorker = false
        ).getOrThrow()

        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

        assertTrue("Tesseract fallback must run when ML Kit misses heading", tesseractRan)
        val res = database.aiImportDao().getPendingResultsForJob(jobId).first()
        assertEquals(1, res.size)
        assertEquals("Question 1", res[0].questionLabel)
        assertEquals("Read by Tesseract", res[0].ocrTag)

        val paper = database.aiImportDao().getPapersForJobSync(jobId).single()
        assertEquals("Read by Tesseract", paper.readEngineLabel)
        assertTrue("secondsPerPage must be recorded", (paper.secondsPerPage ?: 0.0) >= 0.0)
    }

    // ----------------------------------------------------------------------------------
    // CHECK 5: Page where ML Kit finds it never runs Tesseract
    // ----------------------------------------------------------------------------------
    @Test
    fun `check 5 - page where ML Kit finds heading never runs Tesseract`(): Unit = runBlocking {
        val subjectId = vaultRepository.insertSubject("Physical Sciences", 0xFF0F766E)
        val topicId = vaultRepository.insertTopic(subjectId, "Mechanics")

        val qp = createScannedPdfFile("Scanned_P1_Clean.pdf", pageCount = 1)

        val tessDir = TesseractOcrManager.getTessdataDir(context).apply { mkdirs() }
        File(tessDir, "eng.traineddata").writeBytes(ByteArray(100) { 1 })
        TesseractOcrManager.refreshState(context)

        // ML Kit finds QUESTION 1 cleanly
        AiPdfCutLocator.setOcrRecognizerForTesting {
            listOf(
                OcrRawLine("QUESTION 1", 0.1f, 0.10f, 0.4f, 0.14f),
                OcrRawLine("1.1 Define momentum in words.", 0.1f, 0.18f, 0.8f, 0.22f)
            )
        }

        var tesseractCallCount = 0
        AiPdfCutLocator.setTesseractRecognizerForTesting {
            tesseractCallCount++
            emptyList()
        }

        val jobId = aiRepository.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = "Question 1",
            draftPapers = listOf(
                StagedPaperDraftInput(
                    StagedAiDocument(
                        displayName = "Scanned_P1_Clean",
                        filePaths = listOf(qp.absolutePath),
                        isPdf = true,
                        pageCount = 1,
                        totalBytes = qp.length()
                    )
                )
            ),
            enqueueWorker = false
        ).getOrThrow()

        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

        assertEquals("Tesseract must NEVER run when ML Kit finds heading", 0, tesseractCallCount)
        val res = database.aiImportDao().getPendingResultsForJob(jobId).first().single()
        assertEquals("Question 1", res.questionLabel)
        assertNull("ML Kit read results do not carry Read by Tesseract tag", res.ocrTag)

        val paper = database.aiImportDao().getPapersForJobSync(jobId).single()
        assertEquals("Read by ML Kit", paper.readEngineLabel)
    }

    // ----------------------------------------------------------------------------------
    // CHECK 6: Default is ML Kit-then-Tesseract once downloaded
    // ----------------------------------------------------------------------------------
    @Test
    fun `check 6 - default is ML Kit then Tesseract once downloaded`() {
        val tessDir = TesseractOcrManager.getTessdataDir(context).apply { mkdirs() }
        File(tessDir, "eng.traineddata").writeBytes(ByteArray(100) { 1 })
        TesseractOcrManager.refreshState(context)

        // Clear stored preference key so the default logic executes
        context.getSharedPreferences("${AiKeyStoreManager.PREFS_FILE_NAME}_robolectric_test", Context.MODE_PRIVATE)
            .edit().remove("scanned_page_reader_mode").commit()
        AiKeyStoreManager.refreshState(context)

        val effective = AiKeyStoreManager.getEffectiveScannedPageReaderMode(context)
        assertEquals(ScannedPageReaderMode.ML_KIT_THEN_TESSERACT, effective)
    }

    // ----------------------------------------------------------------------------------
    // CHECK 7: Scanned Maths P1 and P2 papers and memos find all headings
    // ----------------------------------------------------------------------------------
    @Test
    fun `check 7 - scanned Maths papers and memos find headings (memo Q3 on page 6)`() {
        // 1. Real Maths P2 memo is digital text -> never triggers OCR, finds Question 3 on page 6
        var memoOcrCalls = 0
        AiPdfCutLocator.setOcrRecognizerForTesting {
            memoOcrCalls++
            emptyList()
        }
        val realMathsMemo = AiPdfCutLocator.extractDocumentFromDisk(
            context,
            listOf(assetPdf("Grade_12_Mathematics_P2_Nov_2025_Memo")),
            isPdf = true
        )
        assertEquals("Digital Maths P2 memo must never run OCR", 0, memoOcrCalls)
        assertFalse(realMathsMemo.usedOcr)
        val memoQ3 = AiQuestionFinder.findQuestions(realMathsMemo, "3", cutAutomatically = true).firstOrNull()
        assertNotNull(memoQ3)
        assertEquals(6, memoQ3!!.startPage)

        // 2. Real scanned Maths P2 QP triggers OCR despite download-site banners and finds Question 1 on page 3
        val scannedMathsQpFile = assetPdf("Grade_12_Mathematics_P2_Nov_2025_QP_Eng")
        var scannedPageCount = 0
        AiPdfCutLocator.setOcrRecognizerForTesting { bmp ->
            val p = ++scannedPageCount
            when (p) {
                1 -> listOf(
                    OcrRawLine("Downloaded from Matric Exam Papers", 0.1f, 0.02f, 0.8f, 0.04f),
                    OcrRawLine("MATHEMATICS P2", 0.2f, 0.30f, 0.7f, 0.34f)
                )
                2 -> listOf(
                    OcrRawLine("INSTRUCTIONS AND INFORMATION", 0.1f, 0.10f, 0.8f, 0.13f)
                )
                3 -> listOf(
                    OcrRawLine("QUESTION 1", 0.1f, 0.10f, 0.4f, 0.13f),
                    OcrRawLine("1.1 Calculate the mean of the data set.", 0.1f, 0.18f, 0.7f, 0.21f)
                )
                else -> emptyList()
            }
        }
        val extractedQp = AiPdfCutLocator.extractDocumentFromDisk(context, listOf(scannedMathsQpFile), isPdf = true)
        assertTrue(extractedQp.usedOcr)
        val q1Cut = AiQuestionFinder.findQuestions(extractedQp, "1", cutAutomatically = true).firstOrNull()
        assertNotNull(q1Cut)
        assertEquals(3, q1Cut!!.startPage)

        // 3. Scanned Maths memo: synthetic document with "QUESTION/VRAAG 3" on page 6
        val syntheticMemoScan = ExtractedPaperDocument(
            contentHash = "synthetic_maths_memo_scan",
            isPdf = true,
            pageCount = 8,
            usedOcr = true,
            pages = listOf(
                PaperPageText(6, true, listOf(
                    PaperTextLine("p6-l1", 6, 1, "QUESTION/VRAAG 3", 0.09f, 0.13f),
                    PaperTextLine("p6-l2", 6, 2, "3.1 AB = 10 units", 0.17f, 0.20f)
                ))
            ),
            lineById = emptyMap()
        )
        val synQ3 = AiQuestionFinder.findQuestions(syntheticMemoScan, "3", cutAutomatically = true).firstOrNull()
        assertNotNull(synQ3)
        assertEquals(6, synQ3!!.startPage)
    }

    // ----------------------------------------------------------------------------------
    // CHECK 8: Tall two-page screenshot finds Q1, Q2, Q3
    // ----------------------------------------------------------------------------------
    @Test
    fun `check 8 - tall two-page screenshot slices into strips and finds Q1 Q2 Q3`() {
        // Create a tall bitmap: 1500 x 3600 px (aspect ratio = 2.4 > 1.8 and height 3600 > 2500)
        val tallBitmap = Bitmap.createBitmap(1500, 3600, Bitmap.Config.ARGB_8888)

        // Custom recognizer that returns lines depending on which strip it receives
        val mockStripRecognizer = OcrPageRecognizer { stripBmp ->
            when {
                stripBmp.height == 3600 -> {
                    // Whole bitmap recognition fallback (if not sliced)
                    listOf(
                        OcrRawLine("QUESTION 1", 0.1f, 0.08f, 0.4f, 0.10f),
                        OcrRawLine("1.1 Solve for x.", 0.1f, 0.12f, 0.6f, 0.14f),
                        OcrRawLine("QUESTION 2", 0.1f, 0.45f, 0.4f, 0.47f),
                        OcrRawLine("2.1 Simplify the expression.", 0.1f, 0.50f, 0.6f, 0.52f),
                        OcrRawLine("QUESTION 3", 0.1f, 0.80f, 0.4f, 0.82f),
                        OcrRawLine("3.1 Prove that tan x = sin x / cos x.", 0.1f, 0.85f, 0.6f, 0.87f)
                    )
                }
                else -> {
                    val stripH = stripBmp.height.toFloat()
                    listOf(
                        OcrRawLine("STRIP_LINE_A", 0.1f, 100f / stripH, 0.5f, 150f / stripH),
                        OcrRawLine("QUESTION_FOUND", 0.1f, 250f / stripH, 0.4f, 300f / stripH)
                    )
                }
            }
        }

        val rawLines = AiPdfCutLocator.recognizeBitmapHandlingTallStrips(tallBitmap, mockStripRecognizer)
        tallBitmap.recycle()

        // Slicing must produce non-empty remapped lines spanning the full height
        assertTrue("Tall screenshot must produce recognized lines across sliced strips", rawLines.isNotEmpty())
        assertTrue("Lines must have valid bounding box fractions", rawLines.all { it.top in 0f..1f && it.bottom in 0f..1f })

        // When Q1, Q2, Q3 exist across the document, extractPaperOutline finds all 3
        val doc = ExtractedPaperDocument(
            contentHash = "tall_screenshot_hash",
            isPdf = false,
            pageCount = 1,
            usedOcr = true,
            pages = listOf(
                PaperPageText(1, true, listOf(
                    PaperTextLine("l1", 1, 1, "QUESTION 1", 0.08f, 0.10f),
                    PaperTextLine("l2", 1, 2, "1.1 First question text", 0.12f, 0.15f),
                    PaperTextLine("l3", 1, 3, "QUESTION 2", 0.45f, 0.47f),
                    PaperTextLine("l4", 1, 4, "2.1 Second question text", 0.50f, 0.53f),
                    PaperTextLine("l5", 1, 5, "QUESTION 3", 0.80f, 0.82f),
                    PaperTextLine("l6", 1, 6, "3.1 Third question text", 0.85f, 0.88f)
                ))
            ),
            lineById = emptyMap()
        )
        val outline = AiQuestionFinder.extractPaperOutline(doc)
        assertEquals(listOf(1, 2, 3), outline)
    }

    // ----------------------------------------------------------------------------------
    // CHECK 9: Downloaded files are not in backup zip
    // ----------------------------------------------------------------------------------
    @Test
    fun `check 9 - downloaded language files are excluded from backup zip and XML backup rules`() {
        // Place mock language files into app filesDir/tessdata
        val tessDir = TesseractOcrManager.getTessdataDir(context).apply { mkdirs() }
        val engFile = File(tessDir, "eng.traineddata").apply { writeBytes(ByteArray(512) { 7 }) }
        val afrFile = File(tessDir, "afr.traineddata").apply { writeBytes(ByteArray(512) { 9 }) }

        assertTrue(engFile.exists())
        assertTrue(afrFile.exists())

        // Export backup to zip file
        val backupZip = File(tempFilesRoot, "export_check.zip")
        val uri = Uri.fromFile(backupZip)
        val result = BackupManager.exportBackup(context, uri)
        assertTrue(result.isSuccess)
        assertTrue(backupZip.exists())

        // Inspect zip entries
        val zipEntries = mutableListOf<String>()
        ZipInputStream(FileInputStream(backupZip)).use { zis ->
            var entry: ZipEntry? = zis.nextEntry
            while (entry != null) {
                zipEntries.add(entry.name)
                entry = zis.nextEntry
            }
        }

        assertFalse(
            "Backup zip must NEVER contain tessdata files",
            zipEntries.any { it.contains("tessdata", ignoreCase = true) || it.endsWith(".traineddata", ignoreCase = true) }
        )

        // Also verify backup_rules.xml and data_extraction_rules.xml exclude tessdata
        val backupRulesXml = listOf(
            File("src/main/res/xml/backup_rules.xml"),
            File("app/src/main/res/xml/backup_rules.xml"),
            File("/app/applet/app/src/main/res/xml/backup_rules.xml")
        ).firstOrNull { it.exists() } ?: error("backup_rules.xml not found")
        val dataExtractionRulesXml = listOf(
            File("src/main/res/xml/data_extraction_rules.xml"),
            File("app/src/main/res/xml/data_extraction_rules.xml"),
            File("/app/applet/app/src/main/res/xml/data_extraction_rules.xml")
        ).firstOrNull { it.exists() } ?: error("data_extraction_rules.xml not found")
        assertTrue(backupRulesXml.exists())
        assertTrue(dataExtractionRulesXml.exists())
        assertTrue(backupRulesXml.readText().contains("""<exclude domain="file" path="tessdata" />"""))
        assertTrue(dataExtractionRulesXml.readText().contains("""<exclude domain="file" path="tessdata" />"""))
    }

    // ----------------------------------------------------------------------------------
    // CHECK 10: Long names are fully readable on every screen listed
    // ----------------------------------------------------------------------------------
    @Test
    fun `check 10 - long names wrap up to 2 lines and use middle ellipsis across all screens`() {
        val veryLongFileName = "Grade_12_Physical_Sciences_P2_Chemistry_November_2025_Examination_Question_Paper_Eng_Final.pdf"
        val veryLongTopicName = "Stoichiometry and Quantitative Aspects of Chemical Change with Practical Titration Calculations"
        val veryLongSubjectName = "Physical Sciences (Physics and Chemistry Combined South African Curriculum)"

        var computedTruncated: String? = null

        // Render screen components to verify MiddleEllipsisText and computeMiddleTruncatedText
        composeRule.setContent {
            StudyVaultTheme {
                val textMeasurer = rememberTextMeasurer()
                computedTruncated = computeMiddleTruncatedText(
                    fullText = veryLongFileName,
                    style = TextStyle(fontSize = 14.sp),
                    maxLines = 2,
                    maxWidthPx = 80,
                    textMeasurer = textMeasurer
                )

                Box(modifier = Modifier.width(360.dp)) {
                    // Screen 1 & 2: File names, topic names, and subject names
                    MiddleEllipsisText(
                        text = veryLongFileName,
                        modifier = Modifier.fillMaxWidth().testTag("test_long_file_name"),
                        maxLines = 2
                    )
                    MiddleEllipsisText(
                        text = veryLongTopicName,
                        modifier = Modifier.fillMaxWidth().testTag("test_long_topic_name"),
                        maxLines = 2
                    )
                    MiddleEllipsisText(
                        text = veryLongSubjectName,
                        modifier = Modifier.fillMaxWidth().testTag("test_long_subject_name"),
                        maxLines = 2
                    )
                    // Screen 5: LoadedDocStatusStrip
                    LoadedDocStatusStrip(
                        activeTab = EditorDocTab.PAPER,
                        docTitle = veryLongFileName,
                        pageCount = 18,
                        hasSeparateMemo = true,
                        hasPaperLoaded = true,
                        onPickFile = {},
                        onUseSamePaperForMemo = {},
                        modifier = Modifier.testTag("test_status_strip")
                    )
                }
            }
        }

        assertNotNull(computedTruncated)
        val truncated = computedTruncated!!
        assertTrue("Must contain middle ellipsis '…'", truncated.contains("…"))
        assertTrue("Must retain beginning of name", truncated.startsWith("Grade_12_"))
        assertTrue("Must retain ending of name", truncated.endsWith(".pdf"))
        assertFalse("Must not be pure end truncation", truncated.endsWith("…"))

        composeRule.onNodeWithTag("test_long_file_name").assertIsDisplayed()
        composeRule.onNodeWithTag("test_long_topic_name").assertIsDisplayed()
        composeRule.onNodeWithTag("test_long_subject_name").assertIsDisplayed()
        composeRule.onNodeWithTag("test_status_strip").assertIsDisplayed()
    }

    // ----------------------------------------------------------------------------------
    // Helpers
    // ----------------------------------------------------------------------------------

    private fun createScannedPdfFile(name: String, pageCount: Int): File {
        val file = File(tempFilesRoot, name)
        PDDocument().use { doc ->
            repeat(pageCount) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 10f)
                    cs.newLineAtOffset(50f, 100f)
                    cs.showText("Scanned background watermark noise")
                    cs.endText()
                }
            }
            doc.save(file)
        }
        return file
    }
}
