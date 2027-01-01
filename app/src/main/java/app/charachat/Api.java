package app.charachat;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.webkit.CookieManager;
import android.widget.ImageView;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.Reader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Talks to the CharaChat server. The login cookie lives in the WebView's cookie jar, so web and native share one session. */
final class Api {
    static String base = "";
    static String csrf = "";
    static final ExecutorService IO = Executors.newFixedThreadPool(5);
    static final Handler UI = new Handler(Looper.getMainLooper());

    interface Cb<T> { void done(T value, String error); }
    interface Chunk { void on(String text); }

    static final class Http extends IOException {
        final int code;
        Http(int code, String body) { super(body); this.code = code; }
    }

    /** Lets the UI cancel a running stream. */
    static final class Handle {
        volatile HttpURLConnection conn;
        volatile boolean stopped;
        void cancel() {
            stopped = true;
            final HttpURLConnection c = conn;
            if (c != null) IO.execute(() -> { try { c.disconnect(); } catch (Exception ignored) {} });
        }
    }

    static HttpURLConnection open(String path, String method) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(base + path).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(12000);
        c.setReadTimeout(90000);
        c.setRequestProperty("X-App", "1");
        c.setRequestProperty("User-Agent", "CharaChatApp/" + BuildConfig.APP_VERSION + " (Android)");
        String ck = CookieManager.getInstance().getCookie(base);
        if (ck != null) c.setRequestProperty("Cookie", ck);
        if (!csrf.isEmpty()) c.setRequestProperty("X-CSRF", csrf);
        return c;
    }

    static void saveCookies(HttpURLConnection c) {
        try {
            Map<String, List<String>> h = c.getHeaderFields();
            for (Map.Entry<String, List<String>> e : h.entrySet()) {
                if (e.getKey() != null && e.getKey().equalsIgnoreCase("Set-Cookie")) {
                    for (String s : e.getValue()) CookieManager.getInstance().setCookie(base, s);
                }
            }
            CookieManager.getInstance().flush();
        } catch (Exception ignored) {}
    }

    static String readAll(InputStream in) throws IOException {
        Reader r = new InputStreamReader(in, "UTF-8");
        StringBuilder sb = new StringBuilder();
        char[] buf = new char[4096];
        int n;
        while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
        return sb.toString();
    }

    static String call(String method, String path, byte[] body, String ctype) throws IOException {
        HttpURLConnection c = open(path, method);
        try {
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", ctype);
                OutputStream os = c.getOutputStream();
                os.write(body);
                os.close();
            }
            int code = c.getResponseCode();
            saveCookies(c);
            InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String s = is == null ? "" : readAll(is);
            if (code >= 400) throw new Http(code, s);
            return s;
        } finally {
            c.disconnect();
        }
    }

    static String msg(Exception e) {
        if (e instanceof Http) {
            Http h = (Http) e;
            if (h.code == 401) return "auth";
            String m = h.getMessage() == null ? "" : h.getMessage().trim();
            if (m.startsWith("{") || m.startsWith("<") || m.isEmpty()) return "The server answered " + h.code + ".";
            return m;
        }
        if (e instanceof org.json.JSONException) return "auth";
        return "Can't reach the server. Check your connection.";
    }

    static void get(final String path, final Cb<JSONObject> cb) {
        IO.execute(() -> {
            JSONObject j = null;
            String err = null;
            try { j = new JSONObject(call("GET", path, null, null)); } catch (Exception e) { err = msg(e); }
            final JSONObject fj = j;
            final String fe = err;
            UI.post(() -> cb.done(fj, fe));
        });
    }

    static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return ""; }
    }

    /** kv = key, value, key, value ... */
    static void form(final String path, final String[] kv, final Cb<JSONObject> cb) {
        IO.execute(() -> {
            JSONObject j = null;
            String err = null;
            try {
                StringBuilder sb = new StringBuilder("csrf=").append(enc(csrf));
                for (int i = 0; i + 1 < kv.length; i += 2) sb.append('&').append(enc(kv[i])).append('=').append(enc(kv[i + 1]));
                String r = call("POST", path, sb.toString().getBytes("UTF-8"), "application/x-www-form-urlencoded");
                j = r.trim().startsWith("{") ? new JSONObject(r) : new JSONObject();
            } catch (Exception e) { err = msg(e); }
            final JSONObject fj = j;
            final String fe = err;
            UI.post(() -> { if (cb != null) cb.done(fj, fe); });
        });
    }

    /** Streams a text answer (the chat reply). Chunks and the end arrive on the UI thread. */
    static Handle stream(final String path, final JSONObject body, final Chunk chunk, final Cb<String> done) {
        final Handle h = new Handle();
        IO.execute(() -> {
            String err = null;
            try {
                HttpURLConnection c = open(path, "POST");
                h.conn = c;
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                OutputStream os = c.getOutputStream();
                os.write(body.toString().getBytes("UTF-8"));
                os.close();
                int code = c.getResponseCode();
                saveCookies(c);
                if (code >= 400) {
                    InputStream es = c.getErrorStream();
                    String m = es == null ? "" : readAll(es);
                    if (code == 401) m = "auth";
                    throw new IOException(m.isEmpty() ? "The server answered " + code + "." : m);
                }
                String ct = c.getContentType();
                if (ct != null && ct.startsWith("text/html")) throw new IOException("auth");
                Reader r = new InputStreamReader(c.getInputStream(), "UTF-8");
                char[] buf = new char[512];
                int n;
                while ((n = r.read(buf)) > 0) {
                    final String piece = new String(buf, 0, n);
                    UI.post(() -> chunk.on(piece));
                }
            } catch (Exception e) {
                if (!h.stopped) err = e.getMessage() == null ? "Connection lost." : e.getMessage();
            }
            final String fe = err;
            UI.post(() -> done.done("", fe));
        });
        return h;
    }

    // ---------- pictures (served by /media/<id>, which needs the login cookie) ----------
    static final LruCache<Integer, Bitmap> CACHE = new LruCache<Integer, Bitmap>(24 * 1024 * 1024) {
        @Override protected int sizeOf(Integer k, Bitmap b) { return b.getByteCount(); }
    };

    static void image(final ImageView iv, final int id, final int px) {
        iv.setTag(Integer.valueOf(id));
        Bitmap hit = CACHE.get(id);
        if (hit != null) { iv.setImageBitmap(hit); return; }
        iv.setImageDrawable(null);
        IO.execute(() -> {
            try {
                HttpURLConnection c = open("/media/" + id, "GET");
                byte[] data;
                try {
                    if (c.getResponseCode() != 200) return;
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    InputStream in = c.getInputStream();
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                    data = bo.toByteArray();
                } finally { c.disconnect(); }
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(data, 0, data.length, o);
                int sample = 1;
                while (o.outWidth / (sample * 2) >= px && o.outHeight / (sample * 2) >= px) sample *= 2;
                o = new BitmapFactory.Options();
                o.inSampleSize = sample;
                final Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
                if (b == null) return;
                CACHE.put(id, b);
                UI.post(() -> {
                    Object t = iv.getTag();
                    if (t instanceof Integer && ((Integer) t).intValue() == id) iv.setImageBitmap(b);
                });
            } catch (Exception ignored) {}
        });
    }
}
