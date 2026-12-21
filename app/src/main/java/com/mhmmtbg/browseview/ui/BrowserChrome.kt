package com.mhmmtbg.browseview.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mhmmtbg.browseview.MainActivity
import com.mhmmtbg.browseview.Overlay
import com.mhmmtbg.browseview.adblock.AdBlocker
import com.mhmmtbg.browseview.adblock.FilterEngine
import com.mhmmtbg.browseview.browser.Favicons
import com.mhmmtbg.browseview.browser.UrlUtil
import com.mhmmtbg.browseview.data.BrowserDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext


@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val scheme = if (C.light) {
        androidx.compose.material3.lightColorScheme(primary = C.accent, background = C.bg, surface = C.surface, onSurface = C.text, onBackground = C.text)
    } else {
        darkColorScheme(primary = C.accent, background = C.bg, surface = C.surface, onSurface = C.text, onBackground = C.text)
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

/** Dokunuşların alttaki web sayfasına geçmesini engeller (odak çalmaz). */
fun Modifier.blockTouches(): Modifier = this.pointerInput(Unit) { detectTapGestures { } }

// ======================= Üst araç çubuğu =======================

@Composable
fun BarContent(act: MainActivity) {
    AppTheme { BarInner(act) }
}

@Composable
private fun BarInner(act: MainActivity) {
    val tab = act.currentTab ?: return
    if (tab.showingHome || act.overlay != Overlay.NONE) return
    if (act.isTv && !act.barVisible) return
    val addressFocus = remember { FocusRequester() }
    LaunchedEffect(act.barFocusTick) {
        if (act.barFocusTick > 0) {
            delay(60)
            runCatching { addressFocus.requestFocus() }
        }
    }
    val bookmarks by BrowserDb.bookmarks.collectAsState()
    val bookmarked = bookmarks.any { it.url == tab.url }
    val pageHost = FilterEngine.hostOf(tab.url)
    val prefs by com.mhmmtbg.browseview.data.Prefs.state.collectAsState()
    val adActive = prefs.adBlock && !AdBlocker.isWhitelisted(pageHost)

    BoxWithConstraints(Modifier.fillMaxWidth().background(C.bg).onFocusChanged { act.barHasFocus = it.hasFocus }) {
        val compact = maxWidth < 600.dp
        val btn = if (compact) 40.dp else 44.dp
        Column {
            // Telefonda çubuk altta: yükleme çizgisi çubuğun üst kenarında
            if (!act.isTv) LoadLine(tab)
            Row(
                Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (!compact) {
                    IconBtn(Ico.Back, "Geri", { act.goBack() }, enabled = tab.canGoBack, size = btn)
                    IconBtn(Ico.Forward, "İleri", { act.goForward() }, enabled = tab.canGoForward, size = btn)
                    IconBtn(if (tab.loading) Ico.Close else Ico.Refresh, "Yenile", { act.reloadOrStop() }, size = btn)
                }
                IconBtn(Ico.Home, "Ana sayfa", { act.goHome() }, size = btn)
                FocusBox(
                    onClick = { act.openAddress() },
                    modifier = Modifier.weight(1f).height(40.dp),
                    shape = RoundedCornerShape(20.dp),
                    bg = C.surface,
                    requester = addressFocus,
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (tab.incognito) {
                            Icon(Ico.Mask, null, tint = C.incognito, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            UrlUtil.display(tab.url).ifEmpty { "Ara veya adres girin" },
                            color = C.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconBtn(if (bookmarked) Ico.StarFilled else Ico.Star, "Yer imi", {
                    BrowserDb.toggleBookmark(tab.url, tab.title)
                }, tint = if (bookmarked) C.accent else C.text, size = btn)
                if (tab.media.isNotEmpty() || !compact) {
                    IconBtn(
                        Ico.Video, "Videolar", { act.playBest() },
                        enabled = tab.media.isNotEmpty(),
                        tint = C.accent,
                        badge = tab.media.size.takeIf { it > 0 }?.toString(),
                        size = btn,
                    )
                }
                IconBtn(
                    if (adActive) Ico.ShieldCheck else Ico.Shield, "Reklam engelleyici",
                    {
                        if (pageHost != null) {
                            AdBlocker.toggleWhitelist(pageHost)
                            act.toast(if (AdBlocker.isWhitelisted(pageHost)) "$pageHost için engelleme kapatıldı" else "$pageHost için engelleme açıldı")
                            tab.webView?.reload()
                        }
                    },
                    tint = if (adActive) C.ok else C.sub,
                    badge = tab.blockedCount.takeIf { it > 0 && adActive }?.let { if (it > 99) "99+" else it.toString() },
                    size = btn,
                )
                IconBtn(Ico.Tabs, "Sekmeler", { act.openTabs() }, badge = act.tabs.tabs.size.toString(), size = btn)
                IconBtn(Ico.Settings, "Ayarlar", { act.overlay = Overlay.SETTINGS }, size = btn)
            }
            if (act.isTv) LoadLine(tab)
        }
    }
}

/** İnce yükleme çizgisi. */
@Composable
private fun LoadLine(tab: com.mhmmtbg.browseview.browser.BrowserTab) {
    Box(Modifier.fillMaxWidth().height(2.dp)) {
        if (tab.loading) {
            Box(Modifier.fillMaxWidth(tab.progress.coerceIn(5, 100) / 100f).fillMaxHeight().background(C.accent))
        }
    }
}

// ======================= Video düğmesi =======================

@Composable
fun VideoChip(act: MainActivity) {
    AppTheme { VideoChipInner(act) }
}

@Composable
private fun VideoChipInner(act: MainActivity) {
    val tab = act.currentTab ?: return
    if (tab.media.isEmpty() || act.overlayNeeded) return
    val moving = act.chipMoveMode
    Row(
        // Telefonda: düğmeyi tutup sürükle (dokunma eşiği aşılınca tıklama iptal olur)
        Modifier
            .clip(RoundedCornerShape(26.dp))
            .background(if (moving) C.surface2 else C.accentDim)
            .border(2.dp, if (moving) C.accent else Color.Transparent, RoundedCornerShape(26.dp))
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = { act.saveChipPosition() },
                    onDragCancel = { act.saveChipPosition() },
                ) { change, drag ->
                    change.consume()
                    act.moveChipBy(drag.x, drag.y)
                }
            }
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // TV: taşıma simgesine tıkla, yön tuşlarıyla taşı, OK/Geri ile bitir
        FocusBox(
            onClick = { act.toggleChipMove() },
            modifier = Modifier.size(44.dp),
            shape = RoundedCornerShape(22.dp),
            bg = if (moving) C.accent else Color.Transparent,
            focusedBg = C.accent,
        ) {
            Icon(Ico.Move, "Taşı", tint = Color.White, modifier = Modifier.size(20.dp))
        }
        if (!moving) {
            Spacer(Modifier.width(4.dp))
            val n = tab.media.size
            Box {
                FocusBox(
                    onClick = { act.playBest() },
                    modifier = Modifier.size(48.dp),
                    shape = RoundedCornerShape(24.dp),
                    bg = C.accent,
                    focusedBg = Color(0xFF6BA1FF),
                ) {
                    Icon(Ico.Play, "Dahili oynatıcıda izle", tint = Color.White, modifier = Modifier.size(22.dp))
                }
                if (n > 1) {
                    Box(
                        Modifier.align(Alignment.TopEnd).clip(RoundedCornerShape(8.dp)).background(Color.White)
                            .padding(horizontal = 5.dp),
                    ) { Text(n.toString(), color = C.accentDim, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

// ======================= Kaplama ekranları =======================

@Composable
fun OverlayContent(act: MainActivity) {
    AppTheme { OverlayInner(act) }
}

@Composable
private fun OverlayInner(act: MainActivity) {
    val tab = act.currentTab
    Box(Modifier.fillMaxSize()) {
        when (act.overlay) {
            Overlay.NONE -> if (tab == null || tab.showingHome) HomeScreen(act)
            Overlay.ADDRESS -> AddressEntry(act)
            Overlay.TABS -> TabSwitcher(act)
            Overlay.SETTINGS -> SettingsScreen(act)
            Overlay.VIDEOS -> VideosPanel(act)
            Overlay.EXIT -> ExitDialog(act)
            Overlay.DIAL_EDIT -> DialEditor(act)
            Overlay.CRASH -> CrashDialog(act)
        }
    }
}

@Composable
fun SiteIcon(url: String, size: Dp) {
    val ctx = LocalContext.current
    val host = remember(url) { FilterEngine.hostOf(url)?.removePrefix("www.") ?: "" }
    val bmp by produceState<ImageBitmap?>(null, host) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val f = Favicons.file(ctx, host)
                if (f.exists()) BitmapFactory.decodeFile(f.path)?.asImageBitmap() else null
            }.getOrNull()
        }
    }
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.25f)).background(C.surface2),
        contentAlignment = Alignment.Center,
    ) {
        val b = bmp
        if (b != null) {
            Image(b, null, Modifier.size(size * 0.62f))
        } else {
            Text(
                host.firstOrNull()?.uppercase() ?: "•",
                color = C.text, fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, color = C.sub, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = modifier.padding(top = 22.dp, bottom = 10.dp))
}

@Composable
fun HomeScreen(act: MainActivity) {
    val dials by BrowserDb.speedDial.collectAsState()
    val history by BrowserDb.history.collectAsState()
    val bookmarks by BrowserDb.bookmarks.collectAsState()
    var editMode by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    val tab = act.currentTab
    LaunchedEffect(Unit) {
        if (act.isTv) {
            delay(80)
            runCatching { searchFocus.requestFocus() }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(C.bg).blockTouches()) {
        val wide = maxWidth >= 600.dp
        val cols = when {
            maxWidth >= 900.dp -> 5
            maxWidth >= 600.dp -> 4
            else -> 3
        }
        val hPad = if (wide) 48.dp else 16.dp
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = hPad, vertical = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("BrowseView", color = C.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                if (tab?.incognito == true) {
                    Spacer(Modifier.width(10.dp))
                    Icon(Ico.Mask, null, tint = C.incognito, modifier = Modifier.size(20.dp))
                    Text(" Gizli sekme", color = C.incognito, fontSize = 14.sp)
                }
                Spacer(Modifier.weight(1f))
                if (tab != null && tab.webView != null && tab.url.isNotEmpty()) {
                    IconBtn(Ico.Back, "Sayfaya dön", { tab.showingHome = false })
                }
                IconBtn(Ico.Tabs, "Sekmeler", { act.openTabs() }, badge = act.tabs.tabs.size.toString())
                IconBtn(Ico.Settings, "Ayarlar", { act.overlay = Overlay.SETTINGS })
            }
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.widthIn(max = 900.dp)) {
                FocusBox(
                    onClick = { act.openAddress("") },
                    modifier = Modifier.weight(1f).height(54.dp),
                    shape = RoundedCornerShape(27.dp),
                    requester = searchFocus,
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Ico.Search, null, tint = C.sub, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Ara veya adres girin", color = C.sub, fontSize = 16.sp)
                    }
                }
                Spacer(Modifier.width(8.dp))
                IconBtn(Ico.Mic, "Sesli arama", { act.startVoice() }, size = 54.dp, bg = C.surface)
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Hızlı Erişim")
                Spacer(Modifier.weight(1f))
                FocusBox(onClick = { editMode = !editMode }, bg = Color.Transparent) {
                    Text(
                        if (editMode) "Bitti" else "Düzenle",
                        color = C.accent, fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            val cells = dials.map<com.mhmmtbg.browseview.data.SpeedDial, com.mhmmtbg.browseview.data.SpeedDial?> { it } + listOf(null)
            cells.chunked(cols).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { d ->
                        FocusBox(
                            onClick = {
                                if (d == null) {
                                    act.editingDial = null
                                    act.overlay = Overlay.DIAL_EDIT
                                } else if (editMode) {
                                    act.editingDial = d
                                    act.overlay = Overlay.DIAL_EDIT
                                } else {
                                    act.navigate(d.url)
                                }
                            },
                            modifier = Modifier.weight(1f).height(if (wide) 112.dp else 96.dp),
                            bg = if (editMode && d != null) C.surface2 else C.surface,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(8.dp)) {
                                if (d == null) {
                                    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                                        Icon(Ico.Plus, null, tint = C.sub, modifier = Modifier.size(24.dp))
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Text("Ekle", color = C.sub, fontSize = 13.sp)
                                } else {
                                    SiteIcon(d.url, 40.dp)
                                    Spacer(Modifier.height(8.dp))
                                    Text(d.title, color = C.text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (editMode) Text("düzenle", color = C.accent, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }

            if (history.isNotEmpty()) {
                SectionTitle("Son Ziyaret Edilenler")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(history, key = { "h" + it.url }) { h ->
                        LinkCard(h.title, h.url) { act.navigate(h.url) }
                    }
                }
            }
            if (bookmarks.isNotEmpty()) {
                SectionTitle("Yer İmleri")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(bookmarks, key = { "b" + it.id }) { b ->
                        LinkCard(b.title, b.url, removable = editMode, onRemove = { BrowserDb.removeBookmark(b.id) }) {
                            act.navigate(b.url)
                        }
                    }
                }
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
private fun LinkCard(title: String, url: String, removable: Boolean = false, onRemove: () -> Unit = {}, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FocusBox(onClick = onClick, modifier = Modifier.width(230.dp).height(64.dp), contentAlignment = Alignment.CenterStart) {
            Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                SiteIcon(url, 32.dp)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(title.ifBlank { url }, color = C.text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(UrlUtil.display(url), color = C.sub, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (removable) IconBtn(Ico.Trash, "Sil", onRemove, tint = C.danger, size = 40.dp)
    }
}

@Composable
fun ExitDialog(act: MainActivity) {
    Box(
        Modifier.fillMaxSize().background(Color(0xE6111214)).blockTouches(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 420.dp).clip(RoundedCornerShape(16.dp)).background(C.surface).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("BrowseView'dan çıkılsın mı?", color = C.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextBtn("Hayır", { act.overlay = Overlay.NONE }, autoFocus = true)
                TextBtn("Çıkış", { act.finish() }, primary = true)
            }
        }
    }
}

/** Sayfa yüklenirken üstte ince çubuk + TV'de "Yükleniyor" etiketi (araç çubuğu gizliyken). */
@Composable
fun LoadingIndicator(act: MainActivity) {
    AppTheme { LoadingInner(act) }
}

@Composable
private fun LoadingInner(act: MainActivity) {
    val tab = act.currentTab
    val showLoading = tab != null && tab.loading && !tab.showingHome && act.overlay == Overlay.NONE && act.isTv && !act.barVisible
    val notice = act.blockedNotice?.takeIf { act.overlay == Overlay.NONE }
    if (!showLoading && notice == null) return
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (showLoading && tab != null) {
            Box(Modifier.fillMaxWidth().height(4.dp).background(C.surface)) {
                Box(Modifier.fillMaxWidth(tab.progress.coerceIn(5, 100) / 100f).fillMaxHeight().background(C.accent))
            }
            Box(
                Modifier.padding(top = 10.dp).clip(RoundedCornerShape(16.dp)).background(C.surface)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text("Yükleniyor… %${tab.progress}", color = C.text, fontSize = 13.sp)
            }
        }
        if (notice != null) {
            Row(
                Modifier.padding(top = 10.dp, start = 12.dp, end = 12.dp).clip(RoundedCornerShape(14.dp)).background(C.surface)
                    .border(1.dp, C.line, RoundedCornerShape(14.dp)).padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Ico.ShieldCheck, null, tint = C.ok, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f, fill = false)) {
                    Text(
                        if (notice.popup) "Açılır pencere engellendi" else "Yönlendirme durduruldu",
                        color = C.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    )
                    if (notice.url.isNotEmpty()) {
                        Text(UrlUtil.display(notice.url), color = C.sub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (notice.url.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    FocusBox(onClick = { act.openBlocked(notice) }, bg = Color.Transparent) {
                        Text("Yine de aç", color = C.accent, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp))
                    }
                }
                IconBtn(Ico.Close, "Kapat", { act.blockedNotice = null }, size = 36.dp)
            }
        }
    }
}

@Composable
fun CrashDialog(act: MainActivity) {
    val report = act.crashReport ?: ""
    Box(Modifier.fillMaxSize().background(C.bg).blockTouches().padding(16.dp)) {
        Column {
            Text("Uygulama son açılışta beklenmedik şekilde kapandı", color = C.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "Bu ekranın fotoğrafını paylaşırsanız sorunu bulmak kolaylaşır.",
                color = C.sub, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
            )
            TextBtn("Kapat", {
                com.mhmmtbg.browseview.CrashLog.clear(act)
                act.crashReport = null
                act.overlay = Overlay.NONE
            }, primary = true, autoFocus = true)
            Spacer(Modifier.height(10.dp))
            Text(
                report.take(4000), color = C.sub, fontSize = 11.sp,
                modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
            )
        }
    }
}
