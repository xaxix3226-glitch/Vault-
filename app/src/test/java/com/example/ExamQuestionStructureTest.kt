package com.example

import com.example.data.util.ExamQuestionParser
import com.example.data.util.RichExamTextFormatter
import com.example.data.util.TextNormalizationUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExamQuestionStructureTest {

    @Test
    fun test1_mainHeadingStemShownOnceAndNestedLevelsIndentedWithMarksPreserved() {
        val raw = """
            QUESTION 3
            A car of mass 1200 kg starts from rest on a horizontal road.
            The data below shows its velocity over 4 seconds.
            Time (s)	Velocity (m/s)
            0	0
            4	12
            [[picture:car_diagram.png|Free body diagram]]
            3. Define acceleration. (2)
            3.1 Calculate the acceleration during the first 4 seconds. (3)
            3.1.1 State the formula used. (1)
            (a) Draw a vector arrow on the diagram. (2)
            (i) Label the net force clearly. (1)
        """.trimIndent()

        val parsed = ExamQuestionParser.parseExamDocument(raw)
        assertEquals(1, parsed.sections.size)
        val sec = parsed.sections.first()
        assertEquals(listOf("QUESTION 3"), sec.headingLines.map { it.second.trim() })
        assertTrue(sec.stemLines.any { it.second.contains("car of mass 1200 kg") })
        assertTrue(sec.stemLines.any { it.second.contains("[[picture:car_diagram.png") })
        assertEquals(5, sec.parts.size)

        // Indentation strictly increases across levels: 3 > 3.1 > 3.1.1 > (a) > (i)
        assertEquals(listOf("3", "3.1", "3.1.1", "(a)", "(i)"), sec.parts.map { it.canonicalId })
        assertEquals(listOf(0, 1, 2, 3, 4), sec.parts.map { it.indentStep })
        assertTrue(parsed.numberingNotices.isEmpty())

        val html = RichExamTextFormatter.buildOfflineHtml(rawText = raw, autoDetectMath = true)
        // Stem appears ONCE at the top, never repeated inside parts
        val stemMarker = "A car of mass 1200 kg"
        assertEquals(1, html.split(stemMarker).size - 1)
        // Optional marks text preserved verbatim
        assertTrue(html.contains("(2)"))
        assertTrue(html.contains("(3)"))
        assertTrue(html.contains("data-indent=\"0\""))
        assertTrue(html.contains("data-indent=\"4\""))
        assertTrue(html.contains("file:///sv_media/car_diagram.png"))
    }

    @Test
    fun test2_continuationLinesTablesPicturesAndMathStayInsideOwningPart() {
        val raw = """
            QUESTION 1
            1.1 Solve for x:
            1.1.2 5x^2 + 2 = -9x
            (correct to TWO decimal places)
            1.1.5 \sqrt{\sqrt{\frac{1}{x}} + 2}
                = \frac{1}{\sqrt{x}}
            1.2 Analyse the measurements below:
            | Mass | Speed |
            | --- | --- |
            | 2 kg | 5 m/s |
            [[picture:part12_graph.png|Velocity graph]]
            - Comment on the gradient
            1.3 State the conclusion.
        """.trimIndent()

        val parsed = ExamQuestionParser.parseExamDocument(raw)
        val sec = parsed.sections.first()
        assertEquals(5, sec.parts.size)

        val p112 = sec.parts[1]
        assertEquals("1.1.2", p112.canonicalId)
        assertEquals(2, p112.contentLines.size)
        assertTrue(p112.contentLines[1].second.contains("(correct to TWO decimal places)"))

        val p115 = sec.parts[2]
        assertEquals("1.1.5", p115.canonicalId)
        assertEquals(2, p115.contentLines.size)
        assertTrue(p115.contentLines[1].second.contains("= \\frac{1}{\\sqrt{x}}"))

        val p12 = sec.parts[3]
        assertEquals("1.2", p12.canonicalId)
        assertTrue(p12.contentLines.any { it.second.contains("| Mass | Speed |") })
        assertTrue(p12.contentLines.any { it.second.contains("[[picture:part12_graph.png") })
        assertTrue(p12.contentLines.any { it.second.contains("Comment on the gradient") })

        val html = RichExamTextFormatter.buildOfflineHtml(rawText = raw, autoDetectMath = true)
        val part12Section = html.substringAfter("data-part=\"1.2\"").substringBefore("data-part=\"1.3\"")
        assertTrue(part12Section.contains("exam-part-body"))
        assertTrue(part12Section.contains("<table class=\"sv-table\">"))
        assertTrue(part12Section.contains("file:///sv_media/part12_graph.png"))
        assertTrue(part12Section.contains("bullet-row"))
    }

    @Test
    fun test3_similarPartWordingKeptSeparateAndWholeQuestionDuplicateComparison() {
        val qA = """
            QUESTION 3
            Study the diagram of a nephron below.
            3.1 Name the structure labelled A. (1)
            3.2 Name the structure labelled A. (2)
        """.trimIndent()
        val parsed = ExamQuestionParser.parseExamDocument(qA)
        assertEquals(2, parsed.sections.first().parts.size)
        assertEquals("3.1", parsed.sections.first().parts[0].canonicalId)
        assertEquals("3.2", parsed.sections.first().parts[1].canonicalId)
        assertTrue(parsed.numberingNotices.isEmpty())

        // Same stem, different parts -> NOT a duplicate
        val qB = """
            QUESTION 3
            Study the diagram of a nephron below.
            3.1 Name the blood vessel entering B. (1)
            3.2 State the process occurring at C. (2)
        """.trimIndent()
        assertNotEquals(
            TextNormalizationUtils.normalizeForDuplicateCheck(qA),
            TextNormalizationUtils.normalizeForDuplicateCheck(qB)
        )

        // Exact same whole question -> IS a duplicate regardless of whitespace/case
        val qACopy = qA.lowercase().replace("  ", " ")
        assertEquals(
            TextNormalizationUtils.normalizeForDuplicateCheck(qA),
            TextNormalizationUtils.normalizeForDuplicateCheck(qACopy)
        )
    }

    @Test
    fun test4_numberingGapsAndRepeatsDetectedAccuratelyWithRomanDisambiguation() {
        val gappedAndRepeated = """
            QUESTION 3
            3.1 First part
            3.2 Second part
            3.2 Repeated part
            3.4 Skipped 3.3
        """.trimIndent()

        val parsed = ExamQuestionParser.parseExamDocument(gappedAndRepeated)
        val msgs = parsed.numberingNotices.map { it.message }
        assertTrue(msgs.contains("3.2 appears twice"))
        assertTrue(msgs.contains("Numbering skips from 3.2 to 3.4"))

        // Letter continuity (g)->(h)->(i) must NOT misclassify (i) as Roman 1 or emit a false notice
        val letterContinuity = """
            QUESTION 2
            (g) Option G
            (h) Option H
            (i) Option I
            (j) Option J
        """.trimIndent()
        val parsedLetters = ExamQuestionParser.parseExamDocument(letterContinuity)
        assertTrue(parsedLetters.numberingNotices.isEmpty())
        assertEquals(listOf(0, 0, 0, 0), parsedLetters.sections.first().parts.map { it.indentStep })
    }

    @Test
    fun test5_splitMultipleMainQuestionsWithoutSplittingSingleQuestionOrPlainList() {
        val multiMain = """
            QUESTION 3
            A block slides down a 30° slope.
            3.1 Draw a labelled force diagram.
            3.2 Calculate the acceleration.

            QUESTION 4
            Two charges +3 nC and -5 nC are 20 mm apart.
            4.1 State Coulomb's law.
            4.2 Calculate the net force.
        """.trimIndent()

        val split = ExamQuestionParser.splitMainQuestions(multiMain)
        assertEquals(2, split.size)
        assertEquals("QUESTION 3", split[0].headingLines.first().second.trim())
        assertEquals(listOf("3.1", "3.2"), split[0].parts.map { it.canonicalId })
        assertTrue(split[0].rawSourceSlice.contains("A block slides"))
        assertFalse(split[0].rawSourceSlice.contains("QUESTION 4"))

        assertEquals("QUESTION 4", split[1].headingLines.first().second.trim())
        assertEquals(listOf("4.1", "4.2"), split[1].parts.map { it.canonicalId })

        // Single Q3 with sub-parts must NOT split
        val singleQ = """
            Q3
            3.1 First
            3.2 Second
        """.trimIndent()
        assertEquals(1, ExamQuestionParser.splitMainQuestions(singleQ).size)

        // Plain inline numbered list ("1. ...", "2. ...") without standalone headings must NOT split
        val plainList = """
            Consider these steps:
            1. Heat the beaker.
            2. Measure the temperature.
            3. Record the colour change.
        """.trimIndent()
        assertEquals(1, ExamQuestionParser.splitMainQuestions(plainList).size)
    }

    @Test
    fun test6_typedAnswerMismatchBannerAndAnswerSplitting() {
        val questionText = """
            QUESTION 3
            3.1 Solve for x.
            3.2 Hence find y.
        """.trimIndent()
        val answerText = """
            3.1 x = 4
            3.3 y = 9
        """.trimIndent()

        val mismatches = ExamQuestionParser.checkAnswerNumberMismatch(questionText, answerText)
        assertEquals(listOf("Answer has 3.3 but the question has no 3.3"), mismatches)

        val ansHtml = RichExamTextFormatter.buildOfflineHtml(
            rawText = answerText,
            autoDetectMath = true,
            isAnswerPage = true
        )
        assertTrue(ansHtml.contains("<div class=\"sv-answer-banner\">ANSWER</div>"))
        assertTrue(ansHtml.contains("data-part=\"3.1\""))

        // Split answer partitioning matches QUESTION 3 / QUESTION 4 cleanly and refuses ambiguous copies
        val splitQs = ExamQuestionParser.splitMainQuestions(
            "QUESTION 3\n3.1 A\nQUESTION 4\n4.1 B"
        )
        val combinedAns = "3.1 Sol A\n4.1 Sol B"
        val partitioned = ExamQuestionParser.partitionAnswerForSplitQuestions(splitQs, combinedAns)
        assertEquals("3.1 Sol A", partitioned[0])
        assertEquals("4.1 Sol B", partitioned[1])

        val ambiguousAns = "The answer is 42."
        val safeNullPartition = ExamQuestionParser.partitionAnswerForSplitQuestions(splitQs, ambiguousAns)
        assertNull(safeNullPartition[0])
        assertNull(safeNullPartition[1])
    }

    @Test
    fun test7_joinBrokenLinesRespectsExamHeadingsSubPartsAndDecimalUnits() {
        val raw = """
            Q3
            Calculate the resultant force acting
            on the trolley of mass
            2.5 kg moving east.
            3.1 Show all forces (2)
            3.2 Determine the acceleration:
            3.2.1 Horizontal component
            (a) Along the slope
            (i) Using trigonometry
        """.trimIndent()

        val (joined, changed) = TextNormalizationUtils.joinBrokenLines(raw)
        assertTrue(changed)
        val lines = joined.split('\n')
        assertEquals("Q3", lines[0])
        assertEquals(
            "Calculate the resultant force acting on the trolley of mass 2.5 kg moving east.",
            lines[1]
        )
        assertEquals("3.1 Show all forces (2)", lines[2])
        assertEquals("3.2 Determine the acceleration:", lines[3])
        assertEquals("3.2.1 Horizontal component", lines[4])
        assertEquals("(a) Along the slope", lines[5])
        assertEquals("(i) Using trigonometry", lines[6])
    }

    @Test
    fun test8_lineNumbersPreservedInsideNestedPartsAndPlainTextBypassesStructure() {
        val raw = """
            QUESTION 5
            A stone is thrown vertically upward.
            5.1 State the acceleration at max height.
            5.2 Calculate \frac{v_f - v_i}{t}
            at line five.
        """.trimIndent()

        val html = RichExamTextFormatter.buildOfflineHtml(
            rawText = raw,
            autoDetectMath = true,
            showAsPlainText = false,
            forLivePreview = true
        )
        // Line 4 in raw is "5.2 Calculate \frac{v_f - v_i}{t}" -> data-line="4"
        assertTrue(html.contains("data-line=\"4\""))

        //Plain text mode preserves literal text without structural exam wrapping or KaTeX
        val plainHtml = RichExamTextFormatter.buildOfflineHtml(
            rawText = raw,
            autoDetectMath = true,
            showAsPlainText = true
        )
        assertFalse(plainHtml.contains("class=\"exam-part\""))
        assertFalse(plainHtml.contains("class=\"math-span\""))
        assertTrue(plainHtml.contains("5.2 Calculate \\frac{v_f - v_i}{t}"))
    }
}
