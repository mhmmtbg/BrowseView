package com.mhmmtbg.browseview.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mhmmtbg.browseview.CrashLog
import com.mhmmtbg.browseview.MainActivity
import com.mhmmtbg.browseview.Overlay
import com.mhmmtbg.browseview.vpn.Vpn
import com.mhmmtbg.browseview.vpn.VpnState
import com.mhmmtbg.browseview.adblock.FilterEngine
import com.mhmmtbg.browseview.browser.BrowserTab
import com.mhmmtbg.browseview.browser.NetEntry
import com.mhmmtbg.browseview.browser.SearchSuggest
import com.mhmmtbg.browseview.browser.Titles
import com.mhmmtbg.browseview.browser.UrlUtil
import com.mhmmtbg.browseview.data.BrowserDb
import com.mhmmtbg.browseview.data.HistoryEntry
import com.mhmmtbg.browseview.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Composable
fun OverlayContent(act: MainActivity) {
    AppTheme {
        Box(Modifier.fillMaxSize()) {
            // Yan/alt panellerin arkasında ana ekran görünmeye devam eder
            val tab = act.currentTab
            val behind = act.overlay in setOf(Overlay.NONE, Overlay.MENU, Overlay.LINK, Overlay.VIDEOS, Overlay.VPN, Overlay.EXIT) || (act.isTv && act.overlay == Overlay.TABS)
            if (behind) {
                if (tab == null || tab.showingHome) HomeScreen(act) else if (tab.error != null) ErrorScreen(act)
            }
            when (act.overlay) {
                Overlay.NONE -> Unit
                Overlay.MENU -> MenuSheet(act)
                Overlay.LINK -> LinkSheet(act)
                Overlay.ADDRESS -> AddressEntry(act)
                Overlay.TABS -> if (act.isTv) TabDrawer(act) else TabGrid(act)
                Overlay.LIBRARY -> LibraryScreen(act)
                Overlay.SETTINGS -> SettingsScreen(act)
                Overlay.VIDEOS -> VideosSheet(act)
                Overlay.VPN -> VpnSheet(act)
                Overlay.NETLOG -> NetLogScreen(act)
                Overlay.EXIT -> ExitDialog(act)
                Overlay.DIAL_EDIT -> DialEditor(act)
                Overlay.CRASH -> CrashScreen(act)
            }
        }
    }
}

// ======================= Menü =======================

@Composable
private fun MenuSheet(act: MainActivity) {
    val tab = act.currentTab ?: return
    val page = !tab.showingHome && tab.error == null
    val bookmarks by BrowserDb.bookmarks.collectAsState()
    val marked = bookmarks.any { it.url == tab.url }
    val close = { act.overlay = Overlay.NONE }
    Sheet(act) {
        if (page) {
            // Sayfa eylemleri: en sık kullanılanlar tek sırada
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                QuickAction(Ico.Home, "Ana ekran", autoFocus = act.isTv) { act.goHome() }
                QuickAction(Ico.Forward, "İleri", enabled = tab.canGoForward) { act.goForward(); close() }
                QuickAction(if (marked) Ico.StarFilled else Ico.Star, if (marked) "Kayıtlı" else "Yer imi", active = marked) { BrowserDb.toggleBookmark(tab.url, tab.title) }
                QuickAction(Ico.Find, "Bul") { act.openFind() }
                if (!act.isTv) QuickAction(Ico.Share, "Paylaş") { act.share(tab.url, tab.title); close() }
            }
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            if (page) {
                val on = adActive(tab)
                MenuRow(
                    if (on) Ico.ShieldCheck else Ico.Shield, "Reklam engelleme", { act.toggleShield(tab) },
                    sub = if (on) "${tab.blockedCount} öğe engellendi" else "${hostLabel(tab.url)} için kapalı", tint = if (on) C.accent else null,
                ) { SwitchMark(on) }
                if (tab.media.isNotEmpty()) MenuRow(Ico.Video, "Oynatıcıda aç", { act.playBest() }, sub = "${tab.media.size} video bulundu", tint = C.videoInk)
                MenuRow(Ico.Desktop, "Masaüstü sürümü", { tab.setDesktopMode(!tab.desktop); close() }) { SwitchMark(tab.desktop) }
                MenuRow(Ico.Plus, "Ana ekrana ekle", { act.addToHome(tab.url, tab.title); close() })
            }
            val vpn by Vpn.state.collectAsState()
            MenuRow(Ico.Key, "VPN", { act.overlay = Overlay.VPN }, sub = vpnStatus(vpn), tint = if (vpn is VpnState.On) C.accent else null)
            MenuRow(Ico.Tabs, "Yeni sekme", { act.newTab(false) }, autoFocus = act.isTv && !page)
            MenuRow(Ico.Mask, "Yeni gizli sekme", { act.newTab(true) })
            if (act.tabs.closedCount > 0) MenuRow(Ico.Undo, "Kapatılan sekmeyi aç", { act.tabs.reopenClosed(); close() })
            MenuRow(Ico.Bookmarks, "Yer imleri", { act.openLibrary(history = false) })
            MenuRow(Ico.History, "Geçmiş", { act.openLibrary(history = true) })
            MenuRow(Ico.Settings, "Ayarlar", { act.settingsPage = null; act.overlay = Overlay.SETTINGS })
        }
    }
}

