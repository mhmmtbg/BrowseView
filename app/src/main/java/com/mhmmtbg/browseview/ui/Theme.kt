package com.mhmmtbg.browseview.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mhmmtbg.browseview.R
import kotlinx.coroutines.delay

/**
 * Tasarım dili (düz; gölge, parlama, bulanıklık yok):
 *  - Koyu temada zemin gerçek siyahtır: OLED ekranda panel çerçeveyle birleşir.
 *  - Turkuaz = etkileşim ve açık durum. Kehribar = yalnızca video.
 *  - Kumandayla odaklanan öğe tamamen açık renge döner; 3 metreden tek bakışta seçilir.
 */
object C {
    var light by mutableStateOf(false)
    val bg get() = if (light) Color(0xFFF2F5F4) else Color(0xFF000000)
    val surface get() = if (light) Color(0xFFFFFFFF) else Color(0xFF161B1A)
    val surface2 get() = if (light) Color(0xFFE0E7E5) else Color(0xFF252D2B)
    val line get() = if (light) Color(0xFFD0DAD7) else Color(0xFF2C3533)
    val text get() = if (light) Color(0xFF0E1716) else Color(0xFFEFF4F3)
    val sub get() = if (light) Color(0xFF52615E) else Color(0xFF9AA8A5)
    val accent get() = if (light) Color(0xFF0B7A70) else Color(0xFF2CC3B4)
    val onAccent get() = if (light) Color.White else Color(0xFF00201D)
    val video = Color(0xFFFFC247)
    /** Açık zeminde okunacak kadar koyu kehribar (yazı ve simge için). */
    val videoInk get() = if (light) Color(0xFF8A5A00) else video
    val onVideo = Color(0xFF241800)
    val danger get() = if (light) Color(0xFFC0302F) else Color(0xFFFF7A70)
    val incognito get() = if (light) Color(0xFF6A48C8) else Color(0xFFB39DFF)
    val focus get() = if (light) Color(0xFF0E2A27) else Color(0xFFF4F8F7)
    val onFocus get() = if (light) Color(0xFFFFFFFF) else Color(0xFF06110F)
}

/** Atkinson Hyperlegible Next: uzaktan ve düşük görüşte harfleri karışmayan yazı tipi. */
val AppFont = FontFamily(
    Font(R.font.atkinson_regular, FontWeight.Normal),
    Font(R.font.atkinson_semibold, FontWeight.SemiBold),
    Font(R.font.atkinson_bold, FontWeight.Bold),
)

private val typography = Typography().let {
    val base = TextStyle(fontFamily = AppFont, fontSize = 16.sp)
    Typography(bodyLarge = base, bodyMedium = base.copy(fontSize = 14.sp), bodySmall = base.copy(fontSize = 13.sp), labelLarge = base, labelSmall = base.copy(fontSize = 12.sp))
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val scheme = if (C.light) {
        lightColorScheme(primary = C.accent, onPrimary = C.onAccent, background = C.bg, surface = C.surface, onSurface = C.text, onBackground = C.text)
    } else {
        darkColorScheme(primary = C.accent, onPrimary = C.onAccent, background = C.bg, surface = C.surface, onSurface = C.text, onBackground = C.text)
    }
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}

/** Tablet, TV ve yan çevrilmiş telefon: iki sütunlu / yan panelli düzen. */
@Composable
fun isWide(): Boolean = LocalConfiguration.current.screenWidthDp >= 600

