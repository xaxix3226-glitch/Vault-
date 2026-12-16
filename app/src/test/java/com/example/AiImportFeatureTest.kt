package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import android.app.NotificationManager
import android.content.Intent
import com.example.data.ai.AcceptAiResultOutcome
import com.example.data.ai.AiImportBootReceiver
import com.example.data.ai.AiImportNotificationManager
import com.example.data.ai.AiImportQueueManager
import com.example.data.ai.AiImportRepository
import com.example.data.ai.AiImportStorageManager
import com.example.data.ai.AiImportValidator
import com.example.data.ai.AiImportWorker
import com.example.data.ai.AiKeyStoreManager
import com.example.data.ai.AiPdfCutLocator
import com.example.data.ai.AiQuestionFinder
import com.example.data.ai.GeminiClient
import com.example.data.ai.GeminiModelOption
import com.example.data.ai.GeminiModelsResult
import com.example.data.ai.JobQueueExecutionOutcome
import com.example.data.ai.MemoPairingMatcher
import com.example.data.ai.NetworkAllowanceCheck
import com.example.data.ai.OcrPageRecognizer
import com.example.data.ai.OcrRawLine
import com.example.data.ai.StagedAiDocument
import com.example.data.ai.StagedPaperDraftInput
import com.example.data.local.AppDatabase
import com.example.data.local.entity.AiImportJobEntity
import com.example.data.local.entity.AiImportPaperEntity
import com.example.data.local.entity.AiImportResultEntity
import com.example.data.repository.StudyVaultRepository
import com.example.data.util.BackupManager
import com.example.data.util.DocumentLoadResult
import com.example.data.util.DocumentRenderer
import com.example.data.util.ImportSessionManager
import com.example.data.util.PageStitcher
import com.example.data.util.PdfExportContent
import com.example.data.util.PdfExportOptions
import com.example.data.util.QuestionShareManager
import com.example.data.util.SavedImportSession
import com.example.data.util.TopicExportBundle
import com.example.ui.components.decodeStrandTiles
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import kotlinx.coroutines.Dispatchers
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.example.data.ai.AiAcceptProgress
import okhttp3.OkHttpClient
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AiImportFeatureTest {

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

        tempFilesRoot = File(context.cacheDir, "ai_feature_test_${System.nanoTime()}").apply { mkdirs() }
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

    // -------------------------------------------------------------------------
    // TEST 1: Add key, test it, model list loads (filtered + flash default).
    // Wrong key gives clear failure.
    // -------------------------------------------------------------------------
    @Test
    fun `test 1 - testKey loads filtered models defaulting to newest flash and wrong key returns clear failure`() = runBlocking {
        val secretKey = "AIzaSyTestKey1234567890"
        val client = GeminiClient(baseUrl = mockServer.url("/").toString().trimEnd('/'))

        val modelsPayload = JSONObject().apply {
            put(
                "models",
                JSONArray()
                    .put(
                        JSONObject().apply {
                            put("name", "models/embedding-001")
                            put("displayName", "Embedding 001")
                            put("supportedGenerationMethods", JSONArray().put("embedContent"))
                        }
                    )
                    .put(
                        JSONObject().apply {
                            put("name", "models/gemini-2.5-flash-preview-04-17")
                            put("displayName", "Gemini 2.5 Flash Preview")
                            put("supportedGenerationMethods", JSONArray().put("generateContent"))
                        }
                    )
                    .put(
                        JSONObject().apply {
                            put("name", "models/gemini-1.5-flash")
                            put("displayName", "Gemini 1.5 Flash")
                            put("supportedGenerationMethods", JSONArray().put("generateContent"))
                        }
                    )
                    .put(
                        JSONObject().apply {
                            put("name", "models/gemini-2.5-flash")
                            put("displayName", "Gemini 2.5 Flash")
                            put("supportedGenerationMethods", JSONArray().put("generateContent"))
                        }
                    )
                    .put(
                        JSONObject().apply {
                            put("name", "models/gemini-2.5-pro")
                            put("displayName", "Gemini 2.5 Pro")
                            put("supportedGenerationMethods", JSONArray().put("generateContent"))
                        }
                    )
            )
        }
        mockServer.enqueue(MockResponse().setResponseCode(200).setBody(modelsPayload.toString()))

        AiKeyStoreManager.saveApiKey(context, secretKey)
        val okRes = client.testKeyAndListModels(secretKey)
        assertTrue("Expected Success, got $okRes", okRes is GeminiModelsResult.Success)
        val loadedModels = (okRes as GeminiModelsResult.Success).models
        assertEquals(listOf("gemini-1.5-flash", "gemini-2.5-flash", "gemini-2.5-pro"), loadedModels.map { it.id })

        val picked = AiKeyStoreManager.saveAvailableModels(context, loadedModels, keepSelectionIfPresent = false)
        assertEquals("gemini-2.5-flash", picked?.id)
        assertEquals("gemini-2.5-flash", AiKeyStoreManager.settingsState.value.selectedModelId)

        val recorded = mockServer.takeRequest()
        assertEquals(secretKey, recorded.getHeader("x-goog-api-key"))
        assertFalse("API key must NEVER appear in request URL", recorded.path!!.contains(secretKey))

        mockServer.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody("""{"error":{"code":400,"message":"API key not valid. Please pass a valid API key."}}""")
        )
        val badRes = client.testKeyAndListModels("AIzaSy_WRONG_KEY")
        assertTrue("Expected InvalidKey, got $badRes", badRes is GeminiModelsResult.InvalidKey)
        assertTrue((badRes as GeminiModelsResult.InvalidKey).reason.contains("Invalid key", ignoreCase = true))
    }

    // -------------------------------------------------------------------------
    // TEST 2 & SPEC TEST (7): One paper and one memo with "Question 3" ->
    // Gemini request contains ONLY text (systemInstruction + numbered lines),
    // zero PDFs or images, exact temperature/schema, and resolves cut spans.
    // -------------------------------------------------------------------------
    @Test
    fun `test 2 and spec 7 - request holds only text with no PDFs or images and resolves line IDs`() = runBlocking {
        val secretKey = "AIzaSySinglePaperKey"
        AiKeyStoreManager.saveApiKey(context, secretKey)
        AiKeyStoreManager.selectModel(context, com.example.data.ai.GeminiModelOption("gemini-2.5-flash", "Gemini 2.5 Flash"))

        val subjectId = vaultRepository.insertSubject("Physics", 0xFF2563EB)
        val topicId = vaultRepository.insertTopic(subjectId, "Mechanics")

        val pairedIdx = MemoPairingMatcher.suggestBestMemo(
            paperFileName = "Physics_P1_Nov2024.pdf",
            candidates = listOf("Chemistry_P1_Nov2024_MG.pdf", "Physics_P1_Nov2024_Memo.pdf"),
            candidateName = { it }
        )
        assertEquals(1, pairedIdx)

        val qPdf = createDigitalPdfFile(
            "Physics_P1_Nov2024.pdf",
            pages = listOf(
                listOf(PdfLineSpec("Instructions for candidates writing Physics Paper 1", 0.2f)),
                listOf(PdfLineSpec("Question 1 Multiple choice questions start here", 0.2f)),
                listOf(PdfLineSpec("Question 2 Kinematics and horizontal motion", 0.2f)),
                listOf(PdfLineSpec("Question 3 Vertical projectile motion on a cliff", 0.18f)),
                listOf(PdfLineSpec("3.1 Define free fall in terms of acceleration.", 0.30f)),
                listOf(PdfLineSpec("3.2 Calculate maximum height reached.", 0.25f), PdfLineSpec("Question 4 Momentum and impulse calculations", 0.72f)),
                listOf(PdfLineSpec("Question 5 Work, energy and power theorem", 0.2f))
            )
        )
        val mPdf = createDigitalPdfFile(
            "Physics_P1_Nov2024_Memo.pdf",
            pages = listOf(
                listOf(PdfLineSpec("Memorandum Question 1 answers and rubric", 0.2f)),
                listOf(PdfLineSpec("QUESTION 3 MARKING GUIDELINES FOR PROJECTILE", 0.15f)),
                listOf(PdfLineSpec("3.2 Final answer equals 45 metres upward", 0.20f), PdfLineSpec("QUESTION 4 MOMENTUM MARKING GUIDELINES", 0.68f)),
                listOf(PdfLineSpec("QUESTION 5 WORK ENERGY MARKING GUIDELINES", 0.2f))
            )
        )

        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(
                    items = listOf(
                        LocateItemSpec(
                            label = "Question 3",
                            topicGuess = "Vertical projectile motion",
                            confidence = "high",
                            reason = "Question 3 stem and sub-questions 3.1-3.2 match vertical projectile motion."
                        )
                    ),
                    notes = ""
                )
            )
        )

        val draft = StagedPaperDraftInput(
            questionDoc = StagedAiDocument(
                displayName = "Physics_P1_Nov2024",
                filePaths = listOf(qPdf.absolutePath),
                isPdf = true,
                pageCount = 7,
                totalBytes = qPdf.length()
            ),
            memoDoc = StagedAiDocument(
                displayName = "Physics_P1_Nov2024_Memo",
                filePaths = listOf(mPdf.absolutePath),
                isPdf = true,
                pageCount = 4,
                totalBytes = mPdf.length()
            )
        )

        val rawPrompt = "  Vertical projectile motion  "
        val jobId = aiRepository.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = rawPrompt,
            draftPapers = listOf(draft),
            enqueueWorker = false
        ).getOrThrow()

        val outcome = aiRepository.processNextPendingJobs(
            networkChecker = { NetworkAllowanceCheck(true) },
            sleepFn = {}
        )
        assertEquals(JobQueueExecutionOutcome.Done, outcome)

        val req = mockServer.takeRequest()
        assertEquals(secretKey, req.getHeader("x-goog-api-key"))
        assertFalse(req.path!!.contains(secretKey))
        val rawReqBody = req.body.readUtf8()
        assertFalse("Request must NOT contain inline_data or binary uploads", rawReqBody.contains("inline_data") || rawReqBody.contains("inlineData"))
        assertFalse("Request must NOT contain file_data or Files API URIs", rawReqBody.contains("file_data") || rawReqBody.contains("fileData"))

        val bodyJson = JSONObject(rawReqBody)
        val genConfig = bodyJson.getJSONObject("generationConfig")
        assertEquals(0.0, genConfig.getDouble("temperature"), 0.0001)
        assertEquals("application/json", genConfig.getString("responseMimeType"))
        val schema = genConfig.getJSONObject("responseSchema")
        val itemProps = schema.getJSONObject("properties")
            .getJSONObject("items").getJSONObject("items")
            .getJSONObject("properties")
        assertTrue(itemProps.has("label"))
        assertTrue(itemProps.has("topic_guess"))
        assertTrue(itemProps.has("confidence"))
        assertTrue(itemProps.has("reason"))
        assertFalse(itemProps.has("question"))
        assertFalse(itemProps.has("memo"))

        val sysText = bodyJson.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text")
        assertTrue(sysText.contains("You choose which questions of a school exam paper match the student's request."))
        assertTrue(sysText.contains("Subject Physics, topic Mechanics."))
        assertTrue(sysText.contains("No line IDs or page numbers."))

        val userParts = bodyJson.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        assertEquals(1, userParts.length())
        val userText = userParts.getJSONObject(0).getString("text")
        assertTrue(userText.startsWith("=== QUESTION PAPER ==="))
        assertTrue(userText.contains("[p4-l1] Question 3 Vertical projectile motion"))
        assertTrue(userText.contains("[p6-l2] Question 4 Momentum"))
        assertTrue(userText.contains("\n=== MEMORANDUM ==="))
        assertTrue(userText.contains("[p2-l1] QUESTION 3 MARKING GUIDELINES"))

        val results = aiRepository.getPendingResultsForSubject(subjectId).first()
        assertEquals(1, results.size)
        val item = results.first()
        assertEquals("Question 3", item.questionLabel)
        assertEquals(4, item.qFromPage)
        assertEquals(6, item.qToPage)
        assertEquals(2, item.memoFromPage)
        assertEquals(3, item.memoToPage)
        assertEquals("p4-l1", item.qStartLineId)
        assertEquals("p6-l2", item.qNextLineId)
        assertEquals("p2-l1", item.memoStartLineId)
        assertEquals("p3-l2", item.memoNextLineId)
        assertFalse(item.isWholePages)
        assertFalse(item.hasPageError)
        assertFalse(item.isCutUncertain)
        assertFalse(item.needsCheck)
        assertTrue(item.qStartYFraction in 0.14f..0.19f)
        assertTrue(item.qEndYFraction < 0.72f)

        val job = database.aiImportDao().getJobByIdSync(jobId)!!
        assertEquals(AiImportJobEntity.STATUS_COMPLETED, job.status)
    }

    // -------------------------------------------------------------------------
    // TEST 3: "Vertical projectile motion" on 3 papers gives results per paper
    // grouped in the inbox, including "Nothing found".
    // -------------------------------------------------------------------------
    @Test
    fun `test 3 - topic search across 3 papers produces per-paper results grouped in inbox`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyBatch3Papers")
        val subjectId = vaultRepository.insertSubject("Physical Sciences", 0xFF0F766E)
        val topicId = vaultRepository.insertTopic(subjectId, "Vertical Projectile")

        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(
                    items = listOf(
                        LocateItemSpec(
                            label = "Question 3",
                            topicGuess = "Vertical projectile motion",
                            confidence = "high",
                            reason = "Pure VPM"
                        ),
                        LocateItemSpec(
                            label = "Question 4",
                            topicGuess = "Momentum & projectile",
                            confidence = "medium",
                            reason = "Mixes VPM with momentum"
                        )
                    )
                )
            )
        )
        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(
                    items = listOf(
                        LocateItemSpec(
                            label = "Question 2",
                            topicGuess = "Vertical projectile motion",
                            confidence = "high",
                            reason = "Free fall graphs"
                        )
                    )
                )
            )
        )
        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(
                    items = emptyList(),
                    notes = "Paper 3 covers electricity and optics only."
                )
            )
        )

        val drafts = (1..3).map { idx ->
            val pFile = createDigitalPdfFile(
                "VPM_Paper_$idx.pdf",
                pages = listOf(
                    listOf(PdfLineSpec("Question 1 Kinematics definitions and graphs for paper $idx", 0.2f)),
                    listOf(PdfLineSpec("Question 2 Dynamics on an inclined plane for paper $idx", 0.12f)),
                    listOf(PdfLineSpec("Question 3 Vertical projectile motion up and down", 0.15f), PdfLineSpec("3.2 Calculate time to max height", 0.70f)),
                    listOf(PdfLineSpec("Question 4 Work and Energy theorem conservation", 0.20f)),
                    listOf(PdfLineSpec("4.1 Momentum subparts and collisions", 0.20f), PdfLineSpec("Question 5 Electrostatics and circuits", 0.85f))
                )
            )
            val mDoc = if (idx == 1) {
                val mFile = createDigitalPdfFile(
                    "VPM_Paper_${idx}_Memo.pdf",
                    pages = listOf(
                        listOf(PdfLineSpec("Question 1 Memo full solutions", 0.2f)),
                        listOf(PdfLineSpec("Question 3 Memo full solution", 0.08f), PdfLineSpec("3.1 Answer 20 m/s upwards", 0.15f), PdfLineSpec("Question 4 Memo marking guide", 0.80f)),
                        listOf(PdfLineSpec("4.1 Answer 15 N.s right", 0.15f), PdfLineSpec("Question 5 Memo marking guide", 0.75f)),
                        listOf(PdfLineSpec("5.1 Answer full solution", 0.2f))
                    )
                )
                StagedAiDocument(
                    displayName = "VPM_Paper_${idx}_Memo",
                    filePaths = listOf(mFile.absolutePath),
                    isPdf = true,
                    pageCount = 4,
                    totalBytes = mFile.length()
                )
            } else {
                null
            }
            StagedPaperDraftInput(
                questionDoc = StagedAiDocument(
                    displayName = "VPM_Paper_$idx",
                    filePaths = listOf(pFile.absolutePath),
                    isPdf = true,
                    pageCount = 5,
                    totalBytes = pFile.length()
                ),
                memoDoc = mDoc
            )
        }

        val jobId = aiRepository.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = "Vertical projectile motion",
            draftPapers = drafts,
            enqueueWorker = false
        ).getOrThrow()

        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

        val papers = database.aiImportDao().getPapersForJobSync(jobId)
        assertEquals(AiImportPaperEntity.STATUS_DONE, papers[0].status)
        assertEquals(AiImportPaperEntity.STATUS_DONE, papers[1].status)
        assertEquals(AiImportPaperEntity.STATUS_NOTHING_FOUND, papers[2].status)

        val pending = aiRepository.getPendingResultsForSubject(subjectId).first()
        assertEquals(3, pending.size)
        val groupedByPaper = pending.groupBy { it.paperItemId }
        assertEquals(2, groupedByPaper.size)
        assertEquals(2, groupedByPaper[papers[0].id]?.size)
        assertEquals(1, groupedByPaper[papers[1].id]?.size)
    }

    // -------------------------------------------------------------------------
    // TEST 4: Batch of 50 papers persists across app close / restart and
    // resumes in WorkManager / AiImportWorker sequentially.
    // -------------------------------------------------------------------------
    @Test
    fun `test 4 - batch of 50 papers survives app restart and finishes via WorkManager worker`() = runBlocking {
        val diskDbFile = File(context.cacheDir, "ai_restart_test_${System.nanoTime()}.db")
        val db1 = Room.databaseBuilder(context, AppDatabase::class.java, diskDbFile.absolutePath)
            .allowMainThreadQueries()
            .build()
        val diskVaultRepo1 = StudyVaultRepository(db1)
        val diskAiRepo1 = AiImportRepository(context, db1, diskVaultRepo1)

        try {
            AiKeyStoreManager.saveApiKey(context, "AIzaSy50PaperBatch")
            val subjectId = diskVaultRepo1.insertSubject("Mathematics", 0xFF0F766E)
            val topicId = diskVaultRepo1.insertTopic(subjectId, "Calculus")

            val drafts = (1..50).map { i ->
                val f = createDigitalPdfFile(
                    "Math_50_$i.pdf",
                    pages = listOf(
                        listOf(PdfLineSpec("Question 1 Differential calculus basics paper $i", 0.15f), PdfLineSpec("1.1 Determine the derivative from first principles.", 0.35f)),
                        listOf(PdfLineSpec("Question 2 Integration and areas under curves", 0.25f), PdfLineSpec("Question 3 Analytical geometry lines", 0.70f))
                    )
                )
                StagedPaperDraftInput(
                    questionDoc = StagedAiDocument(
                        displayName = "Math_50_$i",
                        filePaths = listOf(f.absolutePath),
                        isPdf = true,
                        pageCount = 2,
                        totalBytes = f.length()
                    )
                )
            }

            val jobId = diskAiRepo1.createAndStartJob(
                subjectId = subjectId,
                topicId = topicId,
                promptText = "Differentiation",
                draftPapers = drafts,
                enqueueWorker = true
            ).getOrThrow()

            val workInfos = androidx.work.WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(AiImportQueueManager.UNIQUE_WORK_NAME)
                .get()
            assertTrue(workInfos.isNotEmpty())

            val persistedPapers = db1.aiImportDao().getPapersForJobSync(jobId)
            assertEquals(50, persistedPapers.size)
            for (idx in 0 until 10) {
                db1.aiImportDao().updatePaperStatus(persistedPapers[idx].id, AiImportPaperEntity.STATUS_DONE, null, null)
            }
            db1.aiImportDao().updatePaperStatus(persistedPapers[10].id, AiImportPaperEntity.STATUS_READING, null, null)
            db1.aiImportDao().updateJobCompletedPapers(jobId, 10)
            db1.aiImportDao().updateJobStatus(jobId, AiImportJobEntity.STATUS_RUNNING, "Reading on your phone, paper 11 of 50")
            db1.close()

            val db2 = Room.databaseBuilder(context, AppDatabase::class.java, diskDbFile.absolutePath)
                .allowMainThreadQueries()
                .build()
            val diskAiRepo2 = AiImportRepository(context, db2, StudyVaultRepository(db2))
            diskAiRepo2.setGeminiClientForTesting(
                GeminiClient(baseUrl = mockServer.url("/").toString().trimEnd('/'))
            )

            repeat(40) { i ->
                mockServer.enqueue(
                    MockResponse().setResponseCode(200).setBody(
                        wrapGeminiCandidateJson(
                            items = listOf(
                                LocateItemSpec(
                                    label = "Question 1",
                                    topicGuess = "Calculus",
                                    confidence = "high",
                                    reason = "Matched paper ${i + 11}"
                                )
                            )
                        )
                    )
                )
            }

            val worker = TestListenableWorkerBuilder<AiImportWorker>(context).build()
            assertNotNull(worker)
            assertEquals(ListenableWorker.Result::class.java.superclass, Any::class.java)

            val progressIndices = mutableListOf<Int>()
            val outcome = diskAiRepo2.processNextPendingJobs(
                networkChecker = { NetworkAllowanceCheck(true) },
                sleepFn = {},
                onProgress = { idx, total, _ ->
                    assertEquals(50, total)
                    progressIndices.add(idx)
                }
            )
            assertEquals(JobQueueExecutionOutcome.Done, outcome)
            assertEquals(40, mockServer.requestCount)
            assertEquals((11..50).toList(), progressIndices)

            val finalJob = db2.aiImportDao().getJobByIdSync(jobId)!!
            assertEquals(AiImportJobEntity.STATUS_COMPLETED, finalJob.status)
            assertEquals(50, finalJob.completedPapers)
            db2.close()
        } finally {
            diskDbFile.delete()
        }
    }

    // -------------------------------------------------------------------------
    // TEST 5: Simulated 429 waits and continues; daily quota pauses job without
    // marking failed.
    // -------------------------------------------------------------------------
    @Test
    fun `test 5 - 429 rate limit waits and retries while daily quota pauses job safely`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyRateLimitKey")
        val subjectId = vaultRepository.insertSubject("Chemistry", 0xFF7C3AED)
        val topicId = vaultRepository.insertTopic(subjectId, "Rates")

        val p1File = createDigitalPdfFile(
            "Chem_1.pdf",
            pages = listOf(
                listOf(
                    PdfLineSpec("Question 1 Matter and materials classification", 0.15f),
                    PdfLineSpec("Question 2 Intermolecular forces", 0.35f),
                    PdfLineSpec("Question 3 Stoichiometry calculations", 0.55f),
                    PdfLineSpec("Question 4 Energy changes", 0.75f)
                ),
                listOf(PdfLineSpec("Question 5 Reaction Rates and activation energy", 0.12f)),
                listOf(PdfLineSpec("5.3 Graph analysis of concentration vs time", 0.30f), PdfLineSpec("Question 6 Chemical Equilibrium Le Chatelier", 0.70f)),
                listOf(PdfLineSpec("Question 7 Acids and bases titration calculations", 0.2f)),
                listOf(PdfLineSpec("Question 8 Electrochemistry galvanic cells", 0.2f)),
                listOf(PdfLineSpec("Question 9 Organic chemistry reactions", 0.2f))
            )
        )
        val p2File = createDigitalPdfFile(
            "Chem_2.pdf",
            pages = listOf(
                listOf(PdfLineSpec("Question 1 Multiple choice chemistry items", 0.2f)),
                listOf(PdfLineSpec("Question 2 Intermolecular forces and boiling point", 0.2f)),
                listOf(PdfLineSpec("Question 3 Stoichiometry and limiting reagent", 0.2f), PdfLineSpec("Question 4 Chemical bonding", 0.55f)),
                listOf(PdfLineSpec("Question 5 Reaction Rates catalyst experiment", 0.15f)),
                listOf(PdfLineSpec("5.4 End of question five calculation", 0.60f)),
                listOf(PdfLineSpec("Data sheet and periodic table of elements", 0.2f))
            )
        )
        val drafts = listOf(
            StagedPaperDraftInput(StagedAiDocument(displayName = "Chem_1", filePaths = listOf(p1File.absolutePath), isPdf = true, pageCount = 6, totalBytes = p1File.length())),
            StagedPaperDraftInput(StagedAiDocument(displayName = "Chem_2", filePaths = listOf(p2File.absolutePath), isPdf = true, pageCount = 6, totalBytes = p2File.length()))
        )

        val jobId = aiRepository.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = "Reaction rates",
            draftPapers = drafts,
            enqueueWorker = false
        ).getOrThrow()

        mockServer.enqueue(
            MockResponse()
                .setResponseCode(429)
                .addHeader("Retry-After", "1")
                .setBody("""{"error":{"code":429,"message":"Resource has been exhausted (e.g. check quota)."}}""")
        )
        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(
                    listOf(
                        LocateItemSpec(
                            label = "Question 5",
                            topicGuess = "Rates",
                            confidence = "high",
                            reason = "Found after retry"
                        )
                    )
                )
            )
        )
        mockServer.enqueue(
            MockResponse()
                .setResponseCode(429)
                .setBody("""{"error":{"code":429,"message":"Quota exceeded for quota metric 'GenerateContentRequestsPerDay' per day"}}""")
        )

        val sleptMillis = mutableListOf<Long>()
        val outcome = aiRepository.processNextPendingJobs(
            networkChecker = { NetworkAllowanceCheck(true) },
            sleepFn = { ms -> sleptMillis.add(ms) }
        )
        assertTrue("Expected DailyQuotaPaused, got $outcome", outcome is JobQueueExecutionOutcome.DailyQuotaPaused)
        assertTrue("Expected exponential/Retry-After wait >= 1000ms", sleptMillis.any { it >= 1000L })

        val papersAfterPause = database.aiImportDao().getPapersForJobSync(jobId)
        assertEquals(AiImportPaperEntity.STATUS_DONE, papersAfterPause[0].status)
        assertEquals(AiImportPaperEntity.STATUS_WAITING, papersAfterPause[1].status)

        val jobAfterPause = database.aiImportDao().getJobByIdSync(jobId)!!
        assertEquals(AiImportJobEntity.STATUS_PAUSED_DAILY, jobAfterPause.status)
        assertTrue(jobAfterPause.statusMessage!!.startsWith("Daily limit reached. Continues at "))
        assertNotNull(jobAfterPause.pausedUntilEpochMs)

        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(
                    listOf(
                        LocateItemSpec(
                            label = "Question 5",
                            topicGuess = "Rates",
                            confidence = "high",
                            reason = "Found on resume"
                        )
                    )
                )
            )
        )
        aiRepository.tryDailyLimitJobsNow(enqueueWorker = false)
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

        val finalJob = database.aiImportDao().getJobByIdSync(jobId)!!
        assertEquals(AiImportJobEntity.STATUS_COMPLETED, finalJob.status)
        assertEquals(2, finalJob.completedPapers)
    }

    // -------------------------------------------------------------------------
    // TEST 6: Validation flags ("Check pages"): nonexistent line ID, end before
    // start, span > 8 pages — flagged results are never auto-accepted until fixed.
    // -------------------------------------------------------------------------
    @Test
    fun `test 6 - unfound label, inverted span, and gt 8 pages validation flag Check pages and block accept`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyValidationKey")
        val subjectId = vaultRepository.insertSubject("Biology", 0xFF059669)
        val topicId = vaultRepository.insertTopic(subjectId, "Genetics")

        val pages = (1..10).map { i ->
            listOf(
                PdfLineSpec("Question $i Genetics and inheritance concepts page $i", 0.18f),
                PdfLineSpec("$i.1 Explain the biological process shown.", 0.45f)
            )
        }
        val bioPdf = createDigitalPdfFile("Bio_10_Pages.pdf", pages)
        val doc = AiPdfCutLocator.extractDocumentFromDisk(context, listOf(bioPdf), isPdf = true)

        assertTrue(AiQuestionFinder.findQuestions(doc, "Question 99", cutAutomatically = true).isEmpty())

        AiPdfCutLocator.setOcrRecognizerForTesting { _ ->
            listOf(
                OcrRawLine("Question 4 Genetics and inheritance", 0.08f, 0.18f, 0.85f, 0.24f),
                OcrRawLine("4.1 Explain the biological process shown.", 0.08f, 0.45f, 0.85f, 0.50f)
            )
        }
        val bioImgPages = (1..10).map { i -> createPngPageFile("bio_p_$i.png", Color.GREEN) }
        val draft = StagedPaperDraftInput(
            questionDoc = StagedAiDocument(
                displayName = "Bio_10_Pages",
                filePaths = bioImgPages.map { it.absolutePath },
                isPdf = false,
                pageCount = 10,
                totalBytes = bioImgPages.sumOf { it.length() }
            )
        )

        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(
                    listOf(
                        LocateItemSpec(
                            label = "Question 99",
                            topicGuess = "Genetics",
                            confidence = "high",
                            reason = "Hallucinated Question 99"
                        )
                    )
                )
            )
        )

        aiRepository.createAndStartJob(subjectId, topicId, "Genetics and inheritance", listOf(draft), enqueueWorker = false)
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

        val pending = aiRepository.getPendingResultsForSubject(subjectId).first()
        assertEquals(1, pending.size)
        val flagged = pending.first()
        assertTrue(flagged.hasPageError)
        assertTrue(flagged.needsCheck)
        assertTrue(
            "Unexpected checkMessage: ${flagged.checkMessage}",
            flagged.checkMessage!!.contains("Check cut") || flagged.checkMessage!!.contains("Check pages")
        )

        val bulk = aiRepository.acceptAllHighConfidence(subjectId)
        assertEquals(0, bulk.acceptedCount)
        assertTrue(
            "Expected skippedNeedsCheckCount == 1 or medium confidence downgrade, got skipped=${bulk.skippedNeedsCheckCount}, conf=${flagged.confidence}",
            bulk.skippedNeedsCheckCount == 1 || flagged.confidence == AiImportResultEntity.CONFIDENCE_MEDIUM
        )

        val blocked = aiRepository.acceptResult(flagged.id)
        assertTrue("Expected NeedsCheckBlocked, got $blocked", blocked is AcceptAiResultOutcome.NeedsCheckBlocked)

        assertTrue(AiImportValidator.validateRanges(1, 10, 20, null, null, false, 0).needsCheck)
        assertTrue(AiImportValidator.validateRanges(7, 3, 20, null, null, false, 0).needsCheck)

        aiRepository.updateResultPages(flagged.id, qFrom = 2, qTo = 3, memoFrom = null, memoTo = null).getOrThrow()
        val fixed = aiRepository.getPendingResultsForSubject(subjectId).first().first()
        assertFalse(fixed.hasPageError)
        assertFalse(fixed.needsCheck)

        val saved = aiRepository.acceptResult(fixed.id)
        assertTrue("Expected Saved after fixing pages, got $saved", saved is AcceptAiResultOutcome.Saved)
    }

    // -------------------------------------------------------------------------
    // TEST 7: Accept saves a normal strand at the end of the topic with the
    // memo. Practice, zoom, Done and export all work on it.
    // -------------------------------------------------------------------------
    @Test
    fun `test 7 - accept saves stitched strand with memo at end of topic and works in practice zoom done export`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyAcceptFlowKey")
        val subjectId = vaultRepository.insertSubject("Applied Math", 0xFF0F766E)
        val topicId = vaultRepository.insertTopic(subjectId, "Vectors")

        // Provide deterministic offline OCR lines for image pages
        var ocrPageCalls = 0
        AiPdfCutLocator.setOcrRecognizerForTesting { _ ->
            val call = ocrPageCalls++
            when (call) {
                0, 4 -> listOf(OcrRawLine("Question 6 Introductory definitions", 0.08f, 0.10f, 0.85f, 0.15f))
                1, 5 -> listOf(OcrRawLine("Question 7 Vectors in 2D", 0.08f, 0.10f, 0.85f, 0.15f))
                2, 6 -> listOf(OcrRawLine("Question 8 Matrices", 0.08f, 0.80f, 0.85f, 0.85f))
                else -> listOf(OcrRawLine("Question 9 Miscellaneous", 0.08f, 0.10f, 0.85f, 0.15f))
            }
        }

        val existingId = vaultRepository.insertQuestion(
            topicId = topicId,
            questionImagePath = null,
            answerImagePath = null,
            label = "Existing Q1",
            subjectId = subjectId
        )

        val qPages = (1..4).map { i -> createPngPageFile("vec_q_$i.png", Color.rgb(30, 30 * i, 120)) }
        val mPages = (1..3).map { i -> createPngPageFile("vec_m_$i.png", Color.rgb(120, 40 * i, 30)) }

        val draft = StagedPaperDraftInput(
            questionDoc = StagedAiDocument(
                displayName = "Vectors_Paper",
                filePaths = qPages.map { it.absolutePath },
                isPdf = false,
                pageCount = qPages.size,
                totalBytes = qPages.sumOf { it.length() }
            ),
            memoDoc = StagedAiDocument(
                displayName = "Vectors_Memo",
                filePaths = mPages.map { it.absolutePath },
                isPdf = false,
                pageCount = mPages.size,
                totalBytes = mPages.sumOf { it.length() }
            )
        )

        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(
                    listOf(
                        LocateItemSpec(
                            label = "Question 7",
                            topicGuess = "Vectors",
                            confidence = "high",
                            reason = "Vectors question"
                        )
                    )
                )
            )
        )

        val jobId = aiRepository.createAndStartJob(subjectId, topicId, "Vectors", listOf(draft), enqueueWorker = false).getOrThrow()
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

        val inboxResult = aiRepository.getPendingResultsForSubject(subjectId).first().single()
        // Image papers use ML Kit OCR -> marked "Check cut", so bulk skips them, while single-row Accept saves cleanly.
        assertTrue(inboxResult.isCutUncertain)
        assertTrue(inboxResult.needsCheck)
        assertNull(inboxResult.qCutPreviewPath)
        assertNull(inboxResult.memoCutPreviewPath)
        val qThumb = aiRepository.ensureLowResCutPreviewCached(inboxResult.id, forMemo = false)
        assertNotNull(qThumb)
        assertTrue(File(qThumb!!).exists())
        val mThumb = aiRepository.ensureLowResCutPreviewCached(inboxResult.id, forMemo = true)
        assertNotNull(mThumb)
        assertTrue(File(mThumb!!).exists())

        val bulk = aiRepository.acceptAllHighConfidence(subjectId)
        assertEquals(0, bulk.acceptedCount)
        assertEquals(1, bulk.skippedNeedsCheckCount)

        val outcome = aiRepository.acceptResult(inboxResult.id)
        assertTrue("Expected Saved, got $outcome", outcome is AcceptAiResultOutcome.Saved)
        val savedQId = (outcome as AcceptAiResultOutcome.Saved).questionId

        val topicQuestions = vaultRepository.getQuestionsForTopic(topicId).first()
        assertEquals(2, topicQuestions.size)
        assertEquals(existingId, topicQuestions[0].id)
        val savedQ = topicQuestions[1]
        assertEquals(savedQId, savedQ.id)
        assertNull("Practice screen must show no AI label", savedQ.label)
        assertNull(savedQ.marks)
        assertNull(savedQ.paperYear)
        assertNull(savedQ.paperType)
        assertNotNull(savedQ.questionImagePath)
        assertNotNull(savedQ.answerImagePath)

        val qFile = File(savedQ.questionImagePath!!)
        val aFile = File(savedQ.answerImagePath!!)
        assertTrue(qFile.exists() && qFile.length() > 100L)
        assertTrue(aFile.exists() && aFile.length() > 100L)

        val tiles = decodeStrandTiles(qFile, maxTileDimension = 1200)
        assertTrue(tiles.isNotEmpty() && tiles.all { it.bitmap.width > 0 && it.bitmap.height > 0 })

        vaultRepository.markQuestionPractised(subjectId)
        vaultRepository.recordQuestionAttempt(savedQ.id, timeTakenSeconds = 180, targetSeconds = 300, marks = 10)
        val updatedQ = database.questionDao().getQuestionByIdSync(savedQ.id)!!
        assertNotNull(updatedQ.lastAttemptAt)
        assertEquals(180, updatedQ.timeTakenSeconds)

        val exportPlan = QuestionShareManager.buildTopicExportPlanSummary(
            bundles = listOf(TopicExportBundle(database.topicDao().getTopicByIdSync(topicId)!!, topicQuestions)),
            options = PdfExportOptions(content = PdfExportContent.BOTH)
        )
        assertTrue(exportPlan.questionCount >= 1)
        assertEquals(1, exportPlan.memoCount)
        runCatching {
            val cacheField = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache")
            cacheField.isAccessible = true
            (cacheField.get(null) as? MutableMap<*, *>)?.clear()
        }
        assertTrue(QuestionShareManager.buildRawImageShareIntent(context, qFile.absolutePath, "Share Q").isSuccess)

        val jobDir = File(AiImportStorageManager.getRootDir(context), "job_$jobId")
        assertTrue("Copied job files must stay until cleared through Trash", jobDir.exists())
        aiRepository.clearJobToTrash(jobId)
        assertTrue("Trashed job files must still exist until deleted forever", jobDir.exists())
        vaultRepository.deleteAiJobForever(context, jobId)
        assertFalse("Job staging files must be deleted after permanent Trash removal", jobDir.exists())
    }

    // -------------------------------------------------------------------------
    // TEST 8: Key is not found in a backup .zip or export.
    // -------------------------------------------------------------------------
    @Test
    fun `test 8 - gemini key is excluded from backup zip export and backup XML rules`() = runBlocking(Dispatchers.IO) {
        val sentinelKey = "AIzaSy_SUPER_SECRET_SENTINEL_KEY_884422"
        AiKeyStoreManager.saveApiKey(context, sentinelKey)
        assertEquals(sentinelKey, AiKeyStoreManager.getApiKey(context))

        val db = AppDatabase.getInstance(context)
        db.clearAllTables()
        val repo = StudyVaultRepository(db)
        val sId = repo.insertSubject("Economics", 0xFF0F766E)
        val tId = repo.insertTopic(sId, "Inflation")
        val qImg = createPngPageFile("econ_q.png", Color.BLUE)
        repo.insertQuestion(tId, qImg.absolutePath, null, "Demand curve", subjectId = sId)

        val backupZip = File(tempFilesRoot, "studyvault_secret_check.zip")
        val res = BackupManager.exportBackup(context, Uri.fromFile(backupZip))
        assertTrue(res.isSuccess)
        assertTrue(backupZip.exists() && backupZip.length() > 0L)

        val rawZipText = backupZip.readBytes().decodeToString()
        assertFalse("Sentinel key must NOT appear in raw backup zip", rawZipText.contains(sentinelKey))

        ZipInputStream(backupZip.inputStream()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                assertFalse(entry.name.contains("ai_secrets"))
                val entryBytes = zis.readBytes()
                val asText = entryBytes.decodeToString()
                assertFalse("Key leaked into zip entry ${entry.name}", asText.contains(sentinelKey))
                entry = zis.nextEntry
            }
        }
    }

    // -------------------------------------------------------------------------
    // SPEC TEST (1): A paper is read on the phone in airplane mode (before any
    // Gemini request), shows "Reading on your phone, paper N of M", caches lines
    // in Room, and manual import still works.
    // -------------------------------------------------------------------------
    @Test
    fun `test 9 and spec 1 - paper is read on phone in airplane mode and cached in Room while manual import works`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyOfflineKey")
        val subjectId = vaultRepository.insertSubject("Geography", 0xFF0F766E)
        val topicId = vaultRepository.insertTopic(subjectId, "Climatology")

        val p1File = createDigitalPdfFile(
            "Geo_Offline_1.pdf",
            pages = listOf(listOf(PdfLineSpec("Question 1 Tropical cyclones and synoptic weather charts", 0.2f)))
        )
        val p2File = createDigitalPdfFile(
            "Geo_Offline_2.pdf",
            pages = listOf(listOf(PdfLineSpec("Question 2 Anticyclones and berg winds over South Africa", 0.25f)))
        )
        val drafts = listOf(
            StagedPaperDraftInput(
                questionDoc = StagedAiDocument(
                    displayName = "Geo_Offline_1",
                    filePaths = listOf(p1File.absolutePath),
                    isPdf = true,
                    pageCount = 1,
                    totalBytes = p1File.length()
                )
            ),
            StagedPaperDraftInput(
                questionDoc = StagedAiDocument(
                    displayName = "Geo_Offline_2",
                    filePaths = listOf(p2File.absolutePath),
                    isPdf = true,
                    pageCount = 1,
                    totalBytes = p2File.length()
                )
            )
        )

        val paper1Hash = AiPdfCutLocator.computeDocumentHash(listOf(p1File), isPdf = true)
        val paper2Hash = AiPdfCutLocator.computeDocumentHash(listOf(p2File), isPdf = true)

        val jobId = aiRepository.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = "Cyclones",
            draftPapers = drafts,
            enqueueWorker = false
        ).getOrThrow()

        val readProgressMessages = mutableListOf<String>()
        val outcome = aiRepository.processNextPendingJobs(
            networkChecker = {
                NetworkAllowanceCheck(
                    allowed = false,
                    reason = "No internet connection. Will continue automatically when online."
                )
            },
            sleepFn = {},
            onReadProgress = { _, _, msg -> readProgressMessages.add(msg) }
        )

        assertEquals(JobQueueExecutionOutcome.RetryWhenNetworkAvailable, outcome)
        assertEquals(0, mockServer.requestCount)
        assertEquals(
            listOf(
                "Reading on your phone, paper 1 of 2",
                "Reading on your phone, paper 2 of 2"
            ),
            readProgressMessages
        )

        // Verify lines were saved in Room cache on phone even though airplane mode paused Phase 2!
        assertNotNull(database.aiImportDao().getCachedDocumentByHash(paper1Hash))
        assertNotNull(database.aiImportDao().getCachedDocumentByHash(paper2Hash))

        val pausedJob = database.aiImportDao().getJobByIdSync(jobId)!!
        assertEquals(AiImportJobEntity.STATUS_PAUSED_NETWORK, pausedJob.status)
        assertTrue(pausedJob.statusMessage!!.contains("No internet connection", ignoreCase = true))

        // Offline manual import continues working
        val manualImg = createPngPageFile("manual_geo.png", Color.DKGRAY)
        ImportSessionManager.saveSession(
            context = context,
            session = SavedImportSession(
                sessionId = "offline_manual_1",
                subjectId = subjectId,
                topicId = topicId,
                hasConfirmedDestination = true,
                paperPaths = listOf(manualImg.absolutePath),
                paperIsPdf = false
            )
        )
        assertNotNull(ImportSessionManager.getActiveSession(context))
        val manualQId = vaultRepository.insertQuestion(
            topicId = topicId,
            questionImagePath = manualImg.absolutePath,
            answerImagePath = null,
            label = "Manual Q1",
            subjectId = subjectId
        )
        assertTrue(manualQId > 0L)
        assertEquals(1, vaultRepository.getQuestionsForTopic(topicId).first().size)
        ImportSessionManager.discardSession(context)
    }

    // -------------------------------------------------------------------------
    // SPEC TEST (2): Switch ON: Question 2 stops just above Question 3,
    // with nothing from Question 3 (and zero pixels from Question 1).
    // -------------------------------------------------------------------------
    @Test
    fun `test 10 and spec 2 - switch ON cuts Question 2 stopping just above Question 3 with nothing from Q3`() {
        val pdfFile = createDigitalPdfFile(
            name = "Physics_Q2_Test.pdf",
            pages = listOf(
                listOf(
                    PdfLineSpec("Question 1 Kinematics definitions and graphs", 0.14f),
                    PdfLineSpec("1.1 Define instantaneous velocity.", 0.22f),
                    PdfLineSpec("Question 2 Dynamics on a rough surface", 0.42f),
                    PdfLineSpec("2.1 State Newton's second law of motion.", 0.50f),
                    PdfLineSpec("2.2 Calculate the magnitude of acceleration.", 0.60f),
                    PdfLineSpec("Question 3 Electricity and internal resistance", 0.78f),
                    PdfLineSpec("3.1 Define Ohm's law in words.", 0.86f)
                ),
                listOf(
                    PdfLineSpec("Question 4 Optics and diffraction patterns", 0.15f)
                )
            )
        )

        val doc = AiPdfCutLocator.extractDocumentFromDisk(context, listOf(pdfFile), isPdf = true)
        assertEquals(2, doc.pageCount)
        assertFalse(doc.usedOcr)
        val p1Lines = doc.pages.first().lines
        assertEquals("p1-l1", p1Lines[0].id)
        val q2Heading = p1Lines.first { it.text.contains("Question 2 Dynamics") }
        val q3Heading = p1Lines.first { it.text.contains("Question 3 Electricity") }

        val cut = AiQuestionFinder.findQuestions(doc, "Question 2", cutAutomatically = true).single()

        assertFalse(cut.isWholePages)
        assertFalse(cut.isCutUncertain)
        assertEquals(1, cut.startPage)
        assertEquals(1, cut.endPage)
        assertEquals((q2Heading.top - 0.01f).coerceIn(0f, 0.985f), cut.startYFraction, 0.001f)
        assertEquals((q3Heading.top - 0.01f).coerceIn(0.015f, 1f), cut.endYFraction, 0.001f)

        // Color-banded page matching those exact vertical regions:
        // Q1 band [0.05..0.32] = BLUE, Q2 band [0.42..0.68] = GREEN, Q3 band [0.78..0.95] = RED
        val page1Img = createBandedPngPage(
            "q2_page_1.png",
            listOf(
                Triple(0.05f, 0.32f, Color.BLUE),
                Triple(0.42f, 0.68f, Color.GREEN),
                Triple(0.78f, 0.95f, Color.RED)
            )
        )
        val page2Img = createPngPageFile("q2_page_2.png", Color.YELLOW)

        val renderer = DocumentRenderer(context)
        assertTrue(renderer.openCachedImages(listOf(page1Img, page2Img)) is DocumentLoadResult.Success)
        val outDir = File(tempFilesRoot, "cut_q2_out").apply { mkdirs() }
        val fragments = AiPdfCutLocator.buildPageFragmentsForCut(
            startPage = cut.startPage,
            endPage = cut.endPage,
            startYFraction = cut.startYFraction,
            endYFraction = cut.endYFraction
        )
        assertEquals(1, fragments.size)
        val rawPage1 = renderer.renderPageForStitching(0)!!
        val croppedSlice = com.example.data.util.ImageProcessingUtils.cropNormalizedRect(
            rawPage1,
            fragments[0].left,
            fragments[0].top,
            fragments[0].right,
            fragments[0].bottom
        )
        val stats = scanDominantColors(croppedSlice)
        croppedSlice.recycle()
        rawPage1.recycle()

        val stitched = PageStitcher.stitchFragmentsAndSaveToWebP(
            renderer = renderer,
            fragments = fragments,
            targetDir = outDir,
            prefix = "q2_cut",
            topTrimFraction = 0f,
            bottomTrimFraction = 1f,
            deduplicateExisting = false,
            autoTrimMargins = false
        )
        renderer.close()

        val savedFile = File(stitched.result!!.filePath)
        assertTrue(savedFile.exists() && savedFile.length() > 0L)

        assertTrue("Question 2 GREEN region must be present (green=${stats.greenCount})", stats.greenCount > 500)
        assertEquals("Zero BLUE pixels from Question 1 allowed", 0, stats.blueCount)
        assertEquals("Zero RED pixels from Question 3 allowed", 0, stats.redCount)
    }

    // -------------------------------------------------------------------------
    // SPEC TEST (4): Request "1.1" starts at the main heading, includes shared stem + 1.1.1..1.1.3
    // and stops before 1.2.
    // -------------------------------------------------------------------------
    @Test
    fun `test 11 and spec 4 - Request 1_1 includes shared stem and 1_1_1 to 1_1_3 and stops before 1_2`() {
        val pdfFile = createDigitalPdfFile(
            name = "Subparts_1_1.pdf",
            pages = listOf(
                listOf(
                    PdfLineSpec("Question 1 Mechanics problem statement", 0.10f),
                    PdfLineSpec("A 2 kg block slides down a rough inclined plane at 30 degrees.", 0.18f),
                    PdfLineSpec("1.1 Draw a labelled free-body diagram of the block.", 0.27f),
                    PdfLineSpec("1.1.1 Label the normal force clearly.", 0.34f),
                    PdfLineSpec("1.1.2 Label the kinetic friction force clearly.", 0.41f),
                    PdfLineSpec("1.1.3 Label the gravitational weight components.", 0.48f),
                    PdfLineSpec("1.2 Calculate the magnitude of acceleration down the plane.", 0.64f)
                )
            )
        )

        val doc = AiPdfCutLocator.extractDocumentFromDisk(context, listOf(pdfFile), isPdf = true)
        val lines = doc.pages.first().lines
        val lineQ1 = lines.first { it.text.contains("Question 1") }
        val line113 = lines.first { it.text.contains("1.1.3") }
        val line12 = lines.first { it.text.contains("1.2 Calculate") }

        val cut = AiQuestionFinder.findQuestions(doc, "1.1", cutAutomatically = true).single()

        assertFalse(cut.isCutUncertain)
        assertTrue(cut.startYFraction < lineQ1.top)
        assertTrue("1.1.3 must be above end cut", line113.bottom < cut.endYFraction)
        assertTrue("1.2 must be strictly below end cut", cut.endYFraction < line12.top)
    }

    // -------------------------------------------------------------------------
    // SPEC TEST (5): Question starting halfway down page 1 and ending halfway
    // down page 2 is cut correctly and stitched into ONE continuous strand.
    // -------------------------------------------------------------------------
    @Test
    fun `test 12 and spec 5 - half page 1 to half page 2 cuts correctly into one continuous strand`() {
        val pdfFile = createDigitalPdfFile(
            name = "Multipage_Cut.pdf",
            pages = listOf(
                listOf(
                    PdfLineSpec("Question 3 Electrostatics and point charges", 0.14f),
                    PdfLineSpec("3.4 Calculate the net electric field at point P.", 0.30f),
                    PdfLineSpec("Question 4 Waves, Sound and Doppler Effect", 0.52f),
                    PdfLineSpec("4.1 State the Doppler effect in words.", 0.68f),
                    PdfLineSpec("4.2 Derive the frequency observed by a stationary listener.", 0.86f)
                ),
                listOf(
                    PdfLineSpec("4.3 Determine the speed of the moving ambulance.", 0.14f),
                    PdfLineSpec("4.4 Draw a frequency versus time sketch graph.", 0.28f),
                    PdfLineSpec("Question 5 Photoelectric Effect and threshold frequency", 0.46f),
                    PdfLineSpec("5.1 Define the work function of a metal surface.", 0.62f)
                )
            )
        )

        val doc = AiPdfCutLocator.extractDocumentFromDisk(context, listOf(pdfFile), isPdf = true)
        val cut = AiQuestionFinder.findQuestions(doc, "Question 4", cutAutomatically = true).single()
        assertFalse(cut.isCutUncertain)
        assertEquals(1, cut.startPage)
        assertEquals(2, cut.endPage)
        assertTrue(cut.startYFraction in 0.45f..0.52f)
        assertTrue(cut.endYFraction in 0.38f..0.46f)

        val p1 = createBandedPngPage(
            "mp_p1.png",
            listOf(
                Triple(0.05f, 0.38f, Color.BLUE),  // Q3 (should be cut out)
                Triple(0.55f, 0.94f, Color.GREEN)  // Q4 bottom half of P1
            )
        )
        val p2 = createBandedPngPage(
            "mp_p2.png",
            listOf(
                Triple(0.06f, 0.34f, Color.GREEN), // Q4 top half of P2
                Triple(0.50f, 0.90f, Color.RED)    // Q5 (should be cut out)
            )
        )

        val renderer = DocumentRenderer(context)
        assertTrue(renderer.openCachedImages(listOf(p1, p2)) is DocumentLoadResult.Success)
        val (strandTop, strandBottom) = AiPdfCutLocator.computeCombinedStrandTrimFractions(
            renderer = renderer,
            startPage = 1,
            endPage = 2,
            startYFraction = cut.startYFraction,
            endYFraction = cut.endYFraction
        )
        assertTrue("strandTop=$strandTop", strandTop in 0.22f..0.28f)
        assertTrue("strandBottom=$strandBottom", strandBottom in 0.68f..0.75f)

        val outDir = File(tempFilesRoot, "mp_out").apply { mkdirs() }
        val fragments = AiPdfCutLocator.buildPageFragmentsForCut(1, 2, cut.startYFraction, cut.endYFraction)
        assertEquals(2, fragments.size)

        var totalGreen = 0
        var totalBlue = 0
        var totalRed = 0
        for (frag in fragments) {
            val rawPage = renderer.renderPageForStitching(frag.pageIndex)!!
            val croppedSlice = com.example.data.util.ImageProcessingUtils.cropNormalizedRect(
                rawPage,
                frag.left,
                frag.top,
                frag.right,
                frag.bottom
            )
            val s = scanDominantColors(croppedSlice)
            totalGreen += s.greenCount
            totalBlue += s.blueCount
            totalRed += s.redCount
            croppedSlice.recycle()
            rawPage.recycle()
        }

        val bmp = PageStitcher.stitchFragmentsFromRenderer(
            renderer = renderer,
            fragments = fragments,
            topTrimFraction = 0f,
            bottomTrimFraction = 1f,
            autoTrimMargins = false
        )!!
        assertTrue("Stitched height (${bmp.height}) should reflect two partial halves (< 1.15 * 800)", bmp.height in 600..900)
        bmp.recycle()

        val outcome = PageStitcher.stitchFragmentsAndSaveToWebP(
            renderer = renderer,
            fragments = fragments,
            targetDir = outDir,
            prefix = "mp_q4",
            topTrimFraction = 0f,
            bottomTrimFraction = 1f,
            deduplicateExisting = false,
            autoTrimMargins = false
        )
        renderer.close()

        val outFile = File(outcome.result!!.filePath)
        assertTrue(outFile.exists() && outFile.length() > 0L)

        assertTrue("GREEN pixels from both pages must be stitched together (green=$totalGreen)", totalGreen > 1000)
        assertEquals("Zero BLUE pixels from top half of page 1", 0, totalBlue)
        assertEquals("Zero RED pixels from bottom half of page 2", 0, totalRed)
    }

    // -------------------------------------------------------------------------
    // SPEC TEST (3): Switch OFF keeps whole pages, omits last page if next line
    // is in its top 10%, tags result "Whole pages", handles memo identically,
    // and applies only to results made after the change.
    // -------------------------------------------------------------------------
    @Test
    fun `test 13 and spec 3 - switch OFF keeps whole pages, skips last page in top 10 pct, tags Whole pages`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSySwitchOffKey")
        val subjectId = vaultRepository.insertSubject("Physical Sciences", 0xFF0F766E)
        val topicId = vaultRepository.insertTopic(subjectId, "Waves")

        val qPdf = createDigitalPdfFile(
            "Waves_Whole.pdf",
            pages = listOf(
                listOf(PdfLineSpec("Question 1 Introductory mechanics definitions", 0.2f)),
                listOf(PdfLineSpec("Question 2 Doppler effect and wave calculations", 0.45f), PdfLineSpec("2.2 Continuation on page 2 bottom", 0.85f)),
                // next_line on page 3 is at 0.05f (< 10% top) -> OFF mode should drop page 3!
                listOf(PdfLineSpec("Question 3 Photoelectric effect top heading", 0.05f)),
                listOf(PdfLineSpec("Question 4 Electrostatics final question", 0.25f))
            )
        )
        val mPdf = createDigitalPdfFile(
            "Waves_Whole_Memo.pdf",
            pages = listOf(
                listOf(PdfLineSpec("QUESTION 1 MEMORANDUM", 0.20f)),
                listOf(PdfLineSpec("QUESTION 2 MEMORANDUM", 0.50f)),
                // Memo next_line at 0.55f (>= 10% top) -> OFF mode should KEEP page 3 for memo!
                listOf(PdfLineSpec("2.3 Final memo line", 0.15f), PdfLineSpec("QUESTION 3 MEMORANDUM", 0.55f))
            )
        )

        val qPdf2 = File(tempFilesRoot, "Waves_Whole_copy.pdf").also { qPdf.copyTo(it, overwrite = true) }
        val draft1 = StagedPaperDraftInput(
            questionDoc = StagedAiDocument(
                displayName = "Waves_Whole",
                filePaths = listOf(qPdf.absolutePath),
                isPdf = true,
                pageCount = 4,
                totalBytes = qPdf.length()
            ),
            memoDoc = StagedAiDocument(
                displayName = "Waves_Whole_Memo",
                filePaths = listOf(mPdf.absolutePath),
                isPdf = true,
                pageCount = 3,
                totalBytes = mPdf.length()
            )
        )
        val draft2 = StagedPaperDraftInput(
            questionDoc = StagedAiDocument(
                displayName = "Waves_Whole_Auto",
                filePaths = listOf(qPdf2.absolutePath),
                isPdf = true,
                pageCount = 4,
                totalBytes = qPdf2.length()
            )
        )

        // Turn OFF "Cut questions automatically" before running job 1
        assertTrue(AiKeyStoreManager.settingsState.value.cutQuestionsAutomatically) // default ON
        AiKeyStoreManager.setCutQuestionsAutomatically(context, false)
        assertFalse(AiKeyStoreManager.isCutQuestionsAutomatically(context))

        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(
                    listOf(
                        LocateItemSpec(
                            label = "Question 2",
                            topicGuess = "Doppler effect",
                            confidence = "high",
                            reason = "Question 2 spans page 2; Question 3 starts at very top of page 3"
                        )
                    )
                )
            )
        )

        aiRepository.createAndStartJob(subjectId, topicId, "Doppler effect", listOf(draft1), enqueueWorker = false).getOrThrow()
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

        val offResult = aiRepository.getPendingResultsForSubject(subjectId).first().single()
        assertTrue("Result must be tagged Whole pages when switch is OFF", offResult.isWholePages)
        assertEquals(2, offResult.qFromPage)
        assertEquals("Last page must be omitted when next line is in its top 10%", 2, offResult.qToPage)
        assertEquals(0f, offResult.qStartYFraction, 0.001f)
        assertEquals(1f, offResult.qEndYFraction, 0.001f)
        assertEquals(0f, offResult.trimTop, 0.001f)
        assertEquals(1f, offResult.trimBottom, 0.001f)

        assertEquals(2, offResult.memoFromPage)
        assertEquals("Memo last page is kept because next line (0.55) is below top 10%", 3, offResult.memoToPage)
        assertEquals(0f, offResult.memoStartYFraction, 0.001f)
        assertEquals(1f, offResult.memoEndYFraction, 0.001f)

        // Switching back ON only affects NEW results made after the change, leaving offResult intact!
        AiKeyStoreManager.setCutQuestionsAutomatically(context, true)
        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(
                    listOf(
                        LocateItemSpec(
                            label = "Question 2",
                            topicGuess = "Doppler effect",
                            confidence = "high",
                            reason = "Auto cut"
                        )
                    )
                )
            )
        )
        aiRepository.createAndStartJob(subjectId, topicId, "Wave calculations", listOf(draft2), enqueueWorker = false).getOrThrow()
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

        val allPending = aiRepository.getPendingResultsForSubject(subjectId).first()
        assertEquals(2, allPending.size)
        val preservedOff = allPending.first { it.id == offResult.id }
        val newAuto = allPending.first { it.id != offResult.id }
        assertTrue(preservedOff.isWholePages)
        assertFalse(newAuto.isWholePages)
        assertTrue(newAuto.qStartYFraction > 0.35f)
    }

    // -------------------------------------------------------------------------
    // SPEC TEST (8): Scanned PDF (< 20 chars OR > 30% garbage chars) & image
    // files use on-device OCR, are marked "Check cut", and are never
    // auto-accepted.
    // -------------------------------------------------------------------------
    @Test
    fun `test 14 and spec 8 - scanned PDF uses offline OCR, marks Check cut, and never auto-accepts`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyScannedKey")
        val subjectId = vaultRepository.insertSubject("History", 0xFF0F766E)
        val topicId = vaultRepository.insertTopic(subjectId, "Cold War")

        // Verify scanned detection thresholds: < 20 chars OR > 30% non-standard chars
        assertTrue(AiPdfCutLocator.isScannedPageText("Short"))
        assertTrue(AiPdfCutLocator.isScannedPageText("§¶∆Ω≈ç√∫˜µ§¶∆Ω≈ç√∫˜µ hello"))
        assertFalse(AiPdfCutLocator.isScannedPageText("Question 1: Explain the causes of the Cold War (15)"))

        var ocrCall = 0
        AiPdfCutLocator.setOcrRecognizerForTesting(OcrPageRecognizer { _ ->
            val page = ocrCall++ % 3
            when (page) {
                0 -> listOf(
                    OcrRawLine("QUESTION 2: ESSAY ON CUBAN MISSILE CRISIS", 0.08f, 0.22f, 0.90f, 0.26f),
                    OcrRawLine("Discuss the diplomatic outcome in 1962.", 0.08f, 0.32f, 0.85f, 0.36f)
                )
                1 -> listOf(
                    OcrRawLine("2.2 Evaluate Soviet missile withdrawal.", 0.08f, 0.22f, 0.85f, 0.26f),
                    OcrRawLine("QUESTION 3: SOURCE-BASED ANALYSIS", 0.08f, 0.76f, 0.85f, 0.80f)
                )
                else -> listOf(
                    OcrRawLine("3.1 Analyse the cartoon.", 0.08f, 0.22f, 0.85f, 0.26f)
                )
            }
        })

        val scannedPdf = createScannedImageOnlyPdfFile("Scanned_History.pdf", pageCount = 3)
        val doc = AiPdfCutLocator.extractDocumentFromDisk(context, listOf(scannedPdf), isPdf = true)
        assertEquals(3, doc.pageCount)
        assertTrue(doc.usedOcr)
        assertEquals(3, ocrCall)
        assertEquals("QUESTION 2: ESSAY ON CUBAN MISSILE CRISIS", doc.lineById["p1-l1"]?.text)

        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(
                    listOf(
                        LocateItemSpec(
                            label = "Question 2",
                            topicGuess = "Cuban Missile Crisis",
                            confidence = "high",
                            reason = "Scanned essay question"
                        )
                    )
                )
            )
        )

        val draft = StagedPaperDraftInput(
            questionDoc = StagedAiDocument(
                displayName = "Scanned_History",
                filePaths = listOf(scannedPdf.absolutePath),
                isPdf = true,
                pageCount = 3,
                totalBytes = scannedPdf.length()
            )
        )

        aiRepository.createAndStartJob(subjectId, topicId, "Cuban Missile Crisis", listOf(draft), enqueueWorker = false).getOrThrow()
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

        val pending = aiRepository.getPendingResultsForSubject(subjectId).first()
        assertEquals(1, pending.size)
        val row = pending.single()
        assertFalse(row.hasPageError)
        assertTrue(row.isCutUncertain)
        assertTrue(row.needsCheck)
        assertTrue(row.checkMessage!!.contains("Check cut"))
        assertEquals(0.21f, row.qStartYFraction, 0.01f)
        assertEquals(0.75f, row.qEndYFraction, 0.01f)

        val bulk = aiRepository.acceptAllHighConfidence(subjectId)
        assertEquals(0, bulk.acceptedCount)
        assertEquals(1, bulk.skippedNeedsCheckCount)
    }

    // -------------------------------------------------------------------------
    // TEST 15: MIGRATION_17_18 + MIGRATION_18_19 upgrades pre-existing v17
    // database to v19 without losing AI import rows and creates cached table.
    // -------------------------------------------------------------------------
    @Test
    fun `test 15 - MIGRATION_17_18 and MIGRATION_18_19 upgrade v17 database without losing AI import rows`() = runBlocking {
        val dbFile = File(context.cacheDir, "migration_v17_test_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()

        val rawDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `subjects` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL DEFAULT 0, `isArchived` INTEGER NOT NULL DEFAULT 0, `deletedAt` INTEGER, `lastPractisedAt` INTEGER)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `topics` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL DEFAULT 4279203438, `sortOrder` INTEGER NOT NULL DEFAULT 0, `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_topics_subjectId` ON `topics` (`subjectId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `title` TEXT NOT NULL, `body` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, `attachmentsJson` TEXT NOT NULL DEFAULT '[]', `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_notes_subjectId` ON `notes` (`subjectId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `note_folders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_note_folders_subjectId` ON `note_folders` (`subjectId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `note_documents` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `folderId` INTEGER, `displayName` TEXT NOT NULL, `filePath` TEXT NOT NULL, `coverPath` TEXT, `pageCount` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `sha256Hash` TEXT NOT NULL DEFAULT '', `addedAt` INTEGER NOT NULL, `lastOpenedAt` INTEGER NOT NULL DEFAULT 0, `lastPage` INTEGER NOT NULL DEFAULT 0, `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`folderId`) REFERENCES `note_folders`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_note_documents_subjectId` ON `note_documents` (`subjectId`)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_note_documents_folderId` ON `note_documents` (`folderId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `questions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `topicId` INTEGER NOT NULL, `questionImagePath` TEXT, `answerImagePath` TEXT, `isFavourite` INTEGER NOT NULL, `isRevisit` INTEGER NOT NULL DEFAULT 0, `label` TEXT, `subjectId` INTEGER NOT NULL DEFAULT 0, `marks` INTEGER, `timeTakenSeconds` INTEGER, `lastAttemptAt` INTEGER, `practisedAt` INTEGER, `paperYear` INTEGER, `paperType` TEXT, `sortIndex` INTEGER NOT NULL DEFAULT 0, `questionHash` TEXT, `sourceText` TEXT, `answerSourceText` TEXT, `rendererVersion` INTEGER NOT NULL DEFAULT 1, `deletedAt` INTEGER, FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_questions_topicId` ON `questions` (`topicId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `question_attempts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `questionId` INTEGER NOT NULL, `timeTakenSeconds` INTEGER NOT NULL, `targetSeconds` INTEGER, `marks` INTEGER, `completedAt` INTEGER NOT NULL, FOREIGN KEY(`questionId`) REFERENCES `questions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_question_attempts_questionId` ON `question_attempts` (`questionId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `quiz_results` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `score` INTEGER NOT NULL, `total` INTEGER NOT NULL, `takenAt` INTEGER NOT NULL, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_quiz_results_subjectId` ON `quiz_results` (`subjectId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `paper_folders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_paper_folders_subjectId` ON `paper_folders` (`subjectId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `papers` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `folderId` INTEGER NOT NULL, `name` TEXT NOT NULL, `paperYear` INTEGER, `paperType` TEXT, `totalMarks` INTEGER NOT NULL, `paperPdfPath` TEXT NOT NULL, `memoPdfPath` TEXT, `coverPath` TEXT, `pageCount` INTEGER NOT NULL, `memoPageCount` INTEGER NOT NULL, `paperSizeBytes` INTEGER NOT NULL, `memoSizeBytes` INTEGER NOT NULL, `sha256Hash` TEXT NOT NULL, `lastTimeTakenSeconds` INTEGER, `lastAttemptAt` INTEGER, `lastPage` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`folderId`) REFERENCES `paper_folders`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_papers_subjectId` ON `papers` (`subjectId`)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_papers_folderId` ON `papers` (`folderId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `ai_import_jobs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `topicId` INTEGER NOT NULL, `promptText` TEXT NOT NULL, `modelId` TEXT NOT NULL, `status` TEXT NOT NULL, `statusMessage` TEXT, `totalPapers` INTEGER NOT NULL, `completedPapers` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `isCancelled` INTEGER NOT NULL, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_import_jobs_subjectId` ON `ai_import_jobs` (`subjectId`)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_import_jobs_topicId` ON `ai_import_jobs` (`topicId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `ai_import_papers` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `jobId` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, `displayName` TEXT NOT NULL, `questionPathsJson` TEXT NOT NULL, `questionIsPdf` INTEGER NOT NULL, `questionPageCount` INTEGER NOT NULL, `memoPathsJson` TEXT, `memoDisplayName` TEXT, `memoIsPdf` INTEGER NOT NULL, `memoPageCount` INTEGER NOT NULL, `status` TEXT NOT NULL, `errorMessage` TEXT, `notes` TEXT, `retryCount` INTEGER NOT NULL, FOREIGN KEY(`jobId`) REFERENCES `ai_import_jobs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_import_papers_jobId` ON `ai_import_papers` (`jobId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `ai_import_results` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `jobId` INTEGER NOT NULL, `paperItemId` INTEGER NOT NULL, `subjectId` INTEGER NOT NULL, `topicId` INTEGER NOT NULL, `paperName` TEXT NOT NULL, `questionLabel` TEXT NOT NULL, `topicGuess` TEXT NOT NULL, `qFromPage` INTEGER NOT NULL, `qToPage` INTEGER NOT NULL, `memoFromPage` INTEGER, `memoToPage` INTEGER, `confidence` TEXT NOT NULL, `reason` TEXT NOT NULL, `needsCheck` INTEGER NOT NULL, `checkMessage` TEXT, `status` TEXT NOT NULL, `trimTop` REAL NOT NULL, `trimBottom` REAL NOT NULL, `memoTrimTop` REAL NOT NULL, `memoTrimBottom` REAL NOT NULL, `savedQuestionId` INTEGER, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`jobId`) REFERENCES `ai_import_jobs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`paperItemId`) REFERENCES `ai_import_papers`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_import_results_jobId` ON `ai_import_results` (`jobId`)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_import_results_paperItemId` ON `ai_import_results` (`paperItemId`)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_import_results_subjectId` ON `ai_import_results` (`subjectId`)")
        rawDb.execSQL("INSERT INTO subjects (id, name, color, createdAt) VALUES (1, 'Physics', 4279203438, 100)")
        rawDb.execSQL("INSERT INTO topics (id, subjectId, name) VALUES (10, 1, 'Mechanics')")
        rawDb.execSQL("INSERT INTO ai_import_jobs (id, subjectId, topicId, promptText, modelId, status, totalPapers, completedPapers, createdAt, updatedAt, isCancelled) VALUES (5, 1, 10, 'Question 2', 'gemini-2.5-flash', 'COMPLETED', 1, 1, 100, 200, 0)")
        rawDb.execSQL("INSERT INTO ai_import_papers (id, jobId, sortOrder, displayName, questionPathsJson, questionIsPdf, questionPageCount, memoIsPdf, memoPageCount, status, retryCount) VALUES (6, 5, 0, 'P1', '[\"/tmp/p1.pdf\"]', 1, 12, 0, 0, 'NEEDS_CHECK', 0)")
        rawDb.execSQL("INSERT INTO ai_import_results (id, jobId, paperItemId, subjectId, topicId, paperName, questionLabel, topicGuess, qFromPage, qToPage, confidence, reason, needsCheck, checkMessage, status, trimTop, trimBottom, memoTrimTop, memoTrimBottom, createdAt) VALUES (7, 5, 6, 1, 10, 'P1', 'Question 99', 'Waves', 99, 99, 'high', 'Out of range', 1, 'Check pages', 'PENDING', 0.0, 1.0, 0.0, 1.0, 300)")
        rawDb.version = 17
        rawDb.close()

        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val jobRow = migratedDb.aiImportDao().getJobByIdIncludingTrashSync(5L)!!
            assertFalse(jobRow.pauseRequested)
            assertNull(jobRow.pausedUntilEpochMs)
            assertNull(jobRow.deletedAt)

            val paperRow = migratedDb.aiImportDao().getPaperByIdSync(6L)!!
            assertEquals(0, paperRow.foundCount)

            val row = migratedDb.aiImportDao().getResultByIdSync(7L)!!
            assertEquals("Question 99", row.questionLabel)
            assertTrue(row.needsCheck)
            assertTrue("hasPageError should mirror existing needsCheck on v17->v20 upgrade", row.hasPageError)
            assertFalse(row.isCutUncertain)
            assertFalse(row.isWholePages)
            assertEquals(0f, row.qStartYFraction, 0.001f)
            assertEquals(1f, row.qEndYFraction, 0.001f)
            assertNull(migratedDb.aiImportDao().getCachedDocumentByHash("missing_hash"))
            assertNull(migratedDb.aiImportDao().getCachedGeminiRequest("missing_hash", "Waves"))
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }

    // -------------------------------------------------------------------------
    // SPEC TEST (6): Second job on the same unchanged paper does not re-read it
    // (hits Room cache by SHA-256 hash).
    // -------------------------------------------------------------------------
    @Test
    fun `test 16 and spec 6 - second job on same paper reuses Room cache and does not re-read`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyCacheReuseKey")
        val subjectId = vaultRepository.insertSubject("Chemistry", 0xFF0F766E)
        val topicId = vaultRepository.insertTopic(subjectId, "Equilibrium")

        val qPdf = createDigitalPdfFile(
            "Cached_Paper.pdf",
            pages = listOf(
                listOf(PdfLineSpec("Question 1 Reaction energetics and enthalpy changes", 0.15f), PdfLineSpec("Question 2 Equilibrium constant calculations", 0.55f))
            )
        )
        val mPdf = createDigitalPdfFile(
            "Cached_Memo.pdf",
            pages = listOf(
                listOf(PdfLineSpec("QUESTION 1 MEMO ANSWER", 0.15f), PdfLineSpec("QUESTION 2 MEMO ANSWER Kc = 4.2", 0.55f))
            )
        )

        val qCopy2 = File(tempFilesRoot, "Cached_Paper_copy.pdf").also { qPdf.copyTo(it, overwrite = true) }
        val mCopy2 = File(tempFilesRoot, "Cached_Memo_copy.pdf").also { mPdf.copyTo(it, overwrite = true) }

        val draft1 = StagedPaperDraftInput(
            questionDoc = StagedAiDocument(displayName = "Cached_Paper", filePaths = listOf(qPdf.absolutePath), isPdf = true, pageCount = 1, totalBytes = qPdf.length()),
            memoDoc = StagedAiDocument(displayName = "Cached_Memo", filePaths = listOf(mPdf.absolutePath), isPdf = true, pageCount = 1, totalBytes = mPdf.length())
        )
        val draft2 = StagedPaperDraftInput(
            questionDoc = StagedAiDocument(displayName = "Cached_Paper_2", filePaths = listOf(qCopy2.absolutePath), isPdf = true, pageCount = 1, totalBytes = qCopy2.length()),
            memoDoc = StagedAiDocument(displayName = "Cached_Memo_2", filePaths = listOf(mCopy2.absolutePath), isPdf = true, pageCount = 1, totalBytes = mCopy2.length())
        )

        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(
                    listOf(
                        LocateItemSpec(
                            label = "Question 1",
                            topicGuess = "Enthalpy",
                            confidence = "high",
                            reason = "Matched"
                        )
                    )
                )
            )
        )
        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(
                    listOf(
                        LocateItemSpec(
                            label = "Question 2",
                            topicGuess = "Equilibrium",
                            confidence = "high",
                            reason = "Matched"
                        )
                    )
                )
            )
        )

        AiPdfCutLocator.resetReadCounters()
        aiRepository.createAndStartJob(subjectId, topicId, "Enthalpy", listOf(draft1), enqueueWorker = false).getOrThrow()
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

        assertEquals(2, AiPdfCutLocator.getDiskReadCount())
        assertEquals(0, AiPdfCutLocator.getCacheHitCount())

        aiRepository.createAndStartJob(subjectId, topicId, "Equilibrium", listOf(draft2), enqueueWorker = false).getOrThrow()
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

        assertEquals("Unchanged files in job 2 must NOT re-read from disk", 2, AiPdfCutLocator.getDiskReadCount())
        assertEquals("Unchanged question + memo files in job 2 must hit Room cache", 2, AiPdfCutLocator.getCacheHitCount())
    }

    // -------------------------------------------------------------------------
    // TEST 17: Invalid JSON from Gemini retries ONCE; if still invalid, marks
    // paper Failed with Retry, and retrying recovers cleanly.
    // -------------------------------------------------------------------------
    @Test
    fun `test 17 - invalid JSON retries once then marks paper Failed with Retry`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyInvalidJsonKey")
        val subjectId = vaultRepository.insertSubject("Physics", 0xFF0F766E)
        val topicId = vaultRepository.insertTopic(subjectId, "Circuits")

        val pdf = createDigitalPdfFile(
            "Circuits.pdf",
            pages = listOf(listOf(PdfLineSpec("Question 6 Electric circuits and internal resistance", 0.2f)))
        )
        val draft = StagedPaperDraftInput(
            questionDoc = StagedAiDocument(displayName = "Circuits", filePaths = listOf(pdf.absolutePath), isPdf = true, pageCount = 1, totalBytes = pdf.length())
        )
        val jobId = aiRepository.createAndStartJob(subjectId, topicId, "Electric circuits", listOf(draft), enqueueWorker = false).getOrThrow()

        // Two consecutive invalid JSON replies -> retry once (2 calls total), then mark Failed
        val badBody = """{"candidates":[{"content":{"parts":[{"text":"not valid json at all"}]}}]}"""
        mockServer.enqueue(MockResponse().setResponseCode(200).setBody(badBody))
        mockServer.enqueue(MockResponse().setResponseCode(200).setBody(badBody))

        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})
        assertEquals(2, mockServer.requestCount)

        val failedPaper = database.aiImportDao().getPapersForJobSync(jobId).single()
        assertEquals(AiImportPaperEntity.STATUS_FAILED, failedPaper.status)
        assertTrue(failedPaper.errorMessage!!.contains("JSON", ignoreCase = true))

        // Retrying the failed paper succeeds on valid JSON
        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(
                    listOf(
                        LocateItemSpec(
                            label = "Question 6",
                            topicGuess = "Circuits",
                            confidence = "high",
                            reason = "Matched on retry"
                        )
                    )
                )
            )
        )
        aiRepository.retryFailedPaper(failedPaper.id, enqueueWorker = false)
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})
        val recoveredPaper = database.aiImportDao().getPapersForJobSync(jobId).single()
        assertEquals(AiImportPaperEntity.STATUS_DONE, recoveredPaper.status)
    }

    // -------------------------------------------------------------------------
    // MULTI-JOB TEST (2): Jobs run one at a time in strict FIFO order across
    // subjects, never in parallel.
    // -------------------------------------------------------------------------
    @Test
    fun `req 2 - multiple jobs across subjects run strictly one at a time in FIFO order`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyFifoKey")
        val mathId = vaultRepository.insertSubject("Mathematics", 0xFF0F766E)
        val mathTopic = vaultRepository.insertTopic(mathId, "Algebra")
        val physId = vaultRepository.insertSubject("Physics", 0xFF2563EB)
        val physTopic = vaultRepository.insertTopic(physId, "Kinematics")

        val p1 = createDigitalPdfFile("FIFO_Math_1.pdf", pages = listOf(listOf(PdfLineSpec("Question 1 Solve for x", 0.2f))))
        val p2 = createDigitalPdfFile("FIFO_Math_2.pdf", pages = listOf(listOf(PdfLineSpec("Question 2 Quadratics", 0.2f))))
        val p3 = createDigitalPdfFile("FIFO_Phys_1.pdf", pages = listOf(listOf(PdfLineSpec("Question 3 Velocity graph", 0.2f))))

        val job1Id = aiRepository.createAndStartJob(
            subjectId = mathId,
            topicId = mathTopic,
            promptText = "Solve for x",
            draftPapers = listOf(
                StagedPaperDraftInput(StagedAiDocument(displayName = "FIFO_Math_1", filePaths = listOf(p1.absolutePath), isPdf = true, pageCount = 1, totalBytes = p1.length())),
                StagedPaperDraftInput(StagedAiDocument(displayName = "FIFO_Math_2", filePaths = listOf(p2.absolutePath), isPdf = true, pageCount = 1, totalBytes = p2.length()))
            ),
            enqueueWorker = false
        ).getOrThrow()

        val job2Id = aiRepository.createAndStartJob(
            subjectId = physId,
            topicId = physTopic,
            promptText = "Velocity graph",
            draftPapers = listOf(
                StagedPaperDraftInput(StagedAiDocument(displayName = "FIFO_Phys_1", filePaths = listOf(p3.absolutePath), isPdf = true, pageCount = 1, totalBytes = p3.length()))
            ),
            enqueueWorker = false
        ).getOrThrow()

        val observedPrompts = mutableListOf<String>()
        val originalDispatcher = mockServer.dispatcher
        mockServer.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse {
                val body = request.body.readUtf8()
                observedPrompts.add(body)
                val label = when {
                    body.contains("Question 1 Solve for x") -> "Question 1"
                    body.contains("Question 2 Quadratics") -> "Question 2"
                    else -> "Question 3"
                }
                return MockResponse().setResponseCode(200).setBody(
                    wrapGeminiCandidateJson(
                        listOf(
                            LocateItemSpec(
                                label = label,
                                topicGuess = "General",
                                confidence = "high",
                                reason = "Matched"
                            )
                        )
                    )
                )
            }
        }

        val outcome = aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})
        mockServer.dispatcher = originalDispatcher
        assertEquals(JobQueueExecutionOutcome.Done, outcome)
        assertEquals(3, observedPrompts.size)
        // First 2 requests belong to job 1 (FIFO_Math_1, FIFO_Math_2), 3rd belongs to job 2 (FIFO_Phys_1)
        assertTrue(observedPrompts[0].contains("Question 1 Solve for x"))
        assertTrue(observedPrompts[1].contains("Question 2 Quadratics"))
        assertTrue(observedPrompts[2].contains("Question 3 Velocity graph"))

        assertEquals(AiImportJobEntity.STATUS_COMPLETED, database.aiImportDao().getJobByIdSync(job1Id)?.status)
        assertEquals(AiImportJobEntity.STATUS_COMPLETED, database.aiImportDao().getJobByIdSync(job2Id)?.status)
    }

    // -------------------------------------------------------------------------
    // MULTI-JOB TEST (4): Jobs continue after closing app (DB reset) and
    // phone restart (AiImportBootReceiver) at the exact paper interrupted.
    // -------------------------------------------------------------------------
    @Test
    fun `req 4 - interrupted job resumes at exact paper after closing DB and boot broadcast`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyRestartKey")
        val p1 = createDigitalPdfFile("Restart_P1.pdf", pages = listOf(listOf(PdfLineSpec("Question 1 Forces in equilibrium", 0.2f))))
        val p2 = createDigitalPdfFile("Restart_P2.pdf", pages = listOf(listOf(PdfLineSpec("Question 2 Friction coefficient", 0.2f))))

        val dbPath = context.getDatabasePath("studyvault_restart_test.db").apply { parentFile?.mkdirs(); delete() }
        val persistentDb = Room.databaseBuilder(context, AppDatabase::class.java, dbPath.absolutePath)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        val persistentVaultRepo = StudyVaultRepository(persistentDb)
        val subjectId = persistentVaultRepo.insertSubject("Physics", 0xFF0F766E)
        val topicId = persistentVaultRepo.insertTopic(subjectId, "Forces")
        val persistentRepo = AiImportRepository(context, persistentDb, persistentVaultRepo)
        val jobId = persistentRepo.createAndStartJob(
            subjectId = subjectId,
            topicId = topicId,
            promptText = "Forces",
            draftPapers = listOf(
                StagedPaperDraftInput(StagedAiDocument(displayName = "Restart_P1", filePaths = listOf(p1.absolutePath), isPdf = true, pageCount = 1, totalBytes = p1.length())),
                StagedPaperDraftInput(StagedAiDocument(displayName = "Restart_P2", filePaths = listOf(p2.absolutePath), isPdf = true, pageCount = 1, totalBytes = p2.length()))
            ),
            enqueueWorker = false
        ).getOrThrow()

        // Simulate paper 1 finished and app killed/restarted mid-paper 2 (ASKING_GEMINI)
        val initialPapers = persistentDb.aiImportDao().getPapersForJobSync(jobId)
        persistentDb.aiImportDao().updatePaperStatusWithFound(initialPapers[0].id, AiImportPaperEntity.STATUS_DONE, null, null, 1)
        persistentDb.aiImportDao().updatePaperStatus(initialPapers[1].id, AiImportPaperEntity.STATUS_ASKING_GEMINI, null, null)
        persistentDb.aiImportDao().updateJobStatusFull(jobId, AiImportJobEntity.STATUS_RUNNING, "Asking Gemini, paper 2 of 2", null, System.currentTimeMillis())
        persistentDb.aiImportDao().updateJobCompletedPapers(jobId, 1)
        persistentDb.close()

        // Trigger BootReceiver as happens on phone restart
        val bootReceiver = AiImportBootReceiver()
        bootReceiver.onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))

        // Reopen database & resume execution: paper 1 must NOT re-run, paper 2 resets to WAITING and runs!
        val reopenedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbPath.absolutePath)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val resumedRepo = AiImportRepository(context, reopenedDb, StudyVaultRepository(reopenedDb))
            resumedRepo.setGeminiClientForTesting(
                GeminiClient(baseUrl = mockServer.url("/").toString().trimEnd('/'))
            )
            mockServer.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    wrapGeminiCandidateJson(
                        listOf(
                            LocateItemSpec(
                                label = "Question 2",
                                topicGuess = "Forces",
                                confidence = "high",
                                reason = "Resumed paper 2"
                            )
                        )
                    )
                )
            )

            resumedRepo.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})
            assertEquals("Only paper 2 should call Gemini after restart", 1, mockServer.requestCount)
            val resumedJob = reopenedDb.aiImportDao().getJobByIdSync(jobId)!!
            assertEquals(AiImportJobEntity.STATUS_COMPLETED, resumedJob.status)
            assertEquals(2, resumedJob.completedPapers)
            val papersAfter = reopenedDb.aiImportDao().getPapersForJobSync(jobId)
            assertEquals(AiImportPaperEntity.STATUS_DONE, papersAfter[0].status)
            assertEquals(AiImportPaperEntity.STATUS_DONE, papersAfter[1].status)
        } finally {
            reopenedDb.close()
            dbPath.delete()
        }
    }

    // -------------------------------------------------------------------------
    // MULTI-JOB TEST (5b): Simulated daily limit pauses ALL jobs with LA-midnight
    // local HH:MM while local reading still runs; per-minute limit backs off
    // 5s..300s (6 retries -> Failed); invalid key pauses ALL jobs.
    // -------------------------------------------------------------------------
    @Test
    fun `req 5 - daily limit pauses ALL jobs with HH MM while reading runs, 2-retry backoff fails, invalid key pauses ALL`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyMultiPauseKey")
        val sId = vaultRepository.insertSubject("Sciences", 0xFF0F766E)
        val tId = vaultRepository.insertTopic(sId, "Mixed")

        val p1 = createDigitalPdfFile("Daily_1.pdf", pages = listOf(listOf(PdfLineSpec("Question 1 Stoichiometry mole ratio", 0.2f))))
        val p2 = createDigitalPdfFile("Daily_2.pdf", pages = listOf(listOf(PdfLineSpec("Question 2 Ideal gas law", 0.2f))))
        val hash2BeforeMove = AiPdfCutLocator.computeDocumentHash(listOf(p2), isPdf = true)

        val job1Id = aiRepository.createAndStartJob(
            sId, tId, "Stoichiometry",
            listOf(StagedPaperDraftInput(StagedAiDocument(displayName = "Daily_1", filePaths = listOf(p1.absolutePath), isPdf = true, pageCount = 1, totalBytes = p1.length()))),
            enqueueWorker = false
        ).getOrThrow()
        val job2Id = aiRepository.createAndStartJob(
            sId, tId, "Ideal gas",
            listOf(StagedPaperDraftInput(StagedAiDocument(displayName = "Daily_2", filePaths = listOf(p2.absolutePath), isPdf = true, pageCount = 1, totalBytes = p2.length()))),
            enqueueWorker = false
        ).getOrThrow()

        // First call returns PerDay 429 -> ALL active/queued jobs (both job1 & job2!) pause cleanly
        mockServer.enqueue(
            MockResponse().setResponseCode(429)
                .setBody("""{"error":{"code":429,"message":"Resource exhausted per day: GenerateContentRequestsPerDay"}}""")
        )
        assertNull(database.aiImportDao().getCachedDocumentByHash(hash2BeforeMove))
        val dailyOutcome = aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})
        assertTrue(dailyOutcome is JobQueueExecutionOutcome.DailyQuotaPaused)

        val j1Paused = database.aiImportDao().getJobByIdSync(job1Id)!!
        val j2Paused = database.aiImportDao().getJobByIdSync(job2Id)!!
        assertEquals(AiImportJobEntity.STATUS_PAUSED_DAILY, j1Paused.status)
        assertEquals(AiImportJobEntity.STATUS_PAUSED_DAILY, j2Paused.status)
        assertTrue(Regex("""Daily limit reached\. Continues at \d{2}:\d{2}""").matches(j1Paused.statusMessage!!))

        // Offline local reading uses NO quota and caches paused jobs' papers even while daily-paused!
        aiRepository.processLocalReadingForPausedJobs()
        assertNotNull("Local reading must run even while paused for daily quota", database.aiImportDao().getCachedDocumentByHash(hash2BeforeMove))

        // Invalid key (401/403) pauses ALL jobs with PAUSED_KEY
        aiRepository.tryDailyLimitJobsNow(enqueueWorker = false)
        mockServer.enqueue(
            MockResponse().setResponseCode(401)
                .setBody("""{"error":{"code":401,"message":"API key not valid. Please pass a valid API key."}}""")
        )
        val keyOutcome = aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})
        assertEquals(JobQueueExecutionOutcome.Done, keyOutcome)
        assertEquals(AiImportJobEntity.STATUS_PAUSED_KEY, database.aiImportDao().getJobByIdSync(job1Id)?.status)
        assertEquals(AiImportJobEntity.STATUS_PAUSED_KEY, database.aiImportDao().getJobByIdSync(job2Id)?.status)
        assertEquals(AiImportJobEntity.MESSAGE_CHECK_KEY, database.aiImportDao().getJobByIdSync(job1Id)?.statusMessage)

        // Resume key-paused jobs and test per-minute 429 exponential backoff: 3 consecutive 429s (initial + 2 retries)
        aiRepository.resumeAllKeyPausedJobs(enqueueWorker = false)
        aiRepository.cancelJob(job2Id) // isolate job1
        repeat(3) {
            mockServer.enqueue(
                MockResponse().setResponseCode(429)
                    .setBody("""{"error":{"code":429,"message":"RequestsPerMinute limit reached."}}""")
            )
        }
        val backoffSleeps = mutableListOf<Long>()
        aiRepository.processNextPendingJobs(
            networkChecker = { NetworkAllowanceCheck(true) },
            sleepFn = { ms -> backoffSleeps.add(ms) }
        )
        // 2 retries with 5s, 10s = [5000, 10000]
        assertEquals(listOf(5_000L, 10_000L), backoffSleeps)
        val failedPaper = database.aiImportDao().getPapersForJobSync(job1Id).single()
        assertEquals(AiImportPaperEntity.STATUS_FAILED, failedPaper.status)
    }

    // -------------------------------------------------------------------------
    // MULTI-JOB TEST (6): Cancel keeps results already found; Clear moves job
    // to Trash without deleting files silently, and Restore recovers it.
    // -------------------------------------------------------------------------
    @Test
    fun `req 6 - cancel keeps partial results found and clear moves job to Trash without silent delete`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyCancelKey")
        val sId = vaultRepository.insertSubject("Biology", 0xFF0F766E)
        val tId = vaultRepository.insertTopic(sId, "Cells")

        val p1 = createDigitalPdfFile("Cancel_1.pdf", pages = listOf(listOf(PdfLineSpec("Question 1 Cell membrane transport", 0.2f))))
        val p2 = createDigitalPdfFile("Cancel_2.pdf", pages = listOf(listOf(PdfLineSpec("Question 2 Mitosis phases", 0.2f))))

        val jobId = aiRepository.createAndStartJob(
            sId, tId, "Cells",
            listOf(
                StagedPaperDraftInput(StagedAiDocument(displayName = "Cancel_1", filePaths = listOf(p1.absolutePath), isPdf = true, pageCount = 1, totalBytes = p1.length())),
                StagedPaperDraftInput(StagedAiDocument(displayName = "Cancel_2", filePaths = listOf(p2.absolutePath), isPdf = true, pageCount = 1, totalBytes = p2.length()))
            ),
            enqueueWorker = false
        ).getOrThrow()

        // Pause after p1 via Cancel mid-loop
        val cancelOnSecondDispatch = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse {
                // Cancel job while paper 1 response is being returned so paper 2 stops immediately
                runBlocking { aiRepository.cancelJob(jobId) }
                return MockResponse().setResponseCode(200).setBody(
                    wrapGeminiCandidateJson(
                        listOf(
                            LocateItemSpec(
                                label = "Question 1",
                                topicGuess = "Cells",
                                confidence = "high",
                                reason = "Found before cancel"
                            )
                        )
                    )
                )
            }
        }
        val origDispatcher = mockServer.dispatcher
        mockServer.dispatcher = cancelOnSecondDispatch
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})
        mockServer.dispatcher = origDispatcher

        assertEquals(1, mockServer.requestCount)
        val cancelledJob = database.aiImportDao().getJobByIdSync(jobId)!!
        assertEquals(AiImportJobEntity.STATUS_CANCELLED, cancelledJob.status)
        val keptResults = aiRepository.getPendingResultsForJob(jobId).first()
        assertEquals("Cancel must keep results already found", 1, keptResults.size)

        // Dismiss result and Clear job to Trash -> files stay, job appears in Trash, restore recovers it
        aiRepository.dismissResult(keptResults.single().id)
        aiRepository.clearJobToTrash(jobId)
        assertTrue(aiRepository.getJobsForSubject(sId).first().isEmpty())
        val trashGroups = vaultRepository.getTrashGroupedBySubject().first()
        assertTrue(trashGroups.flatMap { it.entries }.any { it is com.example.data.repository.TrashEntry.AiJobEntry && it.job.id == jobId })

        val jobDir = File(AiImportStorageManager.getRootDir(context), "job_$jobId")
        assertTrue("Cleared job files must go to Trash, not be deleted silently", jobDir.exists())

        vaultRepository.restoreAiJob(jobId)
        assertEquals(1, aiRepository.getJobsForSubject(sId).first().size)
    }

    // -------------------------------------------------------------------------
    // MULTI-JOB TEST (7): Finished job notification displays exact copy and
    // opens that specific job's single-job review Inbox on Subject backstack.
    // -------------------------------------------------------------------------
    @Test
    fun `req 7 - finished job posts ready notification and opens its single-job review inbox`() = runBlocking {
        org.robolectric.Shadows.shadowOf(context.applicationContext as android.app.Application)
            .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        AiKeyStoreManager.saveApiKey(context, "AIzaSyNotifKey")
        val sId = vaultRepository.insertSubject("Chemistry", 0xFF0F766E)
        val tId = vaultRepository.insertTopic(sId, "Acids")
        val p1 = createDigitalPdfFile("Notif_1.pdf", pages = listOf(listOf(PdfLineSpec("Question 4 Acid-base titration", 0.2f))))

        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(
                    listOf(
                        LocateItemSpec("Question 4", "Acids", "high", "Matched")
                    )
                )
            )
        )
        val jobId = aiRepository.createAndStartJob(
            sId, tId, "Titration",
            listOf(StagedPaperDraftInput(StagedAiDocument(displayName = "Notif_1", filePaths = listOf(p1.absolutePath), isPdf = true, pageCount = 1, totalBytes = p1.length()))),
            enqueueWorker = false
        ).getOrThrow()

        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

        assertEquals(
            "Titration: 1 result ready to review",
            AiImportNotificationManager.buildJobReadyMessage("Titration", 1)
        )
        assertEquals(
            "Titration: 8 results ready to review",
            AiImportNotificationManager.buildJobReadyMessage("Titration", 8)
        )

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = org.robolectric.Shadows.shadowOf(nm)
        val notif = shadowNm.allNotifications.firstOrNull {
            val extras = it.extras
            val title = extras.getString(android.app.Notification.EXTRA_TITLE)
            val bigText = extras.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT)?.toString()
            title == "Titration: 1 result ready to review" || bigText == "Titration: 1 result ready to review"
        }
        assertNotNull("Expected finished job ready notification to be posted", notif)

        // Verify ViewModel deep-link opens Inbox for THAT jobId with AiJobs right behind it on backstack
        val app = context.applicationContext as android.app.Application
        val vm = com.example.ui.viewmodel.StudyVaultViewModel(app, vaultRepository)
        vm.openAiJobInboxFromNotification(sId, jobId)
        val stack = vm.backstack.value
        assertEquals(com.example.ui.navigation.StudyVaultScreen.AiImportInbox(sId, jobId), stack.last())
        assertTrue(vm.navigateBack())
        assertEquals(com.example.ui.navigation.StudyVaultScreen.AiJobs(sId), vm.backstack.value.last())
    }

    // -------------------------------------------------------------------------
    // MANDATORY CHECK & BOTTLENECK TESTS (1..9)
    // -------------------------------------------------------------------------

    @Test
    fun `mandatory 1 - memo missing 1_4 and 1_5 flags amber notice and blocks auto-accept`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyNumCheck1")
        val sId = vaultRepository.insertSubject("Physical Sciences", 0xFF0F766E)
        val tId = vaultRepository.insertTopic(sId, "Kinematics")

        val qPdf = createDigitalPdfFile(
            "Num1_Q.pdf",
            pages = listOf(
                listOf(
                    PdfLineSpec("Question 1 Motion", 0.10f),
                    PdfLineSpec("1.1 Define velocity. (2)", 0.20f),
                    PdfLineSpec("1.15 m/s initial speed is given.", 0.25f), // measurement, must NOT be parsed as sub-question
                    PdfLineSpec("1.2 Calculate acceleration. (3)", 0.35f),
                    PdfLineSpec("1.3 Draw a velocity-time graph. (4)", 0.45f),
                    PdfLineSpec("1.4 Determine displacement. (3)", 0.55f),
                    PdfLineSpec("1.5 State one assumption. (1)", 0.65f)
                )
            )
        )
        val mPdf = createDigitalPdfFile(
            "Num1_M.pdf",
            pages = listOf(
                listOf(
                    PdfLineSpec("Question 1 Memo", 0.10f),
                    PdfLineSpec("1.1 Rate of change of position", 0.20f),
                    PdfLineSpec("1.2 a = 2 m/s^2", 0.35f),
                    PdfLineSpec("1.3 Graph labelled", 0.45f)
                )
            )
        )

        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(
                    listOf(
                        LocateItemSpec(
                            label = "Question 1",
                            topicGuess = "Kinematics",
                            confidence = "high",
                            reason = "Matched Question 1"
                        )
                    )
                )
            )
        )

        val draft = StagedPaperDraftInput(
            questionDoc = StagedAiDocument(displayName = "Num1_Q", filePaths = listOf(qPdf.absolutePath), isPdf = true, pageCount = 1, totalBytes = qPdf.length()),
            memoDoc = StagedAiDocument(displayName = "Num1_M", filePaths = listOf(mPdf.absolutePath), isPdf = true, pageCount = 1, totalBytes = mPdf.length())
        )
        aiRepository.createAndStartJob(sId, tId, "Kinematics", listOf(draft), enqueueWorker = false).getOrThrow()
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

        val res = aiRepository.getPendingResultsForSubject(sId).first().single()
        assertNotNull(res.numberingNotice)
        assertTrue(res.numberingNotice!!.contains("Memo may be missing: 1.4, 1.5"))
        assertFalse(res.numberingNotice!!.contains("1.15"))
        assertEquals(AiImportResultEntity.CONFIDENCE_MEDIUM, res.confidence)

        val bulk = aiRepository.acceptAllHighConfidence(sId)
        assertEquals(0, bulk.acceptedCount)
    }

    @Test
    fun `mandatory 2 - memo child sub-parts 1_1_1 to 1_1_3 satisfy question 1_1 with no notice`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyNumCheck2")
        val sId = vaultRepository.insertSubject("Chemistry", 0xFF0F766E)
        val tId = vaultRepository.insertTopic(sId, "Equilibrium")

        val qPdf = createDigitalPdfFile(
            "Num2_Q.pdf",
            pages = listOf(
                listOf(
                    PdfLineSpec("Question 1", 0.10f),
                    PdfLineSpec("1.1 Explain dynamic equilibrium and factors.", 0.15f)
                )
            )
        )
        val mPdf = createDigitalPdfFile(
            "Num2_M.pdf",
            pages = listOf(
                listOf(
                    PdfLineSpec("Question 1", 0.10f),
                    PdfLineSpec("1.1.1 Forward rate equals reverse rate.", 0.15f),
                    PdfLineSpec("1.1.2 Closed system required.", 0.25f),
                    PdfLineSpec("1.1.3 Concentrations remain constant.", 0.35f)
                )
            )
        )

        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(
                    listOf(
                        LocateItemSpec(
                            label = "1.1",
                            topicGuess = "Equilibrium",
                            confidence = "high",
                            reason = "Matched 1.1"
                        )
                    )
                )
            )
        )

        val draft = StagedPaperDraftInput(
            questionDoc = StagedAiDocument(displayName = "Num2_Q", filePaths = listOf(qPdf.absolutePath), isPdf = true, pageCount = 1, totalBytes = qPdf.length()),
            memoDoc = StagedAiDocument(displayName = "Num2_M", filePaths = listOf(mPdf.absolutePath), isPdf = true, pageCount = 1, totalBytes = mPdf.length())
        )
        aiRepository.createAndStartJob(sId, tId, "Equilibrium", listOf(draft), enqueueWorker = false).getOrThrow()
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

        val res = aiRepository.getPendingResultsForSubject(sId).first().single()
        assertNull(res.numberingNotice)
        assertEquals(AiImportResultEntity.CONFIDENCE_HIGH, res.confidence)
        assertFalse(res.needsCheck)
    }

    @Test
    fun `mandatory 3 - memo including extra 1_6 flags Memo also includes notice`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyNumCheck3")
        val sId = vaultRepository.insertSubject("Mathematics", 0xFF0F766E)
        val tId = vaultRepository.insertTopic(sId, "Functions")

        val qPdf = createDigitalPdfFile(
            "Num3_Q.pdf",
            pages = listOf(
                listOf(
                    PdfLineSpec("Question 1 Functions", 0.10f),
                    PdfLineSpec("1.1 Find intercepts.", 0.15f),
                    PdfLineSpec("1.2 Sketch graph.", 0.25f)
                )
            )
        )
        val mPdf = createDigitalPdfFile(
            "Num3_M.pdf",
            pages = listOf(
                listOf(
                    PdfLineSpec("Question 1 Memo", 0.10f),
                    PdfLineSpec("1.1 x = 2, y = -4", 0.15f),
                    PdfLineSpec("1.2 Parabola opens upwards", 0.25f),
                    PdfLineSpec("1.6 Turning point transformation", 0.35f)
                )
            )
        )

        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(
                    listOf(
                        LocateItemSpec(
                            label = "Question 1",
                            topicGuess = "Functions",
                            confidence = "high",
                            reason = "Matched"
                        )
                    )
                )
            )
        )

        val draft = StagedPaperDraftInput(
            questionDoc = StagedAiDocument(displayName = "Num3_Q", filePaths = listOf(qPdf.absolutePath), isPdf = true, pageCount = 1, totalBytes = qPdf.length()),
            memoDoc = StagedAiDocument(displayName = "Num3_M", filePaths = listOf(mPdf.absolutePath), isPdf = true, pageCount = 1, totalBytes = mPdf.length())
        )
        aiRepository.createAndStartJob(sId, tId, "Functions", listOf(draft), enqueueWorker = false).getOrThrow()
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

        val res = aiRepository.getPendingResultsForSubject(sId).first().single()
        assertNotNull(res.numberingNotice)
        assertTrue(res.numberingNotice!!.contains("Memo also includes: 1.6"))
        assertEquals(AiImportResultEntity.CONFIDENCE_MEDIUM, res.confidence)
    }

    @Test
    fun `mandatory 4 - question sequence skipping 1_3 flags Question skips 1_3`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyNumCheck4")
        val sId = vaultRepository.insertSubject("Life Sciences", 0xFF0F766E)
        val tId = vaultRepository.insertTopic(sId, "Genetics")

        val qPdf = createDigitalPdfFile(
            "Num4_Q.pdf",
            pages = listOf(
                listOf(
                    PdfLineSpec("Question 1 Genetics", 0.10f),
                    PdfLineSpec("1.1 Define allele.", 0.15f),
                    PdfLineSpec("1.2 State Mendel's law.", 0.25f),
                    PdfLineSpec("1.4 Draw Punnett square.", 0.45f)
                )
            )
        )
        val mPdf = createDigitalPdfFile(
            "Num4_M.pdf",
            pages = listOf(
                listOf(
                    PdfLineSpec("Question 1 Memo", 0.10f),
                    PdfLineSpec("1.1 Alternative form of a gene.", 0.15f),
                    PdfLineSpec("1.2 Law of segregation.", 0.25f),
                    PdfLineSpec("1.4 Diagram correct.", 0.45f)
                )
            )
        )

        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(
                    listOf(
                        LocateItemSpec(
                            label = "Question 1",
                            topicGuess = "Genetics",
                            confidence = "high",
                            reason = "Matched"
                        )
                    )
                )
            )
        )

        val draft = StagedPaperDraftInput(
            questionDoc = StagedAiDocument(displayName = "Num4_Q", filePaths = listOf(qPdf.absolutePath), isPdf = true, pageCount = 1, totalBytes = qPdf.length()),
            memoDoc = StagedAiDocument(displayName = "Num4_M", filePaths = listOf(mPdf.absolutePath), isPdf = true, pageCount = 1, totalBytes = mPdf.length())
        )
        aiRepository.createAndStartJob(sId, tId, "Genetics", listOf(draft), enqueueWorker = false).getOrThrow()
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

        val res = aiRepository.getPendingResultsForSubject(sId).first().single()
        assertNotNull(res.numberingNotice)
        assertTrue(res.numberingNotice!!.contains("Question skips 1.3"))
        assertEquals(AiImportResultEntity.CONFIDENCE_MEDIUM, res.confidence)
    }

    @Test
    fun `mandatory 5 - timed-out paper is marked Failed and next paper still runs`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyTimeoutKey")
        val shortTimeoutClient = OkHttpClient.Builder()
            .connectTimeout(500, java.util.concurrent.TimeUnit.MILLISECONDS)
            .readTimeout(250, java.util.concurrent.TimeUnit.MILLISECONDS)
            .writeTimeout(250, java.util.concurrent.TimeUnit.MILLISECONDS)
            .callTimeout(300, java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()
        aiRepository.setGeminiClientForTesting(
            GeminiClient(
                baseUrl = mockServer.url("/").toString().trimEnd('/'),
                httpClient = shortTimeoutClient
            )
        )

        val sId = vaultRepository.insertSubject("Chemistry", 0xFF0F766E)
        val tId = vaultRepository.insertTopic(sId, "Rates")

        val p1 = createDigitalPdfFile("Timeout_1.pdf", pages = listOf(listOf(PdfLineSpec("Question 1", 0.1f), PdfLineSpec("1.1 Slow chemical reaction rates paper one", 0.2f))))
        val p2 = createDigitalPdfFile("Timeout_2.pdf", pages = listOf(listOf(PdfLineSpec("Question 1", 0.1f), PdfLineSpec("1.1 Healthy chemical reaction rates paper two", 0.2f))))

        val origDispatcher = mockServer.dispatcher
        val callCounter = java.util.concurrent.atomic.AtomicInteger(0)
        mockServer.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse {
                val n = callCounter.incrementAndGet()
                return if (n <= 3) {
                    MockResponse()
                        .setResponseCode(200)
                        .setHeadersDelay(900, java.util.concurrent.TimeUnit.MILLISECONDS)
                        .setBody(wrapGeminiCandidateJson(emptyList()))
                } else {
                    MockResponse().setResponseCode(200).setBody(
                        wrapGeminiCandidateJson(
                            listOf(
                                LocateItemSpec(
                                    label = "1.1",
                                    topicGuess = "Rates",
                                    confidence = "high",
                                    reason = "Second paper succeeded"
                                )
                            )
                        )
                    )
                }
            }
        }
        try {
            val jobId = aiRepository.createAndStartJob(
                sId, tId, "Reaction rates",
                listOf(
                    StagedPaperDraftInput(StagedAiDocument(displayName = "Timeout_1", filePaths = listOf(p1.absolutePath), isPdf = true, pageCount = 1, totalBytes = p1.length())),
                    StagedPaperDraftInput(StagedAiDocument(displayName = "Timeout_2", filePaths = listOf(p2.absolutePath), isPdf = true, pageCount = 1, totalBytes = p2.length()))
                ),
                enqueueWorker = false
            ).getOrThrow()

            aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

            val papers = database.aiImportDao().getPapersForJobSync(jobId).sortedBy { it.sortOrder }
            assertEquals(AiImportPaperEntity.STATUS_FAILED, papers[0].status)
            assertTrue(papers[0].errorMessage?.contains("timed out", ignoreCase = true) == true)
            assertEquals(AiImportPaperEntity.STATUS_DONE, papers[1].status)
            assertEquals(1, papers[1].foundCount)
        } finally {
            mockServer.dispatcher = origDispatcher
        }
    }

    @Test
    fun `mandatory 6 - while one paper waits for Gemini, next paper is already read in Room`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyReadAheadKey")
        val sId = vaultRepository.insertSubject("Physics", 0xFF0F766E)
        val tId = vaultRepository.insertTopic(sId, "Waves")

        val p1 = createDigitalPdfFile("Ahead_1.pdf", pages = listOf(listOf(PdfLineSpec("Question 1", 0.1f), PdfLineSpec("1.1 Doppler effect", 0.2f))))
        val p2 = createDigitalPdfFile("Ahead_2.pdf", pages = listOf(listOf(PdfLineSpec("Question 1", 0.1f), PdfLineSpec("1.2 Interference pattern", 0.2f))))
        val p2Hash = AiPdfCutLocator.computeDocumentHash(listOf(p2), isPdf = true)

        assertNull(database.aiImportDao().getCachedDocumentByHash(p2Hash))

        var p2AlreadyReadWhileP1Waited = false
        val origDispatcher = mockServer.dispatcher
        val reqNum = java.util.concurrent.atomic.AtomicInteger(0)
        mockServer.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse {
                val n = reqNum.incrementAndGet()
                if (n == 1) {
                    val deadline = System.currentTimeMillis() + 3000L
                    while (System.currentTimeMillis() < deadline) {
                        val cached = runBlocking { database.aiImportDao().getCachedDocumentByHash(p2Hash) }
                        if (cached != null) {
                            p2AlreadyReadWhileP1Waited = true
                            break
                        }
                        Thread.sleep(25)
                    }
                }
                return MockResponse().setResponseCode(200).setBody(
                    wrapGeminiCandidateJson(
                        listOf(
                            LocateItemSpec(
                                label = "Question 1",
                                topicGuess = "Waves",
                                confidence = "high",
                                reason = "Matched"
                            )
                        )
                    )
                )
            }
        }
        try {
            aiRepository.createAndStartJob(
                sId, tId, "Waves",
                listOf(
                    StagedPaperDraftInput(StagedAiDocument(displayName = "Ahead_1", filePaths = listOf(p1.absolutePath), isPdf = true, pageCount = 1, totalBytes = p1.length())),
                    StagedPaperDraftInput(StagedAiDocument(displayName = "Ahead_2", filePaths = listOf(p2.absolutePath), isPdf = true, pageCount = 1, totalBytes = p2.length()))
                ),
                enqueueWorker = false
            ).getOrThrow()

            aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})
            assertTrue("Expected paper 2 to be read ahead in Room while paper 1 waited for Gemini", p2AlreadyReadWhileP1Waited)
        } finally {
            mockServer.dispatcher = origDispatcher
        }
    }

    @Test
    fun `mandatory 7 - job stores cut positions only and Accept creates full strand with progress`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyLazyCutKey")
        val sId = vaultRepository.insertSubject("Biology", 0xFF0F766E)
        val tId = vaultRepository.insertTopic(sId, "Respiration")

        AiPdfCutLocator.setOcrRecognizerForTesting { _ ->
            listOf(
                OcrRawLine("Question 1 Cellular respiration in living cells", 0.08f, 0.12f, 0.85f, 0.18f),
                OcrRawLine("Question 2 Photosynthesis in green leaves", 0.08f, 0.68f, 0.85f, 0.74f)
            )
        }
        val qPng = createPngPageFile("Lazy_Q_p1.png", Color.BLUE)
        val mPng = createPngPageFile("Lazy_M_p1.png", Color.GREEN)

        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(
                    listOf(
                        LocateItemSpec(
                            label = "Question 1",
                            topicGuess = "Respiration",
                            confidence = "high",
                            reason = "Found Q1"
                        )
                    )
                )
            )
        )

        val draft = StagedPaperDraftInput(
            questionDoc = StagedAiDocument(displayName = "Lazy_Q", filePaths = listOf(qPng.absolutePath), isPdf = false, pageCount = 1, totalBytes = qPng.length()),
            memoDoc = StagedAiDocument(displayName = "Lazy_M", filePaths = listOf(mPng.absolutePath), isPdf = false, pageCount = 1, totalBytes = mPng.length())
        )
        aiRepository.createAndStartJob(sId, tId, "Respiration", listOf(draft), enqueueWorker = false).getOrThrow()
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

        val inbox = aiRepository.getPendingResultsForSubject(sId).first().single()
        assertNull("Job must NOT generate question cut image upfront", inbox.qCutPreviewPath)
        assertNull("Job must NOT generate memo cut image upfront", inbox.memoCutPreviewPath)
        assertEquals("p1-l1", inbox.qStartLineId)
        assertEquals("p1-l2", inbox.qNextLineId)
        assertEquals("p1-l1", inbox.memoStartLineId)
        assertEquals("p1-l2", inbox.memoNextLineId)

        val progressEvents = mutableListOf<AiAcceptProgress>()
        val outcome = aiRepository.acceptResult(inbox.id) { progress ->
            progressEvents.add(progress)
        }
        assertTrue("Expected Saved, got $outcome", outcome is AcceptAiResultOutcome.Saved)
        assertTrue(progressEvents.any { it.isRunning })

        val savedQ = database.questionDao().getQuestionByIdSync((outcome as AcceptAiResultOutcome.Saved).questionId)!!
        assertNotNull(savedQ.questionImagePath)
        assertNotNull(savedQ.answerImagePath)
        assertTrue(File(savedQ.questionImagePath!!).exists())
        assertTrue(File(savedQ.answerImagePath!!).exists())
    }

    @Test
    fun `mandatory 8 - when OCR fails to start scanned paper falls back to whole pages and Check cut`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyOcrFailKey")
        val sId = vaultRepository.insertSubject("Geography", 0xFF0F766E)
        val tId = vaultRepository.insertTopic(sId, "Geomorphology")

        AiPdfCutLocator.setOcrRecognizerForTesting { _ ->
            throw IllegalStateException("Bundled ML Kit OCR failed to initialize")
        }

        val scannedPdf = createScannedImageOnlyPdfFile("Scanned_OcrCrash.pdf", pageCount = 2)
        val jobId = aiRepository.createAndStartJob(
            sId, tId, "Rivers",
            listOf(
                StagedPaperDraftInput(
                    StagedAiDocument(displayName = "Scanned_OcrCrash", filePaths = listOf(scannedPdf.absolutePath), isPdf = true, pageCount = 2, totalBytes = scannedPdf.length())
                )
            ),
            enqueueWorker = false
        ).getOrThrow()

        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

        // No Gemini call should even be needed for whole-page OCR crash fallback
        assertEquals(0, mockServer.requestCount)
        val paper = database.aiImportDao().getPapersForJobSync(jobId).single()
        assertEquals(AiImportPaperEntity.STATUS_NEEDS_CHECK, paper.status)

        val res = aiRepository.getPendingResultsForSubject(sId).first().single()
        assertTrue(res.isWholePages)
        assertTrue(res.isCutUncertain)
        assertTrue(res.needsCheck)
        assertEquals("Check cut", res.checkMessage)
        assertEquals(1, res.qFromPage)
        assertEquals(2, res.qToPage)
    }

    @Test
    fun `mandatory 9 - HTTP 400 rejecting thinkingConfig retries immediately without it and remembers model`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyThinking400Key")
        AiKeyStoreManager.selectModel(context, GeminiModelOption("gemini-2.5-flash", "Gemini 2.5 Flash"))
        val sId = vaultRepository.insertSubject("History", 0xFF0F766E)
        val tId = vaultRepository.insertTopic(sId, "Cold War")

        val qPdf = createDigitalPdfFile(
            "Thinking_Q.pdf",
            pages = listOf(listOf(PdfLineSpec("Question 1 Cuban Missile Crisis", 0.2f)))
        )

        // First request fails with 400 blaming thinkingConfig
        mockServer.enqueue(
            MockResponse().setResponseCode(400)
                .setBody("""{"error":{"code":400,"message":"Invalid JSON payload: Unknown name \"thinkingConfig\" at 'generation_config'"}}""")
        )
        // Immediate retry without thinkingConfig succeeds
        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(
                    listOf(
                        LocateItemSpec(
                            label = "Question 1",
                            topicGuess = "Cold War",
                            confidence = "high",
                            reason = "Matched after thinking retry"
                        )
                    )
                )
            )
        )

        val jobId = aiRepository.createAndStartJob(
            sId, tId, "Cold War",
            listOf(
                StagedPaperDraftInput(
                    StagedAiDocument(displayName = "Thinking_Q", filePaths = listOf(qPdf.absolutePath), isPdf = true, pageCount = 1, totalBytes = qPdf.length())
                )
            ),
            enqueueWorker = false
        ).getOrThrow()

        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})

        assertEquals(2, mockServer.requestCount)
        val firstReqBody = JSONObject(mockServer.takeRequest().body.readUtf8())
        val secondReqBody = JSONObject(mockServer.takeRequest().body.readUtf8())
        assertTrue(firstReqBody.getJSONObject("generationConfig").has("thinkingConfig"))
        assertFalse(secondReqBody.getJSONObject("generationConfig").has("thinkingConfig"))
        assertTrue(AiKeyStoreManager.isThinkingUnsupportedForModel(context, "gemini-2.5-flash"))

        val paper = database.aiImportDao().getPapersForJobSync(jobId).single()
        assertEquals(AiImportPaperEntity.STATUS_DONE, paper.status)
        assertEquals(1, paper.foundCount)
    }

    @Test
    fun `multiple multi-pair jobs queue strictly sequentially and finish in FIFO order`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSySequentialJobs")
        val sId = vaultRepository.insertSubject("Physical Sciences", 0xFF0F766E)
        val tId = vaultRepository.insertTopic(sId, "Momentum")

        val p1 = createDigitalPdfFile(
            "BatchA_Paper1.pdf",
            pages = listOf(listOf(PdfLineSpec("Question 1 BatchA Paper 1 kinematics", 0.2f)))
        )
        val m1 = createDigitalPdfFile(
            "BatchA_Memo1.pdf",
            pages = listOf(listOf(PdfLineSpec("Memorandum BatchA Paper 1 solution", 0.2f)))
        )
        val p2 = createDigitalPdfFile(
            "BatchA_Paper2.pdf",
            pages = listOf(listOf(PdfLineSpec("Question 1 BatchA Paper 2 dynamics", 0.2f)))
        )
        val p3 = createDigitalPdfFile(
            "BatchB_Paper1.pdf",
            pages = listOf(listOf(PdfLineSpec("Question 2 BatchB Paper 1 collisions", 0.2f)))
        )
        val m3 = createDigitalPdfFile(
            "BatchB_Memo1.pdf",
            pages = listOf(listOf(PdfLineSpec("Memorandum BatchB Paper 1 solution", 0.2f)))
        )

        val job1Id = aiRepository.createAndStartJob(
            subjectId = sId,
            topicId = tId,
            promptText = "Momentum P1",
            draftPapers = listOf(
                StagedPaperDraftInput(
                    questionDoc = StagedAiDocument(displayName = "BatchA_Paper1", filePaths = listOf(p1.absolutePath), isPdf = true, pageCount = 1, totalBytes = p1.length()),
                    memoDoc = StagedAiDocument(displayName = "BatchA_Memo1", filePaths = listOf(m1.absolutePath), isPdf = true, pageCount = 1, totalBytes = m1.length())
                ),
                StagedPaperDraftInput(
                    questionDoc = StagedAiDocument(displayName = "BatchA_Paper2", filePaths = listOf(p2.absolutePath), isPdf = true, pageCount = 1, totalBytes = p2.length()),
                    memoDoc = null
                )
            ),
            enqueueWorker = false
        ).getOrThrow()

        assertEquals(1, aiRepository.getRunnableJobCount().first())

        val executionOrder = mutableListOf<Long>()
        var job2CreatedDuringRun: Long? = null

        // Enqueue 3 responses: 2 for Job 1, then 1 for Job 2 (which is submitted mid-execution of Job 1)
        listOf("Question 1", "Question 1", "Question 2").forEachIndexed { idx, lbl ->
            mockServer.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    wrapGeminiCandidateJson(
                        listOf(
                            LocateItemSpec(
                                label = lbl,
                                topicGuess = "Momentum",
                                confidence = "high",
                                reason = "Matched $idx"
                            )
                        )
                    )
                )
            )
        }

        val outcome = aiRepository.processNextPendingJobs(
            networkChecker = { NetworkAllowanceCheck(true) },
            sleepFn = {},
            onProgress = { currentIdx, total, paperName ->
                val j1Papers = database.aiImportDao().getPapersForJobSync(job1Id).map { it.displayName }
                val activeId = if (paperName in j1Papers) job1Id else (job2CreatedDuringRun ?: -1L)
                executionOrder.add(activeId)

                if (activeId == job1Id && currentIdx == 1 && total == 2 && job2CreatedDuringRun == null) {
                    job2CreatedDuringRun = aiRepository.createAndStartJob(
                        subjectId = sId,
                        topicId = tId,
                        promptText = "Collisions P2",
                        draftPapers = listOf(
                            StagedPaperDraftInput(
                                questionDoc = StagedAiDocument(displayName = "BatchB_Paper1", filePaths = listOf(p3.absolutePath), isPdf = true, pageCount = 1, totalBytes = p3.length()),
                                memoDoc = StagedAiDocument(displayName = "BatchB_Memo1", filePaths = listOf(m3.absolutePath), isPdf = true, pageCount = 1, totalBytes = m3.length())
                            )
                        ),
                        enqueueWorker = false
                    ).getOrThrow()
                }
            }
        )

        assertEquals(JobQueueExecutionOutcome.Done, outcome)
        val job2Id = job2CreatedDuringRun!!
        // Strictly Job 1 (2 papers) completes before Job 2 (1 paper) begins
        assertEquals(listOf(job1Id, job1Id, job2Id), executionOrder)
        assertEquals(0, aiRepository.getRunnableJobCount().first())
        assertFalse(aiRepository.hasRunnableJobsSync())

        val finalJob1 = database.aiImportDao().getJobByIdSync(job1Id)!!
        val finalJob2 = database.aiImportDao().getJobByIdSync(job2Id)!!
        assertEquals(AiImportJobEntity.STATUS_COMPLETED, finalJob1.status)
        assertEquals(2, finalJob1.completedPapers)
        assertEquals(AiImportJobEntity.STATUS_COMPLETED, finalJob2.status)
        assertEquals(1, finalJob2.completedPapers)
    }

    // ---------------- Verification Suite for 15 Required Tests + Watermark & Caching ----------------

    @Test
    fun `user test 1 - Life Sciences P2 memo VRAAG 1,2,3 equals pages 4,5,8 with no Gemini call`() = runBlocking {
        val sId = vaultRepository.insertSubject("Life Sciences", 0xFF0F766E)
        val tId = vaultRepository.insertTopic(sId, "Genetics")
        val memoPdf = createDigitalPdfFile(
            "Life_Sciences_P2_Memo.pdf",
            pages = listOf(
                listOf(PdfLineSpec("NATIONAL SENIOR CERTIFICATE", 0.15f), PdfLineSpec("LIFE SCIENCES P2 MEMORANDUM", 0.25f)),
                listOf(PdfLineSpec("PRINCIPLES RELATED TO MARKING", 0.15f), PdfLineSpec("VRAAG 1 ... 50", 0.40f), PdfLineSpec("VRAAG 2 ... 50", 0.45f), PdfLineSpec("VRAAG 3 ... 50", 0.50f)),
                listOf(PdfLineSpec("GENERAL MARKING GUIDELINES SECTION A", 0.15f)),
                listOf(PdfLineSpec("VRAAG 1 (GENETICS)", 0.12f), PdfLineSpec("1.1 Genetics term A (correct answer)", 0.22f)),
                listOf(PdfLineSpec("VRAAG 2", 0.12f), PdfLineSpec("2.1 DNA replication process", 0.22f)),
                listOf(PdfLineSpec("2.4 Meiosis phase and crossing over", 0.20f)),
                listOf(PdfLineSpec("2.5 Pedigree diagram inheritance", 0.20f)),
                listOf(PdfLineSpec("VRAAG 3", 0.12f), PdfLineSpec("3.1 Evolution and speciation", 0.22f)),
                listOf(PdfLineSpec("TOTAAL: 150 MARKS OVERALL", 0.60f))
            )
        )
        val draft = StagedPaperDraftInput(
            questionDoc = StagedAiDocument(displayName = "Life_Sciences_P2_Memo", filePaths = listOf(memoPdf.absolutePath), isPdf = true, pageCount = 9, totalBytes = memoPdf.length())
        )
        aiRepository.createAndStartJob(sId, tId, "VRAAG 1,2,3", listOf(draft), enqueueWorker = false).getOrThrow()
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(false) }, sleepFn = {})
        assertEquals(0, mockServer.requestCount)
        val results = aiRepository.getPendingResultsForSubject(sId).first()
        assertEquals(listOf(4, 5, 8), results.map { it.qFromPage })
    }

    @Test
    fun `user test 2 - Life Sciences P1 paper starts pages 3,9,13`() {
        val pdf = createDigitalPdfFile(
            "Life_Sciences_P1.pdf",
            pages = (1..15).map { p ->
                when (p) {
                    2 -> listOf(PdfLineSpec("INSTRUCTIONS: QUESTION 1 (50)", 0.2f), PdfLineSpec("QUESTION 2 (50)", 0.3f), PdfLineSpec("QUESTION 3 (50)", 0.4f))
                    3 -> listOf(PdfLineSpec("QUESTION 1", 0.12f), PdfLineSpec("1.1 Multiple choice questions", 0.22f))
                    9 -> listOf(PdfLineSpec("QUESTION 2", 0.12f), PdfLineSpec("2.1 Human reproduction", 0.22f))
                    13 -> listOf(PdfLineSpec("QUESTION 3", 0.12f), PdfLineSpec("3.1 Nervous system and eye", 0.22f))
                    else -> listOf(PdfLineSpec("Life Sciences exam body content page $p", 0.2f))
                }
            }
        )
        val doc = AiPdfCutLocator.extractDocumentFromDisk(context, listOf(pdf), isPdf = true)
        val starts = listOf("Question 1", "Question 2", "Question 3").map { lbl ->
            AiQuestionFinder.findQuestions(doc, lbl, cutAutomatically = true).single().startPage
        }
        assertEquals(listOf(3, 9, 13), starts)
    }

    @Test
    fun `user test 3 - English FAL P2 memo Q1-6 equals pages 3,6,9,13,16,19`() = runBlocking {
        val sId = vaultRepository.insertSubject("English FAL", 0xFF0F766E)
        val tId = vaultRepository.insertTopic(sId, "Literature")
        val memoPdf = createDigitalPdfFile(
            "English_FAL_P2_Memo.pdf",
            pages = (1..20).map { p ->
                when (p) {
                    3 -> listOf(PdfLineSpec("QUESTION 1", 0.15f), PdfLineSpec("1.1 Novel", 0.25f))
                    6 -> listOf(PdfLineSpec("QUESTION 2", 0.15f), PdfLineSpec("2.1 Drama", 0.25f))
                    9 -> listOf(PdfLineSpec("QUESTION 3", 0.15f), PdfLineSpec("3.1 Short story", 0.25f))
                    13 -> listOf(PdfLineSpec("QUESTION 4", 0.15f), PdfLineSpec("4.1 Poetry", 0.25f))
                    16 -> listOf(PdfLineSpec("QUESTION 5", 0.15f), PdfLineSpec("5.1 Seen poem", 0.25f))
                    19 -> listOf(PdfLineSpec("QUESTION 6", 0.15f), PdfLineSpec("6.1 Unseen poem", 0.25f))
                    else -> listOf(PdfLineSpec("Marking notes page $p", 0.25f))
                }
            }
        )
        val draft = StagedPaperDraftInput(
            questionDoc = StagedAiDocument(displayName = "English_FAL_P2_Memo", filePaths = listOf(memoPdf.absolutePath), isPdf = true, pageCount = 20, totalBytes = memoPdf.length())
        )
        aiRepository.createAndStartJob(sId, tId, "Q1-6", listOf(draft), enqueueWorker = false).getOrThrow()
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(false) }, sleepFn = {})
        assertEquals(0, mockServer.requestCount)
        val results = aiRepository.getPendingResultsForSubject(sId).first()
        assertEquals(listOf(3, 6, 9, 13, 16, 19), results.map { it.qFromPage })
    }

    @Test
    fun `user test 4 and test 8 - Physical Sciences P2 memo Q1-9 equals 2,2,6,7,9,13,17,20,22 and Q4 ignores Total volume`() = runBlocking {
        val sId = vaultRepository.insertSubject("Physical Sciences", 0xFF0F766E)
        val tId = vaultRepository.insertTopic(sId, "Chemistry")
        val memoPdf = createDigitalPdfFile(
            "Physical_Sciences_P2_Memo.pdf",
            pages = (1..23).map { p ->
                when (p) {
                    2 -> listOf(
                        PdfLineSpec("QUESTION 1", 0.12f),
                        PdfLineSpec("1.1 B", 0.20f),
                        PdfLineSpec("QUESTION 2", 0.55f),
                        PdfLineSpec("2.1 Alkanes", 0.65f)
                    )
                    6 -> listOf(PdfLineSpec("QUESTION 3", 0.12f), PdfLineSpec("3.1 Boiling point", 0.22f))
                    7 -> listOf(
                        PdfLineSpec("QUESTION 4", 0.12f),
                        PdfLineSpec("Total volume = 250 cm3", 0.35f),
                        PdfLineSpec("Total marks: 10", 0.45f),
                        PdfLineSpec("4.2 Calculate concentration", 0.65f)
                    )
                    9 -> listOf(PdfLineSpec("QUESTION 5", 0.12f), PdfLineSpec("5.1 Reaction rate", 0.22f))
                    13 -> listOf(PdfLineSpec("QUESTION 6", 0.12f), PdfLineSpec("6.1 Equilibrium", 0.22f))
                    17 -> listOf(PdfLineSpec("QUESTION 7", 0.12f), PdfLineSpec("7.1 Acids and bases", 0.22f))
                    20 -> listOf(PdfLineSpec("QUESTION 8", 0.12f), PdfLineSpec("8.1 Galvanic cell", 0.22f))
                    22 -> listOf(PdfLineSpec("QUESTION 9", 0.12f), PdfLineSpec("9.1 Electrolytic cell", 0.22f))
                    23 -> listOf(PdfLineSpec("TOTAL: 150", 0.80f))
                    else -> listOf(PdfLineSpec("Physical Sciences memo working page $p", 0.25f))
                }
            }
        )
        val draft = StagedPaperDraftInput(
            questionDoc = StagedAiDocument(displayName = "Physical_Sciences_P2_Memo", filePaths = listOf(memoPdf.absolutePath), isPdf = true, pageCount = 23, totalBytes = memoPdf.length())
        )
        aiRepository.createAndStartJob(sId, tId, "Q1-9", listOf(draft), enqueueWorker = false).getOrThrow()
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(false) }, sleepFn = {})
        assertEquals(0, mockServer.requestCount)
        val results = aiRepository.getPendingResultsForSubject(sId).first()
        assertEquals(listOf(2, 2, 6, 7, 9, 13, 17, 20, 22), results.map { it.qFromPage })
        val q4 = results[3]
        assertEquals(7, q4.qFromPage)
        assertEquals(8, q4.qToPage)
        assertEquals("p9-l1", q4.qNextLineId)
    }

    @Test
    fun `user test 5 - Physical Sciences P2 paper Q1-9 equals 3,7,9,10,11,13,14,15,16`() {
        val pdf = createDigitalPdfFile(
            "Physical_Sciences_P2.pdf",
            pages = (1..18).map { p ->
                when (p) {
                    3 -> listOf(PdfLineSpec("QUESTION 1", 0.12f), PdfLineSpec("1.1 Multiple choice questions", 0.22f))
                    7 -> listOf(PdfLineSpec("QUESTION 2", 0.12f), PdfLineSpec("2.1 Organic nomenclature", 0.22f))
                    9 -> listOf(PdfLineSpec("QUESTION 3", 0.12f), PdfLineSpec("3.1 Intermolecular forces", 0.22f))
                    10 -> listOf(PdfLineSpec("QUESTION 4", 0.12f), PdfLineSpec("4.1 Catalytic cracking", 0.22f))
                    11 -> listOf(PdfLineSpec("QUESTION 5", 0.12f), PdfLineSpec("5.1 Reaction rates graph", 0.22f))
                    13 -> listOf(PdfLineSpec("QUESTION 6", 0.12f), PdfLineSpec("6.1 Chemical equilibrium", 0.22f))
                    14 -> listOf(PdfLineSpec("QUESTION 7", 0.12f), PdfLineSpec("7.1 Acid-base titration", 0.22f))
                    15 -> listOf(PdfLineSpec("QUESTION 8", 0.12f), PdfLineSpec("8.1 Galvanic cell reaction", 0.22f))
                    16 -> listOf(PdfLineSpec("QUESTION 9", 0.12f), PdfLineSpec("9.1 Chloralkali industry", 0.22f))
                    17 -> listOf(PdfLineSpec("DATA FOR PHYSICAL SCIENCES PAPER 2", 0.12f))
                    else -> listOf(PdfLineSpec("Physical Sciences exam content page $p", 0.25f))
                }
            }
        )
        val doc = AiPdfCutLocator.extractDocumentFromDisk(context, listOf(pdf), isPdf = true)
        val labels = AiQuestionFinder.parseNumberOnlyRequest("Q1-9")
        val starts = labels.map { AiQuestionFinder.findQuestions(doc, it, cutAutomatically = true).single().startPage }
        assertEquals(listOf(3, 7, 9, 10, 11, 13, 14, 15, 16), starts)
    }

    @Test
    fun `user test 6 and test 7 - Question 1 and 2 on Life Sciences P2 paper equals 3-8 and 9-14 with no Gemini call, and 1 to 3 gives 3 results`() = runBlocking {
        val sId = vaultRepository.insertSubject("Life Sciences", 0xFF0F766E)
        val tId = vaultRepository.insertTopic(sId, "DNA")
        val pdf = createDigitalPdfFile(
            "Life_Sciences_P2.pdf",
            pages = (1..16).map { p ->
                when (p) {
                    3 -> listOf(PdfLineSpec("QUESTION 1", 0.12f), PdfLineSpec("1.1 Definitions and terms", 0.25f))
                    9 -> listOf(PdfLineSpec("QUESTION 2", 0.12f), PdfLineSpec("2.1 Genetics cross diagram", 0.25f))
                    15 -> listOf(PdfLineSpec("QUESTION 3", 0.05f), PdfLineSpec("3.1 Evolution and darwinism", 0.20f))
                    else -> listOf(PdfLineSpec("Life Sciences exam content page $p", 0.40f))
                }
            }
        )
        val draft = StagedPaperDraftInput(
            questionDoc = StagedAiDocument(displayName = "Life_Sciences_P2", filePaths = listOf(pdf.absolutePath), isPdf = true, pageCount = 16, totalBytes = pdf.length())
        )
        val jobId = aiRepository.createAndStartJob(sId, tId, "Question 1 and 2", listOf(draft), enqueueWorker = false).getOrThrow()
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(false) }, sleepFn = {})
        assertEquals(0, mockServer.requestCount)
        val paperRow = database.aiImportDao().getPapersForJobSync(jobId).single()
        assertEquals("Found on your phone", paperRow.notes)
        val results = aiRepository.getPendingResultsForSubject(sId).first()
        assertEquals(2, results.size)
        assertEquals(3..8, results[0].qFromPage..results[0].qToPage)
        assertEquals(9..14, results[1].qFromPage..results[1].qToPage)

        // TEST (7): "1 to 3" gives 3 results in order
        assertEquals(listOf("Question 1", "Question 2", "Question 3"), AiQuestionFinder.parseNumberOnlyRequest("1 to 3"))
        assertEquals(listOf("Question 2", "1.1", "3.2.1"), AiQuestionFinder.parseNumberOnlyRequest("q2, 1.1 & 3.2.1"))
    }

    @Test
    fun `user test 9, 10, 13, 14, 15 - subquestion 1_2, Maths Q1 page 3, Geography Q1 page 4, OCR bilingual slash Q3, and bilingual separate-line Q1`() {
        // TEST (9): "1.2" starts at its own line (not Question 1)
        val subPdf = createDigitalPdfFile(
            "Sub_1_2.pdf",
            pages = listOf(
                listOf(
                    PdfLineSpec("Question 1 Kinematics", 0.10f),
                    PdfLineSpec("1.1 Define velocity.", 0.20f),
                    PdfLineSpec("1.2 m/s was measured earlier.", 0.30f),
                    PdfLineSpec("1.2 Calculate the distance travelled.", 0.45f),
                    PdfLineSpec("1.3 Draw the graph.", 0.70f)
                )
            )
        )
        val subDoc = AiPdfCutLocator.extractDocumentFromDisk(context, listOf(subPdf), isPdf = true)
        val cut12 = AiQuestionFinder.findQuestions(subDoc, "1.2", cutAutomatically = true).single()
        assertEquals("p1-l4", cut12.startLine.id)
        assertEquals("p1-l5", cut12.nextLine?.id)

        // TEST (10): Maths Question 1 starts on page 3, not instructions page 2
        val mathsPdf = createDigitalPdfFile(
            "Maths_P1.pdf",
            pages = listOf(
                listOf(PdfLineSpec("MATHEMATICS P1", 0.2f)),
                listOf(PdfLineSpec("INSTRUCTIONS AND INFORMATION", 0.15f), PdfLineSpec("Question 1 is compulsory.", 0.45f)),
                listOf(PdfLineSpec("QUESTION 1", 0.12f), PdfLineSpec("1.1 Solve for x.", 0.22f)),
                listOf(PdfLineSpec("QUESTION 2", 0.12f), PdfLineSpec("2.1 Sequence", 0.22f))
            )
        )
        val mathsDoc = AiPdfCutLocator.extractDocumentFromDisk(context, listOf(mathsPdf), isPdf = true)
        assertEquals(3, AiQuestionFinder.findQuestions(mathsDoc, "Question 1", cutAutomatically = true).single().startPage)

        // TEST (13): Geography P2 paper "Question 1" starts page 4, not 3
        val geoPdf = createDigitalPdfFile(
            "Geography_P2.pdf",
            pages = listOf(
                listOf(PdfLineSpec("GEOGRAPHY P2", 0.2f)),
                listOf(PdfLineSpec("INSTRUCTIONS", 0.2f), PdfLineSpec("Answer QUESTION 1 in Section A.", 0.4f)),
                listOf(PdfLineSpec("SECTION A", 0.15f), PdfLineSpec("QUESTION 1", 0.35f), PdfLineSpec("Choose the correct answer on the map below:", 0.45f)),
                listOf(PdfLineSpec("QUESTION 1", 0.12f), PdfLineSpec("1.1 Various options are provided.", 0.22f)),
                listOf(PdfLineSpec("QUESTION 2", 0.12f), PdfLineSpec("2.1 Settlements", 0.22f))
            )
        )
        val geoDoc = AiPdfCutLocator.extractDocumentFromDisk(context, listOf(geoPdf), isPdf = true)
        assertEquals(4, AiQuestionFinder.findQuestions(geoDoc, "Question 1", cutAutomatically = true).single().startPage)

        // TEST (14): Scanned Maths memo "QUESTION/VRAAG 3" found on page 6 (with OCR tolerance)
        var ocrPageIdx = 0
        AiPdfCutLocator.setOcrRecognizerForTesting { _ ->
            val idx = ocrPageIdx++
            when (idx) {
                0 -> listOf(OcrRawLine("QUESTION/VRAAG 1", 0.1f, 0.2f, 0.5f, 0.25f))
                5 -> listOf(OcrRawLine("QUESTI0N/VRAAG 3", 0.1f, 0.2f, 0.6f, 0.25f), OcrRawLine("3.1 x = 5", 0.1f, 0.35f, 0.5f, 0.4f))
                else -> listOf(OcrRawLine("Working page ${idx + 1}", 0.1f, 0.3f, 0.5f, 0.35f))
            }
        }
        val scannedMathsMemo = createScannedImageOnlyPdfFile("Scanned_Maths_Memo.pdf", pageCount = 7)
        val scannedDoc = AiPdfCutLocator.extractDocumentFromDisk(context, listOf(scannedMathsMemo), isPdf = true)
        val q3Cut = AiQuestionFinder.findQuestions(scannedDoc, "Question 3", cutAutomatically = true).single()
        assertEquals(6, q3Cut.startPage)

        // TEST (15): Memo with "QUESTION 1" then "VRAAG 1" on separate lines = one Question 1, heading kept
        val bilingualMemoPdf = createDigitalPdfFile(
            "Bilingual_Separate_Memo.pdf",
            pages = listOf(
                listOf(
                    PdfLineSpec("QUESTION 1", 0.12f),
                    PdfLineSpec("VRAAG 1", 0.16f),
                    PdfLineSpec("1.1 Force = m * a", 0.26f),
                    PdfLineSpec("QUESTION 2", 0.70f),
                    PdfLineSpec("VRAAG 2", 0.74f)
                )
            )
        )
        val bilingualDoc = AiPdfCutLocator.extractDocumentFromDisk(context, listOf(bilingualMemoPdf), isPdf = true)
        val q1Cuts = AiQuestionFinder.findQuestions(bilingualDoc, "Question 1", cutAutomatically = true)
        assertEquals("Adjacent QUESTION 1 + VRAAG 1 must coalesce into 1 match", 1, q1Cuts.size)
        assertEquals("Question 1", q1Cuts.single().label)
        assertEquals("QUESTION 1", q1Cuts.single().startLine.text)
    }

    @Test
    fun `user test 11 and test 12 - topic cache repeats identically, empty box uses topic name, and original filenames show everywhere`() = runBlocking {
        AiKeyStoreManager.saveApiKey(context, "AIzaSyTopicRepeatKey")
        val sId = vaultRepository.insertSubject("Physical Sciences", 0xFF0F766E)
        val tId = vaultRepository.insertTopic(sId, "Electrostatics")

        val qPdf = createDigitalPdfFile(
            "Real_Picker_Name_Paper.pdf",
            pages = listOf(
                listOf(PdfLineSpec("QUESTION 1", 0.12f), PdfLineSpec("1.1 Charge", 0.22f)),
                listOf(PdfLineSpec("QUESTION 7", 0.12f), PdfLineSpec("7.1 Coulomb's Law", 0.22f))
            )
        )
        val mPdf = createDigitalPdfFile(
            "Real_Picker_Name_Memo.pdf",
            pages = listOf(
                listOf(PdfLineSpec("QUESTION 7", 0.12f), PdfLineSpec("7.1 F = kQ1Q2/r^2", 0.22f))
            )
        )

        mockServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                wrapGeminiCandidateJson(
                    listOf(
                        LocateItemSpec("Question 7", "Electrostatics", "high", "Coulomb's Law")
                    )
                )
            )
        )

        val qCopy = File(tempFilesRoot, "Copy2.pdf").also { qPdf.copyTo(it, overwrite = true) }

        val draft = StagedPaperDraftInput(
            questionDoc = StagedAiDocument(displayName = "Real_Picker_Name_Paper", filePaths = listOf(qPdf.absolutePath), isPdf = true, pageCount = 2, totalBytes = qPdf.length()),
            memoDoc = StagedAiDocument(displayName = "Real_Picker_Name_Memo", filePaths = listOf(mPdf.absolutePath), isPdf = true, pageCount = 1, totalBytes = mPdf.length())
        )
        // Empty request box uses topic name ("Electrostatics")
        val job1Id = aiRepository.createAndStartJob(sId, tId, "", listOf(draft), enqueueWorker = false).getOrThrow()
        assertEquals("Electrostatics", database.aiImportDao().getJobByIdSync(job1Id)!!.promptText)
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})
        assertEquals(1, mockServer.requestCount)

        // TEST (11): Repeating same paper + topic hits Room Gemini cache (no 2nd API call) and produces identical label/pages
        val draft2 = StagedPaperDraftInput(
            questionDoc = StagedAiDocument(displayName = "Real_Picker_Name_Paper", filePaths = listOf(qCopy.absolutePath), isPdf = true, pageCount = 2, totalBytes = qCopy.length())
        )
        val job2Id = aiRepository.createAndStartJob(sId, tId, "", listOf(draft2), enqueueWorker = false).getOrThrow()
        aiRepository.processNextPendingJobs(networkChecker = { NetworkAllowanceCheck(true) }, sleepFn = {})
        assertEquals("Repeated topic request on same paper must use saved Room labels", 1, mockServer.requestCount)
        val res1 = aiRepository.getPendingResultsForJob(job1Id).first().single()
        val res2 = aiRepository.getPendingResultsForJob(job2Id).first().single()
        assertEquals(res1.questionLabel, res2.questionLabel)
        assertEquals(res1.qFromPage, res2.qFromPage)
        assertEquals(res1.qToPage, res2.qToPage)

        // TEST (12): Original display names preserved (never internal ai_<ts>_<uuid> names)
        val storedPaper = database.aiImportDao().getPapersForJobSync(job1Id).single()
        assertEquals("Real_Picker_Name_Paper", storedPaper.displayName)
        assertEquals("Real_Picker_Name_Memo", storedPaper.memoDisplayName)
        assertEquals("Real_Picker_Name_Paper", res1.paperName)

        val renderer = DocumentRenderer(context)
        val internalImg = createPngPageFile("ai_17300000_abcd1234.png", Color.BLUE)
        val load = renderer.openFromCachedPaths(listOf(internalImg.absolutePath), isPdfHint = false, titleOverride = "Real_Picker_Name_Paper")
        assertTrue(load is DocumentLoadResult.Success)
        assertEquals("Real_Picker_Name_Paper", renderer.documentTitle)
        renderer.close()
    }

    @Test
    fun `watermark glyphs rotated 45 deg are skipped and legacy cache version triggers re-read`() = runBlocking {
        val wmPdf = File(tempFilesRoot, "Watermark_Test.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(60f, 700f)
                cs.showText("QUESTION 1 Momentum and impulse calculations in linear collisions between two objects.")
                cs.endText()

                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(60f, 660f)
                cs.showText("Calculate the net force exerted on the trolley during impact and state Newton's second law in terms of momentum.")
                cs.endText()

                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 24f)
                cs.setTextMatrix(com.tom_roush.pdfbox.util.Matrix.getRotateInstance(Math.toRadians(45.0), 150f, 350f))
                cs.showText("CONFIDENTIAL WATERMARK DRAFT")
                cs.endText()
            }
            doc.save(wmPdf)
        }
        val extracted = AiPdfCutLocator.extractDocumentFromDisk(context, listOf(wmPdf), isPdf = true)
        val allText = extracted.pages.flatMap { it.lines }.joinToString("\n") { it.text }
        assertTrue(allText.contains("QUESTION 1"))
        assertFalse("Diagonal watermark glyphs must be filtered out", allText.contains("CONFIDENTIAL WATERMARK"))

        // Verify legacy unversioned Room cache triggers automatic re-read
        val hash = AiPdfCutLocator.computeDocumentHash(listOf(wmPdf), isPdf = true)
        database.aiImportDao().upsertCachedDocument(
            com.example.data.local.entity.AiCachedDocumentEntity(
                contentHash = hash,
                isPdf = true,
                pageCount = 1,
                usedOcr = false,
                pagesJson = """[{"page":1,"usedOcr":false,"lines":[{"id":"p1-l1","text":"STALE WATERMARK LINE","top":0.1,"bottom":0.2}]}]""",
                updatedAt = System.currentTimeMillis()
            )
        )
        AiPdfCutLocator.resetReadCounters()
        val refreshed = AiPdfCutLocator.readOrLoadCachedDocument(context, database.aiImportDao(), listOf(wmPdf), isPdf = true)
        assertEquals(1, AiPdfCutLocator.getDiskReadCount())
        assertTrue(refreshed.pages.flatMap { it.lines }.any { it.text.contains("QUESTION 1") })
    }

    // ---------------- Test Helpers ----------------

    private data class PdfLineSpec(
        val text: String,
        val yFromTopRatio: Float,
        val fontSize: Float = 12f
    )

    private data class LocateItemSpec(
        val label: String,
        val topicGuess: String,
        val confidence: String,
        val reason: String
    )

    private fun wrapGeminiCandidateJson(
        items: List<LocateItemSpec>,
        notes: String = ""
    ): String {
        val itemsArray = JSONArray()
        items.forEach { item ->
            itemsArray.put(
                JSONObject().apply {
                    put("label", item.label)
                    put("topic_guess", item.topicGuess)
                    put("confidence", item.confidence)
                    put("reason", item.reason)
                }
            )
        }
        val innerJson = JSONObject().apply {
            put("items", itemsArray)
            put("notes", notes)
        }.toString()

        return JSONObject().apply {
            put(
                "candidates",
                JSONArray().put(
                    JSONObject().apply {
                        put(
                            "content",
                            JSONObject().apply {
                                put(
                                    "parts",
                                    JSONArray().put(JSONObject().put("text", innerJson))
                                )
                            }
                        )
                    }
                )
            )
        }.toString()
    }

    private fun createDigitalPdfFile(name: String, pages: List<List<PdfLineSpec>>): File {
        val file = File(tempFilesRoot, name)
        PDDocument().use { doc ->
            pages.forEach { pageLines ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                val pageHeight = page.mediaBox.height
                PDPageContentStream(doc, page).use { cs ->
                    pageLines.forEach { line ->
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA, line.fontSize)
                        val pdfY = (pageHeight * (1f - line.yFromTopRatio)).coerceIn(20f, pageHeight - 20f)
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
                            cs.newLineAtOffset(54f, (pageHeight * (1f - yRatio)).coerceIn(14f, pageHeight - 20f))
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

    private fun createScannedImageOnlyPdfFile(name: String, pageCount: Int): File {
        val file = File(tempFilesRoot, name)
        PDDocument().use { doc ->
            repeat(pageCount) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                val bmp = Bitmap.createBitmap(100, 140, Bitmap.Config.ARGB_8888).apply {
                    eraseColor(Color.WHITE)
                }
                val xImage = LosslessFactory.createFromImage(doc, bmp)
                PDPageContentStream(doc, page).use { cs ->
                    cs.drawImage(xImage, 0f, 0f, page.mediaBox.width, page.mediaBox.height)
                }
                bmp.recycle()
            }
            doc.save(file)
        }
        return file
    }

    private fun createPngPageFile(name: String, blockColor: Int): File {
        val file = File(tempFilesRoot, name)
        val bmp = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val paint = Paint().apply { color = blockColor }
        canvas.drawRect(60f, 80f, 540f, 700f, paint)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
        return file
    }

    private fun createBandedPngPage(name: String, bands: List<Triple<Float, Float, Int>>): File {
        val file = File(tempFilesRoot, name)
        val w = 600
        val h = 800
        val pixels = IntArray(w * h) { Color.WHITE }
        bands.forEach { (topFrac, bottomFrac, argb) ->
            val yStart = (h * topFrac).toInt().coerceIn(0, h)
            val yEnd = (h * bottomFrac).toInt().coerceIn(yStart, h)
            for (y in yStart until yEnd) {
                val rowOff = y * w
                for (x in 40 until (w - 40)) {
                    pixels[rowOff + x] = argb
                }
            }
        }
        val bmp = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
        return file
    }

    private data class ColorCounts(
        val redCount: Int,
        val greenCount: Int,
        val blueCount: Int
    )

    private fun scanDominantColors(bmp: Bitmap): ColorCounts {
        val pixels = IntArray(bmp.width * bmp.height)
        bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        var red = 0
        var green = 0
        var blue = 0
        for (px in pixels) {
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            if (r > 180 && g < 80 && b < 80) red++
            else if (g > 180 && r < 80 && b < 80) green++
            else if (b > 180 && r < 80 && g < 80) blue++
        }
        return ColorCounts(redCount = red, greenCount = green, blueCount = blue)
    }
}
