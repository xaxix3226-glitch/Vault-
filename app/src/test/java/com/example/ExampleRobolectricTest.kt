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
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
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
}
