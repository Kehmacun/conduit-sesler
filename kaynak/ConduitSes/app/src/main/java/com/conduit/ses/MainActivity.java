package com.conduit.ses;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.database.Cursor;
import android.util.Base64;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * YYUTT Conduit kabuğu.
 * Arayüz ve ses motoru index.html'de. Uygulama açılınca GitHub'daki uygulama/index.html'e bakar;
 * yeni sürüm varsa indirir ve kullanıcıya "Yeni sürüm hazır" der. İndirilen sürüm açılmazsa
 * otomatik olarak APK'nın içindeki sürüme döner.
 */
public class MainActivity extends Activity {

    // Uzaktan güncelleme adresi: bu dosyayı GitHub'da değiştirince tüm telefonlar güncellenir.
    private static final String APP_URL =
            "https://raw.githubusercontent.com/Kehmacun/conduit-sesler/main/uygulama/index.html";
    private static final String MARKER = "YYUTT_CONDUIT_APP";
    private static final String BASE_URL = "https://conduit.local/";
    private static final int PICK_AUDIO = 42;
    private static final int MAX_SHARE = 40 * 1024 * 1024;
    private static final int MAX_APP = 3 * 1024 * 1024;
    private static final String HOST = "conduit.local";

    private WebView web;
    private ValueCallback<Uri[]> pending;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean ready = false;
    private boolean usingCached = false;
    private String loadedVersion = "";
    private volatile String pendingVersion = "";
    private long lastCheck = 0;
    private final List<Uri> shared = new ArrayList<>();

