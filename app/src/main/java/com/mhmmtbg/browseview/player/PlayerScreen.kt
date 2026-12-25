package com.mhmmtbg.browseview.player

import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.mhmmtbg.browseview.data.Prefs
import com.mhmmtbg.browseview.ui.AppTheme
import com.mhmmtbg.browseview.ui.Ico
import com.mhmmtbg.browseview.ui.formatDuration
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import com.mhmmtbg.browseview.ui.C as UiC

private enum class Panel(val title: String, val icon: ImageVector) {
    QUALITY("Kalite", Ico.Quality),
    AUDIO("Ses izi", Ico.Speaker),
    SUBTITLE("Altyazı", Ico.Captions),
    SPEED("Oynatma hızı", Ico.Speed),
    ASPECT("Görüntü oranı", Ico.Aspect),
}

private data class Opt(val label: String, val selected: Boolean, val action: () -> Unit)

/** Görüntü oranı: ya PlayerView'ın kendi modu ya da zorlanmış en-boy oranı. */
private enum class Aspect(val label: String, val mode: Int, val ratio: Float?) {
    FIT("Sığdır", AspectRatioFrameLayout.RESIZE_MODE_FIT, null),
    FILL("Doldur (uzat)", AspectRatioFrameLayout.RESIZE_MODE_FILL, null),
    ZOOM("Kırp (yakınlaştır)", AspectRatioFrameLayout.RESIZE_MODE_ZOOM, null),
    R16_9("16:9", AspectRatioFrameLayout.RESIZE_MODE_FILL, 16f / 9f),
    R4_3("4:3", AspectRatioFrameLayout.RESIZE_MODE_FILL, 4f / 3f),
}

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

/** Her sahnede okunabilirlik için ince metin gölgesi (şeffaf arayüz). */
private val TEXT_SHADOW = Shadow(Color(0xB3000000), Offset(0f, 1.5f), 5f)

@Composable
private fun SText(
    text: String,
    size: TextUnit = 14.sp,
    weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
) {
    Text(
        text,
        color = Color.White,
        style = androidx.compose.material3.LocalTextStyle.current.merge(TextStyle(fontSize = size, fontWeight = weight, shadow = TEXT_SHADOW)),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        softWrap = maxLines > 1,
        modifier = modifier,
    )
}

/** Gölgeli simge: altta yarı saydam koyu kopya, üstte beyaz simge. */
@Composable
private fun SIcon(icon: ImageVector, size: Dp) {
    Box {
        Icon(icon, null, tint = Color(0x80000000), modifier = Modifier.offset(1.dp, 1.5.dp).size(size))
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(size))
    }
}

/**
 * Şeffaf oynatıcı düğmesi: arka plan yok. Kumandayla odaklanınca yalnızca ince beyaz halka.
 */
