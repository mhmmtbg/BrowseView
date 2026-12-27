package com.mhmmtbg.browseview.browser

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebResourceError
import android.net.http.SslError
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.mhmmtbg.browseview.BuildConfig
import com.mhmmtbg.browseview.adblock.AdBlocker
import com.mhmmtbg.browseview.adblock.FilterEngine
import com.mhmmtbg.browseview.data.BrowserDb
import com.mhmmtbg.browseview.data.Prefs
import com.mhmmtbg.browseview.video.MediaCandidate
import com.mhmmtbg.browseview.video.MediaDetector
import com.mhmmtbg.browseview.video.PageScripts
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream

/** Sekmenin Activity ile konuştuğu arayüz. */
interface TabHost {
    val context: Context
    val isTv: Boolean
    fun openInNewTab(url: String, from: BrowserTab)
    fun onMediaFound(tab: BrowserTab, candidate: MediaCandidate)
    fun onPlayDirect(tab: BrowserTab, candidate: MediaCandidate)
    fun showCustomView(view: View, callback: WebChromeClient.CustomViewCallback)
    fun hideCustomView()
    fun onDownload(tab: BrowserTab, url: String, userAgent: String, contentDisposition: String?, mimeType: String?)
    fun onExternalIntent(intent: Intent): Boolean
    /** Kullanıcı etkileşimi olmadan yapılan yönlendirme ya da açılır pencere durduruldu. */
    fun onNavigationBlocked(tab: BrowserTab, url: String, popup: Boolean)
    /** Sayfadaki bir video oynatılmaya başladı (otomatik mod için). */
    fun onPagePlay(tab: BrowserTab)
    /** Bağlantı ya da görsele uzun basıldı. */
    fun onLinkMenu(tab: BrowserTab, target: LinkTarget)
    fun chooseFile(callback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams): Boolean
    /** Sistem, sayfa işleyicisini bellek için kapattı; görünür sekme yeniden kurulmalı. */
    fun onRendererGone(tab: BrowserTab)
    /** Sayfa kaydırıldı (telefonda adres çubuğunu gizleyip göstermek için). */
    fun onPageScrolled(tab: BrowserTab, dy: Int, y: Int)
}

/** Uzun basılan öğe. */
data class LinkTarget(val url: String?, val title: String, val image: String?)

/** Ana sayfa yüklenemedi: [ssl] ise bağlantı güvenli değil. */
data class PageError(val url: String, val code: Int, val ssl: Boolean, val at: Long)

/**
 * Tek bir sekme. WebView'ı uyutulduğunda (hibernate) yok edilir; durum Bundle'da saklanır
 * ve sekme yeniden seçildiğinde geri yüklenir.
 */