/** Odaklanmış (ters renkli) bir öğenin içinde miyiz? Metin ve simgeler rengini buna göre seçer. */
val LocalInverted = compositionLocalOf { false }
val ink: Color @Composable get() = if (LocalInverted.current) C.onFocus else C.text
val inkSub: Color @Composable get() = if (LocalInverted.current) C.onFocus.copy(alpha = 0.72f) else C.sub
val inkAccent: Color @Composable get() = if (LocalInverted.current) C.onFocus else C.accent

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
    val Key = line("key", "M7.5 8.3a3.7 3.7 0 1 0 0 7.4a3.7 3.7 0 1 0 0-7.4z", "M11.2 12h9.3", "M20.5 12v3.4", "M16.8 12v2.6")
    val Globe = line("globe", "M12 3.5a8.5 8.5 0 1 0 0 17a8.5 8.5 0 1 0 0-17z", "M3.5 12h17", "M12 3.5c-3 3-3 14 0 17", "M12 3.5c3 3 3 14 0 17")
    val More = line("more", "M12 5.5v.01", "M12 12v.01", "M12 18.5v.01", stroke = 3f)
    val Share = line("share", "M12 15V4", "M8.5 7.5 12 4l3.5 3.5", "M6 11.5v7a1 1 0 0 0 1 1h10a1 1 0 0 0 1-1v-7")
    val Find = line("find", "M4 6h16", "M4 11h6", "M4 16h5", "M15 11a3.2 3.2 0 1 0 0 6.4a3.2 3.2 0 1 0 0-6.4z", "M17.5 16.5 20 19")
    val Desktop = line("desktop", "M4.5 5h15a1 1 0 0 1 1 1v9.5a1 1 0 0 1-1 1h-15a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z", "M9 20h6", "M12 16.5V20")
    val History = line("history", "M4.6 9A8 8 0 1 1 4 12", "M4.2 4.8V9h4.2", "M12 8v4.3l2.8 1.7")
    val Bookmarks = line("bookmarks", "M7 4h10a1 1 0 0 1 1 1v15l-6-4-6 4V5a1 1 0 0 1 1-1z")
    val Undo = line("undo", "M8 5 4 9l4 4", "M4 9h10a5.5 5.5 0 0 1 0 11h-4")
    val Copy = line("copy", "M9 9h9.5a1 1 0 0 1 1 1v9.5a1 1 0 0 1-1 1H9a1 1 0 0 1-1-1V10a1 1 0 0 1 1-1z", "M16 9V5a1 1 0 0 0-1-1H5a1 1 0 0 0-1 1v10a1 1 0 0 0 1 1h3")
    val Download = line("download", "M12 4v11", "M8 11.5l4 4 4-4", "M5 19.5h14")
    val Up = line("up", "M6 14.5l6-6 6 6", stroke = 2f)
    val Down = line("down", "M6 9.5l6 6 6-6", stroke = 2f)
    val Fill = line("fill", "M18 18 7 7", "M7 14V7h7", stroke = 2f)
    val Remote = line("remote", "M9 3h6a1.5 1.5 0 0 1 1.5 1.5v15A1.5 1.5 0 0 1 15 21H9a1.5 1.5 0 0 1-1.5-1.5v-15A1.5 1.5 0 0 1 9 3z", "M12 6.5a2.3 2.3 0 1 0 0 4.6a2.3 2.3 0 1 0 0-4.6z", "M11 15h2", "M11 17.8h2")
    val Info = line("info", "M12 3.5a8.5 8.5 0 1 0 0 17a8.5 8.5 0 1 0 0-17z", "M12 11v5", "M12 7.8v.01")
    val Offline = line("offline", "M4 4l16 16", "M5 12.5a10 10 0 0 1 4-2.4", "M13 9.7a10 10 0 0 1 6 2.8", "M8.2 15.8a5.5 5.5 0 0 1 5-1.3", "M12 19v.01")
}

/** İmleç tıklaması cihazı "dokunma" kipine alır ve odak görünmez olur; önce tuş kipine dönülür. */
@Composable
fun FocusOnOpen(fr: FocusRequester, key: Any? = Unit, delayMs: Long = 40) {
    val mode = LocalInputModeManager.current
    LaunchedEffect(key) {
        delay(delayMs)
        mode.requestInputMode(InputMode.Keyboard)
        runCatching { fr.requestFocus() }
    }
}

/**
 * Kumandayla odaklanabilir, dokunmatikte tıklanabilir kutu.
 * Odakta zemin tümüyle açık renge döner ve içerik koyulaşır.
 */