@Composable
private fun PBtn(
    icon: ImageVector,
    desc: String,
    onClick: () -> Unit,
    size: Dp = 48.dp,
    iconSize: Dp = size * 0.5f,
    requester: FocusRequester? = null,
    badge: String? = null,
    overlayText: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val fr = requester ?: remember { FocusRequester() }
    Box(
        Modifier
            .size(size)
            .semantics { contentDescription = desc }
            .focusRequester(fr)
            .clip(CircleShape)
            .background(if (focused) Color.White else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (focused) Icon(icon, null, tint = Color.Black, modifier = Modifier.size(iconSize)) else SIcon(icon, iconSize)
        if (overlayText != null) {
            if (focused) Text(overlayText, color = Color.Black, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            else SText(overlayText, 9.sp, FontWeight.Bold)
        }
        if (badge != null) {
            SText(badge, 10.sp, FontWeight.Bold, Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 2.dp))
        }
    }
}

@Composable
private fun PTextBtn(text: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        Modifier.clip(RoundedCornerShape(18.dp))
            .border(2.dp, if (focused) Color.White else Color(0x80FFFFFF), RoundedCornerShape(18.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) { SText(text, 14.sp, FontWeight.SemiBold) }
}

@Composable
fun PlayerScreen(act: PlayerActivity) {
    AppTheme { PlayerInner(act) }
}

private data class Hud(val text: String, val fraction: Float? = null)

@OptIn(UnstableApi::class)
@Composable
private fun PlayerInner(act: PlayerActivity) {
    val player = act.player
    val prefs by Prefs.state.collectAsState()
    val seekMs = prefs.seekSeconds * 1000L
    var osd by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var showUnlock by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var lastInput by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var aspect by remember { mutableStateOf(Aspect.FIT) }
    var speed by remember { mutableFloatStateOf(1f) }
    var hud by remember { mutableStateOf<Hud?>(null) }
    var hudTick by remember { mutableIntStateOf(0) }
    val rootFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val inPip = act.inPip

    fun touch() {
        lastInput = System.currentTimeMillis()
    }

    fun showHud(h: Hud?) {
        hud = h
        hudTick++
    }

    fun seekBy(ms: Long) {
        val p = act.player ?: return
        val d = p.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        val target = (p.currentPosition + ms).coerceIn(0L, d)
        p.seekTo(target)
        position = target
        val sign = if (ms >= 0) "+" else "−"
        showHud(Hud("${fmt(target)}   ($sign${fmt(abs(ms))})"))
        touch()
    }

    fun togglePlay() {
        val p = act.player ?: return
        if (p.isPlaying) p.pause() else {
            if (p.playbackState == Player.STATE_ENDED) p.seekTo(0)
            p.play()
        }
        touch()
    }

    // Konum güncellemesi
    LaunchedEffect(player) {
        while (true) {
            val p = act.player
            if (p != null) {
                position = p.currentPosition
                duration = p.duration.coerceAtLeast(0L)
            }
            delay(if (osd) 300 else 1000)
        }
    }
    // 3 sn etkileşim yoksa kontroller yumuşakça kaybolur
    LaunchedEffect(osd, panel, lastInput, act.isPlaying) {
        if (osd && panel == null && act.isPlaying) {
            delay(3000)
            if (System.currentTimeMillis() - lastInput >= 2900) osd = false
        }
    }
    // Video bitince kontroller geri gelir
    LaunchedEffect(act.ended) { if (act.ended) osd = true }
    LaunchedEffect(act.resumedFrom) {
        if (act.resumedFrom > 0) {
            delay(8000)
            act.resumedFrom = 0L
        }
    }
    // Geçici gösterge (sarma, ses, parlaklık) kısa süre sonra kaybolur
    LaunchedEffect(hudTick) {
        if (hud != null) {
            delay(900)
            hud = null
        }
    }
    LaunchedEffect(showUnlock) {
        if (showUnlock) {
            delay(3000)
            showUnlock = false
        }
    }
    LaunchedEffect(osd, panel, locked) {
        delay(60)
        runCatching {
            when {
                panel != null -> Unit
                osd && !locked -> playFocus.requestFocus()
                else -> rootFocus.requestFocus()
            }
        }
    }

    BackHandler(enabled = panel != null || (osd && !locked)) {
        if (panel != null) panel = null else osd = false
    }

    val gestureFactor = when (prefs.gestureSensitivity) { 1 -> 0.6f; 3 -> 1.6f; else -> 1f }
    val edgeAlpha = when (prefs.playerUiLevel) { 1 -> 0.22f; 3 -> 0.55f; else -> 0.35f }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown) touch()
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (ev.key) {
                    Key.MediaPlayPause -> { togglePlay(); true }
                    Key.MediaPlay -> { act.player?.play(); true }
                    Key.MediaPause -> { act.player?.pause(); true }
                    Key.MediaFastForward -> { seekBy(30_000); true }
                    Key.MediaRewind -> { seekBy(-30_000); true }
                    else -> false
                }
            }
            .onKeyEvent { ev ->
                // Yalnızca kontroller gizliyken (odak kökteyken) buraya gelir
                if (ev.type != KeyEventType.KeyDown || (osd && !locked)) return@onKeyEvent false
                val rep = ev.nativeKeyEvent.repeatCount
                // Basılı tutunca sarma hızlanır
                val mult = when {
                    rep > 12 -> 6
                    rep > 4 -> 3
                    else -> 1
                }
                when (ev.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { togglePlay(); osd = true; true }
                    Key.DirectionLeft -> { seekBy(-seekMs * mult); true }
                    Key.DirectionRight -> { seekBy(seekMs * mult); true }
                    Key.DirectionUp, Key.DirectionDown, Key.Menu -> { osd = true; true }
                    else -> false
                }
            }
            // Dokunma: tek dokunuş kontrolleri açar/kapatır, çift dokunuş sarar, basılı tutma 2x hız
            .pointerInput(locked, seekMs) {
                detectTapGestures(
                    onTap = {
                        if (locked) {
                            showUnlock = !showUnlock
                        } else {
                            osd = !osd
                            panel = null
                            touch()
                        }
                    },
                    onDoubleTap = { off ->
                        if (!locked) {
                            if (off.x < size.width / 2) seekBy(-seekMs) else seekBy(seekMs)
                        }
                    },
                    onPress = {
                        if (!locked) {
                            var boosted = false
                            val job = scope.launch {
                                delay(550)
                                val p = act.player
                                if (p != null && p.isPlaying) {
                                    boosted = true
                                    p.setPlaybackSpeed(2f)
                                    showHud(Hud("2x  ▶▶"))
                                }
                            }
                            tryAwaitRelease()
                            job.cancel()
                            if (boosted) {
                                act.player?.setPlaybackSpeed(speed)
                                hud = null
                            }
                        }
                    },
                )
            }
            // Kaydırma: yatay = sarma; sol yarı dikey = parlaklık; sağ yarı dikey = ses
            .pointerInput(locked, gestureFactor) {
                if (locked) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // Ekran kenarları sistem hareketlerine (geri, bildirim) ayrılmıştır
                    val guard = 28.dp.toPx()
                    if (down.position.x < guard || down.position.x > size.width - guard || down.position.y < guard) return@awaitEachGesture
                    var mode = 0
                    var total = Offset.Zero
                    val slop = viewConfiguration.touchSlop
                    val startPos = act.player?.currentPosition ?: 0L
                    var seekTarget = startPos
                    var startBrightness = 0f
                    var startVolume = 0f
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        total += ch.positionChange()
                        if (mode == 0 && total.getDistance() > slop * 1.5f) {
                            mode = when {
                                abs(total.x) > abs(total.y) -> 1
                                down.position.x < size.width / 2 -> 2
                                else -> 3
                            }
                            startBrightness = act.currentBrightness()
                            startVolume = act.currentVolume()
                        }
                        if (mode != 0) {
                            ch.consume()
                            when (mode) {
                                1 -> {
                                    val d = act.player?.duration?.takeIf { it > 0 } ?: 0L
                                    // Ekran genişliği ≈ 90 sn (hassasiyete göre)
                                    val deltaMs = (total.x / size.width * 90_000f * gestureFactor).toLong()
                                    seekTarget = (startPos + deltaMs).coerceIn(0L, if (d > 0) d else Long.MAX_VALUE)
                                    val diff = seekTarget - startPos
                                    val sign = if (diff >= 0) "+" else "−"
                                    showHud(Hud("${fmt(seekTarget)}   ($sign${fmt(abs(diff))})"))
                                }
                                2 -> {
                                    val v = (startBrightness - total.y / size.height * gestureFactor).coerceIn(0.01f, 1f)
                                    act.setBrightness(v)
                                    showHud(Hud("Parlaklık %${(v * 100).toInt()}", v))
                                }
                                3 -> {
                                    val v = (startVolume - total.y / size.height * gestureFactor).coerceIn(0f, 1f)
                                    act.setVolume(v)
                                    showHud(Hud("Ses %${(v * 100).toInt()}", v))
                                }
                            }
                        }
                    }
                    if (mode == 1) {
                        act.player?.seekTo(seekTarget)
                        position = seekTarget
                        touch()
                    }
                }
            },
    ) {
        // ---- Video ----
        val forced = aspect.ratio
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        keepScreenOn = true
                        isFocusable = false
                    }
                },
                update = { v ->
                    if (v.player !== player) v.player = player
                    v.resizeMode = aspect.mode
                },
                modifier = if (forced != null) Modifier.aspectRatio(forced) else Modifier.fillMaxSize(),
            )
        }

        if (act.isBuffering && act.errorText == null) {
            CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center).size(48.dp))
        }

        // ---- Geçici gösterge (şeffaf, yalnızca gölgeli metin) ----
        val h = hud
        if (h != null && !inPip) {
            Column(Modifier.align(Alignment.Center).offset(y = (-70).dp), horizontalAlignment = Alignment.CenterHorizontally) {
                SText(h.text, 22.sp, FontWeight.SemiBold)
                val f = h.fraction
                if (f != null) {
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.width(160.dp).height(3.dp).background(Color(0x55FFFFFF))) {
                        Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(Color.White))
                    }
                }
            }
        }

        val err = act.errorText
        if (err != null) {
            Column(
                Modifier.align(Alignment.Center).clip(RoundedCornerShape(14.dp)).background(UiC.surface).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(err, color = UiC.text, fontSize = 16.sp)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    com.mhmmtbg.browseview.ui.TextBtn("Tekrar dene", { act.retry() }, primary = true, autoFocus = true)
                    com.mhmmtbg.browseview.ui.TextBtn("Tarayıcıya dön", { act.finish() })
                }
            }
        }

        // ---- Kilitliyken: yalnızca şeffaf kilit açma simgesi ----
        if (locked && showUnlock && !inPip) {
            Box(Modifier.align(Alignment.CenterStart).padding(start = 24.dp)) {
                PBtn(Ico.Unlock, "Kilidi aç", { locked = false; showUnlock = false; osd = true; touch() }, size = 56.dp)
            }
        }

        // ---- Şeffaf kontroller: yalnızca üst/alt kenarlarda yumuşak gradyan ----
        AnimatedVisibility(
            visible = osd && !locked && err == null && !inPip,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(450)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().height(120.dp)
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = edgeAlpha), Color.Transparent))),
                )
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(170.dp)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = edgeAlpha)))),
                )
                // Üst: kapat, başlık, kilit
                Row(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.displayCutout)
                        .padding(horizontal = if (act.isTv) 32.dp else 10.dp, vertical = if (act.isTv) 18.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PBtn(Ico.Back, "Kapat", { act.finish() })
                    Spacer(Modifier.width(6.dp))
                    SText(act.title, 17.sp, FontWeight.SemiBold, Modifier.weight(1f))
                    if (!act.isTv) {
                        PBtn(Ico.Rotate, "Ekranı çevir", { act.toggleOrientation(); touch() })
                        PBtn(Ico.Lock, "Ekranı kilitle", { locked = true; osd = false; panel = null })
                    }
                }
                // Alt: zaman çubuğu, kontroller, seçenek simgeleri
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.displayCutout)
                        .padding(horizontal = if (act.isTv) 40.dp else 18.dp, vertical = if (act.isTv) 20.dp else 10.dp),
                ) {
                    if (act.resumedFrom > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 4.dp)) {
                            SText("${fmt(act.resumedFrom)} konumundan devam ediyor", 15.sp)
                            Spacer(Modifier.width(10.dp))
                            PTextBtn("Baştan başlat") { act.startOver(); position = 0L; touch() }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SText(fmt(position), 13.sp)
                        Spacer(Modifier.width(12.dp))
                        SeekBar(
                            position = position,
                            duration = duration,
                            modifier = Modifier.weight(1f),
                            onSeekTo = { act.player?.seekTo(it); position = it; touch() },
                            onStep = { dir, repeat ->
                                val mult = when {
                                    repeat > 12 -> 6
                                    repeat > 4 -> 3
                                    else -> 1
                                }
                                seekBy(seekMs * mult * dir)
                            },
                        )
                        Spacer(Modifier.width(12.dp))
                        SText(if (duration > 0) "−" + fmt((duration - position).coerceAtLeast(0L)) else "Canlı", 13.sp)
                    }
                    Spacer(Modifier.height(4.dp))
                    val secLabel = prefs.seekSeconds.toString()
                    val options: @Composable () -> Unit = {
                        Panel.entries.forEach { pn ->
                            PBtn(
                                pn.icon, pn.title, { panel = pn; touch() }, size = 44.dp,
                                badge = if (pn == Panel.SPEED && speed != 1f) fmtSpeed(speed) else null,
                            )
                        }
                    }
                    val controls: @Composable () -> Unit = {
                        PBtn(Ico.Rewind, "$secLabel sn geri", { seekBy(-seekMs) }, size = 52.dp, overlayText = secLabel)
                        Spacer(Modifier.width(18.dp))
                        PBtn(
                            if (act.isPlaying) Ico.Pause else Ico.Play,
                            if (act.isPlaying) "Duraklat" else "Oynat",
                            { togglePlay() }, size = 64.dp, iconSize = 34.dp, requester = playFocus,
                        )
                        Spacer(Modifier.width(18.dp))
                        PBtn(Ico.FastFwd, "$secLabel sn ileri", { seekBy(seekMs) }, size = 52.dp, overlayText = secLabel)
                    }
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        if (maxWidth < 600.dp) {
                            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                Row(verticalAlignment = Alignment.CenterVertically) { controls() }
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { options() }
                            }
                        } else {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Spacer(Modifier.weight(1f))
                                controls()
                                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) { options() }
                            }
                        }
                    }
                }
            }
        }

        val pn = panel
        if (pn != null && !inPip) {
            val tv = act.tracksVersion // izleme için okunur
            val opts: List<Opt> = remember(pn, tv, speed, aspect) {
                when (pn) {
                    Panel.QUALITY -> videoOptions(act)
                    Panel.AUDIO -> trackOptions(act, C.TRACK_TYPE_AUDIO)
                    Panel.SUBTITLE -> subtitleOptions(act)
                    Panel.SPEED -> SPEEDS.map { sp ->
                        Opt(fmtSpeed(sp), sp == speed) { act.player?.setPlaybackSpeed(sp); speed = sp }
                    }
                    Panel.ASPECT -> Aspect.entries.map { a -> Opt(a.label, a == aspect) { aspect = a } }
                }
            }
            SidePanel(pn.title, pn.icon, opts, onClose = { panel = null; touch() })
        }
    }
}

