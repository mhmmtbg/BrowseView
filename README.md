# BrowseView

Android TV / Google TV için kumandayla tam uyumlu web tarayıcısı — aynı APK telefon ve tablette de çalışır.

- **Sanal imleç:** D-Pad ile ivmelenen imleç, tıklanabilir öğeye kenetlenme, kenarda sayfa kaydırma
- **Reklam engelleyici:** EasyList, EasyPrivacy, Peter Lowe, AdGuard Türkçe; ağ + kozmetik + pop-up engelleme, haftalık güncelleme
- **Video yakalama:** HLS / DASH / MP4 akışlarını ağdan ve sayfadan (iframe dahil) yakalar; Referer/Origin/Cookie/User-Agent ile dahili Media3 oynatıcıda açar
- **İzlemeye devam et:** yarım kalan videolar ana ekranda, kaldığı yerden açılır
- **Ana ekran:** her site kendi renginde bir kart; sekmeler uygulama kapansa da korunur
- Gizli sekme, sayfada bul, masaüstü sürümü, bağlantı menüsü, arama önerileri, koyu/açık tema

## Kumanda tuşları

| Tuş | İşlev |
|---|---|
| Yön tuşları | İmleci hareket ettir (basılı tutunca hızlanır) |
| OK | Tıkla |
| OK (uzun) | Bağlantı menüsü |
| Geri | Önceki sayfa / paneli kapat / ana ekranda çıkış onayı |
| Menü veya Geri (uzun) | Araç çubuğunu aç/kapat |
| Oynat/Duraklat | Sayfadaki videoyu oynat/duraklat |

Telefonda dokunmatik normal çalışır; Bluetooth kumanda/klavye yön tuşuna basılınca TV imleci açılır.

## Emülatör denetimi

`ui-check.yml` uygulamayı Android TV 11, telefon ve tablet emülatöründe gezer; ekran görüntülerini ve hata raporunu `ui-screens` dalına koyar. Actions sekmesinden elle başlatılır.

## Derleme

Her `main` push'unda GitHub Actions birim testlerini koşar, imzalı APK'yı derler ve **Releases** altında yayınlar.
