package com.mhmmtbg.browseview.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mhmmtbg.browseview.BuildConfig
import com.mhmmtbg.browseview.MainActivity
import com.mhmmtbg.browseview.Overlay
import com.mhmmtbg.browseview.adblock.AdBlocker
import com.mhmmtbg.browseview.data.CursorMode
import com.mhmmtbg.browseview.data.Prefs
import com.mhmmtbg.browseview.data.PrefsState
import com.mhmmtbg.browseview.data.SearchEngine
import com.mhmmtbg.browseview.data.ThemeMode
import com.mhmmtbg.browseview.data.UaMode
import com.mhmmtbg.browseview.data.VideoMode
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SettingsPage(val title: String, val icon: ImageVector) {
    GENERAL("Arama ve görünüm", Ico.Search),
    ADS("Reklam engelleme", Ico.ShieldCheck),
    VIDEO("Video ve oynatıcı", Ico.Video),
    REMOTE("Kumanda ve bellek", Ico.Remote),
    VPN("VPN", Ico.Key),
    PRIVACY("Gizlilik", Ico.Lock),
    ABOUT("Hakkında", Ico.Info),
}

/** Geniş ekranda sol tarafta bölümler, sağda seçenekler; telefonda önce liste, sonra bölüm. */
@Composable
fun SettingsScreen(act: MainActivity) {
    val wide = isWide()
    val page = act.settingsPage
    if (wide) {
        FullPage("Ayarlar", act) {
            Row(Modifier.weight(1f)) {
                Column(Modifier.width(260.dp).fillMaxHeight().verticalScroll(rememberScrollState())) {
                    val selected = page ?: SettingsPage.GENERAL
                    SettingsPage.entries.forEach { p ->
                        MenuRow(p.icon, p.title, { act.settingsPage = p }, autoFocus = act.isTv && p == selected, bg = if (p == selected) C.surface2 else Color.Transparent)
                    }
                }
                Spacer(Modifier.width(24.dp))
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) { PageBody(act, page ?: SettingsPage.GENERAL) }
            }
        }
    } else if (page == null) {
        FullPage("Ayarlar", act) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SettingsPage.entries.forEach { p -> MenuRow(p.icon, p.title, { act.settingsPage = p }) }
            }
        }
    } else {
        FullPage(page.title, act, onBack = { act.settingsPage = null }) {
            Column(Modifier.verticalScroll(rememberScrollState())) { PageBody(act, page) }
        }
    }
}

private fun set(f: (PrefsState) -> PrefsState) = Prefs.update(f)

