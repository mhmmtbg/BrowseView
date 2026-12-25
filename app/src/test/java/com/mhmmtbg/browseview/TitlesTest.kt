package com.mhmmtbg.browseview

import com.mhmmtbg.browseview.browser.TileColors
import com.mhmmtbg.browseview.browser.Titles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TitlesTest {
    @Test fun cleansTitles() {
        assertEquals("Düşüş", Titles.clean("Düşüş izle | Hdfilmcehennemi | Film izle"))
        assertEquals("Kedi videosu", Titles.clean("Kedi videosu - YouTube"))
        assertEquals("Spider-Man", Titles.clean("Spider-Man"))
        assertEquals("izle", Titles.clean("izle"))
        assertEquals("", Titles.clean("  "))
    }

    private fun lum(c: Int): Double {
        fun f(v: Int): Double { val s = v / 255.0; return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4) }
        return 0.2126 * f((c shr 16) and 255) + 0.7152 * f((c shr 8) and 255) + 0.0722 * f(c and 255)
    }

    /** Hangi renk gelirse gelsin kart üzerindeki beyaz yazı okunur kalmalı (WCAG AA). */
    @Test fun tilesKeepWhiteTextReadable() {
        for (r in 0..255 step 17) for (g in 0..255 step 17) for (b in 0..255 step 17) {
            val c = TileColors.tone((255 shl 24) or (r shl 16) or (g shl 8) or b)
            assertTrue("$r,$g,$b", 1.05 / (lum(c) + 0.05) >= 4.5)
        }
        for (h in listOf("youtube.com", "a.com", "haber7.com", "ş.com")) assertTrue(1.05 / (lum(TileColors.fallback(h)) + 0.05) >= 4.5)
    }

    @Test fun dominantIgnoresGreyAndTransparent() {
        assertNull(TileColors.dominant(IntArray(100) { 0xFFEEEEEE.toInt() }))
        assertNull(TileColors.dominant(IntArray(100) { 0x00FF0000 }))
        assertEquals(0xFFFF0000.toInt(), TileColors.dominant(IntArray(100) { if (it < 40) 0xFFFF0000.toInt() else 0xFFFFFFFF.toInt() }))
    }
}
