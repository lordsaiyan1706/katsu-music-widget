package com.katsu.musicwidget.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import java.text.Normalizer

/**
 * A hand-drawn 5×7 monospaced bitmap font (with 2 rows of descenders), used for
 * everything shown on the widget "display". Rendering is done into bitmaps so
 * the pixel look is exact on every launcher, independent of font support in
 * RemoteViews.
 *
 * Characters outside the glyph table are first reduced to their base letter
 * (é → e, ø → o). If a string still contains unsupported characters (CJK,
 * Cyrillic, …) the whole line falls back to the system monospace font, drawn
 * on the same baseline grid so the layout stays stable.
 */
object PixelFont {

    const val COLS = 5
    const val ROWS = 9          // 7 cap-height rows + 2 descender rows
    const val ADVANCE = 6       // 5 columns + 1 column spacing

    const val GLYPH_SPEAKER = '\uE000'
    const val GLYPH_HEADPHONES = '\uE001'
    const val GLYPH_BLUETOOTH = '\uE002'
    const val GLYPH_CAST = '\uE003'

    /** Each glyph is up to 9 space-separated rows of 5 cells; '#' = lit. */
    private val GLYPHS: Map<Char, String> = mapOf(
        ' ' to "",
        'A' to ".###. #...# #...# ##### #...# #...# #...#",
        'B' to "####. #...# #...# ####. #...# #...# ####.",
        'C' to ".###. #...# #.... #.... #.... #...# .###.",
        'D' to "####. #...# #...# #...# #...# #...# ####.",
        'E' to "##### #.... #.... ####. #.... #.... #####",
        'F' to "##### #.... #.... ####. #.... #.... #....",
        'G' to ".###. #...# #.... #.### #...# #...# .####",
        'H' to "#...# #...# #...# ##### #...# #...# #...#",
        'I' to ".###. ..#.. ..#.. ..#.. ..#.. ..#.. .###.",
        'J' to "..### ...#. ...#. ...#. ...#. #..#. .##..",
        'K' to "#...# #..#. #.#.. ##... #.#.. #..#. #...#",
        'L' to "#.... #.... #.... #.... #.... #.... #####",
        'M' to "#...# ##.## #.#.# #.#.# #...# #...# #...#",
        'N' to "#...# #...# ##..# #.#.# #..## #...# #...#",
        'O' to ".###. #...# #...# #...# #...# #...# .###.",
        'P' to "####. #...# #...# ####. #.... #.... #....",
        'Q' to ".###. #...# #...# #...# #.#.# #..#. .##.#",
        'R' to "####. #...# #...# ####. #.#.. #..#. #...#",
        'S' to ".#### #.... #.... .###. ....# ....# ####.",
        'T' to "##### ..#.. ..#.. ..#.. ..#.. ..#.. ..#..",
        'U' to "#...# #...# #...# #...# #...# #...# .###.",
        'V' to "#...# #...# #...# #...# #...# .#.#. ..#..",
        'W' to "#...# #...# #...# #.#.# #.#.# #.#.# .#.#.",
        'X' to "#...# #...# .#.#. ..#.. .#.#. #...# #...#",
        'Y' to "#...# #...# .#.#. ..#.. ..#.. ..#.. ..#..",
        'Z' to "##### ....# ...#. ..#.. .#... #.... #####",
        'a' to "..... ..... .###. ....# .#### #...# .####",
        'b' to "#.... #.... #.##. ##..# #...# #...# ####.",
        'c' to "..... ..... .###. #.... #.... #...# .###.",
        'd' to "....# ....# .##.# #..## #...# #...# .####",
        'e' to "..... ..... .###. #...# ##### #.... .###.",
        'f' to "..##. .#..# .#... ###.. .#... .#... .#...",
        'g' to "..... ..... .#### #...# #...# #...# .#### ....# .###.",
        'h' to "#.... #.... #.##. ##..# #...# #...# #...#",
        'i' to "..#.. ..... .##.. ..#.. ..#.. ..#.. .###.",
        'j' to "...#. ..... ..##. ...#. ...#. ...#. ...#. #..#. .##..",
        'k' to "#.... #.... #..#. #.#.. ##... #.#.. #..#.",
        'l' to ".##.. ..#.. ..#.. ..#.. ..#.. ..#.. .###.",
        'm' to "..... ..... ##.#. #.#.# #.#.# #.#.# #.#.#",
        'n' to "..... ..... #.##. ##..# #...# #...# #...#",
        'o' to "..... ..... .###. #...# #...# #...# .###.",
        'p' to "..... ..... ####. #...# #...# #...# ####. #.... #....",
        'q' to "..... ..... .#### #...# #...# #...# .#### ....# ....#",
        'r' to "..... ..... #.##. ##..# #.... #.... #....",
        's' to "..... ..... .###. #.... .###. ....# ####.",
        't' to ".#... .#... ###.. .#... .#... .#..# ..##.",
        'u' to "..... ..... #...# #...# #...# #..## .##.#",
        'v' to "..... ..... #...# #...# #...# .#.#. ..#..",
        'w' to "..... ..... #...# #...# #.#.# #.#.# .#.#.",
        'x' to "..... ..... #...# .#.#. ..#.. .#.#. #...#",
        'y' to "..... ..... #...# #...# #...# #...# .#### ....# .###.",
        'z' to "..... ..... ##### ...#. ..#.. .#... #####",
        '0' to ".###. #...# #..## #.#.# ##..# #...# .###.",
        '1' to "..#.. .##.. ..#.. ..#.. ..#.. ..#.. .###.",
        '2' to ".###. #...# ....# ...#. ..#.. .#... #####",
        '3' to "##### ...#. ..#.. ...#. ....# #...# .###.",
        '4' to "...#. ..##. .#.#. #..#. ##### ...#. ...#.",
        '5' to "##### #.... ####. ....# ....# #...# .###.",
        '6' to "..##. .#... #.... ####. #...# #...# .###.",
        '7' to "##### ....# ...#. ..#.. .#... .#... .#...",
        '8' to ".###. #...# #...# .###. #...# #...# .###.",
        '9' to ".###. #...# #...# .#### ....# ...#. .##..",
        '!' to "..#.. ..#.. ..#.. ..#.. ..#.. ..... ..#..",
        '"' to ".#.#. .#.#. .#.#.",
        '#' to ".#.#. .#.#. ##### .#.#. ##### .#.#. .#.#.",
        '$' to "..#.. .#### #.#.. .###. ..#.# ####. ..#..",
        '%' to "##... ##..# ...#. ..#.. .#... #..## ...##",
        '&' to ".##.. #..#. #.#.. .#... #.#.# #..#. .##.#",
        '\'' to "..#.. ..#.. .#...",
        '(' to "...#. ..#.. .#... .#... .#... ..#.. ...#.",
        ')' to ".#... ..#.. ...#. ...#. ...#. ..#.. .#...",
        '*' to "..... ..#.. #.#.# .###. #.#.# ..#..",
        '+' to "..... ..#.. ..#.. ##### ..#.. ..#..",
        ',' to "..... ..... ..... ..... ..... .##.. ..#.. .#...",
        '-' to "..... ..... ..... ##### ",
        '.' to "..... ..... ..... ..... ..... .##.. .##..",
        '/' to "..... ....# ...#. ..#.. .#... #....",
        ':' to "..... .##.. .##.. ..... .##.. .##..",
        ';' to "..... .##.. .##.. ..... .##.. ..#.. .#...",
        '<' to "...#. ..#.. .#... #.... .#... ..#.. ...#.",
        '=' to "..... ..... ##### ..... #####",
        '>' to ".#... ..#.. ...#. ....# ...#. ..#.. .#...",
        '?' to ".###. #...# ....# ...#. ..#.. ..... ..#..",
        '@' to ".###. #...# ....# .##.# #.#.# #.#.# .###.",
        '[' to ".###. .#... .#... .#... .#... .#... .###.",
        '\\' to "..... #.... .#... ..#.. ...#. ....#",
        ']' to ".###. ...#. ...#. ...#. ...#. ...#. .###.",
        '^' to "..#.. .#.#. #...#",
        '_' to "..... ..... ..... ..... ..... ..... #####",
        '`' to ".#... ..#.. ...#.",
        '{' to "...#. ..#.. ..#.. .#... ..#.. ..#.. ...#.",
        '|' to "..#.. ..#.. ..#.. ..#.. ..#.. ..#.. ..#..",
        '}' to ".#... ..#.. ..#.. ...#. ..#.. ..#.. .#...",
        '~' to "..... ..... .#... #.#.# ...#.",
        '…' to "..... ..... ..... ..... ..... ..... #.#.#",
        '▶' to "#.... ##... ###.. ####. ###.. ##... #....",
        '⏸' to "..... ##.## ##.## ##.## ##.## ##.##",
        // Private-use glyphs: output device indicator.
        GLYPH_SPEAKER to "...#. ..##. ###.# ###.. ###.# ..##. ...#.",
        GLYPH_HEADPHONES to ".###. #...# #...# #...# ##.## ##.## ##.##",
        GLYPH_BLUETOOTH to "..#.. ..##. #.#.# .###. #.#.# ..##. ..#..",
        GLYPH_CAST to "##### ....# #...# ##..# ..#.# #.#.# ...##",
        '■' to "..... ##### ##### ##### ##### #####",
        '•' to "..... ..... .###. .###. .###.",
        '·' to "..... ..... ..... ..#..",
        '’' to "..#.. ..#.. .#...",
        '‘' to "..#.. .#... .#...",
        '“' to ".#.#. #.#.. #.#..",
        '”' to ".#.#. .#.#. #.#..",
        '–' to "..... ..... ..... ##### ",
        '—' to "..... ..... ..... ##### ",
    )

