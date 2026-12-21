package com.mhmmtbg.browseview.browser

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mhmmtbg.browseview.data.Prefs

/**
 * Sekmeleri yönetir. Aynı anda yalnızca [Prefs.maxLiveTabs] kadar WebView bellekte
 * tutulur; en uzun süredir kullanılmayan arka plan sekmeleri uyutulur.
 */
class TabManager(private val host: TabHost, private val container: FrameLayout) {
    val tabs = mutableStateListOf<BrowserTab>()
    var current by mutableStateOf<BrowserTab?>(null)
        private set
    private var nextId = 1L

    fun newTab(url: String?, incognito: Boolean): BrowserTab {
        val t = BrowserTab(nextId++, incognito, host)
        val cur = current
        val idx = if (cur != null) tabs.indexOf(cur) + 1 else tabs.size
        tabs.add(idx.coerceIn(0, tabs.size), t)
        select(t)
        if (!url.isNullOrBlank()) {
            t.load(url)
            attachCurrent()
        }
        return t
    }

    fun select(t: BrowserTab) {
        val prev = current
        if (prev != null && prev !== t) {
            prev.captureThumbnail()
            prev.onPause()
            prev.lastActive = System.currentTimeMillis()
        }
        current = t
        t.lastActive = System.currentTimeMillis()
        attachCurrent()
        enforceMemory()
    }

    /** Geçerli sekmenin WebView'ını kapsayıcıya yerleştirir. */
    fun attachCurrent() {
        val t = current ?: return
        val needsView = t.webView != null || t.isHibernated || t.url.isNotEmpty()
        if (!needsView) {
            container.removeAllViews()
            return
        }
        val wv = t.ensureWebView()
        if (wv.parent !== container) {
            (wv.parent as? ViewGroup)?.removeView(wv)
            container.removeAllViews()
            container.addView(wv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }
        wv.onResume()
    }

    fun close(t: BrowserTab) {
        val idx = tabs.indexOf(t)
        if (idx < 0) return
        val wasCurrent = t === current
        tabs.removeAt(idx)
        t.destroy()
        if (wasCurrent) {
            current = null
            if (tabs.isEmpty()) {
                newTab(null, false)
            } else {
                select(tabs[(idx - 1).coerceIn(0, tabs.size - 1)])
            }
        }
    }

    fun closeAll() {
        val all = tabs.toList()
        tabs.clear()
        current = null
        all.forEach { it.destroy() }
        container.removeAllViews()
        newTab(null, false)
    }

    fun enforceMemory() {
        val max = Prefs.current.maxLiveTabs.coerceIn(1, 8)
        val live = tabs.filter { it !== current && it.webView != null }.sortedBy { it.lastActive }
        live.forEach { it.onPause() }
        var excess = live.size - (max - 1)
        for (t in live) {
            if (excess <= 0) break
            t.hibernate()
            excess--
        }
    }

    /** 5 dakikadan uzun süredir arka planda bekleyen sekmeleri uyutur (durum kaydedilir, WebView boşaltılır). */
    fun suspendIdleTabs(idleMs: Long = 5 * 60 * 1000L) {
        val now = System.currentTimeMillis()
        tabs.filter { it !== current && it.webView != null && now - it.lastActive > idleMs }.forEach { it.hibernate() }
    }

    fun onTrimMemory() {
        tabs.filter { it !== current }.forEach { it.hibernate() }
    }

    fun destroyAll() {
        tabs.forEach { it.destroy() }
        tabs.clear()
        current = null
    }
}
