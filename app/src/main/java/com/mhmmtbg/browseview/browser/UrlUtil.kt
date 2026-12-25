package com.mhmmtbg.browseview.browser

import java.net.URLEncoder

object UrlUtil {
    private val DOMAIN_RE = Regex("^([\\p{L}\\p{N}-]+\\.)+[\\p{L}]{2,}(:\\d+)?([/?#].*)?$")
    private val IP_RE = Regex("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?([/?#].*)?$")
    private val LOCAL_RE = Regex("^localhost(:\\d+)?([/?#].*)?$")

    /** Adres çubuğu girdisini URL'ye ya da arama sorgusuna çevirir. */
    fun toUrl(input: String, searchTemplate: String): String {
        val t = input.trim()
        if (t.isEmpty()) return ""
        if (t.contains(' ')) return search(t, searchTemplate)
        val lower = t.lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("about:") ||
            lower.startsWith("file:") || lower.startsWith("data:")
        ) return t
        if (DOMAIN_RE.matches(t) || IP_RE.matches(t) || LOCAL_RE.matches(lower)) {
            return if (IP_RE.matches(t) || LOCAL_RE.matches(lower)) "http://$t" else "https://$t"
        }
        return search(t, searchTemplate)
    }

    /** Girdi arama değil de adres gibi mi görünüyor? */
    fun looksLikeAddress(input: String): Boolean {
        val t = input.trim()
        return t.startsWith("http://") || t.startsWith("https://") || (!t.contains(' ') && (DOMAIN_RE.matches(t) || IP_RE.matches(t)))
    }

    fun search(q: String, template: String): String =
        template.replace("%s", URLEncoder.encode(q, "UTF-8"))

    /** Arayüzde gösterilecek kısa adres. */
    fun display(url: String): String =
        url.removePrefix("https://").removePrefix("http://").removePrefix("www.").trimEnd('/')
}