class BrowserTab(val id: Long, val incognito: Boolean, private val host: TabHost) {
    var url by mutableStateOf("")
    var title by mutableStateOf("")
    var progress by mutableIntStateOf(100)
    var loading by mutableStateOf(false)
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)
    var blockedCount by mutableIntStateOf(0)
    var showingHome by mutableStateOf(true)
    var thumbnail by mutableStateOf<ImageBitmap?>(null)
    val media = mutableStateListOf<MediaCandidate>()

    var error by mutableStateOf<PageError?>(null)
    /** Bu sekmede masaüstü sürümü isteniyor. */
    var desktop by mutableStateOf(false)
        private set
    /** Sayfada bul: etkin eşleşme / toplam. */
    var findActive by mutableIntStateOf(0)
    var findTotal by mutableIntStateOf(0)

    // Yükleme ölçümü (Ağ istekleri ekranında gösterilir)
    private var startedAt = 0L
    private val requests = java.util.concurrent.atomic.AtomicInteger()
    val requestCount: Int get() = requests.get()
    /** İlk içerik ekrana geldi: "açılıyor" yazısı artık gerekmez. */
    var visible by mutableStateOf(false)
        private set
    var visibleMs by mutableStateOf(0L)
        private set
    var finishedMs by mutableStateOf(0L)
        private set

    private fun markStart() {
        startedAt = android.os.SystemClock.elapsedRealtime()
        requests.set(0)
        visible = false
        visibleMs = 0
        finishedMs = 0
    }

    /** Video yoklamaları sayfayla bant genişliği ve işlemci için yarışmasın diye sona bırakılır. */
    private val lateProbes = ArrayList<() -> Unit>()
    /** Bazı sayfaların yüklenmesi hiç bitmez; yoklamalar en çok 8 saniye bekler. */
    private val probeTimeout = Runnable { flushProbes() }

    private fun probe(run: () -> Unit) {
        val now = synchronized(lateProbes) { if (Prefs.current.fastLoad && !pageLoaded) { lateProbes.add(run); false } else true }
        if (now) run()
    }

    private fun flushProbes() {
        val list = synchronized(lateProbes) { ArrayList(lateProbes).also { lateProbes.clear() } }
        // Video zaten bulunduysa yoklamaya gerek yok
        if (media.none { it.kind != com.mhmmtbg.browseview.video.MediaKind.PROGRESSIVE }) list.take(10).forEach { it() }
    }

    var lastActive = System.currentTimeMillis()
    var autoOpenedForPage = false
    var webView: WebView? = null
        private set
    val isHibernated: Boolean get() = webView == null && savedState != null

    private var savedState: Bundle? = null
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var pageHost: String? = null
    @Volatile private var pageUrl: String = ""
    @Volatile private var pageTitle: String = ""
    private val visitedHosts = HashSet<String>()
    private var docStartScript = false
    /** Sayfa ilk kez yüklendi mi (sonraki betik yönlendirmeleri şüphelidir). */
    @Volatile private var pageLoaded = false

    /** Gösterilecek bir web sayfası var mı (uyutulmuş ya da oturumdan gelen dahil). */
    val hasPage: Boolean get() = url.isNotEmpty()

    /** Kayıtlı oturumdan: seçilene kadar yüklenmez. */
    fun restoreFrom(u: String, t: String) {
        url = u
        title = t
        showingHome = false
    }

    /** Sistem işleyiciyi öldürdü: WebView artık kullanılamaz, adres korunur. */
    private fun onRendererGone() {
        val wv = webView ?: return
        webView = null
        savedState = null
        loading = false
        (wv.parent as? ViewGroup)?.removeView(wv)
        wv.destroy()
        host.onRendererGone(this)
    }

    fun setDesktopMode(on: Boolean) {
        desktop = on
        applySettings()
        webView?.reload()
    }

    private fun userAgent(): String =
        UserAgents.forMode(host.context, if (desktop) com.mhmmtbg.browseview.data.UaMode.DESKTOP else Prefs.current.uaMode)

    private fun hostTitle(u: String) = FilterEngine.hostOf(u)?.removePrefix("www.") ?: u

    fun retry() {
        val u = error?.url ?: url
        error = null
        load(u)
    }

    /** İmlecin altındaki bağlantı/görsel (TV'de OK'a uzun basınca). */
    fun linkAt(x: Float, y: Float) {
        val wv = webView ?: return
        wv.evaluateJavascript(PageScripts.linkAt(x, y, wv.width)) { res ->
            try {
                if (res == null || res == "null") return@evaluateJavascript
                val o = JSONObject(JSONArray("[$res]").getString(0))
                val u = o.optString("u").ifEmpty { null }
                val i = o.optString("i").ifEmpty { null }
                if (u != null || i != null) host.onLinkMenu(this, LinkTarget(u, o.optString("t"), i))
            } catch (_: Exception) {
            }
        }
    }

    /** Tanılama için son ağ istekleri (en yeni başta). */
    private val netLog = ArrayDeque<NetEntry>()
    private val probed = HashSet<String>()
    @Volatile private var probeCount = 0
    @Volatile private var pageGen = 0
    @Volatile private var currentUa = ""

    fun recentRequests(): List<NetEntry> = synchronized(netLog) { netLog.toList() }

    private fun log(e: NetEntry) {
        synchronized(netLog) {
            netLog.addFirst(e)
            while (netLog.size > 120) netLog.removeLast()
        }
    }

    /** WebView yoksa oluşturur (gerekirse önceki durumdan geri yükler). */
    fun ensureWebView(): WebView {
        webView?.let { return it }
        val st = savedState
        val wv = bareWebView()
        if (st != null && wv.restoreState(st) != null) {
            // geri yüklendi
        } else if (url.isNotEmpty()) {
            wv.loadUrl(url)
        }
        return wv
    }

    /** Sayfa yüklemeden oluşturur; ne yükleneceğine çağıran karar verir. */
    private fun bareWebView(): WebView = webView ?: createWebView(host.context).also {
        webView = it
        savedState = null
    }

    fun load(u: String) {
        url = u
        error = null
        showingHome = false
        pageHost = FilterEngine.hostOf(u)
        // Sayfa yanıt vermeden önce de yükleme göstergesi hemen görünsün
        loading = true
        progress = 5
        markStart()
        // ensureWebView() burada kullanılmaz: aynı adresi kendisi de yükler ve sayfa iki kez istenirdi
        bareWebView().loadUrl(u)
    }

    /** Bellekten at: durumu kaydet, WebView'ı yok et. */
    fun hibernate() {
        val wv = webView ?: return
        if (wv.url.isNullOrEmpty()) return
        val b = Bundle()
        wv.saveState(b)
        savedState = b
        destroyWebView()
    }

    fun destroy() {
        destroyWebView()
        savedState = null
        if (incognito) clearIncognitoData()
    }

    /** Bellek sızıntısı olmaması için WebView'ı tam sırasıyla söker. */
    private fun destroyWebView() {
        main.removeCallbacks(probeTimeout)
        val wv = webView ?: return
        webView = null
        try {
            wv.stopLoading()
            wv.onPause()
            wv.loadUrl("about:blank")
            wv.clearHistory()
            wv.removeAllViews()
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.webChromeClient = null
            wv.setDownloadListener(null)
            wv.removeJavascriptInterface(PageScripts.BRIDGE)
        } catch (_: Throwable) {
        }
        wv.destroy()
    }

    fun onPause() {
        webView?.onPause()
    }

    fun onResume() {
        webView?.onResume()
    }

    fun applySettings() {
        val wv = webView ?: return
        val ua = userAgent()
        if (ua != currentUa) {
            currentUa = ua
            wv.settings.userAgentString = ua
        }
        applyDarkening(wv)
    }

    private fun applyDarkening(wv: WebView) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(wv.settings, Prefs.current.darkPages)
        }
    }

    fun captureThumbnail() {
        // TV'deki sekme listesi önizleme göstermez; boşuna yazılımsal çizim yapma
        if (host.isTv) return
        val wv = webView ?: return
        if (wv.width <= 0 || wv.height <= 0 || showingHome) return
        try {
            val scale = 0.25f
            val bmp = Bitmap.createBitmap((wv.width * scale).toInt().coerceAtLeast(1), (wv.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.RGB_565)
            val c = android.graphics.Canvas(bmp)
            c.scale(scale, scale)
            c.translate(-wv.scrollX.toFloat(), -wv.scrollY.toFloat())
            wv.draw(c)
            thumbnail = bmp.asImageBitmap()
        } catch (_: Throwable) {
        }
    }

    private fun clearIncognitoData() {
        val cm = CookieManager.getInstance()
        for (h in visitedHosts) {
            for (scheme in listOf("https://", "http://")) {
                val u = scheme + h
                val cookies = cm.getCookie(u) ?: continue
                cookies.split(";").forEach { kv ->
                    val name = kv.substringBefore('=').trim()
                    if (name.isNotEmpty()) cm.setCookie(u, "$name=; Max-Age=0; Path=/")
                }
            }
        }
        cm.flush()
    }

    private fun addMedia(c: MediaCandidate) {
        if (Prefs.current.videoMode == com.mhmmtbg.browseview.data.VideoMode.OFF) return
        if (media.any { it.url == c.url }) return
        if (MediaDetector.isLikelyAd(c.url, c.durationSec)) return
        if (AdBlocker.shouldBlock(c.url, pageHost)) return
        media.add(c)
        // Aynı belgede sayfa değiştiren sitelerde (YouTube vb.) eski sayfanın videoları sona kalsın
        media.sortWith(compareByDescending<MediaCandidate> { it.pageUrl == pageUrl }.thenByDescending { MediaDetector.priority(it) })
        host.onMediaFound(this, c)
    }

    private fun updateNav(view: WebView) {
        canGoBack = view.canGoBack()
        canGoForward = view.canGoForward()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(ctx: Context): WebView {
        val wv = WebView(ctx)
        wv.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        wv.setBackgroundColor(android.graphics.Color.WHITE)
        wv.isFocusable = true
        wv.isFocusableInTouchMode = true
        with(wv.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = !Prefs.current.blockPopups
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            allowFileAccess = false
            allowContentAccess = false
            currentUa = userAgent()
            userAgentString = currentUa
            if (incognito) {
                cacheMode = WebSettings.LOAD_NO_CACHE
                @Suppress("DEPRECATION")
                saveFormData = false
            }
        }
        applyDarkening(wv)
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)

        wv.addJavascriptInterface(Bridge(), PageScripts.BRIDGE)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            try {
                WebViewCompat.addDocumentStartJavaScript(wv, PageScripts.BOOTSTRAP, setOf("*"))
                docStartScript = true
            } catch (_: Throwable) {
                docStartScript = false
            }
        }

        if (Prefs.current.fastLoad && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            runCatching { WebViewCompat.addDocumentStartJavaScript(wv, PageScripts.CALM_VIDEOS, setOf("*")) }
        }

        wv.setOnScrollChangeListener { _, _, y, _, oldY -> host.onPageScrolled(this, y - oldY, y) }
        wv.setFindListener { active, total, _ ->
            findActive = if (total > 0) active + 1 else 0
            findTotal = total
        }
        if (!host.isTv) wv.setOnLongClickListener { onLongPress(wv) }
        wv.webViewClient = Client()
        wv.webChromeClient = Chrome()
        // Görünür sekmenin işleyicisi öncelikli; arka plandakiler sistemce düşürülebilir
        wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
        wv.setDownloadListener { dUrl, ua, cd, mime, _ ->
            val kind = MediaDetector.classify(dUrl, mime)
            if (kind != null) {
                host.onPlayDirect(this, MediaCandidate(dUrl, kind, pageUrl, pageTitle, pageUrl.ifEmpty { null }, MediaDetector.originOf(pageUrl)))
            } else {
                host.onDownload(this, dUrl, ua, cd, mime)
            }
        }
        return wv
    }

    private fun onLongPress(wv: WebView): Boolean {
        val hit = wv.hitTestResult
        return when (hit.type) {
            WebView.HitTestResult.SRC_ANCHOR_TYPE, WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                val msg = Handler(Looper.getMainLooper()) { m ->
                    val u = m.data.getString("url")
                    val img = m.data.getString("src")
                    if (u != null || img != null) host.onLinkMenu(this, LinkTarget(u, m.data.getString("title")?.trim() ?: "", img))
                    true
                }.obtainMessage()
                wv.requestFocusNodeHref(msg)
                true
            }
            WebView.HitTestResult.IMAGE_TYPE -> {
                hit.extra?.let { host.onLinkMenu(this, LinkTarget(null, "", it)) }
                true
            }
            else -> false
        }
    }

    /** JS -> Kotlin köprüsü (tüm çerçevelerde erişilebilir; yalnızca zararsız yöntemler). */
    private inner class Bridge {
        @JavascriptInterface
        fun onMedia(json: String) {
            try {
                val o = JSONObject(json)
                val u = o.optString("url")
                val type = o.optString("type")
                val kind = MediaDetector.classify(u, type.ifEmpty { null }) ?: return
                val frameUrl = o.optString("page").ifEmpty { pageUrl }
                val c = MediaCandidate(
                    url = u,
                    kind = kind,
                    pageUrl = pageUrl,
                    pageTitle = pageTitle.ifEmpty { o.optString("title") },
                    referer = frameUrl,
                    origin = MediaDetector.originOf(frameUrl),
                    durationSec = o.optDouble("dur", 0.0),
                    fromNetwork = false,
                )
                main.post { addMedia(c) }
            } catch (_: Exception) {
            }
        }

        @JavascriptInterface
        fun onPlay() {
            main.post { host.onPagePlay(this@BrowserTab) }
        }

        @JavascriptInterface
        fun cosmetic(hostName: String, tokensJson: String, base: Int): String {
            return try {
                val arr = JSONArray(tokensJson)
                val toks = ArrayList<String>(arr.length())
                for (i in 0 until arr.length()) toks.add(arr.getString(i))
                AdBlocker.cosmeticCss(hostName, toks, base == 1)
            } catch (_: Exception) {
                ""
            }
        }
    }

    private inner class Client : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val u = request.url.toString()
            if (!u.startsWith("http")) return null
            val ph = pageHost
            requests.incrementAndGet()
            if (!request.isForMainFrame && AdBlocker.shouldBlock(u, ph)) {
                main.post { blockedCount++ }
                log(NetEntry(u, NetEntry.BLOCKED))
                // 204 Boş içerik: hiçbir veri indirilmez
                return WebResourceResponse("text/plain", "utf-8", 204, "No Content", emptyMap(), ByteArrayInputStream(ByteArray(0)))
            }
            if (!request.isForMainFrame) {
                val h = request.requestHeaders ?: emptyMap()
                val ref = h.entries.firstOrNull { it.key.equals("Referer", true) }?.value ?: pageUrl.ifEmpty { null }
                val org = h.entries.firstOrNull { it.key.equals("Origin", true) }?.value ?: MediaDetector.originOf(ref)
                val kind = MediaDetector.classify(u, null)
                if (kind != null) {
                    log(NetEntry(u, NetEntry.MEDIA))
                    val c = MediaCandidate(u, kind, pageUrl, pageTitle, ref, org, 0.0, true)
                    main.post { addMedia(c) }
                } else {
                    log(NetEntry(u, NetEntry.OK))
                    // Uzantısız oynatma listesi olabilir: ilk baytlarına bakarak doğrula
                    if (request.method.equals("GET", true) && MediaDetector.maybePlaylist(u) && probeCount < 30) {
                        val key = u.substringBefore('#')
                        val isNew = synchronized(probed) { probed.add(key) }
                        if (isNew) {
                            probeCount++
                            val gen = pageGen
                            val headers = HashMap(h)
                            CookieManager.getInstance().getCookie(u)?.let { headers["Cookie"] = it }
                            headers["User-Agent"] = currentUa
                            probe {
                                PlaylistProbe.check(u, headers) { k ->
                                    if (gen != pageGen) return@check
                                    log(NetEntry(u, NetEntry.MEDIA))
                                    val c = MediaCandidate(u, k, pageUrl, pageTitle, ref, org, 0.0, true)
                                    main.post { addMedia(c) }
                                }
                            }
                        }
                    }
                }
            }
            return null
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val u = request.url.toString()
            val scheme = request.url.scheme?.lowercase() ?: ""
            if (scheme == "http" || scheme == "https") {
                if (request.isForMainFrame) {
                    val kind = MediaDetector.classify(u, null)
                    if (kind != null) {
                        host.onPlayDirect(this@BrowserTab, MediaCandidate(u, kind, pageUrl, pageTitle, pageUrl.ifEmpty { null }, MediaDetector.originOf(pageUrl)))
                        return true
                    }
                    // Kullanıcı etkileşimi olmadan reklam alanına ya da (sayfa yüklendikten sonra)
                    // başka bir alan adına zorla yönlendirme -> durdur ve kullanıcıya bildir
                    val ph = pageHost
                    if (!request.hasGesture() && ph != null && AdBlocker.isActiveFor(ph)) {
                        val target = FilterEngine.hostOf(u)
                        val crossSite = target != null && FilterEngine.baseDomain(target) != FilterEngine.baseDomain(ph)
                        val scripted = !request.isRedirect && pageLoaded
                        if (AdBlocker.shouldBlock(u, ph) || (crossSite && scripted && Prefs.current.blockPopups)) {
                            blockedCount++
                            host.onNavigationBlocked(this@BrowserTab, u, popup = false)
                            return true
                        }
                    }
                }
                return false
            }
            if (scheme == "about" || scheme == "data" || scheme == "blob" || scheme == "javascript") return false
            // intent://, market://, tel: vb. — yalnızca kullanıcı dokunduysa; reklamlar mağazayı kendiliğinden açamasın
            if (!request.hasGesture()) {
                blockedCount++
                return true
            }
            try {
                if (scheme == "intent") {
                    val intent = Intent.parseUri(u, Intent.URI_INTENT_SCHEME)
                    if (host.onExternalIntent(intent)) return true
                    val fallback = intent.getStringExtra("browser_fallback_url")
                    if (!fallback.isNullOrEmpty()) view.loadUrl(fallback)
                    return true
                }
                host.onExternalIntent(Intent(Intent.ACTION_VIEW, Uri.parse(u)))
            } catch (_: Exception) {
            }
            return true
        }

        override fun onPageStarted(view: WebView, u: String, favicon: Bitmap?) {
            val newHost = FilterEngine.hostOf(u)
            // Bağlantıya tıklayınca load() çağrılmaz; ölçüm burada başlar
            if (!loading || startedAt == 0L) markStart()
            synchronized(lateProbes) { lateProbes.clear() }
            main.removeCallbacks(probeTimeout)
            main.postDelayed(probeTimeout, 8_000)
            if (u != pageUrl) {
                media.clear()
                blockedCount = 0
                autoOpenedForPage = false
                pageGen++
                probeCount = 0
                synchronized(probed) { probed.clear() }
                synchronized(netLog) { netLog.clear() }
            }
            // Hata bildirimi ile hata sayfasının kendi başlangıcı art arda gelir; hatayı hemen silme
            error?.let { if (it.url != u || System.currentTimeMillis() - it.at > 800) error = null }
            url = u
            pageUrl = u
            pageHost = newHost
            newHost?.let { visitedHosts.add(it) }
            loading = true
            pageLoaded = false
            showingHome = false
            updateNav(view)
        }

        override fun onPageCommitVisible(view: WebView, u: String) {
            visible = true
            if (visibleMs == 0L && startedAt > 0) visibleMs = android.os.SystemClock.elapsedRealtime() - startedAt
        }

        override fun onPageFinished(view: WebView, u: String) {
            if (loading && startedAt > 0) {
                finishedMs = android.os.SystemClock.elapsedRealtime() - startedAt
                android.util.Log.i("BrowseView", "yukleme: gorunme $visibleMs ms, bitis $finishedMs ms, $requestCount istek, $blockedCount engel" + if (BuildConfig.VERSION_CODE == 9999) " | $u ilerleme ${view.progress}" else "")
            }
            loading = false
            if (!u.startsWith("about:")) pageLoaded = true
            main.removeCallbacks(probeTimeout)
            flushProbes()
            url = u
            pageUrl = u
            // Hata sayfasının "Webpage not available" başlığı sekmeye ve geçmişe yazılmasın
            title = if (error != null) hostTitle(u) else view.title ?: title
            pageTitle = title
            updateNav(view)
            if (!docStartScript) view.evaluateJavascript(PageScripts.BOOTSTRAP, null)
            if (desktop) view.evaluateJavascript(PageScripts.DESKTOP_VIEWPORT, null)
            if (!incognito) main.postDelayed({ if (error == null && url == u) BrowserDb.addHistory(u, title) }, 400)
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, e: WebResourceError) {
            if (!request.isForMainFrame) return
            loading = false
            error = PageError(request.url.toString(), e.errorCode, false, System.currentTimeMillis())
            title = hostTitle(url)
        }

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, e: SslError) {
            handler.cancel()
            // Alt kaynaklar da buraya düşer; yalnızca sayfanın kendisi için hata göster
            if (FilterEngine.hostOf(e.url) == FilterEngine.hostOf(url) && (loading || pageUrl != e.url) && !pageLoaded) {
                loading = false
                error = PageError(url, e.primaryError, true, System.currentTimeMillis())
            }
        }

        /** Ele alınmazsa Android tüm uygulamayı kapatır; düşük RAM'li TV'lerde sık görülür. */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (view === webView) onRendererGone() else runCatching { view.destroy() }
            return true
        }

        override fun doUpdateVisitedHistory(view: WebView, u: String, isReload: Boolean) {
            if (u != url && !u.startsWith("about:")) {
                url = u
                pageUrl = u
                autoOpenedForPage = false
            }
            updateNav(view)
        }
    }

    private inner class Chrome : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            progress = newProgress
        }

        override fun onReceivedTitle(view: WebView, t: String?) {
            if (!t.isNullOrBlank() && error == null) {
                title = t
                pageTitle = t
            }
        }

        override fun onReceivedIcon(view: WebView, icon: Bitmap?) {
            val h = pageHost ?: return
            if (icon == null || incognito) return
            Favicons.save(host.context, h, icon)
        }

        override fun onReceivedTouchIconUrl(view: WebView, u: String, precomposed: Boolean) {
            val h = pageHost ?: return
            if (!incognito) Favicons.fetchTouchIcon(host.context, h, u)
        }

        override fun onShowFileChooser(view: WebView, cb: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean =
            host.chooseFile(cb, params)

        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
            if (!isUserGesture && Prefs.current.blockPopups) {
                blockedCount++
                host.onNavigationBlocked(this@BrowserTab, "", popup = true)
                return false
            }
            val temp = WebView(view.context)
            var handled = false
            fun handle(target: String) {
                if (handled) return
                handled = true
                if (AdBlocker.shouldBlock(target, pageHost) || (FilterEngine.hostOf(target) == null)) {
                    blockedCount++
                } else {
                    host.openInNewTab(target, this@BrowserTab)
                }
                main.post { temp.destroy() }
            }
            temp.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                    handle(r.url.toString())
                    return true
                }

                override fun onPageStarted(v: WebView, u: String, favicon: Bitmap?) {
                    v.stopLoading()
                    handle(u)
                }
            }
            val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
            transport.webView = temp
            resultMsg.sendToTarget()
            return true
        }

        override fun onShowCustomView(view: View, callback: WebChromeClient.CustomViewCallback) {
            host.showCustomView(view, callback)
        }

        override fun onHideCustomView() {
            host.hideCustomView()
        }

        override fun onPermissionRequest(request: PermissionRequest) {
            request.deny()
        }

        override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback) {
            callback.invoke(origin, false, false)
        }
    }
}

