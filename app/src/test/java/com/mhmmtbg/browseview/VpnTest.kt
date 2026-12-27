package com.mhmmtbg.browseview

import com.mhmmtbg.browseview.vpn.ConfReceiver
import com.mhmmtbg.browseview.vpn.VpnProblem
import com.mhmmtbg.browseview.vpn.WarpAccount
import com.mhmmtbg.browseview.vpn.WgText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class VpnTest {
    private val ok = """
        [Interface]
        # yorum
        PrivateKey = AAAA=
        Address = 10.2.0.2/32
        PostUp = rm -rf /
        ExcludedApplications = a.b
        IncludedApplications = c.d
        [Peer]
        PublicKey = BBBB=
        AllowedIPs = 0.0.0.0/0
        Endpoint = 1.2.3.4:51820
    """.trimIndent()

    private fun problem(s: String): String = try { WgText.clean(s, "p"); "" } catch (e: VpnProblem) { e.message!! }

    @Test fun cleansFile() {
        val c = WgText.clean("\uFEFF" + ok.replace("\n", "\r\n"), "com.x")
        assertFalse(c.contains("PostUp") || c.contains("a.b") || c.contains("c.d"))
        assertTrue(c.contains("IncludedApplications = com.x"))
        assertTrue(c.contains("DNS = 1.1.1.1"))
        assertTrue(c.contains("PersistentKeepalive = 25"))
        assertTrue(c.contains("PrivateKey = AAAA="))
        assertTrue(WgText.isFull(c))
        assertFalse(WgText.isFull(c.replace("0.0.0.0/0", "10.0.0.0/8")))
    }

    @Test fun keepsOwnDnsAndKeepalive() {
        val c = WgText.clean(ok.replace("PostUp = rm -rf /", "DNS = 10.2.0.1") + "\nPersistentKeepalive = 15", "p")
        assertTrue(c.contains("DNS = 10.2.0.1"))
        assertFalse(c.contains("1.1.1.1"))
        assertTrue(c.contains("PersistentKeepalive = 15"))
        assertFalse(c.contains("= 25"))
    }

    @Test fun explainsBadFiles() {
        assertTrue(problem("client\nremote vpn.x 1194\n<ca>").contains("OpenVPN"))
        assertTrue(problem("merhaba").contains("WireGuard dosyası değil"))
        assertTrue(problem(ok.replace("PostUp = rm -rf /", "Jc = 4")).contains("Amnezia"))
        assertTrue(problem(ok.replace("PrivateKey", "X")).contains("PrivateKey"))
        assertTrue(problem(ok.replace("Endpoint", "X")).contains("Endpoint"))
        assertTrue(problem("  ").contains("boş"))
    }

    @Test fun parsesWarpReply() {
        val body = """{"id":"x","config":{"peers":[{"public_key":"PK=","endpoint":{"v4":"162.159.192.6:0","v6":"[2606::1]:0","host":"engage.cloudflareclient.com:2408","ports":[2408,500,1701,4500]}}],"interface":{"addresses":{"v4":"172.16.0.2","v6":"2606:4700:110::2"}}}}"""
        for (b in listOf(body, """{"result":$body,"success":true}""")) {
            val a = WarpAccount.parse(b, "SK=", 5L)
            assertEquals("162.159.192.6", a.host)
            assertEquals(listOf(2408, 500, 4500, 1701), a.ports)
            assertEquals(a, WarpAccount.fromJson(a.toJson()))
            val c = WgText.warp(a, 500, "p")
            assertTrue(c.contains("Endpoint = 162.159.192.6:500") && c.contains("Address = 172.16.0.2/32, 2606:4700:110::2/128"))
        }
    }

    private fun post(port: Int, code: String, text: String): String {
        val c = URL("http://127.0.0.1:$port/").openConnection() as HttpURLConnection
        c.doOutput = true
        c.outputStream.use { it.write("kod=$code&metin=${URLEncoder.encode(text, "UTF-8")}".toByteArray()) }
        return c.inputStream.bufferedReader().readText()
    }

    @Test fun receivesFromPhone() {
        var got = ""
        val r = ConfReceiver { got = it; if (it.contains("[Interface]")) null else "Hatalı <b>" }
        assertTrue(r.start())
        val p = r.port
        assertTrue(URL("http://127.0.0.1:$p/").readText().contains("<textarea"))
        val bad = if (r.code == "000000") "000001" else "000000"
        assertTrue(post(p, bad, ok).contains("Kod yanlış"))
        assertEquals("", got)
        assertTrue(post(p, r.code, "x+y & z").contains("Hatalı &lt;b>"))
        assertEquals("x+y & z", got)
        assertTrue(post(p, r.code, ok).contains("ulaştı"))
        assertEquals(ok, got)
        Thread.sleep(100)
        assertEquals(0, r.port)
    }

    @Test fun locksAfterWrongCodes() {
        val r = ConfReceiver { null }
        r.start()
        val p = r.port
        val bad = if (r.code == "000000") "000001" else "000000"
        repeat(4) { assertTrue(post(p, bad, "a").contains("Kod yanlış")) }
        assertTrue(post(p, bad, "a").contains("Çok fazla"))
        Thread.sleep(100)
        assertEquals(0, r.port)
    }
}
