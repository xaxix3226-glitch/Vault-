package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.entity.NoteEntity
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.QuizResultEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private lateinit var database: AppDatabase

    @Before
    fun setup() {
        AppDatabase.closeAndResetInstance()
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
        AppDatabase.closeAndResetInstance()
    }

    @Test
    fun `read app_name string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("StudyVault", appName)
    }

    @Test
    fun `insert and retrieve subject topic note question and quizResult entities`() = runBlocking {
        val subjectDao = database.subjectDao()
        val topicDao = database.topicDao()
        val noteDao = database.noteDao()
        val questionDao = database.questionDao()
        val quizResultDao = database.quizResultDao()
        val statsDao = database.statsDao()

        // 1. Subject
        val subjectId = subjectDao.insertSubject(SubjectEntity(name = "Mathematics", color = 0xFF0F766E))
        val subjects = subjectDao.getAllSubjects().first()
        assertEquals(1, subjects.size)
        assertEquals("Mathematics", subjects[0].name)

        // 2. Topic
        val topicId = topicDao.insertTopic(TopicEntity(subjectId = subjectId, name = "Calculus"))
        val topics = topicDao.getTopicsForSubject(subjectId).first()
        assertEquals(1, topics.size)
        assertEquals("Calculus", topics[0].name)

        // 3. Note
        val noteId = noteDao.insertNote(
            NoteEntity(
                subjectId = subjectId,
                title = "Limits Formula",
                body = "lim x->0 sin(x)/x = 1"
            )
        )
        val notes = noteDao.getNotesForSubject(subjectId).first()
        assertEquals(1, notes.size)
        assertEquals("Limits Formula", notes[0].title)

        // 4. Question with label
        val questionId = questionDao.insertQuestion(
            QuestionEntity(
                topicId = topicId,
                isFavourite = true,
                label = "Q1 Limits 2024"
            )
        )
        val questions = questionDao.getQuestionsForTopic(topicId).first()
        assertEquals(1, questions.size)
        assertEquals(true, questions[0].isFavourite)
        assertEquals("Q1 Limits 2024", questions[0].label)

        // 5. Quiz Result
        quizResultDao.insertQuizResult(
            QuizResultEntity(
                subjectId = subjectId,
                score = 8,
                total = 10
            )
        )
        val latestQuiz = quizResultDao.getLatestQuizResultForSubject(subjectId).first()
        assertNotNull(latestQuiz)
        assertEquals(8, latestQuiz?.score)
        assertEquals(10, latestQuiz?.total)

        // 6. Live Stats
        val totalSubjects = statsDao.getTotalSubjects().first()
        val totalTopics = statsDao.getTotalTopics().first()
        val totalQuestions = statsDao.getTotalQuestions().first()
        val totalFavourites = statsDao.getTotalFavourites().first()

        assertEquals(1, totalSubjects)
        assertEquals(1, totalTopics)
        assertEquals(1, totalQuestions)
        assertEquals(1, totalFavourites)

        // 7. Step 3 - Crop replacement methods
        questionDao.updateQuestionImagePath(questionId, "/data/user/0/app/files/crops/new_q.png")
        questionDao.updateAnswerImagePath(questionId, "/data/user/0/app/files/crops/new_a.png")
        val updatedQ = questionDao.getQuestionByIdSync(questionId)
        assertNotNull(updatedQ)
        assertEquals("/data/user/0/app/files/crops/new_q.png", updatedQ?.questionImagePath)
        assertEquals("/data/user/0/app/files/crops/new_a.png", updatedQ?.answerImagePath)

        // 8. Questions for subject
        val subjectQuestions = questionDao.getQuestionsForSubject(subjectId).first()
        assertEquals(1, subjectQuestions.size)
        assertEquals(questionId, subjectQuestions[0].id)
    }

    @Test
    fun `test label auto-suggestion progression`() {
        assertEquals("Q2", com.example.data.util.ImageProcessingUtils.suggestNextLabel("Q1"))
        assertEquals("Q2.2", com.example.data.util.ImageProcessingUtils.suggestNextLabel("Q2.1"))
        assertEquals("Question 6", com.example.data.util.ImageProcessingUtils.suggestNextLabel("Question 5"))
        assertEquals("Q1b", com.example.data.util.ImageProcessingUtils.suggestNextLabel("Q1a"))
        assertEquals("Q1", com.example.data.util.ImageProcessingUtils.suggestNextLabel(null, 0))
    }

    @Test
    fun `test screenshot detection and auto trim`() {
        val screenshotUri = android.net.Uri.parse("content://media/external/images/media/screenshot_2023.jpg")
        val isShot = com.example.data.util.ImageProcessingUtils.isScreenshotUri(screenshotUri, 1080, 2400)
        assertEquals(true, isShot)

        val testBmp = android.graphics.Bitmap.createBitmap(1080, 2400, android.graphics.Bitmap.Config.ARGB_8888)
        val trimmed = com.example.data.util.ImageProcessingUtils.autoTrimScreenshot(testBmp)
        assertNotNull(trimmed)
        assert(trimmed.height < testBmp.height)
    }

    @Test
    fun `test crop engine saves WebP with SHA-256 hash and duplicate check`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val testDir = java.io.File(context.filesDir, "test_crops").apply { mkdirs() }
        val testBmp = android.graphics.Bitmap.createBitmap(200, 200, android.graphics.Bitmap.Config.ARGB_8888)
        testBmp.eraseColor(android.graphics.Color.BLUE)

        val cropResult = com.example.data.util.CropEngine.saveCropToWebP(testDir, testBmp, "test_crop")
        assertNotNull(cropResult)
        assertNotNull(cropResult?.filePath)
        assert(cropResult?.sha256Hash?.isNotBlank() == true)

        val file = java.io.File(cropResult!!.filePath)
        assertEquals(true, file.exists())
        assert(file.name.endsWith(".webp"))

        val computedHash = com.example.data.util.ImageProcessingUtils.computeFileSha256(cropResult.filePath)
        assertEquals(cropResult.sha256Hash, computedHash)

        // Test duplicate detection in repo
        val repo = com.example.data.repository.StudyVaultRepository(database)
        val subjectId = database.subjectDao().insertSubject(SubjectEntity(name = "Physics", color = 0xFF2563EB))
        val topicId = database.topicDao().insertTopic(TopicEntity(subjectId = subjectId, name = "Optics"))
        database.questionDao().insertQuestion(
            QuestionEntity(
                topicId = topicId,
                questionImagePath = cropResult.filePath
            )
        )

        val isDup = repo.isCropDuplicateInSubject(subjectId, cropResult.sha256Hash)
        assertEquals(true, isDup)

        val isNotDup = repo.isCropDuplicateInSubject(subjectId, "random_fake_hash_value_12345")
        assertEquals(false, isNotDup)
    }

    @Test
    fun `test getQuestionsByIds loads questions for viewer and resolves tapped id`() = runBlocking {
        val subjectId = database.subjectDao().insertSubject(SubjectEntity(name = "Chemistry", color = 0xFF0F766E))
        val topicId = database.topicDao().insertTopic(TopicEntity(subjectId = subjectId, name = "Acids & Bases"))

        val q1 = database.questionDao().insertQuestion(QuestionEntity(topicId = topicId, label = "Q1"))
        val q2 = database.questionDao().insertQuestion(QuestionEntity(topicId = topicId, label = "Q2"))
        val q3 = database.questionDao().insertQuestion(QuestionEntity(topicId = topicId, label = "Q3"))

        val loaded = database.questionDao().getQuestionsByIds(listOf(q1, q2, q3)).first()
        assertEquals(3, loaded.size)
        val tappedIdx = loaded.indexOfFirst { it.id == q2 }
        assertEquals(1, tappedIdx)
        assertEquals("Q2", loaded[tappedIdx].label)
    }

    @Test
    fun `test ImportCacheManager copies file URI into cacheDir and rejects empty file`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sourceFile = java.io.File(context.filesDir, "temp_sample.pdf")
        sourceFile.writeText("%PDF-1.4 sample content")

        val cached = com.example.data.util.ImportCacheManager.copyUriToCache(
            context = context,
            sourceUri = android.net.Uri.fromFile(sourceFile),
            isPdfHint = true
        )
        assertEquals(true, cached.exists())
        assertEquals(true, cached.length() > 0L)
        assertEquals("import_cache", cached.parentFile?.name)
        assertEquals("pdf", cached.extension)
        sourceFile.delete()
    }

    @Test
    fun `test PageStitcher scales pages to same width, preserves tapped order, and trims vertically`() {
        val page1 = android.graphics.Bitmap.createBitmap(400, 200, android.graphics.Bitmap.Config.ARGB_8888)
        val page2 = android.graphics.Bitmap.createBitmap(800, 300, android.graphics.Bitmap.Config.ARGB_8888)

        // Tapped order: [page1, page2] -> uniform width = 800, height = 400 + 4(gap) + 300 = 704
        val stitched = com.example.data.util.PageStitcher.stitchBitmaps(listOf(page1, page2))
        assertNotNull(stitched)
        assertEquals(800, stitched!!.width)
        assertEquals(704, stitched.height)

        // Vertical trimming: top 25% to bottom 75% (middle 50% of 704 = 352px)
        val trimmed = com.example.data.util.PageStitcher.stitchBitmaps(
            bitmaps = listOf(page1, page2),
            topTrimFraction = 0.25f,
            bottomTrimFraction = 0.75f
        )
        assertNotNull(trimmed)
        assertEquals(800, trimmed!!.width)
        assertEquals(352, trimmed.height)

        // Safe max-height downscaling
        val capped = com.example.data.util.PageStitcher.stitchBitmaps(
            bitmaps = listOf(page1, page2),
            maxHeightPx = 352
        )
        assertNotNull(capped)
        assert(capped!!.height <= 352)

        page1.recycle()
        page2.recycle()
        stitched.recycle()
        trimmed.recycle()
        capped.recycle()
    }

    @Test
    fun `test PageStitcher saveStrandToWebP saves tall strand at full width`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dir = java.io.File(context.filesDir, "test_strands").apply { mkdirs() }
        val tallBmp = android.graphics.Bitmap.createBitmap(1200, 4500, android.graphics.Bitmap.Config.ARGB_8888)
        tallBmp.eraseColor(android.graphics.Color.GREEN)

        val result = com.example.data.util.PageStitcher.saveStrandToWebP(dir, tallBmp, "q_strand")
        assertNotNull(result)
        val file = java.io.File(result!!.filePath)
        assertEquals(true, file.exists())
        assertEquals(true, file.name.endsWith(".webp"))

        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(file.absolutePath, bounds)
        assertEquals(1200, bounds.outWidth)
        assertEquals(4500, bounds.outHeight)

        tallBmp.recycle()
        file.delete()
    }

    @Test
    fun `test StudyVaultRepository insertQuestion stores both subjectId and topicId in single transaction`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = com.example.data.repository.StudyVaultRepository(database)
        val subjectId = repo.insertSubject("Biology", 0xFF0F766E)
        val topicId = repo.insertTopic(subjectId, "Genetics")

        val qFile = java.io.File(context.cacheDir, "q_strand_${System.nanoTime()}.webp").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val aFile = java.io.File(context.cacheDir, "a_strand_${System.nanoTime()}.webp").apply { writeBytes(byteArrayOf(4, 5, 6)) }

        val qId = repo.insertQuestion(
            topicId = topicId,
            questionImagePath = qFile.absolutePath,
            answerImagePath = aFile.absolutePath,
            label = "Q1",
            isFavourite = false,
            subjectId = null // auto-resolved inside transaction from topic
        )
        val saved = database.questionDao().getQuestionByIdSync(qId)
        assertNotNull(saved)
        assertEquals(subjectId, saved!!.subjectId)
        assertEquals(topicId, saved.topicId)

        // Safe saving rejects missing file paths before writing DB row
        val missingThrown = runCatching {
            repo.insertQuestion(topicId, "/does/not/exist/q.webp", null, "Bad", subjectId = subjectId)
        }.isFailure
        assertEquals(true, missingThrown)

        qFile.delete()
        aFile.delete()
        Unit
    }

    @Test
    fun `test StudyVaultScreen backstack JSON round-trip preserves navigation across process death`() {
        val original = listOf(
            com.example.ui.navigation.StudyVaultScreen.Home,
            com.example.ui.navigation.StudyVaultScreen.TopicQuestions(
                subjectId = 5L,
                topicId = 12L,
                topicName = "Vectors"
            ),
            com.example.ui.navigation.StudyVaultScreen.ImportEngine(
                subjectId = 5L,
                targetTopicId = 12L
            )
        )
        val json = com.example.ui.navigation.StudyVaultScreen.backstackToJsonString(original)
        val restored = com.example.ui.navigation.StudyVaultScreen.backstackFromJsonString(json)
        assertEquals(original, restored)
    }

    @Test
    fun `self-check import 3-page PDF select pages 1+2 question and page 3 memo save with marks and reopen`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = com.example.data.repository.StudyVaultRepository(database)

        // 1. Setup Subject & Topic
        val subjectId = repo.insertSubject("Mathematics", 0xFF0F766E)
        val topicId = repo.insertTopic(subjectId, "Calculus")

        // 2. Create two real 3-page PDFs (Paper + Memo) in external temp folder
        val externalDir = java.io.File(context.cacheDir, "external_sim").apply { mkdirs() }
        val paperPdf = java.io.File(externalDir, "paper_3p.pdf")
        val memoPdf = java.io.File(externalDir, "memo_3p.pdf")

        fun createThreePagePdf(outFile: java.io.File) {
            val objects = mutableListOf<String>()
            // 1: Catalog, 2: Pages, 3..5: Page 1..3
            objects.add("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
            objects.add("2 0 obj\n<< /Type /Pages /Kids [3 0 R 4 0 R 5 0 R] /Count 3 >>\nendobj\n")
            for (i in 3..5) {
                objects.add("$i 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] >>\nendobj\n")
            }
            val sb = StringBuilder("%PDF-1.4\n")
            val offsets = mutableListOf(0)
            for (obj in objects) {
                offsets.add(sb.length)
                sb.append(obj)
            }
            val xrefOffset = sb.length
            sb.append("xref\n0 ${objects.size + 1}\n")
            sb.append("0000000000 65535 f \n")
            for (idx in 1..objects.size) {
                sb.append(String.format("%010d 00000 n \n", offsets[idx]))
            }
            sb.append("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")
            outFile.writeBytes(sb.toString().toByteArray(Charsets.US_ASCII))
        }

        createThreePagePdf(paperPdf)
        createThreePagePdf(memoPdf)
        assertEquals(true, paperPdf.exists() && paperPdf.length() > 0L)
        assertEquals(true, memoPdf.exists() && memoPdf.length() > 0L)

        // 3. Copy picked URIs immediately to import_cache
        val cachedPaper = com.example.data.util.ImportCacheManager.copyUrisToCache(
            context,
            listOf(android.net.Uri.fromFile(paperPdf)),
            isPdfHint = true
        )
        val cachedMemo = com.example.data.util.ImportCacheManager.copyUrisToCache(
            context,
            listOf(android.net.Uri.fromFile(memoPdf)),
            isPdfHint = true
        )

        // Delete original source PDFs immediately to verify independence
        paperPdf.delete()
        memoPdf.delete()

        val vaultDir = java.io.File(context.filesDir, "question_vault").apply { mkdirs() }

        // 4. Open from cache with DocumentRenderer and stitch pages 1+2 (paper) and page 3 (memo)
        val paperRenderer = com.example.data.util.DocumentRenderer(context)
        val memoRenderer = com.example.data.util.DocumentRenderer(context)
        val paperOpen = try {
            paperRenderer.openCachedPdf(cachedPaper.first())
        } catch (_: Throwable) {
            null
        }
        val memoOpen = try {
            memoRenderer.openCachedPdf(cachedMemo.first())
        } catch (_: Throwable) {
            null
        }

        if (paperOpen !is com.example.data.util.DocumentLoadResult.Success ||
            memoOpen !is com.example.data.util.DocumentLoadResult.Success
        ) {
            // Robolectric JVM lacks native PdfRenderer FileDescriptor.getOwnerId$(); populate 3-page cached image docs
            // so DocumentRenderer + PageStitcher.stitchAndSaveToWebP run end-to-end across all 3 pages.
            fun writeThreePageImages(prefix: String): List<java.io.File> {
                return (1..3).map { pageNum ->
                    val f = java.io.File(externalDir, "${prefix}_p$pageNum.png")
                    val bmp = android.graphics.Bitmap.createBitmap(595, 842, android.graphics.Bitmap.Config.ARGB_8888)
                    java.io.FileOutputStream(f).use { out ->
                        bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                    }
                    bmp.recycle()
                    f
                }
            }
            val pRes = paperRenderer.openCachedImages(writeThreePageImages("paper"))
            val mRes = memoRenderer.openCachedImages(writeThreePageImages("memo"))
            assertEquals(true, pRes is com.example.data.util.DocumentLoadResult.Success)
            assertEquals(true, mRes is com.example.data.util.DocumentLoadResult.Success)
        }

        assertEquals(3, paperRenderer.pageCount)
        assertEquals(3, memoRenderer.pageCount)
        assertNotNull(paperRenderer.renderThumbnail(0))
        assertNotNull(paperRenderer.renderThumbnail(1))
        assertNotNull(memoRenderer.renderThumbnail(2))

        // Select pages 1+2 (indices 0, 1) as question, page 3 (index 2) as answer
        val qSaved = com.example.data.util.PageStitcher.stitchAndSaveToWebP(
            renderer = paperRenderer,
            selectedPageIndices = listOf(0, 1),
            targetDir = vaultDir,
            prefix = "q_strand"
        )!!
        val aSaved = com.example.data.util.PageStitcher.stitchAndSaveToWebP(
            renderer = memoRenderer,
            selectedPageIndices = listOf(2),
            targetDir = vaultDir,
            prefix = "a_strand"
        )!!
        val (qPath, aPath) = Pair(qSaved.filePath, aSaved.filePath)

        paperRenderer.close()
        memoRenderer.close()
        // Delete cached copies as well to prove vault images are completely standalone
        cachedPaper.forEach { it.delete() }
        cachedMemo.forEach { it.delete() }

        // 5. Save question in single DB transaction with subjectId + topicId + marks
        val qId = repo.insertQuestion(
            topicId = topicId,
            questionImagePath = qPath,
            answerImagePath = aPath,
            label = "Q1 Paper 1",
            marks = 32,
            subjectId = subjectId
        )

        // 6. Reopen from DB (simulating tapping the card in Topic list -> QuestionViewer)
        val topicQuestions = repo.getQuestionsForTopic(topicId).first()
        assertEquals(1, topicQuestions.size)
        val byIds = repo.getQuestionsByIds(topicQuestions.map { it.id }).first()
        assertEquals(1, byIds.size)
        val reopened = byIds.first()
        assertEquals(qId, reopened.id)
        assertEquals(subjectId, reopened.subjectId)
        assertEquals(topicId, reopened.topicId)
        assertEquals(32, reopened.marks)
        assertEquals(true, java.io.File(reopened.questionImagePath!!).exists())
        assertEquals(true, java.io.File(reopened.answerImagePath!!).exists())

        // Verify StrandImageDisplay decoder can slice/decode saved strands
        val qTiles = com.example.ui.components.decodeStrandTiles(java.io.File(reopened.questionImagePath!!))
        val aTiles = com.example.ui.components.decodeStrandTiles(java.io.File(reopened.answerImagePath!!))
        assertEquals(true, qTiles.isNotEmpty())
        assertEquals(true, aTiles.isNotEmpty())
        qTiles.forEach { it.bitmap.recycle() }
        aTiles.forEach { it.bitmap.recycle() }

        // 7. Update marks and verify persistence
        repo.updateQuestionMarks(qId, 24)
        val updated = database.questionDao().getQuestionByIdSync(qId)
        assertEquals(24, updated?.marks)
    }

    @Test
    fun `test 80-colour palette has 80 unique high-contrast colours and firstUnusedColor works`() {
        val palette = com.example.ui.theme.SubjectColorPalette
        assertEquals(80, palette.size)
        assertEquals(80, palette.distinct().size)

        // Verify every single swatch has strong contrast (>= 3.0) with white text/icons
        val lowContrast = palette.filter { argb ->
            androidx.core.graphics.ColorUtils.calculateContrast(
                android.graphics.Color.WHITE,
                argb.toInt()
            ) < 3.0
        }
        assertEquals("Found low-contrast colours against white: $lowContrast", emptyList<Long>(), lowContrast)

        // First unused skips used colours cleanly and falls back when all 80 are used
        val usedFirstTwo = setOf(palette[0], palette[1])
        assertEquals(palette[2], com.example.ui.theme.firstUnusedColor(usedFirstTwo))
        assertEquals(palette[0], com.example.ui.theme.firstUnusedColor(palette.toSet()))
    }

    @Test
    fun `test MIGRATION_4_5 assigns distinct unused colours per subject to pre-existing topics`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = java.io.File(context.cacheDir, "migration_v4_test_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()

        val rawDb = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `subjects` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)"
        )
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `topics` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `name` TEXT NOT NULL, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_topics_subjectId` ON `topics` (`subjectId`)")
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `title` TEXT NOT NULL, `body` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, `attachmentsJson` TEXT NOT NULL DEFAULT '[]', FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_notes_subjectId` ON `notes` (`subjectId`)")
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `questions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `topicId` INTEGER NOT NULL, `questionImagePath` TEXT, `answerImagePath` TEXT, `isFavourite` INTEGER NOT NULL, `label` TEXT, `subjectId` INTEGER NOT NULL DEFAULT 0, FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_questions_topicId` ON `questions` (`topicId`)")
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `quiz_results` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `score` INTEGER NOT NULL, `total` INTEGER NOT NULL, `takenAt` INTEGER NOT NULL, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_quiz_results_subjectId` ON `quiz_results` (`subjectId`)")

        rawDb.execSQL("INSERT INTO subjects (id, name, color, createdAt) VALUES (1, 'Math', 4279203438, 100)")
        rawDb.execSQL("INSERT INTO subjects (id, name, color, createdAt) VALUES (2, 'Physics', 4280640491, 200)")
        rawDb.execSQL("INSERT INTO topics (id, subjectId, name) VALUES (10, 1, 'Algebra')")
        rawDb.execSQL("INSERT INTO topics (id, subjectId, name) VALUES (11, 1, 'Calculus')")
        rawDb.execSQL("INSERT INTO topics (id, subjectId, name) VALUES (12, 2, 'Optics')")
        rawDb.execSQL("INSERT INTO questions (id, topicId, questionImagePath, answerImagePath, isFavourite, label, subjectId) VALUES (100, 10, '/q.webp', NULL, 1, 'Q1', 1)")
        rawDb.version = 4
        rawDb.close()

        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(
                AppDatabase.MIGRATION_4_5,
                AppDatabase.MIGRATION_5_6,
                AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8,
                AppDatabase.MIGRATION_8_9,
                AppDatabase.MIGRATION_9_10,
                AppDatabase.MIGRATION_10_11,
                AppDatabase.MIGRATION_11_12
            )
            .allowMainThreadQueries()
            .build()

        try {
            val mathTopics = migratedDb.topicDao().getTopicsForSubjectSync(1L)
            val physicsTopics = migratedDb.topicDao().getTopicsForSubjectSync(2L)
            assertEquals(2, mathTopics.size)
            assertEquals(1, physicsTopics.size)
            // Distinct colours within subject 1
            assertEquals(2, mathTopics.map { it.color }.distinct().size)
            assertEquals(true, mathTopics.all { it.color in com.example.ui.theme.SubjectColorPalette })
            // Subject 2 can independently reuse the first palette colour
            assertEquals(com.example.ui.theme.SubjectColorPalette[0], physicsTopics[0].color)
            // Pre-existing questions remain intact
            val q = migratedDb.questionDao().getQuestionByIdSync(100L)
            assertNotNull(q)
            assertEquals("Q1", q?.label)
            assertEquals(1L, q?.subjectId)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun `test trimWhiteMargins trims empty borders and preserves dark content`() {
        val w = 200
        val h = 200
        val pixels = IntArray(w * h) { android.graphics.Color.WHITE }
        // Draw a 60x60 dark content block centered at [70..130, 70..130]
        for (y in 70 until 130) {
            for (x in 70 until 130) {
                pixels[y * w + x] = android.graphics.Color.BLACK
            }
        }
        val source = android.graphics.Bitmap.createBitmap(pixels, w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val trimmed = com.example.data.util.ImageProcessingUtils.trimWhiteMargins(source)
        assertEquals(true, trimmed.width < w)
        assertEquals(true, trimmed.height < h)
        assertEquals(true, trimmed.width >= 60)
        assertEquals(true, trimmed.height >= 60)
        source.recycle()
        if (trimmed !== source) trimmed.recycle()
    }

    @Test
    fun `test grayscale detection and downscaleWidthIfLarger never upscales`() {
        val w = 100
        val h = 100
        val grayPixels = IntArray(w * h) { idx ->
            if (idx % 3 == 0) android.graphics.Color.DKGRAY else android.graphics.Color.WHITE
        }
        val grayBmp = android.graphics.Bitmap.createBitmap(grayPixels, w, h, android.graphics.Bitmap.Config.ARGB_8888)
        assertEquals(true, com.example.data.util.ImageProcessingUtils.isEffectivelyGrayscale(grayBmp))

        val converted = com.example.data.util.ImageProcessingUtils.toGrayscaleBitmap(grayBmp)
        val samplePx = converted.getPixel(0, 0)
        val r = (samplePx ushr 16) and 0xFF
        val g = (samplePx ushr 8) and 0xFF
        val b = samplePx and 0xFF
        assertEquals(true, kotlin.math.abs(r - g) <= 8 && kotlin.math.abs(g - b) <= 8)

        val colorPixels = IntArray(w * h) { android.graphics.Color.RED }
        val colorBmp = android.graphics.Bitmap.createBitmap(colorPixels, w, h, android.graphics.Bitmap.Config.ARGB_8888)
        assertEquals(false, com.example.data.util.ImageProcessingUtils.isEffectivelyGrayscale(colorBmp))

        // Small image (600px) must NOT be upscaled to 1400px
        val small = android.graphics.Bitmap.createBitmap(600, 400, android.graphics.Bitmap.Config.ARGB_8888)
        val afterSmall = com.example.data.util.ImageProcessingUtils.downscaleWidthIfLarger(small, 1400)
        assertEquals(600, afterSmall.width)
        assertEquals(400, afterSmall.height)

        // Large image (2800px) IS downscaled proportionally to 1400px
        val large = android.graphics.Bitmap.createBitmap(2800, 1400, android.graphics.Bitmap.Config.ARGB_8888)
        val afterLarge = com.example.data.util.ImageProcessingUtils.downscaleWidthIfLarger(large, 1400)
        assertEquals(1400, afterLarge.width)
        assertEquals(700, afterLarge.height)

        grayBmp.recycle()
        converted.recycle()
        colorBmp.recycle()
        small.recycle()
        large.recycle()
        if (afterLarge !== large) afterLarge.recycle()
    }

    @Test
    fun `test PageStitcher deduplicates identical images and deletePathsIfUnreferenced respects shared refs`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vaultDir = java.io.File(context.cacheDir, "vault_dedup_${System.nanoTime()}").apply { mkdirs() }
        val pixels = IntArray(120 * 120) { idx ->
            if ((idx / 120) in 40..80 && (idx % 120) in 40..80) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
        val bmp1 = android.graphics.Bitmap.createBitmap(pixels, 120, 120, android.graphics.Bitmap.Config.ARGB_8888)
        val bmp2 = android.graphics.Bitmap.createBitmap(pixels, 120, 120, android.graphics.Bitmap.Config.ARGB_8888)

        val saved1 = com.example.data.util.PageStitcher.saveStrandToWebP(
            targetDir = vaultDir,
            bitmap = bmp1,
            prefix = "q",
            quality = 80,
            deduplicateExisting = true
        )!!
        val saved2 = com.example.data.util.PageStitcher.saveStrandToWebP(
            targetDir = vaultDir,
            bitmap = bmp2,
            prefix = "q",
            quality = 80,
            deduplicateExisting = true
        )!!

        // Identical content reuses the exact same file path on disk
        assertEquals(saved1.filePath, saved2.filePath)
        assertEquals(1, vaultDir.listFiles()?.size ?: 0)

        // Two questions reference the same deduplicated path
        val repo = com.example.data.repository.StudyVaultRepository(database)
        val sId = repo.insertSubject("Bio", com.example.ui.theme.SubjectColorPalette[0])
        val tId = repo.insertTopic(sId, "Cells")
        val q1 = repo.insertQuestion(tId, saved1.filePath, null, "Q1", subjectId = sId)
        val q2 = repo.insertQuestion(tId, saved2.filePath, null, "Q2", subjectId = sId)

        // Soft-deleting q1 and q2 moves them to Trash while keeping shared file safely on disk
        val q1Entity = database.questionDao().getQuestionByIdSync(q1)!!
        repo.deleteQuestion(q1Entity)
        assertEquals(true, java.io.File(saved1.filePath).exists())

        val q2Entity = database.questionDao().getQuestionByIdSync(q2)!!
        repo.deleteQuestion(q2Entity)
        assertEquals(true, java.io.File(saved1.filePath).exists())
        assertEquals(0, repo.getQuestionsForTopic(tId).first().size)

        // Permanently deleting q1 still preserves file because q2 in Trash references it
        repo.deleteQuestionForever(q1)
        assertEquals(true, java.io.File(saved1.filePath).exists())

        // Permanently deleting q2 removes the last reference, so the file IS deleted
        repo.deleteQuestionForever(q2)
        assertEquals(false, java.io.File(saved1.filePath).exists())

        bmp1.recycle()
        bmp2.recycle()
        vaultDir.deleteRecursively()
        Unit
    }

    @Test
    fun `test StorageManager compressExistingQuestions re-encodes PNG to WebP and cleans orphan`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vaultDir = com.example.data.util.StorageManager.getVaultDir(context)
        vaultDir.listFiles()?.forEach { it.delete() }

        // Create a large uncompressed PNG (>1400px wide) to guarantee WebP + downscale saves bytes
        val bigPng = java.io.File(vaultDir, "legacy_question.png")
        val pixels = IntArray(1800 * 600) { idx ->
            if (idx % 7 == 0) android.graphics.Color.DKGRAY else android.graphics.Color.WHITE
        }
        val bmp = android.graphics.Bitmap.createBitmap(pixels, 1800, 600, android.graphics.Bitmap.Config.ARGB_8888)
        java.io.FileOutputStream(bigPng).use { out ->
            bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()

        // Create an orphan file in question_vault that no DB row references
        val orphanFile = java.io.File(vaultDir, "orphan_leftover.webp")
        orphanFile.writeBytes(byteArrayOf(1, 2, 3, 4))

        val sId = database.subjectDao().insertSubject(SubjectEntity(name = "Chem", color = com.example.ui.theme.SubjectColorPalette[0]))
        val tId = database.topicDao().insertTopic(TopicEntity(subjectId = sId, name = "Organic"))
        val qId = database.questionDao().insertQuestion(
            QuestionEntity(subjectId = sId, topicId = tId, questionImagePath = bigPng.absolutePath, label = "Q1")
        )

        val movedOrphans = com.example.data.util.StorageManager.quarantineUnlinkedFilesToRecovered(context, database)
        assertEquals(1, movedOrphans)
        assertEquals(false, orphanFile.exists())
        assertEquals(
            true,
            com.example.data.util.StorageManager.listRecoveredFiles(context).any { it.name.contains("orphan_leftover") }
        )
        com.example.data.util.StorageManager.deleteAllRecoveredFiles(context)

        val report = com.example.data.util.StorageManager.compressExistingQuestions(
            context = context,
            db = database,
            quality = com.example.data.util.CompressionQuality.BALANCED,
            onProgress = { _, _ -> }
        )

        assertEquals(1, report.processedCount)
        assertEquals(1, report.compressedCount)
        assertEquals(false, bigPng.exists())

        val updated = database.questionDao().getQuestionByIdSync(qId)!!
        val newFile = java.io.File(updated.questionImagePath!!)
        assertEquals(true, newFile.exists())
        assertEquals("webp", newFile.extension.lowercase())
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(newFile.absolutePath, bounds)
        assertEquals(1400, bounds.outWidth)

        newFile.delete()
        Unit
    }

    @Test
    fun `test BackupManager exports precompressed WebP and PDF entries with ZipEntry STORED`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vaultDir = com.example.data.util.StorageManager.getVaultDir(context)
        val notesDir = java.io.File(context.filesDir, "note_attachments").apply { mkdirs() }

        val webpFile = java.io.File(vaultDir, "sample_q.webp")
        webpFile.writeBytes(byteArrayOf(0x52, 0x49, 0x46, 0x46, 0x00, 0x01, 0x02, 0x03))
        val pdfFile = java.io.File(notesDir, "lecture.pdf")
        pdfFile.writeText("%PDF-1.4 sample")

        val outZip = java.io.File(context.cacheDir, "backup_test_${System.nanoTime()}.zip")
        val exportResult = com.example.data.util.BackupManager.exportBackup(
            context = context,
            destinationUri = android.net.Uri.fromFile(outZip)
        )
        assertEquals(true, exportResult.isSuccess)
        assertEquals(true, outZip.exists())

        java.util.zip.ZipFile(outZip).use { zf ->
            val webpEntry = zf.getEntry("images/sample_q.webp")
            val pdfEntry = zf.getEntry("note_attachments/lecture.pdf")
            assertNotNull(webpEntry)
            assertNotNull(pdfEntry)
            assertEquals(java.util.zip.ZipEntry.STORED, webpEntry!!.method)
            assertEquals(java.util.zip.ZipEntry.STORED, pdfEntry!!.method)
        }

        webpFile.delete()
        pdfFile.delete()
        outZip.delete()
    }

    @Test
    fun `test PdfPrefsManager and StudyVaultScreen JSON round-trip for new routes`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val attId = "att_test_${System.nanoTime()}"

        com.example.data.util.PdfPrefsManager.setLastPage(context, attId, 17)
        assertEquals(17, com.example.data.util.PdfPrefsManager.getLastPage(context, attId))

        assertEquals(listOf(4), com.example.data.util.PdfPrefsManager.toggleBookmark(context, attId, 4))
        assertEquals(listOf(4, 12), com.example.data.util.PdfPrefsManager.toggleBookmark(context, attId, 12))
        assertEquals(listOf(4, 12), com.example.data.util.PdfPrefsManager.getBookmarks(context, attId))
        assertEquals(listOf(12), com.example.data.util.PdfPrefsManager.toggleBookmark(context, attId, 4))
        assertEquals(listOf(12), com.example.data.util.PdfPrefsManager.getBookmarks(context, attId))

        val stack = listOf(
            com.example.ui.navigation.StudyVaultScreen.Home,
            com.example.ui.navigation.StudyVaultScreen.Settings,
            com.example.ui.navigation.StudyVaultScreen.StorageSettings,
            com.example.ui.navigation.StudyVaultScreen.PdfNoteViewer(
                subjectId = 2L,
                noteId = 9L,
                attachmentId = attId,
                filePath = "/files/note_attachments/ch1.pdf",
                displayName = "Chapter 1.pdf"
            )
        )
        val json = com.example.ui.navigation.StudyVaultScreen.backstackToJsonString(stack)
        val restored = com.example.ui.navigation.StudyVaultScreen.backstackFromJsonString(json)
        assertEquals(stack, restored)
    }

    @Test
    fun `test DataModule zoom tiers, pan clamping, fast-scroll mapping, and PdfDocumentSession error handling`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // Zoom tier pixel widths for crisp re-rendering (1.0x, 1.75x, 2.5x, 3.25x up to 3600px)
        assertEquals(1080, com.example.data.DataModule.computeRenderWidthForZoom(1080f, 1.0f))
        assertEquals(1890, com.example.data.DataModule.computeRenderWidthForZoom(1080f, 1.6f))
        assertEquals(2700, com.example.data.DataModule.computeRenderWidthForZoom(1080f, 2.5f))
        assertEquals(3600, com.example.data.DataModule.computeRenderWidthForZoom(1440f, 3.5f))

        // Pan clamping at 1x locks offsets to 0, while zoomed allows panning within bounds
        val (zeroX, zeroY) = com.example.data.DataModule.clampPanOffsets(1000f, 2000f, 1.0f, 500f, -500f)
        assertEquals(0f, zeroX, 0.01f)
        assertEquals(0f, zeroY, 0.01f)

        val (clampedX, clampedY) = com.example.data.DataModule.clampPanOffsets(1000f, 2000f, 2.0f, 900f, -1500f)
        assertEquals(500f, clampedX, 0.01f)
        assertEquals(-1000f, clampedY, 0.01f)

        // Fast-scroll mapping across a 220-page PDF
        assertEquals(0, com.example.data.DataModule.computeFastScrollTargetPage(0f, 40f, 1000f, 220))
        assertEquals(219, com.example.data.DataModule.computeFastScrollTargetPage(1020f, 40f, 1000f, 220))

        // Missing or empty PDF reports PdfOpenError.Corrupted safely
        val missingSession = com.example.data.DataModule.openPdfReaderSession(
            java.io.File(context.cacheDir, "does_not_exist.pdf")
        )
        assertEquals(0, missingSession.pageCount)
        assertEquals(true, missingSession.errorType is com.example.data.PdfOpenError.Corrupted)
        missingSession.close()

        // DataModule providers return valid instances
        assertNotNull(com.example.data.DataModule.provideDatabase(context))
        assertNotNull(com.example.data.DataModule.provideRepository(context))
        assertNotNull(com.example.data.DataModule.provideDocumentRenderer(context))
    }

    @Test
    fun `test NoteFolder and NoteDocument CRUD, duplicate hash check, moves, reading progress, and deletion cleanup`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = com.example.data.repository.StudyVaultRepository(database)

        val mathId = repo.insertSubject("Mathematics", 0xFF0F766E)
        val physicsId = repo.insertSubject("Physics", 0xFF2563EB)

        // Create and rename folder
        val folderId = repo.createNoteFolder(mathId, "Past Papers")
        repo.renameNoteFolder(folderId, "Exam Papers")
        val folders = repo.getFoldersForSubject(mathId).first()
        assertEquals(1, folders.size)
        assertEquals("Exam Papers", folders[0].name)

        // Create dummy internal PDF and cover files
        val pdfDir = com.example.data.util.NoteAttachmentManager.getAttachmentsDir(context)
        val coverDir = com.example.data.util.NoteAttachmentManager.getCoversDir(context)
        val pdfFile = java.io.File(pdfDir, "unit_test_notes.pdf").apply { writeBytes(ByteArray(2048) { 7 }) }
        val coverFile = java.io.File(coverDir, "unit_test_cover.webp").apply { writeBytes(ByteArray(512) { 3 }) }

        val docId = repo.insertNoteDocument(
            subjectId = mathId,
            folderId = folderId,
            displayName = "Calculus Notes.pdf",
            filePath = pdfFile.absolutePath,
            coverPath = coverFile.absolutePath,
            pageCount = 42,
            sizeBytes = pdfFile.length(),
            sha256Hash = "deadbeef1234"
        )

        // Duplicate check matches within same subject, does not match different subject
        assertNotNull(repo.findDuplicatePdfInSubject(mathId, "deadbeef1234"))
        assertEquals(null, repo.findDuplicatePdfInSubject(physicsId, "deadbeef1234"))

        // Rename, update reading progress, move folder to null, move to Physics
        repo.renameNoteDocument(docId, "Calculus II Notes.pdf")
        repo.updateDocumentReadingProgress(docId, lastPage = 15, lastOpenedAt = 123456789L)
        repo.moveNoteDocumentToFolder(docId, null)
        repo.moveNoteDocumentToSubject(docId, physicsId)

        assertEquals(0, repo.getDocumentsForSubject(mathId).first().size)
        val physicsDocs = repo.getDocumentsForSubject(physicsId).first()
        assertEquals(1, physicsDocs.size)
        assertEquals("Calculus II Notes.pdf", physicsDocs[0].displayName)
        assertEquals(15, physicsDocs[0].lastPage)
        assertEquals(123456789L, physicsDocs[0].lastOpenedAt)
        assertEquals(null, physicsDocs[0].folderId)

        // Soft-deleting document moves it to Trash and preserves PDF + cover on disk
        repo.deleteNoteDocument(docId)
        assertEquals(0, repo.getDocumentsForSubject(physicsId).first().size)
        assertEquals(true, pdfFile.exists())
        assertEquals(true, coverFile.exists())

        // Permanently deleting from Trash deletes unreferenced internal PDF and cover files
        repo.deleteNoteDocumentForever(context, docId)
        assertEquals(false, pdfFile.exists())
        assertEquals(false, coverFile.exists())
    }

    @Test
    fun `test StorageManager Notes per-subject breakdown, largePdfs list, and orphan cover cleanup`() = runBlocking(kotlinx.coroutines.Dispatchers.IO) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = com.example.data.local.AppDatabase.getInstance(context)
        db.clearAllTables()

        val mathId = db.subjectDao().insertSubject(SubjectEntity(name = "Math", color = 0xFF0F766E))
        val pdfDir = com.example.data.util.NoteAttachmentManager.getAttachmentsDir(context)
        val coverDir = com.example.data.util.NoteAttachmentManager.getCoversDir(context)

        val livePdf = java.io.File(pdfDir, "live_math.pdf").apply { writeBytes(ByteArray(4096) { 1 }) }
        val liveCover = java.io.File(coverDir, "live_cover.webp").apply { writeBytes(ByteArray(512) { 2 }) }
        val orphanCover = java.io.File(coverDir, "orphan_cover.webp").apply { writeBytes(ByteArray(300) { 9 }) }

        db.noteDocumentDao().insertDocument(
            com.example.data.local.entity.NoteDocumentEntity(
                subjectId = mathId,
                displayName = "Linear Algebra.pdf",
                filePath = livePdf.absolutePath,
                coverPath = liveCover.absolutePath,
                pageCount = 180,
                sizeBytes = livePdf.length()
            )
        )

        val summary = com.example.data.util.StorageManager.calculateStorageSummary(context, db)
        assertEquals(1, summary.largePdfs.size)
        assertEquals("Linear Algebra.pdf", summary.largePdfs[0].displayName)
        assertEquals(1, summary.subjectBreakdown[0].pdfCount)
        assertEquals(true, summary.subjectBreakdown[0].notesBytesUsed >= 4096L)

        // Quarantine moves orphan_cover.webp to recovered/ while preserving live_pdf and live_cover
        val quarantined = com.example.data.util.StorageManager.quarantineUnlinkedFilesToRecovered(context, db)
        assertEquals(true, quarantined >= 1)
        assertEquals(false, orphanCover.exists())
        assertEquals(true, livePdf.exists())
        assertEquals(true, liveCover.exists())
        assertEquals(
            true,
            com.example.data.util.StorageManager.listRecoveredFiles(context).any { it.name.contains("orphan_cover") }
        )
        com.example.data.util.StorageManager.deleteAllRecoveredFiles(context)
        Unit
    }

    @Test
    fun `test BackupManager zip export and import preserves NoteDocuments, NoteFolders, PDFs, and covers`() = runBlocking(kotlinx.coroutines.Dispatchers.IO) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = com.example.data.local.AppDatabase.getInstance(context)
        db.clearAllTables()

        val subjId = db.subjectDao().insertSubject(SubjectEntity(name = "Chemistry", color = 0xFF059669))
        val folderId = db.noteFolderDao().insertFolder(
            com.example.data.local.entity.NoteFolderEntity(subjectId = subjId, name = "Organic")
        )

        val pdfDir = com.example.data.util.NoteAttachmentManager.getAttachmentsDir(context)
        val coverDir = com.example.data.util.NoteAttachmentManager.getCoversDir(context)
        val pdfFile = java.io.File(pdfDir, "chem_book.pdf").apply { writeBytes(byteArrayOf(10, 20, 30, 40)) }
        val coverFile = java.io.File(coverDir, "chem_cover.webp").apply { writeBytes(byteArrayOf(1, 2, 3)) }

        db.noteDocumentDao().insertDocument(
            com.example.data.local.entity.NoteDocumentEntity(
                subjectId = subjId,
                folderId = folderId,
                displayName = "Organic Chemistry.pdf",
                filePath = pdfFile.absolutePath,
                coverPath = coverFile.absolutePath,
                pageCount = 240,
                sizeBytes = pdfFile.length(),
                sha256Hash = "abc999",
                lastPage = 19
            )
        )

        val backupZip = java.io.File(context.cacheDir, "test_notes_backup.zip")
        val exportResult = com.example.data.util.BackupManager.exportBackup(
            context,
            android.net.Uri.fromFile(backupZip)
        )
        assertEquals(true, exportResult.isSuccess)
        assertEquals(true, backupZip.exists())

        // Verify zip contains note_attachments/ and note_covers/ entries stored uncompressed
        java.util.zip.ZipFile(backupZip).use { zf ->
            val names = zf.entries().toList().map { it.name }
            assertEquals(true, names.any { it.startsWith("note_attachments/") })
            assertEquals(true, names.any { it.startsWith("note_covers/") })
            val coverEntry = zf.entries().toList().first { it.name.startsWith("note_covers/") }
            assertEquals(java.util.zip.ZipEntry.STORED, coverEntry.method)
        }

        // Wipe DB and files, then restore
        db.clearAllTables()
        pdfFile.delete()
        coverFile.delete()

        val importResult = com.example.data.util.BackupManager.importBackup(
            context,
            android.net.Uri.fromFile(backupZip)
        )
        assertEquals(true, importResult.isSuccess)

        val restoredDb = com.example.data.local.AppDatabase.getInstance(context)
        val restoredDocs = restoredDb.noteDocumentDao().getAllDocumentsSync()
        assertEquals(1, restoredDocs.size)
        assertEquals("Organic Chemistry.pdf", restoredDocs[0].displayName)
        assertEquals(240, restoredDocs[0].pageCount)
        assertEquals(19, restoredDocs[0].lastPage)
        assertEquals(true, java.io.File(restoredDocs[0].filePath).exists())
        assertEquals(true, java.io.File(restoredDocs[0].coverPath!!).exists())
        val restoredSubjects = restoredDb.subjectDao().getAllSubjectsSync()
        assertEquals(1, restoredSubjects.size)
        assertEquals(1, restoredDb.noteFolderDao().getFoldersForSubjectSync(restoredSubjects[0].id).size)
        backupZip.delete()
        Unit
    }

    @Test
    fun `test MIGRATION_5_6 creates note_folders and note_documents and migrates legacy note PDFs`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = java.io.File(context.cacheDir, "migration_v5_test_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()

        val rawDb = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `subjects` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)"
        )
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `topics` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL DEFAULT 4279203438, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_topics_subjectId` ON `topics` (`subjectId`)")
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `title` TEXT NOT NULL, `body` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, `attachmentsJson` TEXT NOT NULL DEFAULT '[]', FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_notes_subjectId` ON `notes` (`subjectId`)")
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `questions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `topicId` INTEGER NOT NULL, `questionImagePath` TEXT, `answerImagePath` TEXT, `isFavourite` INTEGER NOT NULL, `label` TEXT, `subjectId` INTEGER NOT NULL DEFAULT 0, FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_questions_topicId` ON `questions` (`topicId`)")
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `quiz_results` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `score` INTEGER NOT NULL, `total` INTEGER NOT NULL, `takenAt` INTEGER NOT NULL, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_quiz_results_subjectId` ON `quiz_results` (`subjectId`)")

        rawDb.execSQL("INSERT INTO subjects (id, name, color, createdAt) VALUES (1, 'Biology', 4279203438, 100)")
        val legacyAttachments = """[{"id":"att1","filePath":"/files/note_attachments/legacy_bio.pdf","displayName":"Cell Biology.pdf","mimeType":"application/pdf","sizeBytes":12345}]"""
        rawDb.execSQL(
            "INSERT INTO notes (id, subjectId, title, body, updatedAt, attachmentsJson) VALUES (5, 1, 'Syllabus', 'Read chapters 1-3', 9999, ?)",
            arrayOf(legacyAttachments)
        )
        rawDb.version = 5
        rawDb.close()

        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(
                AppDatabase.MIGRATION_5_6,
                AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8,
                AppDatabase.MIGRATION_8_9,
                AppDatabase.MIGRATION_9_10,
                AppDatabase.MIGRATION_10_11,
                AppDatabase.MIGRATION_11_12
            )
            .allowMainThreadQueries()
            .build()

        try {
            val docs = migratedDb.noteDocumentDao().getAllDocumentsSync()
            assertEquals(1, docs.size)
            assertEquals("Cell Biology.pdf", docs[0].displayName)
            assertEquals("/files/note_attachments/legacy_bio.pdf", docs[0].filePath)
            assertEquals(12345L, docs[0].sizeBytes)
            assertEquals(1L, docs[0].subjectId)
            assertEquals(0, migratedDb.noteFolderDao().getFoldersForSubjectSync(1L).size)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun `test monochrome grayscale uses ARGB_8888 and compressToWebPBytes produces valid non-empty WebP`() {
        val w = 400
        val h = 300
        val pixels = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if (x in 60..340 && y in 50..250 && (x + y) % 5 == 0) {
                android.graphics.Color.BLACK
            } else {
                android.graphics.Color.WHITE
            }
        }
        val bwBmp = android.graphics.Bitmap.createBitmap(pixels, w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val grayBmp = com.example.data.util.ImageProcessingUtils.toGrayscaleBitmap(bwBmp)
        assertEquals(android.graphics.Bitmap.Config.ARGB_8888, grayBmp.config)

        val encoded = com.example.data.util.ImageProcessingUtils.compressToWebPBytes(
            bitmap = bwBmp,
            quality = 80,
            optimizeGrayscale = true
        )
        assertEquals(true, encoded.size > 32)
        val decoded = android.graphics.BitmapFactory.decodeByteArray(encoded, 0, encoded.size)
        assertNotNull(decoded)
        assertEquals(w, decoded!!.width)
        assertEquals(h, decoded.height)

        decoded.recycle()
        bwBmp.recycle()
        if (grayBmp !== bwBmp) grayBmp.recycle()
    }

    @Test
    fun `test CropFragment box crop slices region, auto-trims margins, and stitches multi-fragment WebP`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val srcDir = java.io.File(context.cacheDir, "box_crop_test_${System.nanoTime()}").apply { mkdirs() }
        val vaultDir = java.io.File(context.cacheDir, "box_vault_${System.nanoTime()}").apply { mkdirs() }

        // Build two simulated 800x1000 pages where Q5 lives ONLY in top/bottom halves with whitespace around it
        val p1File = java.io.File(srcDir, "page1.png")
        val p1 = android.graphics.Bitmap.createBitmap(800, 1000, android.graphics.Bitmap.Config.ARGB_8888)
        val c1 = android.graphics.Canvas(p1).apply {
            drawColor(android.graphics.Color.WHITE)
            val paint = android.graphics.Paint().apply { color = android.graphics.Color.BLACK }
            // Unrelated top header (0..300) + Q5 bottom block (600..900)
            drawRect(80f, 50f, 700f, 180f, paint)
            drawRect(120f, 650f, 680f, 820f, paint)
        }
        java.io.FileOutputStream(p1File).use { p1.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        p1.recycle()

        val p2File = java.io.File(srcDir, "page2.png")
        val p2 = android.graphics.Bitmap.createBitmap(800, 1000, android.graphics.Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(p2).apply {
            drawColor(android.graphics.Color.WHITE)
            val paint = android.graphics.Paint().apply { color = android.graphics.Color.DKGRAY }
            // Continuation of Q5 in top region (80..250) + empty bottom space
            drawRect(140f, 110f, 640f, 220f, paint)
        }
        java.io.FileOutputStream(p2File).use { p2.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        p2.recycle()

        val renderer = com.example.data.util.DocumentRenderer(context)
        val openRes = renderer.openCachedImages(listOf(p1File, p2File), "Exam Paper")
        assertEquals(true, openRes is com.example.data.util.DocumentLoadResult.Success)
        assertEquals(2, renderer.pageCount)

        // Box crop lower Q5 part on P1 (top=0.58..0.92) + top continuation on P2 (top=0.05..0.30)
        val fragments = listOf(
            com.example.data.util.CropFragment(pageIndex = 0, left = 0.05f, top = 0.58f, right = 0.95f, bottom = 0.92f),
            com.example.data.util.CropFragment(pageIndex = 1, left = 0.05f, top = 0.05f, right = 0.95f, bottom = 0.30f)
        )
        val outcome = com.example.data.util.PageStitcher.stitchFragmentsAndSaveToWebP(
            renderer = renderer,
            fragments = fragments,
            targetDir = vaultDir,
            prefix = "q5_box"
        )
        assertEquals(null, outcome.errorReason)
        assertNotNull(outcome.result)

        val outFile = java.io.File(outcome.result!!.filePath)
        assertEquals(true, outFile.exists() && outFile.length() > 0L)
        val outBounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(outFile.absolutePath, outBounds)
        // Auto-trimmed compact box should be substantially narrower/shorter than 2 full 1000px pages
        assertEquals(true, outBounds.outHeight < 500)

        renderer.close()
        srcDir.deleteRecursively()
        vaultDir.deleteRecursively()
        Unit
    }

    @Test
    fun `test ImportCacheManager sniffs PDF header for extensionless source files`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val noExtFile = java.io.File(context.filesDir, "downloaded_blob_123")
        noExtFile.writeText("%PDF-1.5\n%sample content")

        val cached = com.example.data.util.ImportCacheManager.copyUriToCache(
            context = context,
            sourceUri = android.net.Uri.fromFile(noExtFile),
            isPdfHint = false
        )
        assertEquals(true, cached.exists())
        assertEquals("pdf", cached.extension)
        noExtFile.delete()
        cached.delete()
    }

    @Test
    fun `test pickFurthestUnusedColor selects perceptually distant hue rather than adjacent teal`() {
        val first = com.example.ui.theme.SubjectColorPalette.first() // Deep Teal
        val second = com.example.ui.theme.pickFurthestUnusedColor(
            usedColors = listOf(first),
            previousColor = first
        )
        // Must NOT pick adjacent teal (index 1); should pick a far-away hue in CIELAB space
        assertEquals(false, com.example.ui.theme.SubjectColorPalette[1] == second)
        assertEquals(false, first == second)

        val lab1 = DoubleArray(3)
        val lab2 = DoubleArray(3)
        androidx.core.graphics.ColorUtils.colorToLAB(first.toInt(), lab1)
        androidx.core.graphics.ColorUtils.colorToLAB(second.toInt(), lab2)
        val dist = kotlin.math.sqrt(
            (lab1[0] - lab2[0]) * (lab1[0] - lab2[0]) +
                (lab1[1] - lab2[1]) * (lab1[1] - lab2[1]) +
                (lab1[2] - lab2[2]) * (lab1[2] - lab2[2])
        )
        assertEquals(true, dist > 60.0)

        // Third color must also be unused and distinct from both first and second
        val third = com.example.ui.theme.pickFurthestUnusedColor(
            usedColors = listOf(first, second),
            previousColor = second
        )
        assertEquals(false, first == third)
        assertEquals(false, second == third)
    }

    @Test
    fun `test decodeStrandTiles slices tall image safely without returning blank`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val imgFile = java.io.File(context.cacheDir, "tall_memo_test_${System.nanoTime()}.png")
        val tall = android.graphics.Bitmap.createBitmap(600, 2600, android.graphics.Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(tall).apply {
            drawColor(android.graphics.Color.WHITE)
            val paint = android.graphics.Paint().apply { color = android.graphics.Color.BLACK }
            drawRect(40f, 100f, 560f, 400f, paint)
            drawRect(40f, 2100f, 560f, 2450f, paint)
        }
        java.io.FileOutputStream(imgFile).use {
            tall.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        tall.recycle()

        val tiles = com.example.ui.components.decodeStrandTiles(imgFile, maxTileDimension = 1200)
        assertEquals(true, tiles.isNotEmpty())
        assertEquals(true, tiles.all { it.bitmap.width > 0 && it.bitmap.height > 0 && !it.bitmap.isRecycled })
        val totalDecodedHeight = tiles.sumOf { it.bitmap.height }
        assertEquals(2600, totalDecodedHeight)

        imgFile.delete()
        Unit
    }

    @Test
    fun `test MIGRATION_6_7 adds nullable marks to questions and preserves quiz_results and existing questions`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = java.io.File(context.cacheDir, "migration_v6_test_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()

        val rawDb = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `subjects` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)"
        )
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `topics` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL DEFAULT 4279203438, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_topics_subjectId` ON `topics` (`subjectId`)")
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `title` TEXT NOT NULL, `body` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, `attachmentsJson` TEXT NOT NULL DEFAULT '[]', FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_notes_subjectId` ON `notes` (`subjectId`)")
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `note_folders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_note_folders_subjectId` ON `note_folders` (`subjectId`)")
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `note_documents` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `folderId` INTEGER, `displayName` TEXT NOT NULL, `filePath` TEXT NOT NULL, `coverPath` TEXT, `pageCount` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `sha256Hash` TEXT NOT NULL DEFAULT '', `addedAt` INTEGER NOT NULL, `lastOpenedAt` INTEGER NOT NULL DEFAULT 0, `lastPage` INTEGER NOT NULL DEFAULT 0, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`folderId`) REFERENCES `note_folders`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL)"
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_note_documents_subjectId` ON `note_documents` (`subjectId`)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_note_documents_folderId` ON `note_documents` (`folderId`)")
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `questions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `topicId` INTEGER NOT NULL, `questionImagePath` TEXT, `answerImagePath` TEXT, `isFavourite` INTEGER NOT NULL, `label` TEXT, `subjectId` INTEGER NOT NULL DEFAULT 0, FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_questions_topicId` ON `questions` (`topicId`)")
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `quiz_results` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `score` INTEGER NOT NULL, `total` INTEGER NOT NULL, `takenAt` INTEGER NOT NULL, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_quiz_results_subjectId` ON `quiz_results` (`subjectId`)")

        rawDb.execSQL("INSERT INTO subjects (id, name, color, createdAt) VALUES (1, 'Chemistry', 4279203438, 100)")
        rawDb.execSQL("INSERT INTO topics (id, subjectId, name, color) VALUES (10, 1, 'Equilibrium', 4279203438)")
        rawDb.execSQL("INSERT INTO questions (id, topicId, questionImagePath, answerImagePath, isFavourite, label, subjectId) VALUES (55, 10, '/q.webp', '/a.webp', 1, 'Q5', 1)")
        rawDb.execSQL("INSERT INTO quiz_results (id, subjectId, score, total, takenAt) VALUES (7, 1, 9, 10, 5000)")
        rawDb.version = 6
        rawDb.close()

        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(
                AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8,
                AppDatabase.MIGRATION_8_9,
                AppDatabase.MIGRATION_9_10,
                AppDatabase.MIGRATION_10_11,
                AppDatabase.MIGRATION_11_12
            )
            .allowMainThreadQueries()
            .build()

        try {
            val q = migratedDb.questionDao().getQuestionByIdSync(55L)
            assertNotNull(q)
            assertEquals("Q5", q?.label)
            assertEquals(null, q?.marks)

            // quiz_results table remains intact even though Quiz UI is removed
            val savedQuiz = migratedDb.quizResultDao().getLatestQuizResultForSubject(1L).first()
            assertNotNull(savedQuiz)
            assertEquals(9, savedQuiz?.score)
            assertEquals(10, savedQuiz?.total)

            // Updating marks on migrated row succeeds
            migratedDb.questionDao().updateQuestionMarks(55L, 32)
            val updated = migratedDb.questionDao().getQuestionByIdSync(55L)
            assertEquals(32, updated?.marks)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun `test QuestionDao updateQuestionMarks and favourite projection include marks`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = com.example.data.repository.StudyVaultRepository(database)
        val sId = repo.insertSubject("Geography", 0xFF0F766E)
        val tId = repo.insertTopic(sId, "Atmosphere")
        val qFile = java.io.File(context.cacheDir, "q_marks_${System.nanoTime()}.webp").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val aFile = java.io.File(context.cacheDir, "a_marks_${System.nanoTime()}.webp").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        val qId = repo.insertQuestion(
            topicId = tId,
            questionImagePath = qFile.absolutePath,
            answerImagePath = aFile.absolutePath,
            label = "Q1",
            isFavourite = true,
            marks = 18,
            subjectId = sId
        )
        qFile.delete()
        aFile.delete()

        val favsInitial = repo.getFavouriteQuestionsForSubject(sId).first()
        assertEquals(1, favsInitial.size)
        assertEquals(18, favsInitial[0].marks)

        repo.updateQuestionMarks(qId, 32)
        val favsUpdated = repo.getFavouriteQuestionsForSubject(sId).first()
        assertEquals(32, favsUpdated[0].marks)

        repo.updateQuestionMarks(qId, null)
        val favsCleared = repo.getFavouriteQuestionsForSubject(sId).first()
        assertEquals(null, favsCleared[0].marks)
    }

    @Test
    fun `test TimerSettings calculation, clamping, thresholds, and persisted wall-clock countdown`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 32 marks * 1.2 min/mark = 38.4 min = 38:24
        val totalMs = com.example.data.util.TimerSettings.calculateTotalDurationMs(marks = 32, minutesPerMarkTenths = 12)
        assertEquals((38 * 60 + 24) * 1000L, totalMs)
        assertEquals("38:24", com.example.data.util.TimerSettings.formatCountdownMs(totalMs))

        // Clamping minutes per mark between 0.5 (5 tenths) and 3.0 (30 tenths)
        val low = com.example.data.util.TimerSettings.setMinutesPerMarkTenths(context, 1)
        assertEquals(5, low.minutesPerMarkTenths)
        assertEquals("0.5", low.formattedMinutesPerMark())

        val high = com.example.data.util.TimerSettings.setMinutesPerMarkTenths(context, 99)
        assertEquals(30, high.minutesPerMarkTenths)
        assertEquals("3.0", high.formattedMinutesPerMark())

        // Reset default 1.2
        val def = com.example.data.util.TimerSettings.setMinutesPerMarkTenths(context, 12)
        assertEquals(12, def.minutesPerMarkTenths)

        // Color thresholds: >=25% Teal, <25%..10% Amber, <10% Red
        assertEquals(
            com.example.data.util.TimerColorBand.TEAL,
            com.example.data.util.TimerSettings.timerColorBand(remainingMs = 2500L, totalDurationMs = 10_000L)
        )
        assertEquals(
            com.example.data.util.TimerColorBand.AMBER,
            com.example.data.util.TimerSettings.timerColorBand(remainingMs = 2499L, totalDurationMs = 10_000L)
        )
        assertEquals(
            com.example.data.util.TimerColorBand.AMBER,
            com.example.data.util.TimerSettings.timerColorBand(remainingMs = 1000L, totalDurationMs = 10_000L)
        )
        assertEquals(
            com.example.data.util.TimerColorBand.RED,
            com.example.data.util.TimerSettings.timerColorBand(remainingMs = 999L, totalDurationMs = 10_000L)
        )
        assertEquals(
            com.example.data.util.TimerColorBand.RED,
            com.example.data.util.TimerSettings.timerColorBand(remainingMs = 0L, totalDurationMs = 10_000L)
        )

        // Persisted running timer uses wall-clock endEpochMs (survives screen lock / restart)
        val baseNow = 1_700_000_000_000L
        com.example.data.util.TimerSettings.savePersistedTimer(
            context,
            com.example.data.util.PersistedQuestionTimer(
                questionId = 42L,
                marks = 15,
                totalDurationMs = 60_000L,
                endEpochMs = baseNow + 60_000L,
                status = com.example.data.util.QuestionTimerStatus.RUNNING
            )
        )
        val reloaded = com.example.data.util.TimerSettings.getPersistedTimer(context)
        assertEquals(42L, reloaded.questionId)
        assertEquals(15, reloaded.marks)
        assertEquals(
            45_000L,
            com.example.data.util.TimerSettings.computeRemainingMs(reloaded, nowMs = baseNow + 15_000L)
        )
        assertEquals(
            0L,
            com.example.data.util.TimerSettings.computeRemainingMs(reloaded, nowMs = baseNow + 70_000L)
        )
        com.example.data.util.TimerSettings.clearPersistedTimer(context)
    }

    @Test
    fun `test BackupManager zip export and import preserves QuestionEntity marks`() = runBlocking(kotlinx.coroutines.Dispatchers.IO) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = com.example.data.local.AppDatabase.getInstance(context)
        db.clearAllTables()

        val subjId = db.subjectDao().insertSubject(SubjectEntity(name = "Physics", color = 0xFF2563EB))
        val topicId = db.topicDao().insertTopic(TopicEntity(subjectId = subjId, name = "Mechanics"))
        db.questionDao().insertQuestion(
            QuestionEntity(
                subjectId = subjId,
                topicId = topicId,
                questionImagePath = null,
                answerImagePath = null,
                isFavourite = true,
                label = "Q4 Momentum",
                marks = 32
            )
        )

        val backupZip = java.io.File(context.cacheDir, "test_marks_backup_${System.nanoTime()}.zip")
        val exportResult = com.example.data.util.BackupManager.exportBackup(context, android.net.Uri.fromFile(backupZip))
        assertEquals(true, exportResult.isSuccess)

        db.clearAllTables()

        val importResult = com.example.data.util.BackupManager.importBackup(context, android.net.Uri.fromFile(backupZip))
        assertEquals(true, importResult.isSuccess)

        val restoredDb = com.example.data.local.AppDatabase.getInstance(context)
        val restoredSubjects = restoredDb.subjectDao().getAllSubjectsSync()
        assertEquals(1, restoredSubjects.size)
        val restoredQuestions = restoredDb.questionDao().getQuestionsForSubject(restoredSubjects[0].id).first()
        assertEquals(1, restoredQuestions.size)
        assertEquals("Q4 Momentum", restoredQuestions[0].label)
        assertEquals(32, restoredQuestions[0].marks)

        backupZip.delete()
        Unit
    }

    @Test
    fun `test MIGRATION_7_8 adds attempt columns and question_attempts while preserving data`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = java.io.File(context.cacheDir, "migration_v7_test_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()

        val rawDb = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `subjects` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)"
        )
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `topics` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL DEFAULT 4279203438, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_topics_subjectId` ON `topics` (`subjectId`)")
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `title` TEXT NOT NULL, `body` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, `attachmentsJson` TEXT NOT NULL DEFAULT '[]', FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_notes_subjectId` ON `notes` (`subjectId`)")
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `note_folders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_note_folders_subjectId` ON `note_folders` (`subjectId`)")
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `note_documents` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `folderId` INTEGER, `displayName` TEXT NOT NULL, `filePath` TEXT NOT NULL, `coverPath` TEXT, `pageCount` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `sha256Hash` TEXT NOT NULL DEFAULT '', `addedAt` INTEGER NOT NULL, `lastOpenedAt` INTEGER NOT NULL DEFAULT 0, `lastPage` INTEGER NOT NULL DEFAULT 0, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`folderId`) REFERENCES `note_folders`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL)"
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_note_documents_subjectId` ON `note_documents` (`subjectId`)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_note_documents_folderId` ON `note_documents` (`folderId`)")
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `questions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `topicId` INTEGER NOT NULL, `questionImagePath` TEXT, `answerImagePath` TEXT, `isFavourite` INTEGER NOT NULL, `label` TEXT, `subjectId` INTEGER NOT NULL DEFAULT 0, `marks` INTEGER, FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_questions_topicId` ON `questions` (`topicId`)")
        rawDb.execSQL(
            "CREATE TABLE IF NOT EXISTS `quiz_results` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `score` INTEGER NOT NULL, `total` INTEGER NOT NULL, `takenAt` INTEGER NOT NULL, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_quiz_results_subjectId` ON `quiz_results` (`subjectId`)")

        rawDb.execSQL("INSERT INTO subjects (id, name, color, createdAt) VALUES (1, 'Life Sciences', 4279203438, 100)")
        rawDb.execSQL("INSERT INTO topics (id, subjectId, name, color) VALUES (10, 1, 'Topic 2', 4279203438)")
        rawDb.execSQL("INSERT INTO questions (id, topicId, questionImagePath, answerImagePath, isFavourite, label, subjectId, marks) VALUES (88, 10, '/q.webp', '/a.webp', 1, 'Q1', 1, 32)")
        rawDb.execSQL("INSERT INTO quiz_results (id, subjectId, score, total, takenAt) VALUES (3, 1, 7, 10, 9000)")
        rawDb.version = 7
        rawDb.close()

        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9, AppDatabase.MIGRATION_9_10, AppDatabase.MIGRATION_10_11, AppDatabase.MIGRATION_11_12)
            .allowMainThreadQueries()
            .build()

        try {
            val q = migratedDb.questionDao().getQuestionByIdSync(88L)
            assertNotNull(q)
            assertEquals("Q1", q?.label)
            assertEquals(32, q?.marks)
            assertEquals(null, q?.timeTakenSeconds)
            assertEquals(null, q?.lastAttemptAt)

            val savedQuiz = migratedDb.quizResultDao().getLatestQuizResultForSubject(1L).first()
            assertNotNull(savedQuiz)
            assertEquals(7, savedQuiz?.score)

            val repo = com.example.data.repository.StudyVaultRepository(migratedDb)
            repo.recordQuestionAttempt(
                questionId = 88L,
                timeTakenSeconds = 1270, // 21:10
                targetSeconds = 2304,    // 38:24
                marks = 32
            )

            val updatedQ = migratedDb.questionDao().getQuestionByIdSync(88L)
            assertEquals(1270, updatedQ?.timeTakenSeconds)
            assertNotNull(updatedQ?.lastAttemptAt)

            val attempts = repo.getAttemptsForQuestion(88L).first()
            assertEquals(1, attempts.size)
            assertEquals(1270, attempts[0].timeTakenSeconds)
            assertEquals(2304, attempts[0].targetSeconds)
            assertEquals(32, attempts[0].marks)

            val favs = repo.getFavouriteQuestionsForSubject(1L).first()
            assertEquals(1, favs.size)
            assertEquals(1270, favs[0].timeTakenSeconds)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun `test TimerSettings Done early, Overtime counting, completion summary formatting, and scroll memory`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Finishing early: 21:10 (1270s) of 38:24 (2304s) => 17:14 (1034s) to spare
        val baseNow = 1_700_000_000_000L
        val targetMs = 2304_000L
        val elapsedSec = 1270
        val remainingMs = targetMs - (elapsedSec * 1000L)
        val runningState = com.example.data.util.PersistedQuestionTimer(
            questionId = 99L,
            marks = 32,
            totalDurationMs = targetMs,
            endEpochMs = baseNow + remainingMs,
            status = com.example.data.util.QuestionTimerStatus.RUNNING
        )
        val earlySummary = com.example.data.util.TimerSettings.computeCompletionSummary(runningState, nowMs = baseNow)
        assertEquals(1270, earlySummary.elapsedSeconds)
        assertEquals(2304, earlySummary.targetSeconds)
        assertEquals(1034, earlySummary.deltaSeconds)
        assertEquals(false, earlySummary.isOvertime)
        assertEquals("21:10", com.example.data.util.TimerSettings.formatSecondsMmSs(earlySummary.elapsedSeconds))
        assertEquals("38:24", com.example.data.util.TimerSettings.formatSecondsMmSs(earlySummary.targetSeconds))
        assertEquals("17:14", com.example.data.util.TimerSettings.formatSecondsMmSs(earlySummary.deltaSeconds))

        // 2. Overtime counting: 3:20 (200s) over target 38:24 => 41:44 elapsed, over by 03:20
        val overtimeState = com.example.data.util.PersistedQuestionTimer(
            questionId = 99L,
            marks = 32,
            totalDurationMs = targetMs,
            endEpochMs = baseNow - 200_000L,
            status = com.example.data.util.QuestionTimerStatus.OVERTIME,
            isOvertime = true
        )
        assertEquals(200_000L, com.example.data.util.TimerSettings.computeOvertimeMs(overtimeState, nowMs = baseNow))
        assertEquals("03:20", com.example.data.util.TimerSettings.formatOvertimeMs(200_000L))
        val overSummary = com.example.data.util.TimerSettings.computeCompletionSummary(overtimeState, nowMs = baseNow)
        assertEquals(2304 + 200, overSummary.elapsedSeconds)
        assertEquals(200, overSummary.deltaSeconds)
        assertEquals(true, overSummary.isOvertime)

        // 3. Scroll Y persistence per question
        com.example.data.util.TimerSettings.setQuestionScrollY(context, 501L, 1420)
        assertEquals(1420, com.example.data.util.TimerSettings.getQuestionScrollY(context, 501L))
        assertEquals(0, com.example.data.util.TimerSettings.getQuestionScrollY(context, 9999L))
    }

    @Test
    fun `test BackupManager zip export and import preserves QuestionEntity timeTakenSeconds and question_attempts`() = runBlocking(kotlinx.coroutines.Dispatchers.IO) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = com.example.data.local.AppDatabase.getInstance(context)
        db.clearAllTables()

        val repo = com.example.data.repository.StudyVaultRepository(db)
        val subjId = repo.insertSubject("Biology", 0xFF0F766E)
        val topicId = repo.insertTopic(subjId, "Genetics")
        val qId = repo.insertQuestion(
            topicId = topicId,
            questionImagePath = null,
            answerImagePath = null,
            label = "Q5",
            marks = 20,
            subjectId = subjId
        )
        repo.recordQuestionAttempt(questionId = qId, timeTakenSeconds = 900, targetSeconds = 1440, marks = 20)

        val backupZip = java.io.File(context.cacheDir, "test_attempts_backup_${System.nanoTime()}.zip")
        val exportResult = com.example.data.util.BackupManager.exportBackup(context, android.net.Uri.fromFile(backupZip))
        assertEquals(true, exportResult.isSuccess)

        db.clearAllTables()

        val importResult = com.example.data.util.BackupManager.importBackup(context, android.net.Uri.fromFile(backupZip))
        assertEquals(true, importResult.isSuccess)

        val restoredDb = com.example.data.local.AppDatabase.getInstance(context)
        val restoredSubjects = restoredDb.subjectDao().getAllSubjectsSync()
        assertEquals(1, restoredSubjects.size)
        val restoredQuestions = restoredDb.questionDao().getQuestionsForSubject(restoredSubjects[0].id).first()
        assertEquals(1, restoredQuestions.size)
        assertEquals(900, restoredQuestions[0].timeTakenSeconds)
        val restoredAttempts = restoredDb.questionAttemptDao().getAttemptsForQuestionSync(restoredQuestions[0].id)
        assertEquals(1, restoredAttempts.size)
        assertEquals(900, restoredAttempts[0].timeTakenSeconds)
        assertEquals(1440, restoredAttempts[0].targetSeconds)

        backupZip.delete()
        Unit
    }

    @Test
    fun `test MIGRATION_8_9 adds deletedAt columns and preserves existing rows`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = java.io.File(context.cacheDir, "migration_v8_test_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()

        val rawDb = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `subjects` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `topics` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL DEFAULT 4279203438, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_topics_subjectId` ON `topics` (`subjectId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `title` TEXT NOT NULL, `body` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, `attachmentsJson` TEXT NOT NULL DEFAULT '[]', FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_notes_subjectId` ON `notes` (`subjectId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `note_folders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_note_folders_subjectId` ON `note_folders` (`subjectId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `note_documents` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `folderId` INTEGER, `displayName` TEXT NOT NULL, `filePath` TEXT NOT NULL, `coverPath` TEXT, `pageCount` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `sha256Hash` TEXT NOT NULL DEFAULT '', `addedAt` INTEGER NOT NULL, `lastOpenedAt` INTEGER NOT NULL DEFAULT 0, `lastPage` INTEGER NOT NULL DEFAULT 0, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`folderId`) REFERENCES `note_folders`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_note_documents_subjectId` ON `note_documents` (`subjectId`)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_note_documents_folderId` ON `note_documents` (`folderId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `questions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `topicId` INTEGER NOT NULL, `questionImagePath` TEXT, `answerImagePath` TEXT, `isFavourite` INTEGER NOT NULL, `label` TEXT, `subjectId` INTEGER NOT NULL DEFAULT 0, `marks` INTEGER, `timeTakenSeconds` INTEGER, `lastAttemptAt` INTEGER, FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_questions_topicId` ON `questions` (`topicId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `question_attempts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `questionId` INTEGER NOT NULL, `timeTakenSeconds` INTEGER NOT NULL, `targetSeconds` INTEGER, `marks` INTEGER, `completedAt` INTEGER NOT NULL, FOREIGN KEY(`questionId`) REFERENCES `questions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_question_attempts_questionId` ON `question_attempts` (`questionId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `quiz_results` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `score` INTEGER NOT NULL, `total` INTEGER NOT NULL, `takenAt` INTEGER NOT NULL, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_quiz_results_subjectId` ON `quiz_results` (`subjectId`)")

        rawDb.execSQL("INSERT INTO subjects (id, name, color, createdAt) VALUES (1, 'History', 4279203438, 100)")
        rawDb.execSQL("INSERT INTO topics (id, subjectId, name, color) VALUES (10, 1, 'Cold War', 4279203438)")
        rawDb.execSQL("INSERT INTO questions (id, topicId, questionImagePath, answerImagePath, isFavourite, label, subjectId, marks) VALUES (21, 10, '/q.webp', '/a.webp', 1, 'Q1', 1, 20)")
        rawDb.execSQL("INSERT INTO notes (id, subjectId, title, body, updatedAt) VALUES (31, 1, 'Timeline', '1945-1991', 500)")
        rawDb.execSQL("INSERT INTO note_folders (id, subjectId, name, createdAt) VALUES (41, 1, 'Readings', 600)")
        rawDb.execSQL("INSERT INTO note_documents (id, subjectId, folderId, displayName, filePath, coverPath, pageCount, sizeBytes, sha256Hash, addedAt) VALUES (51, 1, 41, 'Doc.pdf', '/doc.pdf', null, 5, 100, 'h1', 700)")
        rawDb.version = 8
        rawDb.close()

        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(AppDatabase.MIGRATION_8_9, AppDatabase.MIGRATION_9_10, AppDatabase.MIGRATION_10_11, AppDatabase.MIGRATION_11_12)
            .allowMainThreadQueries()
            .build()
        try {
            val s = migratedDb.subjectDao().getAllSubjects().first()
            assertEquals(1, s.size)
            assertEquals(null, s[0].deletedAt)
            val t = migratedDb.topicDao().getTopicsForSubject(1L).first()
            assertEquals(1, t.size)
            assertEquals(null, t[0].deletedAt)
            val q = migratedDb.questionDao().getQuestionByIdSync(21L)!!
            assertEquals(null, q.deletedAt)
            assertEquals(20, q.marks)
            assertEquals(1, migratedDb.noteDao().getNotesForSubject(1L).first().size)
            assertEquals(1, migratedDb.noteFolderDao().getFoldersForSubject(1L).first().size)
            assertEquals(1, migratedDb.noteDocumentDao().getDocumentsForSubject(1L).first().size)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun `test DbSafetyManager backs up database before migration and keeps only last 3 bak copies`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val safetyDir = com.example.data.util.DbSafetyManager.getSafetyDir(context)
        safetyDir.listFiles()?.forEach { it.delete() }

        val tempDb = java.io.File(context.cacheDir, "safety_source_v8.db")
        val rawDb = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(tempDb, null)
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS sample (id INTEGER PRIMARY KEY)")
        rawDb.version = 8
        rawDb.close()

        // Seed 3 older snapshots first with staggered timestamps
        for (v in 4..6) {
            val f = java.io.File(safetyDir, "db-before-v$v.bak").apply { writeBytes(ByteArray(128)) }
            f.setLastModified(1_000L * v)
        }

        val createdBak = com.example.data.util.DbSafetyManager.backupDatabaseBeforeMigrationIfNeeded(
            context = context,
            targetVersion = 9,
            dbFile = tempDb
        )
        assertNotNull(createdBak)
        assertEquals("db-before-v8.bak", createdBak!!.name)
        assertEquals(8, com.example.data.util.DbSafetyManager.readSqliteUserVersion(createdBak))

        val remaining = com.example.data.util.DbSafetyManager.listDatabaseSafetyBackups(context)
        assertEquals(3, remaining.size)
        assertEquals(true, remaining.any { it.name == "db-before-v8.bak" })
        assertEquals(false, remaining.any { it.name == "db-before-v4.bak" })

        tempDb.delete()
        safetyDir.listFiles()?.forEach { it.delete() }
    }

    @Test
    fun `test Trash soft-delete, topic and subject cascades, restore, and permanent file cleanup`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = com.example.data.repository.StudyVaultRepository(database)
        val vaultDir = com.example.data.util.StorageManager.getVaultDir(context)
        val qFile = java.io.File(vaultDir, "trash_q_${System.nanoTime()}.webp").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val aFile = java.io.File(vaultDir, "trash_a_${System.nanoTime()}.webp").apply { writeBytes(byteArrayOf(4, 5, 6)) }

        val sId = repo.insertSubject("Economics", com.example.ui.theme.SubjectColorPalette[0])
        val tId = repo.insertTopic(sId, "Macroeconomics")
        val qId = repo.insertQuestion(
            topicId = tId,
            questionImagePath = qFile.absolutePath,
            answerImagePath = aFile.absolutePath,
            label = "Q1 GDP",
            subjectId = sId
        )

        val topicImpact = repo.getTopicDeleteImpact(tId)
        assertEquals(1, topicImpact.questionCount)
        assertEquals(1, topicImpact.memoCount)

        // Delete topic -> moves topic + question to Trash, keeps files on disk
        repo.deleteTopicById(tId)
        assertEquals(0, repo.getTopicsForSubject(sId).first().size)
        assertEquals(0, repo.getQuestionsForTopic(tId).first().size)
        assertEquals(true, qFile.exists())
        assertEquals(true, aFile.exists())

        // Quarantine scan MUST NOT quarantine files referenced by Trash items!
        com.example.data.util.StorageManager.quarantineUnlinkedFilesToRecovered(context, database)
        assertEquals(
            false,
            com.example.data.util.StorageManager.listRecoveredFiles(context).any { it.name.contains("trash_q_") }
        )
        assertEquals(true, qFile.exists())

        // Restoring topic restores its questions too
        repo.restoreTopic(tId)
        assertEquals(1, repo.getTopicsForSubject(sId).first().size)
        assertEquals(1, repo.getQuestionsForTopic(tId).first().size)

        // Delete subject -> cascades to topic and question; emptyTrash deletes unreferenced files
        val subjectObj = database.subjectDao().getSubjectByIdSync(sId)!!
        val subjectImpact = repo.getSubjectDeleteImpact(sId)
        assertEquals(1, subjectImpact.topicCount)
        assertEquals(1, subjectImpact.questionCount)
        assertEquals(1, subjectImpact.memoCount)

        repo.deleteSubject(subjectObj)
        assertEquals(0, repo.allSubjects.first().size)
        assertEquals(true, qFile.exists())

        repo.emptyTrash(context)
        assertEquals(false, qFile.exists())
        assertEquals(false, aFile.exists())
        assertEquals(null, database.questionDao().getQuestionByIdSync(qId))
        Unit
    }

    @Test
    fun `test replaceQuestionCrop moves previous unreferenced file to recovered instead of deleting`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = com.example.data.repository.StudyVaultRepository(database)
        val vaultDir = com.example.data.util.StorageManager.getVaultDir(context)
        com.example.data.util.StorageManager.deleteAllRecoveredFiles(context)

        val oldFile = java.io.File(vaultDir, "old_crop_${System.nanoTime()}.webp").apply { writeBytes(byteArrayOf(7, 8, 9)) }
        val newFile = java.io.File(vaultDir, "new_crop_${System.nanoTime()}.webp").apply { writeBytes(byteArrayOf(10, 11, 12)) }

        val sId = repo.insertSubject("Biology", com.example.ui.theme.SubjectColorPalette[0])
        val tId = repo.insertTopic(sId, "Enzymes")
        val qId = repo.insertQuestion(tId, oldFile.absolutePath, null, "Q1", subjectId = sId)

        repo.replaceQuestionCrop(context, qId, newFile.absolutePath)

        val updated = database.questionDao().getQuestionByIdSync(qId)!!
        assertEquals(newFile.absolutePath, updated.questionImagePath)
        assertEquals(true, newFile.exists())
        assertEquals(false, oldFile.exists())
        assertEquals(
            true,
            com.example.data.util.StorageManager.listRecoveredFiles(context).any { it.name.contains("old_crop_") }
        )

        newFile.delete()
        com.example.data.util.StorageManager.deleteAllRecoveredFiles(context)
        Unit
    }

    @Test
    fun `test BackupManager rejects invalid zip without touching DB and creates safety copy before valid restore`() = runBlocking(kotlinx.coroutines.Dispatchers.IO) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val safetyDir = com.example.data.util.DbSafetyManager.getSafetyDir(context)
        safetyDir.listFiles { f -> f.name.startsWith("before_restore_") }?.forEach { it.delete() }

        val db = com.example.data.local.AppDatabase.getInstance(context)
        db.clearAllTables()
        db.subjectDao().insertSubject(SubjectEntity(name = "Existing Safe Subject", color = 0xFF0F766E))

        // Invalid zip missing database/study_vault.db must fail and leave existing data intact
        val badZip = java.io.File(context.cacheDir, "bad_backup_${System.nanoTime()}.zip")
        java.util.zip.ZipOutputStream(java.io.FileOutputStream(badZip)).use { zos ->
            zos.putNextEntry(java.util.zip.ZipEntry("random/hello.txt"))
            zos.write("not a studyvault backup".toByteArray())
            zos.closeEntry()
        }

        val inspectErr = com.example.data.util.BackupManager.inspectBackupArchive(context, android.net.Uri.fromFile(badZip))
        assertEquals(true, inspectErr.isFailure)

        val importErr = com.example.data.util.BackupManager.importBackup(context, android.net.Uri.fromFile(badZip))
        assertEquals(true, importErr.isFailure)
        assertEquals("Existing Safe Subject", db.subjectDao().getAllSubjectsSync().single().name)

        // Valid backup restore must save a before_restore_*.zip safety copy
        val goodZip = java.io.File(context.cacheDir, "good_backup_${System.nanoTime()}.zip")
        assertEquals(true, com.example.data.util.BackupManager.exportBackup(context, android.net.Uri.fromFile(goodZip)).isSuccess)
        assertEquals(true, com.example.data.util.BackupManager.inspectBackupArchive(context, android.net.Uri.fromFile(goodZip)).isSuccess)
        assertEquals(true, com.example.data.util.BackupManager.importBackup(context, android.net.Uri.fromFile(goodZip)).isSuccess)

        val safetyCopies = safetyDir.listFiles { f -> f.isFile && f.name.startsWith("before_restore_") && f.name.endsWith(".zip") }
        assertNotNull(safetyCopies)
        assertEquals(true, safetyCopies!!.isNotEmpty())

        badZip.delete()
        goodZip.delete()
        safetyCopies.forEach { it.delete() }
        Unit
    }

    @Test
    fun `test BackupPreferences triggers auto-backup after 7 days or 10 questions and 14-day reminder`() {
        val now = 2_000_000_000_000L
        val eightDaysMs = 8L * 24L * 60L * 60L * 1000L
        val fifteenDaysMs = 15L * 24L * 60L * 60L * 1000L

        // Disabled auto-backup never due
        val disabled = com.example.data.util.BackupPrefsState(
            autoBackupEnabled = false,
            folderUri = "content://tree/123",
            lastBackupAt = now - eightDaysMs,
            questionsAddedSinceBackup = 25
        )
        assertEquals(false, com.example.data.util.BackupPreferences.isAutoBackupDue(disabled, now))

        // Due by 7 days elapsed
        val dueByTime = disabled.copy(autoBackupEnabled = true, questionsAddedSinceBackup = 1)
        assertEquals(true, com.example.data.util.BackupPreferences.isAutoBackupDue(dueByTime, now))

        // Due by 10 questions added
        val dueByQuestions = disabled.copy(
            autoBackupEnabled = true,
            lastBackupAt = now - 60_000L,
            questionsAddedSinceBackup = 10
        )
        assertEquals(true, com.example.data.util.BackupPreferences.isAutoBackupDue(dueByQuestions, now))

        // 14-day gentle reminder shows when no backup exists after 14 days of data
        val noBackupOld = com.example.data.util.BackupPrefsState(
            firstDataCreatedAt = now - fifteenDaysMs,
            lastBackupAt = 0L
        )
        assertEquals(true, com.example.data.util.BackupPreferences.shouldShowFourteenDayReminder(noBackupOld, hasAnyData = true, now = now))

        // Dismissed reminder stays hidden temporarily
        val dismissedRecently = noBackupOld.copy(reminderDismissedAt = now - 1000L)
        assertEquals(false, com.example.data.util.BackupPreferences.shouldShowFourteenDayReminder(dismissedRecently, hasAnyData = true, now = now))
    }

    @Test
    fun `test MIGRATION_9_10 adds lastPractisedAt and questionHash while preserving rows`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = java.io.File(context.cacheDir, "migration_v9_test_${System.nanoTime()}.db")
        if (dbFile.exists()) dbFile.delete()

        val rawDb = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `subjects` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `deletedAt` INTEGER)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `topics` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL DEFAULT 4279203438, `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_topics_subjectId` ON `topics` (`subjectId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `title` TEXT NOT NULL, `body` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, `attachmentsJson` TEXT NOT NULL DEFAULT '[]', `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_notes_subjectId` ON `notes` (`subjectId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `note_folders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_note_folders_subjectId` ON `note_folders` (`subjectId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `note_documents` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `folderId` INTEGER, `displayName` TEXT NOT NULL, `filePath` TEXT NOT NULL, `coverPath` TEXT, `pageCount` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `sha256Hash` TEXT NOT NULL DEFAULT '', `addedAt` INTEGER NOT NULL, `lastOpenedAt` INTEGER NOT NULL DEFAULT 0, `lastPage` INTEGER NOT NULL DEFAULT 0, `deletedAt` INTEGER, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`folderId`) REFERENCES `note_folders`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_note_documents_subjectId` ON `note_documents` (`subjectId`)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_note_documents_folderId` ON `note_documents` (`folderId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `questions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `topicId` INTEGER NOT NULL, `questionImagePath` TEXT, `answerImagePath` TEXT, `isFavourite` INTEGER NOT NULL, `label` TEXT, `subjectId` INTEGER NOT NULL DEFAULT 0, `marks` INTEGER, `timeTakenSeconds` INTEGER, `lastAttemptAt` INTEGER, `deletedAt` INTEGER, FOREIGN KEY(`topicId`) REFERENCES `topics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_questions_topicId` ON `questions` (`topicId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `question_attempts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `questionId` INTEGER NOT NULL, `timeTakenSeconds` INTEGER NOT NULL, `targetSeconds` INTEGER, `marks` INTEGER, `completedAt` INTEGER NOT NULL, FOREIGN KEY(`questionId`) REFERENCES `questions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_question_attempts_questionId` ON `question_attempts` (`questionId`)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `quiz_results` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `subjectId` INTEGER NOT NULL, `score` INTEGER NOT NULL, `total` INTEGER NOT NULL, `takenAt` INTEGER NOT NULL, FOREIGN KEY(`subjectId`) REFERENCES `subjects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_quiz_results_subjectId` ON `quiz_results` (`subjectId`)")

        rawDb.execSQL("INSERT INTO subjects (id, name, color, createdAt) VALUES (1, 'Chemistry', 4279203438, 100)")
        rawDb.execSQL("INSERT INTO topics (id, subjectId, name, color) VALUES (10, 1, 'Acids', 4279203438)")
        rawDb.execSQL("INSERT INTO questions (id, topicId, questionImagePath, answerImagePath, isFavourite, label, subjectId, marks) VALUES (77, 10, '/q.webp', NULL, 0, 'Q3', 1, 15)")
        rawDb.version = 9
        rawDb.close()

        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(AppDatabase.MIGRATION_9_10, AppDatabase.MIGRATION_10_11, AppDatabase.MIGRATION_11_12)
            .allowMainThreadQueries()
            .build()
        try {
            val s = migratedDb.subjectDao().getSubjectByIdSync(1L)!!
            assertEquals(null, s.lastPractisedAt)
            val q = migratedDb.questionDao().getQuestionByIdSync(77L)!!
            assertEquals("Q3", q.label)
            assertEquals(null, q.questionHash)
            assertEquals(null, q.answerImagePath)

            val repo = com.example.data.repository.StudyVaultRepository(migratedDb)
            repo.markQuestionPractised(1L)
            assertNotNull(migratedDb.subjectDao().getSubjectByIdSync(1L)!!.lastPractisedAt)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun `test onboarding pref, lastOpenedQuestionId, and formatLastPractisedAgo`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        com.example.data.util.TimerSettings.setWelcomeOnboardingCompleted(context, false)
        assertEquals(false, com.example.data.util.TimerSettings.hasCompletedWelcomeOnboarding(context))
        com.example.data.util.TimerSettings.setWelcomeOnboardingCompleted(context, true)
        assertEquals(true, com.example.data.util.TimerSettings.hasCompletedWelcomeOnboarding(context))

        com.example.data.util.TimerSettings.setLastOpenedQuestionId(context, 42L)
        assertEquals(42L, com.example.data.util.TimerSettings.getLastOpenedQuestionId(context))

        val now = 1_700_000_000_000L
        assertEquals(null, com.example.data.util.TimerSettings.formatLastPractisedAgo(null, now))
        assertEquals("Last practised: Today", com.example.data.util.TimerSettings.formatLastPractisedAgo(now - 30_000L, now))
        assertEquals("Last practised: 1 day ago", com.example.data.util.TimerSettings.formatLastPractisedAgo(now - 25L * 3600L * 1000L, now))
        assertEquals("Last practised: 4 days ago", com.example.data.util.TimerSettings.formatLastPractisedAgo(now - 4L * 24L * 3600L * 1000L, now))
    }

    @Test
    fun `test ImportSessionManager saves durable files, resumes, expires after 14 days, and discards cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        com.example.data.util.ImportSessionManager.discardSession(context)

        val tempSource = java.io.File(context.cacheDir, "temp_paper_${System.nanoTime()}.pdf").apply {
            writeBytes("%PDF-1.4 sample paper bytes".toByteArray())
        }
        val sessionId = "sess_${System.nanoTime()}"
        val durablePaths = com.example.data.util.ImportSessionManager.copyFilesIntoSession(
            context = context,
            sessionId = sessionId,
            sourcePaths = listOf(tempSource.absolutePath),
            rolePrefix = "paper"
        )
        assertEquals(1, durablePaths.size)
        val durableFile = java.io.File(durablePaths.first())
        assertEquals(true, durableFile.exists())
        // Deleting Android cache copy must NOT break the durable session copy
        tempSource.delete()
        assertEquals(true, durableFile.exists())

        val now = 2_000_000_000_000L
        com.example.data.util.ImportSessionManager.saveSession(
            context = context,
            session = com.example.data.util.SavedImportSession(
                sessionId = sessionId,
                subjectId = 3L,
                topicId = 9L,
                hasConfirmedDestination = true,
                paperPaths = durablePaths,
                paperIsPdf = true,
                labelInput = "Q5",
                selectedMarks = 24,
                updatedAt = now
            )
        )

        val resumed = com.example.data.util.ImportSessionManager.getActiveSession(context, nowMs = now + 60_000L)
        assertNotNull(resumed)
        assertEquals("Q5", resumed!!.labelInput)
        assertEquals(24, resumed.selectedMarks)
        assertEquals(durablePaths, resumed.paperPaths)

        // Past 14 days -> expired and cleaned up automatically
        val expiredNow = now + com.example.data.util.ImportSessionManager.SESSION_EXPIRY_MS + 1000L
        assertEquals(null, com.example.data.util.ImportSessionManager.getActiveSession(context, nowMs = expiredNow))
        assertEquals(false, durableFile.exists())
    }

    @Test
    fun `test findDuplicateQuestionInTopic matches same hash in topic only`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = com.example.data.repository.StudyVaultRepository(database)
        val vaultDir = com.example.data.util.StorageManager.getVaultDir(context)

        val bmp = android.graphics.Bitmap.createBitmap(120, 120, android.graphics.Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.WHITE)
        val canvas = android.graphics.Canvas(bmp)
        val paint = android.graphics.Paint().apply { color = android.graphics.Color.BLACK }
        canvas.drawRect(20f, 20f, 100f, 100f, paint)
        val qFile = java.io.File(vaultDir, "dup_test_${System.nanoTime()}.webp")
        java.io.FileOutputStream(qFile).use { out ->
            @Suppress("DEPRECATION")
            bmp.compress(android.graphics.Bitmap.CompressFormat.WEBP, 85, out)
        }
        bmp.recycle()
        val expectedHash = com.example.data.util.ImageProcessingUtils.computeFileSha256(qFile.absolutePath)!!

        val sId = repo.insertSubject("Physics", 0xFF2563EB)
        val t1 = repo.insertTopic(sId, "Waves")
        val t2 = repo.insertTopic(sId, "Optics")
        repo.insertQuestion(
            topicId = t1,
            questionImagePath = qFile.absolutePath,
            answerImagePath = null,
            label = "Q5 Wave Speed",
            subjectId = sId
        )

        val dupInWaves = repo.findDuplicateQuestionInTopic(t1, expectedHash)
        assertNotNull(dupInWaves)
        assertEquals("Q5 Wave Speed", dupInWaves!!.label)

        // Different topic inside same subject does NOT report a duplicate in Optics
        assertEquals(null, repo.findDuplicateQuestionInTopic(t2, expectedHash))

        qFile.delete()
        Unit
    }

    @Test
    fun `test trimSavedQuestion moves untrimmed original to Trash and undoQuestionTrim restores it`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = com.example.data.repository.StudyVaultRepository(database)
        val vaultDir = com.example.data.util.StorageManager.getVaultDir(context)

        val bmp = android.graphics.Bitmap.createBitmap(200, 400, android.graphics.Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.WHITE)
        val canvas = android.graphics.Canvas(bmp)
        val paint = android.graphics.Paint().apply { color = android.graphics.Color.BLACK }
        canvas.drawRect(20f, 80f, 180f, 320f, paint)
        val originalFile = java.io.File(vaultDir, "trim_orig_${System.nanoTime()}.webp")
        java.io.FileOutputStream(originalFile).use { out ->
            @Suppress("DEPRECATION")
            bmp.compress(android.graphics.Bitmap.CompressFormat.WEBP, 85, out)
        }
        bmp.recycle()

        val sId = repo.insertSubject("Biology", 0xFF0F766E)
        val tId = repo.insertTopic(sId, "Genetics")
        val qId = repo.insertQuestion(
            topicId = tId,
            questionImagePath = originalFile.absolutePath,
            answerImagePath = null,
            label = "Q2 DNA",
            subjectId = sId
        )

        val trimResult = repo.trimSavedQuestion(context, qId, topTrimFraction = 0.2f, bottomTrimFraction = 0.8f)
        assertEquals(true, trimResult.isSuccess)
        val undoState = trimResult.getOrThrow()

        // Active question points to new trimmed file; untrimmed original moved to Trash
        val activeAfterTrim = database.questionDao().getQuestionByIdSync(qId)!!
        assertEquals(undoState.trimmedPath, activeAfterTrim.questionImagePath)
        assertEquals(true, java.io.File(undoState.trimmedPath).exists())
        assertEquals(true, originalFile.exists())

        val trashRow = database.questionDao().getQuestionByIdIncludingTrashSync(undoState.backupTrashRowId)!!
        assertNotNull(trashRow.deletedAt)
        assertEquals(originalFile.absolutePath, trashRow.questionImagePath)

        // Quarantine scan MUST keep the Trash original intact
        com.example.data.util.StorageManager.quarantineUnlinkedFilesToRecovered(context, database)
        assertEquals(true, originalFile.exists())

        // Undo restores the original image path onto the active question without deleting files
        val undoResult = repo.undoQuestionTrim(undoState)
        assertEquals(true, undoResult.isSuccess)
        val activeAfterUndo = database.questionDao().getQuestionByIdSync(qId)!!
        assertEquals(originalFile.absolutePath, activeAfterUndo.questionImagePath)
        assertEquals(true, originalFile.exists())

        java.io.File(undoState.trimmedPath).delete()
        originalFile.delete()
        Unit
    }

    @Test
    fun `test PageStitcher computePageRangeIndices builds forward and reverse inclusive ranges`() {
        assertEquals(listOf(3, 4, 5, 6), com.example.data.util.PageStitcher.computePageRangeIndices(3, 6, 20))
        assertEquals(listOf(2, 3, 4), com.example.data.util.PageStitcher.computePageRangeIndices(4, 2, 20))
        assertEquals(listOf(0, 1, 2), com.example.data.util.PageStitcher.computePageRangeIndices(-5, 2, 10))
        assertEquals(emptyList<Int>(), com.example.data.util.PageStitcher.computePageRangeIndices(0, 2, 0))
    }
}
