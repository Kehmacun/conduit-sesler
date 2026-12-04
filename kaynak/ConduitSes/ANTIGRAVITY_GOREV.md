# Antigravity görevi: YYUTT Conduit 2.1'i derle

Bu klasör, daha önce derlediğin ConduitSes projesinin yeni sürümü (2.1).
Yenilikler: internet izni (eksikti, "internet yok" hatası bundandı), uygulama adı "YYUTT Conduit",
her sese özel ayarlar, ses bölümü seçme, uzun dosyalar için bellek dostu çalma ve diğer arayüz geliştirmeleri. REPO_DEFAULT zaten 'Kehmacun/conduit-sesler'.

Yapılacaklar:
1. Bu klasördeki dosyaları eski ConduitSes klasörünün (C:\Users\cbrgt\Downloads\yyutt_soundboard\ConduitSes)
   üzerine kopyala. Eski klasördeki local.properties, gradlew, gradlew.bat ve gradle/wrapper/gradle-wrapper.jar dosyalarını SİLME, olduğu gibi bırak.
2. app/src/main/AndroidManifest.xml içinde INTERNET izninin olduğunu doğrula.
3. `.\gradlew.bat assembleDebug` çalıştır. Hata çıkarsa düzelt, ama uygulamanın davranışını ve index.html'in arayüzünü değiştirme.
4. APK'yı proje köküne YYUTT-Conduit.apk adıyla kopyala.
5. Yaptıklarını docs/rapor.md dosyasına kısaca ekle.

Not: Aynı bilgisayarda aynı debug anahtarıyla derlendiği için yeni APK, telefondaki eski uygulamanın üzerine kurulabilir.
