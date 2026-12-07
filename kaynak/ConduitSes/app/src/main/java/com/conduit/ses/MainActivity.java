package com.conduit.ses;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Vibrator;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * YYUTT Conduit kabuğu (köprü API 2).
 *
 * Arayüz ve ses motoru index.html'de; GitHub'dan uzaktan güncellenir. Bu kabuk bilerek "genel amaçlı"
 * tutuldu: dosya alma/verme, ağ, mikrofon, tuşlar, arka planda çalma gibi yetenekleri index.html'e açar,
 * böylece yeni özellikler APK değiştirmeden eklenebilir. Yeni yetenek eklerken API sayısını artır.
 *
 * Olaylar sayfaya window.__native({type:...}) ile bildirilir.
 */
public class MainActivity extends Activity {

    static final int API = 2;
    // Uzaktan güncelleme adresi: bu dosyayı GitHub'da değiştirince tüm telefonlar güncellenir.
    private static final String APP_URL =
            "https://raw.githubusercontent.com/Kehmacun/conduit-sesler/main/uygulama/index.html";
    private static final String MARKER = "YYUTT_CONDUIT_APP";
    private static final String BASE_URL = "https://conduit.local/";
    private static final String HOST = "conduit.local";
    private static final int PICK_FILE = 42, SAVE_AS = 43, PERM_MIC = 50, PERM_ASK = 51;
    private static final int MAX_SHARE = 40 * 1024 * 1024;       // eski sharedData() için
    private static final int MAX_APP = 10 * 1024 * 1024;         // index.html üst sınırı
    private static final int MAX_CHUNK = 4 * 1024 * 1024;        // blobRead parça üst sınırı
    private static final long MAX_HTTP = 500L * 1024 * 1024;     // indirme üst sınırı

    private WebView web;
    private ValueCallback<Uri[]> pending;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean ready = false;
    private boolean usingCached = false;
    private String loadedVersion = "";
    private volatile String pendingVersion = "";
    private long lastCheck = 0;

    // Paylaş / Aç ile gelenler
    private final List<Uri> shared = new ArrayList<>();
    private final List<String> sharedIds = new ArrayList<>();
    private String sharedText = "";

    // Okunabilir veri kaynakları (paylaşılan dosyalar, indirmeler)
    private static class Blob { Uri uri; File file; String name = "dosya"; String mime = ""; long size = -1; }
    private final Map<String, Blob> blobs = new HashMap<>();
    private final Map<String, File> outs = new HashMap<>();
    private final Set<String> cancelled = new HashSet<>();
    private int seq = 0;
    private String curId = null; private InputStream curIn = null; private long curPos = 0;
    private String saveAsId = null;

    private PermissionRequest pendingPerm;
    private boolean capVolume = false, capMedia = false;