object UserAgents {
    fun forMode(ctx: Context, mode: com.mhmmtbg.browseview.data.UaMode): String {
        val def = try {
            WebSettings.getDefaultUserAgent(ctx)
        } catch (_: Exception) {
            "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Mobile Safari/537.36"
        }
        val chrome = Regex("Chrome/([\\d.]+)").find(def)?.groupValues?.get(1) ?: "130.0.0.0"
        val effective = if (mode == com.mhmmtbg.browseview.data.UaMode.AUTO) {
            com.mhmmtbg.browseview.data.UaMode.MOBILE
        } else mode
        return when (effective) {
            com.mhmmtbg.browseview.data.UaMode.DESKTOP ->
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chrome Safari/537.36"
            com.mhmmtbg.browseview.data.UaMode.TV ->
                "Mozilla/5.0 (Linux; Android 12; SMART-TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chrome Safari/537.36 SmartTV"
            else -> def.replace("; wv)", ")").replace(Regex(" Version/[\\d.]+"), "")
        }
    }
}

data class NetEntry(val url: String, val state: Int) {
    companion object {
        const val OK = 0
        const val BLOCKED = 1
        const val MEDIA = 2
    }
}

/** Şüpheli istekleri (uzantısız ama oynatma listesi olabilecek) ilk 2 KB'ını okuyarak doğrular. */
object PlaylistProbe {
    private val pool = java.util.concurrent.Executors.newFixedThreadPool(2)

