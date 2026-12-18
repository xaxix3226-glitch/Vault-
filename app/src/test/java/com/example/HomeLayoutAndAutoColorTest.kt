package com.example

import android.app.Application
import android.content.Context
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.entity.SubjectEntity
import com.example.data.local.entity.TopicEntity
import com.example.data.repository.StudyVaultStats
import com.example.data.repository.StudyVaultRepository
import com.example.ui.components.AddEditSubjectDialog
import com.example.ui.components.AddEditTopicDialog
import com.example.ui.screens.MainHomeScreen
import com.example.ui.theme.StudyVaultTheme
import com.example.ui.theme.SubjectColorPalette
import com.example.ui.theme.pickFurthestUnusedColor
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.min

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w800dp-h1000dp", application = Application::class)
class HomeLayoutAndAutoColorTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: StudyVaultRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = StudyVaultRepository(db)
    }

    @After
    fun teardown() {
        db.close()
    }

    private fun hueOf(argb: Long): Float {
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(argb.toInt(), hsv)
        return hsv[0]
    }

    private fun hueDiff(a: Long, b: Long): Float {
        val raw = abs(hueOf(a) - hueOf(b))
        return min(raw, 360f - raw)
    }

    @Test
    fun `home screen shows full-width single-column subject cards on wide screens and preserves chrome and drag reorder`() {
        val subjects = listOf(
            SubjectEntity(id = 1L, name = "Mathematics", color = SubjectColorPalette[0], sortOrder = 0),
            SubjectEntity(id = 2L, name = "Physical Sciences", color = SubjectColorPalette[12], sortOrder = 1)
        )
        var reorderedIds: List<Long> = emptyList()

        composeRule.setContent {
            StudyVaultTheme {
                Box(modifier = androidx.compose.ui.Modifier.width(800.dp)) {
                    MainHomeScreen(
                        stats = StudyVaultStats(totalSubjects = 2, totalTopics = 5, totalQuestions = 12),
                        subjects = subjects,
                        onSubjectClick = {},
                        onAddSubject = { _, _ -> },
                        onUpdateSubject = { _, _, _ -> },
                        onDeleteSubject = {},
                        onReorderSubjects = { reorderedIds = it },
                        onPopulateSampleData = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Summary strip and search box stay intact
        composeRule.onNodeWithTag("stats_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("subject_search_input").assertIsDisplayed()

        // Cards are one per row, full width (not side by side)
        val card1Bounds = composeRule.onNodeWithTag("subject_card_1").getBoundsInRoot()
        val card2Bounds = composeRule.onNodeWithTag("subject_card_2").getBoundsInRoot()
        val card1Width = card1Bounds.right - card1Bounds.left
        val card2Width = card2Bounds.right - card2Bounds.left
        assertTrue("Expected full width > 700.dp, got $card1Width", card1Width > 700.dp)
        assertTrue("Expected full width > 700.dp, got $card2Width", card2Width > 700.dp)
        assertEquals(card1Bounds.left, card2Bounds.left)
        assertTrue("Expected vertical stacking, card2.top (${card2Bounds.top}) > card1.bottom (${card1Bounds.bottom})", card2Bounds.top > card1Bounds.bottom)

        // Drag handle and 3-dot menu are visible for both cards
        composeRule.onNodeWithTag("subject_drag_handle_1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("subject_drag_handle_2", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("subject_options_1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("subject_options_2", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Drag to reorder Mathematics", useUnmergedTree = true).assertIsDisplayed()

        // Drag card 1 down onto card 2 via drag handle and verify reorder callback
        val dragDistanceY = with(composeRule.density) {
            (card2Bounds.top - card1Bounds.top).toPx() + 12f
        }
        composeRule.onNodeWithTag("subject_drag_handle_1", useUnmergedTree = true).performTouchInput {
            down(center)
            moveBy(Offset(0f, dragDistanceY))
            up()
        }
        composeRule.waitForIdle()
        assertEquals(listOf(2L, 1L), reorderedIds)
    }

    @Test
    fun `home subject card hint fits on one line without ellipsis on phone width`() {
        val subjects = listOf(
            SubjectEntity(id = 1L, name = "Mathematics", color = SubjectColorPalette[0], sortOrder = 0),
            SubjectEntity(id = 2L, name = "Geography", color = SubjectColorPalette[12], sortOrder = 1)
        )

        composeRule.setContent {
            StudyVaultTheme {
                Box(modifier = androidx.compose.ui.Modifier.width(390.dp)) {
                    MainHomeScreen(
                        stats = StudyVaultStats(),
                        subjects = subjects,
                        onSubjectClick = {},
                        onAddSubject = { _, _ -> },
                        onUpdateSubject = { _, _, _ -> },
                        onDeleteSubject = {},
                        onPopulateSampleData = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val hintNode = composeRule.onNodeWithTag("subject_last_practised_1", useUnmergedTree = true)
        hintNode.performScrollTo().assertIsDisplayed()
        val textLayoutResults = mutableListOf<TextLayoutResult>()
        hintNode.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(textLayoutResults)
        assertTrue("Expected text layout result for hint", textLayoutResults.isNotEmpty())
        val layout = textLayoutResults.first()
        assertEquals(1, layout.lineCount)
        assertEquals(false, layout.didOverflowWidth)
        assertEquals(
            "Tap to open • Long press for options",
            hintNode.fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("")
        )
    }

    @Test
    fun `pickFurthestUnusedColor picks biggest hue difference from previous and breaks equal ties by least used`() {
        val first = SubjectColorPalette.first() // Deep Teal (~175.34 deg)
        val second = pickFurthestUnusedColor(usedColors = listOf(first), previousColor = first)

        // All 5 Reds have hue 0.0 deg (~175.34 deg from Teal), maximum in palette
        val expectedMaxHueDiff = SubjectColorPalette.maxOf { hueDiff(it, first) }
        assertEquals(expectedMaxHueDiff, hueDiff(second, first), 1e-3f)
        assertEquals(0xFFDC2626L, second)

        // Equal hue distance tie-breaking: create another Deep Teal, all 5 Reds still tie at max hue diff,
        // but 0xFFDC2626 was used once so it must pick the next Red used 0 times (0xFFB91C1C).
        val afterSecondTeal = pickFurthestUnusedColor(
            usedColors = listOf(first, second, first),
            previousColor = first
        )
        assertEquals(expectedMaxHueDiff, hueDiff(afterSecondTeal, first), 1e-3f)
        assertEquals(0xFFB91C1CL, afterSecondTeal)

        // When all 5 Reds have >=1 use, and one Red was used twice while another once, pick the one used once
        val reds = listOf(0xFFDC2626L, 0xFFB91C1CL, 0xFF991B1BL, 0xFFEF4444L, 0xFF7F1D1DL)
        val usedWithCounts = reds + listOf(0xFFDC2626L, 0xFFB91C1CL, 0xFF991B1BL, 0xFF7F1D1DL)
        val leastUsedRed = pickFurthestUnusedColor(usedColors = usedWithCounts, previousColor = first)
        assertEquals(0xFFEF4444L, leastUsedRed)
    }

    @Test
    fun `repository inserts subjects and topics with hue-distant colors without recoloring existing ones`() = runBlocking {
        // Subjects
        val s1Id = repository.insertSubject("Maths")
        val s1 = db.subjectDao().getSubjectByIdSync(s1Id)!!
        assertEquals(SubjectColorPalette.first(), s1.color)

        val s2Id = repository.insertSubject("Physics")
        val s2 = db.subjectDao().getSubjectByIdSync(s2Id)!!
        assertEquals(SubjectColorPalette.maxOf { hueDiff(it, s1.color) }, hueDiff(s2.color, s1.color), 1e-3f)

        val s3Id = repository.insertSubject("Chemistry")
        val s3 = db.subjectDao().getSubjectByIdSync(s3Id)!!
        assertEquals(SubjectColorPalette.maxOf { hueDiff(it, s2.color) }, hueDiff(s3.color, s2.color), 1e-3f)
        assertNotEquals(s2.color, s3.color)

        // Existing subjects must keep their original colors
        assertEquals(s1.color, db.subjectDao().getSubjectByIdSync(s1Id)!!.color)
        assertEquals(s2.color, db.subjectDao().getSubjectByIdSync(s2Id)!!.color)

        // Topics inside subject 1 compare against the previous topic inside subject 1 (independent of subject 2)
        val t1Id = repository.insertTopic(s1Id, "Algebra")
        val t1 = db.topicDao().getTopicByIdSync(t1Id)!!
        assertEquals(SubjectColorPalette.first(), t1.color)

        val t2Id = repository.insertTopic(s1Id, "Calculus")
        val t2 = db.topicDao().getTopicByIdSync(t2Id)!!
        assertEquals(SubjectColorPalette.maxOf { hueDiff(it, t1.color) }, hueDiff(t2.color, t1.color), 1e-3f)

        // Topic inside subject 2 starts fresh inside subject 2
        val s2TopicId = repository.insertTopic(s2Id, "Waves")
        val s2Topic = db.topicDao().getTopicByIdSync(s2TopicId)!!
        assertEquals(SubjectColorPalette.first(), s2Topic.color)

        // Existing topics must keep their original colors
        assertEquals(t1.color, db.topicDao().getTopicByIdSync(t1Id)!!.color)
    }

    @Test
    fun `subject and topic dialogs auto-pick hue-distant color and still allow manual override`() {
        var createdSubjectColor = -1L
        var createdTopicColor = -1L
        val existingSubjectColor = SubjectColorPalette.first()
        val manualSubjectColor = SubjectColorPalette[6] // Royal Blue
        val prevTopicColor = SubjectColorPalette.first()
        val showTopicDialog = androidx.compose.runtime.mutableStateOf(false)

        composeRule.setContent {
            StudyVaultTheme {
                if (!showTopicDialog.value) {
                    AddEditSubjectDialog(
                        initialSubject = null,
                        existingColors = listOf(existingSubjectColor),
                        previousColor = existingSubjectColor,
                        onDismiss = {},
                        onConfirm = { _, color -> createdSubjectColor = color }
                    )
                } else {
                    AddEditTopicDialog(
                        initialTopic = null,
                        existingTopicColors = listOf(prevTopicColor),
                        previousTopicColor = prevTopicColor,
                        onDismiss = {},
                        onConfirm = { _, color -> createdTopicColor = color }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Manual override using existing ColorPicker works
        composeRule.onNodeWithTag("subject_name_input").performTextInput("Biology")
        composeRule.onNodeWithTag("color_picker_item_$manualSubjectColor").performClick()
        composeRule.onNodeWithTag("dialog_confirm_subject_button").performClick()
        composeRule.waitForIdle()
        assertEquals(manualSubjectColor, createdSubjectColor)

        // Switch to Topic dialog and confirm without manual change -> auto-selects farthest hue
        showTopicDialog.value = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("topic_name_input").performTextInput("Vectors")
        composeRule.onNodeWithTag("dialog_confirm_topic_button").performClick()
        composeRule.waitForIdle()
        assertEquals(
            pickFurthestUnusedColor(listOf(prevTopicColor), prevTopicColor),
            createdTopicColor
        )
    }
}
