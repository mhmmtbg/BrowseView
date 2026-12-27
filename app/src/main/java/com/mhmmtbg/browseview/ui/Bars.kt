package com.mhmmtbg.browseview.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mhmmtbg.browseview.MainActivity
import com.mhmmtbg.browseview.Overlay
import com.mhmmtbg.browseview.adblock.AdBlocker
import com.mhmmtbg.browseview.adblock.FilterEngine
import com.mhmmtbg.browseview.browser.BrowserTab
import com.mhmmtbg.browseview.data.BrowserDb
import com.mhmmtbg.browseview.data.Prefs
import kotlinx.coroutines.delay

@Composable
fun BarContent(act: MainActivity) {
    AppTheme { BarInner(act) }
}

@Composable
private fun BarInner(act: MainActivity) {
    if (act.overlayNeeded) return
    Box(Modifier.fillMaxWidth().onFocusChanged { act.barHasFocus = it.hasFocus }) {
        when {
            act.findOpen -> FindBar(act)
            act.isTv -> if (act.barVisible) TvBar(act)
            else -> TouchBar(act)
        }
    }
}

/** Bu sitede reklam engelleme etkin mi? */
@Composable
fun adActive(tab: BrowserTab?): Boolean {
    val prefs by Prefs.state.collectAsState()
    val host = tab?.url?.let { FilterEngine.hostOf(it) }
    return prefs.adBlock && prefs.whitelist.none { w -> host == w || host?.endsWith(".$w") == true }
}

