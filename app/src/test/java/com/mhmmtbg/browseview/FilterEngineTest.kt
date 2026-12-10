package com.mhmmtbg.browseview

import com.mhmmtbg.browseview.adblock.FilterEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FilterEngineTest {
    private fun engine(vararg rules: String) = FilterEngine().apply { rules.forEach { addRule(it) } }

    @Test fun hostRuleBlocksDomainAndSubdomains() {
        val e = engine("||doubleclick.net^")
        assertTrue(e.shouldBlock("https://doubleclick.net/x.js", "news.com"))
        assertTrue(e.shouldBlock("https://ad.g.doubleclick.net/pagead?x=1", "news.com"))
        assertFalse(e.shouldBlock("https://notdoubleclick.net/x.js", "news.com"))
    }

    @Test fun hostsFileFormat() {
        val e = engine("0.0.0.0 ads.example.com", "127.0.0.1 tracker.org", "# yorum", "0.0.0.0 localhost")
        assertTrue(e.shouldBlock("http://ads.example.com/a.gif", null))
        assertTrue(e.shouldBlock("https://cdn.tracker.org/t.js", null))
        assertFalse(e.shouldBlock("https://example.com/", null))
    }

    @Test fun exceptionRuleWins() {
        val e = engine("||ads.example.com^", "@@||ads.example.com/allowed/*")
        assertTrue(e.shouldBlock("https://ads.example.com/banner.js", "site.com"))
        assertFalse(e.shouldBlock("https://ads.example.com/allowed/player.js", "site.com"))
    }

    @Test fun patternRules() {
        val e = engine("/adserver/*", "-banner-ad.", "||cdn.site.com/ads/")
        assertTrue(e.shouldBlock("https://x.com/adserver/load.js", "x.com"))
        assertTrue(e.shouldBlock("https://x.com/img/top-banner-ad.png", "x.com"))
        assertTrue(e.shouldBlock("https://cdn.site.com/ads/1.js", "x.com"))
        assertFalse(e.shouldBlock("https://x.com/uploads/file.js", "x.com"))
    }

    @Test fun thirdPartyOption() {
        val e = engine("||widgets.com^\$third-party")
        assertTrue(e.shouldBlock("https://widgets.com/w.js", "news.com"))
        assertFalse(e.shouldBlock("https://www.widgets.com/w.js", "widgets.com"))
    }

    @Test fun unsupportedOptionsAreSkipped() {
        val e = engine("||cdn.com^\$domain=a.com", "||pop.com^\$popup")
        assertFalse(e.shouldBlock("https://cdn.com/lib.js", "b.com"))
        assertFalse(e.shouldBlock("https://pop.com/x", "b.com"))
    }

    @Test fun cosmeticIndexing() {
        val e = engine("##.ad-box", "###sponsor", "##div[id^=\"ad-\"]", "haber.com##.reklam", "haber.com#@#.ad-box")
        val base = e.cosmeticCss("www.site.com", listOf(".ad-box", ".content"), true)
        assertTrue(base.contains(".ad-box{display:none!important}"))
        assertTrue(base.contains("div[id^=\"ad-\"]"))
        assertFalse(base.contains("#sponsor"))
        val h = e.cosmeticCss("www.haber.com", listOf(".ad-box"), true)
        assertTrue(h.contains(".reklam"))
        assertFalse(h.contains(".ad-box"))
    }

    @Test fun tokenSelection() {
        assertEquals("adserver", FilterEngine.bestToken("/adserver/*"))
        assertEquals(null, FilterEngine.bestToken("ads*"))
        assertEquals(".ad-box", FilterEngine.cosmeticKey(".ad-box > a"))
        assertEquals(null, FilterEngine.cosmeticKey("div.ad"))
    }

    @Test fun hostParsing() {
        assertEquals("a.b.com", FilterEngine.hostOf("https://user:pw@A.B.com:8080/x?y#z"))
        assertEquals("site.com.tr", FilterEngine.baseDomain("www.site.com.tr"))
        assertEquals("site.com", FilterEngine.baseDomain("a.b.site.com"))
    }
}
