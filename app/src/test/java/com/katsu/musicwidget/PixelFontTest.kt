package com.katsu.musicwidget

import com.katsu.musicwidget.render.PixelFont
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelFontTest {

    @Test fun printableAsciiIsCovered() {
        val missing = (32..126).map { it.toChar() }.filterNot { PixelFont.supports(it) }
        assertTrue("missing glyphs: $missing", missing.isEmpty())
    }

    @Test fun shortTextIsOneLine() {
        assertEquals(listOf("Blinding Lights"), PixelFont.layout("Blinding Lights", 200, 2))
    }

    @Test fun wrapsOnWordBoundary() {
        // 11 chars per line = 65 cells
        assertEquals(listOf("Blinding", "Lights"), PixelFont.layout("Blinding Lights", 65, 2))
    }

    @Test fun ellipsizesLastLine() {
        val lines = PixelFont.layout("A very long track title that will not fit", 59, 2)
        assertEquals(2, lines.size)
        assertTrue(lines.last().endsWith("…"))
        assertTrue(lines.all { PixelFont.cellWidth(it) <= 59 })
    }

    @Test fun ellipsizesSingleLine() {
        val lines = PixelFont.layout("Bohemian Rhapsody", 47, 1)
        assertEquals(listOf("Bohemia…"), lines)
    }
}
