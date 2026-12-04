
## Güvenlik kuralları (bozma)
- `uygulama/index.html` başındaki Content-Security-Policy: sadece satır içi script/stil; ağ yalnızca api.github.com ve raw.githubusercontent.com.
  Dışarıdan script/kütüphane ekleme; gerekiyorsa koda göm.
- Kullanıcıdan/GitHub'dan gelen her metin (buton, klasör, dosya adı) `esc()` ile ya da textContent ile basılır.
- Java kabuk: WebView başka sayfaya gidemez (dış bağlantılar tarayıcıda açılır), conduit.local istekleri dışarı çıkmaz,
  file:// erişimi kapalı, güncelleme dosyası en fazla 3 MB ve `YYUTT_CONDUIT_APP` işaretini içermeli.
- Depo herkese açık: kişisel yol, anahtar, şifre yazma.
