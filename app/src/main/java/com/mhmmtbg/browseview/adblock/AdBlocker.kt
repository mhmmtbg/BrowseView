package com.mhmmtbg.browseview.adblock

import android.content.Context
import android.util.Log
import com.mhmmtbg.browseview.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class FilterList(val id: String, val name: String, val url: String)

/** Uygulama genelinde reklam engelleyici: filtre listelerini yükler, günceller, karar verir. */
object AdBlocker {
    private const val TAG = "AdBlocker"

    val LISTS = listOf(
        FilterList("easylist", "EasyList", "https://easylist.to/easylist/easylist.txt"),
        FilterList("easyprivacy", "EasyPrivacy", "https://easylist.to/easylist/easyprivacy.txt"),
        FilterList(
            "pgl", "Peter Lowe's Ad and tracking server list",
            "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext",
        ),
        FilterList("turkish", "Türkçe filtre (AdGuard Turkish)", "https://filters.adtidy.org/extension/ublock/filters/13.txt"),
    )

    @Volatile private var engine = FilterEngine()
    /** "Hızlı yükleme" kuralları: birkaç düzine satır, her zaman hazır. */
    @Volatile private var fast = FilterEngine()
    private lateinit var appCtx: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val updateLock = Mutex()

    private val _ruleCount = MutableStateFlow(0)
    val ruleCount: StateFlow<Int> get() = _ruleCount
    private val _status = MutableStateFlow("")
    val status: StateFlow<String> get() = _status

    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
        // Küçük gömülü liste hemen hazır olsun: ilk açılan sayfa da korunur
        scope.launch {
            val e = FilterEngine()
            loadBuiltin(e)
            val f = FilterEngine()
            runCatching { appCtx.assets.open("filters/fast.txt").bufferedReader().useLines { l -> l.forEach { f.addRule(it) } } }
            fast = f
            if (_ruleCount.value == 0) {
                engine = e
                _ruleCount.value = e.ruleCount
            }
        }
        // Listeleri açılıştan birkaç saniye sonra, düşük öncelikli bir iş parçacığında yükle:
        // TV'de ilk sayfa ve WebView açılışıyla yarışmasın
        Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            try {
                Thread.sleep(3000)
            } catch (_: InterruptedException) {
            }
            reload()
            // Arka plan servisi yok: listeler eksikse ya da 7 günden eskiyse uygulama açıkken güncellenir
            val age = System.currentTimeMillis() - Prefs.current.lastFilterUpdate
            if (!hasDownloadedLists() || age > 7L * 24 * 3600 * 1000) {
                try {
                    Thread.sleep(15_000)
                } catch (_: InterruptedException) {
                }
                updateListsAsync()
            }
        }, "adblock-load").start()
    }

    /** Toplam RAM'i 3.5 GB'tan az ya da sistemce "düşük RAM" sayılan cihaz. */
    fun isLowMemoryDevice(ctx: Context): Boolean {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val mi = android.app.ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        return am.isLowRamDevice || mi.totalMem < 3_500L * 1024 * 1024
    }

    private fun filterDir(): File = File(appCtx.filesDir, "filters").apply { mkdirs() }

    fun hasDownloadedLists(): Boolean = filterDir().listFiles()?.any { it.name.endsWith(".txt") } == true

    /** Gömülü listeyi ve indirilmiş listeleri okuyup yeni bir motor kurar, sonra tek hamlede değiştirir. */
    fun reload() {
        val t0 = System.currentTimeMillis()
        val e = FilterEngine()
        loadBuiltin(e)
        val enabled = Prefs.current.enabledLists
        for (l in LISTS) {
            if (l.id !in enabled) continue
            val f = File(filterDir(), "${l.id}.txt")
            if (!f.exists()) continue
            try {
                f.bufferedReader().useLines { lines -> lines.forEach { e.addRule(it) } }
            } catch (ex: Exception) {
                Log.w(TAG, "list ${l.id}", ex)
            }
        }
        engine = e
        _ruleCount.value = e.ruleCount
        Log.i(TAG, "loaded ${e.ruleCount} rules in ${System.currentTimeMillis() - t0} ms")
    }

    private fun loadBuiltin(e: FilterEngine) {
        try {
            appCtx.assets.open("filters/builtin.txt").bufferedReader().useLines { lines -> lines.forEach { e.addRule(it) } }
        } catch (ex: Exception) {
            Log.w(TAG, "builtin list", ex)
        }
    }

    fun isWhitelisted(host: String?): Boolean {
        if (host.isNullOrEmpty()) return false
        val h = host.lowercase()
        return Prefs.current.whitelist.any { h == it || h.endsWith(".$it") }
    }

    fun isActiveFor(pageHost: String?): Boolean = Prefs.current.adBlock && !isWhitelisted(pageHost)

    fun shouldBlock(url: String, pageHost: String?): Boolean {
        if (!isActiveFor(pageHost)) return false
        return try {
            engine.shouldBlock(url, pageHost) || (Prefs.current.fastLoad && fast.shouldBlock(url, pageHost))
        } catch (e: Exception) {
            false
        }
    }

    fun cosmeticCss(host: String, tokens: Collection<String>, includeBase: Boolean): String {
        if (!isActiveFor(host)) return ""
        return try {
            engine.cosmeticCss(host, tokens, includeBase)
        } catch (e: Exception) {
            ""
        }
    }

    fun toggleWhitelist(host: String) {
        val h = host.lowercase().removePrefix("www.")
        Prefs.update { s ->
            val cur = s.whitelist.toMutableSet()
            val existing = cur.firstOrNull { host.lowercase() == it || host.lowercase().endsWith(".$it") }
            if (existing != null) cur.remove(existing) else cur.add(h)
            s.copy(whitelist = cur)
        }
    }

    fun removeWhitelist(host: String) {
        Prefs.update { s -> s.copy(whitelist = s.whitelist - host) }
    }

    /** Etkin listeleri indirir; en az biri başarılıysa motoru yeniden kurar. Başarılı liste sayısını döndürür. */
    suspend fun updateLists(): Int = withContext(Dispatchers.IO) {
        updateLock.withLock {
            val enabled = Prefs.current.enabledLists
            var ok = 0
            val targets = LISTS.filter { it.id in enabled }
            targets.forEachIndexed { i, l ->
                _status.value = "İndiriliyor (${i + 1}/${targets.size}): ${l.name}"
                try {
                    download(l.url, File(filterDir(), "${l.id}.txt"))
                    ok++
                } catch (e: Exception) {
                    Log.w(TAG, "download ${l.id} failed", e)
                }
            }
            if (ok > 0) {
                _status.value = "Kurallar yükleniyor…"
                reload()
                Prefs.update { it.copy(lastFilterUpdate = System.currentTimeMillis()) }
            }
            _status.value = if (ok == targets.size) "" else "$ok/${targets.size} liste güncellendi"
            ok
        }
    }

    /** Bir listeyi açar/kapatır; yalnızca diskte olmayan liste indirilir. */
    fun setListEnabled(id: String, on: Boolean) {
        Prefs.update { it.copy(enabledLists = if (on) it.enabledLists + id else it.enabledLists - id) }
        scope.launch { if (on && !File(filterDir(), "$id.txt").exists()) updateLists() else reload() }
    }

    fun updateListsAsync() {
        scope.launch { updateLists() }
    }

    private fun download(url: String, dest: File) {
        var u = URL(url)
        var redirects = 0
        while (true) {
            val c = u.openConnection() as HttpURLConnection
            c.connectTimeout = 20_000
            c.readTimeout = 60_000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", "BrowseView/1.0 (Android)")
            val code = c.responseCode
            if (code in 300..399 && redirects < 5) {
                val loc = c.getHeaderField("Location") ?: throw IllegalStateException("redirect")
                u = URL(u, loc)
                redirects++
                c.disconnect()
                continue
            }
            if (code != 200) {
                c.disconnect()
                throw IllegalStateException("HTTP $code")
            }
            val tmp = File(dest.parentFile, dest.name + ".tmp")
            c.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            c.disconnect()
            if (tmp.length() < 100) {
                tmp.delete()
                throw IllegalStateException("empty list")
            }
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            return
        }
    }
}
