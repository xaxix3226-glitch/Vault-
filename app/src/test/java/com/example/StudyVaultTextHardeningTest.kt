package com.example

import com.example.data.util.RichExamTextFormatter
import com.example.data.util.TextNormalizationUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyVaultTextHardeningTest {

    @Test
    fun pasteNormalization_preservesMathSymbolsAndCleansOddCharacters() {
        val dirty = "Find\u00A0\u200Bthe \uFB01nal \u201Cforce\u201D \u2212 5 \u00D7 10\u00B2 N\u00B7m at 30\u00B0, \u221A(x) \u2264 \u03C0; R \u2265 4 \u03A9, 2 \u00B5F \u2013 done."
        val cleaned = TextNormalizationUtils.cleanPastedText(dirty)

        assertFalse(cleaned.contains('\u00A0'))
        assertFalse(cleaned.contains('\u200B'))
        assertFalse(cleaned.contains('\uFB01'))
        assertFalse(cleaned.contains('\u201C'))
        assertFalse(cleaned.contains('\u2212'))
        assertTrue(cleaned.contains("final \"force\" - 5 × 10² N·m at 30°, √(x) ≤ π; R ≥ 4 Ω, 2 µF - done."))
    }

    @Test
    fun joinBrokenLines_joinsMidSentenceAndPreservesStructure() {
        val raw = """
            QUESTION 1
            Calculate the resultant force acting
            on the block along the rough
            incline of angle 30°.
            1.1 Show the free-body diagram (all forces).
            1.2 Calculate acceleration:
            - Gravity component
            - Friction force
        """.trimIndent()

        val (joined, changed) = TextNormalizationUtils.joinBrokenLines(raw)
        assertTrue(changed)
        val lines = joined.split('\n')
        assertEquals("QUESTION 1", lines[0])
        assertEquals(
            "Calculate the resultant force acting on the block along the rough incline of angle 30°.",
            lines[1]
        )
        assertEquals("1.1 Show the free-body diagram (all forces).", lines[2])
        assertEquals("1.2 Calculate acceleration:", lines[3])
        assertEquals("- Gravity component", lines[4])
        assertEquals("- Friction force", lines[5])
    }

    @Test
    fun dollarSignsAndCurrencyStayPlainText_whileValidMathRenders() {
        val d = '$'
        val input = "Costs R5 and ${d}10 or ${d}5 and ${d}10, escaped \\${d}9, and ${d}x^2 + 1${d}."
        val html = RichExamTextFormatter.buildOfflineHtml(
            rawText = input,
            autoDetectMath = true,
            forLivePreview = true
        )
        assertFalse(html.contains("""data-tex="5 and""""))
        assertFalse(html.contains("data-tex=\"5 and ${d}10\""))
        assertTrue(html.contains("R5 and ${d}10 or ${d}5 and ${d}10"))
        assertTrue(html.contains("""data-tex="x^2 + 1""""))
    }

    @Test
    fun showAsPlainText_bypassesMathAndFormatting() {
        val d = '$'
        val raw = "${d}x^2 + 1${d} and **bold** and 10^-3"
        val html = RichExamTextFormatter.buildOfflineHtml(
            rawText = raw,
            autoDetectMath = true,
            showAsPlainText = true,
            forLivePreview = true
        )
        assertFalse(html.contains("""class="math-span""""))
        assertFalse(html.contains("<strong>bold</strong>"))
        assertTrue(html.contains(raw))
    }

    @Test
    fun mhchemAndUnitsNormalization_presentInGeneratedHtml() {
        val html = RichExamTextFormatter.buildOfflineHtml(
            rawText = "Balance \\ce{CO2 + H2O -> H2CO3} at 10^-3 M.",
            autoDetectMath = true,
            forLivePreview = false
        )
        assertTrue(html.contains("mhchem.min.js"))
        assertTrue(html.contains("10^{-3}"))
        assertTrue(html.contains("""data-tex="\ce{CO2 + H2O -&gt; H2CO3}""""))
    }

    @Test
    fun tsvAndMarkdownTables_buildResponsiveGridTablesWithOptionalHeaders() {
        val tsvHtml = RichExamTextFormatter.buildOfflineHtml(
            rawText = "**Time (s)**\t**Speed (m/s)**\n0\t0\n2\t10",
            headerRowEnabled = false
        )
        assertTrue(tsvHtml.contains("<table class=\"sv-table\">"))
        assertTrue(tsvHtml.contains("<thead><tr><th>Time (s)</th><th>Speed (m/s)</th></tr></thead>"))
        assertTrue(tsvHtml.contains("<td>10</td>"))

        val mdNoHeaderHtml = RichExamTextFormatter.buildOfflineHtml(
            rawText = "| Mass | Volume |\n| 10g | 5ml |",
            headerRowEnabled = false
        )
        assertFalse(mdNoHeaderHtml.contains("<thead>"))
        assertTrue(mdNoHeaderHtml.contains("<td>Mass</td>"))

        val mdForcedHeaderHtml = RichExamTextFormatter.buildOfflineHtml(
            rawText = "| Mass | Volume |\n| 10g | 5ml |",
            headerRowEnabled = true
        )
        assertTrue(mdForcedHeaderHtml.contains("<thead><tr><th>Mass</th><th>Volume</th></tr></thead>"))
    }

    @Test
    fun picturesAndSecurityLockdown_escapeHtmlAndBlockUnsafeLatex() {
        val html = RichExamTextFormatter.buildOfflineHtml(
            rawText = """
                <script>alert(1)</script>
                \href{https://evil.test}{click}
                [[picture:circuit_01.png|Series circuit]]
            """.trimIndent(),
            autoDetectMath = true,
            forLivePreview = true
        )
        assertFalse(html.contains("<script>alert(1)</script>"))
        assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;"))
        assertTrue(html.contains("src=\"file:///sv_media/circuit_01.png\""))
        assertTrue(html.contains("Series circuit"))
        assertTrue(html.contains("trust: false"))
        assertTrue(html.contains("throwOnError: true"))
        assertTrue(html.contains("\\text{[blocked]}"))
    }

    @Test
    fun precheckStructuralErrors_reportsBracketErrorLineNumbers() {
        val errors = TextNormalizationUtils.precheckStructuralErrors(
            rawText = "Line 1 ok\nLine 2 ok\nLine 3 ok\nSolve \\frac{x+1}{2",
            autoDetectMath = true,
            showAsPlainText = false
        )
        assertEquals(1, errors.size)
        assertEquals(4, errors[0].line)
        assertTrue(errors[0].message.contains("line 4"))
    }

    @Test
    fun patchBlocksJson_generatesValidHashesPerParagraphBlock() {
        val json = RichExamTextFormatter.buildPatchBlocksJson(
            rawText = "First paragraph\n\nSecond paragraph \\frac{1}{2}",
            autoDetectMath = true,
            showAsPlainText = false,
            headerRowEnabled = false
        )
        assertTrue(json.startsWith("["))
        assertTrue(json.contains("\"h\":"))
        assertTrue(json.contains("First paragraph"))
        assertTrue(json.contains("\\frac{1}{2}"))
    }

    @Test
    fun duplicateCheckNormalization_collapsesWhitespaceAndCase() {
        val a = TextNormalizationUtils.normalizeForDuplicateCheck("  Find\u00A0the  Value   of X ")
        val b = TextNormalizationUtils.normalizeForDuplicateCheck("find the value of x")
        assertEquals(a, b)
    }
}