@Composable
private fun QuickAction(icon: ImageVector, label: String, enabled: Boolean = true, active: Boolean = false, autoFocus: Boolean = false, onClick: () -> Unit) {
    FocusBox(onClick, Modifier.size(width = 68.dp, height = 64.dp), RoundedCornerShape(14.dp), C.surface2, enabled = enabled, autoFocus = autoFocus) {
        val c = if (LocalInverted.current) C.onFocus else if (!enabled) C.sub.copy(alpha = 0.5f) else if (active) C.accent else C.text
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = c, modifier = Modifier.size(23.dp))
            Text(label, color = c, fontSize = 12.sp, maxLines = 1, softWrap = false, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** Bağlantı/görsel menüsü: dokunmatikte uzun basma, kumandada OK'a uzun basma. */
@Composable
private fun LinkSheet(act: MainActivity) {
    val t = act.linkTarget ?: return
    val close = { act.overlay = Overlay.NONE }
    Sheet(act) {
        val url = t.url
        if (url != null) {
            Column(Modifier.padding(horizontal = 14.dp).padding(bottom = 10.dp)) {
                if (t.title.isNotBlank()) Text(t.title, color = C.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(UrlUtil.display(url), color = C.sub, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            MenuRow(Ico.Tabs, "Yeni sekmede aç", { act.openLink(url, background = false) }, autoFocus = act.isTv)
            MenuRow(Ico.Plus, "Arka planda aç", { act.openLink(url, background = true) })
            MenuRow(Ico.Mask, "Gizli sekmede aç", { act.openLink(url, background = false, incognito = true) })
            MenuRow(Ico.Copy, "Bağlantıyı kopyala", { act.copy(url); close() })
            if (!act.isTv) MenuRow(Ico.Share, "Bağlantıyı paylaş", { act.share(url, t.title); close() })
        }
        val img = t.image
        if (img != null && img.startsWith("http")) {
            MenuRow(Ico.Globe, "Görseli aç", { act.openLink(img, background = false) }, autoFocus = act.isTv && url == null)
            MenuRow(Ico.Download, "Görseli indir", { act.downloadImage(img); close() })
        }
    }
}

// ======================= Adres ve arama =======================

@Composable
private fun AddressEntry(act: MainActivity) {
    val initial = act.addressText
    var field by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    val fr = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val prefs by Prefs.state.collectAsState()
    val recent by BrowserDb.history.collectAsState()
    val incognito = act.currentTab?.incognito == true
    LaunchedEffect(Unit) {
        delay(100)
        runCatching { fr.requestFocus() }
        keyboard?.show()
    }
    val query = field.text.trim()
    val typing = query.isNotEmpty() && query != initial
    // Her tuşta değil, yazma kısa süre durunca ara: zayıf TV'lerde klavye takılmaz
    val sites by produceState(emptyList<HistoryEntry>(), query) {
        if (!typing) { value = emptyList(); return@produceState }
        delay(140)
        value = withContext(Dispatchers.IO) { runCatching { BrowserDb.suggest(query, 5) }.getOrDefault(emptyList()) }
    }
    val words by produceState(emptyList<String>(), query) {
        if (!typing || !prefs.searchSuggest || incognito || UrlUtil.looksLikeAddress(query)) { value = emptyList(); return@produceState }
        delay(220)
        value = withContext(Dispatchers.IO) { runCatching { SearchSuggest.fetch(prefs.searchEngine, query) }.getOrDefault(value) }
    }
    val go = { text: String ->
        keyboard?.hide()
        act.navigateDeferred(text)
    }
    Column(Modifier.fillMaxSize().background(C.bg).blockTouches().padding(horizontal = if (act.isTv) 44.dp else 10.dp, vertical = if (act.isTv) 20.dp else 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Ico.Back, "Geri", { act.overlay = Overlay.NONE })
            OutlinedTextField(
                value = field, onValueChange = { field = it }, singleLine = true,
                placeholder = { Text("Ara veya adres yaz", color = C.sub, fontSize = 17.sp) },
                textStyle = androidx.compose.material3.LocalTextStyle.current.copy(fontSize = 17.sp),
                // Düz metin klavyesi: adres klavyelerinde boşluk tuşu küçük ya da hiç yok
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onAny = { go(field.text) }),
                trailingIcon = { if (field.text.isNotEmpty()) IconBtn(Ico.Close, "Temizle", { field = TextFieldValue("") }, size = 40.dp, tint = C.sub) },
                colors = fieldColors(), shape = RoundedCornerShape(28.dp),
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp).focusRequester(fr),
            )
            IconBtn(Ico.Mic, "Sesle ara", { act.startVoice() })
        }
        LazyColumn(Modifier.padding(top = 8.dp)) {
            if (!typing) {
                items(recent.take(8), key = { "r" + it.url }) { h -> SiteRow(h.title, h.url, { act.navigateDeferred(h.url) }) }
            } else {
                items(words, key = { "w$it" }) { w ->
                    MenuRow(Ico.Search, w, { go(w) }) {
                        // Öneriyi kutuya al, yazmaya devam et
                        IconBtn(Ico.Fill, "Kutuya yaz", { field = TextFieldValue("$w ", TextRange(w.length + 1)) }, size = 40.dp, tint = inkSub)
                    }
                }
                items(sites, key = { "s" + it.url }) { h -> SiteRow(h.title, h.url, { act.navigateDeferred(h.url) }) }
            }
        }
    }
}

// ======================= Sekmeler =======================

private fun tabTitle(t: BrowserTab): String =
    if (t.url.isEmpty()) "Yeni sekme" else t.title.ifBlank { hostLabel(t.url) }

/** TV: ekranın sağından açılan sekme listesi. */
@Composable
private fun TabDrawer(act: MainActivity) {
    val list = act.tabs.tabs
    Sheet(act) {
        Text("Sekmeler", color = C.text, fontSize = 21.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp, bottom = 10.dp))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(list, key = { it.id }) { t ->
                val current = t === act.currentTab
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FocusBox({ act.selectTab(t) }, Modifier.weight(1f).height(58.dp), bg = if (current) C.surface2 else Color.Transparent, autoFocus = current, contentAlignment = Alignment.CenterStart) {
                        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            TabGlyph(t, 30)
                            Spacer(Modifier.width(12.dp))
                            Text(tabTitle(t), color = ink, fontSize = 16.sp, fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    IconBtn(Ico.Close, "Sekmeyi kapat", { act.tabs.close(t) }, tint = C.sub)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        MenuRow(Ico.Plus, "Yeni sekme", { act.newTab(false) })
        MenuRow(Ico.Mask, "Yeni gizli sekme", { act.newTab(true) })
        MenuRow(Ico.Trash, "Tümünü kapat", { act.tabs.closeAll(); act.overlay = Overlay.NONE }, tint = C.danger)
    }
}

@Composable
private fun TabGlyph(t: BrowserTab, size: Int) {
    if (t.incognito) Icon(Ico.Mask, "Gizli", tint = if (LocalInverted.current) C.onFocus else C.incognito, modifier = Modifier.size(size.dp))
    else if (t.url.isEmpty()) Icon(Ico.Home, null, tint = inkSub, modifier = Modifier.size(size.dp))
    else SiteIcon(t.url, size.dp)
}

/** Telefon/tablet: önizlemeli ızgara; kartı yana kaydırınca kapanır. */
@Composable
private fun TabGrid(act: MainActivity) {
    val list = act.tabs.tabs
    FullPage("${list.size} sekme", act, actions = {
        if (act.tabs.closedCount > 0) IconBtn(Ico.Undo, "Kapatılan sekmeyi aç", { act.tabs.reopenClosed(); act.overlay = Overlay.NONE })
        IconBtn(Ico.Trash, "Tümünü kapat", { act.tabs.closeAll(); act.overlay = Overlay.NONE }, tint = C.danger)
    }) {
        LazyVerticalGrid(
            GridCells.Adaptive(158.dp), Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(vertical = 6.dp),
        ) { items(list, key = { it.id }) { t -> TabCard(act, t) } }
        // En sık eylem başparmağın altında
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.Center) {
            TextBtn("Yeni sekme", { act.newTab(false) }, icon = Ico.Plus, primary = true)
            Spacer(Modifier.width(10.dp))
            TextBtn("Gizli", { act.newTab(true) }, icon = Ico.Mask)
        }
    }
}

@Composable
private fun TabCard(act: MainActivity, t: BrowserTab) {
    val current = t === act.currentTab
    var offset by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableIntStateOf(1) }
    Column(
        Modifier
            .onSizeChanged { width = it.width.coerceAtLeast(1) }
            .graphicsLayer { translationX = offset; alpha = (1f - abs(offset) / width).coerceIn(0.2f, 1f) }
            .pointerInput(t.id) {
                detectHorizontalDragGestures(
                    onDragEnd = { if (abs(offset) > width * 0.35f) act.tabs.close(t) else offset = 0f },
                    onDragCancel = { offset = 0f },
                ) { change, drag -> change.consume(); offset += drag }
            }
            .clip(RoundedCornerShape(14.dp)).background(if (current) C.accent else C.surface).padding(2.dp)
            .clip(RoundedCornerShape(12.dp)).background(C.surface),
    ) {
        Row(Modifier.height(44.dp).padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            TabGlyph(t, 20)
            Text(tabTitle(t), color = C.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 8.dp))
            IconBtn(Ico.Close, "Sekmeyi kapat", { act.tabs.close(t) }, size = 44.dp, tint = C.sub)
        }
        FocusBox({ act.selectTab(t) }, Modifier.fillMaxWidth().height(168.dp), RoundedCornerShape(0.dp), C.surface2) {
            val thumb = t.thumbnail
            if (thumb != null && !t.showingHome) Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
            else TabGlyph(t, 44)
        }
    }
}

// ======================= Yer imleri ve geçmiş =======================

private fun dayLabel(time: Long): String {
    val now = Calendar.getInstance()
    val c = Calendar.getInstance().apply { timeInMillis = time }
    val days = ((now.timeInMillis + now[Calendar.ZONE_OFFSET] + now[Calendar.DST_OFFSET]) / 86_400_000L) -
        ((time + c[Calendar.ZONE_OFFSET] + c[Calendar.DST_OFFSET]) / 86_400_000L)
    return when (days) {
        0L -> "Bugün"
        1L -> "Dün"
        else -> SimpleDateFormat("d MMMM EEEE", Locale("tr")).format(Date(time))
    }
}

@Composable
private fun LibraryScreen(act: MainActivity) {
    val showHistory = act.libraryHistory
    val bookmarks by BrowserDb.bookmarks.collectAsState()
    val latest by BrowserDb.history.collectAsState()
    var q by remember { mutableStateOf("") }
    val hist by produceState(latest, q, latest) {
        delay(120)
        value = withContext(Dispatchers.IO) { runCatching { BrowserDb.searchHistory(q) }.getOrDefault(emptyList()) }
    }
    FullPage(if (showHistory) "Geçmiş" else "Yer imleri", act, actions = {
        Segment(listOf("Yer imleri", "Geçmiş"), if (showHistory) 1 else 0, act.isTv) { act.libraryHistory = it == 1 }
    }) {
        val wide = if (isWide()) Modifier.widthIn(max = 860.dp) else Modifier
        if (showHistory) {
            OutlinedTextField(
                q, { q = it }, singleLine = true, placeholder = { Text("Geçmişte ara", color = C.sub) }, colors = fieldColors(),
                shape = RoundedCornerShape(26.dp), modifier = wide.fillMaxWidth().padding(bottom = 6.dp),
            )
            if (hist.isEmpty()) EmptyNote(Ico.History, if (q.isBlank()) "Geçmiş boş" else "Sonuç yok", if (q.isBlank()) "Açtığınız sayfalar burada görünür." else "Başka bir sözcük deneyin.")
            val groups = remember(hist) { hist.groupBy { dayLabel(it.time) } }
            LazyColumn(wide) {
                groups.forEach { (day, list) ->
                    item(key = day) { Text(day, color = C.sub, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 10.dp, top = 16.dp, bottom = 4.dp)) }
                    items(list, key = { it.url }) { h -> SiteRow(h.title, h.url, { act.navigateDeferred(h.url) }) { BrowserDb.removeHistory(h.url) } }
                }
            }
        } else {
            if (bookmarks.isEmpty()) EmptyNote(Ico.Star, "Henüz yer imi yok", "Bir sayfadayken menüden Yer imi'ni seçin.")
            LazyColumn(wide) {
                items(bookmarks, key = { it.id }) { b -> SiteRow(b.title, b.url, { act.navigateDeferred(b.url) }) { BrowserDb.removeBookmark(b.id) } }
            }
        }
    }
}