/** Telefon ve tablet: ana ekranda da sayfada da aynı yerde duran alt çubuk. */
@Composable
fun TouchBar(act: MainActivity) {
    val tab = act.currentTab ?: return
    val wide = isWide()
    val home = tab.showingHome
    Column(Modifier.fillMaxWidth().background(C.bg)) {
        LoadLine(tab, home)
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = if (wide) 16.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!home) IconBtn(Ico.Back, "Geri", { act.goBackOrHome() })
            else if (tab.hasPage) IconBtn(Ico.Globe, "Açık sayfaya dön", { act.returnToPage() })
            if (!home && wide) {
                IconBtn(Ico.Forward, "İleri", { act.goForward() }, enabled = tab.canGoForward)
                IconBtn(Ico.Home, "Ana ekran", { act.goHome() })
            }
            Row(
                Modifier.weight(1f).padding(horizontal = 4.dp).height(44.dp).clip(RoundedCornerShape(22.dp)).background(C.surface),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!home) ShieldBtn(act, tab)
                FocusBox({ act.openAddress(if (home) "" else null) }, Modifier.weight(1f).fillMaxHeight(), RoundedCornerShape(22.dp), Color.Transparent, contentAlignment = Alignment.CenterStart) {
                    Row(Modifier.padding(start = if (home) 16.dp else 2.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (home) {
                            Icon(Ico.Search, null, tint = inkSub, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(
                            if (home) "Ara veya adres yaz" else hostLabel(tab.url),
                            color = if (home) inkSub else ink, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (home) IconBtn(Ico.Mic, "Sesle ara", { act.startVoice() }, size = 44.dp, tint = C.sub)
                else IconBtn(if (tab.loading) Ico.Close else Ico.Refresh, if (tab.loading) "Durdur" else "Yenile", { act.reloadOrStop() }, size = 44.dp, tint = C.sub)
            }
            VpnBadge(act, 44.dp)
            TabCountBtn(act.tabs.tabs.size, { act.openTabs() }, tab.incognito)
            IconBtn(Ico.More, "Menü", { act.overlay = Overlay.MENU })
        }
    }
}

@Composable
private fun ShieldBtn(act: MainActivity, tab: BrowserTab) {
    val on = adActive(tab)
    IconBtn(if (on) Ico.ShieldCheck else Ico.Shield, if (on) "Reklam engelleme açık" else "Reklam engelleme kapalı", { act.toggleShield(tab) }, tint = if (on) C.accent else C.sub, size = 44.dp)
}

@Composable
private fun TvBar(act: MainActivity) {
    val tab = act.currentTab ?: return
    val address = remember { FocusRequester() }
    LaunchedEffect(act.barFocusTick) {
        if (act.barFocusTick > 0) {
            delay(60)
            runCatching { address.requestFocus() }
        }
    }
    val bookmarks by BrowserDb.bookmarks.collectAsState()
    val marked = bookmarks.any { it.url == tab.url }
    val on = adActive(tab)
    Column(Modifier.fillMaxWidth().background(C.bg)) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 28.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            IconBtn(Ico.Back, "Geri", { act.goBackOrHome() })
            IconBtn(Ico.Forward, "İleri", { act.goForward() }, enabled = tab.canGoForward)
            IconBtn(if (tab.loading) Ico.Close else Ico.Refresh, if (tab.loading) "Durdur" else "Yenile", { act.reloadOrStop() })
            IconBtn(Ico.Home, "Ana ekran", { act.goHome() })
            FocusBox({ act.openAddress() }, Modifier.weight(1f).padding(horizontal = 8.dp).height(46.dp), RoundedCornerShape(23.dp), requester = address, contentAlignment = Alignment.CenterStart) {
                Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (tab.incognito) {
                        Icon(Ico.Mask, "Gizli sekme", tint = if (LocalInverted.current) C.onFocus else C.incognito, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(hostLabel(tab.url), color = ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Spacer(Modifier.width(12.dp))
                    Text(tab.title, color = inkSub, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (tab.media.isNotEmpty()) IconCount(Ico.Play, "Oynatıcıda aç", tab.media.size, C.video) { act.playBest() }
            IconCount(if (on) Ico.ShieldCheck else Ico.Shield, "Reklam engelleme", if (on) tab.blockedCount else 0, if (on) C.accent else C.sub) { act.toggleShield(tab) }
            IconBtn(if (marked) Ico.StarFilled else Ico.Star, if (marked) "Yer imini sil" else "Yer imi ekle", { BrowserDb.toggleBookmark(tab.url, tab.title) }, tint = if (marked) C.accent else C.text)
            VpnBadge(act)
            TabCountBtn(act.tabs.tabs.size, { act.openTabs() }, tab.incognito)
            IconBtn(Ico.More, "Menü", { act.overlay = Overlay.MENU })
        }
        LoadLine(tab, false)
    }
}

/** İnce yükleme çizgisi. Boşken de aynı yeri kaplar, çubuk zıplamaz. */
@Composable
private fun LoadLine(tab: BrowserTab, home: Boolean) {
    Box(Modifier.fillMaxWidth().height(2.dp).background(C.surface)) {
        if (tab.loading && !home) Box(Modifier.fillMaxWidth(tab.progress.coerceIn(5, 100) / 100f).fillMaxHeight().background(C.accent))
    }
}

/** Sayfada bul. */
@Composable
private fun FindBar(act: MainActivity) {
    val tab = act.currentTab ?: return
    var q by remember { mutableStateOf("") }
    val fr = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { fr.requestFocus() }
        keyboard?.show()
    }
    Row(Modifier.fillMaxWidth().background(C.bg).height(58.dp).padding(horizontal = if (act.isTv) 28.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(22.dp)).background(C.surface).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                if (q.isEmpty()) Text("Sayfada bul", color = C.sub, fontSize = 16.sp)
                BasicTextField(
                    q, { q = it; tab.webView?.findAllAsync(it) }, singleLine = true,
                    textStyle = LocalTextStyle.current.copy(color = C.text, fontSize = 16.sp), cursorBrush = SolidColor(C.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); tab.webView?.findNext(true) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(fr),
                )
            }
            if (q.isNotEmpty()) Text(if (tab.findTotal > 0) "${tab.findActive}/${tab.findTotal}" else "Yok", color = C.sub, fontSize = 14.sp)
        }
        IconBtn(Ico.Up, "Önceki", { tab.webView?.findNext(false) }, enabled = tab.findTotal > 0)
        IconBtn(Ico.Down, "Sonraki", { tab.webView?.findNext(true) }, enabled = tab.findTotal > 0)
        IconBtn(Ico.Close, "Kapat", { act.closeFind() })
    }
}

// ======================= Video düğmesi =======================

@Composable
fun VideoChip(act: MainActivity) {
    AppTheme { VideoChipInner(act) }
}

/** Yakalanan video için yüzen düğme. Kehribar renk uygulamada yalnızca video demektir. */
@Composable
private fun VideoChipInner(act: MainActivity) {
    val tab = act.currentTab ?: return
    if (tab.media.isEmpty() || act.overlayNeeded || act.findOpen) return
    val moving = act.chipMoveMode
    Row(
        Modifier
            .clip(RoundedCornerShape(30.dp))
            .background(C.surface)
            .border(2.dp, if (moving) C.video else C.line, RoundedCornerShape(30.dp))
            // Telefonda düğmeyi tutup sürükle (dokunma eşiği aşılınca tıklama iptal olur)
            .pointerInput(Unit) {
                detectDragGestures(onDragEnd = { act.saveChipPosition() }, onDragCancel = { act.saveChipPosition() }) { change, drag ->
                    change.consume()
                    act.moveChipBy(drag.x, drag.y)
                }
            }
            .padding(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Telefonda düğmenin kendisi sürüklenir; taşıma simgesi yalnızca kumanda için gerekir
        if (act.isTv) IconBtn(Ico.Move, "Taşı", { act.toggleChipMove() }, bg = if (moving) C.surface2 else Color.Transparent)
        if (!moving) {
            val n = tab.media.size
            FocusBox({ act.playBest() }, Modifier.height(50.dp), RoundedCornerShape(25.dp), C.video) {
                val c = if (LocalInverted.current) C.onFocus else C.onVideo
                Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Ico.Play, "Oynatıcıda aç", tint = c, modifier = Modifier.size(24.dp))
                    if (n > 1) Text(n.toString(), color = c, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

// ======================= Yükleme ve engelleme bildirimi =======================

/** TV'de çubuk gizliyken yükleme durumu; her cihazda "engellendi" bildirimi. */
@Composable
fun LoadingIndicator(act: MainActivity) {
    AppTheme { LoadingInner(act) }
}

@Composable
private fun LoadingInner(act: MainActivity) {
    if (act.overlayNeeded) return
    val tab = act.currentTab ?: return
    val showLoading = tab.loading && act.isTv && !act.barVisible
    val notice = act.blockedNotice
    if (!showLoading && notice == null) return
    Column(Modifier.fillMaxWidth().padding(top = if (act.isTv && act.barVisible) 66.dp else 0.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (showLoading) {
            Box(Modifier.fillMaxWidth().height(4.dp).background(C.surface)) {
                Box(Modifier.fillMaxWidth(tab.progress.coerceIn(5, 100) / 100f).fillMaxHeight().background(C.accent))
            }
            if (!tab.visible) Text(
                "${hostLabel(tab.url)} açılıyor", color = C.text, fontSize = 15.sp, maxLines = 1,
                modifier = Modifier.padding(top = 12.dp).clip(RoundedCornerShape(18.dp)).background(C.surface).padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        if (notice != null) {
            Row(
                Modifier.padding(top = 10.dp, start = 10.dp, end = 10.dp).clip(RoundedCornerShape(16.dp)).background(C.surface)
                    .border(1.dp, C.line, RoundedCornerShape(16.dp)).padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Ico.ShieldCheck, null, tint = C.accent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f, fill = false).padding(vertical = 10.dp)) {
                    Text(if (notice.popup) "Açılır pencere engellendi" else "Yönlendirme durduruldu", color = C.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    if (notice.url.isNotEmpty()) Text(hostLabel(notice.url), color = C.sub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (notice.url.isNotEmpty()) {
                    FocusBox({ act.openBlocked(notice) }, shape = RoundedCornerShape(20.dp), bg = Color.Transparent) {
                        Text("Yine de aç", color = inkAccent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp))
                    }
                }
                IconBtn(Ico.Close, "Kapat", { act.blockedNotice = null }, tint = C.sub)
            }
        }
    }
}
