package com.mhmmtbg.browseview

import android.app.Application
import com.mhmmtbg.browseview.adblock.AdBlocker
import com.mhmmtbg.browseview.data.BrowserDb
import com.mhmmtbg.browseview.data.Prefs
import com.mhmmtbg.browseview.vpn.Vpn

class BrowseApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        Prefs.init(this)
        BrowserDb.init(this)
        AdBlocker.init(this)
        Vpn.init(this)
    }
}
