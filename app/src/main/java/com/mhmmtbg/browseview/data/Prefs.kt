package com.mhmmtbg.browseview.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

enum class SearchEngine(val label: String, val template: String) {
    GOOGLE("Google", "https://www.google.com/search?q=%s"),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    BING("Bing", "https://www.bing.com/search?q=%s"),
    YANDEX("Yandex", "https://yandex.com.tr/search/?text=%s"),
}

enum class UaMode(val label: String) {
    AUTO("Otomatik"),
    MOBILE("Mobil"),
    DESKTOP("Masaüstü"),
    TV("TV"),
}

enum class VideoMode(val label: String) {
    NOTIFY("Buton göster"),
    AUTO_OPEN("Otomatik aç"),
    OFF("Kapalı"),
}

enum class CursorMode(val label: String) {
    AUTO("Otomatik"),
    ALWAYS("Her zaman"),
    OFF("Kapalı"),
}

enum class ThemeMode(val label: String) {
    SYSTEM("Sistem"),
    DARK("Koyu"),
    LIGHT("Açık"),
}

enum class VpnSource { WARP, FILE }

data class PrefsState(
    val searchEngine: SearchEngine = SearchEngine.GOOGLE,
    val uaMode: UaMode = UaMode.AUTO,
    val adBlock: Boolean = true,
    val blockPopups: Boolean = true,
    val whitelist: Set<String> = emptySet(),
    val enabledLists: Set<String> = setOf("easylist", "easyprivacy", "pgl", "turkish"),
    val lastFilterUpdate: Long = 0L,
    val videoMode: VideoMode = VideoMode.NOTIFY,
    val cursorMode: CursorMode = CursorMode.AUTO,
    val cursorSpeed: Int = 2,
    val maxLiveTabs: Int = 3,
    val chipX: Float = 0f,
    val chipY: Float = 0f,
    // Oynatıcı
    val seekSeconds: Int = 10,
    val gestureSensitivity: Int = 2,
    /** Oynatıcı kenar gradyanının koyuluğu: 1 = çok şeffaf, 2 = orta, 3 = az şeffaf. */
    val playerUiLevel: Int = 2,
    val pip: Boolean = true,
    // Görünüm / gizlilik
    val theme: ThemeMode = ThemeMode.DARK,
    val clearOnExit: Boolean = false,
    val showRedirectNotice: Boolean = true,
    val restoreTabs: Boolean = true,
    val searchSuggest: Boolean = true,
    /** Koyu görünümü olmayan siteleri de koyulaştır. */
    val darkPages: Boolean = false,
    val resumeVideos: Boolean = true,
    /** Sayfanın çalışması için gerekmeyen istekleri atla (TV ve düşük bellekli cihazlarda varsayılan). */
    val fastLoad: Boolean = false,
    // VPN
    val vpnSource: VpnSource = VpnSource.WARP,
    val vpnAuto: Boolean = false,
    val vpnFileName: String = "",
)

private val Context.prefsStore: DataStore<Preferences> by preferencesDataStore(
    name = "browseview_prefs",
    // Eski SharedPreferences ayarları ilk açılışta otomatik taşınır
    produceMigrations = { ctx -> listOf(SharedPreferencesMigration(ctx, "browseview")) },
)

/**
 * Kullanıcı tercihleri Jetpack DataStore'da tutulur. Arayüz ve tarayıcı kodu eşzamanlı
 * okuma yaptığı için değerler bellekteki bir StateFlow'da önbelleğe alınır; yazmalar
 * sırayla arka planda DataStore'a işlenir.
 */
object Prefs {
    private lateinit var ds: DataStore<Preferences>
    private val writer = CoroutineScope(SupervisorJob() + java.util.concurrent.Executors.newSingleThreadExecutor().asCoroutineDispatcher())
    private val _state = MutableStateFlow(PrefsState())
    val state: StateFlow<PrefsState> get() = _state
    val current: PrefsState get() = _state.value

    private object K {
        val search = stringPreferencesKey("search")
        val ua = stringPreferencesKey("ua")
        val adblock = booleanPreferencesKey("adblock")
        val popups = booleanPreferencesKey("popups")
        val whitelist = stringSetPreferencesKey("whitelist")
        val lists = stringSetPreferencesKey("lists")
        val filterUpdate = longPreferencesKey("filterUpdate")
        val video = stringPreferencesKey("video")
        val cursor = stringPreferencesKey("cursor")
        val cursorSpeed = intPreferencesKey("cursorSpeed")
        val maxTabs = intPreferencesKey("maxTabs")
        val chipX = floatPreferencesKey("chipX")
        val chipY = floatPreferencesKey("chipY")
        val seek = intPreferencesKey("seekSeconds")
        val gesture = intPreferencesKey("gestureSensitivity")
        val playerUi = intPreferencesKey("playerUiLevel")
        val pip = booleanPreferencesKey("pip")
        val theme = stringPreferencesKey("theme")
        val clearOnExit = booleanPreferencesKey("clearOnExit")
        val redirectNotice = booleanPreferencesKey("redirectNotice")
        val restoreTabs = booleanPreferencesKey("restoreTabs")
        val searchSuggest = booleanPreferencesKey("searchSuggest")
        val darkPages = booleanPreferencesKey("darkPages")
        val resumeVideos = booleanPreferencesKey("resumeVideos")
        val fastLoad = booleanPreferencesKey("fastLoad")
        val vpnSource = stringPreferencesKey("vpnSource")
        val vpnAuto = booleanPreferencesKey("vpnAuto")
        val vpnFileName = stringPreferencesKey("vpnFileName")
        val lowRamTuned = booleanPreferencesKey("lowRamTuned")
        val themeDefaulted = booleanPreferencesKey("themeDefaulted")
    }