/** İki-üç seçenekli geçiş düğmesi. */
@Composable
fun Segment(options: List<String>, selected: Int, autoFocus: Boolean = false, onSelect: (Int) -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(24.dp)).background(C.surface).padding(4.dp)) {
        options.forEachIndexed { i, o ->
            FocusBox({ onSelect(i) }, shape = RoundedCornerShape(20.dp), bg = if (i == selected) C.accent else Color.Transparent, autoFocus = autoFocus && i == selected) {
                val c = if (LocalInverted.current) C.onFocus else if (i == selected) C.onAccent else C.text
                Text(o, color = c, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
            }
        }
    }
}

// ======================= Videolar =======================

@Composable
private fun VideosSheet(act: MainActivity) {
    val tab = act.currentTab ?: return
    Sheet(act) {
        Text("Bulunan videolar", color = C.text, fontSize = 21.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 14.dp, bottom = 4.dp))
        if (tab.media.isEmpty()) {
            EmptyNote(Ico.Video, "Video bulunamadı", "Sayfadaki videoyu başlatın; akış o anda yakalanır.")
        } else {
            Text("Çoğunlukla ilki doğru olandır.", color = C.sub, fontSize = 14.sp, modifier = Modifier.padding(start = 14.dp, bottom = 8.dp))
        }
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(tab.media.toList(), key = { it.url }) { m ->
                MenuRow(
                    Ico.Play, m.pageTitle.let { Titles.clean(it) }.ifBlank { m.label }, { act.play(m) },
                    sub = listOfNotNull(m.kind.label, FilterEngine.hostOf(m.url), if (m.durationSec > 0) formatDuration(m.durationSec) else null).joinToString(", "),
                    tint = C.videoInk, autoFocus = act.isTv && m === tab.media.firstOrNull(),
                )
            }
        }
    }
}

