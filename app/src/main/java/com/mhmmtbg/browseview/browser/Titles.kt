package com.mhmmtbg.browseview.browser

/** Sayfa başlıklarını sadeleştirir (saf mantık, birim testli). */
object Titles {
    private val SEP = Regex("\\s+[|–—•»·-]\\s+")
    private val TAIL = Regex("\\s+(full\\s+)?(hd\\s+)?(izle|watch|online)$", RegexOption.IGNORE_CASE)

    /** "Düşüş izle | Hdfilmcehennemi | Film izle" -> "Düşüş" */
    fun clean(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return t
        val first = t.split(SEP).firstOrNull { it.trim().length >= 2 }?.trim() ?: t
        val cut = first.replace(TAIL, "").trim()
        return cut.ifEmpty { first }
    }
}

/** Site kartları için uzaktan okunur, birbiriyle uyumlu koyu tonlar üretir (saf mantık). */
object TileColors {
    private val KNOWN = mapOf(
        "youtube.com" to 0xFFFF0000.toInt(), "google.com" to 0xFF4285F4.toInt(), "tr.wikipedia.org" to 0xFF6B7280.toInt(),
        "trtizle.com" to 0xFF00A6D6.toInt(), "vimeo.com" to 0xFF1AB7EA.toInt(), "dailymotion.com" to 0xFF0066DC.toInt(),
        "twitch.tv" to 0xFF9146FF.toInt(), "duckduckgo.com" to 0xFFDE5833.toInt(),
    )

    fun fallback(host: String): Int {
        val h = host.removePrefix("www.")
        KNOWN[h]?.let { return tone(it) }
        val hue = ((h.hashCode() and 0x7fffffff) % 360).toFloat()
        return hsl(hue, 0.42f, 0.30f)
    }

    /** Herhangi bir rengi beyaz yazının okunacağı kart tonuna çeker. */
    fun tone(argb: Int): Int {
        val r = ((argb shr 16) and 255) / 255f
        val g = ((argb shr 8) and 255) / 255f
        val b = (argb and 255) / 255f
        val mx = maxOf(r, g, b)
        val mn = minOf(r, g, b)
        val l = (mx + mn) / 2f
        val d = mx - mn
        if (d < 0.06f) return hsl(200f, 0.08f, 0.26f)
        val s = d / (1f - kotlin.math.abs(2 * l - 1f)).coerceAtLeast(0.001f)
        val h = when (mx) {
            r -> 60f * (((g - b) / d) % 6f)
            g -> 60f * ((b - r) / d + 2f)
            else -> 60f * ((r - g) / d + 4f)
        }
        // Sarı-yeşil tonlar aynı parlaklıkta daha açık algılanır; biraz daha koyu tutulur
        val hue = (h + 360f) % 360f
        return hsl(hue, s.coerceIn(0.35f, 0.62f), if (hue in 40f..190f) 0.25f else 0.32f)
    }

    /** Piksellerin doygunluk ağırlıklı ortalaması: simgenin baskın rengi. */
    fun dominant(pixels: IntArray): Int? {
        var r = 0.0
        var g = 0.0
        var b = 0.0
        var w = 0.0
        for (p in pixels) {
            if ((p ushr 24) < 128) continue
            val pr = (p shr 16) and 255
            val pg = (p shr 8) and 255
            val pb = p and 255
            val sat = (maxOf(pr, pg, pb) - minOf(pr, pg, pb)) / 255.0
            val k = sat * sat
            r += pr * k
            g += pg * k
            b += pb * k
            w += k
        }
        if (w < 0.5) return null
        return (255 shl 24) or ((r / w).toInt() shl 16) or ((g / w).toInt() shl 8) or (b / w).toInt()
    }

    private fun hsl(h: Float, s: Float, l: Float): Int {
        val c = (1f - kotlin.math.abs(2 * l - 1f)) * s
        val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
        val m = l - c / 2f
        val (r, g, b) = when ((h / 60f).toInt() % 6) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        fun q(v: Float) = ((v + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (255 shl 24) or (q(r) shl 16) or (q(g) shl 8) or q(b)
    }
}
