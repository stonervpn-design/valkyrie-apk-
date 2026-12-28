package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * FlipperOcr reads the Flipper's on-screen text-input field off the mirror framebuffer by matching
 * each rendered glyph against the baked FontSecondary bitmaps. These tests exercise the pure logic:
 *
 *  - match(): the documented disambiguations that bitmap-overlap alone can't make — same-bitmap
 *    glyphs told apart by baseline height ('-' vs '_'), and the exact 1px bar 'l'/'I' tie broken by
 *    the lowercase bias.
 *  - read(): a render -> OCR round-trip. The renderer rebuilds a 128x64 1-bit framebuffer in the
 *    exact layout FlipperOcr.on() reads, placing each glyph at the FontSecondary baseline. The glyph
 *    bitmaps below are transcribed from FlipperOcr's own font table (code shown per glyph), so a
 *    pass proves segmentation, spacing and the cursor-bar skip — not the font data, which comes from
 *    firmware and is UNVERIFIED against a live device.
 */
class FlipperOcrTest {
    @Before fun setup() = FlipperOcr.ensureLoaded()

    // ---- match(): disambiguation that depends on more than bitmap overlap ----

    @Test fun tellsHyphenFromUnderscore() {
        // identical 5x1 bitmap; only where it sits on the line differs (hyphen mid-line, underscore on
        // the baseline). bottomRel is what separates them.
        assertEquals('-', FlipperOcr.match(FlipperOcr.Glyph(5, 1, intArrayOf(0b11111), -3)))
        assertEquals('_', FlipperOcr.match(FlipperOcr.Glyph(5, 1, intArrayOf(0b11111), 0)))
    }

    @Test fun prefersLowercaseLForBareBar() {
        // 'l' (108) and 'I' (73) are the identical 1x7 bar; the lowercase bias breaks the tie to 'l'.
        assertEquals('l', FlipperOcr.match(FlipperOcr.Glyph(1, 7, IntArray(7) { 1 }, 0)))
    }

    @Test fun readsSinglePixelAsDot() {
        assertEquals('.', FlipperOcr.match(FlipperOcr.Glyph(1, 1, intArrayOf(1), 0)))
    }

    // ---- read(): render -> OCR round-trip ----

    private val BASE = 17
    private val fb = ByteArray(128 * 8)
    private fun px(x: Int, y: Int) {
        if (x in 0..127 && y in 0..63) {
            val i = (y shr 3) * 128 + x
            fb[i] = (fb[i].toInt() or (1 shl (y and 7))).toByte()
        }
    }

    private class G(val w: Int, val h: Int, val bottomRel: Int, val rows: IntArray)

    // bit c of each row = pixel at column c (LSB = leftmost); rows top-first. From FlipperOcr's font.
    private val font = mapOf(
        'h' to G(4, 7, 0, intArrayOf(1, 1, 7, 9, 9, 9, 9)),
        'e' to G(4, 5, 0, intArrayOf(6, 9, 15, 1, 6)),
        'l' to G(1, 7, 0, intArrayOf(1, 1, 1, 1, 1, 1, 1)),
        'o' to G(4, 5, 0, intArrayOf(6, 9, 9, 9, 6)),
        't' to G(3, 7, 0, intArrayOf(2, 2, 7, 2, 2, 2, 2)),
        's' to G(3, 5, 0, intArrayOf(6, 1, 2, 4, 3)),
        '_' to G(5, 1, 0, intArrayOf(31)),
        '1' to G(2, 7, 0, intArrayOf(2, 3, 2, 2, 2, 2, 2)),
        '2' to G(5, 7, 0, intArrayOf(14, 17, 16, 8, 4, 2, 31)),
        '3' to G(5, 7, 0, intArrayOf(14, 17, 16, 12, 16, 17, 14)),
    )

    /** Draw [s] into fb starting near the field's left edge; glyphs advance by width + a 1px gap, a
     *  space by the font's blank advance (>= 3px, which is how read() reconstructs spaces). */
    private fun render(s: String): ByteArray {
        java.util.Arrays.fill(fb, 0)
        var pen = 4
        for (ch in s) {
            if (ch == ' ') { pen += 4; continue }
            val g = font[ch] ?: error("no glyph for '$ch'")
            val top = (BASE + g.bottomRel) - (g.h - 1)
            for (r in 0 until g.h) for (c in 0 until g.w) if ((g.rows[r] shr c) and 1 == 1) px(pen + c, top + r)
            pen += g.w + 1
        }
        return fb
    }

    @Test fun readsLowercaseWord() = assertEquals("hello", FlipperOcr.read(render("hello")))

    @Test fun readsFilenameWithUnderscoreAndDigits() = assertEquals("test_123", FlipperOcr.read(render("test_123")))

    @Test fun reconstructsSpaceFromWideGap() = assertEquals("1 2", FlipperOcr.read(render("1 2")))

    @Test fun skipsCursorBar() {
        render("12")
        for (y in 9..17) px(15, y)   // the Flipper's 1px-wide, 9-tall text cursor must not read as a glyph
        assertEquals("12", FlipperOcr.read(fb))
    }
}
