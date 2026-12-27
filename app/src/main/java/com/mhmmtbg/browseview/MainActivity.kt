package com.mhmmtbg.browseview

import android.app.DownloadManager
import android.app.UiModeManager
import android.content.ActivityNotFoundException
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.speech.RecognizerIntent
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.graphics.PixelFormat
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.mhmmtbg.browseview.browser.BrowserTab
import com.mhmmtbg.browseview.browser.CursorController
import com.mhmmtbg.browseview.browser.CursorView
import com.mhmmtbg.browseview.adblock.AdBlocker
import com.mhmmtbg.browseview.adblock.FilterEngine
import com.mhmmtbg.browseview.browser.LinkTarget
import com.mhmmtbg.browseview.browser.TabHost
import com.mhmmtbg.browseview.browser.TabManager
import com.mhmmtbg.browseview.browser.Titles
import com.mhmmtbg.browseview.browser.UrlUtil
import com.mhmmtbg.browseview.data.BrowserDb
import com.mhmmtbg.browseview.data.CursorMode
import com.mhmmtbg.browseview.data.Prefs
import com.mhmmtbg.browseview.data.SessionStore
import com.mhmmtbg.browseview.data.SpeedDial
import com.mhmmtbg.browseview.data.VideoMode
import com.mhmmtbg.browseview.data.VpnSource
import com.mhmmtbg.browseview.vpn.Vpn
import com.mhmmtbg.browseview.vpn.VpnState
import com.mhmmtbg.browseview.player.PlayerActivity
import com.mhmmtbg.browseview.ui.BarContent
import com.mhmmtbg.browseview.ui.LoadingIndicator
import com.mhmmtbg.browseview.ui.OverlayContent
import com.mhmmtbg.browseview.ui.SettingsPage
import com.mhmmtbg.browseview.ui.VideoChip
import com.mhmmtbg.browseview.video.MediaCandidate
import com.mhmmtbg.browseview.video.PageScripts
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class BlockedNotice(val url: String, val popup: Boolean, val at: Long)

enum class Overlay { NONE, MENU, LINK, ADDRESS, TABS, LIBRARY, SETTINGS, VIDEOS, VPN, NETLOG, EXIT, DIAL_EDIT, CRASH }

class MainActivity : ComponentActivity(), TabHost {

    override val context: Context get() = this
    private var tvMode = false
    override val isTv: Boolean get() = tvMode

    // ---- Arayüz durumu (Compose tarafından izlenir) ----
    var overlay by mutableStateOf(Overlay.NONE)
    var barVisible by mutableStateOf(false)
    var barFocusTick by mutableIntStateOf(0)
    /** Araç çubuğunda (Compose) odaklı bir öğe var mı — onFocusChanged ile güncellenir. */
    var barHasFocus by mutableStateOf(false)
    var crashReport by mutableStateOf<String?>(null)
    var addressText by mutableStateOf("")
    var editingDial by mutableStateOf<SpeedDial?>(null)
    var settingsPage by mutableStateOf<SettingsPage?>(null)
    var libraryHistory by mutableStateOf(true)
    var linkTarget by mutableStateOf<LinkTarget?>(null)
        private set
    var findOpen by mutableStateOf(false)
        private set
    var cursorOn by mutableStateOf(false)
        private set
    var chipMoveMode by mutableStateOf(false)
        private set
    private var chipKeyDownSeen = false

    lateinit var tabs: TabManager
        private set

    private lateinit var root: FrameLayout
    private lateinit var webContainer: FrameLayout
    private lateinit var customContainer: FrameLayout
    private lateinit var cursorView: CursorView
    private lateinit var cursor: CursorController
    private lateinit var barView: ComposeView
    private lateinit var overlayView: ComposeView
    private lateinit var chipView: ComposeView

    private var customView: View? = null
    private var customCallback: WebChromeClient.CustomViewCallback? = null
    private var backDownAt = 0L
    private var backLongHandled = false