@Composable
private fun PageBody(act: MainActivity, page: SettingsPage) {
    val s by Prefs.state.collectAsState()
    when (page) {
        SettingsPage.GENERAL -> {
            Choice("Arama motoru", SearchEngine.entries, s.searchEngine, { it.label }) { v -> set { it.copy(searchEngine = v) } }
            Toggle("Yazarken arama önerileri", s.searchSuggest, "Yazdıklarınız öneri için arama motoruna gönderilir. Gizli sekmede kapalıdır.") { v -> set { it.copy(searchSuggest = v) } }
            Choice("Tema", ThemeMode.entries, s.theme, { it.label }) { v -> set { it.copy(theme = v) } }
            Toggle("Siteleri de koyulaştır", s.darkPages, "Koyu görünümü olmayan sitelerin renkleri uyarlanır.") { v -> set { it.copy(darkPages = v) } }
            Choice("Site sürümü", UaMode.entries, s.uaMode, { if (it == UaMode.AUTO) "Otomatik (mobil)" else it.label }, "Mobil sürüm daha hafiftir. Tek sekme için menüdeki Masaüstü sürümü'nü kullanın.") { v ->
                set { it.copy(uaMode = v) }
                act.currentTab?.let { it.applySettings(); it.webView?.reload() }
            }
            Toggle("Sekmeleri hatırla", s.restoreTabs, "Uygulama kapansa da açık sekmeler geri gelir.") { v -> set { it.copy(restoreTabs = v) } }
        }
        SettingsPage.ADS -> {
            val rules by AdBlocker.ruleCount.collectAsState()
            val status by AdBlocker.status.collectAsState()
            Toggle("Reklamları ve izleyicileri engelle", s.adBlock, String.format(Locale("tr"), "%,d kural etkin", rules)) { v -> set { it.copy(adBlock = v) } }
            Toggle("Açılır pencere ve yönlendirme koruması", s.blockPopups, "Siz dokunmadan açılan pencereler ve başka siteye geçişler durdurulur.") { v -> set { it.copy(blockPopups = v) } }
            Toggle("Engellenince bildir", s.showRedirectNotice) { v -> set { it.copy(showRedirectNotice = v) } }
            Heading("Filtre listeleri")
            AdBlocker.LISTS.forEach { l -> Toggle(l.name, l.id in s.enabledLists) { v -> AdBlocker.setListEnabled(l.id, v) } }
            val df = remember { SimpleDateFormat("d MMMM HH:mm", Locale("tr")) }
            MenuRow(Ico.Refresh, "Listeleri şimdi güncelle", { AdBlocker.updateListsAsync() }, sub = status.ifEmpty { if (s.lastFilterUpdate > 0) "Son güncelleme: ${df.format(Date(s.lastFilterUpdate))}" else "Henüz indirilmedi" })
            if (s.whitelist.isNotEmpty()) {
                Heading("Engellemenin kapalı olduğu siteler")
                s.whitelist.sorted().forEach { h -> MenuRow(null, h, { AdBlocker.removeWhitelist(h) }) { Text("Engellemeyi aç", color = inkAccent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) } }
            }
        }
        SettingsPage.VIDEO -> {
            Choice(
                "Video bulununca", VideoMode.entries, s.videoMode,
                { when (it) { VideoMode.NOTIFY -> "Düğme göster"; VideoMode.AUTO_OPEN -> "Kendiliğinden aç"; VideoMode.OFF -> "Hiçbir şey yapma" } },
                "Kendiliğinden aç: sayfadaki videoyu başlatınca oynatıcı açılır.",
            ) { v -> set { it.copy(videoMode = v) } }
            Toggle("Kaldığım yerden devam et", s.resumeVideos, "Yarım kalan videolar ana ekranda da görünür.") { v -> set { it.copy(resumeVideos = v) } }
            Choice("Sarma süresi", listOf(5, 10, 15, 30), s.seekSeconds, { "$it saniye" }) { v -> set { it.copy(seekSeconds = v) } }
            Choice("Kontrollerin arkasındaki karartma", listOf(1, 2, 3), s.playerUiLevel, { listOf("Hafif", "Orta", "Belirgin")[it - 1] }) { v -> set { it.copy(playerUiLevel = v) } }
            if (!act.isTv) {
                Choice("Kaydırma hassasiyeti", listOf(1, 2, 3), s.gestureSensitivity, { listOf("Düşük", "Orta", "Yüksek")[it - 1] }, "Parlaklık, ses ve sarma hareketleri") { v -> set { it.copy(gestureSensitivity = v) } }
                Toggle("Resim içinde resim", s.pip, "Uygulamadan çıkınca video küçük pencerede sürer.") { v -> set { it.copy(pip = v) } }
            }
            MenuRow(Ico.Globe, "Ağ istekleri", { act.overlay = Overlay.NETLOG }, sub = "Son sayfanın yüklenme süresi ve istekleri")
        }
        SettingsPage.REMOTE -> {
            Choice("İmleç", CursorMode.entries, s.cursorMode, { it.label }, "Otomatik: TV'de açık; telefonda yön tuşuna basınca açılır.") { v -> act.setCursorMode(v) }
            Choice("İmleç hızı", listOf(1, 2, 3), s.cursorSpeed, { listOf("Yavaş", "Orta", "Hızlı")[it - 1] }) { v -> set { it.copy(cursorSpeed = v) } }
            Toggle("Hızlı yükleme", s.fastLoad, "İzleyiciler, sohbet balonları, süs yazı tipleri ve kendiliğinden oynayan sessiz videolar yüklenmez. Sitelerin yazı tipi değişebilir. Bir site bozulursa çubuktaki kalkanla o sitede kapatın.") { v ->
                set { it.copy(fastLoad = v) }
                act.currentTab?.webView?.reload()
            }
            Choice("Bellekte tutulan sekme", listOf(1, 2, 3, 4, 6), s.maxLiveTabs, { "$it" }, "Az sekme TV'yi rahatlatır; diğerleri seçilince yeniden yüklenir.") { v ->
                set { it.copy(maxLiveTabs = v) }
                act.tabs.enforceMemory()
            }
            Heading("Kumanda kısayolları")
            KeyHelp("OK", "Tıkla")
            KeyHelp("OK (uzun)", "Bağlantı menüsü")
            KeyHelp("Geri (uzun) veya Menü", "Araç çubuğu")
            KeyHelp("Kanal + / −", "Sayfa yukarı / aşağı")
            KeyHelp("Oynat/Duraklat", "Sayfadaki video")
        }
        SettingsPage.VPN -> VpnBody(act, autoFocus = false)
        SettingsPage.PRIVACY -> {
            Confirm(Ico.History, "Geçmişi sil", "Gezilen sayfalar ve yarım kalan videolar") { act.clearHistory() }
            Confirm(Ico.Lock, "Çerezleri ve site verilerini sil", "Sitelerdeki oturumlarınız kapanır") { act.clearCookies() }
            Confirm(Ico.Trash, "Önbelleği sil", "Siteler ilk açılışta biraz yavaşlar") { act.clearCache() }
            Toggle("Çıkarken çerezleri ve önbelleği sil", s.clearOnExit, "Açık sekmeler de unutulur.") { v -> set { it.copy(clearOnExit = v) } }
        }
        SettingsPage.ABOUT -> {
            Text("BrowseView ${BuildConfig.VERSION_NAME}", color = C.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(14.dp))
            val webView = remember { runCatching { android.webkit.WebView.getCurrentWebViewPackage()?.versionName }.getOrNull() }
            KeyHelp("Cihaz modu", if (act.isTv) "TV" else if (isWide()) "Tablet" else "Telefon")
            KeyHelp("WebView", webView ?: "Bilinmiyor")
            KeyHelp("VPN", "WireGuard (Apache 2.0)")
            KeyHelp("Yazı tipi", "Atkinson Hyperlegible Next (OFL)")
            MenuRow(Ico.Download, "Yeni sürüme bak", { act.openLink("https://github.com/mhmmtbg/BrowseView/releases/latest", background = false) })
        }
    }
    Spacer(Modifier.height(32.dp))
}

