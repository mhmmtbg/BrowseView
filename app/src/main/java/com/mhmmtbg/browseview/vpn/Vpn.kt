package com.mhmmtbg.browseview.vpn

import android.content.Context
import com.mhmmtbg.browseview.BuildConfig
import com.mhmmtbg.browseview.data.Prefs
import com.mhmmtbg.browseview.data.VpnSource
import com.wireguard.android.backend.BackendException
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.BadConfigException
import com.wireguard.config.Config
import com.wireguard.crypto.KeyPair
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File

sealed interface VpnState {
    /** [error] doluysa kullanıcıya gösterilir. */
    data class Off(val error: String? = null) : VpnState
    data object Connecting : VpnState
    /** [lost]: sunucu bir süredir yanıt vermiyor. Tünel açık kaldığı için trafik dışarı sızmaz. */
    data class On(val source: VpnSource, val lost: Boolean = false) : VpnState
}

/**
 * Dahili VPN: WireGuard tüneli yalnızca BrowseView'un trafiğini taşır.
 * Kütüphane ve tünel yalnızca VPN açılınca belleğe yüklenir.
 */
object Vpn {
    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private val backend by lazy { GoBackend(app) }
    @Volatile private var closing = false

    private val _state = MutableStateFlow<VpnState>(VpnState.Off())
    val state: StateFlow<VpnState> get() = _state
    val active: Boolean get() = _state.value !is VpnState.Off

    private val _fileReady = MutableStateFlow(false)
    val fileReady: StateFlow<Boolean> get() = _fileReady

    private val warpFile get() = File(app.filesDir, "warp.json")
    private val confFile get() = File(app.filesDir, "vpn.conf")

    private val tunnel = object : Tunnel {
        override fun getName() = "BrowseView"
        override fun onStateChange(newState: Tunnel.State) {
            // Biz kapatmadıysak başka bir VPN devralmış ya da izin sistemden kaldırılmıştır
            if (newState == Tunnel.State.DOWN && !closing && _state.value is VpnState.On) {
                _state.value = VpnState.Off("VPN sistem ya da başka bir VPN uygulaması tarafından kapatıldı.")
            }
        }
    }

    fun init(ctx: Context) {
        app = ctx.applicationContext
        _fileReady.value = confFile.exists()
    }

    fun fail(message: String) {
        if (!active) _state.value = VpnState.Off(message)
    }

    /** Sistem VPN izni alınmış olmalı. */
    @Synchronized
    fun connect(source: VpnSource = Prefs.current.vpnSource) {
        val prev = job
        _state.value = VpnState.Connecting
        job = scope.launch {
            prev?.cancelAndJoin()
            _state.value = VpnState.Connecting
            try {
                down()
                if (source == VpnSource.WARP) openWarp() else openFile()
                _state.value = VpnState.On(source)
                watch(source)
            } catch (e: CancellationException) {
                withContext(NonCancellable) { down() }
                throw e
            } catch (e: Throwable) {
                down()
                _state.value = VpnState.Off(explain(e))
            }
        }
    }

    @Synchronized
    fun disconnect() {
        val prev = job ?: return
        job = scope.launch {
            closing = true
            prev.cancelAndJoin()
            down()
            _state.value = VpnState.Off()
        }
    }

    private suspend fun openWarp() {
        var acc = runCatching { WarpAccount.fromJson(warpFile.readText()) }.getOrNull()
        if (acc == null) {
            val keys = KeyPair()
            acc = runInterruptible { WarpAccount.register(keys.publicKey.toBase64(), keys.privateKey.toBase64(), "BrowseView/${BuildConfig.VERSION_NAME} (Android)") }
            warpFile.writeText(acc.toJson())
        }
        for (port in acc.ports) {
            up(WgText.warp(acc, port, app.packageName))
            if (awaitHandshake(7_000)) {
                // Çalışan kapı bir dahaki sefere ilk denensin
                if (acc.ports.first() != port) warpFile.writeText(acc.copy(ports = listOf(port) + (acc.ports - port)).toJson())
                return
            }
            down()
        }
        // Kayıt sunucuda silinmiş olabilir: eskiyse bir sonraki denemede yenilenir
        if (System.currentTimeMillis() - acc.createdAt > 24 * 3600_000L) warpFile.delete()
        throw VpnProblem("WARP sunucusu yanıt vermedi. Sağlayıcınız WireGuard bağlantısını engelliyor olabilir. Başka bir ağda ya da kendi WireGuard dosyanızla deneyin.")
    }

