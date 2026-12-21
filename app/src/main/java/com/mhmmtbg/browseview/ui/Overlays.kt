package com.mhmmtbg.browseview.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mhmmtbg.browseview.BuildConfig
import com.mhmmtbg.browseview.MainActivity
import com.mhmmtbg.browseview.Overlay
import com.mhmmtbg.browseview.adblock.AdBlocker
import com.mhmmtbg.browseview.adblock.FilterEngine
import com.mhmmtbg.browseview.browser.UrlUtil
import com.mhmmtbg.browseview.data.BrowserDb
import com.mhmmtbg.browseview.data.CursorMode
import com.mhmmtbg.browseview.data.HistoryEntry
import com.mhmmtbg.browseview.data.Prefs
import com.mhmmtbg.browseview.data.SearchEngine
import com.mhmmtbg.browseview.data.ThemeMode
import com.mhmmtbg.browseview.data.UaMode
import com.mhmmtbg.browseview.data.VideoMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
private fun Panel(title: String, act: MainActivity, actions: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(C.bg).blockTouches()) {
        val compact = maxWidth < 600.dp
        Column(Modifier.fillMaxSize().padding(horizontal = if (compact) 12.dp else 20.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                IconBtn(Ico.Back, "Kapat", { act.overlay = Overlay.NONE })
                Spacer(Modifier.width(8.dp))
                Text(
                    title, color = C.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                if (!compact && actions != null) actions()
            }
            // Dar ekranda eylem düğmeleri başlığın altına, gerekirse alt satıra kayar
            if (compact && actions != null) {
                Spacer(Modifier.height(8.dp))
                actions()
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = C.text,
    unfocusedTextColor = C.text,
    focusedBorderColor = C.accent,
    unfocusedBorderColor = C.line,
    cursorColor = C.accent,
    focusedContainerColor = C.surface,
    unfocusedContainerColor = C.surface,
)

// ======================= Adres girişi =======================

@Composable
fun AddressEntry(act: MainActivity) {
    val initial = act.addressText
    var field by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    val fr = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        delay(120)
        runCatching { fr.requestFocus() }
        keyboard?.show()
    }
    val query = field.text
    val suggestions by produceState(emptyList<HistoryEntry>(), query) {
        value = if (query.isBlank() || query == initial) emptyList() else withContext(Dispatchers.IO) {
            runCatching { BrowserDb.suggest(query) }.getOrDefault(emptyList())
        }
    }
    val go = {
        keyboard?.hide()
        act.navigateDeferred(field.text)
    }
    val tab = act.currentTab

    Panel("Ara veya adres girin", act) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = field,
                onValueChange = { field = it },
                singleLine = true,
                placeholder = { Text("Adres veya arama", color = C.sub) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onGo = { go() }, onDone = { go() }, onSearch = { go() }),
                colors = fieldColors(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).focusRequester(fr),
            )
            Spacer(Modifier.width(8.dp))
            IconBtn(Ico.Mic, "Sesli arama", { act.startVoice() }, size = 52.dp, bg = C.surface)
            Spacer(Modifier.width(8.dp))
            TextBtn("Git", { go() }, primary = true)
        }
        Spacer(Modifier.height(12.dp))
        if (tab != null && !tab.showingHome && tab.url.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextBtn("Yenile", { tab.webView?.reload(); act.overlay = Overlay.NONE }, icon = Ico.Refresh)
                TextBtn("Geri", { act.goBack(); act.overlay = Overlay.NONE }, icon = Ico.Back)
                TextBtn("İleri", { act.goForward(); act.overlay = Overlay.NONE }, icon = Ico.Forward)
            }
            Spacer(Modifier.height(8.dp))
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(suggestions, key = { it.url }) { s ->
                FocusBox(
                    onClick = { act.navigate(s.url) },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        SiteIcon(s.url, 28.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(s.title.ifBlank { s.url }, color = C.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(UrlUtil.display(s.url), color = C.sub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

// ======================= Sekmeler =======================

@Composable
fun TabSwitcher(act: MainActivity) {
    if (act.isTv) TabDrawer(act) else TabGrid(act)
}

/** TV: ekranın sağından açılan kompakt sekme listesi. */
@Composable
private fun TabDrawer(act: MainActivity) {
    val list = act.tabs.tabs
    val currentFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { currentFocus.requestFocus() }
    }
    Box(Modifier.fillMaxSize().background(Color(0x99000000)).blockTouches()) {
        Column(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(400.dp).background(C.bg)
                .border(1.dp, C.line).padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Ico.Tabs, null, tint = C.text, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text("Sekmeler (${list.size})", color = C.text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                IconBtn(Ico.Close, "Kapat", { act.overlay = Overlay.NONE })
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconBtn(Ico.Plus, "Yeni sekme", { act.newTab(false) }, bg = C.surface)
                IconBtn(Ico.Mask, "Gizli sekme", { act.newTab(true) }, bg = C.surface, tint = C.incognito)
                IconBtn(Ico.Trash, "Tümünü kapat", { act.tabs.closeAll(); act.overlay = Overlay.NONE }, bg = C.surface, tint = C.danger)
            }
            Spacer(Modifier.height(12.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(list, key = { it.id }) { t ->
                    val isCurrent = t === act.currentTab
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FocusBox(
                            onClick = { act.selectTab(t) },
                            modifier = Modifier.weight(1f).height(56.dp),
                            bg = if (isCurrent) C.accentDim else C.surface,
                            requester = if (isCurrent) currentFocus else null,
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (t.showingHome && t.url.isEmpty()) {
                                    Icon(Ico.Home, null, tint = C.sub, modifier = Modifier.size(22.dp))
                                } else {
                                    SiteIcon(t.url, 26.dp)
                                }
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    tabTitle(t), color = C.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (t.incognito) Icon(Ico.Mask, null, tint = C.incognito, modifier = Modifier.size(16.dp))
                            }
                        }
                        IconBtn(Ico.Close, "Sekmeyi kapat", { act.tabs.close(t) }, size = 44.dp)
                    }
                }
            }
        }
    }
}

private fun tabTitle(t: com.mhmmtbg.browseview.browser.BrowserTab): String =
    if (t.showingHome && t.url.isEmpty()) "Yeni sekme" else t.title.ifBlank { UrlUtil.display(t.url) }

/** Telefon/tablet: kart ızgarası; kartı yana kaydırarak kapat. */
@Composable
private fun TabGrid(act: MainActivity) {
    val list = act.tabs.tabs
    Panel("Sekmeler (${list.size})", act, actions = {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextBtn("Yeni", { act.newTab(false) }, icon = Ico.Plus)
            TextBtn("Gizli", { act.newTab(true) }, icon = Ico.Mask)
            TextBtn("Tümünü Kapat", { act.tabs.closeAll(); act.overlay = Overlay.NONE }, icon = Ico.Trash, danger = true)
        }
    }) {
        Text("Kapatmak için kartı yana kaydırın", color = C.sub, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(160.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            items(list, key = { it.id }) { t -> SwipeTabCard(act, t) }
        }
    }
}

@Composable
private fun SwipeTabCard(act: MainActivity, t: com.mhmmtbg.browseview.browser.BrowserTab) {
    val isCurrent = t === act.currentTab
    var offset by remember { mutableStateOf(0f) }
    var width by remember { mutableStateOf(1) }
    val fade = (1f - kotlin.math.abs(offset) / width.coerceAtLeast(1)).coerceIn(0.2f, 1f)
    Column(
        Modifier
            .onSizeChanged { width = it.width }
            .graphicsLayer { translationX = offset; alpha = fade }
            .pointerInput(t.id) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (kotlin.math.abs(offset) > width * 0.35f) act.tabs.close(t) else offset = 0f
                    },
                    onDragCancel = { offset = 0f },
                ) { change, drag ->
                    change.consume()
                    offset += drag
                }
            },
    ) {
        FocusBox(
            onClick = { act.selectTab(t) },
            modifier = Modifier.fillMaxWidth().height(150.dp),
            bg = C.surface,
        ) {
            val thumb = t.thumbnail
            if (thumb != null && !t.showingHome) {
                Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
            } else if (t.showingHome && t.url.isEmpty()) {
                Icon(Ico.Home, null, tint = C.sub, modifier = Modifier.size(32.dp))
            } else {
                SiteIcon(t.url, 40.dp)
            }
            if (isCurrent) {
                Box(
                    Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(6.dp))
                        .background(C.accent).padding(horizontal = 6.dp, vertical = 2.dp),
                ) { Text("Açık", color = Color.White, fontSize = 11.sp) }
            }
            if (t.incognito) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp).clip(RoundedCornerShape(6.dp))
                        .background(C.incognito).padding(4.dp),
                ) { Icon(Ico.Mask, null, tint = Color.White, modifier = Modifier.size(14.dp)) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                tabTitle(t), color = C.text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
            IconBtn(Ico.Close, "Sekmeyi kapat", { act.tabs.close(t) }, size = 38.dp)
        }
    }
}

