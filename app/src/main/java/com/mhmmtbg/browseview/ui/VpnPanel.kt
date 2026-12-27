package com.mhmmtbg.browseview.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mhmmtbg.browseview.MainActivity
import com.mhmmtbg.browseview.Overlay
import com.mhmmtbg.browseview.data.Prefs
import com.mhmmtbg.browseview.data.VpnSource
import com.mhmmtbg.browseview.vpn.ConfReceiver
import com.mhmmtbg.browseview.vpn.Vpn
import com.mhmmtbg.browseview.vpn.VpnState

private const val WARP_TERMS = "https://www.cloudflare.com/application/terms/"

/** Tek satırlık durum: menüde ve panelde aynı sözcükler. */
@Composable
fun vpnStatus(s: VpnState): String = when (s) {
    is VpnState.Off -> "Kapalı"
    VpnState.Connecting -> "Bağlanıyor"
    is VpnState.On -> if (s.lost) "Sunucu yanıt vermiyor" else if (s.source == VpnSource.WARP) "Bağlı: Cloudflare WARP" else "Bağlı: kendi dosyanız"
}

/** Çubuklarda yalnızca VPN açıkken görünen anahtar simgesi. */
@Composable
fun VpnBadge(act: MainActivity, size: Dp = 48.dp) {
    val s by Vpn.state.collectAsState()
    val tint = when (val v = s) {
        is VpnState.Off -> return
        VpnState.Connecting -> C.sub
        is VpnState.On -> if (v.lost) C.danger else C.accent
    }
    IconBtn(Ico.Key, "VPN: ${vpnStatus(s)}", { act.overlay = Overlay.VPN }, tint = tint, size = size)
}

@Composable
fun VpnSheet(act: MainActivity) {
    Sheet(act) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("VPN", color = C.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconBtn(Ico.Close, "Kapat", { act.overlay = Overlay.NONE }, tint = C.sub)
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { VpnBody(act, autoFocus = act.isTv) }
    }
}

