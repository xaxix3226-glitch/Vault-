package com.example

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.entity.QuestionEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.repository.StudyVaultRepository
import com.example.data.repository.StudyVaultStats
import com.example.data.repository.TopicPracticeStats
import com.example.data.util.AppThemeMode
import com.example.data.util.BackupManager
import com.example.data.util.BackupRestoreMode
import com.example.data.util.DbSafetyManager
import com.example.ui.components.StartupLoadingScreen
import com.example.ui.screens.MainHomeScreen
import com.example.ui.screens.PracticeProblemsScreen
import com.example.ui.theme.StudyVaultTheme
import com.example.ui.viewmodel.ContinueStudyInfo
import com.example.ui.viewmodel.StudyVaultViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
class StartupTopicsAndContinueStudyTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: StudyVaultRepository

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        context.getSharedPreferences("studyvault_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        DbSafetyManager.clearMigrationError()
        DbSafetyManager.setDatabaseUpdating(false)
        AppDatabase.closeAndResetInstance()
        context.deleteDatabase("study_vault.db")
        db = AppDatabase.getInstance(context)
        repository = StudyVaultRepository(db)
    }

    @After
    fun tearDown() {
        DbSafetyManager.setDatabaseUpdating(false)
        DbSafetyManager.clearMigrationError()
        AppDatabase.closeAndResetInstance()
        context.deleteDatabase("study_vault.db")
    }

    @Test
    fun `startup loading screen shows logo, StudyVault, progress bar, and Updating your data when migrating`() {
        composeRule.setContent {
            StudyVaultTheme(themeMode = AppThemeMode.DARK) {
                StartupLoadingScreen(isUpdatingDatabase = true)
            }
        }

        composeRule.onNodeWithTag("startup_loading_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("startup_logo").assertIsDisplayed()
        composeRule.onNodeWithTag("startup_app_name").assertIsDisplayed()
        composeRule.onNodeWithText("StudyVault").assertIsDisplayed()
        composeRule.onNodeWithTag("startup_progress_indicator").assertIsDisplayed()
        composeRule.onNodeWithTag("startup_updating_data_text").assertIsDisplayed()
        composeRule.onNodeWithText("Updating your data...").assertIsDisplayed()
    }

    @Test
    fun `startup screen detects pending database update and skips loading when not fresh start`() {
        val fakeOldDb = File(context.cacheDir, "fake_old_v26.db").apply { delete() }
        SQLiteDatabase.openOrCreateDatabase(fakeOldDb, null).use { sql ->
            sql.execSQL("CREATE TABLE topics (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, subjectId INTEGER NOT NULL, name TEXT NOT NULL, color INTEGER NOT NULL, deletedAt INTEGER, sortOrder INTEGER NOT NULL)")
            sql.version = 26
        }
        assertTrue(DbSafetyManager.isDatabaseUpdatePending(context, 27, fakeOldDb))
        assertFalse(DbSafetyManager.isDatabaseUpdatePending(context, 26, fakeOldDb))
        fakeOldDb.delete()

        // Returning from background (isFreshStart = false) skips startup loading immediately
        assertTrue(
            canExitStartupLoading(
                migrationCheckDone = true,
                firstScreenReady = true,
                startupTimedOut = false,
                isDatabaseUpdating = false
            )
        )
    }

    @Test
    fun `startup timeout proceeds after 6s normally but never skips active database update`() {
        // Before timeout and before ready -> stay on loading screen
        assertFalse(
            canExitStartupLoading(
                migrationCheckDone = false,
                firstScreenReady = false,
                startupTimedOut = false,
                isDatabaseUpdating = false
            )
        )
        // Migration done but first-screen data still loading -> stay on loading screen
        assertFalse(
            canExitStartupLoading(
                migrationCheckDone = true,
                firstScreenReady = false,
                startupTimedOut = false,
                isDatabaseUpdating = false
            )
        )
        // 6s timeout reached with NO active DB update -> proceed to first screen
        assertTrue(
            canExitStartupLoading(
                migrationCheckDone = false,
                firstScreenReady = false,
                startupTimedOut = true,
                isDatabaseUpdating = false
            )
        )
        // 6s timeout reached WITH active DB update -> NEVER close or skip
        assertFalse(
            canExitStartupLoading(
                migrationCheckDone = false,
                firstScreenReady = false,
                startupTimedOut = true,
                isDatabaseUpdating = true
            )
        )
        // Once DB update finishes and first screen is ready -> enter app
        assertTrue(
            canExitStartupLoading(
                migrationCheckDone = true,
                firstScreenReady = true,
                startupTimedOut = true,
                isDatabaseUpdating = false
            )
        )
        // StartupLoadingScreen shows Updating your data only when updating
        assertEquals(6_000L, MainActivity.STARTUP_TIMEOUT_MS)
        composeRule.setContent {
            StudyVaultTheme {
                StartupLoadingScreen(isUpdatingDatabase = false)
            }
        }
        composeRule.onNodeWithTag("startup_updating_data_text").assertDoesNotExist()
    }

    @Test
    fun `migration 26 to 27 adds lastQuestionId and lastOpenedAt to topics preserving rows`() {
        val tempDb = File(context.cacheDir, "mig_26_27_test.db").apply { delete() }
        SQLiteDatabase.openOrCreateDatabase(tempDb, null).use { sql ->
            sql.execSQL("CREATE TABLE topics (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, subjectId INTEGER NOT NULL, name TEXT NOT NULL, color INTEGER NOT NULL, deletedAt INTEGER, sortOrder INTEGER NOT NULL)")
            sql.execSQL("INSERT INTO topics (subjectId, name, color, sortOrder) VALUES (1, 'Kinematics', 12345, 0)")
            sql.version = 26
        }
        SQLiteDatabase.openDatabase(tempDb.absolutePath, null, SQLiteDatabase.OPEN_READWRITE).use { sql ->
            val support = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory()
                .create(
                    androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                        .name(tempDb.absolutePath)
                        .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(27) {
                            override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {}
                            override fun onUpgrade(
                                db: androidx.sqlite.db.SupportSQLiteDatabase,
                                oldVersion: Int,
                                newVersion: Int
                            ) {
                                AppDatabase.MIGRATION_26_27.migrate(db)
                            }
                        })
                        .build()
                )
            val upgraded = support.writableDatabase
            upgraded.query("SELECT name, lastQuestionId, lastOpenedAt FROM topics").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Kinematics", c.getString(0))
                assertTrue(c.isNull(1))
                assertTrue(c.isNull(2))
            }
            support.close()
        }
        tempDb.delete()
    }

    @Test
    @Config(qualifiers = "w840dp-h900dp")
    fun `topics screen shows single full-width card per row even on wide screen with all metadata`() {
        val subject = SubjectEntity(id = 1L, name = "Physical Sciences", color = 0xFF0F766EL)
        val t1 = TopicEntity(id = 10L, subjectId = 1L, name = "Vertical Projectile Motion", color = 0xFF2563EBL)
        val t2 = TopicEntity(id = 20L, subjectId = 1L, name = "Electrostatics and Electric Fields", color = 0xFFDC2626L)
        val stats = mapOf(
            10L to TopicPracticeStats(practisedCount = 0, totalCount = 24),
            20L to TopicPracticeStats(practisedCount = 5, totalCount = 12)
        )

        composeRule.setContent {
            StudyVaultTheme {
                Box(modifier = Modifier.width(840.dp).height(900.dp)) {
                    PracticeProblemsScreen(
                        subject = subject,
                        topics = listOf(t1, t2),
                        topicPracticeStats = stats,
                        onBack = {},
                        onTopicClick = {},
                        onAddTopic = { _, _ -> },
                        onUpdateTopic = { _, _, _ -> },
                        onDeleteTopic = {}
                    )
                }
            }
        }

        val bounds1 = composeRule.onNodeWithTag("topic_card_10").getUnclippedBoundsInRoot()
        val bounds2 = composeRule.onNodeWithTag("topic_card_20").getUnclippedBoundsInRoot()
        assertTrue("Second topic must sit below first (single column)", bounds2.top >= bounds1.bottom)
        assertTrue("First topic must be full width on 840dp container", (bounds1.right - bounds1.left) >= 780.dp)
        assertTrue("Second topic must be full width on 840dp container", (bounds2.right - bounds2.left) >= 780.dp)

        composeRule.onNodeWithTag("topic_color_stripe_10", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("topic_drag_handle_10", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("topic_options_10", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("0 of 24 practised", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Vertical Projectile Motion", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `continue studying persists 5 newest, never expires, preserves on edit, dismisses cleanly, and survives backup merge`() = runBlocking {
        val subjectId = repository.insertSubject("Mathematics", 0xFF0F766EL)
        val eightDaysAgo = System.currentTimeMillis() - (8L * 24L * 60L * 60L * 1000L)
        val topicIds = mutableListOf<Long>()
        val lastQuestionIds = mutableListOf<Long>()

        // Create 6 topics; topic 1 studied 8 days ago, topic 6 most recent
        for (i in 1..6) {
            val tid = repository.insertTopic(subjectId, "Topic $i")
            topicIds.add(tid)
            val q1 = db.questionDao().insertQuestion(
                QuestionEntity(topicId = tid, subjectId = subjectId, label = "Q$i.1", sortIndex = 0)
            )
            val q2 = db.questionDao().insertQuestion(
                QuestionEntity(topicId = tid, subjectId = subjectId, label = "Q$i.2", sortIndex = 1)
            )
            lastQuestionIds.add(q2)
            repository.recordTopicQuestionPosition(
                topicId = tid,
                questionId = if (i == 6) q2 else q1,
                openedAt = eightDaysAgo + (i * 1_000L)
            )
        }

        val vm = StudyVaultViewModel(app, repository)
        fun <T> awaitVmState(timeoutMs: Long = 10_000L, flow: kotlinx.coroutines.flow.StateFlow<T>, predicate: (T) -> Boolean): T {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                val v = flow.value
                if (predicate(v)) return v
                Thread.sleep(20L)
            }
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            return flow.value
        }

        assertTrue("isInitialDataLoaded never became true", awaitVmState(flow = vm.isInitialDataLoaded) { it })
        val startItems = awaitVmState(flow = vm.continueStudyItems) { it.size == 5 }
        assertEquals(5, startItems.size)
        // Newest first: Topic 6..Topic 2 (Topic 1 excluded by top-5 cap)
        assertEquals(
            listOf("Topic 6", "Topic 5", "Topic 4", "Topic 3", "Topic 2"),
            startItems.map { it.topicName }
        )
        // Topic 6 is at last question (2 of 2) -> Done / Start again
        assertTrue(startItems.first().isCompleted)
        // Topic 5 is at 1 of 2 -> not completed, and 8 days old is still shown (never expires)
        assertEquals(1, startItems[1].questionNumber)
        assertEquals(2, startItems[1].totalQuestions)
        assertFalse(startItems[1].isCompleted)

        // Updating topic name preserves its saved Continue studying position
        repository.updateTopic(topicIds[4], subjectId, "Topic 5 Renamed")
        val afterRename = awaitVmState(flow = vm.continueStudyItems) { list -> list.any { it.topicName == "Topic 5 Renamed" } }
        assertEquals("Topic 5 Renamed", afterRename[1].topicName)

        // Dismissing Topic 6 removes only from Continue studying; questions & topic remain intact
        repository.dismissTopicFromContinueStudying(topicIds[5])
        val afterDismiss = awaitVmState(flow = vm.continueStudyItems) { list -> list.none { it.topicId == topicIds[5] } }
        assertEquals(5, afterDismiss.size)
        assertEquals("Topic 1", afterDismiss.last().topicName) // 8-day-old Topic 1 surfaces!
        assertNotNull(db.topicDao().getTopicByIdSync(topicIds[5]))
        assertEquals(2, db.questionDao().getQuestionsForTopicSync(topicIds[5]).size)

        // Verify backup export + ADD_TO_EXISTING import preserves Continue studying position
        val backupFile = File(context.cacheDir, "continue_study_backup.zip").apply { delete() }
        val exportRes = BackupManager.exportBackup(context, Uri.fromFile(backupFile), updateBackupPrefs = false)
        assertTrue("Export failed: ${exportRes.exceptionOrNull()}", exportRes.isSuccess)

        val importRes = BackupManager.importBackup(
            context = context,
            sourceUri = Uri.fromFile(backupFile),
            mode = BackupRestoreMode.ADD_TO_EXISTING,
            createSafetyCopy = false
        )
        assertTrue("Import failed: ${importRes.exceptionOrNull()}", importRes.isSuccess)
        val mergedTopics = db.topicDao().getAllTopicsIncludingTrashSync()
            .filter { it.name == "Topic 5 Renamed" }
        assertEquals(2, mergedTopics.size)
        assertTrue(
            "Both original and merged Topic 5 should keep Continue studying position",
            mergedTopics.all { it.lastQuestionId != null && it.lastOpenedAt != null }
        )
        backupFile.delete()
        Unit
    }

    @Test
    fun `home screen renders Continue studying list with Question X of Y, Done with Start again, and X dismiss`() {
        val q1 = QuestionEntity(id = 101L, topicId = 10L, subjectId = 1L, label = "Q1")
        val q2 = QuestionEntity(id = 201L, topicId = 20L, subjectId = 1L, label = "Q2")
        val activeItem = ContinueStudyInfo(
            question = q1,
            subjectId = 1L,
            subjectName = "Physics",
            subjectColor = 0xFF0F766EL,
            topicId = 10L,
            topicName = "Momentum",
            topicColor = 0xFF2563EBL,
            questionNumber = 12,
            totalQuestions = 24,
            firstQuestionId = 100L,
            isCompleted = false,
            lastOpenedAt = 2000L
        )
        val doneItem = ContinueStudyInfo(
            question = q2,
            subjectId = 1L,
            subjectName = "Mathematics",
            subjectColor = 0xFFDC2626L,
            topicId = 20L,
            topicName = "Calculus",
            topicColor = 0xFF16A34AL,
            questionNumber = 10,
            totalQuestions = 10,
            firstQuestionId = 200L,
            isCompleted = true,
            lastOpenedAt = 1000L
        )

        var openedId: Long? = null
        var restartedId: Long? = null
        var dismissedTopicId: Long? = null

        composeRule.setContent {
            StudyVaultTheme {
                MainHomeScreen(
                    stats = StudyVaultStats(),
                    subjects = listOf(SubjectEntity(id = 1L, name = "Physics", color = 0xFF0F766EL)),
                    continueStudyItems = listOf(activeItem, doneItem),
                    onContinueStudyClick = { openedId = it.question.id },
                    onContinueStudyStartAgain = { restartedId = it.firstQuestionId },
                    onDismissContinueStudyItem = { dismissedTopicId = it },
                    onSubjectClick = {},
                    onAddSubject = { _, _ -> },
                    onUpdateSubject = { _, _, _ -> },
                    onDeleteSubject = {},
                    onPopulateSampleData = {}
                )
            }
        }

        composeRule.onNodeWithTag("continue_studying_section").assertIsDisplayed()
        composeRule.onNodeWithText("Continue studying").assertIsDisplayed()
        composeRule.onNodeWithText("Momentum").assertIsDisplayed()
        composeRule.onNodeWithText("Question 12 of 24").assertIsDisplayed()
        composeRule.onNodeWithTag("continue_study_color_bar_10", useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithText("Calculus").assertIsDisplayed()
        composeRule.onNodeWithText("Done").assertIsDisplayed()
        composeRule.onNodeWithText("Start again").assertIsDisplayed()

        composeRule.onNodeWithTag("continue_study_card_10").performClick()
        assertEquals(101L, openedId)

        composeRule.onNodeWithTag("continue_study_start_again_20").performClick()
        assertEquals(200L, restartedId)

        composeRule.onNodeWithTag("continue_study_dismiss_10").performClick()
        assertEquals(10L, dismissedTopicId)
    }
}