// ======================= Videolar =======================

@Composable
fun VideosPanel(act: MainActivity) {
    val tab = act.currentTab ?: return
    var logVersion by remember { mutableStateOf(0) }
    var showLog by remember { mutableStateOf(tab.media.isEmpty()) }
    val log = remember(logVersion, showLog) { if (showLog) tab.recentRequests() else emptyList() }
    Panel("Sayfadaki videolar", act) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (tab.media.isEmpty()) {
                item {
                    Text(
                        "Bu sayfada henüz video yakalanmadı. Videoyu sayfada oynatmayı başlatın; oynatma başladığında akış yakalanır.",
                        color = C.sub, fontSize = 14.sp,
                    )
                }
            }
            items(tab.media.toList(), key = { "m" + it.url }) { m ->
                val first = m === tab.media.firstOrNull()
                FocusBox(
                    onClick = { act.play(m) },
                    modifier = Modifier.fillMaxWidth().height(64.dp),
                    autoFocus = first,
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.clip(RoundedCornerShape(6.dp)).background(C.accentDim).padding(horizontal = 8.dp, vertical = 4.dp),
                        ) { Text(m.kind.label, color = C.text, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(m.label, color = C.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                (FilterEngine.hostOf(m.url) ?: "") + if (m.durationSec > 0) " · " + formatDuration(m.durationSec) else "",
                                color = C.sub, fontSize = 12.sp, maxLines = 1,
                            )
                        }
                        Icon(Ico.Play, null, tint = C.accent, modifier = Modifier.size(20.dp))
                    }
                }
            }
            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 12.dp),
                ) {
                    TextBtn(if (showLog) "Ağ isteklerini gizle" else "Ağ isteklerini göster", { showLog = !showLog }, autoFocus = tab.media.isEmpty())
                    if (showLog) TextBtn("Yenile", { logVersion++ }, icon = Ico.Refresh)
                }
            }
            if (showLog) {
                item {
                    Text(
                        "Son istekler (en yeni üstte). Kırmızı: reklam engelleyici kesti · Mavi: video akışı",
                        color = C.sub, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp),
                    )
                }
                items(log.size) { i ->
                    val e = log[i]
                    val color = when (e.state) {
                        com.mhmmtbg.browseview.browser.NetEntry.BLOCKED -> C.danger
                        com.mhmmtbg.browseview.browser.NetEntry.MEDIA -> C.accent
                        else -> C.sub
                    }
                    Text(e.url, color = color, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

fun formatDuration(sec: Double): String {
    val s = sec.toLong()
    val h = s / 3600
    val m = (s % 3600) / 60
    val ss = s % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, ss) else String.format(Locale.ROOT, "%d:%02d", m, ss)
}

// ======================= Hızlı erişim düzenleyici =======================

@Composable
fun DialEditor(act: MainActivity) {
    val d = act.editingDial
    val tab = act.currentTab
    val startUrl = d?.url ?: tab?.takeIf { !it.showingHome || it.url.isNotEmpty() }?.url ?: ""
    val startTitle = d?.title ?: tab?.takeIf { it.url.isNotEmpty() }?.title ?: ""
    var title by remember { mutableStateOf(startTitle) }
    var url by remember { mutableStateOf(startUrl) }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(100)
        runCatching { fr.requestFocus() }
    }
    Panel(if (d == null) "Hızlı erişime ekle" else "Kısayolu düzenle", act) {
        Column(Modifier.widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = title, onValueChange = { title = it }, singleLine = true,
                label = { Text("Başlık") }, colors = fieldColors(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth().focusRequester(fr),
            )
            OutlinedTextField(
                value = url, onValueChange = { url = it }, singleLine = true,
                label = { Text("Adres") }, colors = fieldColors(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextBtn("Kaydet", {
                    val u = UrlUtil.toUrl(url, Prefs.current.searchEngine.template)
                    if (u.isNotEmpty()) {
                        val t = title.ifBlank { FilterEngine.hostOf(u)?.removePrefix("www.") ?: u }
                        BrowserDb.saveSpeedDial(d?.id, u, t)
                    }
                    act.overlay = Overlay.NONE
                }, primary = true)
                if (d != null) {
                    TextBtn("Sola", { BrowserDb.moveSpeedDial(d.id, -1) }, icon = Ico.Left)
                    TextBtn("Sağa", { BrowserDb.moveSpeedDial(d.id, 1) }, icon = Ico.Right)
                    TextBtn("Sil", { BrowserDb.deleteSpeedDial(d.id); act.overlay = Overlay.NONE }, icon = Ico.Trash, danger = true)
                }
                TextBtn("İptal", { act.overlay = Overlay.NONE })
            }
        }
    }
}

// ======================= Ayarlar =======================

@Composable
private fun SettingRow(title: String, value: String? = null, sub: String? = null, autoFocus: Boolean = false, onClick: () -> Unit) {
    FocusBox(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        autoFocus = autoFocus,
        contentAlignment = Alignment.CenterStart,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // Değer en fazla satırın %40'ını alır; başlık hiçbir zaman sıkışmaz
            val valueMax = maxWidth * 0.4f
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, color = C.text, fontSize = 15.sp)
                    if (sub != null) Text(sub, color = C.sub, fontSize = 12.sp)
                }
                if (value != null) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        value, color = C.accent, fontSize = 14.sp, textAlign = TextAlign.End,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = valueMax),
                    )
                }
            }
        }
    }
}

