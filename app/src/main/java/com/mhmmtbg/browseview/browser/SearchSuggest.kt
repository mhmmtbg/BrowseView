package com.mhmmtbg.browseview.browser

import com.mhmmtbg.browseview.data.SearchEngine
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Seçili arama motorundan yazarken öneri alır: kumandayla yazmayı kısaltır. */
object SearchSuggest {
    fun fetch(engine: SearchEngine, query: String): List<String> {
        val q = URLEncoder.encode(query, "UTF-8")
        val url = when (engine) {
            SearchEngine.GOOGLE -> "https://suggestqueries.google.com/complete/search?client=firefox&ie=utf-8&oe=utf-8&hl=tr&q=$q"
            SearchEngine.DUCKDUCKGO -> "https://duckduckgo.com/ac/?type=list&q=$q"
            SearchEngine.BING -> "https://api.bing.com/osjson.aspx?query=$q"
            SearchEngine.YANDEX -> "https://suggest.yandex.com.tr/suggest-ff.cgi?part=$q"
        }
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 3000
        c.readTimeout = 3000
        return try {
            if (c.responseCode != 200) emptyList() else parse(c.inputStream.use { String(it.readBytes(), Charsets.UTF_8) })
        } finally {
            c.disconnect()
        }
    }

    /** Ortak biçim: ["sorgu", ["öneri 1", "öneri 2", …]] */
    fun parse(json: String): List<String> {
        val arr = JSONArray(json).optJSONArray(1) ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }.take(6)
    }
}
