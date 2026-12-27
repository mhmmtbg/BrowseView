package com.mhmmtbg.browseview

import com.mhmmtbg.browseview.adblock.FilterEngine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FastListTest {
    private val e = FilterEngine().apply { addList(File("src/main/assets/filters/fast.txt").readText()) }
    private fun b(u: String, page: String = "www.film.com") = e.shouldBlock(u, page)

    @Test fun blocksDeadWeight() {
        listOf(
            "https://www.googletagmanager.com/gtag/js?id=G-1", "https://mc.yandex.ru/metrika/tag.js", "https://www.clarity.ms/tag/x",
            "https://connect.facebook.net/en_US/fbevents.js", "https://www.facebook.com/tr/?id=1", "https://www.facebook.com/tr?id=1",
            "https://cdn.onesignal.com/sdks/OneSignalSDK.js", "https://fonts.googleapis.com/css2?family=Inter:wght@400", "https://fonts.googleapis.com/css?family=Roboto",
        ).forEach { assertTrue(it, b(it)) }
    }

    @Test fun keepsNeeded() {
        listOf(
            "https://www.googletagmanager.com/gtm.js?id=GTM-1", "https://fonts.googleapis.com/css2?family=Material+Symbols+Outlined",
            "https://fonts.googleapis.com/icon?family=Material+Icons", "https://fonts.gstatic.com/s/materialicons/v1/a.woff2",
            "https://connect.facebook.net/tr_TR/sdk.js", "https://www.facebook.com/plugins/video.php", "https://cdn.film.com/app.js",
            "https://www.google.com/recaptcha/api.js", "https://challenges.cloudflare.com/turnstile/v0/api.js", "https://cdn.jwplayer.com/libraries/x.js",
        ).forEach { assertFalse(it, b(it)) }
        assertFalse(b("https://app.mixpanel.com/x.js", "mixpanel.com"))
    }
}