/** Seçenek paneli: kutu yerine sağdan sola koyulaşan yumuşak gradyan. */
@Composable
private fun SidePanel(title: String, icon: ImageVector, opts: List<Opt>, onClose: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = if (maxWidth < 500.dp) maxWidth * 0.85f else 360.dp
        Box(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(w + 80.dp)
                .background(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)))),
        )
        Column(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(w).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SIcon(icon, 22.dp)
                Spacer(Modifier.width(10.dp))
                SText(title, 18.sp, FontWeight.SemiBold)
            }
            Spacer(Modifier.height(12.dp))
            if (opts.isEmpty()) SText("Seçenek yok", 14.sp)
            val focusIndex = opts.indexOfFirst { it.selected }.coerceAtLeast(0)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                itemsIndexed(opts) { i, o -> OptionRow(o, autoFocus = i == focusIndex) { o.action(); onClose() } }
            }
        }
    }
}

@Composable
private fun OptionRow(o: Opt, autoFocus: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val fr = remember { FocusRequester() }
    if (autoFocus) LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    Row(
        Modifier.fillMaxWidth().height(46.dp).focusRequester(fr).clip(RoundedCornerShape(10.dp))
            .border(2.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SText(o.label, 15.sp, if (o.selected) FontWeight.Bold else FontWeight.Normal, Modifier.weight(1f))
        if (o.selected) Box(Modifier.size(9.dp).clip(CircleShape).background(UiC.accent))
    }
}

@Composable
private fun SeekBar(
    position: Long,
    duration: Long,
    modifier: Modifier,
    onSeekTo: (Long) -> Unit,
    onStep: (dir: Int, repeat: Int) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val frac = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    BoxWithConstraints(
        modifier
            .height(30.dp)
            .focusable(interactionSource = interaction)
            .onKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onKeyEvent false
                val rep = ev.nativeKeyEvent.repeatCount
                when (ev.key) {
                    Key.DirectionLeft -> { onStep(-1, rep); true }
                    Key.DirectionRight -> { onStep(1, rep); true }
                    else -> false
                }
            }
            .pointerInput(duration) {
                detectTapGestures { off -> if (duration > 0) onSeekTo((off.x / size.width * duration).toLong()) }
            }
            .pointerInput(duration) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        ch.consume()
                        if (duration > 0) onSeekTo((ch.position.x / size.width * duration).toLong().coerceIn(0L, duration))
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val h = if (focused) 5.dp else 3.dp
        Box(Modifier.fillMaxWidth().height(h).clip(RoundedCornerShape(3.dp)).background(Color(0x66FFFFFF)))
        Box(Modifier.fillMaxWidth(frac).height(h).clip(RoundedCornerShape(3.dp)).background(UiC.video))
        Box(
            Modifier.offset(x = (maxWidth * frac) - (if (focused) 8.dp else 6.dp))
                .size(if (focused) 16.dp else 12.dp).clip(CircleShape).background(Color.White),
        )
    }
}

