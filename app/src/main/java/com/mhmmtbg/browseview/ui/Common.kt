package com.mhmmtbg.browseview.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mhmmtbg.browseview.MainActivity
import com.mhmmtbg.browseview.Overlay
import com.mhmmtbg.browseview.adblock.FilterEngine
import com.mhmmtbg.browseview.browser.Favicons
import com.mhmmtbg.browseview.browser.SiteLook
import com.mhmmtbg.browseview.browser.TileColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** Dokunuşların alttaki web sayfasına geçmesini engeller (odak çalmaz). */
fun Modifier.blockTouches(): Modifier = this.pointerInput(Unit) { detectTapGestures { } }

fun hostLabel(url: String): String = FilterEngine.hostOf(url)?.removePrefix("www.") ?: url

/** Sitenin simgesi ve rengi; önbellekte yoksa arka planda okunur. */
@Composable
fun rememberSiteLook(url: String): SiteLook {
    val ctx = LocalContext.current
    val host = remember(url) { FilterEngine.hostOf(url)?.removePrefix("www.") ?: "" }
    val look by produceState(Favicons.cached(host) ?: SiteLook(null, TileColors.fallback(host)), host, Favicons.version) {
        value = withContext(Dispatchers.IO) { Favicons.load(ctx, host) }
    }
    return look
}

@Composable
fun SiteIcon(url: String, size: Dp) {
    val look = rememberSiteLook(url)
    SiteMark(look, url, size, Color(look.color))
}

/** Simge varsa simge, yoksa sitenin baş harfi. */
@Composable
fun SiteMark(look: SiteLook, url: String, size: Dp, bg: Color) {
    val icon = look.icon
    if (icon != null) {
        Image(icon, null, Modifier.size(size).clip(RoundedCornerShape(size * 0.24f)))
    } else {
        Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.24f)).background(bg), contentAlignment = Alignment.Center) {
            Text(
                hostLabel(url).firstOrNull()?.uppercase(Locale("tr")) ?: "?",
                color = Color.White, fontSize = (size.value * 0.5f).sp, fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = C.text, unfocusedTextColor = C.text,
    focusedBorderColor = C.accent, unfocusedBorderColor = C.line,
    cursorColor = C.accent, focusedLabelColor = C.accent, unfocusedLabelColor = C.sub,
    focusedContainerColor = C.surface, unfocusedContainerColor = C.surface,
)

/** Tam ekran sayfa: geri + başlık + eylemler. TV'de ekran kenarı payı bırakır. */
@Composable
fun FullPage(
    title: String,
    act: MainActivity,
    onBack: () -> Unit = { act.overlay = Overlay.NONE },
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val wide = isWide()
    Column(
        Modifier.fillMaxSize().background(C.bg).blockTouches()
            .padding(horizontal = if (act.isTv) 44.dp else if (wide) 24.dp else 12.dp, vertical = if (act.isTv) 22.dp else 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
            IconBtn(Ico.Back, "Geri", onBack)
            Spacer(Modifier.width(6.dp))
            Text(title, color = C.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            actions()
        }
        content()
    }
}

/** Geniş ekranda sağdan, telefonda alttan açılan panel. Dışına dokununca kapanır. */
@Composable
fun Sheet(act: MainActivity, onDismiss: () -> Unit = { act.overlay = Overlay.NONE }, content: @Composable ColumnScope.() -> Unit) {
    val wide = isWide()
    val maxH = LocalConfiguration.current.screenHeightDp.dp * 0.86f
    Box(Modifier.fillMaxSize().background(Color(0x99000000)).pointerInput(Unit) { detectTapGestures { onDismiss() } }) {
        val shape = if (wide) RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp) else RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
        Column(
            (if (wide) Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(400.dp)
            else Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = maxH))
                .focusProperties { onExit = { cancelFocusChange() } }.focusGroup()
                .clip(shape).background(C.surface).blockTouches().padding(horizontal = if (act.isTv) 20.dp else 12.dp, vertical = 16.dp),
            content = content,
        )
    }
}

/** Menü satırı: simge, yazı, isteğe bağlı açıklama ve sağ taraf. */
@Composable
fun MenuRow(
    icon: ImageVector?,
    text: String,
    onClick: () -> Unit,
    sub: String? = null,
    tint: Color? = null,
    autoFocus: Boolean = false,
    bg: Color = Color.Transparent,
    trailing: @Composable () -> Unit = {},
) {
    FocusBox(onClick, Modifier.fillMaxWidth(), bg = bg, autoFocus = autoFocus, contentAlignment = Alignment.CenterStart) {
        val c = if (LocalInverted.current) C.onFocus else tint ?: C.text
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (icon != null) Icon(icon, null, tint = c, modifier = Modifier.size(23.dp))
            Column(Modifier.weight(1f)) {
                Text(text, color = c, fontSize = 16.sp)
                if (sub != null) Text(sub, color = inkSub, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
            }
            trailing()
        }
    }
}

/** Site satırı: simge, başlık, alan adı ve isteğe bağlı silme düğmesi. */
@Composable
fun SiteRow(title: String, url: String, onClick: () -> Unit, autoFocus: Boolean = false, onRemove: (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FocusBox(onClick, Modifier.weight(1f), bg = Color.Transparent, autoFocus = autoFocus, contentAlignment = Alignment.CenterStart) {
            Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                SiteIcon(url, 36.dp)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(title.ifBlank { hostLabel(url) }, color = ink, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(hostLabel(url), color = inkSub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (onRemove != null) IconBtn(Ico.Close, "Sil", onRemove, tint = C.sub)
    }
}

/** Boş ekran: ne yapılacağını söyler. */
@Composable
fun EmptyNote(icon: ImageVector, title: String, hint: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = C.sub, modifier = Modifier.size(40.dp))
        Text(title, color = C.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp))
        Text(hint, color = C.sub, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

fun formatDuration(sec: Double): String {
    val s = sec.toLong()
    val h = s / 3600
    val m = (s % 3600) / 60
    val ss = s % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, ss) else String.format(Locale.ROOT, "%d:%02d", m, ss)
}
