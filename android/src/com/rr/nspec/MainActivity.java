package com.rr.nspec;

import ai.onnxruntime.*;
import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import android.print.*;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.*;
import android.widget.Toast;
import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.concurrent.*;

/** Shows the N-Spec pages packed inside the app, and does what a web page can't: camera, saving files, printing, location and a fast photo checker. */
public class MainActivity extends Activity {
    static final String HOST = "appassets.androidplatform.net";   // reserved by Android for pages packed in an app; never contacted
    static final Set<String> ALLOWED = new HashSet<>(Arrays.asList("api.weather.gov", "api.github.com", "n-spec1-0.github.io"));
    static final String GET = "https://n-spec1-0.github.io/n-spec.apk";
    static final int PICK = 1, SHOOT = 2, PLACE = 3;
    static final Map<String, String> TYPES = new HashMap<>();
    static { String[] t = {"html", "text/html", "js", "text/javascript", "css", "text/css", "svg", "image/svg+xml", "jpg", "image/jpeg", "ttf", "font/ttf", "txt", "text/plain", "webmanifest", "application/manifest+json", "wasm", "application/wasm"}; for (int i = 0; i < t.length; i += 2) TYPES.put(t[i], t[i + 1]); }
    WebView web;
    ValueCallback<Uri[]> picking;
    GeolocationPermissions.Callback placing; String placingFor;
    final ExecutorService eyes = Executors.newSingleThreadExecutor();
    OrtSession session;