/** Tanılama: video yakalanmadığında nedenini görmek için. */
@Composable
private fun NetLogScreen(act: MainActivity) {
    val tab = act.currentTab ?: return
    var tick by remember { mutableIntStateOf(0) }
    val log = remember(tick) { tab.recentRequests() }
    FullPage("Ağ istekleri", act, actions = { IconBtn(Ico.Refresh, "Yenile", { tick++ }, autoFocus = act.isTv) }) {
        val sec = { ms: Long -> String.format(Locale("tr"), "%.1f sn", ms / 1000f) }
        if (tab.finishedMs > 0) {
            Text(
                "İlk görünme ${if (tab.visibleMs > 0) sec(tab.visibleMs) else "ölçülemedi"}, tamamlanma ${sec(tab.finishedMs)}. ${tab.requestCount} istek, ${tab.blockedCount} engellendi.",
                color = C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        Text("En yeni üstte. Kırmızı: engellendi. Sarı: video akışı.", color = C.sub, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
        if (log.isEmpty()) EmptyNote(Ico.Globe, "Kayıt yok", "Bir sayfa açın, sonra buraya dönün.")
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(log.size) { i ->
                val e = log[i]
                val c = when (e.state) { NetEntry.BLOCKED -> C.danger; NetEntry.MEDIA -> C.videoInk; else -> C.sub }
                FocusBox({ act.copy(e.url) }, Modifier.fillMaxWidth(), RoundedCornerShape(8.dp), Color.Transparent, contentAlignment = Alignment.CenterStart) {
                    Text(e.url, color = if (LocalInverted.current) C.onFocus else c, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(8.dp))
                }
            }
        }
    }
}

// ======================= Site kartı düzenleme =======================

@Composable
private fun DialEditor(act: MainActivity) {
    val d = act.editingDial
    val tab = act.currentTab
    var title by remember { mutableStateOf(d?.title ?: tab?.takeIf { it.hasPage }?.title?.let { Titles.clean(it) } ?: "") }
    var url by remember { mutableStateOf(d?.url ?: tab?.url ?: "") }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(100)
        runCatching { fr.requestFocus() }
    }
    val save = {
        val u = UrlUtil.toUrl(url, Prefs.current.searchEngine.template)
        if (u.isNotEmpty()) BrowserDb.saveSpeedDial(d?.id, u, title.ifBlank { hostLabel(u) })
        act.overlay = Overlay.NONE
    }
    FullPage(if (d == null) "Site ekle" else "Siteyi düzenle", act) {
        Column(Modifier.widthIn(max = 620.dp).padding(horizontal = 6.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                url, { url = it }, singleLine = true, label = { Text("Adres") }, colors = fieldColors(), shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next), modifier = Modifier.fillMaxWidth().focusRequester(fr),
            )
            OutlinedTextField(
                title, { title = it }, singleLine = true, label = { Text("Ad") }, colors = fieldColors(), shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { save() }), modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextBtn("Kaydet", save, primary = true)
                if (d != null) {
                    TextBtn("Öne al", { BrowserDb.moveSpeedDial(d.id, -1) }, icon = Ico.Left)
                    TextBtn("Geriye al", { BrowserDb.moveSpeedDial(d.id, 1) }, icon = Ico.Right)
                    TextBtn("Sil", { BrowserDb.deleteSpeedDial(d.id); act.overlay = Overlay.NONE }, icon = Ico.Trash, danger = true)
                }
            }
        }
    }
}