    private suspend fun openFile() {
        if (!confFile.exists()) throw VpnProblem("Önce bir WireGuard dosyası ekleyin.")
        up(confFile.readText())
        if (!awaitHandshake(15_000)) throw VpnProblem("VPN sunucusu yanıt vermedi. Dosyanın süresi dolmuş, sunucu kapalı ya da sağlayıcınız WireGuard'ı engelliyor olabilir.")
    }

    private suspend fun up(text: String) {
        val conf = Config.parse(text.byteInputStream())
        closing = false
        runInterruptible { backend.setState(tunnel, Tunnel.State.UP, conf) }
    }

    private suspend fun down() {
        if (!warpFile.exists() && !confFile.exists()) return
        closing = true
        if (backend.getState(tunnel) == Tunnel.State.UP) {
            runCatching { backend.setState(tunnel, Tunnel.State.DOWN, null) }
            // Android hizmeti kapatmayı bitirmeden yeniden açılırsa yeni tünel de kapanıyor
            delay(700)
        }
    }

    private fun lastHandshake(): Long {
        val s = backend.getStatistics(tunnel)
        return s.peers().maxOfOrNull { s.peer(it)?.latestHandshakeEpochMillis() ?: 0L } ?: 0L
    }

    private suspend fun awaitHandshake(ms: Long): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            if (lastHandshake() > 0) return true
            delay(250)
        }
        return false
    }

    /** WireGuard el sıkışmayı 2-3 dakikada bir yeniler; gecikmişse sunucuya ulaşılamıyordur. */
    private suspend fun watch(source: VpnSource) {
        while (true) {
            delay(15_000)
            if (_state.value !is VpnState.On) return
            val lost = System.currentTimeMillis() - lastHandshake() > 200_000
            val next = VpnState.On(source, lost)
            if (_state.value is VpnState.On && _state.value != next) _state.value = next
        }
    }

    private fun explain(e: Throwable): String = when (e) {
        is VpnProblem -> e.message!!
        is BadConfigException -> "WireGuard dosyasındaki ${e.location.getName().ifEmpty { "bir" }} alanı geçersiz."
        is BackendException -> when (e.reason) {
            BackendException.Reason.VPN_NOT_AUTHORIZED -> "Android VPN izni verilmedi."
            BackendException.Reason.DNS_RESOLUTION_FAILURE -> "VPN sunucusunun adresi bulunamadı. İnternet bağlantınızı kontrol edin."
            else -> "Tünel açılamadı (${e.reason}). Cihazı yeniden başlatıp deneyin."
        }
        else -> "VPN açılamadı: ${e.javaClass.simpleName}"
    }

    // ---- Kendi WireGuard dosyası ----

    /** Metni denetleyip saklar; geçersizse kullanıcıya gösterilecek hatayı döndürür. */
    fun importText(raw: String, name: String): String? = try {
        val text = WgText.clean(raw, app.packageName)
        Config.parse(text.byteInputStream())
        confFile.writeText(text)
        _fileReady.value = true
        Prefs.update { it.copy(vpnSource = VpnSource.FILE, vpnFileName = name) }
        if (!active) _state.value = VpnState.Off()
        null
    } catch (e: Exception) {
        explain(e)
    }

    fun fileIsFull(): Boolean = runCatching { WgText.isFull(confFile.readText()) }.getOrDefault(true)

    fun deleteFile() {
        confFile.delete()
        _fileReady.value = false
        Prefs.update { it.copy(vpnSource = VpnSource.WARP, vpnFileName = "") }
    }
}
