package com.mhmmtbg.browseview.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class HistoryEntry(val url: String, val title: String, val time: Long)
data class Bookmark(val id: Long, val url: String, val title: String, val folder: String, val position: Int)
/** Yarım kalan video: sayfa adresi anahtardır (akış adresleri kısa sürede geçersizleşir). */
data class Playback(val page: String, val title: String, val pos: Long, val dur: Long)
data class SpeedDial(val id: Long, val url: String, val title: String, val position: Int)

/**
 * Yerel SQLite veritabanı: geçmiş, yer imleri ve hızlı erişim kartları.
 * Tüm yazmalar IO iş parçacığında yapılır; arayüz StateFlow'ları izler.
 */
object BrowserDb {
    private lateinit var helper: Helper
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _history = MutableStateFlow<List<HistoryEntry>>(emptyList())
    private val _bookmarks = MutableStateFlow<List<Bookmark>>(emptyList())
    private val _speedDial = MutableStateFlow<List<SpeedDial>>(emptyList())
    private val _playback = MutableStateFlow<List<Playback>>(emptyList())
    val playback: StateFlow<List<Playback>> get() = _playback
    val history: StateFlow<List<HistoryEntry>> get() = _history
    val bookmarks: StateFlow<List<Bookmark>> get() = _bookmarks
    val speedDial: StateFlow<List<SpeedDial>> get() = _speedDial

    fun init(ctx: Context) {
        helper = Helper(ctx.applicationContext)
        io.launch {
            refreshHistory()
            refreshBookmarks()
            refreshSpeedDial()
            refreshPlayback()
        }
    }

    // ---------- İzlemeye devam et ----------
    /** Çok kısa videolar ve bitmek üzere olanlar listede tutulmaz. */
    fun savePlayback(page: String, title: String, pos: Long, dur: Long) {
        if (!page.startsWith("http") || dur < 4 * 60_000L) return
        io.launch {
            val db = helper.writableDatabase
            if (pos < 20_000L) return@launch
            if (pos > dur * 0.95 || dur - pos < 45_000L) {
                db.delete("playback", "page = ?", arrayOf(page))
            } else {
                db.insertWithOnConflict("playback", null, ContentValues().apply {
                    put("page", page)
                    put("title", title)
                    put("pos", pos)
                    put("dur", dur)
                    put("time", System.currentTimeMillis())
                }, SQLiteDatabase.CONFLICT_REPLACE)
                db.execSQL("DELETE FROM playback WHERE page NOT IN (SELECT page FROM playback ORDER BY time DESC LIMIT 60)")
            }
            refreshPlayback()
        }
    }

    /** Kayıtlı konum (IO'da çağırın). */
    fun playbackPos(page: String): Long =
        helper.readableDatabase.rawQuery("SELECT pos FROM playback WHERE page = ?", arrayOf(page)).use { if (it.moveToFirst()) it.getLong(0) else 0L }

    fun removePlayback(page: String) {
        io.launch {
            helper.writableDatabase.delete("playback", "page = ?", arrayOf(page))
            refreshPlayback()
        }
    }

    private fun refreshPlayback() {
        val list = ArrayList<Playback>()
        helper.readableDatabase.rawQuery("SELECT page, title, pos, dur FROM playback ORDER BY time DESC LIMIT 12", null).use { c ->
            while (c.moveToNext()) list.add(Playback(c.getString(0), c.getString(1) ?: "", c.getLong(2), c.getLong(3)))
        }
        _playback.value = list
    }

    // ---------- Geçmiş ----------
    /** Geçmiş ekranı için arama (IO'da çağırın). */
    fun searchHistory(query: String, limit: Int = 300): List<HistoryEntry> {
        val q = "%" + query.replace("%", "").replace("_", "") + "%"
        val out = ArrayList<HistoryEntry>()
        helper.readableDatabase.rawQuery(
            "SELECT url, title, MAX(time) t FROM history WHERE url LIKE ? OR title LIKE ? GROUP BY url ORDER BY t DESC LIMIT ?",
            arrayOf(q, q, limit.toString()),
        ).use { c -> while (c.moveToNext()) out.add(HistoryEntry(c.getString(0), c.getString(1) ?: "", c.getLong(2))) }
        return out
    }

