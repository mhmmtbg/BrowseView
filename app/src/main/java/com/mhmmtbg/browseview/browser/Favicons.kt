package com.mhmmtbg.browseview.browser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Bir sitenin simgesi ve simgeden türetilen kart rengi. */
class SiteLook(val icon: ImageBitmap?, val color: Int)

/** Site simgeleri: diskte PNG, bellekte küçük bir önbellek. */
object Favicons {
    private const val MAX = 144
    private val io = Executors.newSingleThreadExecutor()
    private val cache = LruCache<String, SiteLook>(64)

    /** Yeni simge kaydedildikçe artar; arayüz bunu izleyip kendini tazeler. */
    var version by mutableIntStateOf(0)
        private set

    private fun key(host: String) = host.lowercase().removePrefix("www.")
    private fun file(ctx: Context, host: String): File =
        File(File(ctx.filesDir, "favicons").apply { mkdirs() }, key(host) + ".png")

    fun cached(host: String): SiteLook? = cache.get(key(host))

    /** Diskten okur (IO iş parçacığında çağırın). */
    fun load(ctx: Context, host: String): SiteLook {
        val k = key(host)
        cache.get(k)?.let { return it }
        val bmp = runCatching { file(ctx, k).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) } }.getOrNull()
        val color = bmp?.let { b ->
            val px = IntArray(b.width * b.height)
            b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
            TileColors.dominant(px)?.let { TileColors.tone(it) }
        } ?: TileColors.fallback(k)
        return SiteLook(bmp?.asImageBitmap(), color).also { cache.put(k, it) }
    }

    /** Yalnızca elimizdekinden büyükse kaydeder (küçük favicon, büyük dokunma simgesinin üstüne yazmasın). */
    fun save(ctx: Context, host: String, bmp: Bitmap) {
        val app = ctx.applicationContext
        val copy = runCatching { bmp.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() ?: return
        io.execute { store(app, host, copy) }
    }

    /** Sitenin yüksek çözünürlüklü "apple-touch-icon" simgesini indirir. */
    fun fetchTouchIcon(ctx: Context, host: String, url: String) {
        if (!url.startsWith("http")) return
        val app = ctx.applicationContext
        io.execute {
            try {
                if ((cachedSize(app, host) ?: 0) >= 96) return@execute
                val c = URL(url).openConnection() as HttpURLConnection
                c.connectTimeout = 8000
                c.readTimeout = 8000
                try {
                    if (c.responseCode == 200 && c.contentLength < 600_000) {
                        val bytes = c.inputStream.use { it.readBytes() }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { store(app, host, it) }
                    }
                } finally {
                    c.disconnect()
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun cachedSize(ctx: Context, host: String): Int? {
        val f = file(ctx, host)
        if (!f.exists()) return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        return o.outWidth.takeIf { it > 0 }
    }

    private fun store(ctx: Context, host: String, src: Bitmap) {
        try {
            if ((cachedSize(ctx, host) ?: 0) >= minOf(src.width, MAX)) return
            val b = if (src.width > MAX) Bitmap.createScaledBitmap(src, MAX, MAX * src.height / src.width, true) else src
            file(ctx, host).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            cache.remove(key(host))
            android.os.Handler(android.os.Looper.getMainLooper()).post { version++ }
        } catch (_: Exception) {
        }
    }
}