    fun init(ctx: Context) {
        ds = ctx.applicationContext.prefsStore
        // Tek seferlik küçük okuma: uygulama açılırken ayarların hazır olması gerekir
        val p = runBlocking { runCatching { ds.data.first() }.getOrNull() }
        if (p != null) _state.value = fromPrefs(p)

        if (p?.get(K.lowRamTuned) != true) {
            // Düşük RAM'li cihazlar (ör. 2.8 GB'lık TV'ler) için bir kereye mahsus hafif ayarlar
            if (com.mhmmtbg.browseview.adblock.AdBlocker.isLowMemoryDevice(ctx)) {
                update { it.copy(enabledLists = it.enabledLists - "easyprivacy", maxLiveTabs = minOf(it.maxLiveTabs, 2)) }
            }
            writer.launch { runCatching { ds.edit { it[K.lowRamTuned] = true } } }
        }
        // Hiç seçilmediyse cihaza göre karar ver
        if (p?.get(K.fastLoad) == null) {
            val tv = ctx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
            val on = tv || com.mhmmtbg.browseview.adblock.AdBlocker.isLowMemoryDevice(ctx)
            update { it.copy(fastLoad = on) }
        }
        if (p?.get(K.themeDefaulted) != true) {
            // Telefonda varsayılan tema sistemi izler; TV'de koyu kalır
            val tv = ctx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
            if (!tv && p?.get(K.theme) == null) update { it.copy(theme = ThemeMode.SYSTEM) }
            writer.launch { runCatching { ds.edit { it[K.themeDefaulted] = true } } }
        }
    }

    @Synchronized
    fun update(f: (PrefsState) -> PrefsState) {
        val n = f(_state.value)
        _state.value = n
        writer.launch { runCatching { ds.edit { save(it, n) } } }
    }

    private fun fromPrefs(p: Preferences): PrefsState {
        val d = PrefsState()
        return PrefsState(
            searchEngine = enumOr(p[K.search], d.searchEngine),
            uaMode = enumOr(p[K.ua], d.uaMode),
            adBlock = p[K.adblock] ?: d.adBlock,
            blockPopups = p[K.popups] ?: d.blockPopups,
            whitelist = p[K.whitelist] ?: d.whitelist,
            enabledLists = p[K.lists] ?: d.enabledLists,
            lastFilterUpdate = p[K.filterUpdate] ?: 0L,
            videoMode = enumOr(p[K.video], d.videoMode),
            cursorMode = enumOr(p[K.cursor], d.cursorMode),
            cursorSpeed = p[K.cursorSpeed] ?: d.cursorSpeed,
            maxLiveTabs = p[K.maxTabs] ?: d.maxLiveTabs,
            chipX = p[K.chipX] ?: 0f,
            chipY = p[K.chipY] ?: 0f,
            seekSeconds = p[K.seek] ?: d.seekSeconds,
            gestureSensitivity = p[K.gesture] ?: d.gestureSensitivity,
            playerUiLevel = p[K.playerUi] ?: d.playerUiLevel,
            pip = p[K.pip] ?: d.pip,
            theme = enumOr(p[K.theme], d.theme),
            clearOnExit = p[K.clearOnExit] ?: d.clearOnExit,
            showRedirectNotice = p[K.redirectNotice] ?: d.showRedirectNotice,
            restoreTabs = p[K.restoreTabs] ?: d.restoreTabs,
            searchSuggest = p[K.searchSuggest] ?: d.searchSuggest,
            darkPages = p[K.darkPages] ?: d.darkPages,
            resumeVideos = p[K.resumeVideos] ?: d.resumeVideos,
            fastLoad = p[K.fastLoad] ?: d.fastLoad,
            vpnSource = enumOr(p[K.vpnSource], d.vpnSource),
            vpnAuto = p[K.vpnAuto] ?: d.vpnAuto,
            vpnFileName = p[K.vpnFileName] ?: d.vpnFileName,
        )
    }

    private fun save(m: MutablePreferences, s: PrefsState) {
        m[K.search] = s.searchEngine.name
        m[K.ua] = s.uaMode.name
        m[K.adblock] = s.adBlock
        m[K.popups] = s.blockPopups
        m[K.whitelist] = s.whitelist
        m[K.lists] = s.enabledLists
        m[K.filterUpdate] = s.lastFilterUpdate
        m[K.video] = s.videoMode.name
        m[K.cursor] = s.cursorMode.name
        m[K.cursorSpeed] = s.cursorSpeed
        m[K.maxTabs] = s.maxLiveTabs
        m[K.chipX] = s.chipX
        m[K.chipY] = s.chipY
        m[K.seek] = s.seekSeconds
        m[K.gesture] = s.gestureSensitivity
        m[K.playerUi] = s.playerUiLevel
        m[K.pip] = s.pip
        m[K.theme] = s.theme.name
        m[K.clearOnExit] = s.clearOnExit
        m[K.redirectNotice] = s.showRedirectNotice
        m[K.restoreTabs] = s.restoreTabs
        m[K.searchSuggest] = s.searchSuggest
        m[K.darkPages] = s.darkPages
        m[K.resumeVideos] = s.resumeVideos
        m[K.fastLoad] = s.fastLoad
        m[K.vpnSource] = s.vpnSource.name
        m[K.vpnAuto] = s.vpnAuto
        m[K.vpnFileName] = s.vpnFileName
    }

    private inline fun <reified T : Enum<T>> enumOr(name: String?, def: T): T =
        if (name == null) def else runCatching { enumValueOf<T>(name) }.getOrDefault(def)
}
