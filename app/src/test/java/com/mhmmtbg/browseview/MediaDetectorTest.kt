package com.mhmmtbg.browseview

import com.mhmmtbg.browseview.video.MediaDetector
import com.mhmmtbg.browseview.video.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaDetectorTest {
    @Test fun classifiesByExtension() {
        assertEquals(MediaKind.HLS, MediaDetector.classify("https://cdn.x.com/v/master.m3u8?token=1"))
        assertEquals(MediaKind.DASH, MediaDetector.classify("https://cdn.x.com/v/manifest.mpd"))
        assertEquals(MediaKind.PROGRESSIVE, MediaDetector.classify("https://cdn.x.com/movie.mp4"))
        assertEquals(MediaKind.HLS, MediaDetector.classify("https://p.x.com/proxy.php?url=https%3A%2F%2Fa.com%2Fi.m3u8"))
        assertNull(MediaDetector.classify("https://cdn.x.com/seg-12.ts"))
        assertNull(MediaDetector.classify("https://cdn.x.com/v/seg-12.mp4"))
        assertNull(MediaDetector.classify("https://cdn.x.com/v/init.mp4"))
        assertNull(MediaDetector.classify("https://cdn.x.com/page.html"))
    }

    @Test fun classifiesByMime() {
        assertEquals(MediaKind.HLS, MediaDetector.classify("https://a.com/x", "application/vnd.apple.mpegurl"))
        assertEquals(MediaKind.DASH, MediaDetector.classify("https://a.com/x", "application/dash+xml"))
        assertEquals(MediaKind.PROGRESSIVE, MediaDetector.classify("https://a.com/x", "video/mp4; codecs=avc1"))
        assertNull(MediaDetector.classify("https://a.com/x", "video/mp2t"))
    }

    @Test fun detectsAds() {
        assertTrue(MediaDetector.isLikelyAd("https://imasdk.googleapis.com/x.mp4"))
        assertTrue(MediaDetector.isLikelyAd("https://cdn.com/preroll/1.mp4"))
        assertTrue(MediaDetector.isLikelyAd("https://cdn.com/v.mp4", 12.0))
        assertFalse(MediaDetector.isLikelyAd("https://cdn.com/movie.mp4", 5400.0))
    }

    @Test fun origin() {
        assertEquals("https://a.com", MediaDetector.originOf("https://a.com/b/c?d"))
        assertEquals("https://a.com:8443", MediaDetector.originOf("https://a.com:8443"))
    }

    @Test fun extensionlessPlaylists() {
        assertTrue(MediaDetector.maybePlaylist("https://cdn.x.com/hls/abc123?token=9"))
        assertTrue(MediaDetector.maybePlaylist("https://x.com/api/source/77"))
        assertFalse(MediaDetector.maybePlaylist("https://x.com/hls/player.js"))
        assertFalse(MediaDetector.maybePlaylist("https://x.com/api/user"))
        assertEquals(MediaKind.HLS, MediaDetector.sniffContent("\uFEFF#EXTM3U\n#EXT-X-VERSION:3"))
        assertEquals(MediaKind.DASH, MediaDetector.sniffContent("<?xml version=\"1.0\"?><MPD xmlns=..."))
        assertNull(MediaDetector.sniffContent("{\"ok\":true}"))
    }
}