@Composable
fun VpnBody(act: MainActivity, autoFocus: Boolean) {
    val s by Vpn.state.collectAsState()
    val p by Prefs.state.collectAsState()
    val hasFile by Vpn.fileReady.collectAsState()
    val off = s is VpnState.Off
    val on = s as? VpnState.On
    val error = (s as? VpnState.Off)?.error
    var receiving by remember { mutableStateOf(false) }

    // Durum ve tek düğme
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val c = if (on != null) (if (on.lost) C.danger else C.accent) else C.sub
            Icon(Ico.Key, null, tint = c, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Text(vpnStatus(s), color = if (on != null) c else C.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(
            when {
                error != null -> "$error VPN kapalı, bağlantınız korunmuyor."
                on?.lost == true -> "Yeniden bağlanmaya çalışılıyor. Bu sırada siteler açılmaz ama trafiğiniz VPN dışına da çıkmaz."
                on != null -> "BrowseView'daki siteler ve videolar şifreli tünelden geçiyor. Diğer uygulamalar etkilenmez."
                s == VpnState.Connecting -> "En çok yarım dakika sürer."
                else -> "Siteleri şifreli bir tünelden açar. Yalnızca BrowseView'u etkiler."
            },
            color = if (error != null) C.danger else C.sub, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp),
        )
        TextBtn(if (off) "Bağlan" else if (on != null) "Bağlantıyı kes" else "Vazgeç", { act.toggleVpn() }, primary = off, autoFocus = autoFocus)
        if (off && act.hasPendingOpen) TextBtn("VPN olmadan devam et", { act.openPending() }, Modifier.padding(top = 10.dp))
    }

    SourceRow("Cloudflare WARP", "Ücretsiz, hesap istemez. Ülke seçilemez, konumunuz gizlenmez.", p.vpnSource == VpnSource.WARP) { act.pickVpnSource(VpnSource.WARP) }
    SourceRow(
        "Kendi WireGuard dosyam",
        if (!hasFile) "VPN hizmetinizden aldığınız .conf dosyası. Ülkeyi dosya belirler."
        else p.vpnFileName + if (remember(p.vpnFileName, hasFile) { Vpn.fileIsFull() }) "" else ". Bu dosya trafiğin yalnızca bir bölümünü tünelden geçirir.",
        p.vpnSource == VpnSource.FILE,
    ) { act.pickVpnSource(VpnSource.FILE) }

    if (p.vpnSource == VpnSource.FILE) {
        Column(Modifier.padding(start = 18.dp)) {
            if (off) {
                if (act.isTv) {
                    MenuRow(Ico.Download, if (receiving) "Göndermeyi bitir" else "Telefondan gönder", { receiving = !receiving }, sub = "Telefon ve TV aynı ağda olmalı")
                    if (receiving) ReceivePanel { receiving = false }
                } else {
                    MenuRow(Ico.Copy, "Kopyalanan metni yapıştır", { act.pasteVpnFile() })
                }
                MenuRow(Ico.Plus, if (hasFile) "Başka dosya seç" else "Dosya seç", { act.chooseVpnFile() })
                if (hasFile) MenuRow(Ico.Trash, "Dosyayı sil", { Vpn.deleteFile() })
            } else {
                Text("Dosyayı değiştirmek için önce bağlantıyı kesin.", color = C.sub, fontSize = 14.sp, modifier = Modifier.padding(14.dp))
            }
        }
    }
    MenuRow(null, "Uygulama açılınca bağlan", { Prefs.update { it.copy(vpnAuto = !it.vpnAuto) } }, sub = "Sayfalar VPN bağlanmadan yüklenmez.") { SwitchMark(p.vpnAuto) }
    if (p.vpnSource == VpnSource.WARP) {
        MenuRow(Ico.Info, "WARP koşullarını oku", { act.openLink(WARP_TERMS, background = false) }, sub = "Bağlan'a basınca Cloudflare'ın koşullarını kabul etmiş olursunuz.")
    }
    Text(
        "İndirmeleri Android yapar, VPN'den geçmez. VPN açıkken ev ağınızdaki cihazların sayfaları açılmayabilir.",
        color = C.sub, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

@Composable
private fun SourceRow(title: String, sub: String, selected: Boolean, onClick: () -> Unit) {
    MenuRow(null, title, onClick, sub = sub) {
        val c = if (LocalInverted.current) C.onFocus else if (selected) C.accent else C.sub
        Box(Modifier.size(22.dp).border(2.dp, c, CircleShape), contentAlignment = Alignment.Center) {
            if (selected) Box(Modifier.size(11.dp).clip(CircleShape).background(c))
        }
    }
}

/** TV: telefonun tarayıcısından dosya alır. Yalnızca bu bölüm görünürken dinler. */
@Composable
private fun ReceivePanel(onDone: () -> Unit) {
    val ip = remember { ConfReceiver.localAddress() }
    var running by remember { mutableStateOf(false) }
    val main = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    val receiver = remember {
        ConfReceiver { text ->
            Vpn.importText(text, "Telefondan gönderilen dosya").also { err -> if (err == null) main.post(onDone) }
        }
    }
    DisposableEffect(Unit) {
        running = ip != null && receiver.start()
        onDispose { receiver.stop() }
    }
    // Kumandada odak düğmede kalır; adres ve kod görünsün diye panel kendisi kayar
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(running) {
        kotlinx.coroutines.delay(120)
        runCatching { view.bringIntoView() }
    }
    Column(Modifier.bringIntoViewRequester(view).fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp).clip(RoundedCornerShape(12.dp)).background(C.surface2).padding(16.dp).heightIn(min = 60.dp)) {
        if (!running) {
            Text("TV'nin ağ adresi bulunamadı. TV'yi Wi-Fi'ye ya da kabloya bağlayıp yeniden deneyin.", color = C.text, fontSize = 15.sp)
        } else {
            Text("Telefonun tarayıcısında açın", color = C.sub, fontSize = 14.sp)
            Text("http://$ip:${receiver.port}", color = C.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("Kod", color = C.sub, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp))
            Text(receiver.code, color = C.accent, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        }
    }
}
