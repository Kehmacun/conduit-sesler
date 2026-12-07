# YYUTT Conduit — çalışma notu (Claude için)

Gav'ın tiyatro ekibi (Conduit) için Android ses paneli uygulaması. Gav Türkçe konuşur; arayüz metinleri Türkçe.

Bu depo iki iş görür:
1. `uygulama/index.html` → uygulamanın canlı arayüzü. Telefonlar her açılışta bu dosyayı
   `https://raw.githubusercontent.com/Kehmacun/conduit-sesler/main/uygulama/index.html` adresinden kontrol eder;
   `const VERSION='…'` telefondakinden farklıysa "Yeni sürüm hazır" çıkar. Dosyada `YYUTT_CONDUIT_APP` işareti
   yoksa ya da sınırı aşarsa (APK 3.0.x: 3 MB, APK 4.0: 10 MB) güncelleme reddedilir. Ekipte eski APK kaldıkça 3 MB altında tut.
2. `kaynak/ConduitSes/` → Android Studio projesi (Java kabuk + `app/src/main/assets/index.html` yerleşik sürüm).
   Diğer üst klasörler (ör. `Periferi/`) isteğe bağlı "ortak GitHub sesleri" özelliği içindir (Ayarlar'da, varsayılan kapalı).

## Gav bir değişiklik istediğinde
1. `uygulama/index.html` üzerinde değişikliği yap (tek dosya; CSS + JS içinde, dış kütüphane yok).
2. `const VERSION` değerini artır (ör. 3.0.1 → 3.0.2). Artırmazsan telefonlar güncellemeyi görmez.
3. Test: `python3 kaynak/test_uygulama.py`, `kaynak/test_ambiyans.py`, `kaynak/test_paylas.py`, `kaynak/test_ses.py` (Playwright; sahte Android köprüsüyle klasör, ses ekleme, paylaşım,
   güncelleme akışı). Script sözdizimini `node --check` ile de kontrol et. Hata sıfır olmalı.
4. Aynı dosyayı `kaynak/ConduitSes/app/src/main/assets/index.html` olarak da kopyala.
5. `main` dalına commit + push. Telefonlar 5 dk içinde (raw önbelleği) yeni sürümü görür.

## Android köprüsü (APK 4.0 = API 2) — önce bunu kullan, APK isteme
Kabuk genel amaçlı; çoğu yeni özellik sadece index.html ile yapılır. `NAT` değişkeni köprü sürümüdür
(eski 3.0.x APK'da 0 → yerel özellikleri gizle, "APK 4.0 kur" de). `window.__native(ev)` olayları alır.
- Paylaş/Aç ile gelen: `sharedIds()` (blob kimlikleri), `sharedText()` (ör. bağlantı), `clearShared()`.
  Her türlü dosya ve metin gelir (manifest */*); ne yapılacağına sayfa karar verir.
- Blob okuma: `blobInfo(id)` → {name,mime,size}, `blobRead(id,off,len)` → base64 parça (en fazla 4 MB), `blobDrop(id)`.
- Dışarı dosya: `outBegin(ad)` → `outWrite(id,base64)` … → `outShare(id,mime,başlık)` ya da `outSaveAs(id,mime)` (olay: saved).
- Ağ (CORS'suz, sadece https): `httpStart(json{url,method,headers,body|bodyB64,maxBytes})` → olaylar progress/http; gövde blobRead ile.
- Diğer: `openUrl`, `clipSet/clipGet`, `vibrate(ms)`, `keepScreen(bool)`, `setOrientation('auto'|'portrait'|'landscape')`,
  `captureKeys(ses,medya)` → `window.__key(kod,basıldı)`, `keepAlive(bool,metin)` (ekran kilitliyken çalma; bildirimli),
  `askPermission('mic'|'notify')` / `hasPermission`, mikrofon getUserMedia (sadece ses), `minimize()`, `info()`, `api()`.
- index.html üst sınırı 10 MB.
- Klasör paketi `.conduit`: "CONDUIT1" + uint32 LE başlık uzunluğu + başlık JSON + ses verileri (bkz. packFolders/doImport).

## APK gerektiren değişiklikler
Sadece köprüde olmayan bir yetenek (yeni Android izni, yeni servis) gerekirse; `MainActivity.java`, `AndroidManifest.xml` değişirse uzaktan güncelleme yetmez.
APK'yı GitHub Actions derler (`.github/workflows/apk.yml`), hep aynı anahtarla imzalar (secret'lar: KEYSTORE_B64, KEYSTORE_PASS;
anahtar depoda DEĞİL, sadece Gav'ın GitHub secret'larında). Adımlar: `kaynak/ConduitSes/app/build.gradle` içinde versionCode artır
(şu an 9 / 4.0), köprüye yetenek eklediysen `API` sayısını artır, Java'yı android.jar + javac ile kontrol et,
push et: Actions o versionCode için Release yoksa kendisi derler (etiket gönderme; bu bağlantıdan etiket push'u engelli). APK Releases'a `apk-<ad>-<kod>` olarak gelir; sabit bağlantı:
https://github.com/Kehmacun/conduit-sesler/releases/latest/download/YYUTT-Conduit.apk
Antigravity ile DERLEME: her sohbette yeni anahtar üretir, APK eskisinin üzerine kurulmaz.

## Veri
Kullanıcı verisi telefonda: localStorage (`conduit-lib-v1` klasörler/butonlar, `conduit-sset` ses ayarları,
`conduit-rset` ortak buton ayarları, `conduit-set` genel ayarlar) ve IndexedDB `conduit-ses` (ses dosyaları).
Bu biçimleri bozma; değiştirmen gerekirse eski veriyi dönüştüren kod yaz.

## Güvenlik kuralları (bozma)
- `uygulama/index.html` başındaki Content-Security-Policy: sadece satır içi script/stil; ağ yalnızca api.github.com
  ve raw.githubusercontent.com. Dışarıdan script/kütüphane ekleme; gerekiyorsa koda göm.
- Kullanıcıdan/GitHub'dan gelen her metin (buton, klasör, dosya adı) `esc()` ile ya da textContent ile basılır.
- Java kabuk: Java'yı burada kontrol et: Sable/android-platforms android-34 android.jar + javac (R için sahte sınıf). WebView başka sayfaya gidemez (dış bağlantılar tarayıcıda açılır), conduit.local istekleri dışarı çıkmaz,
  file:// erişimi kapalı, güncelleme dosyası en fazla 10 MB; httpStart sadece https; FilesProvider sadece önbellek/out klasörünü verir; mikrofon dışında izin verilmez ve `YYUTT_CONDUIT_APP` işaretini içermeli.
- Depo herkese açık: kişisel yol, anahtar, şifre yazma.