    SharedPreferences prefs() { return getSharedPreferences("log", 0); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Thread.UncaughtExceptionHandler old = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            StackTraceElement[] s = e.getStackTrace();
            prefs().edit().putString("crash", e + (s.length > 0 ? " at " + s[0] : "")).commit();
            if (old != null) old.uncaughtException(t, e);
        });
        if (state == null) PhotoProvider.file(this).delete();
        if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) WebView.setWebContentsDebuggingEnabled(true);
        web = new WebView(this);
        web.setBackgroundColor(0xFF000000);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setAllowFileAccess(false); s.setAllowContentAccess(true); s.setTextZoom(100); s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.addJavascriptInterface(new Bridge(), "NSpecAndroid");
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl(); String scheme = u.getScheme();
                if ("blob".equals(scheme) || "data".equals(scheme)) return null;
                return "https".equals(scheme) && ALLOWED.contains(u.getHost()) && !r.isForMainFrame() ? null : page(u);
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return !HOST.equals(r.getUrl().getHost()); }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                prefs().edit().putString("crash", d.didCrash() ? "The page crashed" : "The phone ran out of memory").commit();
                recreate(); return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (picking != null) picking.onReceiveValue(null);
                picking = cb;
                List<String> a = new ArrayList<>();
                for (String x : p.getAcceptTypes()) for (String y : x.split(",")) if (!y.trim().isEmpty()) a.add(y.trim());
                if (p.isCaptureEnabled()) try {
                    PhotoProvider.file(MainActivity.this).delete();
                    Intent c = new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, PhotoProvider.SHOT).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    c.setClipData(ClipData.newRawUri("", PhotoProvider.SHOT));
                    startActivityForResult(c, SHOOT); return true;
                } catch (ActivityNotFoundException e) { Toast.makeText(MainActivity.this, "No camera app found. Pick a photo instead.", Toast.LENGTH_LONG).show(); }
                boolean images = !a.isEmpty(), named = false;   // file endings such as .nspec mean nothing to Android's picker, so show every file
                for (String x : a) { images &= x.startsWith("image/"); named |= x.startsWith("."); }
                Intent i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType(images ? "image/*" : "*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);
                if (!images && !named && !a.isEmpty()) i.putExtra(Intent.EXTRA_MIME_TYPES, a.toArray(new String[0]));
                try { startActivityForResult(i, PICK); } catch (ActivityNotFoundException e) { picking = null; return false; }
                return true;
            }
            @Override public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) {
                if (allowed()) { cb.invoke(origin, true, false); return; }
                placing = cb; placingFor = origin;
                requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, PLACE);
            }
        });
        setContentView(web);
        web.loadUrl("https://" + HOST + "/index.html");
    }

    boolean allowed() { return checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED; }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (code != PLACE || placing == null) return;
        placing.invoke(placingFor, allowed(), false); placing = null;
    }

    WebResourceResponse page(Uri u) {
        String path = u.getPath() == null ? "" : u.getPath().substring(Math.min(1, u.getPath().length()));
        if (path.isEmpty()) path = "index.html";
        String type = TYPES.get(path.substring(path.lastIndexOf('.') + 1));
        try {
            if (HOST.equals(u.getHost())) return new WebResourceResponse(type == null ? "application/octet-stream" : type, type != null && type.startsWith("text/") ? "utf-8" : null, getAssets().open("site/" + path));
        } catch (IOException e) { /* not packed: answered as missing below */ }
        return new WebResourceResponse("text/plain", "utf-8", 404, "Not found", new HashMap<>(), new ByteArrayInputStream(new byte[0]));
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        if (picking == null || code != PICK && code != SHOOT) return;
        List<Uri> got = new ArrayList<>();
        if (result == RESULT_OK && code == SHOOT && PhotoProvider.file(this).length() > 0) got.add(PhotoProvider.SHOT);
        if (result == RESULT_OK && code == PICK && data != null) {
            if (data.getClipData() != null) for (int i = 0; i < data.getClipData().getItemCount(); i++) got.add(data.getClipData().getItemAt(i).getUri());
            else if (data.getData() != null) got.add(data.getData());
        }
        got.removeIf(u -> u == null || !"content".equals(u.getScheme()) || code == PICK && PhotoProvider.SHOT.getAuthority().equals(u.getAuthority()));
        picking.onReceiveValue(got.isEmpty() ? null : got.toArray(new Uri[0]));
        picking = null;
    }

    @Override public void onBackPressed() { web.evaluateJavascript("window.appBack ? appBack() : false", v -> { if (!"true".equals(v)) moveTaskToBack(true); }); }

    @Override public void onTrimMemory(int level) { super.onTrimMemory(level); if (level >= TRIM_MEMORY_BACKGROUND) eyes.execute(this::closeEyes); }

    @Override protected void onDestroy() { eyes.execute(this::closeEyes); eyes.shutdown(); if (web != null) web.destroy(); super.onDestroy(); }

    void closeEyes() { try { if (session != null) session.close(); } catch (Exception e) { /* already closed */ } session = null; }

    /** 224 x 224 pixels, three bytes each, in; the model's 257 x 384 numbers out. The same model and engine version as the web page uses. */
    byte[] see(byte[] rgb) throws Exception {
        final int n = 224 * 224; final float[] mean = {.485f, .456f, .406f}, sd = {.229f, .224f, .225f};
        OrtEnvironment env = OrtEnvironment.getEnvironment();
        if (session == null) {
            ByteArrayOutputStream b = new ByteArrayOutputStream(25_000_000);
            try (InputStream in = getAssets().open("site/vendor/vision/dinov2-small.onnx")) { byte[] k = new byte[65536]; for (int r; (r = in.read(k)) > 0; ) b.write(k, 0, r); }
            try (OrtSession.SessionOptions o = new OrtSession.SessionOptions()) { o.setIntraOpNumThreads(Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2))); session = env.createSession(b.toByteArray(), o); }
        }
        FloatBuffer f = ByteBuffer.allocateDirect(3 * n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        for (int c = 0; c < 3; c++) for (int i = 0; i < n; i++) f.put(((rgb[i * 3 + c] & 255) / 255f - mean[c]) / sd[c]);
        f.rewind();
        try (OnnxTensor t = OnnxTensor.createTensor(env, f, new long[]{1, 3, 224, 224}); OrtSession.Result r = session.run(Collections.singletonMap(session.getInputNames().iterator().next(), t))) {
            OnnxTensor h = (OnnxTensor) (r.get("last_hidden_state").isPresent() ? r.get("last_hidden_state").get() : r.get(0));
            FloatBuffer v = h.getFloatBuffer(); ByteBuffer out = ByteBuffer.allocate(v.remaining() * 4).order(ByteOrder.LITTLE_ENDIAN); out.asFloatBuffer().put(v); return out.array();
        }
    }

    /** Prints the page. Android also paints the web view's own color on the paper, so it is white while printing. */
    private void printPage(String name, PrintAttributes how) {
        web.setBackgroundColor(0xFFFFFFFF);
        final PrintDocumentAdapter page = web.createPrintDocumentAdapter(name);
        ((PrintManager) getSystemService(PRINT_SERVICE)).print(name, new PrintDocumentAdapter() {
            @Override public void onStart() { page.onStart(); }
            @Override public void onLayout(PrintAttributes a, PrintAttributes b, android.os.CancellationSignal c, LayoutResultCallback r, Bundle x) { page.onLayout(a, b, c, r, x); }
            @Override public void onWrite(PageRange[] p, android.os.ParcelFileDescriptor out, android.os.CancellationSignal c, WriteResultCallback r) { page.onWrite(p, out, c, r); }
            @Override public void onFinish() { page.onFinish(); web.setBackgroundColor(0xFF000000); }
        }, how);
    }

    class Bridge {
        Uri uri; OutputStream out;

        @JavascriptInterface public String crash() { String c = prefs().getString("crash", ""); prefs().edit().remove("crash").commit(); return c; }

        @JavascriptInterface public void look(int id, String b64) {
            eyes.execute(() -> {
                String r;
                try { r = "'" + Base64.encodeToString(see(Base64.decode(b64, Base64.DEFAULT)), Base64.NO_WRAP) + "',''"; }
                catch (Throwable e) { closeEyes(); r = "'','" + String.valueOf(e).replaceAll("[^A-Za-z0-9 .:_-]", " ") + "'"; }
                String js = "nativeSaw(" + id + "," + r + ")";
                runOnUiThread(() -> web.evaluateJavascript(js, null));
            });
        }

        @JavascriptInterface public void print(String name) {
            runOnUiThread(() -> printPage(name, new PrintAttributes.Builder().build()));
        }

        @JavascriptInterface public void printWide(String name) {
            runOnUiThread(() -> printPage(name, new PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.NA_LETTER.asLandscape()).build()));
        }

        @JavascriptInterface public void copy(String text) {
            ClipData c = ClipData.newPlainText("N-Spec", text); PersistableBundle x = new PersistableBundle(); x.putBoolean("android.content.extra.IS_SENSITIVE", true); c.getDescription().setExtras(x);
            runOnUiThread(() -> ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(c));
        }

        @JavascriptInterface public void getUpdate() { runOnUiThread(() -> { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(GET))); } catch (ActivityNotFoundException e) { Toast.makeText(MainActivity.this, "No browser found", Toast.LENGTH_LONG).show(); } }); }

        /** A file for the Downloads folder arrives in pieces: begin, chunk..., end. Each returns "" or what went wrong. */
        @JavascriptInterface public synchronized String begin(String name, String type) {
            try {
                drop();
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name); v.put(MediaStore.MediaColumns.MIME_TYPE, type.isEmpty() ? "application/octet-stream" : type);
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/N-Spec"); v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                out = getContentResolver().openOutputStream(uri);
                return "";
            } catch (Exception e) { drop(); return "Not saved: " + e.getMessage(); }
        }

        @JavascriptInterface public synchronized String chunk(String b64) {
            try { out.write(Base64.decode(b64, Base64.DEFAULT)); return ""; } catch (Exception e) { drop(); return "Not saved: " + e.getMessage(); }
        }

        @JavascriptInterface public synchronized String end() {
            try {
                out.close(); out = null;
                ContentValues v = new ContentValues(); v.put(MediaStore.MediaColumns.IS_PENDING, 0);
                getContentResolver().update(uri, v, null, null);
                return "";
            } catch (Exception e) { return "Not saved: " + e.getMessage(); }
        }

        /** Opens the file just saved in Google Sheets. false: Sheets isn't on this phone. */
        @JavascriptInterface public synchronized boolean openInSheets() {
            if (uri == null || out != null) return false;
            try {
                startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet").setPackage("com.google.android.apps.docs.editors.sheets").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                return true;
            } catch (ActivityNotFoundException e) { return false; }
        }

        /** Removes a half-written file. Finished files are never touched. */
        void drop() {
            if (out == null) return;
            try { out.close(); } catch (IOException e) { /* already failed */ }
            out = null;
            if (uri != null) getContentResolver().delete(uri, null, null);
            uri = null;
        }
    }
}