    private val voiceLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val text = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!text.isNullOrBlank()) navigate(text)
    }

    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private val fileLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res.resultCode, res.data))
        fileCallback = null
    }

    private val vpnPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == RESULT_OK) Vpn.connect()
        else Vpn.fail("Android VPN izni verilmedi. Başka bir VPN \"her zaman açık\" ayarlıysa önce onu kapatın.")
    }

    private val vpnFilePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importVpnFile(uri)
    }

    /** VPN bağlanana dek bekletilen açılış (ör. "Uygulama açılınca bağlan" açıkken gelen bağlantı). */
    private var pendingOpen by mutableStateOf<(() -> Unit)?>(null)
    val hasPendingOpen: Boolean get() = pendingOpen != null

    val currentTab: BrowserTab? get() = if (::tabs.isInitialized) tabs.current else null

    val overlayNeeded: Boolean
        get() = overlay != Overlay.NONE || currentTab?.let { it.showingHome || it.error != null } ?: true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tvMode = detectTv()
        buildViews()
        tabs = TabManager(this, webContainer)

        CrashLog.read(this)?.let {
            crashReport = it
            overlay = Overlay.CRASH
        }

        val startUrl = intent?.takeIf { it.action == Intent.ACTION_VIEW && savedInstanceState == null }?.dataString
        val saved = if (Prefs.current.restoreTabs) SessionStore.load(this) else null
        val restored = saved?.let { tabs.restore(it) } ?: emptyList()
        // Sistem kapattıysa aynı sayfadan, kullanıcı yeniden açtıysa ana ekrandan başla
        val back = if (savedInstanceState != null) restored.getOrNull(saved?.current ?: -1) else null
        val autoVpn = Prefs.current.vpnAuto && !Vpn.active
        if (autoVpn && (back != null || startUrl != null)) {
            val blank = tabs.newTab(null, false)
            pendingOpen = {
                if (back != null) {
                    tabs.select(back)
                    tabs.close(blank)
                } else {
                    blank.load(startUrl!!)
                    tabs.attachCurrent()
                }
            }
            if (overlay == Overlay.NONE) overlay = Overlay.VPN
        } else if (back != null) tabs.select(back) else tabs.newTab(startUrl, false)
        if (autoVpn) startVpn()
        lifecycleScope.launch {
            var before: VpnState = Vpn.state.value
            Vpn.state.collect { s ->
                val was = before
                before = s
                if (s is VpnState.On && was !is VpnState.On) onVpnConnected()
                if (s is VpnState.Off && s.error != null && was !is VpnState.Off && overlay != Overlay.VPN && overlay != Overlay.SETTINGS) {
                    if (was is VpnState.On) Toast.makeText(this@MainActivity, "VPN kapandı, bağlantınız artık korunmuyor", Toast.LENGTH_LONG).show()
                    else toast("VPN bağlanamadı")
                }
            }
        }

        cursorOn = when (Prefs.current.cursorMode) {
            CursorMode.ALWAYS -> true
            CursorMode.OFF -> false
            CursorMode.AUTO -> isTv
        }

        lifecycleScope.launch {
            snapshotFlow { overlayNeeded to cursorOn }
                .distinctUntilChanged()
                .collect { (ov, cur) ->
                    overlayView.visibility = if (ov) View.VISIBLE else View.GONE
                    if (isTv) {
                        // İmleçle (dokunma benzetimi) açılan panelde yön tuşları arkadaki sayfaya gitmesin
                        webContainer.descendantFocusability = if (ov) ViewGroup.FOCUS_BLOCK_DESCENDANTS else ViewGroup.FOCUS_AFTER_DESCENDANTS
                        if (ov) {
                            currentTab?.webView?.clearFocus()
                            overlayView.requestFocusFromTouch()
                        }
                    }
                    cursor.enabled = cur && !ov
                    if (cur && !ov) cursor.centerIfNeeded()
                    if (!ov) currentTab?.webView?.requestFocus()
                    if (ov) findOpen = false
                }
        }
        lifecycleScope.launch {
            snapshotFlow { barVisible || !isTv }.distinctUntilChanged().collect { v ->
                barView.visibility = if (v) View.VISIBLE else View.GONE
            }
        }
        root.postDelayed({ warmUp() }, 900)
        if (!isTv) {
            // Telefonda aşağı kaydırınca çubuk gizlenir, yukarı kaydırınca geri gelir
            lifecycleScope.launch {
                snapshotFlow { barCollapsed }.distinctUntilChanged().collect { c -> applyBarCollapsed(c) }
            }
            lifecycleScope.launch {
                snapshotFlow { currentTab?.loading == true || overlayNeeded }.distinctUntilChanged().collect { if (it) barCollapsed = false }
            }
        }
        lifecycleScope.launch {
            Prefs.state.collect { s ->
                cursor.speedLevel = s.cursorSpeed
                tabs.tabs.forEach { it.applySettings() }
                applyTheme()
            }
        }
    }

    // ---- Tarayıcı motorunu önceden başlat ----
    private var warm: WebView? = null

    /**
     * İlk WebView, Chromium'u ve işleyici süreci başlatır; zayıf TV'de saniyeler sürebilir.
     * Ana ekran çizildikten sonra boş bir sayfayla yapılır, ilk site hazır motorla açılır.
     */
    private fun warmUp() {
        if (warm != null || isFinishing || tabs.tabs.any { it.webView != null }) return
        runCatching { warm = WebView(this).apply { loadDataWithBaseURL(null, "<html></html>", "text/html", "utf-8", null) } }
        lifecycleScope.launch {
            snapshotFlow { currentTab?.finishedMs ?: 0L }.first { it > 0 }
            dropWarm()
        }
    }

    private fun dropWarm() {
        warm?.destroy()
        warm = null
    }

    /** Koyu/açık tema: TV'de varsayılan koyu, telefonda varsayılan sistemi izler. */
    private fun applyTheme() {
        val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val light = when (Prefs.current.theme) {
            com.mhmmtbg.browseview.data.ThemeMode.LIGHT -> true
            com.mhmmtbg.browseview.data.ThemeMode.DARK -> false
            com.mhmmtbg.browseview.data.ThemeMode.SYSTEM -> !systemDark && !isTv
        }
        if (com.mhmmtbg.browseview.ui.C.light != light) com.mhmmtbg.browseview.ui.C.light = light
        val bg = if (light) 0xFFF2F5F4.toInt() else 0xFF000000.toInt()
        root.setBackgroundColor(bg)
        window.decorView.setBackgroundColor(bg)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyTheme()
    }

    private fun detectTv(): Boolean {
        val um = getSystemService(Context.UI_MODE_SERVICE) as UiModeManager
        return um.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
            !packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN) ||
            packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun Int.dpPx(): Int = dp(this)

    /** Telefonda alttaki çubuk kaydırma ile gizlendi mi. */
    var barCollapsed by mutableStateOf(false)
    private var imeOpen = false
        set(value) {
            if (field != value) {
                field = value
                applyBarCollapsed(barCollapsed)
            }
        }
    private var scrollAccum = 0
    private var ignoreScrollUntil = 0L

    private fun applyBarCollapsed(collapsed: Boolean) {
        if (isTv) return
        val hide = (collapsed || imeOpen) && !findOpen
        val h = BAR_H.dpPx().toFloat()
        barView.animate().translationY(if (hide) h else 0f).setDuration(160).start()
        val lp = webContainer.layoutParams as FrameLayout.LayoutParams
        val want = if (hide) 0 else BAR_H.dpPx()
        if (lp.bottomMargin != want) {
            lp.bottomMargin = want
            webContainer.layoutParams = lp
            // Boyut değişiminin doğurduğu kaydırma olayları çubuğu geri tetiklemesin
            ignoreScrollUntil = System.currentTimeMillis() + 350
        }
    }

    override fun onPageScrolled(tab: BrowserTab, dy: Int, y: Int) {
        if (isTv || tab !== currentTab || findOpen) return
        if (System.currentTimeMillis() < ignoreScrollUntil) return
        if (y <= 0) {
            scrollAccum = 0
            barCollapsed = false
            return
        }
        if ((dy > 0) != (scrollAccum > 0)) scrollAccum = 0
        scrollAccum += dy
        val th = 24.dpPx()
        if (scrollAccum > th && !barCollapsed) barCollapsed = true
        if (scrollAccum < -th && barCollapsed) barCollapsed = false
    }

    private fun buildViews() {
        root = FrameLayout(this)
        root.setBackgroundColor(0xFF000000.toInt())

        webContainer = FrameLayout(this)
        // Telefon/tablet: adres çubuğu altta (tek elle kullanım); TV: üstte, sayfanın üzerinde açılır
        root.addView(webContainer, FrameLayout.LayoutParams(MATCH, MATCH).apply { bottomMargin = if (isTv) 0 else BAR_H.dpPx() })

        chipView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { VideoChip(this@MainActivity) }
        }
        root.addView(chipView, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.END).apply {
            // Varsayılan konum sitelerin alt menü çubuklarının üstünde
            bottomMargin = if (isTv) dp(32) else dp(96); marginEnd = dp(16)
        })
        // Boyut değişince (ör. sayı rozeti) kayıtlı konumu ekrana sığdırarak yeniden uygula
        chipView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> applyChipPosition() }

        // Yükleme göstergesi: araç çubuğu gizliyken de görünür
        val progressView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { LoadingIndicator(this@MainActivity) }
            isFocusable = false
        }
        root.addView(progressView, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))

        barView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { BarContent(this@MainActivity) }
        }
        root.addView(barView, FrameLayout.LayoutParams(MATCH, WRAP, if (isTv) Gravity.TOP else Gravity.BOTTOM))

        overlayView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { OverlayContent(this@MainActivity) }
        }
        root.addView(overlayView, FrameLayout.LayoutParams(MATCH, MATCH))

        customContainer = FrameLayout(this).apply {
            setBackgroundColor(0xFF000000.toInt())
            visibility = View.GONE
        }
        root.addView(customContainer, FrameLayout.LayoutParams(MATCH, MATCH))

        // İmleç kendi saydam penceresinde: hareket ettikçe yalnızca o katman çizilir,
        // altındaki web sayfası her karede yeniden çizilmez (TV'de akıcılık için kritik)
        cursorView = CursorView(this)
        root.post { attachCursorWindow() }
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateCursorWindow() }
        cursor = CursorController(
            root = root,
            view = cursorView,
            webView = { if (overlayNeeded) null else currentTab?.webView },
            // TV: üst kenarda çubuk açılır ama odak imleçte kalır; çubuğa imleçle tıklanır
            onTopEdge = { if (isTv && !barVisible) showBar(focus = false) },
            onMoved = { y ->
                // İmleç çubuğun altına inince çubuğu kendiliğinden gizle
                if (isTv && barVisible && !barHasFocus && y > dp(66 + 34)) barVisible = false
            },
            onLongPress = { x, y -> currentTab?.linkAt(x, y) },
        )
        cursor.enabled = false

        setContentView(root)

        // Android 15+ uçtan uca çizim: içerik durum/gezinme çubuğu ve klavyenin altına girmesin
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            if (isTv) {
                // TV'de klavye açılınca sayfayı yeniden boyutlandırma: ağır siteler saniyelerce donuyordu.
                // Klavye payı WebView'a iletilir; güncel WebView yalnızca görünür alanı kaydırır.
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                WindowInsetsCompat.Builder(insets)
                    .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.NONE)
                    .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.NONE)
                    .build()
            } else {
                if (customView != null) {
                    v.setPadding(0, 0, 0, 0)
                } else {
                    v.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
                }
                // Klavye açıkken alttaki adres çubuğu yer kaplamasın
                imeOpen = ime.bottom > 0
                WindowInsetsCompat.CONSUMED
            }
        }
    }

    // ================= Gezinme =================

    fun navigate(input: String) {
        val url = UrlUtil.toUrl(input, Prefs.current.searchEngine.template)
        if (url.isEmpty()) return
        val t = currentTab ?: tabs.newTab(null, false)
        t.load(url)
        tabs.attachCurrent()
        overlay = Overlay.NONE
        if (isTv) barVisible = false
    }

    /** Klavye/metin alanı kapanırken çakışma olmasın diye gezinmeyi bir sonraki kareye ertele. */
    fun navigateDeferred(input: String) {
        root.post { navigate(input) }
    }

    fun openAddress(prefill: String? = null) {
        addressText = prefill ?: currentTab?.takeIf { !it.showingHome }?.url ?: ""
        overlay = Overlay.ADDRESS
    }

    fun goHome() {
        currentTab?.let {
            it.webView?.evaluateJavascript(PageScripts.PAUSE_ALL, null)
            it.showingHome = true
        }
        overlay = Overlay.NONE
        if (isTv) barVisible = false
    }

    fun goBackOrHome() {
        val wv = currentTab?.webView
        if (wv != null && wv.canGoBack()) wv.goBack() else goHome()
    }

    /** Ana ekrandan, sekmede açık duran sayfaya dön. */
    fun returnToPage() {
        currentTab?.showingHome = false
        tabs.attachCurrent()
    }

    fun toggleShield(tab: BrowserTab) {
        val host = FilterEngine.hostOf(tab.url) ?: return
        if (!Prefs.current.adBlock) {
            Prefs.update { it.copy(adBlock = true) }
            toast("Reklam engelleme açıldı")
        } else {
            AdBlocker.toggleWhitelist(host)
            toast(if (AdBlocker.isWhitelisted(host)) "Bu sitede engelleme kapatıldı" else "Bu sitede engelleme açıldı")
        }
        tab.webView?.reload()
    }

    fun openLibrary(history: Boolean) {
        libraryHistory = history
        overlay = Overlay.LIBRARY
    }

    fun openFind() {
        overlay = Overlay.NONE
        barCollapsed = false
        findOpen = true
        if (isTv) barVisible = true
        applyBarCollapsed(false)
    }

    fun closeFind() {
        findOpen = false
        currentTab?.webView?.clearMatches()
        currentTab?.findTotal = 0
        hideBar()
        applyBarCollapsed(barCollapsed)
    }

    fun addToHome(url: String, title: String) {
        BrowserDb.saveSpeedDial(null, url, Titles.clean(title).ifBlank { FilterEngine.hostOf(url)?.removePrefix("www.") ?: url })
        toast("Ana ekrana eklendi")
    }

    fun share(url: String, title: String) {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url).putExtra(Intent.EXTRA_SUBJECT, title)
        runCatching { startActivity(Intent.createChooser(i, null)) }
    }

    fun copy(text: String) {
        (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
            .setPrimaryClip(android.content.ClipData.newPlainText("BrowseView", text))
        // Android 13+ kopyalamayı kendisi bildirir
        if (Build.VERSION.SDK_INT < 33) toast("Kopyalandı")
    }

    fun openLink(url: String, background: Boolean, incognito: Boolean = currentTab?.incognito == true) {
        overlay = Overlay.NONE
        if (background) {
            tabs.addBackground(url, incognito)
            toast("Arka planda açıldı")
        } else {
            tabs.newTab(url, incognito)
        }
    }

    fun downloadImage(url: String) {
        val t = currentTab ?: return
        onDownload(t, url, t.webView?.settings?.userAgentString ?: "", null, null)
    }

    fun goForward() {
        val wv = currentTab?.webView ?: return
        if (wv.canGoForward()) wv.goForward()
    }

    fun reloadOrStop() {
        val t = currentTab ?: return
        val wv = t.webView ?: return
        if (t.loading) wv.stopLoading() else wv.reload()
    }

    fun newTab(incognito: Boolean) {
        tabs.newTab(null, incognito)
        overlay = Overlay.NONE
    }

    fun selectTab(t: BrowserTab) {
        tabs.select(t)
        overlay = Overlay.NONE
    }

    fun openTabs() {
        currentTab?.captureThumbnail()
        settingsPage = null
        overlay = Overlay.TABS
    }

    fun showBar(focus: Boolean) {
        if (overlay != Overlay.NONE) return
        barVisible = true
        if (focus) barFocusTick++
    }

    fun hideBar() {
        if (isTv) barVisible = false
        barHasFocus = false
        barView.clearFocus()
        currentTab?.webView?.requestFocus()
    }

    fun toggleBar() {
        if (overlayNeeded) return
        if (isTv && barVisible) hideBar() else showBar(focus = true)
    }

    fun startVoice() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Ne aramak istiyorsunuz?")
        }
        try {
            voiceLauncher.launch(i)
        } catch (e: ActivityNotFoundException) {
            toast("Bu cihazda sesli arama bulunamadı")
        }
    }

    fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    // ================= VPN =================

    fun toggleVpn() {
        if (Vpn.active) Vpn.disconnect() else startVpn()
    }

    private fun startVpn() {
        if (Prefs.current.vpnSource == VpnSource.FILE && !Vpn.fileReady.value) {
            Vpn.fail("Önce bir WireGuard dosyası ekleyin.")
            return
        }
        try {
            val ask = android.net.VpnService.prepare(this)
            if (ask == null) Vpn.connect() else vpnPermission.launch(ask)
        } catch (_: Exception) {
            Vpn.fail("Bu cihazın yazılımı VPN uygulamalarına izin vermiyor.")
        }
    }

    fun pickVpnSource(source: VpnSource) {
        if (Prefs.current.vpnSource == source) return
        Prefs.update { it.copy(vpnSource = source) }
        // Bağlıyken seçim hemen geçerli olsun
        if (Vpn.active && (source == VpnSource.WARP || Vpn.fileReady.value)) Vpn.connect(source)
    }

    private fun onVpnConnected() {
        if (pendingOpen != null) {
            openPending()
            return
        }
        val t = currentTab ?: return
        if (!t.showingHome && t.error != null) {
            // Açılamayan sayfa VPN ile kendiliğinden yeniden denenir
            if (overlay == Overlay.VPN) overlay = Overlay.NONE
            t.retry()
            tabs.attachCurrent()
        }
    }

    fun openPending() {
        val p = pendingOpen ?: return
        pendingOpen = null
        if (overlay == Overlay.VPN) overlay = Overlay.NONE
        p()
    }

    fun chooseVpnFile() {
        try {
            vpnFilePicker.launch(arrayOf("*/*"))
        } catch (_: Exception) {
            toast(if (isTv) "Bu TV'de dosya seçici yok. Telefondan gönderin." else "Bu cihazda dosya seçici yok")
        }
    }

    private fun importVpnFile(uri: Uri) {
        lifecycleScope.launch {
            val (name, text) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val n = runCatching {
                    contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
                }.getOrNull() ?: "WireGuard dosyası"
                // WireGuard dosyaları birkaç yüz bayttır; yanlışlıkla seçilen büyük dosya belleği doldurmasın
                val body = runCatching {
                    contentResolver.openInputStream(uri)?.use { s ->
                        val buf = ByteArray(64 * 1024)
                        var n2 = 0
                        while (n2 < buf.size) { val r = s.read(buf, n2, buf.size - n2); if (r < 0) break; n2 += r }
                        String(buf, 0, n2)
                    }
                }.getOrNull()
                n to body
            }
            if (text == null) toast("Dosya okunamadı") else addVpnFile(text, name)
        }
    }

    fun pasteVpnFile() {
        val clip = (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).primaryClip
        val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        if (text.isNullOrBlank()) toast("Önce WireGuard metnini kopyalayın") else addVpnFile(text, "Yapıştırılan dosya")
    }

    private fun addVpnFile(text: String, name: String) {
        val err = Vpn.importText(text, name)
        if (err != null) Toast.makeText(this, err, Toast.LENGTH_LONG).show() else toast("WireGuard dosyası eklendi")
    }

    // ================= Video =================

    fun play(c: MediaCandidate) {
        val t = currentTab
        t?.webView?.evaluateJavascript(PageScripts.PAUSE_ALL, null)
        val ua = t?.webView?.settings?.userAgentString
        val cookie = CookieManager.getInstance().getCookie(c.url)
        val headers = Bundle()
        if (!ua.isNullOrEmpty()) headers.putString("User-Agent", ua)
        c.referer?.takeIf { it.startsWith("http") }?.let { headers.putString("Referer", it) }
        c.origin?.takeIf { it.startsWith("http") }?.let { headers.putString("Origin", it) }
        if (!cookie.isNullOrEmpty()) headers.putString("Cookie", cookie)
        val title = c.pageTitle.ifBlank { t?.title ?: "" }.ifBlank { c.label }
        val page = c.pageUrl.ifEmpty { t?.url ?: "" }
        startActivity(PlayerActivity.intent(this, c.url, c.kind.name, title, headers, page, t?.incognito == true))
        overlay = Overlay.NONE
    }

    fun playBest() {
        val t = currentTab ?: return
        when (t.media.size) {
            0 -> overlay = Overlay.VIDEOS
            1 -> play(t.media[0])
            else -> overlay = Overlay.VIDEOS
        }
    }

    /** Otomatik mod: sayfada oynatma başladı ama akış henüz yakalanmadıysa, gelince açılır. */
    private var pendingAutoPlayUntil = 0L

    override fun onMediaFound(tab: BrowserTab, candidate: MediaCandidate) {
        if (tab !== currentTab) return
        if (System.currentTimeMillis() < pendingAutoPlayUntil) autoOpen(tab)
    }

    override fun onPagePlay(tab: BrowserTab) {
        if (tab !== currentTab || Prefs.current.videoMode != VideoMode.AUTO_OPEN) return
        if (tab.media.isEmpty()) {
            pendingAutoPlayUntil = System.currentTimeMillis() + 12_000
        } else {
            autoOpen(tab)
        }
    }

    private fun autoOpen(tab: BrowserTab) {
        if (Prefs.current.videoMode != VideoMode.AUTO_OPEN || tab.autoOpenedForPage || overlay != Overlay.NONE) return
        val best = tab.media.firstOrNull() ?: return
        tab.autoOpenedForPage = true
        pendingAutoPlayUntil = 0L
        play(best)
    }

    // ---- Yönlendirme / açılır pencere bildirimi ----
    var blockedNotice by mutableStateOf<BlockedNotice?>(null)
    private var lastNoticeAt = 0L

    override fun onNavigationBlocked(tab: BrowserTab, url: String, popup: Boolean) {
        if (tab !== currentTab || !Prefs.current.showRedirectNotice) return
        val now = System.currentTimeMillis()
        if (now - lastNoticeAt < 1500 && blockedNotice != null) return
        lastNoticeAt = now
        val n = BlockedNotice(url, popup, now)
        blockedNotice = n
        root.postDelayed({ if (blockedNotice === n) blockedNotice = null }, 6000)
    }

    fun openBlocked(n: BlockedNotice) {
        blockedNotice = null
        if (n.url.isNotEmpty()) currentTab?.let { it.webView?.loadUrl(n.url) }
    }

    override fun onPlayDirect(tab: BrowserTab, candidate: MediaCandidate) {
        play(candidate)
    }

    // ================= Video düğmesi konumu =================

    private fun clampChip(tx: Float, ty: Float): Pair<Float, Float> {
        val v = chipView
        if (v.width == 0 || root.width == 0) return tx to ty
        val minX = (root.paddingLeft - v.left).toFloat()
        val maxX = (root.width - root.paddingRight - v.right).toFloat()
        val minY = (root.paddingTop - v.top).toFloat()
        val maxY = (root.height - root.paddingBottom - v.bottom).toFloat()
        return tx.coerceIn(minOf(minX, maxX), maxOf(minX, maxX)) to ty.coerceIn(minOf(minY, maxY), maxOf(minY, maxY))
    }

    fun moveChipBy(dx: Float, dy: Float) {
        val (x, y) = clampChip(chipView.translationX + dx, chipView.translationY + dy)
        chipView.translationX = x
        chipView.translationY = y
    }

    private fun applyChipPosition() {
        val d = resources.displayMetrics.density
        val s = Prefs.current
        val (x, y) = clampChip(s.chipX * d, s.chipY * d)
        chipView.translationX = x
        chipView.translationY = y
    }

    fun saveChipPosition() {
        val d = resources.displayMetrics.density
        val x = chipView.translationX / d
        val y = chipView.translationY / d
        Prefs.update { it.copy(chipX = x, chipY = y) }
    }

    fun toggleChipMove() {
        chipMoveMode = !chipMoveMode
        chipKeyDownSeen = false
        if (!chipMoveMode) saveChipPosition()
        else toast(if (isTv) "Yön tuşlarıyla taşıyın, OK ile bitirin" else "Sürükleyin, bitince simgeye dokunun")
    }

    // ================= TabHost =================

    override fun onLinkMenu(tab: BrowserTab, target: LinkTarget) {
        if (tab !== currentTab || overlay != Overlay.NONE) return
        linkTarget = target
        overlay = Overlay.LINK
    }

    override fun chooseFile(callback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams): Boolean {
        fileCallback?.onReceiveValue(null)
        fileCallback = callback
        return try {
            fileLauncher.launch(params.createIntent())
            true
        } catch (_: Exception) {
            fileCallback = null
            toast("Bu cihazda dosya seçici yok")
            false
        }
    }

    private var rendererGoneAt = 0L

    override fun onRendererGone(tab: BrowserTab) {
        if (tab !== currentTab || tab.showingHome) return
        val now = System.currentTimeMillis()
        // Üst üste oluyorsa sayfa bu cihaza ağır geliyordur; döngüye girmek yerine ana ekrana dön
        if (now - rendererGoneAt < 20_000) {
            tab.showingHome = true
            toast("Sayfa belleğe sığmadı. Ana ekrana dönüldü.")
        } else {
            tabs.onTrimMemory()
            root.post { if (tab === currentTab) tabs.attachCurrent() }
            toast("Bellek doldu, sayfa yenileniyor")
        }
        rendererGoneAt = now
    }

    private fun immersive(on: Boolean) {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            if (on) {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            } else {
                show(WindowInsetsCompat.Type.systemBars())
            }
        }
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (!isTv) {
            requestedOrientation = if (on) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        ViewCompat.requestApplyInsets(root)
    }

    override fun openInNewTab(url: String, from: BrowserTab) {
        tabs.newTab(url, from.incognito)
    }

    override fun showCustomView(view: View, callback: WebChromeClient.CustomViewCallback) {
        if (customView != null) {
            callback.onCustomViewHidden()
            return
        }
        // Otomatik mod: tam ekran istenince yakalanan akışı dahili oynatıcıda aç
        val t = currentTab
        if (Prefs.current.videoMode == VideoMode.AUTO_OPEN && t != null && t.media.isNotEmpty()) {
            try {
                callback.onCustomViewHidden()
            } catch (_: Exception) {
            }
            t.autoOpenedForPage = false
            autoOpen(t)
            return
        }
        customView = view
        customCallback = callback
        customContainer.addView(view, FrameLayout.LayoutParams(MATCH, MATCH))
        customContainer.visibility = View.VISIBLE
        barVisible = false
        immersive(true)
    }

    override fun hideCustomView() {
        val v = customView ?: return
        customContainer.removeView(v)
        customContainer.visibility = View.GONE
        customView = null
        immersive(false)
        val cb = customCallback
        customCallback = null
        try {
            cb?.onCustomViewHidden()
        } catch (_: Exception) {
        }
    }

    override fun onDownload(tab: BrowserTab, url: String, userAgent: String, contentDisposition: String?, mimeType: String?) {
        try {
            val name = URLUtil.guessFileName(url, contentDisposition, mimeType)
            val req = DownloadManager.Request(Uri.parse(url)).apply {
                setMimeType(mimeType)
                addRequestHeader("User-Agent", userAgent)
                CookieManager.getInstance().getCookie(url)?.let { addRequestHeader("Cookie", it) }
                setTitle(name)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
                } else {
                    setDestinationInExternalFilesDir(this@MainActivity, Environment.DIRECTORY_DOWNLOADS, name)
                }
            }
            (getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
            toast(if (Vpn.active) "İndiriliyor (VPN dışından): $name" else "İndiriliyor: $name")
        } catch (e: Exception) {
            toast("İndirme başlatılamadı")
        }
    }

    override fun onExternalIntent(intent: Intent): Boolean = try {
        intent.addCategory(Intent.CATEGORY_BROWSABLE)
        intent.component = null
        intent.selector = null
        startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }

    // ================= Ayarlar eylemleri =================

    fun clearCache() {
        currentTab?.webView?.clearCache(true) ?: WebView(this).apply { clearCache(true); destroy() }
        toast("Önbellek temizlendi")
    }

    fun clearCookies() {
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
        toast("Çerezler ve site verileri temizlendi")
    }

    fun clearHistory() {
        BrowserDb.clearHistory()
        tabs.tabs.forEach { it.webView?.clearHistory() }
        toast("Geçmiş temizlendi")
    }

    fun setCursorMode(mode: CursorMode) {
        Prefs.update { it.copy(cursorMode = mode) }
        cursorOn = when (mode) {
            CursorMode.ALWAYS -> true
            CursorMode.OFF -> false
            CursorMode.AUTO -> isTv
        }
    }

    // ================= Tuşlar =================

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        // Telefonda dokunulunca imleci gizle (yön tuşuna basılınca tekrar çıkar)
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && cursorOn && !isTv && Prefs.current.cursorMode == CursorMode.AUTO) {
            cursorOn = false
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val code = e.keyCode
        val down = e.action == KeyEvent.ACTION_DOWN

        // Video düğmesini taşıma modu: yön tuşları düğmeyi taşır
        if (chipMoveMode) {
            val step = dp(if (e.repeatCount > 6) 40 else if (e.repeatCount > 2) 24 else 12).toFloat()
            when (code) {
                KeyEvent.KEYCODE_DPAD_LEFT -> { if (down) moveChipBy(-step, 0f); return true }
                KeyEvent.KEYCODE_DPAD_RIGHT -> { if (down) moveChipBy(step, 0f); return true }
                KeyEvent.KEYCODE_DPAD_UP -> { if (down) moveChipBy(0f, -step); return true }
                KeyEvent.KEYCODE_DPAD_DOWN -> { if (down) moveChipBy(0f, step); return true }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                    // Moda girerken basılan OK'un bırakılması modu hemen kapatmasın
                    if (down) chipKeyDownSeen = true else if (chipKeyDownSeen) {
                        chipKeyDownSeen = false
                        toggleChipMove()
                    }
                    return true
                }
            }
        }

        when (code) {
            KeyEvent.KEYCODE_BACK -> {
                if (down) {
                    if (e.repeatCount == 0) {
                        backDownAt = e.eventTime
                        backLongHandled = false
                    } else if (!backLongHandled && e.eventTime - backDownAt > 650) {
                        backLongHandled = true
                        toggleBar()
                    }
                } else if (e.action == KeyEvent.ACTION_UP) {
                    if (!backLongHandled && !e.isCanceled) handleBack()
                    backLongHandled = false
                }
                return true
            }
            KeyEvent.KEYCODE_MENU -> {
                if (!down) toggleBar()
                return true
            }
            KeyEvent.KEYCODE_SEARCH -> {
                if (!down) openAddress()
                return true
            }
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_HEADSETHOOK -> {
                if (!down) currentTab?.webView?.evaluateJavascript(PageScripts.TOGGLE_PLAY, null)
                return true
            }
            KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_CHANNEL_UP -> {
                if (!overlayNeeded) {
                    if (down) {
                        val wv = currentTab?.webView
                        val dir = if (code == KeyEvent.KEYCODE_PAGE_UP || code == KeyEvent.KEYCODE_CHANNEL_UP) -1 else 1
                        wv?.let { it.scrollBy(0, (it.height * 0.8f).toInt() * dir) }
                    }
                    return true
                }
            }
        }

        if (customView == null && !overlayNeeded) {
            val barFocused = barHasFocus && (barVisible || !isTv)
            if (barFocused) {
                if (down && code == KeyEvent.KEYCODE_DPAD_DOWN && !findOpen) {
                    hideBar()
                    return true
                }
                return super.dispatchKeyEvent(e)
            }
            // Telefonda yön tuşu gelirse imleci aç (TV davranışını telefonda denemek için)
            if (!cursorOn && isDpad(code) && Prefs.current.cursorMode != CursorMode.OFF) {
                cursorOn = true
            }
            if (cursorOn && cursor.enabled && cursor.handleKey(e)) return true
        } else if (customView != null && cursorOn && cursor.handleKey(e)) {
            return true
        }
        return super.dispatchKeyEvent(e)
    }

    private fun isDpad(code: Int) = code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN ||
        code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_DPAD_CENTER

    private fun handleBack() {
        if (customView != null) {
            hideCustomView()
            return
        }
        if (overlay == Overlay.SETTINGS && settingsPage != null && resources.configuration.screenWidthDp < 600) {
            settingsPage = null
            return
        }
        if (overlay != Overlay.NONE) {
            overlay = Overlay.NONE
            return
        }
        if (findOpen) {
            closeFind()
            return
        }
        if (barVisible && isTv) {
            hideBar()
            return
        }
        if (!isTv && barHasFocus) {
            hideBar()
            return
        }
        val t = currentTab ?: return
        if (t.error != null) {
            t.error = null
            goBackOrHome()
            return
        }
        if (t.showingHome) {
            // Sayfaya dönüş düğmeyle; Geri burada her zaman çıkışı sorar (döngüye girmez)
            overlay = Overlay.EXIT
            return
        }
        val wv = t.webView
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
            return
        }
        goHome()
    }

    // ================= Yaşam döngüsü =================

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_VIEW) {
            overlay = Overlay.NONE
            if (isTv) barVisible = false
            val url = intent.dataString ?: return
            if (Vpn.state.value == VpnState.Connecting) {
                pendingOpen = { tabs.newTab(url, false) }
                overlay = Overlay.VPN
            } else {
                tabs.newTab(url, false)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        root.removeCallbacks(idleSuspender)
        currentTab?.webView?.let {
            it.onPause()
            it.pauseTimers()
        }
        CookieManager.getInstance().flush()
        saveSession()
    }

    private fun saveSession() {
        val p = Prefs.current
        if (!p.restoreTabs || (p.clearOnExit && isFinishing)) SessionStore.clear(this) else SessionStore.save(this, tabs.session())
    }

    /** Her dakika: 5 dakikadır kullanılmayan arka plan sekmelerini uyut. */
    private val idleSuspender = object : Runnable {
        override fun run() {
            tabs.suspendIdleTabs()
            root.postDelayed(this, 60_000)
        }
    }

    override fun onResume() {
        super.onResume()
        root.removeCallbacks(idleSuspender)
        root.postDelayed(idleSuspender, 60_000)
        currentTab?.webView?.let {
            it.resumeTimers()
            it.onResume()
        }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Sistem bellek sıkıntısı bildirdiğinde arka plan sekmelerini hemen uyut
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE) {
            tabs.onTrimMemory()
            dropWarm()
        }
    }

    private var cursorLp: WindowManager.LayoutParams? = null

    private fun attachCursorWindow() {
        if (cursorLp != null || isFinishing || cursorView.parent != null) return
        val token = window.decorView.windowToken
        if (token == null) {
            root.postDelayed({ attachCursorWindow() }, 100)
            return
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )
        lp.token = token
        lp.gravity = Gravity.TOP or Gravity.START
        lp.title = "BrowseViewCursor"
        fillCursorRect(lp)
        try {
            windowManager.addView(cursorView, lp)
            cursorLp = lp
        } catch (e: Exception) {
            // Pencere eklenemezse eski yönteme dön
            root.addView(cursorView, FrameLayout.LayoutParams(MATCH, MATCH))
        }
    }

    private fun fillCursorRect(lp: WindowManager.LayoutParams) {
        val loc = IntArray(2)
        root.getLocationOnScreen(loc)
        lp.x = loc[0] + root.paddingLeft
        lp.y = loc[1] + root.paddingTop
        lp.width = (root.width - root.paddingLeft - root.paddingRight).coerceAtLeast(1)
        lp.height = (root.height - root.paddingTop - root.paddingBottom).coerceAtLeast(1)
    }

    private fun updateCursorWindow() {
        val lp = cursorLp ?: return
        val old = intArrayOf(lp.x, lp.y, lp.width, lp.height)
        fillCursorRect(lp)
        if (old[0] != lp.x || old[1] != lp.y || old[2] != lp.width || old[3] != lp.height) {
            try {
                windowManager.updateViewLayout(cursorView, lp)
            } catch (_: Exception) {
            }
        }
    }

    override fun onDestroy() {
        if (isFinishing && Prefs.current.clearOnExit) {
            // Çıkışta önbellek, çerezler ve site verileri temizlenir
            try {
                currentTab?.webView?.clearCache(true)
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
                WebStorage.getInstance().deleteAllData()
            } catch (_: Exception) {
            }
        }
        // VPN yalnızca uygulama açıkken anlamlı; kapanınca tünel de kapanır
        if (isFinishing) Vpn.disconnect()
        root.removeCallbacks(idleSuspender)
        if (cursorLp != null) {
            try {
                windowManager.removeViewImmediate(cursorView)
            } catch (_: Exception) {
            }
            cursorLp = null
        }
        hideCustomView()
        dropWarm()
        tabs.destroyAll()
        super.onDestroy()
    }

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private const val BAR_H = 58
    }
}