// ======================= Çıkış ve çökme =======================

@Composable
private fun ExitDialog(act: MainActivity) {
    Box(Modifier.fillMaxSize().background(Color(0xB3000000)).blockTouches(), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 400.dp).padding(20.dp).clip(RoundedCornerShape(20.dp)).background(C.surface).padding(24.dp)) {
            Text("BrowseView kapatılsın mı?", color = C.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(if (Prefs.current.restoreTabs) "Açık sekmeleriniz bir sonraki açılışta sizi bekler." else "Açık sekmeler kapanacak.", color = C.sub, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp, bottom = 20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextBtn("Kapat", { act.finish() }, primary = true, autoFocus = true)
                TextBtn("Vazgeç", { act.overlay = Overlay.NONE })
            }
        }
    }
}

@Composable
private fun CrashScreen(act: MainActivity) {
    val close = {
        CrashLog.clear(act)
        act.crashReport = null
        act.overlay = Overlay.NONE
    }
    FullPage("Uygulama beklenmedik şekilde kapandı", act, onBack = close) {
        Text("Bu ekranın fotoğrafı, sorunu bulmaya yeter.", color = C.sub, fontSize = 15.sp)
        Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextBtn("Devam et", close, primary = true, autoFocus = true)
            TextBtn("Metni kopyala", { act.copy(act.crashReport ?: "") }, icon = Ico.Copy)
        }
        Text((act.crashReport ?: "").take(4000), color = C.sub, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()))
    }
}