@Composable
fun FocusBox(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    bg: Color = C.surface,
    requester: FocusRequester? = null,
    autoFocus: Boolean = false,
    enabled: Boolean = true,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val fr = requester ?: remember { FocusRequester() }
    if (autoFocus) FocusOnOpen(fr)
    Box(
        modifier = modifier
            .focusRequester(fr)
            .clip(shape)
            .background(if (focused) C.focus else if (pressed) C.surface2 else bg)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick),
        contentAlignment = contentAlignment,
    ) {
        CompositionLocalProvider(LocalInverted provides focused) { content() }
    }
}

/** Renkli kart: odakta rengi korunur, çevresine açık bir çerçeve gelir ve hafifçe büyür. */
@Composable
fun FocusTile(
    onClick: () -> Unit,
    color: Color,
    modifier: Modifier = Modifier,
    requester: FocusRequester? = null,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (focused) 1.05f else if (pressed) 0.97f else 1f, tween(110), label = "tile")
    val fr = requester ?: remember { FocusRequester() }
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .focusRequester(fr)
            .border(3.dp, if (focused) C.focus else Color.Transparent, RoundedCornerShape(15.dp))
            .padding(5.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(color)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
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
    tint: Color? = null,
    size: Dp = 48.dp,
    requester: FocusRequester? = null,
    autoFocus: Boolean = false,
    enabled: Boolean = true,
    bg: Color = Color.Transparent,
) {
    FocusBox(onClick, modifier.size(size), CircleShape, bg, requester, autoFocus, enabled) {
        val c = if (LocalInverted.current) C.onFocus else tint ?: C.text
        Icon(icon, contentDescription = desc, tint = if (enabled) c else C.sub.copy(alpha = 0.45f), modifier = Modifier.size(24.dp))
    }
}

/** Sekme sayısını kendi içinde gösteren çerçeve: rozet simgeyi örtmez. */
@Composable
fun TabCountBtn(count: Int, onClick: () -> Unit, incognito: Boolean = false, size: Dp = 48.dp) {
    FocusBox(onClick, Modifier.size(size), CircleShape, Color.Transparent) {
        val c = if (LocalInverted.current) C.onFocus else if (incognito) C.incognito else C.text
        Box(Modifier.size(23.dp).border(2.dp, c, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
            Text(if (count > 99) "∞" else count.toString(), color = c, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Simge + sayı (ör. engellenen reklam, bulunan video). */
@Composable
fun IconCount(icon: ImageVector, desc: String, count: Int, tint: Color, onClick: () -> Unit) {
    if (count <= 0) {
        IconBtn(icon, desc, onClick, tint = tint)
        return
    }
    FocusBox(onClick, Modifier.size(width = 74.dp, height = 48.dp), RoundedCornerShape(24.dp), Color.Transparent) {
        val c = if (LocalInverted.current) C.onFocus else tint
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, desc, tint = c, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(5.dp))
            Text(if (count > 999) "999+" else count.toString(), color = c, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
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
    FocusBox(onClick, modifier, RoundedCornerShape(24.dp), if (primary) C.accent else C.surface2, requester, autoFocus) {
        val c = when {
            LocalInverted.current -> C.onFocus
            primary -> C.onAccent
            danger -> C.danger
            else -> C.text
        }
        Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null, tint = c, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, color = c, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
        }
    }
}

/** Düz açma/kapama anahtarı. */
@Composable
fun SwitchMark(on: Boolean) {
    val inv = LocalInverted.current
    val track = if (on) (if (inv) C.onFocus else C.accent) else Color.Transparent
    val edge = if (on) track else if (inv) C.onFocus.copy(alpha = 0.6f) else C.sub
    val knob = if (on) (if (inv) C.focus else C.onAccent) else edge
    Box(
        Modifier.size(width = 44.dp, height = 26.dp).clip(RoundedCornerShape(13.dp)).background(track).border(2.dp, edge, RoundedCornerShape(13.dp)).padding(5.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) { Box(Modifier.size(if (on) 16.dp else 12.dp).clip(CircleShape).background(knob)) }
}