    fun removeHistory(url: String) {
        io.launch {
            helper.writableDatabase.delete("history", "url = ?", arrayOf(url))
            refreshHistory()
        }
    }

    fun addHistory(url: String, title: String) {
        if (url.isBlank() || url.startsWith("about:") || url.startsWith("data:")) return
        io.launch {
            val db = helper.writableDatabase
            db.insert("history", null, ContentValues().apply {
                put("url", url)
                put("title", title)
                put("time", System.currentTimeMillis())
            })
            db.execSQL("DELETE FROM history WHERE id NOT IN (SELECT id FROM history ORDER BY id DESC LIMIT 5000)")
            refreshHistory()
        }
    }

    fun clearHistory() {
        io.launch {
            helper.writableDatabase.delete("history", null, null)
            helper.writableDatabase.delete("playback", null, null)
            refreshHistory()
            refreshPlayback()
        }
    }

    /** Adres çubuğu önerileri için geçmiş + yer imi araması (IO'da çağırın). */
    fun suggest(query: String, limit: Int = 8): List<HistoryEntry> {
        val q = "%" + query.replace("%", "").replace("_", "") + "%"
        val out = ArrayList<HistoryEntry>()
        val seen = HashSet<String>()
        helper.readableDatabase.rawQuery(
            "SELECT url, title FROM bookmarks WHERE url LIKE ? OR title LIKE ? LIMIT ?",
            arrayOf(q, q, limit.toString()),
        ).use { c ->
            while (c.moveToNext()) if (seen.add(c.getString(0))) out.add(HistoryEntry(c.getString(0), c.getString(1) ?: "", 0))
        }
        helper.readableDatabase.rawQuery(
            "SELECT url, title, MAX(time) t, COUNT(*) n FROM history WHERE url LIKE ? OR title LIKE ? GROUP BY url ORDER BY n DESC, t DESC LIMIT ?",
            arrayOf(q, q, limit.toString()),
        ).use { c ->
            while (c.moveToNext()) if (seen.add(c.getString(0))) out.add(HistoryEntry(c.getString(0), c.getString(1) ?: "", c.getLong(2)))
        }
        return out.take(limit)
    }

    private fun refreshHistory() {
        val list = ArrayList<HistoryEntry>()
        helper.readableDatabase.rawQuery(
            "SELECT url, title, MAX(time) t FROM history GROUP BY url ORDER BY t DESC LIMIT 30",
            null,
        ).use { c ->
            while (c.moveToNext()) list.add(HistoryEntry(c.getString(0), c.getString(1) ?: "", c.getLong(2)))
        }
        _history.value = list
    }

    // ---------- Yer imleri ----------
    fun isBookmarked(url: String): Boolean = _bookmarks.value.any { it.url == url }

    fun toggleBookmark(url: String, title: String) {
        if (url.isBlank()) return
        io.launch {
            val db = helper.writableDatabase
            val n = db.delete("bookmarks", "url = ?", arrayOf(url))
            if (n == 0) {
                val pos = _bookmarks.value.size
                db.insert("bookmarks", null, ContentValues().apply {
                    put("url", url)
                    put("title", title.ifBlank { url })
                    put("folder", "")
                    put("position", pos)
                })
            }
            refreshBookmarks()
        }
    }

    fun removeBookmark(id: Long) {
        io.launch {
            helper.writableDatabase.delete("bookmarks", "id = ?", arrayOf(id.toString()))
            refreshBookmarks()
        }
    }

    private fun refreshBookmarks() {
        val list = ArrayList<Bookmark>()
        helper.readableDatabase.rawQuery(
            "SELECT id, url, title, folder, position FROM bookmarks ORDER BY position, id",
            null,
        ).use { c ->
            while (c.moveToNext()) list.add(Bookmark(c.getLong(0), c.getString(1), c.getString(2) ?: "", c.getString(3) ?: "", c.getInt(4)))
        }
        _bookmarks.value = list
    }

