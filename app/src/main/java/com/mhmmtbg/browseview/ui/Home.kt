package com.mhmmtbg.browseview.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mhmmtbg.browseview.MainActivity
import com.mhmmtbg.browseview.vpn.Vpn
import com.mhmmtbg.browseview.vpn.VpnState
import androidx.compose.foundation.layout.FlowRow
import com.mhmmtbg.browseview.Overlay
import com.mhmmtbg.browseview.data.BrowserDb
import com.mhmmtbg.browseview.data.Playback
import com.mhmmtbg.browseview.data.SpeedDial

/**
 * Ana ekran bir "kanal duvarı": her site kendi renginde bir kart.
 * TV'de arama üstte; telefon/tablette arama, tarayıcı çubuğuyla aynı yerde altta durur.
 */
@Composable
fun HomeScreen(act: MainActivity) {
    val dials by BrowserDb.speedDial.collectAsState()
    val history by BrowserDb.history.collectAsState()
    val playback by BrowserDb.playback.collectAsState()
    var editMode by remember { mutableStateOf(false) }
    val firstFocus = remember { FocusRequester() }
    val tab = act.currentTab
    val w = LocalConfiguration.current.screenWidthDp
    val cols = when { w >= 1200 -> 6; w >= 840 -> 5; w >= 600 -> 4; else -> 2 }
    val pad = if (act.isTv) 44.dp else if (w >= 600) 28.dp else 14.dp
    if (act.isTv && act.overlay == Overlay.NONE) FocusOnOpen(firstFocus, delayMs = 80)
    Column(Modifier.fillMaxSize().background(C.bg).blockTouches()) {
        if (act.isTv) TvHomeHeader(act, firstFocus, pad)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 28.dp)) {
            if (tab?.incognito == true) item(key = "gizli") { IncognitoNote(pad) }
            if (playback.isNotEmpty() && tab?.incognito != true) {
                item(key = "devam-b") { SectionTitle("İzlemeye devam et", pad) }
                item(key = "devam") {
                    LazyRow(contentPadding = PaddingValues(horizontal = pad - 5.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(playback, key = { it.page }) { p -> ContinueTile(act, p, editMode) }
                    }
                }
            }
            item(key = "siteler-b") {
                SectionTitle("Siteler", pad) {
                    FocusBox({ editMode = !editMode }, shape = RoundedCornerShape(20.dp), bg = Color.Transparent) {
                        Text(if (editMode) "Bitti" else "Düzenle", color = inkAccent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
                    }
                }
            }
            val cells: List<SpeedDial?> = dials + listOf(null)
            items(cells.chunked(cols), key = { r -> "s" + (r.first()?.id ?: -1) }) { row ->
                Row(Modifier.fillMaxWidth().padding(horizontal = pad - 5.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    row.forEach { d ->
                        SiteTile(d, editMode, Modifier.weight(1f).height(if (act.isTv) 104.dp else 100.dp)) {
                            if (d == null || editMode) {
                                act.editingDial = d
                                act.overlay = Overlay.DIAL_EDIT
                            } else {
                                act.navigate(d.url)
                            }
                        }
                    }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (history.isNotEmpty() && tab?.incognito != true) {
                item(key = "son-b") {
                    SectionTitle("Son gezilenler", pad) {
                        FocusBox({ act.openLibrary(history = true) }, shape = RoundedCornerShape(20.dp), bg = Color.Transparent) {
                            Text("Tümü", color = inkAccent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
                        }
                    }
                }
                val hCols = if (w >= 600) 2 else 1
                items(history.take(if (hCols == 2) 8 else 5).chunked(hCols), key = { "h" + it.first().url }) { row ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = pad - 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { h ->
                            Box(Modifier.weight(1f)) {
                                SiteRow(h.title, h.url, { act.navigate(h.url) }, onRemove = if (editMode) ({ BrowserDb.removeHistory(h.url) }) else null)
                            }
                        }
                        repeat(hCols - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        if (!act.isTv) TouchBar(act)
    }
}

@Composable
private fun TvHomeHeader(act: MainActivity, focus: FocusRequester, pad: Dp) {
    val tab = act.currentTab
    Row(Modifier.fillMaxWidth().padding(start = pad, end = pad, top = 24.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        FocusBox({ act.openAddress("") }, Modifier.weight(1f).height(54.dp), RoundedCornerShape(27.dp), requester = focus, contentAlignment = Alignment.CenterStart) {
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Ico.Search, null, tint = inkSub, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Text("Ara veya adres yaz", color = inkSub, fontSize = 18.sp)
            }
        }
        Spacer(Modifier.width(8.dp))
        IconBtn(Ico.Mic, "Sesle ara", { act.startVoice() }, size = 54.dp, bg = C.surface)
        Spacer(Modifier.width(16.dp))
        if (tab != null && tab.hasPage) IconBtn(Ico.Globe, "Açık sayfaya dön", { act.returnToPage() })
        VpnBadge(act)
        TabCountBtn(act.tabs.tabs.size, { act.openTabs() }, tab?.incognito == true)
        IconBtn(Ico.More, "Menü", { act.overlay = Overlay.MENU })
    }
}

@Composable
private fun SectionTitle(text: String, pad: Dp, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = pad, end = pad - 14.dp, top = 14.dp, bottom = 4.dp).height(40.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = C.text, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        action()
    }
}

@Composable
private fun IncognitoNote(pad: Dp) {
    Row(Modifier.fillMaxWidth().padding(start = pad, end = pad, top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Ico.Mask, null, tint = C.incognito, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(14.dp))
        Column {
            Text("Gizli sekme", color = C.incognito, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text("Geçmişe yazılmaz, izlediğiniz yer kaydedilmez.", color = C.sub, fontSize = 15.sp)
        }
    }
}

@Composable
private fun SiteTile(d: SpeedDial?, edit: Boolean, modifier: Modifier, onClick: () -> Unit) {
    if (d == null) {
        FocusTile(onClick, C.surface, modifier, contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Ico.Plus, null, tint = C.sub, modifier = Modifier.size(26.dp))
                Text("Site ekle", color = C.sub, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
        return
    }
    val look = rememberSiteLook(d.url)
    FocusTile(onClick, Color(look.color), modifier) {
        Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                SiteMark(look, d.url, 34.dp, Color(0x33FFFFFF))
                if (edit) Icon(Ico.Edit, "Düzenle", tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Text(d.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ContinueTile(act: MainActivity, p: Playback, edit: Boolean) {
    val look = rememberSiteLook(p.page)
    FocusTile({ if (edit) BrowserDb.removePlayback(p.page) else act.navigate(p.page) }, C.surface, Modifier.width(252.dp).height(104.dp)) {
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxHeight().width(62.dp).background(Color(look.color)), contentAlignment = Alignment.Center) {
                Icon(if (edit) Ico.Trash else Ico.Play, null, tint = if (edit) Color.White else C.video, modifier = Modifier.size(28.dp))
            }
            Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Text(p.title.ifBlank { hostLabel(p.page) }, color = C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Column {
                    Text(if (edit) "Listeden kaldır" else remaining(p), color = C.sub, fontSize = 13.sp, maxLines = 1)
                    Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(4.dp).background(C.surface2)) {
                        Box(Modifier.fillMaxWidth((p.pos.toFloat() / p.dur.coerceAtLeast(1)).coerceIn(0.02f, 1f)).fillMaxHeight().background(C.video))
                    }
                }
            }
        }
    }
}

private fun remaining(p: Playback): String {
    val min = ((p.dur - p.pos) / 60_000L).coerceAtLeast(1)
    return if (min >= 60) "${min / 60} sa ${min % 60} dk kaldı" else "$min dk kaldı"
}

/** Sayfa açılamadığında: ne olduğunu ve ne yapılabileceğini söyler. */
@Composable
fun ErrorScreen(act: MainActivity) {
    val tab = act.currentTab ?: return
    val e = tab.error ?: return
    val host = hostLabel(e.url)
    val (title, hint) = when {
        e.ssl -> "Bağlantı güvenli değil" to "$host kimliğini kanıtlayamadı. Bilgilerinizi korumak için sayfa açılmadı."
        e.code == android.webkit.WebViewClient.ERROR_HOST_LOOKUP -> "$host bulunamadı" to "Adresi ve internet bağlantınızı kontrol edin. Site taşınmış ya da erişime kapatılmış olabilir."
        e.code == android.webkit.WebViewClient.ERROR_TIMEOUT -> "$host yanıt vermiyor" to "Site çok yavaş ya da kapalı. Biraz sonra yeniden deneyin."
        e.code == android.webkit.WebViewClient.ERROR_CONNECT -> "$host bağlantıyı kabul etmedi" to "Site kapalı olabilir. İnternet bağlantınızı kontrol edip yeniden deneyin."
        else -> "$host açılamadı" to "İnternet bağlantınızı kontrol edip yeniden deneyin."
    }
    Column(Modifier.fillMaxSize().background(C.bg).blockTouches()) {
        Column(Modifier.weight(1f).fillMaxWidth().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 520.dp)) {
                Icon(if (e.ssl) Ico.Lock else Ico.Offline, null, tint = C.sub, modifier = Modifier.size(44.dp))
                Text(title, color = C.text, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp))
                Text(hint, color = C.sub, fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp, bottom = 24.dp))
                val vpn by Vpn.state.collectAsState()
                if (vpn is VpnState.Off) Text("Site sağlayıcınız tarafından engellendiyse VPN ile açılabilir.", color = C.sub, fontSize = 16.sp, modifier = Modifier.padding(bottom = 24.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextBtn("Yeniden dene", { tab.retry(); act.tabs.attachCurrent() }, primary = true, autoFocus = act.isTv)
                    if (vpn is VpnState.Off) TextBtn("VPN'i aç", { act.overlay = Overlay.VPN }, icon = Ico.Key)
                    TextBtn("Ana ekran", { act.goHome() })
                }
            }
        }
        if (!act.isTv) TouchBar(act)
    }
}
