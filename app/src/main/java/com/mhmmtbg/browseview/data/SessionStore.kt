package com.mhmmtbg.browseview.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

data class SavedTab(val url: String, val title: String)
data class SavedSession(val tabs: List<SavedTab>, val current: Int)

/** Açık sekmeleri saklar: sistem uygulamayı bellekten attığında (TV'de sık olur) hiçbir şey kaybolmaz. */
object SessionStore {
    private val io = Executors.newSingleThreadExecutor()
    private fun file(ctx: Context) = File(ctx.filesDir, "session.json")

    fun save(ctx: Context, s: SavedSession) {
        val f = file(ctx.applicationContext)
        io.execute {
            try {
                val a = JSONArray()
                s.tabs.forEach { a.put(JSONObject().put("u", it.url).put("t", it.title)) }
                val tmp = File(f.path + ".tmp")
                tmp.writeText(JSONObject().put("tabs", a).put("cur", s.current).toString())
                tmp.renameTo(f)
            } catch (_: Exception) {
            }
        }
    }

    fun load(ctx: Context): SavedSession? = try {
        val o = JSONObject(file(ctx).readText())
        val a = o.getJSONArray("tabs")
        SavedSession((0 until a.length()).map { SavedTab(a.getJSONObject(it).getString("u"), a.getJSONObject(it).optString("t")) }, o.optInt("cur", -1))
    } catch (_: Exception) {
        null
    }

    fun clear(ctx: Context) {
        val f = file(ctx.applicationContext)
        io.execute { f.delete() }
    }
}
