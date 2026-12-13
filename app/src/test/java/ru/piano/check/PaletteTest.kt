package ru.piano.check

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class PaletteTest {
    @Test fun smallLabelsHaveEnoughContrast() {
        fun check(text: Color, fill: Color) {
            val a = text.luminance() + .05f
            val b = fill.luminance() + .05f
            val contrast = maxOf(a, b) / minOf(a, b)
            assertTrue("$text on $fill: $contrast", contrast >= 4.5f)
        }
        check(Plum, Beak)
        check(Ink, Beret)
        for (fill in listOf(Color.White, Ivory, Sunshine, Background, Lilac, LilacStrong)) {
            check(Accent, fill)
            check(Muted, fill)
        }
    }
}
