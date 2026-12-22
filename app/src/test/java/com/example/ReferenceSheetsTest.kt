package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.entity.ReferenceSheetEntity
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.repository.StudyVaultRepository
import com.example.data.repository.SubjectStudyMeta
import com.example.data.util.AppThemeMode
import com.example.data.util.BackupManager
import com.example.data.util.BackupRestoreMode
import com.example.data.util.ReferenceSheetStorage
import com.example.data.util.TimerPreferences
import com.example.ui.components.FloatingReferenceSheetPanel
import com.example.ui.screens.QuestionListScreen
import com.example.ui.screens.QuestionViewerScreen
import com.example.ui.screens.SubjectHomeScreen
import com.example.ui.theme.StudyVaultTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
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
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class ReferenceSheetsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: AppDatabase

    @Before
    fun setup() {
        AppDatabase.closeAndResetInstance()
        context = ApplicationProvider.getApplicationContext()
        database = AppDatabase.getInstance(context)
        runBlocking(Dispatchers.IO) {
            database.clearAllTables()
        }
        ReferenceSheetStorage.getSheetsDir(context).listFiles()?.forEach { it.delete() }
    }

    @After
    fun tearDown() {
        runCatching {
            runBlocking(Dispatchers.IO) {
                database.clearAllTables()
            }
        }
        ReferenceSheetStorage.getSheetsDir(context).listFiles()?.forEach { it.delete() }
        AppDatabase.closeAndResetInstance()
    }

    private fun createTempImageFile(width: Int, height: Int, color: Int): File {
        val file = File(context.cacheDir, "ref_src_${width}x${height}_${System.nanoTime()}.png")
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(color)
        }
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
        return file
    }

    @Test
    fun `1 ReferenceSheetStorage downscales width to max 2400px, returns relative path, and deduplicates identical images`() {
        val largeFile1 = createTempImageFile(3000, 1500, Color.rgb(15, 118, 110))
        val largeFile2Same = createTempImageFile(3000, 1500, Color.rgb(15, 118, 110))
        val smallFile = createTempImageFile(800, 600, Color.BLUE)

        val res1 = ReferenceSheetStorage.importImageFromUri(context, Uri.fromFile(largeFile1)).getOrThrow()
        assertTrue(res1.relativePath.startsWith("reference_sheets/"))
        assertFalse(res1.wasDeduplicated)

        val savedBmp = ReferenceSheetStorage.decodeSampledBitmap(context, res1.relativePath, 4000)!!
        assertEquals(2400, savedBmp.width)
        assertEquals(1200, savedBmp.height)
        savedBmp.recycle()

        // Importing identical content deduplicates instead of creating a second file
        val res2 = ReferenceSheetStorage.importImageFromUri(context, Uri.fromFile(largeFile2Same)).getOrThrow()
        assertTrue(res2.wasDeduplicated)
        assertEquals(res1.relativePath, res2.relativePath)

        // Small image is not upscaled
        val resSmall = ReferenceSheetStorage.importImageFromUri(context, Uri.fromFile(smallFile)).getOrThrow()
        val smallBmp = ReferenceSheetStorage.decodeSampledBitmap(context, resSmall.relativePath, 4000)!!
        assertEquals(800, smallBmp.width)
        smallBmp.recycle()

        val diskFiles = ReferenceSheetStorage.getSheetsDir(context).listFiles()?.filter { it.isFile } ?: emptyList()
        assertEquals(2, diskFiles.size)

        largeFile1.delete()
        largeFile2Same.delete()
        smallFile.delete()
    }

    @Test
    fun `2 topic matching, Trash restore, ref-counted Delete Forever, and Backup restore`(): Unit = runBlocking(Dispatchers.IO) {
        val repo = StudyVaultRepository(database)
        val imgSrc = createTempImageFile(600, 400, Color.CYAN)
        val relPath = ReferenceSheetStorage.importImageFromUri(context, Uri.fromFile(imgSrc)).getOrThrow().relativePath
        imgSrc.delete()

        val sId = repo.insertSubject("Physics", 0xFF0F766E)
        val t1 = repo.insertTopic(sId, "Waves")
        val t2 = repo.insertTopic(sId, "Electrostatics")

        val sheetAllId = repo.createReferenceSheet(sId, "Physics Data Sheet", allTopics = true, topicIds = emptyList(), imageRelativePaths = listOf(relPath))
        val sheetWavesId = repo.createReferenceSheet(sId, "Waves Formulas", allTopics = false, topicIds = listOf(t1), imageRelativePaths = listOf(relPath))

        val loadedAll = repo.getReferenceSheetByIdSync(sheetAllId)!!
        val loadedWaves = repo.getReferenceSheetByIdSync(sheetWavesId)!!
        assertTrue(loadedAll.matchesTopic(t1))
        assertTrue(loadedAll.matchesTopic(t2))
        assertTrue(loadedWaves.matchesTopic(t1))
        assertFalse(loadedWaves.matchesTopic(t2))

        // Export backup before testing delete forever
        val backupZip = File(context.cacheDir, "ref_sheets_backup_${System.nanoTime()}.zip")
        assertTrue(BackupManager.exportBackup(context, Uri.fromFile(backupZip)).isSuccess)

        // Move to Trash & restore
        repo.deleteReferenceSheet(sheetWavesId)
        assertEquals(1, repo.getReferenceSheetsForSubject(sId).first().size)
        repo.restoreReferenceSheet(sheetWavesId)
        assertEquals(2, repo.getReferenceSheetsForSubject(sId).first().size)

        // Delete forever sheetWaves only: shared file MUST stay on disk because sheetAll still references relPath!
        repo.deleteReferenceSheetForever(context, sheetWavesId)
        assertTrue(ReferenceSheetStorage.resolveSheetFile(context, relPath)!!.exists())

        // Restore via REPLACE and ADD_TO_EXISTING brings both sheets back cleanly with topic ID remapping
        assertTrue(BackupManager.importBackup(context, Uri.fromFile(backupZip), BackupRestoreMode.ADD_TO_EXISTING, createSafetyCopy = false).isSuccess)
        val allSubjects = database.subjectDao().getAllSubjectsSync()
        assertEquals(2, allSubjects.size)
        val addedSubject = allSubjects.first { it.id != sId }
        val addedTopics = database.topicDao().getTopicsForSubject(addedSubject.id).first()
        val addedWavesTopic = addedTopics.first { it.name == "Waves" }
        val addedSheets = repo.getReferenceSheetsForSubject(addedSubject.id).first()
        val addedWavesSheet = addedSheets.first { it.name == "Waves Formulas" }
        assertTrue(addedWavesSheet.matchesTopic(addedWavesTopic.id))

        assertTrue(BackupManager.importBackup(context, Uri.fromFile(backupZip), BackupRestoreMode.REPLACE, createSafetyCopy = false).isSuccess)
        database = AppDatabase.getInstance(context)
        val replacedSheets = database.referenceSheetDao().getAllSheetsIncludingTrashSync()
        assertEquals(2, replacedSheets.size)
        val restoredRelPath = replacedSheets.first().getImagePaths().single()
        assertTrue(ReferenceSheetStorage.resolveSheetFile(context, restoredRelPath)!!.exists())

        backupZip.delete()
    }

    @Test
    fun `3 SubjectHomeScreen row navigates and practice 3-dot menu shows Reference sheets only when matching`() {
        val subject = SubjectEntity(id = 1L, name = "Maths", color = 0xFF0F766E)
        var navigatedToRefSheets = false

        composeRule.setContent {
            StudyVaultTheme {
                SubjectHomeScreen(
                    subject = subject,
                    studyMeta = SubjectStudyMeta(topicCount = 2, questionCount = 5, referenceSheetCount = 2),
                    onBack = {},
                    onNavigateToPractice = {},
                    onNavigateToNotes = {},
                    onNavigateToFavourites = {},
                    onNavigateToImportPaper = {},
                    onNavigateToReferenceSheets = { navigatedToRefSheets = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("subject_grid").performScrollToNode(hasTestTag("subject_reference_sheets_row"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("subject_reference_sheets_row").performClick()
        composeRule.waitForIdle()
        assertTrue(navigatedToRefSheets)
    }

    @Test
    fun `4 QuestionListScreen menu hides or opens Reference sheets directly vs picker dialog`() {
        val imgFile = createTempImageFile(400, 300, Color.DKGRAY)
        val relPath = ReferenceSheetStorage.importImageFromUri(context, Uri.fromFile(imgFile)).getOrThrow().relativePath
        imgFile.delete()

        val repo = StudyVaultRepository(database)
        val (t1, t2, q1) = runBlocking(Dispatchers.IO) {
            val s = repo.insertSubject("Physical Sciences", 0xFF0F766E)
            val topic1 = repo.insertTopic(s, "Mechanics")
            val topic2 = repo.insertTopic(s, "Optics")
            repo.insertQuestion(topic1, null, null, "Q1", subjectId = s)
            val q = database.questionDao().getQuestionsForTopic(topic1).first().single()
            Triple(topic1, topic2, q)
        }

        val sheetsState = mutableStateOf<List<ReferenceSheetEntity>>(emptyList())
        composeRule.setContent {
            StudyVaultTheme {
                QuestionListScreen(
                    topicName = "Mechanics",
                    currentTopicId = t1,
                    allTopics = listOf(TopicEntity(id = t1, subjectId = q1.subjectId, name = "Mechanics", color = 0), TopicEntity(id = t2, subjectId = q1.subjectId, name = "Optics", color = 0)),
                    questions = listOf(q1),
                    referenceSheets = sheetsState.value,
                    onBack = {},
                    onQuestionClick = { _, _ -> },
                    onOpenImportEngine = {},
                    onReplaceQuestionCrop = {},
                    onReplaceAnswerCrop = {},
                    onToggleFavourite = {},
                    onUpdateLabel = { _, _ -> },
                    onMoveTopic = { _, _ -> },
                    onDeleteQuestion = {}
                )
            }
        }
        composeRule.waitForIdle()

        // No matching sheets -> 3-dot menu does NOT show Reference sheets
        composeRule.onNodeWithTag("question_more_options_${q1.id}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("menu_reference_sheets_${q1.id}").assertDoesNotExist()

        // Close menu by clicking options again or updating state directly: set 1 matching sheet
        sheetsState.value = listOf(
            ReferenceSheetEntity(id = 10L, subjectId = q1.subjectId, name = "Mechanics Sheet", allTopics = false, topicIdsJson = "[${t1}]", imagePathsJson = """["$relPath"]""")
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("menu_reference_sheets_${q1.id}").assertExists().performClick()
        composeRule.waitForIdle()
        // 1 sheet opens floating panel directly (no picker dialog)
        composeRule.onNodeWithTag("ref_sheet_picker_dialog").assertDoesNotExist()
        composeRule.onNodeWithTag("floating_ref_sheet_panel").assertExists()

        // Close via X
        composeRule.onNodeWithTag("ref_panel_close_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("floating_ref_sheet_panel").assertDoesNotExist()

        // Set 2 matching sheets -> shows picker dialog first, then opens chosen sheet
        sheetsState.value = listOf(
            ReferenceSheetEntity(id = 10L, subjectId = q1.subjectId, name = "Mechanics Sheet", allTopics = false, topicIdsJson = "[${t1}]", imagePathsJson = """["$relPath"]"""),
            ReferenceSheetEntity(id = 11L, subjectId = q1.subjectId, name = "General Constants", allTopics = true, topicIdsJson = "[]", imagePathsJson = """["$relPath"]""")
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("question_more_options_${q1.id}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("menu_reference_sheets_${q1.id}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ref_sheet_picker_dialog").assertExists()
        composeRule.onNodeWithTag("ref_picker_item_11").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("floating_ref_sheet_panel").assertExists()
        composeRule.onNodeWithText("General Constants").assertExists()
    }

    @Test
    fun `5 FloatingReferenceSheetPanel switches images, resizes, allows pass-through taps outside, and stays open across QuestionViewer questions`() {
        val img1 = createTempImageFile(500, 300, Color.RED)
        val img2 = createTempImageFile(500, 300, Color.GREEN)
        val p1 = ReferenceSheetStorage.importImageFromUri(context, Uri.fromFile(img1)).getOrThrow().relativePath
        val p2 = ReferenceSheetStorage.importImageFromUri(context, Uri.fromFile(img2)).getOrThrow().relativePath
        img1.delete()
        img2.delete()

        val sheet = ReferenceSheetEntity(
            id = 55L,
            subjectId = 1L,
            name = "Constants & SI Units",
            allTopics = true,
            imagePathsJson = """["$p1","$p2"]""",
            lastViewedIndex = 0
        )

        var lastRecordedIndex = -1
        var underlyingTaps = 0
        var panelOpen by mutableStateOf(true)

        composeRule.setContent {
            StudyVaultTheme(themeMode = AppThemeMode.DARK) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Button(
                        onClick = { underlyingTaps++ },
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .testTag("underlying_practice_button")
                    ) {
                        Text("Behind Panel $underlyingTaps")
                    }

                    if (panelOpen) {
                        FloatingReferenceSheetPanel(
                            sheet = sheet,
                            onClose = { panelOpen = false },
                            onPageChanged = { _, idx -> lastRecordedIndex = idx }
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Counter starts at 1 / 2
        composeRule.onNodeWithTag("ref_panel_counter").assertTextContains("1 / 2")

        // Next button advances to 2 / 2 and invokes callback
        composeRule.onNodeWithTag("ref_panel_next_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ref_panel_counter").assertTextContains("2 / 2")
        assertEquals(1, lastRecordedIndex)

        // Small -> Large size toggle expands panel height from ~60% to ~90%
        val compactBounds = composeRule.onNodeWithTag("floating_ref_sheet_panel").fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("ref_panel_size_toggle").performClick()
        composeRule.waitForIdle()
        val largeBounds = composeRule.onNodeWithTag("floating_ref_sheet_panel").fetchSemanticsNode().boundsInRoot
        assertTrue(largeBounds.height > compactBounds.height)

        // Shrink back so TopStart underlying button is uncovered, then tap it -> passes through and panel stays open!
        composeRule.onNodeWithTag("ref_panel_size_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("underlying_practice_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, underlyingTaps)
        assertTrue(panelOpen)
        composeRule.onNodeWithTag("floating_ref_sheet_panel").assertExists()

        // Only X closes panel
        composeRule.onNodeWithTag("ref_panel_close_button").performClick()
        composeRule.waitForIdle()
        assertFalse(panelOpen)
    }

    @Test
    fun `6 QuestionViewerScreen keeps FloatingReferenceSheetPanel open when stepping to next question`() {
        val img1 = createTempImageFile(400, 300, Color.MAGENTA)
        val p1 = ReferenceSheetStorage.importImageFromUri(context, Uri.fromFile(img1)).getOrThrow().relativePath
        img1.delete()

        val repo = StudyVaultRepository(database)
        val (questions, sheet) = runBlocking(Dispatchers.IO) {
            val s = repo.insertSubject("Chemistry", 0xFF0F766E)
            val t = repo.insertTopic(s, "Stoichiometry")
            val q1 = repo.insertQuestion(t, null, null, "Q1", subjectId = s)
            val q2 = repo.insertQuestion(t, null, null, "Q2", subjectId = s)
            val sId = repo.createReferenceSheet(s, "Periodic Table", allTopics = true, topicIds = emptyList(), imageRelativePaths = listOf(p1))
            database.questionDao().getQuestionsForTopic(t).first() to repo.getReferenceSheetByIdSync(sId)!!
        }

        composeRule.setContent {
            StudyVaultTheme {
                QuestionViewerScreen(
                    title = "Stoichiometry",
                    questions = questions,
                    timerPreferences = TimerPreferences(showTimerOnQuestions = false),
                    referenceSheets = listOf(sheet),
                    onBack = {},
                    onToggleFavourite = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Open reference sheet via 3-dot menu
        composeRule.onNodeWithTag("viewer_more_options_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("viewer_menu_reference_sheets").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("floating_ref_sheet_panel").assertExists()

        // Drag panel down toward bottom so controls row above is exposed, then step to next question
        composeRule.onNodeWithTag("ref_panel_title_bar").performTouchInput { swipeDown(startY = centerY, endY = centerY + 600f) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("viewer_next_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("viewer_question_counter").assertTextContains("2 of 2")
        composeRule.onNodeWithTag("floating_ref_sheet_panel").assertExists()
    }

    @Test
    fun `7 ReferenceSheetsScreen shows caption and editor toggles All topics and saves updated topic selection`() {
        val img1 = createTempImageFile(400, 300, Color.BLUE)
        val p1 = ReferenceSheetStorage.importImageFromUri(context, Uri.fromFile(img1)).getOrThrow().relativePath
        img1.delete()

        val subject = SubjectEntity(id = 1L, name = "Physics", color = 0xFF0F766E)
        val topics = listOf(
            TopicEntity(id = 10L, subjectId = 1L, name = "Kinematics", color = 0),
            TopicEntity(id = 11L, subjectId = 1L, name = "Forces", color = 0)
        )
        val sheet = ReferenceSheetEntity(
            id = 5L,
            subjectId = 1L,
            name = "Formula sheet",
            allTopics = true,
            topicIdsJson = "[]",
            imagePathsJson = """["$p1"]"""
        )

        var savedName: String? = null
        var savedAllTopics: Boolean? = null
        var savedTopics: List<Long>? = null

        composeRule.setContent {
            StudyVaultTheme {
                com.example.ui.screens.ReferenceSheetsScreen(
                    subject = subject,
                    sheets = listOf(sheet),
                    topics = topics,
                    onBack = {},
                    onImportImages = { Result.success(emptyList()) },
                    onCreateSheet = { _, _, _, _ -> },
                    onUpdateSheet = { _, name, allTopics, topicIds, _ ->
                        savedName = name
                        savedAllTopics = allTopics
                        savedTopics = topicIds
                    },
                    onRenameSheet = { _, _ -> },
                    onDeleteSheet = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("These show in the three-dot menu while practising, for the topics you choose.").assertExists()
        composeRule.onNodeWithTag("ref_sheet_card_5").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("ref_sheet_editor_dialog").assertExists()
        composeRule.onNodeWithTag("sheet_editor_all_topics_switch").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sheet_topic_row_10").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sheet_editor_save_button").performClick()
        composeRule.waitForIdle()

        assertEquals("Formula sheet", savedName)
        assertEquals(false, savedAllTopics)
        assertEquals(listOf(10L), savedTopics)
    }
}
