# YYUTT Conduit — çalışma notu (Claude için)

Gav'ın tiyatro ekibi (Conduit) için Android ses paneli uygulaması. Gav Türkçe konuşur; arayüz metinleri Türkçe.

Bu depo iki iş görür:
1. `uygulama/index.html` → uygulamanın canlı arayüzü. Telefonlar her açılışta bu dosyayı
   `https://raw.githubusercontent.com/Kehmacun/conduit-sesler/main/uygulama/index.html` adresinden kontrol eder;
   `const VERSION='…'` telefondakinden farklıysa "Yeni sürüm hazır" çıkar. Dosyada `YYUTT_CONDUIT_APP` işareti
   yoksa ya da 3 MB'ı aşarsa güncelleme reddedilir.
2. `kaynak/ConduitSes/` → Android Studio projesi (Java kabuk + `app/src/main/assets/index.html` yerleşik sürüm).
   Diğer üst klasörler (ör. `Periferi/`) isteğe bağlı "ortak GitHub sesleri" özelliği içindir (Ayarlar'da, varsayılan kapalı).

## Gav bir değişiklik istediğinde
1. `uygulama/index.html` üzerinde değişikliği yap (tek dosya; CSS + JS içinde, dış kütüphane yok).
2. `const VERSION` değerini artır (ör. 3.0.1 → 3.0.2). Artırmazsan telefonlar güncellemeyi görmez.
3. Test: `python3 kaynak/test_uygulama.py` (Playwright; sahte Android köprüsüyle klasör, ses ekleme, paylaşım,
   güncelleme akışı). Script sözdizimini `node --check` ile de kontrol et. Hata sıfır olmalı.
4. Aynı dosyayı `kaynak/ConduitSes/app/src/main/assets/index.html` olarak da kopyala.
5. `main` dalına commit + push. Telefonlar 5 dk içinde (raw önbelleği) yeni sürümü görür.

## APK gerektiren değişiklikler
`MainActivity.java`, `AndroidManifest.xml` (izin, paylaş menüsü vb.) değişirse uzaktan güncelleme yetmez:
`kaynak/ConduitSes/app/build.gradle` içinde versionCode artır, Gav'a Antigravity için derleme promptu ver
(proje Gav'ın PC'sindeki ConduitSes klasöründe; local.properties, gradlew*, gradle-wrapper.jar dokunulmaz;
`.\gradlew.bat assembleDebug`; APK'yı YYUTT-Conduit.apk adıyla köke kopyala). Aynı bilgisayarda derlenen APK eskisinin üzerine kurulur.

## Veri
Kullanıcı verisi telefonda: localStorage (`conduit-lib-v1` klasörler/butonlar, `conduit-sset` ses ayarları,
`conduit-rset` ortak buton ayarları, `conduit-set` genel ayarlar) ve IndexedDB `conduit-ses` (ses dosyaları).
Bu biçimleri bozma; değiştirmen gerekirse eski veriyi dönüştüren kod yaz.

## Güvenlik kuralları (bozma)
- `uygulama/index.html` başındaki Content-Security-Policy: sadece satır içi script/stil; ağ yalnızca api.github.com
  ve raw.githubusercontent.com. Dışarıdan script/kütüphane ekleme; gerekiyorsa koda göm.
- Kullanıcıdan/GitHub'dan gelen her metin (buton, klasör, dosya adı) `esc()` ile ya da textContent ile basılır.
- Java kabuk: WebView başka sayfaya gidemez (dış bağlantılar tarayıcıda açılır), conduit.local istekleri dışarı çıkmaz,
  file:// erişimi kapalı, güncelleme dosyası en fazla 3 MB ve `YYUTT_CONDUIT_APP` işaretini içermeli.
- Depo herkese açık: kişisel yol, anahtar, şifre yazma.
