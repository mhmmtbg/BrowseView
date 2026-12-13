package com.mhmmtbg.browseview.adblock

/**
 * EasyList / hosts biçimindeki filtre listelerini belleğe alan ve her ağ isteğinde
 * hızlı karar veren motor.
 *
 * - `||alan.com^` biçimindeki kurallar ve hosts dosyaları -> HashSet (alan adının
 *   son ekleri tek tek aranır, O(etiket sayısı)).
 * - Diğer URL kuralları -> kuraldaki en ayırt edici "token"a göre indekslenir; bir URL
 *   yalnızca kendi token'larıyla eşleşen birkaç kurala karşı denenir (uBlock yaklaşımı).
 *   Regex'ler ilk ihtiyaçta derlenir.
 * - Kozmetik kurallar (`##seçici`) -> genel seçiciler id/class anahtarına göre
 *   indekslenir; sayfa kendi id/class'larını bildirir, yalnızca ilgili CSS döner.
 *
 * Android bağımlılığı yoktur; birim testleri JVM'de koşar.
 */
class FilterEngine {

    private val blockHosts = HashSet<String>()
    private val blockHosts3p = HashSet<String>()
    private val allowHosts = HashSet<String>()

    private val blockIndex = HashMap<String, MutableList<UrlPattern>>()
    private val blockLoose = ArrayList<UrlPattern>()
    private val allowIndex = HashMap<String, MutableList<UrlPattern>>()
    private val allowLoose = ArrayList<UrlPattern>()

    private val cosmeticByKey = HashMap<String, MutableList<String>>()
    private val cosmeticOther = LinkedHashSet<String>()
    private val cosmeticByDomain = HashMap<String, MutableList<String>>()
    private val cosmeticGenericExceptions = HashSet<String>()
    private val cosmeticDomainExceptions = HashMap<String, MutableSet<String>>()

    var networkRuleCount = 0
        private set
    var cosmeticRuleCount = 0
        private set
    val ruleCount: Int get() = networkRuleCount + cosmeticRuleCount

    fun addList(text: String) {
        text.lineSequence().forEach { addRule(it) }
    }

    fun addRule(raw: String) {
        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("!") || line.startsWith("[")) return

        // Kozmetik kurallar
        val excIdx = line.indexOf("#@#")
        if (excIdx >= 0) {
            addCosmeticException(line.substring(0, excIdx), line.substring(excIdx + 3).trim())
            return
        }
        if (line.contains("#?#") || line.contains("#$#") || line.contains("#%#") || line.contains("#@?#")) return
        val cosIdx = line.indexOf("##")
        if (cosIdx >= 0) {
            addCosmetic(line.substring(0, cosIdx), line.substring(cosIdx + 2).trim())
            return
        }
        if (line.startsWith("#")) return // hosts dosyası yorumu

        // hosts dosyası biçimi: "0.0.0.0 alan.com"
        if (line.startsWith("0.0.0.0") || line.startsWith("127.0.0.1") || line.startsWith("::")) {
            val parts = line.split(WS)
            if (parts.size >= 2) {
                val h = parts[1].lowercase()
                if (h != "localhost" && h != "0.0.0.0" && h.contains('.') && !h.startsWith("#")) {
                    if (blockHosts.add(h)) networkRuleCount++
                }
            }
            return
        }

        var rule = line
        var exception = false
        if (rule.startsWith("@@")) {
            exception = true
            rule = rule.substring(2)
        }

        var thirdParty = false
        val dollar = rule.lastIndexOf('$')
        if (dollar >= 0 && dollar < rule.length - 1 && !rule.substring(dollar + 1).contains('/')) {
            val opts = rule.substring(dollar + 1).lowercase().split(',')
            for (o in opts) {
                val opt = o.trim().removePrefix("~")
                when {
                    opt == "third-party" || opt == "3p" -> if (!o.trim().startsWith("~")) thirdParty = true else return
                    opt in SAFE_OPTIONS -> Unit
                    else -> return // domain=, popup, csp, redirect... uygulanamıyor -> atla
                }
            }
            rule = rule.substring(0, dollar)
        }
        if (rule.isEmpty() || rule == "|" || rule == "||" || rule == "*") return
        // /regex/ kuralları atlanır
        if (rule.length > 2 && rule.startsWith("/") && rule.endsWith("/")) return

