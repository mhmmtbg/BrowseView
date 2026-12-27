package com.mhmmtbg.browseview.vpn

/** Kullanıcıya olduğu gibi gösterilebilecek VPN hatası. */
class VpnProblem(message: String) : Exception(message)

/** Android'e bağlı olmayan WireGuard metni işlemleri: içe aktarılan dosyayı ayıklar, WARP metnini kurar. */
object WgText {
    private val INTERFACE_KEYS = setOf("privatekey", "address", "dns", "mtu", "listenport")
    private val PEER_KEYS = setOf("publickey", "presharedkey", "allowedips", "endpoint", "persistentkeepalive")
    private val AMNEZIA_KEYS = setOf("jc", "jmin", "jmax", "s1", "s2", "s3", "s4", "h1", "h2", "h3", "h4")
    const val DEFAULT_DNS = "1.1.1.1, 1.0.0.1"

    private class Section(val peer: Boolean) {
        val lines = ArrayList<Pair<String, String>>()
        fun has(key: String) = lines.any { it.first.equals(key, true) && it.second.isNotBlank() }
        fun text(): String = (if (peer) "[Peer]" else "[Interface]") + "\n" + lines.joinToString("") { "${it.first} = ${it.second}\n" }
    }

    /**
     * Dosyayı denetler ve yalnızca bilinen alanları bırakır. PostUp gibi komutlar atılır,
     * tünel yalnızca [pkg] uygulamasına bağlanır.
     */
    fun clean(raw: String, pkg: String): String {
        val text = raw.removePrefix("\uFEFF")
        if (text.isBlank()) throw VpnProblem("Dosya boş.")
        if (!text.contains("[Interface]", true)) {
            if (Regex("(?m)^\\s*(remote\\s+\\S+|client\\s*$|<ca>)").containsMatchIn(text)) throw VpnProblem("Bu bir OpenVPN dosyası. VPN hizmetinizden WireGuard (.conf) dosyası indirin.")
            throw VpnProblem("Bu bir WireGuard dosyası değil. Dosyada [Interface] ve [Peer] bölümleri olmalı.")
        }
        val sections = ArrayList<Section>()
        for (l in text.lineSequence()) {
            val line = l.substringBefore('#').trim()
            if (line.isEmpty() || line.startsWith(";")) continue
            if (line.startsWith("[")) {
                sections += when {
                    line.equals("[Interface]", true) -> Section(false)
                    line.equals("[Peer]", true) -> Section(true)
                    else -> throw VpnProblem("Dosyada tanınmayan bir bölüm var: $line")
                }
                continue
            }
            val s = sections.lastOrNull() ?: continue
            val key = line.substringBefore('=').trim()
            val value = line.substringAfter('=', "").trim()
            if (value.isEmpty()) continue
            if (!s.peer && key.lowercase() in AMNEZIA_KEYS) throw VpnProblem("Bu bir AmneziaWG dosyası. Yalnızca standart WireGuard dosyaları desteklenir.")
            if (key.lowercase() in (if (s.peer) PEER_KEYS else INTERFACE_KEYS)) s.lines += key to value
        }
        val itf = sections.filter { !it.peer }
        val peers = sections.filter { it.peer }
        if (itf.none { it.has("PrivateKey") }) throw VpnProblem("Dosyada gizli anahtar (PrivateKey) yok.")
        if (itf.none { it.has("Address") }) throw VpnProblem("Dosyada adres (Address) yok.")
        if (peers.isEmpty() || peers.any { !it.has("PublicKey") }) throw VpnProblem("Dosyada sunucu bilgisi ([Peer], PublicKey) yok.")
        if (peers.none { it.has("Endpoint") }) throw VpnProblem("Dosyada sunucu adresi (Endpoint) yok.")

        val first = itf.first()
        itf.drop(1).forEach { first.lines += it.lines }
        // DNS yazmıyorsa sorgular ev yönlendiricisine gider ve tünelden geçemez
        if (!first.has("DNS")) first.lines += "DNS" to DEFAULT_DNS
        first.lines += "IncludedApplications" to pkg
        peers.forEach { p ->
            if (!p.has("AllowedIPs")) p.lines += "AllowedIPs" to "0.0.0.0/0, ::/0"
            // Bağlantının kurulduğunu trafik beklemeden anlamak için
            if (!p.has("PersistentKeepalive") || p.lines.any { it.first.equals("PersistentKeepalive", true) && it.second.lowercase() in setOf("0", "off") }) {
                p.lines.removeAll { it.first.equals("PersistentKeepalive", true) }
                p.lines += "PersistentKeepalive" to "25"
            }
        }
        return first.text() + peers.joinToString("") { "\n" + it.text() }
    }

    /** Tüm IPv4 trafiği tünelden mi geçiyor? */
    fun isFull(conf: String): Boolean {
        val ips = conf.lineSequence().filter { it.substringBefore('=').trim().equals("AllowedIPs", true) }
            .flatMap { it.substringAfter('=').split(',') }.map { it.trim() }.toSet()
        return "0.0.0.0/0" in ips || ("0.0.0.0/1" in ips && "128.0.0.0/1" in ips)
    }

    fun warp(a: WarpAccount, port: Int, pkg: String): String = """
        [Interface]
        PrivateKey = ${a.privateKey}
        Address = ${a.v4}/32${if (a.v6.isNotEmpty()) ", ${a.v6}/128" else ""}
        DNS = $DEFAULT_DNS
        MTU = 1280
        IncludedApplications = $pkg

        [Peer]
        PublicKey = ${a.peerKey}
        AllowedIPs = 0.0.0.0/0, ::/0
        Endpoint = ${a.host}:$port
        PersistentKeepalive = 25
    """.trimIndent() + "\n"
}
