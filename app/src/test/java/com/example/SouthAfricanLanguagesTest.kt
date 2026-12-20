package com.example

import android.content.Context
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.AiKeyStoreManager
import com.example.data.ai.AiNumberingChecker
import com.example.data.ai.AiQuestionFinder
import com.example.data.ai.AiSettingsState
import com.example.data.ai.ExtractedPaperDocument
import com.example.data.ai.PaperPageText
import com.example.data.ai.PaperTextLine
import com.example.data.ai.TesseractLanguage
import com.example.data.ai.TesseractOcrManager
import com.example.ui.components.AiImportSettingsCard
import com.example.ui.components.AiKeyTestUiState
import com.example.ui.theme.StudyVaultTheme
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
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class SouthAfricanLanguagesTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        val prefs = context.getSharedPreferences("sa_lang_test_prefs_${System.nanoTime()}", Context.MODE_PRIVATE)
        AiKeyStoreManager.setTestPrefsOverride(prefs)
        AiKeyStoreManager.refreshState(context)
        AiQuestionFinder.setExtraQuestionWords(emptyList())
        TesseractOcrManager.getTessdataDir(context).deleteRecursively()
        TesseractOcrManager.refreshState(context)
    }

    @After
    fun tearDown() {
        AiQuestionFinder.setExtraQuestionWords(emptyList())
        TesseractOcrManager.getTessdataDir(context).deleteRecursively()
        TesseractOcrManager.refreshState(context)
        AiKeyStoreManager.setTestPrefsOverride(null)
    }

    private fun line(page: Int, num: Int, text: String, top: Float = 0.1f): PaperTextLine =
        PaperTextLine(
            id = "p$page-l$num",
            page = page,
            lineNumber = num,
            text = text,
            top = top,
            bottom = (top + 0.03f).coerceAtMost(1f)
        )

    private fun doc(pages: List<PaperPageText>, isPdf: Boolean = true): ExtractedPaperDocument =
        ExtractedPaperDocument(
            contentHash = "hash_${System.nanoTime()}",
            isPdf = isPdf,
            pageCount = pages.size,
            usedOcr = false,
            pages = pages,
            lineById = pages.flatMap { it.lines }.associateBy { it.id }
        )

    @Test
    fun `built in South African heading words match with same rules as QUESTION and VRAAG`() {
        val keywords = listOf("UMBUZO", "IMIBUZO", "MBUDZISO", "POTSO", "POTŠIŠO", "POTSISO", "XIVUTISO")

        for (kw in keywords) {
            assertTrue("Expected '$kw 3' to match", AiQuestionFinder.isMainQuestionHeading(line(1, 1, "$kw 3"), 3))
            assertTrue("Expected lowercase '${kw.lowercase()} 3' to match", AiQuestionFinder.isMainQuestionHeading(line(1, 1, "${kw.lowercase()} 3"), 3))
            assertTrue("Expected '$kw 3:' to match", AiQuestionFinder.isMainQuestionHeading(line(1, 1, "$kw 3: Ukufunda"), 3))
            assertTrue("Expected slash dual '$kw/QUESTION 3' to match", AiQuestionFinder.isMainQuestionHeading(line(1, 1, "$kw/QUESTION 3"), 3))
            assertTrue("Expected slash dual 'QUESTION/$kw 3' to match", AiQuestionFinder.isMainQuestionHeading(line(1, 1, "QUESTION/$kw 3"), 3))

            // Same negative / boundary / length rules as QUESTION and VRAAG
            assertFalse("Expected wrong number '$kw 4' to fail for 3", AiQuestionFinder.isMainQuestionHeading(line(1, 1, "$kw 4"), 3))
            assertFalse("Expected sub-number '$kw 3.1' to fail for main 3", AiQuestionFinder.isMainQuestionHeading(line(1, 1, "$kw 3.1"), 3))
            assertFalse(
                "Expected >15 word sentence starting with '$kw 3' to fail",
                AiQuestionFinder.isMainQuestionHeading(
                    line(1, 1, "$kw 3 one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen"),
                    3
                )
            )
            assertEquals(3 to null, AiQuestionFinder.parseLabelTarget("$kw 3"))
            assertEquals(3 to "3.2", AiQuestionFinder.parseLabelTarget("$kw 3.2"))
            assertTrue(AiQuestionFinder.isNumberOnlyRequest("$kw 3"))
        }
    }

    @Test
    fun `memos and numbering checks recognize new South African words and coalesce bilingual headings`() {
        val qDoc = doc(
            listOf(
                PaperPageText(
                    pageNumber = 1,
                    usedOcr = false,
                    lines = listOf(
                        line(1, 1, "QUESTION 3", top = 0.08f),
                        line(1, 2, "POTŠIŠO 3", top = 0.12f),
                        line(1, 3, "3.1 Explain what happens in the text.", top = 0.18f),
                        line(1, 4, "3.2 Give two reasons.", top = 0.30f),
                        line(1, 5, "MBUDZISO 4", top = 0.55f),
                        line(1, 6, "4.1 Answer the next question.", top = 0.62f)
                    )
                )
            )
        )
        val mDoc = doc(
            listOf(
                PaperPageText(
                    pageNumber = 1,
                    usedOcr = false,
                    lines = listOf(
                        line(1, 1, "UMBUZO 3", top = 0.08f),
                        line(1, 2, "3.1 Correct explanation.", top = 0.16f),
                        line(1, 3, "3.2 Reason one and reason two.", top = 0.28f),
                        line(1, 4, "XIVUTISO 4", top = 0.55f),
                        line(1, 5, "4.1 Memo answer.", top = 0.62f)
                    )
                )
            )
        )

        // Bilingual QUESTION 3 + POTŠIŠO 3 coalesce into a single Question 3 span!
        val qSpans = AiQuestionFinder.findQuestions(qDoc, "Question 3", cutAutomatically = true)
        assertEquals(1, qSpans.size)
        assertEquals("p1-l1", qSpans.single().startLine.id)
        assertEquals("p1-l5", qSpans.single().nextLine?.id)

        // Memo UMBUZO 3 stops cleanly at XIVUTISO 4
        val mSpans = AiQuestionFinder.findQuestions(mDoc, "Question 3", cutAutomatically = true)
        assertEquals(1, mSpans.size)
        assertEquals("p1-l1", mSpans.single().startLine.id)
        assertEquals("p1-l4", mSpans.single().nextLine?.id)

        // Numbering check recognizes UMBUZO 3 in memo without false extras/missing
        val report = AiNumberingChecker.checkResultNumbering(
            qDoc = qDoc,
            qStartLineId = qSpans.single().startLine.id,
            qNextLineId = qSpans.single().nextLine?.id,
            mDoc = mDoc,
            mStartLineId = mSpans.single().startLine.id,
            mNextLineId = mSpans.single().nextLine?.id
        )
        assertFalse("Unexpected numbering notice: ${report.notice}", report.hasIssues)
    }

    @Test
    fun `extra question words validate length, persist, match papers and memos, and stop when removed`() {
        assertFalse(AiKeyStoreManager.addExtraQuestionWord(context, ""))
        assertFalse(AiKeyStoreManager.addExtraQuestionWord(context, "ab"))
        assertFalse(AiKeyStoreManager.addExtraQuestionWord(context, "Q."))
        assertFalse(AiKeyStoreManager.addExtraQuestionWord(context, "12"))
        assertFalse(AiKeyStoreManager.addExtraQuestionWord(context, "two words"))
        assertTrue(AiKeyStoreManager.getExtraQuestionWords(context).isEmpty())

        assertTrue(AiKeyStoreManager.addExtraQuestionWord(context, "isahluko"))
        // Duplicate (case-insensitive) rejected
        assertFalse(AiKeyStoreManager.addExtraQuestionWord(context, "ISAHLUKO"))
        // Exact 3-letter word allowed
        assertTrue(AiKeyStoreManager.addExtraQuestionWord(context, "tsh"))

        val refreshed = AiKeyStoreManager.refreshState(context)
        assertEquals(listOf("ISAHLUKO", "TSH"), refreshed.extraQuestionWords)

        assertTrue(AiQuestionFinder.isMainQuestionHeading(line(1, 1, "ISAHLUKO 2"), 2))
        assertTrue(AiQuestionFinder.isMainQuestionHeading(line(1, 1, "TSH 2"), 2))
        assertNotNull(AiNumberingChecker.parseLeadingNumber("ISAHLUKO 2"))
        assertEquals(listOf(2), AiNumberingChecker.parseLeadingNumber("ISAHLUKO 2")?.segments)
        assertEquals(listOf(2), AiNumberingChecker.parseLeadingNumber("TSH 2")?.segments)

        // Removing stops recognition
        AiKeyStoreManager.removeExtraQuestionWord(context, "ISAHLUKO")
        assertFalse(AiQuestionFinder.isMainQuestionHeading(line(1, 1, "ISAHLUKO 2"), 2))
        assertNull(AiNumberingChecker.parseLeadingNumber("ISAHLUKO 2"))
        assertTrue(AiQuestionFinder.isMainQuestionHeading(line(1, 1, "TSH 2"), 2))
    }

    @Test
    fun `settings card shows Extra question words, rejects short words, adds and removes chips`() {
        var settingsState by mutableStateOf(AiSettingsState())

        composeRule.setContent {
            StudyVaultTheme {
                AiImportSettingsCard(
                    aiSettings = settingsState,
                    initialKeyText = "",
                    keyTestState = AiKeyTestUiState.Idle,
                    onSaveKey = {},
                    onTestKey = {},
                    onSelectModel = {},
                    onToggleWifiOnly = {},
                    onAddExtraQuestionWord = { raw ->
                        val added = AiKeyStoreManager.addExtraQuestionWord(context, raw)
                        settingsState = AiKeyStoreManager.refreshState(context)
                        added
                    },
                    onRemoveExtraQuestionWord = { word ->
                        AiKeyStoreManager.removeExtraQuestionWord(context, word)
                        settingsState = AiKeyStoreManager.refreshState(context)
                    },
                    onRemoveKey = {},
                    onDismissModelSwitchedNotice = {},
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            }
        }

        composeRule.onNodeWithTag("ai_extra_question_words_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Extra question words").assertIsDisplayed()

        // Too short (< 3 letters) is blocked with inline error
        composeRule.onNodeWithTag("ai_extra_question_word_input").performTextInput("AB")
        composeRule.onNodeWithTag("ai_extra_question_word_add_button").performClick()
        composeRule.onNodeWithTag("ai_extra_question_word_error").assertIsDisplayed()
        composeRule.onNodeWithText("Enter at least 3 letters").assertIsDisplayed()
        assertTrue(settingsState.extraQuestionWords.isEmpty())

        // Valid word adds a removable chip
        composeRule.onNodeWithTag("ai_extra_question_word_input").performTextClearance()
        composeRule.onNodeWithTag("ai_extra_question_word_input").performTextInput("kopano")
        composeRule.onNodeWithTag("ai_extra_question_word_add_button").performClick()
        composeRule.onNodeWithTag("ai_extra_word_chip_KOPANO").performScrollTo().assertIsDisplayed()
        assertEquals(listOf("KOPANO"), settingsState.extraQuestionWords)

        // Tapping the chip removes it
        composeRule.onNodeWithTag("ai_extra_word_chip_KOPANO").performClick()
        assertTrue(settingsState.extraQuestionWords.isEmpty())
    }

    @Test
    fun `Tesseract falls back to English for languages without a file and suppresses download hint`() {
        val tessDir = TesseractOcrManager.getTessdataDir(context).apply { mkdirs() }

        // Even with NO Tesseract files downloaded, a paper in a language without a Tesseract file
        // must NOT trigger the "download needed" hint.
        val zuluDoc = doc(
            listOf(PaperPageText(1, usedOcr = true, lines = listOf(line(1, 1, "UMBUZO 1"))))
        )
        assertTrue(AiQuestionFinder.usesLanguageWithoutTesseractFile(zuluDoc, "IsiZulu_HL_P1.pdf"))
        AiKeyStoreManager.triggerTesseractHintOnceIfNeeded(
            context,
            languageHasNoTesseractFile = AiQuestionFinder.usesLanguageWithoutTesseractFile(zuluDoc, "IsiZulu_HL_P1.pdf")
        )
        assertFalse(AiKeyStoreManager.refreshState(context).tesseractHintVisible)

        // When English is downloaded, every language without its own Tesseract file uses "eng"
        File(tessDir, "eng.traineddata").writeBytes(ByteArray(128) { 1 })
        TesseractOcrManager.refreshState(context)

        for (code in listOf("zu", "xh", "nso", "st", "tn", "ve", "ts", "other", "afr")) {
            assertEquals("Expected eng fallback for $code", "eng", TesseractOcrManager.resolveLanguageSpecForPaper(context, code))
        }

        // Hint is never shown when English is downloaded either
        AiKeyStoreManager.triggerTesseractHintOnceIfNeeded(context, languageHasNoTesseractFile = false)
        assertFalse(AiKeyStoreManager.refreshState(context).tesseractHintVisible)

        // When Afrikaans is also downloaded, Afrikaans uses afr+eng while unsupported SA languages still use eng
        File(tessDir, "afr.traineddata").writeBytes(ByteArray(128) { 2 })
        TesseractOcrManager.refreshState(context)
        assertEquals("afr+eng", TesseractOcrManager.resolveLanguageSpecForPaper(context, "afr"))
        assertEquals("eng", TesseractOcrManager.resolveLanguageSpecForPaper(context, "other"))
        assertEquals("eng", TesseractOcrManager.resolveLanguageSpecForPaper(context, "zu"))
        assertTrue(TesseractOcrManager.isLanguageDownloaded(context, TesseractLanguage.ENGLISH))
    }
}
