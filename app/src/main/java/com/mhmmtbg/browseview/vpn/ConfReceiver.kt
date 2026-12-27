package com.mhmmtbg.browseview.vpn

import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import kotlin.concurrent.thread

/**
 * TV'ye uzun bir WireGuard dosyası yazılamaz. Bu ekran açıkken TV, aynı ağdaki telefonun
 * tarayıcısına küçük bir sayfa sunar; dosya oradan, TV'de görünen kodla gönderilir.
 * [onText] hata iletisi ya da başarılıysa null döndürür.
 */
class ConfReceiver(private val onText: (String) -> String?) {
    @Volatile private var server: ServerSocket? = null
    val code: String = String.format(java.util.Locale.ROOT, "%06d", SecureRandom().nextInt(1_000_000))
    val port: Int get() = server?.localPort ?: 0
    private var wrong = 0

    fun start(): Boolean = try {
        val s = ServerSocket(0)
        server = s
        thread(isDaemon = true, name = "conf-al") {
            while (!s.isClosed) {
                val c = try { s.accept() } catch (_: Exception) { break }
                try { c.use { handle(it) } } catch (_: Exception) { }
            }
        }
        true
    } catch (_: Exception) {
        false
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
    }

    private fun handle(c: Socket) {
        c.soTimeout = 6_000
        val input = c.getInputStream().buffered()
        val request = line(input) ?: return
        var length = 0
        for (i in 0 until 60) {
            val h = line(input) ?: return
            if (h.isEmpty()) break
            if (h.startsWith("Content-Length:", true)) length = h.substringAfter(':').trim().toIntOrNull() ?: 0
        }
        var done = false
        val body = when {
            request.startsWith("GET / ") -> page("")
            request.startsWith("POST / ") -> {
                if (length !in 1..MAX) page("Dosya çok büyük ya da boş.")
                else {
                    val buf = ByteArray(length)
                    var n = 0
                    while (n < length) { val r = input.read(buf, n, length - n); if (r < 0) return; n += r }
                    val form = String(buf, Charsets.UTF_8).split('&').associate {
                        URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
                    }
                    if (form["kod"]?.trim() != code) {
                        if (++wrong >= 5) { done = true; page("Çok fazla yanlış kod girildi. TV'deki ekranı kapatıp yeniden açın.") }
                        else page("Kod yanlış. TV ekranındaki 6 haneli kodu girin.")
                    } else {
                        val err = onText(form["metin"].orEmpty())
                        if (err == null) { done = true; DONE } else page(err)
                    }
                }
            }
            else -> null
        }
        val bytes = (body ?: "").toByteArray()
        val head = "HTTP/1.1 ${if (body == null) "404 Not Found" else "200 OK"}\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
        c.getOutputStream().apply { write(head.toByteArray()); write(bytes); flush() }
        if (done) stop()
    }

    private fun line(i: InputStream): String? {
        val sb = StringBuilder()
        while (sb.length < 8_192) {
            val b = i.read()
            if (b < 0) return null
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(b.toChar())
        }
        return null
    }

    companion object {
        private const val MAX = 64 * 1024

        /** Cihazın ev ağındaki adresi. */
        fun localAddress(): String? = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback && !it.isPointToPoint }
                .sortedBy { if (it.name.startsWith("eth") || it.name.startsWith("wlan")) 0 else 1 }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
        }.getOrNull()

        private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;")
        private const val HEAD = "<!doctype html><html lang=tr><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'><title>BrowseView VPN</title>" +
            "<style>body{font:17px/1.5 system-ui;margin:0;padding:24px;background:#000;color:#eff4f3;max-width:560px}h1{font-size:24px}label{display:block;margin:18px 0 6px}" +
            "input,textarea{box-sizing:border-box;width:100%;font:16px monospace;padding:12px;background:#161b1a;color:#eff4f3;border:1px solid #2c3533;border-radius:10px}" +
            "button{margin-top:20px;width:100%;padding:14px;font:600 17px system-ui;border:0;border-radius:24px;background:#2cc3b4;color:#00201d}.h{color:#ff7a70}</style>"
        private const val DONE = "$HEAD<h1>Dosya TV'ye ulaştı</h1><p>TV'de Bağlan'a basabilirsiniz. Bu sayfayı kapatın.</p>"
        private fun page(err: String) = HEAD + "<h1>TV'ye WireGuard dosyası gönder</h1>" + (if (err.isEmpty()) "" else "<p class=h>${esc(err)}</p>") +
            "<form method=post action=/><label>Dosya seçin</label><input type=file id=f><label>ya da metni yapıştırın</label><textarea name=metin id=m rows=9 required></textarea>" +
            "<label>TV'deki kod</label><input name=kod inputmode=numeric maxlength=6 autocomplete=off required><button>Gönder</button></form>" +
            "<script>f.onchange=function(){var r=new FileReader();r.onload=function(){m.value=r.result};r.readAsText(f.files[0])}</script>"
    }
}
