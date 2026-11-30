package com.notesis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Text boxes with Markdown, LaTeX and their look are drawn, measured and never fail on what is written. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TextBoxRenderTest {
    @Test fun formulasTakeTheRoomTheyNeed() {
        val plain = layoutTex("x", 40f, 0xFF000000.toInt(), display = false)
        val fraction = layoutTex("\\frac{a}{b}", 40f, 0xFF000000.toInt(), display = false)
        val display = layoutTex("\\sum_{i=1}^{n} \\frac{1}{i^2}", 40f, 0xFF000000.toInt(), display = true)
        assertTrue(plain.width > 0f)
        assertTrue(fraction.ascent + fraction.descent > plain.ascent + plain.descent)
        assertTrue(display.ascent + display.descent > fraction.ascent + fraction.descent)
        val matrix = layoutTex("\\begin{pmatrix} 1 & 2 \\\\ 3 & 4 \\end{pmatrix}", 40f, 0xFF000000.toInt(), display = true)
        assertTrue(matrix.ascent + matrix.descent > 80f)
    }

    @Test fun markdownAndMathMakeATallerBox() {
        val plain = textBoxHeight(TextBoxContent("x", markdown = true))
        val math = textBoxHeight(TextBoxContent("\$\$\\int_0^1 \\frac{x^2}{2}\\,dx\$\$", markdown = true))
        assertTrue("$math > $plain", math > plain)
        val table = textBoxHeight(TextBoxContent("| a | b |\n|---|:-:|\n| 1 | \$x\$ |\n| 2 | **y** |", markdown = true))
        assertTrue(table > plain * 2)
    }

    @Test fun spacingAndBorderChangeTheBox() {
        val text = "one line\nanother line\nand a third"
        val base = textBoxHeight(TextBoxContent(text))
        assertTrue(textBoxHeight(TextBoxContent(text, lineSpacing = 2f)) > base)
        assertTrue(textBoxHeight(TextBoxContent(text, paragraphSpacing = 30f)) > base)
        val bordered = renderTextBox(TextBoxContent(text, border = 0xFF000000.toInt(), borderWidth = 6f))
        val unbordered = renderTextBox(TextBoxContent(text))
        assertEquals(unbordered.width + 24, bordered.width)
    }

    @Test fun anythingWrittenIsDrawn() {
        for (source in listOf("\$\\foo{\$", "\$\$\\begin{cases}\$\$", "\$x^\$", "**unclosed", "| a |\n|--|", "```\ncode", "\$\$\nx\n",
            "- [x] done\n  - nested\n1. one\n> quote\n---\n==mark== <u>u</u> [[Note]] \\*literal\\*")) {
            val bitmap = renderTextBox(TextBoxContent(source, markdown = true, align = TextBoxContent.ALIGN_JUSTIFY, indent = 1f))
            assertTrue(bitmap.width > 0 && bitmap.height > 0)
        }
    }

    @Test fun unifiedMetricsContainAllLinesWithoutClipping() {
        val cases = listOf(
            TextBoxContent("Plain English & 한글 테스트 gypjqy", size = 36f),
            TextBoxContent("Italic overhang ffffff WWWW!", size = 40f, italic = true, bold = true),
            TextBoxContent("Tight line spacing\nsecond line gypq\nthird line 한글", size = 34f, lineSpacing = 0.75f),
            TextBoxContent("Indented paragraph with longer words to check margins", size = 32f, indent = 2.5f, paragraphSpacing = 20f),
            TextBoxContent("> Nested quote\n>> Deeper quote\n- [ ] Task item\n  - Nested bullet\n1. Numbered", markdown = true, size = 30f),
            TextBoxContent("```kotlin\nfun helloWorld(name: String) = \"Hello, \$name\"\n```", markdown = true, size = 28f),
            TextBoxContent("| Column One | Column Two | Column Three |\n|---|:---:|---:|\n| Alpha | \$\\frac{a+b}{c+d}\$ | **Bold** |", markdown = true, size = 28f),
            TextBoxContent("Sticky", size = 30f, minSize = 200f, background = 0xFFFFF59D.toInt(), border = 0xFF333333.toInt(), borderWidth = 3.5f),
            TextBoxContent("Wrapped paragraph with multiple lines and centered alignment.", size = 32f, wrapWidth = 260f, align = TextBoxContent.ALIGN_CENTER),
            TextBoxContent((1..40).joinToString("\n") { "Line $it: 한글과 English 혼합 테스트" }, size = 32f, wrapWidth = 420f),
        )
        for (content in cases) {
            val metrics = measureTextBox(content, TEXT_BOX_SCALE)
            val bitmap = renderTextBox(content)
            assertEquals("Bitmap width matches unified metrics", metrics.boxWidthPx, bitmap.width)
            assertEquals("Bitmap height matches unified metrics", metrics.boxHeightPx, bitmap.height)
            assertEquals("textBoxHeight matches unified metrics", metrics.pageHeight, textBoxHeight(content), 0.001f)
            val (pw, ph) = textBoxPageSize(content)
            assertEquals(metrics.pageWidth, pw, 0.001f)
            assertEquals(metrics.pageHeight, ph, 0.001f)

            val pad = kotlin.math.ceil(content.textInset() * TEXT_BOX_SCALE).toFloat()
            for (i in 0 until metrics.layout.lineCount) {
                val left = metrics.textOffsetX + metrics.layout.getLineLeft(i)
                val right = metrics.textOffsetX + metrics.layout.getLineRight(i)
                val top = metrics.textOffsetY + metrics.layout.getLineTop(i)
                val bottom = metrics.textOffsetY + metrics.layout.getLineBottom(i)
                assertTrue("Line $i left ($left) must stay inside box", left >= pad - 0.5f)
                assertTrue("Line $i right ($right) must stay inside box width (${metrics.boxWidthPx})", right <= metrics.boxWidthPx - pad + 1f)
                assertTrue("Line $i top ($top) must stay inside box", top >= 0f)
                assertTrue("Line $i bottom ($bottom) must stay inside box height (${metrics.boxHeightPx})", bottom <= metrics.boxHeightPx + 0.5f)
            }
            bitmap.recycle()
        }
    }
}
