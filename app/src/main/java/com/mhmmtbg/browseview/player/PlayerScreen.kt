package com.mhmmtbg.browseview.player

import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.mhmmtbg.browseview.ui.AppTheme
import com.mhmmtbg.browseview.ui.FocusBox
import com.mhmmtbg.browseview.ui.Ico
import com.mhmmtbg.browseview.ui.IconBtn
import com.mhmmtbg.browseview.ui.formatDuration
import kotlinx.coroutines.delay
import com.mhmmtbg.browseview.ui.C as UiC

private enum class Panel(val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    QUALITY("Kalite", Ico.Quality),
    AUDIO("Ses izi", Ico.Speaker),
    SUBTITLE("Altyazı", Ico.Captions),
    SPEED("Oynatma hızı", Ico.Speed),
    ASPECT("Görüntü oranı", Ico.Aspect),
}

private data class Opt(val label: String, val selected: Boolean, val action: () -> Unit)

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
private val ASPECTS = listOf(
    "Orijinal" to AspectRatioFrameLayout.RESIZE_MODE_FIT,
    "Ekrana sığdır (uzat)" to AspectRatioFrameLayout.RESIZE_MODE_FILL,
    "Tam ekran / kırp" to AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
)

@Composable
fun PlayerScreen(act: PlayerActivity) {
    AppTheme { PlayerInner(act) }
}