    /** Glyphs decoded into 9 row bitmasks (bit 4 = leftmost column). */
    private val masks: Map<Char, IntArray> = GLYPHS.mapValues { (_, art) -> decode(art) }

    private fun decode(art: String): IntArray {
        val rows = IntArray(ROWS)
        art.split(' ').filter { it.isNotEmpty() }.forEachIndexed { r, row ->
            if (r < ROWS) {
                var bits = 0
                row.forEachIndexed { c, ch -> if (ch == '#') bits = bits or (1 shl (COLS - 1 - c)) }
                rows[r] = bits
            }
        }
        return rows
    }

    fun supports(c: Char): Boolean = masks.containsKey(c)

    /** Reduce accented Latin characters to their base glyph where possible. */
    fun normalize(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            when {
                supports(ch) -> sb.append(ch)
                ch == ' ' || ch == '\t' -> sb.append(' ')
                ch == 'ß' -> sb.append("ss")
                ch == 'ø' -> sb.append('o')
                ch == 'Ø' -> sb.append('O')
                ch == 'æ' -> sb.append("ae")
                ch == 'Æ' -> sb.append("AE")
                ch == 'ł' -> sb.append('l')
                ch == 'Ł' -> sb.append('L')
                else -> {
                    val base = Normalizer.normalize(ch.toString(), Normalizer.Form.NFD)
                        .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
                    if (base.isNotEmpty() && base.all { supports(it) }) sb.append(base) else sb.append(ch)
                }
            }
        }
        return sb.toString()
    }

    fun isFullySupported(text: String): Boolean = text.all { supports(it) }

    /** Width in cells of [text]; the last glyph's spacing column is trimmed. */
    fun cellWidth(text: String): Int = if (text.isEmpty()) 0 else text.length * ADVANCE - 1

    /**
     * Fit [text] into [maxCells] columns over at most [maxLines] lines,
     * wrapping on spaces and ending with an ellipsis when it does not fit.
     */
    fun layout(text: String, maxCells: Int, maxLines: Int): List<String> {
        val maxChars = ((maxCells + 1) / ADVANCE).coerceAtLeast(1)
        val clean = text.trim().replace(Regex("\\s+"), " ")
        if (clean.length <= maxChars) return listOf(clean)
        val lines = ArrayList<String>()
        var rest = clean
        while (rest.isNotEmpty() && lines.size < maxLines) {
            val last = lines.size == maxLines - 1
            if (rest.length <= maxChars) {
                lines += rest; rest = ""; break
            }
            if (last) {
                lines += rest.take(maxChars - 1).trimEnd() + "…"
                rest = ""
            } else {
                var cut = rest.lastIndexOf(' ', maxChars)
                if (cut < maxChars / 2) cut = maxChars
                lines += rest.substring(0, cut).trimEnd()
                rest = rest.substring(cut).trimStart()
            }
        }
        return lines
    }

    /** True when [text] fits in [maxWidthPx] over [maxLines] without being ellipsized. */
    fun fits(text: String, dot: Int, maxWidthPx: Int, maxLines: Int): Boolean {
        val n = normalize(text).trim()
        val lines = layout(n, (maxWidthPx / dot.coerceAtLeast(1)).coerceAtLeast(ADVANCE), maxLines)
        return !(lines.lastOrNull()?.endsWith("…") == true && !n.endsWith("…"))
    }

    /** Render [text] on one line with no width limit (the source strip for scrolling). */
    fun renderStrip(text: String, dot: Int, color: Int = 0xFFE6E6E6.toInt(), densityDpi: Int = 0): Bitmap {
        val n = normalize(text).trim().replace(Regex("\\s+"), " ")
        return render(n, dot, (cellWidth(n) + ADVANCE) * dot.coerceAtLeast(1), 1, color, densityDpi = densityDpi)
    }

    /**
     * Render [text] to a transparent bitmap.
     *
     * @param dot     size of one font pixel in device pixels (≥ 1)
     * @param maxWidthPx  available width; text is wrapped / ellipsized to fit
     * @param maxLines    1 or more
     * @param color   ARGB of lit pixels
     * @param gapPx   optional gap inside each pixel cell for an LCD dot-matrix look
     */
    fun render(
        text: String,
        dot: Int,
        maxWidthPx: Int,
        maxLines: Int = 1,
        color: Int = 0xFFE6E6E6.toInt(),
        gapPx: Int = 0,
        lineGapDots: Int = 1,
        densityDpi: Int = 0,
    ): Bitmap {
        val d = dot.coerceAtLeast(1)
        val normalized = normalize(text)
        val maxCells = (maxWidthPx / d).coerceAtLeast(ADVANCE)
        val lines = layout(normalized, maxCells, maxLines)
        // Trim descender rows when no line uses them.
        val usesDescenders = lines.any { line -> line.any { ch -> masks[ch]?.let { it[7] != 0 || it[8] != 0 } == true } }
        val rowsPerLine = if (usesDescenders || !lines.all(::isFullySupported)) ROWS else 7
        val widthCells = lines.maxOf { cellWidth(it) }.coerceAtLeast(1)
        val heightCells = lines.size * rowsPerLine + (lines.size - 1) * lineGapDots
        val bmp = Bitmap.createBitmap(widthCells * d, heightCells * d, Bitmap.Config.ARGB_8888)
        if (densityDpi > 0) bmp.density = densityDpi
        val canvas = Canvas(bmp)
        val paint = Paint().apply { this.color = color; isAntiAlias = false }
        lines.forEachIndexed { i, line ->
            val top = i * (rowsPerLine + lineGapDots) * d
            if (isFullySupported(line)) {
                drawLine(canvas, line, 0, top, d, gapPx, paint)
            } else {
                drawFallback(canvas, line, top, d, paint)
            }
        }
        return bmp
    }

    private fun drawLine(canvas: Canvas, line: String, x0: Int, y0: Int, d: Int, gap: Int, paint: Paint) {
        val g = gap.coerceIn(0, d - 1)
        line.forEachIndexed { i, ch ->
            val m = masks[ch] ?: return@forEachIndexed
            val gx = x0 + i * ADVANCE * d
            for (r in 0 until ROWS) {
                val bits = m[r]
                if (bits == 0) continue
                for (c in 0 until COLS) {
                    if (bits and (1 shl (COLS - 1 - c)) != 0) {
                        val l = gx + c * d
                        val t = y0 + r * d
                        canvas.drawRect(l.toFloat(), t.toFloat(), (l + d - g).toFloat(), (t + d - g).toFloat(), paint)
                    }
                }
            }
        }
    }

    /** System-font fallback for scripts the pixel font cannot draw. */
    private fun drawFallback(canvas: Canvas, line: String, top: Int, d: Int, base: Paint) {
        val p = Paint(base).apply {
            isAntiAlias = true
            typeface = Typeface.MONOSPACE
            textSize = 8.6f * d
        }
        val baseline = top + 7 * d - p.descent() * 0.15f
        // Scale horizontally if the system glyphs are wider than the pixel grid allows.
        val avail = canvas.width.toFloat()
        val w = p.measureText(line)
        if (w > avail && w > 0f) p.textScaleX = avail / w
        canvas.drawText(line, 0f, baseline, p)
    }
}
