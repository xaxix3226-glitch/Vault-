package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.AiImportRepository
import com.example.data.ai.AiImportStorageManager
import com.example.data.ai.AiKeyStoreManager
import com.example.data.ai.AiPdfCutLocator
import com.example.data.ai.AiQuestionFinder
import com.example.data.ai.ExtractedPaperDocument
import com.example.data.ai.GeminiClient
import com.example.data.ai.NetworkAllowanceCheck
import com.example.data.ai.OcrPageRecognizer
import com.example.data.ai.OcrRawLine
import com.example.data.ai.PaperPageText
import com.example.data.ai.PaperTextLine
import com.example.data.ai.StagedAiDocument
import com.example.data.ai.StagedPaperDraftInput
import com.example.data.local.AppDatabase
import com.example.data.local.entity.AiImportPaperEntity
import com.example.data.local.entity.AiImportResultEntity
import com.example.data.repository.StudyVaultRepository
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RealMatricPdfVerificationTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var vaultRepository: StudyVaultRepository
    private lateinit var aiRepository: AiImportRepository
    private lateinit var mockServer: MockWebServer
    private lateinit var assetsDir: File
    private lateinit var tempCopyDir: File

    @Before
    fun setup() {
        AppDatabase.closeAndResetInstance()
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        context.getSharedPreferences("${AiKeyStoreManager.PREFS_FILE_NAME}_robolectric_test", Context.MODE_PRIVATE)
            .edit().clear().commit()
        AiKeyStoreManager.setTestPrefsOverride(null)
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

        assetsDir = listOf(
            File("public/assets/aistudio"),
            File("../public/assets/aistudio"),
            File("../../public/assets/aistudio"),
            File("/public/assets/aistudio"),
            File("/app/applet/public/assets/aistudio")
        ).firstOrNull { it.exists() && it.isDirectory }
            ?: error("Could not locate public/assets/aistudio from ${File(".").absolutePath}")
        tempCopyDir = File(context.cacheDir, "real_matric_copy_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        AiPdfCutLocator.setOcrRecognizerForTesting(null)
        AiPdfCutLocator.resetReadCounters()
        aiRepository.setGeminiClientForTesting(null)
        mockServer.shutdown()
        database.close()
        AppDatabase.closeAndResetInstance()
        tempCopyDir.deleteRecursively()
        AiImportStorageManager.getRootDir(context).deleteRecursively()
    }

    private fun assetPdf(prefix: String): File {
        val src = assetsDir.listFiles()
            ?.firstOrNull { it.name.startsWith(prefix) && it.extension.equals("pdf", ignoreCase = true) }
            ?: error("Missing PDF starting with '$prefix' in ${assetsDir.absolutePath}")
        val copy = File(tempCopyDir, src.name)
        if (!copy.exists()) {
            src.copyTo(copy, overwrite = true)
        }
        return copy
    }

    private fun extractWithStubOcrIfScanned(file: File): ExtractedPaperDocument {
        // Digital pages extract directly via PDFBox with watermark glyph filtering;
        // stub OCR only runs if a page has <20 digital chars so scanned PDFs never throw in JVM Robolectric.
        AiPdfCutLocator.setOcrRecognizerForTesting(OcrPageRecognizer { emptyList() })
        return AiPdfCutLocator.extractDocumentFromDisk(context, listOf(file), isPdf = true)
    }

    private fun locateCut(doc: ExtractedPaperDocument, label: String) =
        AiQuestionFinder.findQuestions(doc, label, cutAutomatically = true).firstOrNull()

    // Tests 1-5, 8-10, 13: Real digital Matric PDFs heading & stop-line & watermark verification
    @Test
    fun `real matric digital PDFs match expected start pages, stop lines, sub-questions, and watermark filtering`() {
        // Test (2): Life Sciences P1 paper Q1, 2, 3 = pages 3, 9, 13 (and watermark stripped)
        val lsP1Qp = extractWithStubOcrIfScanned(assetPdf("Grade_12_Life_Sciences_P1_Nov_2025_QP_Afr"))
        val lsP1AllText = lsP1Qp.pages.flatMap { it.lines }.joinToString("\n") { it.text }
        assertFalse(
            "Diagonal watermark text should be stripped",
            lsP1AllText.contains("UltraDeep.co.za", ignoreCase = true) && lsP1Qp.pages.any { p -> p.lines.count { it.text.contains("UltraDeep") } > 5 }
        )
        assertEquals(3, locateCut(lsP1Qp, "1")!!.startPage)
        assertEquals(9, locateCut(lsP1Qp, "2")!!.startPage)
        assertEquals(13, locateCut(lsP1Qp, "3")!!.startPage)

        // Test (3): English FAL P2 memo Q1-6 = pages 3, 6, 9, 13, 16, 19
        val engP2Memo = extractWithStubOcrIfScanned(assetPdf("Grade_12_English_FAL_P2_Nov_2025_Memo"))
        assertEquals(
            listOf(3, 6, 9, 13, 16, 19),
            (1..6).map { q -> locateCut(engP2Memo, q.toString())!!.startPage }
        )

        // Test (4) & (8): Physical Sciences P2 memo Q1-9 = 2,2,6,7,9,13,17,20,22 and Q4 does NOT stop at "Total volume"
        val physP2Memo = extractWithStubOcrIfScanned(assetPdf("Grade_12_Physical_Sciences_P2_Nov_2025_Memo_Afr"))
        assertFalse("Digital Physical Sciences memo must never run OCR", physP2Memo.usedOcr)
        assertEquals(
            listOf(2, 2, 6, 7, 9, 13, 17, 20, 22),
            (1..9).map { q -> locateCut(physP2Memo, q.toString())!!.startPage }
        )
        val physMemoQ4Cut = locateCut(physP2Memo, "4")!!
        assertEquals(7, physMemoQ4Cut.startPage)
        assertEquals(8, physMemoQ4Cut.endPage)
        assertEquals(9, physMemoQ4Cut.nextLine?.page)
        assertFalse(
            "Q4 must not stop at 'Total volume'",
            physMemoQ4Cut.nextLine?.text?.contains("Total volume", ignoreCase = true) == true
        )
        // Question 5 really starts at the top of page 9 -> must still include page 9
        val physMemoQ5Cut = locateCut(physP2Memo, "5")!!
        assertEquals(9, physMemoQ5Cut.startPage)

        // Test (5): Physical Sciences P2 paper Q1-9 = 3,7,9,10,11,13,14,15,16 (and normal text paper never runs OCR)
        var physQpOcrCalls = 0
        AiPdfCutLocator.setOcrRecognizerForTesting(OcrPageRecognizer {
            physQpOcrCalls++
            emptyList()
        })
        val physP2Qp = AiPdfCutLocator.extractDocumentFromDisk(
            context,
            listOf(assetPdf("Grade_12_Physical_Sciences_P2_Nov_2025_QP_Eng")),
            isPdf = true
        )
        assertEquals("Normal text paper must never run OCR", 0, physQpOcrCalls)
        assertFalse(physP2Qp.usedOcr)
        assertEquals(
            listOf(3, 7, 9, 10, 11, 13, 14, 15, 16),
            (1..9).map { q -> locateCut(physP2Qp, q.toString())!!.startPage }
        )

        // Test (9): Sub-question "1.2" starts at its own line on Life Sciences P1 paper
        val lsP1Q1Cut = locateCut(lsP1Qp, "1")!!
        val lsP1Sub12Cut = locateCut(lsP1Qp, "1.2")!!
        assertTrue(lsP1Sub12Cut.startLine.text.trimStart().startsWith("1.2"))
        assertTrue(lsP1Sub12Cut.startLine.id != lsP1Q1Cut.startLine.id)

        // Test (10): Scanned Maths P2 paper triggers OCR despite download-site banners,
        // and "Question 1" starts at page 3, not page 2 instructions
        val mathsP2File = assetPdf("Grade_12_Mathematics_P2_Nov_2025_QP_Eng")
        var mathsOcrCall = 0
        AiPdfCutLocator.setOcrRecognizerForTesting { bmp ->
            assertTrue("Rendered bitmap for OCR must have positive dimensions", bmp.width > 0 && bmp.height > 0)
            val pageIdx = ++mathsOcrCall
            when (pageIdx) {
                2 -> listOf(
                    OcrRawLine("INSTRUCTIONS AND INFORMATION", 0.1f, 0.10f, 0.8f, 0.13f),
                    OcrRawLine("Question 1 is compulsory", 0.1f, 0.25f, 0.8f, 0.28f)
                )
                3 -> listOf(
                    OcrRawLine("QUESTION 1", 0.1f, 0.10f, 0.4f, 0.13f),
                    OcrRawLine("1.1 Complete the table below.", 0.1f, 0.18f, 0.7f, 0.21f)
                )
                4 -> listOf(
                    OcrRawLine("QUESTION 2", 0.1f, 0.10f, 0.4f, 0.13f),
                    OcrRawLine("2.1 Determine the gradient.", 0.1f, 0.18f, 0.7f, 0.21f)
                )
                else -> emptyList()
            }
        }
        val mathsP2Qp = AiPdfCutLocator.extractDocumentFromDisk(context, listOf(mathsP2File), isPdf = true)
        assertTrue("Scanned Maths P2 QP must trigger OCR despite UltraDeep banners", mathsP2Qp.usedOcr)
        assertEquals("All 15 scanned Maths P2 QP pages must run OCR", 15, mathsOcrCall)
        assertFalse("1-bit scanned pages must render cleanly without fallback error", mathsP2Qp.fallbackWholePagesOnly)
        assertEquals(3, locateCut(mathsP2Qp, "1")!!.startPage)

        // Test (13): Geography P2 paper "Question 1" starts page 4, not page 3
        val geoP2Qp = extractWithStubOcrIfScanned(assetPdf("Geography_P2_Nov_2024_Afr"))
        assertEquals(4, locateCut(geoP2Qp, "1")!!.startPage)

        // Check remaining attached Matric PDFs extract cleanly & produce non-empty outlines
        val otherPdfs = listOf(
            "Geography_P1_Nov_2024_Afr",
            "Geography_P1_Nov_2024_MG_Afr",
            "Geography_P2_Nov_2024_MG_Afr",
            "Grade_12_English_FAL_P1_Nov_2025_Memo",
            "Grade_12_English_FAL_P2_May-June_2025_QP",
            "Grade_12_Life_Orientation_September_2025_QP_Eng",
            "Grade_12_Life_Orientation_September_2025_Memo_Eng",
            "Grade_12_Life_Sciences_P1_Nov_2025_Memo_Afr"
        )
        otherPdfs.forEach { prefix ->
            val f = assetPdf(prefix)
            val doc = extractWithStubOcrIfScanned(f)
            assertTrue("Expected pages extracted for $prefix", doc.pageCount > 0)
            val outline = AiQuestionFinder.extractPaperOutline(doc)
            assertTrue("Expected headings detected for $prefix", outline.isNotEmpty())
        }
    }

    // Tests 6, 7, 11, 12: Number-only ("Question 1 and 2", "1 to 3"), Topic prompt repeatability, Original filenames
    @Test
    fun `real matric PDFs end-to-end queue tests 6, 7, 11, and 12`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyMatricVerifyKey")
        val subjectId = vaultRepository.insertSubject("Life Sciences", 0xFF0F766E)
        val topicId = vaultRepository.insertTopic(subjectId, "Evolution")

        val lsP1QpFile = assetPdf("Grade_12_Life_Sciences_P1_Nov_2025_QP_Afr")
        val lsP1MemoFile = assetPdf("Grade_12_Life_Sciences_P1_Nov_2025_Memo_Afr")
        val qpDisplay = lsP1QpFile.nameWithoutExtension
        val memoDisplay = lsP1MemoFile.nameWithoutExtension
        val qpPages = PDDocument.load(lsP1QpFile).use { it.numberOfPages }
        val memoPages = PDDocument.load(lsP1MemoFile).use { it.numberOfPages }

        // Test (6): "Question 1 and 2" on Life Sciences P1 paper = pages 3-8 and 9-12, ZERO Gemini call
        val job6 = aiRepository.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = "Question 1 and 2",
            draftPapers = listOf(
                StagedPaperDraftInput(
                    questionDoc = StagedAiDocument(displayName = qpDisplay, filePaths = listOf(lsP1QpFile.absolutePath), isPdf = true, pageCount = qpPages, totalBytes = lsP1QpFile.length()),
                    memoDoc = StagedAiDocument(displayName = memoDisplay, filePaths = listOf(lsP1MemoFile.absolutePath), isPdf = true, pageCount = memoPages, totalBytes = lsP1MemoFile.length())
                )
            ),
            enqueueWorker = false
        ).getOrThrow()

        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})
        assertEquals("Number-only request must make 0 Gemini calls", 0, mockServer.requestCount)

        val res6 = database.aiImportDao().getPendingResultsForJob(job6).first()
        assertEquals(2, res6.size)
        assertEquals("Question 1", res6[0].questionLabel)
        assertEquals(3, res6[0].qFromPage)
        assertEquals(8, res6[0].qToPage)
        assertEquals("Question 2", res6[1].questionLabel)
        assertEquals(9, res6[1].qFromPage)
        assertEquals(12, res6[1].qToPage)
        // Test (12): Original file names preserved on paper & results
        assertEquals(qpDisplay, res6[0].paperName)
        val paper6 = database.aiImportDao().getPapersForJobSync(job6).single()
        assertEquals(qpDisplay, paper6.displayName)
        assertEquals(memoDisplay, paper6.memoDisplayName)

        // Test (7): "1 to 3" gives 3 results with no Gemini call
        val job7 = aiRepository.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = "1 to 3",
            draftPapers = listOf(
                StagedPaperDraftInput(
                    questionDoc = StagedAiDocument(displayName = qpDisplay, filePaths = listOf(lsP1QpFile.absolutePath), isPdf = true, pageCount = qpPages, totalBytes = lsP1QpFile.length()),
                    memoDoc = StagedAiDocument(displayName = memoDisplay, filePaths = listOf(lsP1MemoFile.absolutePath), isPdf = true, pageCount = memoPages, totalBytes = lsP1MemoFile.length())
                )
            ),
            enqueueWorker = false
        ).getOrThrow()
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})
        assertEquals(0, mockServer.requestCount)
        assertEquals(3, database.aiImportDao().getPendingResultsForJob(job7).first().size)

        // Test (11): Topic request sends text, gets labels, and repeat identical request uses Room label cache (no second Gemini call)
        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(listOf("Question 3" to "Evolution"))
            )
        )
        val job11a = aiRepository.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = "Human evolution and hominids",
            draftPapers = listOf(
                StagedPaperDraftInput(
                    questionDoc = StagedAiDocument(displayName = qpDisplay, filePaths = listOf(lsP1QpFile.absolutePath), isPdf = true, pageCount = qpPages, totalBytes = lsP1QpFile.length()),
                    memoDoc = StagedAiDocument(displayName = memoDisplay, filePaths = listOf(lsP1MemoFile.absolutePath), isPdf = true, pageCount = memoPages, totalBytes = lsP1MemoFile.length())
                )
            ),
            enqueueWorker = false
        ).getOrThrow()
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})
        assertEquals(1, mockServer.requestCount)
        val recordedReq = mockServer.takeRequest()
        assertTrue(recordedReq.body.readUtf8().contains("Human evolution and hominids"))

        val job11b = aiRepository.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = "Human evolution and hominids",
            draftPapers = listOf(
                StagedPaperDraftInput(
                    questionDoc = StagedAiDocument(displayName = qpDisplay, filePaths = listOf(lsP1QpFile.absolutePath), isPdf = true, pageCount = qpPages, totalBytes = lsP1QpFile.length()),
                    memoDoc = StagedAiDocument(displayName = memoDisplay, filePaths = listOf(lsP1MemoFile.absolutePath), isPdf = true, pageCount = memoPages, totalBytes = lsP1MemoFile.length())
                )
            ),
            enqueueWorker = false
        ).getOrThrow()
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})
        assertEquals("Repeat topic request on same paper must reuse saved Room labels without another Gemini call", 1, mockServer.requestCount)
        val res11a = database.aiImportDao().getPendingResultsForJob(job11a).first().single()
        val res11b = database.aiImportDao().getPendingResultsForJob(job11b).first().single()
        assertEquals(res11a.questionLabel, res11b.questionLabel)
        assertEquals(res11a.qFromPage, res11b.qFromPage)
        assertEquals(res11a.qToPage, res11b.qToPage)
    }

    // Tests 14 & 15: Real Maths P2 memo "QUESTION/VRAAG 3" on page 6, scanned PDF OCR triggering,
    // and synthetic OCR "QUESTION/VRAAG 3" + consecutive "QUESTION 1" / "VRAAG 1" headings
    @Test
    fun `real scanned Maths P2 memo detection and tests 14 and 15 heading rules`() {
        // Real Maths P2 memo contains digital "QUESTION/VRAAG 3" on page 6 (normal digital text never runs OCR)
        var memoOcrCalls = 0
        AiPdfCutLocator.setOcrRecognizerForTesting(OcrPageRecognizer {
            memoOcrCalls++
            emptyList()
        })
        val realMathsMemo = AiPdfCutLocator.extractDocumentFromDisk(
            context,
            listOf(assetPdf("Grade_12_Mathematics_P2_Nov_2025_Memo")),
            isPdf = true
        )
        assertEquals("Digital Maths P2 memo must not run OCR", 0, memoOcrCalls)
        assertFalse(realMathsMemo.usedOcr)
        assertEquals(6, locateCut(realMathsMemo, "3")!!.startPage)

        // Real scanned Maths P2 QP must trigger OCR on its image pages even with download banners
        val scannedMathsQp = assetPdf("Grade_12_Mathematics_P2_Nov_2025_QP_Eng")
        var scannedPageCount = 0
        AiPdfCutLocator.setOcrRecognizerForTesting(
            OcrPageRecognizer { bmp ->
                assertTrue(bmp.width > 0 && bmp.height > 0)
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
                        OcrRawLine("1.1 Determine the mean.", 0.1f, 0.18f, 0.7f, 0.21f)
                    )
                    else -> listOf(
                        OcrRawLine("NSC DBE/November 2025", 0.1f, 0.05f, 0.5f, 0.08f)
                    )
                }
            }
        )
        val extractedScanned = AiPdfCutLocator.extractDocumentFromDisk(context, listOf(scannedMathsQp), isPdf = true)
        assertEquals(15, scannedPageCount)
        assertTrue(extractedScanned.usedOcr)
        assertFalse(extractedScanned.fallbackWholePagesOnly)
        assertEquals(3, locateCut(extractedScanned, "1")!!.startPage)
        // Junk lines are deleted from OCR output as well
        assertFalse(
            extractedScanned.pages.flatMap { it.lines }
                .any { it.text.contains("Downloaded from", ignoreCase = true) || it.text.contains("DBE/", ignoreCase = true) }
        )

        // Test (14): Scanned OCR "QUESTION/VRAAG 3" found on page 6 (really starts at top of page 6)
        val syntheticScannedDoc = ExtractedPaperDocument(
            contentHash = "maths_memo_scan_test",
            isPdf = true,
            pageCount = 8,
            usedOcr = true,
            pages = listOf(
                PaperPageText(2, true, listOf(
                    PaperTextLine("p2-l1", 2, 1, "QUESTION 1", 0.08f, 0.11f),
                    PaperTextLine("p2-l2", 2, 2, "VRAAG 1", 0.12f, 0.15f),
                    PaperTextLine("p2-l3", 2, 3, "1.1 Mean = 42,5", 0.18f, 0.21f)
                )),
                PaperPageText(6, true, listOf(
                    PaperTextLine("p6-l1", 6, 1, "QUESTION/VRAAG 3", 0.09f, 0.13f),
                    PaperTextLine("p6-l2", 6, 2, "3.1 AB = 10", 0.17f, 0.20f)
                )),
                PaperPageText(8, true, listOf(
                    PaperTextLine("p8-l1", 8, 1, "QUESTION/VRAAG 4", 0.09f, 0.13f)
                ))
            ),
            lineById = emptyMap()
        )
        val q3Cut = locateCut(syntheticScannedDoc, "3")!!
        assertEquals(6, q3Cut.startPage)

        // Test (15): "QUESTION 1" then "VRAAG 1" within 3 lines -> one Question 1 (not duplicate 1 of 2), heading kept
        val bilingualMatches = AiQuestionFinder.findQuestions(syntheticScannedDoc, "Question 1", cutAutomatically = true)
        assertEquals(1, bilingualMatches.size)
        val q1Cut = locateCut(syntheticScannedDoc, "1")!!
        assertEquals(2, q1Cut.startPage)
        assertEquals("p2-l1", q1Cut.startLine.id)
    }

    @Test
    fun `page with vector figure or table above next heading is never dropped`() {
        val figPdf = File(tempCopyDir, "Figure_Page_Cut.pdf")
        PDDocument().use { doc ->
            // Page 1: Question 1 text >= 150 chars
            val p1 = com.tom_roush.pdfbox.pdmodel.PDPage(com.tom_roush.pdfbox.pdmodel.common.PDRectangle.A4)
            doc.addPage(p1)
            val h = p1.mediaBox.height
            com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, p1).use { cs ->
                fun writeLine(text: String, yFromTopRatio: Float) {
                    cs.beginText()
                    cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(54f, h * (1f - yFromTopRatio))
                    cs.showText(text)
                    cs.endText()
                }
                writeLine("QUESTION 1", 0.10f)
                writeLine("1.1 Study the circuit diagram and table on the next page and explain how the potential difference varies across the resistor.", 0.20f)
                writeLine("Explain the relationship between current and potential difference at constant temperature clearly.", 0.35f)
            }

            // Page 2: Vector figure/table at top (y = 0.10..0.32 from top) above QUESTION 2 (y = 0.45 from top), with NO non-junk text above Q2
            val p2 = com.tom_roush.pdfbox.pdmodel.PDPage(com.tom_roush.pdfbox.pdmodel.common.PDRectangle.A4)
            doc.addPage(p2)
            com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, p2).use { cs ->
                fun writeLine(text: String, yFromTopRatio: Float) {
                    cs.beginText()
                    cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(54f, h * (1f - yFromTopRatio))
                    cs.showText(text)
                    cs.endText()
                }
                writeLine("NSC DBE/November 2025", 0.04f)
                // Draw a 200x120pt table/diagram rectangle near y = 0.12..0.28 from top
                cs.addRect(80f, h * 0.72f, 220f, 120f)
                cs.stroke()
                writeLine("QUESTION 2", 0.45f)
                writeLine("2.1 Determine the internal resistance of the battery from the graph and calculate the maximum power delivered to the external circuit.", 0.55f)
                writeLine("Show all formulae and substitutions clearly in your final calculation.", 0.65f)
            }
            doc.save(figPdf)
        }

        val doc = extractWithStubOcrIfScanned(figPdf)
        assertFalse(doc.usedOcr)
        val q1Cut = locateCut(doc, "1")!!
        assertEquals("Page 2 has a figure/table above QUESTION 2 so Q1 must still include page 2", 2, q1Cut.endPage)
        val q2Cut = locateCut(doc, "2")!!
        assertEquals(2, q2Cut.startPage)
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
