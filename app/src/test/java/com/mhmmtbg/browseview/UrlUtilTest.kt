package com.mhmmtbg.browseview

import com.mhmmtbg.browseview.browser.UrlUtil
import org.junit.Assert.assertEquals
import org.junit.Test

class UrlUtilTest {
    private val g = "https://www.google.com/search?q=%s"

    @Test fun urls() {
        assertEquals("https://example.com", UrlUtil.toUrl("example.com", g))
        assertEquals("https://sub.example.com.tr/a?b=1", UrlUtil.toUrl("sub.example.com.tr/a?b=1", g))
        assertEquals("http://192.168.1.10:8080", UrlUtil.toUrl("192.168.1.10:8080", g))
        assertEquals("http://localhost:3000", UrlUtil.toUrl("localhost:3000", g))
        assertEquals("https://x.com", UrlUtil.toUrl("https://x.com", g))
    }

    @Test fun searches() {
        assertEquals("https://www.google.com/search?q=hava+durumu", UrlUtil.toUrl("hava durumu", g))
        assertEquals("https://www.google.com/search?q=kedi", UrlUtil.toUrl("kedi", g))
    }

    @Test fun display() {
        assertEquals("example.com/a", UrlUtil.display("https://www.example.com/a/"))
    }

    @Test fun addressDetection() {
        assertEquals(true, UrlUtil.looksLikeAddress("trtizle.com"))
        assertEquals(false, UrlUtil.looksLikeAddress("hava durumu ankara"))
        assertEquals(false, UrlUtil.looksLikeAddress("kedi"))
    }
}