private fun onOff(b: Boolean) = if (b) "Açık" else "Kapalı"

private inline fun <reified T : Enum<T>> T.nextValue(): T {
    val all = enumValues<T>()
    return all[(ordinal + 1) % all.size]
}

@Composable
fun SettingsScreen(act: MainActivity) {
    val s by Prefs.state.collectAsState()
    val rules by AdBlocker.ruleCount.collectAsState()
    val status by AdBlocker.status.collectAsState()
    val tab = act.currentTab
    val pageHost = tab?.takeIf { !it.showingHome }?.url?.let { FilterEngine.hostOf(it) }
    val df = remember { SimpleDateFormat("d MMM yyyy HH:mm", Locale("tr")) }

    Panel("Ayarlar", act) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).widthIn(max = 900.dp)) {
            SectionTitle("Genel")
            SettingRow("Varsayılan arama motoru", s.searchEngine.label, autoFocus = true) {
                Prefs.update { it.copy(searchEngine = it.searchEngine.nextValue<SearchEngine>()) }
            }
            SettingRow("Tarayıcı kimliği (User-Agent)", s.uaMode.label, sub = "Otomatik: hafif (mobil) sürüm; masaüstü sürüm TV'de yavaştır") {
                Prefs.update { it.copy(uaMode = it.uaMode.nextValue<UaMode>()) }
                act.tabs.tabs.forEach { t -> t.applySettings() }
                tab?.webView?.reload()
            }

            SectionTitle("Reklam Engelleyici")
            SettingRow("Reklam engelleyici", onOff(s.adBlock), sub = "$rules kural yüklü") {
                Prefs.update { it.copy(adBlock = !it.adBlock) }
            }
            SettingRow("Açılır pencere ve yönlendirme koruması", onOff(s.blockPopups), sub = "Tıklama olmadan açılan pencereler ve başka siteye zorla yönlendirmeler") {
                Prefs.update { it.copy(blockPopups = !it.blockPopups) }
            }
            SettingRow("\"Yönlendirme durduruldu\" bildirimi", onOff(s.showRedirectNotice)) {
                Prefs.update { it.copy(showRedirectNotice = !it.showRedirectNotice) }
            }
            AdBlocker.LISTS.forEach { l ->
                val on = l.id in s.enabledLists
                SettingRow(l.name, if (on) "Etkin" else "Devre dışı") {
                    Prefs.update { st -> st.copy(enabledLists = if (on) st.enabledLists - l.id else st.enabledLists + l.id) }
                    AdBlocker.updateListsAsync()
                }
            }
            SettingRow(
                "Filtre listelerini şimdi güncelle",
                sub = status.ifEmpty {
                    if (s.lastFilterUpdate > 0) "Son güncelleme: " + df.format(Date(s.lastFilterUpdate)) else "Henüz indirilmedi (uygulama açıkken haftada bir güncellenir)"
                },
            ) { AdBlocker.updateListsAsync() }
            if (pageHost != null) {
                val wl = AdBlocker.isWhitelisted(pageHost)
                SettingRow(if (wl) "$pageHost istisnalardan çıkar" else "$pageHost için engellemeyi kapat (istisna)") {
                    AdBlocker.toggleWhitelist(pageHost)
                    tab?.webView?.reload()
                }
            }
            if (s.whitelist.isNotEmpty()) {
                Text("İstisna siteler (seçerek kaldırın)", color = C.sub, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                s.whitelist.sorted().forEach { h ->
                    SettingRow(h, "Kaldır") { AdBlocker.removeWhitelist(h) }
                }
            }

            SectionTitle("Video Yakalama")
            SettingRow(
                "Video yakalama modu", s.videoMode.label,
                sub = "Otomatik: video başlatılınca ya da tam ekran yapılınca dahili oynatıcıda açılır · Buton: köşede düğme çıkar · Kapalı: yakalama yapılmaz",
            ) {
                Prefs.update { it.copy(videoMode = it.videoMode.nextValue<VideoMode>()) }
            }

            SettingRow("Bu sayfanın video tanılaması", sub = "Yakalanan videolar ve son ağ istekleri") {
                act.overlay = Overlay.VIDEOS
            }

            SectionTitle("Dahili Oynatıcı")
            SettingRow("İleri / geri sarma süresi", "${s.seekSeconds} sn", sub = "Çift dokunma ve kumanda sağ/sol tuşları") {
                Prefs.update { it.copy(seekSeconds = when (it.seekSeconds) { 5 -> 10; 10 -> 15; else -> 5 }) }
            }
            if (!act.isTv) {
                SettingRow("Jest hassasiyeti", listOf("Düşük", "Orta", "Yüksek")[(s.gestureSensitivity - 1).coerceIn(0, 2)], sub = "Parlaklık, ses ve sarma kaydırmaları") {
                    Prefs.update { it.copy(gestureSensitivity = if (it.gestureSensitivity >= 3) 1 else it.gestureSensitivity + 1) }
                }
                SettingRow("Resim içinde resim", onOff(s.pip), sub = "Oynatıcıdan çıkınca video küçük pencerede devam eder") {
                    Prefs.update { it.copy(pip = !it.pip) }
                }
            }
            SettingRow("Arayüz şeffaflığı", listOf("Çok şeffaf", "Orta", "Az şeffaf")[(s.playerUiLevel - 1).coerceIn(0, 2)], sub = "Oynatıcı kontrollerinin arkasındaki kenar gölgesinin koyuluğu") {
                Prefs.update { it.copy(playerUiLevel = if (it.playerUiLevel >= 3) 1 else it.playerUiLevel + 1) }
            }

            SectionTitle("Görünüm")
            SettingRow("Tema", s.theme.label) {
                Prefs.update { it.copy(theme = it.theme.nextValue<ThemeMode>()) }
            }

            SectionTitle("Kumanda ve İmleç")
            SettingRow("Sanal imleç", s.cursorMode.label, sub = "Otomatik: TV'de açık, telefonda yön tuşuna basınca açılır") {
                act.setCursorMode(s.cursorMode.nextValue<CursorMode>())
            }
            SettingRow("İmleç hızı", listOf("Yavaş", "Orta", "Hızlı")[(s.cursorSpeed - 1).coerceIn(0, 2)]) {
                Prefs.update { it.copy(cursorSpeed = if (it.cursorSpeed >= 3) 1 else it.cursorSpeed + 1) }
            }
            SettingRow("Bellekte tutulan sekme sayısı", s.maxLiveTabs.toString(), sub = "Düşük RAM'li TV'lerde 2-3 önerilir; fazlası uyutulur") {
                Prefs.update { it.copy(maxLiveTabs = if (it.maxLiveTabs >= 6) 1 else it.maxLiveTabs + 1) }
                act.tabs.enforceMemory()
            }

            SectionTitle("Gizlilik")
            SettingRow("Önbelleği temizle") { act.clearCache() }
            SettingRow("Çerezleri ve site verilerini temizle") { act.clearCookies() }
            SettingRow("Geçmişi temizle") { act.clearHistory() }
            SettingRow("Çıkışta önbellek ve çerezleri temizle", onOff(s.clearOnExit), sub = "Uygulamadan çıkış onaylandığında") {
                Prefs.update { it.copy(clearOnExit = !it.clearOnExit) }
            }

            SectionTitle("Hakkında")
            Text(
                "BrowseView ${BuildConfig.VERSION_NAME} · " + (if (act.isTv) "TV modu" else "Dokunmatik mod"),
                color = C.sub, fontSize = 13.sp, modifier = Modifier.padding(bottom = 40.dp),
            )
        }
    }
}