        val lower = rule.lowercase()

        // Saf alan adı kuralı: ||alan.com^ veya ||alan.com^| veya ||alan.com/
        if (lower.startsWith("||")) {
            var body = lower.substring(2)
            body = body.removeSuffix("|")
            val hostPart = when {
                body.endsWith("^") -> body.dropLast(1)
                body.endsWith("/") -> body.dropLast(1)
                else -> null
            }
            if (hostPart != null && HOST_RE.matches(hostPart)) {
                val added = when {
                    exception -> allowHosts.add(hostPart)
                    thirdParty -> blockHosts3p.add(hostPart)
                    else -> blockHosts.add(hostPart)
                }
                if (added) networkRuleCount++
                return
            }
        }

        val pattern = UrlPattern(lower, thirdParty)
        val token = bestToken(lower)
        if (exception) {
            if (token == null) allowLoose.add(pattern) else allowIndex.getOrPut(token) { ArrayList(2) }.add(pattern)
        } else {
            if (token == null) blockLoose.add(pattern) else blockIndex.getOrPut(token) { ArrayList(2) }.add(pattern)
        }
        networkRuleCount++
    }

    private fun addCosmetic(domains: String, selector: String) {
        if (selector.isEmpty() || selector.startsWith("+js") || selector.startsWith("^")) return
        if (UNSUPPORTED_PSEUDO.any { selector.contains(it) }) return
        if (domains.isEmpty()) {
            val key = cosmeticKey(selector)
            if (key != null) {
                cosmeticByKey.getOrPut(key) { ArrayList(1) }.add(selector)
            } else {
                if (cosmeticOther.size >= MAX_GENERIC_OTHER) return
                cosmeticOther.add(selector)
            }
        } else {
            var any = false
            for (d in domains.split(',')) {
                val dom = d.trim().lowercase()
                if (dom.isEmpty() || dom.startsWith("~")) continue
                cosmeticByDomain.getOrPut(dom) { ArrayList(2) }.add(selector)
                any = true
            }
            if (!any) return
        }
        cosmeticRuleCount++
    }

    private fun addCosmeticException(domains: String, selector: String) {
        if (selector.isEmpty()) return
        if (domains.isEmpty()) {
            cosmeticGenericExceptions.add(selector)
        } else {
            for (d in domains.split(',')) {
                val dom = d.trim().lowercase()
                if (dom.isEmpty() || dom.startsWith("~")) continue
                cosmeticDomainExceptions.getOrPut(dom) { HashSet() }.add(selector)
            }
        }
    }

    /** Bu istek engellenmeli mi? [pageHost] üçüncü taraf kuralları için gerekir. */
    fun shouldBlock(url: String, pageHost: String?): Boolean {
        val host = hostOf(url) ?: return false
        if (matchesHostSet(allowHosts, host)) return false
        val thirdParty = pageHost != null && baseDomain(host) != baseDomain(pageHost)
        var blocked = matchesHostSet(blockHosts, host) ||
            (thirdParty && matchesHostSet(blockHosts3p, host))
        val lower = url.lowercase()
        if (!blocked) blocked = matchPatterns(blockIndex, blockLoose, lower, thirdParty)
        if (!blocked) return false
        if (matchPatterns(allowIndex, allowLoose, lower, thirdParty)) return false
        return true
    }

    /**
     * Sayfaya eklenecek gizleme CSS'i. [tokens] sayfadaki "#id" ve ".class" değerleri;
     * [includeBase] ilk çağrıda alan adına özel ve indekssiz genel seçicileri de ekler.
     */
    fun cosmeticCss(host: String, tokens: Collection<String>, includeBase: Boolean): String {
        val h = host.lowercase()
        val domainExceptions = HashSet<String>()
        forEachSuffix(h) { s -> cosmeticDomainExceptions[s]?.let { domainExceptions.addAll(it) } }
        val out = LinkedHashSet<String>()
        if (includeBase) {
            // Genel öznitelik seçicileri ([href*=..] vb.) her stil hesabında tüm sayfada değerlendirilir
            // ve zayıf cihazlarda çok yavaşlatır; yalnızca az sayıda gömülü olanı kullan.
            out.addAll(cosmeticOther.take(GENERIC_OTHER_INJECT))
            forEachSuffix(h) { s -> cosmeticByDomain[s]?.let { out.addAll(it) } }
        }
        for (t in tokens) cosmeticByKey[t]?.let { out.addAll(it) }
        if (out.isEmpty()) return ""
        val sb = StringBuilder()
        for (sel in out) {
            if (sel in cosmeticGenericExceptions || sel in domainExceptions) continue
            // Her seçici ayrı kural: biri geçersizse yalnızca o düşer
            sb.append(sel).append("{display:none!important}\n")
        }
        return sb.toString()
    }

    private fun matchPatterns(
        index: Map<String, List<UrlPattern>>,
        loose: List<UrlPattern>,
        url: String,
        thirdParty: Boolean,
    ): Boolean {
        var i = 0
        val n = url.length
        while (i < n) {
            while (i < n && !isTokenChar(url[i])) i++
            val start = i
            while (i < n && isTokenChar(url[i])) i++
            if (i > start) {
                val list = index[url.substring(start, i)]
                if (list != null) {
                    for (p in list) if ((!p.thirdParty || thirdParty) && p.matches(url)) return true
                }
            }
        }
        for (p in loose) if ((!p.thirdParty || thirdParty) && p.matches(url)) return true
        return false
    }

    private fun matchesHostSet(set: Set<String>, host: String): Boolean {
        if (set.isEmpty()) return false
        var h = host
        while (true) {
            if (h in set) return true
            val dot = h.indexOf('.')
            if (dot < 0) return false
            h = h.substring(dot + 1)
        }
    }

    private class UrlPattern(val source: String, val thirdParty: Boolean) {
        @Volatile private var regex: Regex? = null
        @Volatile private var broken = false

        fun matches(url: String): Boolean {
            if (broken) return false
            var r = regex
            if (r == null) {
                r = try {
                    Regex(abpToRegex(source))
                } catch (e: Exception) {
                    broken = true
                    return false
                }
                regex = r
            }
            return r.containsMatchIn(url)
        }
    }

    companion object {
        private val WS = Regex("\\s+")
        private val HOST_RE = Regex("^[a-z0-9.-]+\\.[a-z0-9-]+$")
        private const val MAX_GENERIC_OTHER = 4000
        private const val GENERIC_OTHER_INJECT = 40

        private val SAFE_OPTIONS = setOf(
            "script", "image", "stylesheet", "subdocument", "xmlhttprequest", "xhr", "media",
            "object", "ping", "other", "font", "websocket", "important", "all", "frame", "css",
        )
        private val UNSUPPORTED_PSEUDO = listOf(
            ":-abp-", ":has-text", ":matches-css", ":xpath", ":style(", ":upward", ":remove(",
            ":min-text-length", ":watch-attr", ":matches-path", ":others(", ":if(", ":if-not(",
            ":nth-ancestor", ":contains(", ":remove-attr", ":remove-class", ":matches-attr",
        )

        private val SECOND_LEVEL = setOf(
            "com.tr", "net.tr", "org.tr", "gov.tr", "edu.tr", "gen.tr", "web.tr", "bel.tr", "av.tr",
            "co.uk", "org.uk", "ac.uk", "com.au", "net.au", "co.jp", "co.kr", "com.br", "com.cn",
            "co.in", "co.za", "com.mx", "com.ar", "com.ru",
        )

        internal fun isTokenChar(c: Char): Boolean =
            (c in 'a'..'z') || (c in '0'..'9') || c == '%'

        /** ABP kalıbını (küçük harf) Java regex'ine çevirir. */
        internal fun abpToRegex(p: String): String {
            val sb = StringBuilder()
            var i = 0
            var end = p.length
            if (p.startsWith("||")) {
                sb.append("^[a-z][a-z0-9+.-]*://([^/?#]*\\.)?")
                i = 2
            } else if (p.startsWith("|")) {
                sb.append("^")
                i = 1
            }
            var anchorEnd = false
            if (end > i && p.endsWith("|")) {
                end--
                anchorEnd = true
            }
            while (i < end) {
                val c = p[i]
                when {
                    c == '*' -> sb.append(".*")
                    c == '^' -> sb.append("(?:[^a-z0-9_.%-]|$)")
                    c.isLetterOrDigit() -> sb.append(c)
                    else -> sb.append('\\').append(c)
                }
                i++
            }
            if (anchorEnd) sb.append('$')
            return sb.toString()
        }

        /**
         * Kuraldaki en uzun "tam" token. Joker (*) komşusu ya da kalıbın çıpasız ucundaki
         * token'lar kısmi olabileceği için seçilmez.
         */
        internal fun bestToken(p: String): String? {
            var best: String? = null
            var i = 0
            val n = p.length
            while (i < n) {
                while (i < n && !isTokenChar(p[i])) i++
                val start = i
                while (i < n && isTokenChar(p[i])) i++
                if (i <= start) continue
                val before = if (start > 0) p[start - 1] else null
                val after = if (i < n) p[i] else null
                if (before == null || after == null) continue
                if (before == '*' || after == '*') continue
                val tok = p.substring(start, i)
                if (tok.length < 2) continue
                if (best == null || tok.length > best.length) best = tok
            }
            return best
        }

        /** Genel seçici "#id" veya ".class" ile başlıyorsa indeks anahtarı. */
        internal fun cosmeticKey(selector: String): String? {
            if (selector.length < 2) return null
            val first = selector[0]
            if (first != '#' && first != '.') return null
            var i = 1
            while (i < selector.length) {
                val c = selector[i]
                if (c.isLetterOrDigit() || c == '-' || c == '_') i++ else break
            }
            if (i == 1) return null
            if (i < selector.length && selector[i] == '\\') return null
            return selector.substring(0, i)
        }

        fun hostOf(url: String): String? {
            val schemeEnd = url.indexOf("://")
            if (schemeEnd < 0) return null
            val start = schemeEnd + 3
            var end = start
            while (end < url.length) {
                val c = url[end]
                if (c == '/' || c == '?' || c == '#') break
                end++
            }
            var auth = url.substring(start, end)
            val at = auth.lastIndexOf('@')
            if (at >= 0) auth = auth.substring(at + 1)
            if (auth.startsWith("[")) return auth.substringBefore(']').removePrefix("[").lowercase()
            val colon = auth.indexOf(':')
            if (colon >= 0) auth = auth.substring(0, colon)
            return auth.lowercase().trimEnd('.').ifEmpty { null }
        }

        fun baseDomain(host: String): String {
            val parts = host.split('.')
            if (parts.size <= 2) return host
            val last2 = parts.takeLast(2).joinToString(".")
            return if (last2 in SECOND_LEVEL && parts.size >= 3) parts.takeLast(3).joinToString(".") else last2
        }

        inline fun forEachSuffix(host: String, f: (String) -> Unit) {
            var h = host
            while (true) {
                f(h)
                val dot = h.indexOf('.')
                if (dot < 0) return
                h = h.substring(dot + 1)
            }
        }
    }
}
