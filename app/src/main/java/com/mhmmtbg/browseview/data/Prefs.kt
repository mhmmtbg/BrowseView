package com.mhmmtbg.browseview.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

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
}

enum class CursorMode(val label: String) {
    AUTO("Otomatik"),
    ALWAYS("Her zaman"),
    OFF("Kapalı"),
}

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
)

/** Kullanıcı tercihleri: SharedPreferences üzerinde, değişiklikler StateFlow ile yayılır. */
object Prefs {
    private lateinit var sp: SharedPreferences
    private val _state = MutableStateFlow(PrefsState())
    val state: StateFlow<PrefsState> get() = _state
    val current: PrefsState get() = _state.value

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("browseview", Context.MODE_PRIVATE)
        _state.value = load()
        // Düşük RAM'li cihazlar (ör. 2.8 GB'lık TV'ler) için bir kereye mahsus hafif ayarlar:
        // EasyPrivacy (~50 bin izleyici kuralı) kapalı, bellekte en fazla 2 sekme
        if (!sp.getBoolean("lowRamTuned", false)) {
            if (com.mhmmtbg.browseview.adblock.AdBlocker.isLowMemoryDevice(ctx)) {
                update { it.copy(enabledLists = it.enabledLists - "easyprivacy", maxLiveTabs = minOf(it.maxLiveTabs, 2)) }
            }
            sp.edit().putBoolean("lowRamTuned", true).apply()
        }
    }

    @Synchronized
    fun update(f: (PrefsState) -> PrefsState) {
        val n = f(_state.value)
        _state.value = n
        save(n)
    }

    private fun load(): PrefsState {
        val d = PrefsState()
        return PrefsState(
            searchEngine = enumOr(sp.getString("search", null), d.searchEngine),
            uaMode = enumOr(sp.getString("ua", null), d.uaMode),
            adBlock = sp.getBoolean("adblock", d.adBlock),
            blockPopups = sp.getBoolean("popups", d.blockPopups),
            whitelist = sp.getStringSet("whitelist", null)?.toSet() ?: d.whitelist,
            enabledLists = sp.getStringSet("lists", null)?.toSet() ?: d.enabledLists,
            lastFilterUpdate = sp.getLong("filterUpdate", 0L),
            videoMode = enumOr(sp.getString("video", null), d.videoMode),
            cursorMode = enumOr(sp.getString("cursor", null), d.cursorMode),
            cursorSpeed = sp.getInt("cursorSpeed", d.cursorSpeed),
            maxLiveTabs = sp.getInt("maxTabs", d.maxLiveTabs),
            chipX = sp.getFloat("chipX", 0f),
            chipY = sp.getFloat("chipY", 0f),
        )
    }

    private fun save(s: PrefsState) {
        sp.edit()
            .putString("search", s.searchEngine.name)
            .putString("ua", s.uaMode.name)
            .putBoolean("adblock", s.adBlock)
            .putBoolean("popups", s.blockPopups)
            .putStringSet("whitelist", HashSet(s.whitelist))
            .putStringSet("lists", HashSet(s.enabledLists))
            .putLong("filterUpdate", s.lastFilterUpdate)
            .putString("video", s.videoMode.name)
            .putString("cursor", s.cursorMode.name)
            .putInt("cursorSpeed", s.cursorSpeed)
            .putInt("maxTabs", s.maxLiveTabs)
            .putFloat("chipX", s.chipX)
            .putFloat("chipY", s.chipY)
            .apply()
    }

    private inline fun <reified T : Enum<T>> enumOr(name: String?, def: T): T =
        if (name == null) def else runCatching { enumValueOf<T>(name) }.getOrDefault(def)
}
