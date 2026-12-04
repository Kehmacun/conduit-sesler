# Conduit Ses — Android ses paneli

Ana ekranda oyun klasörleri var, birine dokununca o oyunun ses butonları açılıyor.
Sesler GitHub'daki bir depodan geliyor: depoya dosya yüklediğinde, uygulamanın kurulu olduğu
bütün telefonlar en geç 45 saniye içinde (ya da "Güncelle"ye basınca hemen) yeni sesi indiriyor.
İndirilen sesler telefonda saklandığı için salonda internet olmasa da çalıyor.

## 1) Ses deposunu bir kez kur (5 dakika)
1. github.com → sağ üstteki + → New repository
2. Ad: conduit-sesler · **Public** seç · "Add a README file" kutusunu işaretle · Create
3. Depo adresi şöyle olur: KULLANICIADIN/conduit-sesler — bunu bir kenara not al.

## 2) Ses yükleme (yönetmen ses attığında, yaklaşık 30 saniye)
Klasör düzeni:

    conduit-sesler/
      Conduit/                     ← her oyun için bir klasör (ana ekrandaki klasör butonları)
        01 Giriş müziği.mp3        ← oyun klasöründeki tek bir dosya = tek sesli bir buton
        02 Kurt uluma/             ← alt klasör = buton; içindeki tüm dosyalar o butonun havuzu
          uluma1.mp3                  (basınca içlerinden biri rastgele çalar)
          uluma2.mp3
        03 Rüzgar döngü/           ← adında "döngü" geçerse döngüde ve aç/kapa çalışır
          ruzgar.mp3
      Hamlet/
        ...

- Baştaki "01 ", "02 " sadece sıralama için kullanılıyor, uygulamada görünmüyor.
- **Bilgisayarda:** depoyu aç → oyunun klasörüne gir → Add file → Upload files → dosyayı sürükle → Commit changes.
  Klasörleri de sürükleyebilirsin, GitHub klasör yapısını korur. Yeni bir oyun açmak için bilgisayarındaki "Hamlet" klasörünü olduğu gibi sürüklemen yeter.
- **Telefonda:** tarayıcıda github.com → depo → klasöre gir → Add file → Upload files.
- Ses silmek için: dosyayı aç → çöp kutusu simgesi → Commit.
- Desteklenen biçimler: mp3, wav, ogg, m4a, aac, flac, opus.

Uygulamada fade in/out, döngü, renk ve ses seviyesi her buton için Düzenle'den ayarlanıyor.
Bu ayarlar her telefonda ayrı ayrı saklanıyor.

## 3) Depo adını uygulamaya yaz (derlemeden önce)
app/src/main/assets/index.html dosyasında şu satırı bul:

    const REPO_DEFAULT='';

ve kendi deponla değiştir:

    const REPO_DEFAULT='KULLANICIADIN/conduit-sesler';

Böylece ekipteki kimse bir şey yazmak zorunda kalmaz. İstersen uygulamadaki Ayarlar'dan da değiştirilebilir.

## 4) APK yap
**Android Studio ile:** Open → bu ConduitSes klasörü → Build → Build App Bundle(s) / APK(s) → Build APK(s)
→ app/build/outputs/apk/debug/app-debug.apk dosyasını telefonlara gönder ve kur.
(İlk açılışta Gradle kendini indirir. Bu biraz sürer.)

Uygulamanın kendisini değiştirmediğin sürece APK'yı yeniden kurmaya gerek yok, sesler kendiliğinden güncellenir.

## Dosyalar
- app/src/main/assets/index.html → arayüz, ses motoru ve GitHub senkronu
- app/src/main/java/com/conduit/ses/MainActivity.java → uygulama kabuğu (ekran açık kalır, dosya seçici, geri tuşu)
