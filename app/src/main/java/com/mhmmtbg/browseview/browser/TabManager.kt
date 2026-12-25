package com.mhmmtbg.browseview.browser

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mhmmtbg.browseview.data.Prefs
import com.mhmmtbg.browseview.data.SavedSession
import com.mhmmtbg.browseview.data.SavedTab

/**
 * Sekmeleri yönetir. Aynı anda yalnızca [Prefs.maxLiveTabs] kadar WebView bellekte
 * tutulur; en uzun süredir kullanılmayan arka plan sekmeleri uyutulur.
 */
class TabManager(private val host: TabHost, private val container: FrameLayout) {
    val tabs = mutableStateListOf<BrowserTab>()
    var current by mutableStateOf<BrowserTab?>(null)
        private set
    private var nextId = 1L
    private val closed = ArrayDeque<SavedTab>()
    var closedCount by mutableStateOf(0)
        private set

    private fun remember(t: BrowserTab) {
        if (t.incognito || t.url.isEmpty()) return
        closed.addLast(SavedTab(t.url, t.title))
        while (closed.size > 15) closed.removeFirst()
        closedCount = closed.size
    }

    fun reopenClosed() {
        val s = closed.removeLastOrNull() ?: return
        closedCount = closed.size
        newTab(s.url, false)
    }

    /** Kaydedilecek oturum (gizli ve boş sekmeler hariç). */
    fun session(): SavedSession {
        val keep = tabs.filter { !it.incognito && it.url.isNotEmpty() }
        return SavedSession(keep.map { SavedTab(it.url, it.title) }, keep.indexOf(current))
    }

    /** Oturumdaki sekmeleri yüklemeden ekler. */
    fun restore(s: SavedSession): List<BrowserTab> {
        val list = s.tabs.map { st -> BrowserTab(nextId++, false, host).also { it.restoreFrom(st.url, st.title) } }
        tabs.addAll(0, list)
        return list
    }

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

    /** Seçmeden ekler; sayfa sekmeye geçilince yüklenir (TV'de bellek için). */
    fun addBackground(url: String, incognito: Boolean) {
        val t = BrowserTab(nextId++, incognito, host)
        t.restoreFrom(url, "")
        tabs.add((tabs.indexOf(current) + 1).coerceIn(0, tabs.size), t)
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
        if (!t.hasPage) {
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
        remember(t)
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
        all.forEach { remember(it); it.destroy() }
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