@Composable
private fun Heading(text: String) {
    Text(text, color = C.sub, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 14.dp, top = 20.dp, bottom = 4.dp))
}

@Composable
private fun KeyHelp(key: String, what: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
        Text(key, color = C.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Text(what, color = C.sub, fontSize = 15.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Toggle(title: String, on: Boolean, sub: String? = null, onChange: (Boolean) -> Unit) {
    MenuRow(null, title, { onChange(!on) }, sub = sub) { SwitchMark(on) }
}

/** Seçince altında tüm seçenekler açılır; ne olduklarını denemeden görürsünüz. */
@Composable
private fun <T> Choice(title: String, options: List<T>, selected: T, label: (T) -> String, sub: String? = null, onPick: (T) -> Unit) {
    var open by remember(title) { mutableStateOf(false) }
    MenuRow(null, title, { open = !open }, sub = sub) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label(selected), color = inkAccent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(6.dp))
            androidx.compose.material3.Icon(if (open) Ico.Up else Ico.Down, null, tint = inkSub, modifier = Modifier.size(18.dp))
        }
    }
    if (open) {
        Column(Modifier.padding(start = 18.dp, bottom = 8.dp)) {
            options.forEach { o ->
                MenuRow(null, label(o), { onPick(o) }) {
                    val c = if (LocalInverted.current) C.onFocus else if (o == selected) C.accent else C.sub
                    Box(Modifier.size(22.dp).border(2.dp, c, CircleShape), contentAlignment = Alignment.Center) {
                        if (o == selected) Box(Modifier.size(11.dp).clip(CircleShape).background(c))
                    }
                }
            }
        }
    }
}

/** Geri alınamaz işlem: ikinci basışta uygulanır. */
@Composable
private fun Confirm(icon: ImageVector, title: String, sub: String, onDo: () -> Unit) {
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(armed) {
        if (armed) {
            delay(4000)
            armed = false
        }
    }
    MenuRow(icon, if (armed) "Silmek için yeniden seçin" else title, { if (armed) { armed = false; onDo() } else armed = true }, sub = sub, tint = if (armed) C.danger else null)
}
