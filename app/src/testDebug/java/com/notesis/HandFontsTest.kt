package com.notesis

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The carried handwriting fonts load, write Korean, English and maths as ink, and dress a text box. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HandFontsTest {
    @Test fun eachFontWritesEverySortOfCharacter() {
        HandFonts.init(RuntimeEnvironment.getApplication())
        for (font in HandFont.entries) {
            assertTrue(font.name, HandFonts.typeface(font) != null)
            val written = HandFonts.write("정적분 Integral ∫₀² x² dx ≤ π", font, 40f, 0f, 1.35f)
            assertTrue(font.name, written.strokes.size > 25)
            assertTrue(font.name, written.width > 300f && written.height in 40f..80f)
            assertTrue(font.name, written.penWidth in 0.6f..12f)
            // Wrapped narrow, it takes more lines.
            assertTrue(HandFonts.write("정적분 Integral ∫₀² x² dx ≤ π", font, 40f, 200f, 1.35f).height > written.height * 1.5f)
        }
        val box = renderTextBox(TextBoxContent("손글씨 상자 Handwritten box", font = HandFont.PEN.family))
        assertTrue(box.width > 100 && box.height > 20)
    }
}