@OptIn(UnstableApi::class)
@Composable
private fun PlayerInner(act: PlayerActivity) {
    val player = act.player
    var osd by remember { mutableStateOf(true) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var lastInput by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var resize by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var speed by remember { mutableStateOf(1f) }
    val rootFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val seekFocus = remember { FocusRequester() }

    fun touch() {
        lastInput = System.currentTimeMillis()
    }

    fun seekBy(ms: Long) {
        val p = act.player ?: return
        val d = p.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        val target = (p.currentPosition + ms).coerceIn(0L, d)
        p.seekTo(target)
        position = target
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
    // 4 sn etkileşim yoksa gizle
    LaunchedEffect(osd, panel, lastInput, act.isPlaying) {
        if (osd && panel == null && act.isPlaying) {
            delay(4000)
            if (System.currentTimeMillis() - lastInput >= 3900) osd = false
        }
    }
    LaunchedEffect(osd, panel) {
        delay(50)
        runCatching {
            when {
                panel != null -> Unit
                osd -> playFocus.requestFocus()
                else -> rootFocus.requestFocus()
            }
        }
    }

    BackHandler(enabled = panel != null || osd) {
        if (panel != null) panel = null else osd = false
    }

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
                    Key.MediaFastForward -> { seekBy(30_000); osd = true; true }
                    Key.MediaRewind -> { seekBy(-30_000); osd = true; true }
                    else -> false
                }
            }
            .onKeyEvent { ev ->
                // Yalnızca OSD gizliyken (odak kökteyken) buraya gelir
                if (ev.type != KeyEventType.KeyDown || osd) return@onKeyEvent false
                when (ev.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { togglePlay(); osd = true; true }
                    Key.DirectionLeft -> { seekBy(-10_000); osd = true; true }
                    Key.DirectionRight -> { seekBy(10_000); osd = true; true }
                    Key.DirectionUp, Key.DirectionDown, Key.Menu -> { osd = true; true }
                    else -> false
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { osd = !osd; panel = null; touch() },
                    onDoubleTap = { off -> if (off.x < size.width / 2) seekBy(-10_000) else seekBy(10_000) },
                )
            },
    ) {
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
                v.resizeMode = resize
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (act.isBuffering && act.errorText == null) {
            CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center).size(48.dp))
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

        if (osd && err == null) {
            // Üst bar (dar ekranda seçenekler başlığın altına iner)
            BoxWithConstraints(Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
                val compact = maxWidth < 700.dp
                Column(
                    Modifier.fillMaxWidth().background(Color(0xB3000000)).padding(horizontal = if (compact) 12.dp else 20.dp, vertical = 10.dp),
                ) {
                    val buttons: @Composable () -> Unit = {
                        Panel.entries.forEach { pn ->
                            val label = when (pn) {
                                Panel.SPEED -> if (speed == 1f) "Hız" else "Hız ${fmtSpeed(speed)}"
                                Panel.ASPECT -> "Görüntü"
                                else -> pn.title
                            }
                            FocusBox(onClick = { panel = pn; touch() }, bg = Color(0x33FFFFFF), focusedBg = Color(0x55FFFFFF)) {
                                Row(
                                    Modifier.padding(start = 10.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(pn.icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(label, color = Color.White, fontSize = 14.sp, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBtn(Ico.Back, "Kapat", { act.finish() }, tint = Color.White)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            act.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                        )
                        if (!compact) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { buttons() }
                    }
                    if (compact) {
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { buttons() }
                    }
                }
            }
            // Alt bar
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xB3000000)).padding(horizontal = 24.dp, vertical = 14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(fmt(position), color = Color.White, fontSize = 13.sp)
                    Spacer(Modifier.width(12.dp))
                    SeekBar(
                        position = position,
                        duration = duration,
                        modifier = Modifier.weight(1f).focusRequester(seekFocus),
                        onSeekTo = { act.player?.seekTo(it); position = it; touch() },
                        onStep = { dir, repeat ->
                            val step = when {
                                repeat > 10 -> 60_000L
                                repeat > 4 -> 30_000L
                                else -> 10_000L
                            }
                            seekBy(step * dir)
                        },
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(if (duration > 0) fmt(duration) else "Canlı", color = Color.White, fontSize = 13.sp)
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Box(contentAlignment = Alignment.Center) {
                        IconBtn(Ico.Rewind, "10 sn geri", { seekBy(-10_000) }, tint = Color.White, size = 52.dp)
                        Text("10", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(18.dp))
                    IconBtn(
                        if (act.isPlaying) Ico.Pause else Ico.Play,
                        if (act.isPlaying) "Duraklat" else "Oynat",
                        { togglePlay() },
                        tint = Color.White, size = 64.dp, requester = playFocus, bg = Color(0x33FFFFFF),
                    )
                    Spacer(Modifier.width(18.dp))
                    Box(contentAlignment = Alignment.Center) {
                        IconBtn(Ico.FastFwd, "10 sn ileri", { seekBy(10_000) }, tint = Color.White, size = 52.dp)
                        Text("10", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        val pn = panel
        if (pn != null) {
            val tv = act.tracksVersion // izleme için okunur
            val opts: List<Opt> = remember(pn, tv, speed, resize) {
                when (pn) {
                    Panel.QUALITY -> videoOptions(act)
                    Panel.AUDIO -> trackOptions(act, C.TRACK_TYPE_AUDIO)
                    Panel.SUBTITLE -> subtitleOptions(act)
                    Panel.SPEED -> SPEEDS.map { sp ->
                        Opt(fmtSpeed(sp), sp == speed) { act.player?.setPlaybackSpeed(sp); speed = sp }
                    }
                    Panel.ASPECT -> ASPECTS.map { (label, mode) -> Opt(label, mode == resize) { resize = mode } }
                }
            }
            SidePanel(pn.title, pn.icon, opts, onClose = { panel = null; touch() })
        }
    }
}

@Composable
private fun SidePanel(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, opts: List<Opt>, onClose: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(if (maxWidth < 500.dp) maxWidth * 0.8f else 340.dp)
                .background(Color(0xF21B1D22)).padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(12.dp))
            if (opts.isEmpty()) Text("Seçenek yok", color = UiC.sub, fontSize = 14.sp)
            val focusIndex = opts.indexOfFirst { it.selected }.coerceAtLeast(0)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(opts) { i, o ->
                    FocusBox(
                        onClick = { o.action(); onClose() },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        autoFocus = i == focusIndex,
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(o.label, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f))
                            if (o.selected) {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(UiC.accent))
                            }
                        }
                    }
                }
            }
        }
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
                detectHorizontalDragGestures { change, _ ->
                    if (duration > 0) onSeekTo((change.position.x / size.width * duration).toLong().coerceIn(0L, duration))
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val h = if (focused) 6.dp else 4.dp
        Box(Modifier.fillMaxWidth().height(h).clip(RoundedCornerShape(3.dp)).background(Color(0x55FFFFFF)))
        Box(Modifier.fillMaxWidth(frac).height(h).clip(RoundedCornerShape(3.dp)).background(UiC.accent))
        if (focused) {
            Box(
                Modifier.offset(x = (maxWidth * frac) - 8.dp).size(16.dp).clip(CircleShape).background(Color.White),
            )
        }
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