    private File cachedFile() { return new File(getFilesDir(), "app.html"); }
    private File newFile() { return new File(getFilesDir(), "app_new.html"); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);

        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        // Güvenlik: sayfa cihazdaki dosyalara adresle erişemesin (ses seçme penceresi yine çalışır).
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setTextZoom(100);
        web.addJavascriptInterface(new Bridge(), "Android");
        web.setWebViewClient(new WebViewClient() {
            // Güvenlik: uygulama penceresi başka bir sayfaya gidemez (Android köprüsüne sadece bizim sayfamız erişir).
            // Dış bağlantılar telefonun tarayıcısında açılır.
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                String sc = u.getScheme();
                if (("https".equals(sc) || "http".equals(sc)) && !HOST.equals(u.getHost())) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
                }
                return true;
            }
            // conduit.local gerçek bir adres değil; ağdaki biri bu adı taklit edemesin diye hiçbir isteği dışarı çıkarma.
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                if (HOST.equals(req.getUrl().getHost()))
                    return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", null, new ByteArrayInputStream(new byte[0]));
                return null;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (pending != null) pending.onReceiveValue(null);
                pending = callback;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("audio/*");
                i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                try {
                    startActivityForResult(Intent.createChooser(i, "Ses dosyası seç"), PICK_AUDIO);
                } catch (Exception e) {
                    pending.onReceiveValue(null);
                    pending = null;
                    return false;
                }
                return true;
            }
        });

        // Bir önceki açılışta indirilip uygulanmamış güncelleme varsa şimdi uygula.
        File nf = newFile();
        if (nf.exists()) {
            File cf = cachedFile();
            cf.delete();
            nf.renameTo(cf);
        }
        takeShared(getIntent());
        loadPage();
        checkUpdate();
    }

    private void loadPage() {
        ready = false;
        String html = null;
        File cf = cachedFile();
        if (cf.exists()) {
            html = readFile(cf);
            if (html != null && !html.contains(MARKER)) html = null;
        }
        usingCached = html != null;
        if (html == null) html = readAsset("index.html");
        loadedVersion = versionOf(html);
        pendingVersion = "";
        web.loadDataWithBaseURL(BASE_URL, html, "text/html", "utf-8", null);
        // Bozuk bir güncelleme 10 saniyede açılmazsa yerleşik sürüme dön.
        final boolean cached = usingCached;
        ui.postDelayed(() -> {
            if (!ready && cached) {
                cachedFile().delete();
                loadPage();
            }
        }, 10000);
    }

    private static String versionOf(String html) {
        if (html == null) return "";
        Matcher m = Pattern.compile("const VERSION='([^']*)'").matcher(html);
        return m.find() ? m.group(1) : "";
    }

    private void checkUpdate() {
        lastCheck = System.currentTimeMillis();
        new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(APP_URL + "?t=" + System.currentTimeMillis()).openConnection();
                c.setConnectTimeout(10000);
                c.setReadTimeout(20000);
                c.setUseCaches(false);
                if (c.getResponseCode() != 200) return;
                if (c.getContentLength() > MAX_APP) return;
                String html = new String(readAll(c.getInputStream()), StandardCharsets.UTF_8);
                if (html.length() > MAX_APP || !html.contains(MARKER)) return;
                String v = versionOf(html);
                if (v.isEmpty() || v.equals(loadedVersion)) return;
                try (FileOutputStream out = new FileOutputStream(newFile())) {
                    out.write(html.getBytes(StandardCharsets.UTF_8));
                }
                pendingVersion = v;
                final String js = "window.__update&&window.__update(" + quote(v) + ")";
                ui.post(() -> web.evaluateJavascript(js, null));
            } catch (Exception ignored) {
            }
        }).start();
    }

    private static String quote(String s) {
        return "'" + s.replace("\\", "\\\\").replace("'", "\\'") + "'";
    }

    // ---------- Paylaş menüsünden gelen sesler ----------
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (takeShared(intent) && ready) web.evaluateJavascript("window.__shared&&window.__shared()", null);
    }

    private boolean takeShared(Intent in) {
        if (in == null) return false;
        String a = in.getAction();
        boolean got = false;
        if (Intent.ACTION_SEND.equals(a)) {
            Uri u = in.getParcelableExtra(Intent.EXTRA_STREAM);
            if (u != null) { shared.add(u); got = true; }
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(a)) {
            ArrayList<Uri> us = in.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (us != null) { shared.addAll(us); got = !us.isEmpty(); }
        }
        if (got) in.setAction(Intent.ACTION_MAIN);
        return got;
    }

    private String nameOf(Uri u) {
        try (Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) {
        }
        String p = u.getLastPathSegment();
        return p == null ? "ses" : p;
    }

    private class Bridge {
        @JavascriptInterface public void ready() { ready = true; }
        @JavascriptInterface public String version() { return loadedVersion; }
        @JavascriptInterface public boolean cached() { return usingCached; }
        @JavascriptInterface public void checkUpdate() { MainActivity.this.checkUpdate(); }
        @JavascriptInterface public String pendingUpdate() { return pendingVersion; }
        @JavascriptInterface public void applyUpdate() {
            ui.post(() -> {
                File nf = newFile();
                if (nf.exists()) { File cf = cachedFile(); cf.delete(); nf.renameTo(cf); }
                loadPage();
            });
        }
        @JavascriptInterface public void resetApp() {
            ui.post(() -> { cachedFile().delete(); newFile().delete(); loadPage(); });
        }
        @JavascriptInterface public int sharedCount() { return shared.size(); }
        @JavascriptInterface public String sharedName(int i) { return i < shared.size() ? nameOf(shared.get(i)) : ""; }
        @JavascriptInterface public String sharedMime(int i) {
            if (i >= shared.size()) return "";
            String m = getContentResolver().getType(shared.get(i));
            return m == null ? "audio/*" : m;
        }
        @JavascriptInterface public String sharedData(int i) {
            if (i >= shared.size()) return "";
            try (InputStream in = getContentResolver().openInputStream(shared.get(i))) {
                byte[] b = readAll(in);
                if (b.length > MAX_SHARE) return "TOO_BIG";
                return Base64.encodeToString(b, Base64.NO_WRAP);
            } catch (Exception e) {
                return "";
            }
        }
        @JavascriptInterface public void clearShared() { shared.clear(); }
    }

    // ---------- yardımcılar ----------
    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toByteArray();
    }

    private String readFile(File f) {
        try (InputStream in = new java.io.FileInputStream(f)) {
            return new String(readAll(in), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    private String readAsset(String name) {
        try (InputStream in = getAssets().open(name)) {
            return new String(readAll(in), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "<h1>index.html okunamadı</h1>";
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_AUDIO || pending == null) return;
        Uri[] result = null;
        if (resultCode == RESULT_OK && data != null) {
            ClipData clip = data.getClipData();
            if (clip != null && clip.getItemCount() > 0) {
                result = new Uri[clip.getItemCount()];
                for (int i = 0; i < clip.getItemCount(); i++) result[i] = clip.getItemAt(i).getUri();
            } else if (data.getData() != null) {
                result = new Uri[]{data.getData()};
            }
        }
        pending.onReceiveValue(result);
        pending = null;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        web.evaluateJavascript("(window.__back&&window.__back())?'1':'0'", value -> {
            if (value == null || !value.contains("1")) MainActivity.super.onBackPressed();
        });
    }

    // Uygulama arka plandan dönünce de güncellemeye bak (en fazla dakikada bir).
    @Override
    protected void onResume() {
        super.onResume();
        if (System.currentTimeMillis() - lastCheck > 60000) checkUpdate();
    }

    @Override
    protected void onDestroy() {
        if (web != null) web.destroy();
        super.onDestroy();
    }
}
