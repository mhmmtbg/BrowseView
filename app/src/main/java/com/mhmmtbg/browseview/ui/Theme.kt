package com.mhmmtbg.browseview.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Düz, efektsiz tema renkleri (gölge/parlama/bulanıklık yok). [light] değişince arayüz kendini yeniden çizer. */
object C {
    var light by mutableStateOf(false)
    val bg get() = if (light) Color(0xFFF3F4F6) else Color(0xFF111214)
    val surface get() = if (light) Color(0xFFFFFFFF) else Color(0xFF1B1D22)
    val surface2 get() = if (light) Color(0xFFE6E9EE) else Color(0xFF262A31)
    val line get() = if (light) Color(0xFFD2D6DC) else Color(0xFF30343C)
    val text get() = if (light) Color(0xFF15171A) else Color(0xFFEDEEF0)
    val sub get() = if (light) Color(0xFF5E6570) else Color(0xFF9AA0AA)
    val accent = Color(0xFF4C8DFF)
    val accentDim get() = if (light) Color(0xFFD5E3FF) else Color(0xFF1F3A66)
    val danger = Color(0xFFE5484D)
    val ok = Color(0xFF2FA86B)
    val incognito = Color(0xFF8E6CEF)
}

/** Sade, çizgi tabanlı ikon seti. */
object Ico {
    private fun line(name: String, vararg paths: String, stroke: Float = 1.8f): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        paths.forEach { d ->
            b.addPath(
                pathData = addPathNodes(d),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = stroke,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return b.build()
    }

    private fun solid(name: String, d: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(pathData = addPathNodes(d), fill = SolidColor(Color.Black))
            .build()

    val Back = line("back", "M15 5l-7 7 7 7", stroke = 2f)
    val Forward = line("fwd", "M9 5l7 7-7 7", stroke = 2f)
    val Refresh = line("refresh", "M19.5 12a7.5 7.5 0 1 1-2.2-5.3", "M19.5 4.5v4h-4")
    val Close = line("close", "M6 6l12 12", "M18 6L6 18", stroke = 2f)
    val Home = line("home", "M3.5 10.5 12 3.8l8.5 6.7", "M5.5 9v10.2a.8.8 0 0 0 .8.8H10v-5.5h4V20h3.7a.8.8 0 0 0 .8-.8V9")
    val Star = line("star", "M12 3.5l2.6 5.3 5.9.9-4.25 4.1 1 5.8L12 16.9l-5.25 2.7 1-5.8L3.5 9.7l5.9-.9z")
    val StarFilled = solid("starf", "M12 3.5l2.6 5.3 5.9.9-4.25 4.1 1 5.8L12 16.9l-5.25 2.7 1-5.8L3.5 9.7l5.9-.9z")
    val Shield = line("shield", "M12 3l7.5 3v5.5c0 4.5-3.2 8.2-7.5 9.5-4.3-1.3-7.5-5-7.5-9.5V6z")
    val ShieldCheck = line("shieldc", "M12 3l7.5 3v5.5c0 4.5-3.2 8.2-7.5 9.5-4.3-1.3-7.5-5-7.5-9.5V6z", "M8.5 12l2.5 2.5 4.5-4.5")
    val Tabs = line(
        "tabs",
        "M8 7V5.5A1.5 1.5 0 0 1 9.5 4h9A1.5 1.5 0 0 1 20 5.5v9a1.5 1.5 0 0 1-1.5 1.5H17",
        "M5.5 8h10A1.5 1.5 0 0 1 17 9.5v9a1.5 1.5 0 0 1-1.5 1.5h-10A1.5 1.5 0 0 1 4 18.5v-9A1.5 1.5 0 0 1 5.5 8z",
    )
    val Settings = line("sliders", "M4 7h9", "M17 7h3", "M15 5v4", "M4 17h3", "M11 17h9", "M9 15v4")
    val Video = line(
        "video",
        "M4.5 5h15A1.5 1.5 0 0 1 21 6.5v11a1.5 1.5 0 0 1-1.5 1.5h-15A1.5 1.5 0 0 1 3 17.5v-11A1.5 1.5 0 0 1 4.5 5z",
        "M10 9.2v5.6l4.6-2.8z",
    )
    val Search = line("search", "M10.5 4a6.5 6.5 0 1 0 0 13a6.5 6.5 0 1 0 0-13z", "M15.5 15.5 20 20")
    val Mic = line(
        "mic",
        "M12 3.5a2.5 2.5 0 0 1 2.5 2.5v5a2.5 2.5 0 0 1-5 0V6A2.5 2.5 0 0 1 12 3.5z",
        "M6.5 11a5.5 5.5 0 0 0 11 0", "M12 16.5V20",
    )
    val Plus = line("plus", "M12 5v14", "M5 12h14", stroke = 2f)
    val Edit = line("edit", "M4 20h4L19 9l-4-4L4 16z", "M13.5 6.5l4 4")
    val Trash = line("trash", "M5 7h14", "M9.5 7V4.5h5V7", "M7 7l1 12.5h8L17 7")
    val Mask = line(
        "mask", "M3 10h18", "M6.5 10l1.5-5h8l1.5 5",
        "M7.5 13a2.5 2.5 0 1 0 0 5a2.5 2.5 0 1 0 0-5z", "M16.5 13a2.5 2.5 0 1 0 0 5a2.5 2.5 0 1 0 0-5z", "M10 15.5h4",
    )
    val Left = line("left", "M14 6l-6 6 6 6", stroke = 2f)
    val Right = line("right", "M10 6l6 6-6 6", stroke = 2f)
    val Play = solid("play", "M8 5.2v13.6a.9.9 0 0 0 1.37.77l10.9-6.8a.9.9 0 0 0 0-1.54L9.37 4.43A.9.9 0 0 0 8 5.2z")
    val Pause = solid("pause", "M7 5h3.5v14H7zM13.5 5H17v14h-3.5z")
    val Rewind = line("rew", "M4.5 12a7.5 7.5 0 1 0 2.2-5.3", "M4.5 4.5v4h4")
    val FastFwd = line("ffw", "M19.5 12a7.5 7.5 0 1 1-2.2-5.3", "M19.5 4.5v4h-4")
    val Move = line(
        "move", "M12 3.5v17", "M3.5 12h17", "M9.5 6 12 3.5 14.5 6", "M9.5 18l2.5 2.5 2.5-2.5",
        "M6 9.5 3.5 12 6 14.5", "M18 9.5l2.5 2.5-2.5 2.5",
    )
    val Quality = line(
        "hd", "M4.5 6h15A1.5 1.5 0 0 1 21 7.5v9a1.5 1.5 0 0 1-1.5 1.5h-15A1.5 1.5 0 0 1 3 16.5v-9A1.5 1.5 0 0 1 4.5 6z",
        "M7 9.5v5", "M10.5 9.5v5", "M7 12h3.5", "M13.5 9.5v5h1.3a2.5 2.5 0 0 0 0-5z",
    )
    val Speaker = line("speaker", "M4 9.5h3.5L12 6v12l-4.5-3.5H4z", "M15.5 9.5a3.5 3.5 0 0 1 0 5", "M18 7.5a6.5 6.5 0 0 1 0 9")
    val Captions = line(
        "cc", "M5 5h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z",
        "M7 15h4", "M13 15h4", "M7 11h10",
    )
    val Speed = line("speed", "M4 16.5a8 8 0 1 1 16 0", "M12 16.5l4.2-5", "M6.3 11.2l1.1.8", "M12 8.5v1.3", "M17.7 11.2l-1.1.8")
    val Aspect = line(
        "aspect", "M4.5 5.5h15A1.5 1.5 0 0 1 21 7v10a1.5 1.5 0 0 1-1.5 1.5h-15A1.5 1.5 0 0 1 3 17V7a1.5 1.5 0 0 1 1.5-1.5z",
        "M6.5 11V8.5H9", "M17.5 13v2.5H15",
    )
    val Lock = line("lock", "M7.5 11V8a4.5 4.5 0 0 1 9 0v3", "M6 11h12a1 1 0 0 1 1 1v7a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1v-7a1 1 0 0 1 1-1z")
    val Unlock = line("unlock", "M7.5 11V8a4.5 4.5 0 0 1 8.7-1.6", "M6 11h12a1 1 0 0 1 1 1v7a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1v-7a1 1 0 0 1 1-1z")
    val Rotate = line(
        "rotate",
        "M9.5 7.5h5a1 1 0 0 1 1 1v7a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1v-7a1 1 0 0 1 1-1z",
        "M3.5 10a8.5 8.5 0 0 1 6-6.2", "M7.4 2.6l2.1 1.2-1.2 2.1",
        "M20.5 14a8.5 8.5 0 0 1-6 6.2", "M16.6 21.4l-2.1-1.2 1.2-2.1",
    )
    val Globe = line("globe", "M12 3.5a8.5 8.5 0 1 0 0 17a8.5 8.5 0 1 0 0-17z", "M3.5 12h17", "M12 3.5c-3 3-3 14 0 17", "M12 3.5c3 3 3 14 0 17")
}

/**
 * Kumanda ile odaklanabilir, dokunmatikte tıklanabilir kutu.
 * Odakta: ince vurgu çerçevesi + hafif açık zemin (gölge yok).
 */
@Composable
fun FocusBox(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(10.dp),
    bg: Color = C.surface,
    focusedBg: Color = C.surface2,
    requester: FocusRequester? = null,
    autoFocus: Boolean = false,
    enabled: Boolean = true,
    onFocusChange: (Boolean) -> Unit = {},
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val fr = requester ?: remember { FocusRequester() }
    if (autoFocus) {
        LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    }
    Box(
        modifier = modifier
            .focusRequester(fr)
            .onFocusChanged { onFocusChange(it.isFocused) }
            .clip(shape)
            .background(if (focused) focusedBg else bg)
            .border(2.dp, if (focused) C.accent else Color.Transparent, shape)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick),
        contentAlignment = contentAlignment,
        content = content,
    )
}

@Composable
fun IconBtn(
    icon: ImageVector,
    desc: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = C.text,
    size: Dp = 44.dp,
    badge: String? = null,
    requester: FocusRequester? = null,
    enabled: Boolean = true,
    bg: Color = Color.Transparent,
) {
    FocusBox(onClick = onClick, modifier = modifier.size(size), bg = bg, requester = requester, enabled = enabled) {
        Icon(icon, contentDescription = desc, tint = if (enabled) tint else C.sub.copy(alpha = 0.4f), modifier = Modifier.size(size * 0.5f))
        if (badge != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(C.accent)
                    .padding(horizontal = 4.dp),
            ) {
                Text(badge, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun TextBtn(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    danger: Boolean = false,
    requester: FocusRequester? = null,
    autoFocus: Boolean = false,
) {
    FocusBox(
        onClick = onClick,
        modifier = modifier,
        bg = if (primary) C.accentDim else C.surface,
        focusedBg = if (primary) C.accent else C.surface2,
        requester = requester,
        autoFocus = autoFocus,
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null, tint = if (danger) C.danger else C.text, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, color = if (danger) C.danger else C.text, fontSize = 15.sp, maxLines = 1, softWrap = false)
        }
    }
}