private fun fmt(ms: Long): String = formatDuration(ms / 1000.0)

private fun fmtSpeed(s: Float): String =
    (if (s == s.toInt().toFloat()) s.toInt().toString() else s.toString()) + "x"

private fun videoOptions(act: PlayerActivity): List<Opt> {
    val p = act.player ?: return emptyList()
    val out = ArrayList<Opt>()
    val hasOverride = p.trackSelectionParameters.overrides.keys.any { it.type == C.TRACK_TYPE_VIDEO }
    out.add(Opt("Otomatik", !hasOverride) {
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).build()
    })
    val seen = HashSet<String>()
    val entries = ArrayList<Triple<Tracks.Group, Int, Int>>()
    for (g in p.currentTracks.groups) {
        if (g.type != C.TRACK_TYPE_VIDEO) continue
        for (i in 0 until g.length) {
            if (!g.isTrackSupported(i)) continue
            entries.add(Triple(g, i, g.getTrackFormat(i).height))
        }
    }
    entries.sortByDescending { it.third }
    for ((g, i, _) in entries) {
        val f = g.getTrackFormat(i)
        val label = buildString {
            append(if (f.height > 0) "${f.height}p" else "Video")
            if (f.bitrate > 0) append(" · ${f.bitrate / 1000} kbps")
        }
        if (!seen.add(label)) continue
        out.add(Opt(label, hasOverride && g.isTrackSelected(i)) {
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i))
                .build()
        })
    }
    return out
}