    fun check(url: String, headers: Map<String, String>, onMedia: (com.mhmmtbg.browseview.video.MediaKind) -> Unit) {
        pool.execute {
            var c: java.net.HttpURLConnection? = null
            try {
                c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                c.connectTimeout = 8000
                c.readTimeout = 8000
                c.instanceFollowRedirects = true
                for ((k, v) in headers) {
                    if (k.equals("Range", true) || k.equals("Accept-Encoding", true)) continue
                    c.setRequestProperty(k, v)
                }
                c.setRequestProperty("Range", "bytes=0-2047")
                val code = c.responseCode
                if (code !in 200..299) return@execute
                val ct = c.contentType
                MediaDetector.classify(url, ct)?.takeIf { it != com.mhmmtbg.browseview.video.MediaKind.PROGRESSIVE }?.let {
                    onMedia(it)
                    return@execute
                }
                val buf = ByteArray(2048)
                var n = 0
                c.inputStream.use { ins ->
                    while (n < buf.size) {
                        val r = ins.read(buf, n, buf.size - n)
                        if (r <= 0) break
                        n += r
                    }
                }
                MediaDetector.sniffContent(String(buf, 0, n, Charsets.UTF_8))?.let(onMedia)
            } catch (_: Exception) {
            } finally {
                try {
                    c?.disconnect()
                } catch (_: Exception) {
                }
            }
        }
    }
}