    // ---------- Hızlı erişim ----------
    fun saveSpeedDial(id: Long?, url: String, title: String) {
        io.launch {
            val db = helper.writableDatabase
            val v = ContentValues().apply {
                put("url", url)
                put("title", title.ifBlank { url })
            }
            if (id == null) {
                v.put("position", (_speedDial.value.maxOfOrNull { it.position } ?: 0) + 1)
                db.insert("speeddial", null, v)
            } else {
                db.update("speeddial", v, "id = ?", arrayOf(id.toString()))
            }
            refreshSpeedDial()
        }
    }

    fun deleteSpeedDial(id: Long) {
        io.launch {
            helper.writableDatabase.delete("speeddial", "id = ?", arrayOf(id.toString()))
            refreshSpeedDial()
        }
    }

    /** Kartı listede [delta] kadar kaydırır (-1 sola, +1 sağa). */
    fun moveSpeedDial(id: Long, delta: Int) {
        io.launch {
            val list = _speedDial.value.toMutableList()
            val i = list.indexOfFirst { it.id == id }
            val j = i + delta
            if (i < 0 || j !in list.indices) return@launch
            val item = list.removeAt(i)
            list.add(j, item)
            val db = helper.writableDatabase
            db.beginTransaction()
            try {
                list.forEachIndexed { idx, sd ->
                    db.update("speeddial", ContentValues().apply { put("position", idx) }, "id = ?", arrayOf(sd.id.toString()))
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            refreshSpeedDial()
        }
    }

    private fun refreshSpeedDial() {
        val list = ArrayList<SpeedDial>()
        helper.readableDatabase.rawQuery("SELECT id, url, title, position FROM speeddial ORDER BY position, id", null).use { c ->
            while (c.moveToNext()) list.add(SpeedDial(c.getLong(0), c.getString(1), c.getString(2) ?: "", c.getInt(3)))
        }
        _speedDial.value = list
    }

    private class Helper(ctx: Context) : SQLiteOpenHelper(ctx, "browseview.db", null, 2) {
        private fun createPlayback(db: SQLiteDatabase) =
            db.execSQL("CREATE TABLE IF NOT EXISTS playback (page TEXT PRIMARY KEY, title TEXT, pos INTEGER NOT NULL, dur INTEGER NOT NULL, time INTEGER NOT NULL)")

        override fun onCreate(db: SQLiteDatabase) {
            createPlayback(db)
            db.execSQL("CREATE TABLE history (id INTEGER PRIMARY KEY AUTOINCREMENT, url TEXT NOT NULL, title TEXT, time INTEGER NOT NULL)")
            db.execSQL("CREATE INDEX idx_history_url ON history(url)")
            db.execSQL("CREATE TABLE bookmarks (id INTEGER PRIMARY KEY AUTOINCREMENT, url TEXT NOT NULL, title TEXT, folder TEXT, position INTEGER NOT NULL DEFAULT 0)")
            db.execSQL("CREATE TABLE speeddial (id INTEGER PRIMARY KEY AUTOINCREMENT, url TEXT NOT NULL, title TEXT, position INTEGER NOT NULL DEFAULT 0)")
            val defaults = listOf(
                "Google" to "https://www.google.com",
                "YouTube" to "https://www.youtube.com",
                "Vikipedi" to "https://tr.wikipedia.org",
                "TRT İzle" to "https://www.trtizle.com",
                "Vimeo" to "https://vimeo.com",
                "Dailymotion" to "https://www.dailymotion.com",
                "Twitch" to "https://www.twitch.tv",
                "DuckDuckGo" to "https://duckduckgo.com",
            )
            defaults.forEachIndexed { i, (t, u) ->
                db.insert("speeddial", null, ContentValues().apply {
                    put("url", u)
                    put("title", t)
                    put("position", i)
                })
            }
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion < 2) createPlayback(db)
        }
    }
}
