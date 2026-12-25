package com.mhmmtbg.browseview.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import com.mhmmtbg.browseview.browser.Titles
import com.mhmmtbg.browseview.data.BrowserDb
import com.mhmmtbg.browseview.data.Prefs
import com.mhmmtbg.browseview.video.MediaDetector
import com.mhmmtbg.browseview.video.MediaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Dahili video oynatıcı (Media3/ExoPlayer). Tarayıcıdan gelen Referer/Origin/Cookie/User-Agent
 * başlıkları her istekte gönderilir; böylece korumalı akışlar 403 vermeden açılır.
 */
@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    var player by mutableStateOf<ExoPlayer?>(null)
        private set

    // Compose tarafından izlenen durum
    var isPlaying by mutableStateOf(false)
    var isBuffering by mutableStateOf(true)
    var errorText by mutableStateOf<String?>(null)
    var ended by mutableStateOf(false)
    var tracksVersion by mutableIntStateOf(0)
    var title by mutableStateOf("")
    var inPip by mutableStateOf(false)
        private set
    val isTv: Boolean by lazy {
        val um = getSystemService(Context.UI_MODE_SERVICE) as android.app.UiModeManager
        um.currentModeType == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION ||
            packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
    }

    // ---- Jestler: parlaklık (yalnızca bu pencere) ve medya sesi ----
    fun currentBrightness(): Float {
        val b = window.attributes.screenBrightness
        if (b >= 0f) return b
        return try {
            android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f
        } catch (_: Exception) {
            0.5f
        }
    }

    fun setBrightness(v: Float) {
        val lp = window.attributes
        lp.screenBrightness = v.coerceIn(0.01f, 1f)
        window.attributes = lp
    }

    private val audio by lazy { getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager }

    fun currentVolume(): Float {
        val max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() / max
    }

    fun setVolume(v: Float) {
        val max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, (v * max).toInt().coerceIn(0, max), 0)
    }

    // ---- Ekranı çevirme ----
    /** Dikey ↔ yatay arasında geçiş yapar; seçilen yönde sensöre göre ters çevrilebilir. */
    fun toggleOrientation() {
        val landscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        requestedOrientation = if (landscape) {
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        } else {
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    // ---- Resim içinde resim (telefon/tablet) ----
    private fun canPip(): Boolean =
        !isTv && com.mhmmtbg.browseview.data.Prefs.current.pip &&
            packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)

    private fun pipParams(): android.app.PictureInPictureParams {
        val f = player?.videoFormat
        val w = f?.width?.takeIf { it > 0 } ?: 16
        val h = f?.height?.takeIf { it > 0 } ?: 9
        // Android 1:2.39 ile 2.39:1 arasını kabul eder
        val ratio = (w.toFloat() / h).coerceIn(0.42f, 2.39f)
        return android.app.PictureInPictureParams.Builder()
            .setAspectRatio(android.util.Rational((ratio * 1000).toInt(), 1000))
            .build()
    }

    /** Android 12+: ana ekrana dönüş hareketinde küçük pencereye akıcı geçiş. */
    private fun updatePip() {
        if (android.os.Build.VERSION.SDK_INT < 31 || !canPip()) return
        try {
            val f = player?.videoFormat
            val ratio = ((f?.width?.takeIf { it > 0 } ?: 16).toFloat() / (f?.height?.takeIf { it > 0 } ?: 9)).coerceIn(0.42f, 2.39f)
            setPictureInPictureParams(
                android.app.PictureInPictureParams.Builder()
                    .setAspectRatio(android.util.Rational((ratio * 1000).toInt(), 1000))
                    .setAutoEnterEnabled(isPlaying)
                    .build(),
            )
        } catch (_: Exception) {
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (android.os.Build.VERSION.SDK_INT < 31 && canPip() && player?.isPlaying == true) {
            try {
                enterPictureInPictureMode(pipParams())
            } catch (_: Exception) {
            }
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
    }

    private var mediaItem: MediaItem? = null
    private var session: MediaSession? = null
    private var page = ""
    private var incognito = false
    private var savedParams: androidx.media3.common.TrackSelectionParameters? = null
    /** Oynatıcı bellekten bırakıldığında kalınan yer (-1: ilk açılış). */
    private var stoppedAt = -1L
    /** "Kaldığınız yerden" bildirimi için; 0 ise gösterilmez. */
    var resumedFrom by mutableLongStateOf(0L)

    private val subtitlePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) addExternalSubtitle(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        readIntent()
        setContent { PlayerScreen(this) }
        // Konumu düzenli kaydet: TV'de uygulama ansızın kapatılsa da kaldığı yer bilinir
        lifecycleScope.launch {
            while (true) {
                delay(10_000)
                if (isPlaying) savePosition()
            }
        }
    }

    private fun readIntent() {
        title = Titles.clean(intent.getStringExtra(EXTRA_TITLE) ?: "")
        page = intent.getStringExtra(EXTRA_PAGE) ?: ""
        incognito = intent.getBooleanExtra(EXTRA_PRIVATE, false)
        resumedFrom = 0L
    }

    override fun onStart() {
        super.onStart()
        if (player != null) return
        if (stoppedAt >= 0) {
            createPlayer(stoppedAt)
            return
        }
        lifecycleScope.launch {
            val at = if (page.isEmpty() || incognito || !Prefs.current.resumeVideos) 0L
            else withContext(Dispatchers.IO) { runCatching { BrowserDb.playbackPos(page) }.getOrDefault(0L) }
            if (player == null && !isFinishing) {
                createPlayer(at)
                resumedFrom = at
            }
        }
    }

    /** Compose ilk Geri'yi "odaktan çık" sayıp yutuyor; doğrudan ilet ki tek basış yetsin. */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.keyCode != android.view.KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        if (event.action == android.view.KeyEvent.ACTION_UP && !event.isCanceled) onBackPressedDispatcher.onBackPressed()
        return true
    }

    private fun savePosition() {
        val p = player ?: return
        if (incognito || page.isEmpty() || p.duration <= 0 || errorText != null) return
        BrowserDb.savePlayback(page, title, p.currentPosition, p.duration)
    }

    fun startOver() {
        player?.seekTo(0)
        resumedFrom = 0L
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        savePosition()
        releasePlayer()
        savedParams = null
        stoppedAt = 0L
        readIntent()
        createPlayer(0L)
    }

    private fun headersFrom(intent: Intent): Map<String, String> {
        val b = intent.getBundleExtra(EXTRA_HEADERS) ?: return emptyMap()
        val m = LinkedHashMap<String, String>()
        for (k in b.keySet()) b.getString(k)?.let { m[k] = it }
        return m
    }

    private fun createPlayer(startAt: Long) {
        val url = intent.getStringExtra(EXTRA_URL) ?: run { finish(); return }
        val kind = runCatching { MediaKind.valueOf(intent.getStringExtra(EXTRA_KIND) ?: "") }.getOrNull()
        val headers = headersFrom(intent)
        val ua = headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: "Mozilla/5.0 (Linux; Android) BrowseView"
        val extra = headers.filterKeys { !it.equals("User-Agent", true) }

        val http: HttpDataSource.Factory = DefaultHttpDataSource.Factory()
            .setUserAgent(ua)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
            .setDefaultRequestProperties(extra)
        val dataSource = DefaultDataSource.Factory(this, http)

        // Düşük RAM'li TV'ler için ölçülü tampon: bayt sınırı süre eşiğinden önce gelir
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 40_000, 1_500, 3_000)
            .setTargetBufferBytes(48 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()

        // Donanım codec'leri varsayılan olarak önceliklidir; başarısız olursa diğer codec'e düş
        val renderers = DefaultRenderersFactory(this).setEnableDecoderFallback(true)

        val p = ExoPlayer.Builder(this, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSource))
            .setLoadControl(loadControl)
            // Başka uygulamanın sesi duraklatılır; kulaklık çıkınca video da durur
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()

        val mime = when (kind) {
            MediaKind.HLS -> MimeTypes.APPLICATION_M3U8
            MediaKind.DASH -> MimeTypes.APPLICATION_MPD
            else -> MediaDetector.classify(url)?.let { k ->
                when (k) {
                    MediaKind.HLS -> MimeTypes.APPLICATION_M3U8
                    MediaKind.DASH -> MimeTypes.APPLICATION_MPD
                    else -> null
                }
            }
        }
        val item = MediaItem.Builder()
            .setUri(url)
            .apply { if (mime != null) setMimeType(mime) }
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
            .build()
        mediaItem = item

        p.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                updatePip()
            }

            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                ended = state == Player.STATE_ENDED
                if (ended) savePosition()
                if (state == Player.STATE_READY) errorText = null
            }

            override fun onTracksChanged(tracks: Tracks) {
                tracksVersion++
            }

            override fun onPlayerError(error: PlaybackException) {
                val cause = error.cause
                errorText = when {
                    cause is HttpDataSource.InvalidResponseCodeException ->
                        "Sunucu isteği reddetti (HTTP ${cause.responseCode}). Sayfayı yenileyip videoyu yeniden yakalamayı deneyin."
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ->
                        "Ağ bağlantısı kurulamadı."
                    error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
                        error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ->
                        "Bu video biçimi cihazda desteklenmiyor."
                    else -> "Oynatılamadı: ${error.errorCodeName}"
                }
            }
        })
        p.trackSelectionParameters = savedParams ?: p.trackSelectionParameters.buildUpon()
            .setPreferredAudioLanguage("tr")
            .setPreferredTextLanguage("tr")
            .build()
        if (startAt > 0) p.setMediaItem(item, startAt) else p.setMediaItem(item)
        p.prepare()
        p.playWhenReady = true
        player = p
        // Kumanda/kulaklık tuşları, bildirim ve "resim içinde resim" kontrolleri
        session = MediaSession.Builder(this, p).setId("bv" + System.nanoTime()).build()
    }

    fun retry() {
        val p = player ?: return
        errorText = null
        p.prepare()
        p.playWhenReady = true
    }

    fun pickSubtitle() {
        try {
            subtitlePicker.launch(arrayOf("*/*"))
        } catch (_: Exception) {
        }
    }

    private fun addExternalSubtitle(uri: Uri) {
        val p = player ?: return
        val item = mediaItem ?: return
        val name = displayName(uri)?.lowercase() ?: ""
        val mime = when {
            name.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            name.endsWith(".ass") || name.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            name.endsWith(".ttml") || name.endsWith(".dfxp") || name.endsWith(".xml") -> MimeTypes.APPLICATION_TTML
            else -> MimeTypes.APPLICATION_SUBRIP
        }
        val sub = MediaItem.SubtitleConfiguration.Builder(uri)
            .setMimeType(mime)
            .setLanguage("tr")
            .setLabel(name.ifEmpty { "Harici altyazı" })
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()
        val newItem = item.buildUpon().setSubtitleConfigurations(listOf(sub)).build()
        mediaItem = newItem
        val pos = p.currentPosition
        p.setMediaItem(newItem, pos)
        p.prepare()
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()
    }

    private fun displayName(uri: Uri): String? = try {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (_: Exception) {
        null
    }

    override fun onStop() {
        super.onStop()
        savePosition()
        // TV'de donanım çözücüsü ve ~50 MB tampon arka planda tutulmaz; dönünce aynı yerden kurulur
        if (isTv || isFinishing) {
            player?.let {
                stoppedAt = it.currentPosition
                savedParams = it.trackSelectionParameters
            }
            releasePlayer()
        } else {
            player?.pause()
        }
    }

    override fun onDestroy() {
        releasePlayer()
        super.onDestroy()
    }

    private fun releasePlayer() {
        session?.release()
        session = null
        player?.release()
        player = null
    }

    companion object {
        private const val EXTRA_URL = "url"
        private const val EXTRA_KIND = "kind"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_HEADERS = "headers"
        private const val EXTRA_PAGE = "page"
        private const val EXTRA_PRIVATE = "private"

        fun intent(ctx: Context, url: String, kind: String, title: String, headers: Bundle, page: String, incognito: Boolean): Intent =
            Intent(ctx, PlayerActivity::class.java)
                .putExtra(EXTRA_URL, url)
                .putExtra(EXTRA_KIND, kind)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_HEADERS, headers)
                .putExtra(EXTRA_PAGE, page)
                .putExtra(EXTRA_PRIVATE, incognito)
    }
}
