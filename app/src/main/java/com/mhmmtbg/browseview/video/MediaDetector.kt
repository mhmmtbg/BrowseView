package com.mhmmtbg.browseview.video

enum class MediaKind(val label: String) {
    HLS("HLS"),
    DASH("DASH"),
    PROGRESSIVE("Video"),
}

/** Sayfada yakalanan bir medya akışı ve dahili oynatıcıya aktarılacak bağlamı. */
data class MediaCandidate(
    val url: String,
    val kind: MediaKind,
    val pageUrl: String,
    val pageTitle: String,
    val referer: String?,
    val origin: String?,
    val durationSec: Double = 0.0,
    val fromNetwork: Boolean = true,
) {
    val label: String
        get() {
            val name = url.substringBefore('?').substringAfterLast('/').take(48)
            return if (name.isBlank()) kind.label else name
        }
}

/** URL / MIME tipine göre video akışı tespiti ve reklam videosu ayıklama (saf mantık). */
object MediaDetector {

    private val PROGRESSIVE_EXT = listOf(".mp4", ".m4v", ".webm", ".mkv", ".mov")

    fun classify(url: String, contentType: String? = null): MediaKind? {
        val ct = contentType?.lowercase()?.substringBefore(';')?.trim()
        if (ct != null) {
            when {
                ct == "application/vnd.apple.mpegurl" || ct == "application/x-mpegurl" || ct == "audio/mpegurl" -> return MediaKind.HLS
                ct == "application/dash+xml" -> return MediaKind.DASH
                ct.startsWith("video/") && ct != "video/mp2t" && ct != "video/iso.segment" -> return MediaKind.PROGRESSIVE
            }
        }
        val lower = url.lowercase()
        if (!lower.startsWith("http")) return null
        val path = lower.substringBefore('#').substringBefore('?')
        if (path.endsWith(".m3u8") || path.endsWith(".m3u")) return MediaKind.HLS
        if (path.endsWith(".mpd")) return MediaKind.DASH
        if (PROGRESSIVE_EXT.any { path.endsWith(it) }) {
            // Parçalı DASH/CMAF segmentlerini (ör. .../seg-12.mp4, init.mp4) ayıkla
            if (isSegmentLike(path)) return null
            return MediaKind.PROGRESSIVE
        }
        // Sorgu dizesinde gizlenmiş akışlar: proxy.php?url=...m3u8
        if (lower.contains(".m3u8")) return MediaKind.HLS
        if (lower.contains(".mpd?") || lower.contains(".mpd&")) return MediaKind.DASH
        return null
    }

    private val SEGMENT_RE = Regex("""(^|[/_\-.])(seg|segment|chunk|frag|fragment|init)[\-_]?\d*\.(mp4|m4v|webm)$""")
    private val RANGE_SEGMENT_RE = Regex("""/(range|bytes)/\d+-\d+""")

    fun isSegmentLike(path: String): Boolean {
        val name = path.substringAfterLast('/')
        return SEGMENT_RE.containsMatchIn(name) || RANGE_SEGMENT_RE.containsMatchIn(path)
    }

    private val AD_MARKERS = listOf(
        "doubleclick.net", "googlesyndication", "imasdk.googleapis", "googleads", "/vast", "vast.xml",
        "vast=", "/vpaid", "adserver", "/ads/", "/ad/", "preroll", "pre-roll", "midroll", "adsystem",
        "advert", "/reklam", "adform", "spotxchange", "springserve", "/videoad", "ad_tag", "adtag",
    )

    fun isLikelyAd(url: String, durationSec: Double = 0.0): Boolean {
        val lower = url.lowercase()
        if (AD_MARKERS.any { lower.contains(it) }) return true
        // Süresi biliniyor ve çok kısa ise (ilerleme gösterilen reklam, önizleme) ana video sayılmaz
        if (durationSec > 0.0 && durationSec < 20.0) return true
        return false
    }

    /** HLS ana listesi gibi görünen URL'ler öne alınır (master/index/playlist). */
    fun priority(c: MediaCandidate): Int {
        val l = c.url.lowercase()
        var p = when (c.kind) {
            MediaKind.HLS -> 30
            MediaKind.DASH -> 30
            MediaKind.PROGRESSIVE -> 20
        }
        if (l.contains("master") || l.contains("playlist") || l.contains("index.m3u8") || l.contains("manifest")) p += 10
        if (!c.fromNetwork) p += 5
        if (c.durationSec > 60) p += 5
        return p
    }

    fun mimeFor(kind: MediaKind): String? = when (kind) {
        MediaKind.HLS -> "application/x-mpegURL"
        MediaKind.DASH -> "application/dash+xml"
        MediaKind.PROGRESSIVE -> null
    }

    fun originOf(url: String?): String? {
        if (url == null) return null
        val i = url.indexOf("://")
        if (i < 0) return null
        val end = url.indexOf('/', i + 3).let { if (it < 0) url.length else it }
        return url.substring(0, end)
    }
}
