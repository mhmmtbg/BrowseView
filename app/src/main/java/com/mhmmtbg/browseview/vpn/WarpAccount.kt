package com.mhmmtbg.browseview.vpn

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Bu cihazın WARP kaydı. Yalnızca uygulamanın özel alanında saklanır. */
data class WarpAccount(
    val privateKey: String,
    val peerKey: String,
    val v4: String,
    val v6: String,
    val host: String,
    val ports: List<Int>,
    val createdAt: Long,
) {
    fun toJson(): String = JSONObject()
        .put("privateKey", privateKey).put("peerKey", peerKey).put("v4", v4).put("v6", v6)
        .put("host", host).put("ports", ports.joinToString(",")).put("createdAt", createdAt).toString()

    companion object {
        private const val REG = "https://api.cloudflareclient.com/v0a2158/reg"
        private val PORTS = listOf(2408, 500, 4500, 1701)

        fun fromJson(s: String): WarpAccount {
            val o = JSONObject(s)
            return WarpAccount(
                o.getString("privateKey"), o.getString("peerKey"), o.getString("v4"), o.optString("v6"), o.getString("host"),
                o.getString("ports").split(",").map { it.toInt() }, o.optLong("createdAt"),
            )
        }

        /** Cloudflare'ın kayıt yanıtını okur. */
        fun parse(body: String, privateKey: String, now: Long): WarpAccount {
            val o = JSONObject(body)
            val c = (o.optJSONObject("result") ?: o).getJSONObject("config")
            val peer = c.getJSONArray("peers").getJSONObject(0)
            val ep = peer.getJSONObject("endpoint")
            val addr = c.getJSONObject("interface").getJSONObject("addresses")
            // Sayısal adres tercih edilir: alan adı sağlayıcı tarafından engellenmiş olabilir
            val host = ep.optString("v4").substringBefore(':').ifEmpty { ep.getString("host").substringBefore(':') }
            val given = ep.optJSONArray("ports")?.let { a -> (0 until a.length()).map { a.getInt(it) } } ?: emptyList()
            return WarpAccount(
                privateKey, peer.getString("public_key"), addr.getString("v4").substringBefore('/'), addr.optString("v6").substringBefore('/'),
                host, (PORTS.filter { it in given } + given + PORTS).distinct(), now,
            )
        }

        /** Hesap açmadan cihaz kaydı. Yalnızca rastgele üretilen açık anahtar gönderilir. */
        fun register(publicKey: String, privateKey: String, userAgent: String): WarpAccount {
            val now = System.currentTimeMillis()
            val tos = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(now))
            val req = JSONObject().put("key", publicKey).put("install_id", "").put("fcm_token", "").put("tos", tos)
                .put("model", "BrowseView").put("type", "Android").put("locale", "tr_TR").toString()
            val con = URL(REG).openConnection() as HttpURLConnection
            try {
                con.connectTimeout = 12_000
                con.readTimeout = 12_000
                con.requestMethod = "POST"
                con.doOutput = true
                con.setRequestProperty("Content-Type", "application/json")
                con.setRequestProperty("User-Agent", userAgent)
                con.outputStream.use { it.write(req.toByteArray()) }
                val code = con.responseCode
                if (code == 429) throw VpnProblem("Cloudflare şu an yeni kayıt almıyor. Birkaç dakika sonra yeniden deneyin.")
                if (code !in 200..299) throw VpnProblem("Cloudflare kaydı kabul etmedi (kod $code). WARP'ın kayıt yöntemi değişmiş olabilir; kendi WireGuard dosyanızı kullanabilirsiniz.")
                return parse(con.inputStream.bufferedReader().use { it.readText() }, privateKey, now)
            } catch (e: IOException) {
                throw VpnProblem("Cloudflare'a ulaşılamadı. İnternetiniz çalışıyorsa sağlayıcınız WARP'ı engelliyor olabilir; kendi WireGuard dosyanızı deneyin.")
            } catch (e: org.json.JSONException) {
                throw VpnProblem("Cloudflare'ın yanıtı anlaşılamadı. Kendi WireGuard dosyanızı kullanabilirsiniz.")
            } finally {
                con.disconnect()
            }
        }
    }
}
