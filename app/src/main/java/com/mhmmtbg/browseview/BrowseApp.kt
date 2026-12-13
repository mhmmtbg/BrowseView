package com.mhmmtbg.browseview

import android.app.Application
import com.mhmmtbg.browseview.adblock.AdBlocker
import com.mhmmtbg.browseview.adblock.FilterUpdateWorker
import com.mhmmtbg.browseview.data.BrowserDb
import com.mhmmtbg.browseview.data.Prefs

class BrowseApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        Prefs.init(this)
        BrowserDb.init(this)
        AdBlocker.init(this)
        try {
            FilterUpdateWorker.schedule(this)
        } catch (_: Exception) {
        }
    }
}