private fun trackOptions(act: PlayerActivity, type: Int): List<Opt> {
    val p = act.player ?: return emptyList()
    val out = ArrayList<Opt>()
    for (g in p.currentTracks.groups) {
        if (g.type != type) continue
        for (i in 0 until g.length) {
            if (!g.isTrackSupported(i)) continue
            val f = g.getTrackFormat(i)
            val label = buildString {
                append(f.label ?: f.language?.uppercase() ?: "İz ${out.size + 1}")
                if (f.channelCount > 0) append(" · ${f.channelCount} kanal")
            }
            out.add(Opt(label, g.isTrackSelected(i)) {
                p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(type, false)
                    .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i))
                    .build()
            })
        }
    }
    return out
}

private fun subtitleOptions(act: PlayerActivity): List<Opt> {
    val p = act.player ?: return emptyList()
    val disabled = C.TRACK_TYPE_TEXT in p.trackSelectionParameters.disabledTrackTypes
    val out = ArrayList<Opt>()
    var anySelected = false
    for (g in p.currentTracks.groups) {
        if (g.type != C.TRACK_TYPE_TEXT) continue
        for (i in 0 until g.length) {
            if (!g.isTrackSupported(i)) continue
            val f = g.getTrackFormat(i)
            val sel = !disabled && g.isTrackSelected(i)
            if (sel) anySelected = true
            out.add(Opt(f.label ?: f.language?.uppercase() ?: "Altyazı ${out.size + 1}", sel) {
                p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i))
                    .build()
            })
        }
    }
    out.add(0, Opt("Kapalı", disabled || !anySelected) {
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
    })
    out.add(Opt("Dosyadan altyazı yükle…", false) { act.pickSubtitle() })
    return out
}
