# BrowseView

Android TV / Google TV için kumandayla tam uyumlu web tarayıcısı — aynı APK telefon ve tablette de çalışır.

- **Sanal imleç:** D-Pad ile ivmelenen imleç, tıklanabilir öğeye kenetlenme, kenarda sayfa kaydırma
- **Reklam engelleyici:** EasyList, EasyPrivacy, Peter Lowe, AdGuard Türkçe; ağ + kozmetik + pop-up engelleme, haftalık güncelleme
- **Video yakalama:** HLS / DASH / MP4 akışlarını ağdan ve sayfadan (iframe dahil) yakalar; Referer/Origin/Cookie/User-Agent ile dahili Media3 oynatıcıda açar
- Ana ekran (hızlı erişim, son ziyaretler, yer imleri), sekmeler + gizli sekme, ayarlar

## Kumanda tuşları

| Tuş | İşlev |
|---|---|
| Yön tuşları | İmleci hareket ettir (basılı tutunca hızlanır) |
| OK | Tıkla |
| Geri | Önceki sayfa / paneli kapat / ana ekranda çıkış onayı |
| Menü veya Geri (uzun) | Araç çubuğunu aç/kapat |
| Oynat/Duraklat | Sayfadaki videoyu oynat/duraklat |

Telefonda dokunmatik normal çalışır; Bluetooth kumanda/klavye yön tuşuna basılınca TV imleci açılır.

## Derleme

Her `main` push'unda GitHub Actions birim testlerini koşar, imzalı APK'yı derler ve **Releases** altında yayınlar.