    private File cachedFile() { return new File(getFilesDir(), "app.html"); }
    private File newFile() { return new File(getFilesDir(), "app_new.html"); }
    static File outRoot(Context c) { return new File(c.getCacheDir(), "out"); }
    private File httpRoot() { return new File(getCacheDir(), "http"); }
    private synchronized String nid(String p) { return p + (++seq); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        // Eski oturumdan kalan geçici dosyaları temizle.
        deleteTree(outRoot(this));
        deleteTree(httpRoot());

        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        // Güvenlik: sayfa cihazdaki dosyalara adresle erişemesin (dosya seçme penceresi yine çalışır).
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setTextZoom(100);
        // Ekran kapalıyken / uygulama arkadayken de sayfa öncelikli kalsın (ses kesilmesin).
        if (Build.VERSION.SDK_INT >= 26) web.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        web.addJavascriptInterface(new Bridge(), "Android");
        web.setWebViewClient(new WebViewClient() {
            // Güvenlik: uygulama penceresi başka bir sayfaya gidemez (Android köprüsüne sadece bizim sayfamız erişir).
            // Dış bağlantılar telefonun tarayıcısında açılır.
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                String sc = u.getScheme();
                if (("https".equals(sc) || "http".equals(sc)) && !HOST.equals(u.getHost())) openExternal(u);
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
                // Sayfadaki accept="..." neyse onu kullan (audio/*, .conduit, image/* ...).
                List<String> types = new ArrayList<>();
                boolean any = false;
                if (params != null && params.getAcceptTypes() != null) for (String t : params.getAcceptTypes()) {
                    if (t == null) continue;
                    for (String x : t.split(",")) {
                        x = x.trim();
                        if (x.isEmpty()) continue;
                        if (x.startsWith(".") || !x.contains("/")) any = true; else types.add(x);
                    }
                }
                if (any || types.isEmpty()) i.setType("*/*");
                else if (types.size() == 1) i.setType(types.get(0));
                else { i.setType("*/*"); i.putExtra(Intent.EXTRA_MIME_TYPES, types.toArray(new String[0])); }
                i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params != null && params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);
                try {
                    startActivityForResult(Intent.createChooser(i, "Dosya seç"), PICK_FILE);
                } catch (Exception e) {
                    pending.onReceiveValue(null);
                    pending = null;
                    return false;
                }
                return true;
            }

            // Mikrofon (getUserMedia): sadece ses kaydına izin verilir, kamera yok.
            @Override
            public void onPermissionRequest(PermissionRequest r) {
                boolean audio = false;
                for (String res : r.getResources()) if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(res)) audio = true;
                if (!audio || !HOST.equals(r.getOrigin().getHost())) { r.deny(); return; }
                if (hasPerm(Manifest.permission.RECORD_AUDIO)) {
                    r.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
                } else {
                    if (pendingPerm != null) pendingPerm.deny();
                    pendingPerm = r;
                    if (Build.VERSION.SDK_INT >= 23) requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, PERM_MIC);
                    else r.deny();
                }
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
                String html = new String(readAll(c.getInputStream(), MAX_APP + 1), StandardCharsets.UTF_8);
                if (html.length() > MAX_APP || !html.contains(MARKER)) return;
                String v = versionOf(html);
                if (v.isEmpty() || v.equals(loadedVersion)) return;
                try (FileOutputStream out = new FileOutputStream(newFile())) {
                    out.write(html.getBytes(StandardCharsets.UTF_8));
                }
                pendingVersion = v;
                js("window.__update&&window.__update(" + JSONObject.quote(v) + ")");
            } catch (Exception ignored) {
            }
        }).start();
    }

    private void js(String code) {
        ui.post(() -> { if (web != null) web.evaluateJavascript(code, null); });
    }

    private void emit(JSONObject o) {
        js("window.__native&&window.__native(" + o.toString() + ")");
    }

    private boolean hasPerm(String p) {
        return Build.VERSION.SDK_INT < 23 || checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
    }

    private void openExternal(Uri u) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, u);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception ignored) { }
    }

    // ---------- Paylaş / Aç menüsünden gelenler ----------
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (takeShared(intent) && ready) js("window.__shared&&window.__shared()");
    }

    private void addShared(Uri u) {
        if (u == null) return;
        shared.add(u);
        Blob b = new Blob();
        b.uri = u;
        b.name = nameOf(u);
        String m = null;
        try { m = getContentResolver().getType(u); } catch (Exception ignored) { }
        b.mime = m == null ? "" : m;
        b.size = sizeOf(u);
        String id = nid("s");
        synchronized (blobs) { blobs.put(id, b); }
        sharedIds.add(id);
    }

    private boolean takeShared(Intent in) {
        if (in == null) return false;
        String a = in.getAction();
        int before = shared.size();
        boolean txt = false;
        if (Intent.ACTION_SEND.equals(a)) {
            Uri u = in.getParcelableExtra(Intent.EXTRA_STREAM);
            if (u != null) addShared(u);
            else {
                CharSequence t = in.getCharSequenceExtra(Intent.EXTRA_TEXT);
                if (t != null && t.length() > 0) { sharedText = t.toString(); txt = true; }
            }
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(a)) {
            ArrayList<Uri> us = in.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (us != null) for (Uri u : us) addShared(u);
        } else if (Intent.ACTION_VIEW.equals(a)) {
            addShared(in.getData());
        }
        boolean got = txt || shared.size() > before;
        if (got) { in.setAction(Intent.ACTION_MAIN); in.setData(null); }
        return got;
    }

    private String nameOf(Uri u) {
        try (Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) { String n = c.getString(0); if (n != null) return n; }
        } catch (Exception ignored) {
        }
        String p = u.getLastPathSegment();
        return p == null ? "dosya" : p;
    }

    private long sizeOf(Uri u) {
        try (Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getLong(0);
        } catch (Exception ignored) {
        }
        return -1;
    }

    private InputStream openBlob(Blob b) throws Exception {
        if (b.file != null) return new FileInputStream(b.file);
        return getContentResolver().openInputStream(b.uri);
    }

    private void closeCur() {
        try { if (curIn != null) curIn.close(); } catch (Exception ignored) { }
        curIn = null; curId = null; curPos = 0;
    }

    private static String sanitize(String n) {
        if (n == null) n = "";
        n = n.replaceAll("[\\\\/:*?\"<>|\\x00-\\x1f]", "_").trim();
        if (n.isEmpty() || n.equals(".") || n.equals("..")) n = "dosya";
        return n.length() > 120 ? n.substring(n.length() - 120) : n;
    }

    // ---------- Sayfaya açılan köprü ----------
    private class Bridge {
        // Temel
        @JavascriptInterface public void ready() { ready = true; }
        @JavascriptInterface public int api() { return API; }
        @JavascriptInterface public String info() {
            try {
                JSONObject o = new JSONObject();
                o.put("api", API);
                o.put("sdk", Build.VERSION.SDK_INT);
                o.put("model", Build.MANUFACTURER + " " + Build.MODEL);
                try {
                    android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
                    o.put("versionName", pi.versionName);
                    o.put("versionCode", Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode);
                } catch (Exception ignored) { }
                o.put("caps", new JSONArray(new String[]{"update", "shared", "blob", "out", "saveAs", "http", "openUrl",
                        "clipboard", "vibrate", "screen", "orientation", "keys", "keepAlive", "mic", "permissions", "text", "minimize"}));
                return o.toString();
            } catch (Exception e) { return "{}"; }
        }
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

        // Paylaşılanlar (eski API — 3.0.x sayfaları için korunuyor)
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
                byte[] b = readAll(in, MAX_SHARE + 1);
                if (b.length > MAX_SHARE) return "TOO_BIG";
                return Base64.encodeToString(b, Base64.NO_WRAP);
            } catch (Exception e) {
                return "";
            }
        }
        @JavascriptInterface public void clearShared() {
            shared.clear();
            synchronized (blobs) { for (String id : sharedIds) blobs.remove(id); }
            sharedIds.clear();
            sharedText = "";
            closeCur();
        }
        // Yeni API: paylaşılan dosyalar blob kimliği olarak; paylaşılan metin (ör. bağlantı)
        @JavascriptInterface public String sharedIds() { return new JSONArray(sharedIds).toString(); }
        @JavascriptInterface public String sharedText() { return sharedText; }

        // Blob: parça parça okuma (büyük dosyalar belleği doldurmasın)
        @JavascriptInterface public String blobInfo(String id) {
            Blob b; synchronized (blobs) { b = blobs.get(id); }
            if (b == null) return "";
            try {
                JSONObject o = new JSONObject();
                o.put("name", b.name); o.put("mime", b.mime); o.put("size", b.file != null ? b.file.length() : b.size);
                return o.toString();
            } catch (Exception e) { return ""; }
        }
        /** off konumundan len bayt okur, base64 döner. Dosya bittiyse "" döner, hata varsa "ERR". */
        @JavascriptInterface public synchronized String blobRead(String id, double off, int len) {
            Blob b; synchronized (blobs) { b = blobs.get(id); }
            if (b == null) return "ERR";
            long o = (long) off;
            len = Math.max(1, Math.min(len, MAX_CHUNK));
            try {
                if (!id.equals(curId) || o != curPos || curIn == null) {
                    closeCur();
                    curIn = openBlob(b);
                    long left = o;
                    while (left > 0) {
                        long k = curIn.skip(left);
                        if (k <= 0) { if (curIn.read() < 0) break; k = 1; }
                        left -= k;
                    }
                    curId = id; curPos = o;
                }
                byte[] buf = new byte[len];
                int got = 0;
                while (got < len) {
                    int n = curIn.read(buf, got, len - got);
                    if (n < 0) break;
                    got += n;
                }
                curPos += got;
                if (got == 0) return "";
                return Base64.encodeToString(buf, 0, got, Base64.NO_WRAP);
            } catch (Exception e) {
                closeCur();
                return "ERR";
            }
        }
        @JavascriptInterface public void blobDrop(String id) {
            Blob b; synchronized (blobs) { b = blobs.remove(id); }
            if (id.equals(curId)) closeCur();
            if (b != null && b.file != null) b.file.delete();
        }

        // Dışarı dosya verme: outBegin → outWrite (base64 parçalar) → outShare / outSaveAs
        @JavascriptInterface public String outBegin(String name) {
            String id = nid("o");
            File dir = new File(outRoot(MainActivity.this), id);
            dir.mkdirs();
            File f = new File(dir, sanitize(name));
            try { new FileOutputStream(f).close(); } catch (Exception e) { return ""; }
            synchronized (outs) { outs.put(id, f); }
            return id;
        }
        @JavascriptInterface public boolean outWrite(String id, String b64) {
            File f; synchronized (outs) { f = outs.get(id); }
            if (f == null) return false;
            try (FileOutputStream out = new FileOutputStream(f, true)) {
                out.write(Base64.decode(b64, Base64.DEFAULT));
                return true;
            } catch (Exception e) { return false; }
        }
        @JavascriptInterface public boolean outShare(String id, String mime, String title) {
            File f; synchronized (outs) { f = outs.get(id); }
            if (f == null) return false;
            final Uri u = FilesProvider.uriFor(f);
            final String m = mime == null || mime.isEmpty() ? "application/octet-stream" : mime;
            ui.post(() -> {
                try {
                    Intent i = new Intent(Intent.ACTION_SEND);
                    i.setType(m);
                    i.putExtra(Intent.EXTRA_STREAM, u);
                    i.setClipData(ClipData.newRawUri(f.getName(), u));
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(i, title == null || title.isEmpty() ? "Paylaş" : title));
                } catch (Exception e) { toastEvent("Paylaşılamadı"); }
            });
            return true;
        }
        @JavascriptInterface public boolean outSaveAs(String id, String mime) {
            File f; synchronized (outs) { f = outs.get(id); }
            if (f == null) return false;
            final String m = mime == null || mime.isEmpty() ? "application/octet-stream" : mime;
            ui.post(() -> {
                try {
                    saveAsId = id;
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType(m);
                    i.putExtra(Intent.EXTRA_TITLE, f.getName());
                    startActivityForResult(i, SAVE_AS);
                } catch (Exception e) { saveAsId = null; savedEvent(id, false); }
            });
            return true;
        }
        @JavascriptInterface public void outDrop(String id) {
            File f; synchronized (outs) { f = outs.remove(id); }
            if (f != null) deleteTree(f.getParentFile());
        }

        // Ağ: CORS'a takılmadan indirme. Sonuç __native({type:'http',id,...}); gövde blobRead(id,...) ile okunur.
        @JavascriptInterface public String httpStart(String reqJson) {
            final String id = nid("h");
            new Thread(() -> doHttp(id, reqJson)).start();
            return id;
        }
        @JavascriptInterface public void httpCancel(String id) { synchronized (cancelled) { cancelled.add(id); } }

        // Diğer
        @JavascriptInterface public void openUrl(String url) {
            try {
                Uri u = Uri.parse(url);
                String sc = u.getScheme() == null ? "" : u.getScheme().toLowerCase();
                if (sc.equals("https") || sc.equals("http") || sc.equals("mailto") || sc.equals("tel") || sc.equals("whatsapp") || sc.equals("market"))
                    openExternal(u);
            } catch (Exception ignored) { }
        }
        @JavascriptInterface public void clipSet(String t) {
            ui.post(() -> {
                try {
                    ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("YYUTT Conduit", t));
                } catch (Exception ignored) { }
            });
        }
        @JavascriptInterface public String clipGet() {
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                ClipData c = cm.getPrimaryClip();
                if (c == null || c.getItemCount() == 0) return "";
                CharSequence t = c.getItemAt(0).coerceToText(MainActivity.this);
                return t == null ? "" : t.toString();
            } catch (Exception e) { return ""; }
        }
        @SuppressWarnings("deprecation")
        @JavascriptInterface public void vibrate(int ms) {
            try { Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE); if (v != null) v.vibrate(Math.max(1, Math.min(ms, 2000))); } catch (Exception ignored) { }
        }
        @JavascriptInterface public void keepScreen(boolean on) {
            ui.post(() -> {
                if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            });
        }
        /** "auto", "portrait", "landscape" */
        @JavascriptInterface public void setOrientation(String m) {
            ui.post(() -> setRequestedOrientation("portrait".equals(m) ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                    : "landscape".equals(m) ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED));
        }
        /** Ses tuşları / kulaklık-pedal medya tuşları sayfaya gelsin: window.__key(kod, basıldıMı). */
        @JavascriptInterface public void captureKeys(boolean volume, boolean media) { capVolume = volume; capMedia = media; }
        /** Ekran kilitliyken / başka uygulamaya geçince de çalmaya devam etsin (bildirim gösterir). */
        @JavascriptInterface public void keepAlive(boolean on, String text) {
            ui.post(() -> {
                try {
                    Intent i = new Intent(MainActivity.this, KeepAliveService.class);
                    if (on) {
                        i.putExtra("text", text == null ? "" : text);
                        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
                    } else stopService(i);
                } catch (Exception ignored) { }
            });
        }
        /** "mic" ya da "notify" iznini sor; sonuç __native({type:'perm',name,granted}). */
        @JavascriptInterface public void askPermission(String name) {
            ui.post(() -> {
                String p = permName(name);
                if (p == null || hasPerm(p) || Build.VERSION.SDK_INT < 23) { permEvent(name, p == null || hasPerm(p)); return; }
                requestPermissions(new String[]{p}, PERM_ASK);
            });
        }
        @JavascriptInterface public boolean hasPermission(String name) { String p = permName(name); return p == null || hasPerm(p); }
        @JavascriptInterface public void minimize() { ui.post(() -> moveTaskToBack(true)); }
    }

    private static String permName(String n) {
        if ("mic".equals(n)) return Manifest.permission.RECORD_AUDIO;
        if ("notify".equals(n)) return Build.VERSION.SDK_INT >= 33 ? Manifest.permission.POST_NOTIFICATIONS : null;
        return null;
    }

    private void permEvent(String name, boolean ok) {
        try { JSONObject o = new JSONObject(); o.put("type", "perm"); o.put("name", name); o.put("granted", ok); emit(o); } catch (Exception ignored) { }
    }

    private void savedEvent(String id, boolean ok) {
        try { JSONObject o = new JSONObject(); o.put("type", "saved"); o.put("id", id); o.put("ok", ok); emit(o); } catch (Exception ignored) { }
    }

    private void toastEvent(String msg) {
        try { JSONObject o = new JSONObject(); o.put("type", "toast"); o.put("text", msg); emit(o); } catch (Exception ignored) { }
    }

    private boolean isCancelled(String id) { synchronized (cancelled) { return cancelled.contains(id); } }

    private void doHttp(String id, String reqJson) {
        JSONObject ev = new JSONObject();
        File f = null;
        try {
            ev.put("type", "http"); ev.put("id", id);
            JSONObject r = new JSONObject(reqJson);
            String url = r.getString("url");
            Uri pu = Uri.parse(url);
            if (!"https".equalsIgnoreCase(pu.getScheme())) throw new Exception("Sadece https bağlantıları");
            long max = Math.min(r.optLong("maxBytes", MAX_HTTP), MAX_HTTP);
            String method = r.optString("method", "GET").toUpperCase();
            HttpURLConnection c = null;
            int redirects = 0;
            while (true) {
                c = (HttpURLConnection) new URL(url).openConnection();
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                c.setRequestMethod(method);
                c.setRequestProperty("User-Agent", "YYUTT-Conduit/" + API + " (Android)");
                JSONObject h = r.optJSONObject("headers");
                if (h != null) for (Iterator<String> it = h.keys(); it.hasNext(); ) { String k = it.next(); c.setRequestProperty(k, h.getString(k)); }
                byte[] body = null;
                if (r.has("bodyB64")) body = Base64.decode(r.getString("bodyB64"), Base64.DEFAULT);
                else if (r.has("body")) body = r.getString("body").getBytes(StandardCharsets.UTF_8);
                if (body != null && !method.equals("GET")) {
                    c.setDoOutput(true);
                    try (OutputStream os = c.getOutputStream()) { os.write(body); }
                }
                int code = c.getResponseCode();
                if (code >= 300 && code < 400 && c.getHeaderField("Location") != null && redirects++ < 8) {
                    url = new URL(new URL(url), c.getHeaderField("Location")).toString();
                    if (!url.toLowerCase().startsWith("https:")) throw new Exception("Güvensiz yönlendirme");
                    c.disconnect();
                    if (code == 303) method = "GET";
                    continue;
                }
                break;
            }
            int code = c.getResponseCode();
            ev.put("status", code);
            ev.put("url", url);
            String mime = c.getContentType() == null ? "" : c.getContentType();
            ev.put("mime", mime);
            JSONObject hs = new JSONObject();
            for (Map.Entry<String, List<String>> e : c.getHeaderFields().entrySet())
                if (e.getKey() != null && !e.getValue().isEmpty()) hs.put(e.getKey().toLowerCase(), e.getValue().get(0));
            ev.put("headers", hs);
            long total = c.getContentLengthLong();
            if (total > max) throw new Exception("Dosya çok büyük");
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            File dir = httpRoot(); dir.mkdirs();
            f = new File(dir, id);
            long done = 0, lastEv = 0;
            if (in != null) try (InputStream is = in; FileOutputStream out = new FileOutputStream(f)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = is.read(buf)) > 0) {
                    if (isCancelled(id)) throw new Exception("İptal edildi");
                    done += n;
                    if (done > max) throw new Exception("Dosya çok büyük");
                    out.write(buf, 0, n);
                    if (done - lastEv > 512 * 1024) {
                        lastEv = done;
                        JSONObject p = new JSONObject();
                        p.put("type", "progress"); p.put("id", id); p.put("done", done); p.put("total", total);
                        emit(p);
                    }
                }
            } else new FileOutputStream(f).close();
            Blob b = new Blob();
            b.file = f;
            String fname = pu.getLastPathSegment();
            String cd = c.getHeaderField("Content-Disposition");
            if (cd != null) { Matcher m = Pattern.compile("filename\\*?=(?:UTF-8'')?\"?([^\";]+)").matcher(cd); if (m.find()) fname = Uri.decode(m.group(1)); }
            b.name = sanitize(fname == null ? "indirilen" : fname);
            b.mime = mime;
            b.size = done;
            synchronized (blobs) { blobs.put(id, b); }
            ev.put("size", done);
            ev.put("name", b.name);
            ev.put("ok", code >= 200 && code < 300);
        } catch (Exception e) {
            if (f != null) f.delete();
            try { ev.put("ok", false); ev.put("error", e.getMessage() == null ? e.toString() : e.getMessage()); } catch (Exception ignored) { }
        } finally {
            synchronized (cancelled) { cancelled.remove(id); }
        }
        emit(ev);
    }

    // ---------- Tuşlar ----------
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean vol = k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN;
        boolean media = k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PAUSE
                || k == KeyEvent.KEYCODE_MEDIA_NEXT || k == KeyEvent.KEYCODE_MEDIA_PREVIOUS || k == KeyEvent.KEYCODE_MEDIA_STOP
                || k == KeyEvent.KEYCODE_HEADSETHOOK;
        if ((vol && capVolume) || (media && capMedia)) {
            if (e.getRepeatCount() == 0 && (e.getAction() == KeyEvent.ACTION_DOWN || e.getAction() == KeyEvent.ACTION_UP))
                js("window.__key&&window.__key(" + k + "," + (e.getAction() == KeyEvent.ACTION_DOWN) + ")");
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    // ---------- yardımcılar ----------
    private static byte[] readAll(InputStream in, int limit) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > limit) break;
        }
        return out.toByteArray();
    }

    static void deleteTree(File f) {
        if (f == null || !f.exists()) return;
        File[] ch = f.listFiles();
        if (ch != null) for (File c : ch) deleteTree(c);
        f.delete();
    }

    private String readFile(File f) {
        try (InputStream in = new FileInputStream(f)) {
            return new String(readAll(in, Integer.MAX_VALUE - 16), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    private String readAsset(String name) {
        try (InputStream in = getAssets().open(name)) {
            return new String(readAll(in, Integer.MAX_VALUE - 16), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "<h1>index.html okunamadı</h1>";
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == SAVE_AS) {
            final String id = saveAsId;
            saveAsId = null;
            if (id == null) return;
            File f; synchronized (outs) { f = outs.get(id); }
            if (resultCode != RESULT_OK || data == null || data.getData() == null || f == null) { savedEvent(id, false); return; }
            final Uri dst = data.getData();
            new Thread(() -> {
                boolean ok = false;
                try (InputStream in = new FileInputStream(f); OutputStream out = getContentResolver().openOutputStream(dst)) {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    ok = true;
                } catch (Exception ignored) { }
                savedEvent(id, ok);
            }).start();
            return;
        }
        if (requestCode != PICK_FILE || pending == null) return;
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
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        boolean ok = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (requestCode == PERM_MIC && pendingPerm != null) {
            if (ok) pendingPerm.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});
            else pendingPerm.deny();
            pendingPerm = null;
            permEvent("mic", ok);
        } else if (requestCode == PERM_ASK && permissions.length > 0) {
            permEvent(Manifest.permission.RECORD_AUDIO.equals(permissions[0]) ? "mic" : "notify", ok);
        }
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
        try { stopService(new Intent(this, KeepAliveService.class)); } catch (Exception ignored) { }
        closeCur();
        if (web != null) web.destroy();
        web = null;
        super.onDestroy();
    }
}
