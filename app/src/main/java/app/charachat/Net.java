package app.charachat;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** All talking to the CharaChat server (cookie session + CSRF) and a tiny image loader. */
final class Net {
    static String base = "";
    static String csrf = "";
    static SharedPreferences sp;
    static Runnable onAuth;                       // called when the session is gone (401)
    static final Handler UI = new Handler(Looper.getMainLooper());
    static final ExecutorService POOL = Executors.newFixedThreadPool(6);
    static final Map<String, String> cookies = new LinkedHashMap<>();
    static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };

    interface CB { void done(JSONObject j, String err); }

    static void init(SharedPreferences prefs, String baseUrl) {
        sp = prefs;
        if (!baseUrl.equals(base)) { base = baseUrl; cookies.clear(); csrf = ""; }
        if (cookies.isEmpty()) {
            String s = sp.getString("cookies", "");
            for (String p : s.split(";;")) {
                int i = p.indexOf('=');
                if (i > 0) cookies.put(p.substring(0, i), p.substring(i + 1));
            }
        }
    }

    static final class Res { int code; byte[] data; String text() { try { return new String(data, "UTF-8"); } catch (Exception e) { return ""; } } }

    static Res call(String method, String path, byte[] body, String ctype) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(base + path).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(12000);
        c.setReadTimeout(40000);
        c.setRequestMethod(method);
        c.setRequestProperty("X-App", "1");
        c.setRequestProperty("User-Agent", "CharaChatApp/" + BuildConfig.APP_VERSION);
        if (!csrf.isEmpty()) c.setRequestProperty("X-CSRF", csrf);
        synchronized (cookies) {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> e : cookies.entrySet()) { if (sb.length() > 0) sb.append("; "); sb.append(e.getKey()).append('=').append(e.getValue()); }
            if (sb.length() > 0) c.setRequestProperty("Cookie", sb.toString());
        }
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", ctype);
            c.setFixedLengthStreamingMode(body.length);
            OutputStream o = c.getOutputStream();
            o.write(body);
            o.close();
        }
        Res r = new Res();
        r.code = c.getResponseCode();
        List<String> sc = c.getHeaderFields().get("Set-Cookie");
        if (sc != null) {
            synchronized (cookies) {
                for (String h : sc) {
                    String kv = h.split(";", 2)[0];
                    int i = kv.indexOf('=');
                    if (i <= 0) continue;
                    String k = kv.substring(0, i), v = kv.substring(i + 1);
                    if (v.isEmpty() || h.toLowerCase().contains("max-age=0")) cookies.remove(k); else cookies.put(k, v);
                }
                StringBuilder sb = new StringBuilder();
                for (Map.Entry<String, String> e : cookies.entrySet()) { if (sb.length() > 0) sb.append(";;"); sb.append(e.getKey()).append('=').append(e.getValue()); }
                sp.edit().putString("cookies", sb.toString()).apply();
            }
        }
        InputStream in = r.code >= 400 ? c.getErrorStream() : c.getInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        if (in != null) { byte[] buf = new byte[8192]; int n; while ((n = in.read(buf)) > 0) bo.write(buf, 0, n); in.close(); }
        r.data = bo.toByteArray();
        c.disconnect();
        return r;
    }

    private static void run(final String method, final String path, final byte[] body, final String ctype, final CB cb) {
        POOL.execute(() -> {
            JSONObject j = null;
            String err = null;
            try {
                Res r = call(method, path, body, ctype);
                if (r.code == 401 && onAuth != null) { UI.post(onAuth); err = "Please sign in again."; }
                else if (r.code == 400 && r.text().contains("CSRF") && !path.equals("/api/boot")) { boot(); err = "Session refreshed. Try again."; }
                else if (r.code >= 500) err = "Server error (" + r.code + ").";
                else {
                    try { j = new JSONObject(r.text()); } catch (Exception e) { err = r.code == 404 ? "Not found." : "Unexpected reply (" + r.code + ")."; }
                    if (j != null && j.optString("to").startsWith("/login") && !path.equals("/login")) { j = null; err = "Please sign in again."; if (onAuth != null) UI.post(onAuth); }
                }
            } catch (Exception e) { err = "Can't reach the server."; }
            final JSONObject fj = j; final String fe = err;
            UI.post(() -> cb.done(fj, fe));
        });
    }

    static void boot() { try { JSONObject j = new JSONObject(call("GET", "/api/boot", null, null).text()); csrf = j.optString("csrf"); } catch (Exception ignored) {} }

    static void bootThen(Runnable r) { POOL.execute(() -> { boot(); UI.post(r); }); }

    static void get(String path, CB cb) { run("GET", path, null, null, cb); }

    static void post(String path, CB cb, String... kv) {
        try {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i + 1 < kv.length; i += 2) {
                if (sb.length() > 0) sb.append('&');
                sb.append(java.net.URLEncoder.encode(kv[i], "UTF-8")).append('=').append(java.net.URLEncoder.encode(kv[i + 1], "UTF-8"));
            }
            run("POST", path, sb.toString().getBytes("UTF-8"), "application/x-www-form-urlencoded", cb);
        } catch (Exception e) { cb.done(null, "Bad request."); }
    }

    static void postJson(String path, JSONObject o, CB cb) {
        try { run("POST", path, o.toString().getBytes("UTF-8"), "application/json", cb); } catch (Exception e) { cb.done(null, "Bad request."); }
    }

    /** multipart upload: text fields (kv) plus one file part */
    static void upload(String path, String fileField, String fileName, byte[] file, CB cb, String... kv) {
        try {
            String bd = "----cc" + System.nanoTime();
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            for (int i = 0; i + 1 < kv.length; i += 2)
                o.write(("--" + bd + "\r\nContent-Disposition: form-data; name=\"" + kv[i] + "\"\r\n\r\n" + kv[i + 1] + "\r\n").getBytes("UTF-8"));
            if (file != null) {
                o.write(("--" + bd + "\r\nContent-Disposition: form-data; name=\"" + fileField + "\"; filename=\"" + fileName + "\"\r\nContent-Type: application/octet-stream\r\n\r\n").getBytes("UTF-8"));
                o.write(file);
                o.write("\r\n".getBytes());
            }
            o.write(("--" + bd + "--\r\n").getBytes());
            run("POST", path, o.toByteArray(), "multipart/form-data; boundary=" + bd, cb);
        } catch (Exception e) { cb.done(null, "Bad request."); }
    }

    // ---------- images ----------
    static void image(final ImageView v, final int mediaId) {
        final String key = String.valueOf(mediaId);
        v.setTag(key);
        v.setImageDrawable(null);
        Bitmap b = CACHE.get(key);
        if (b != null) { v.setImageBitmap(b); return; }
        POOL.execute(() -> {
            try {
                Res r = call("GET", "/media/" + mediaId, null, null);
                if (r.code != 200) return;
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(r.data, 0, r.data.length, o);
                int s = 1;
                while (o.outWidth / (s * 2) >= 600) s *= 2;
                o = new BitmapFactory.Options();
                o.inSampleSize = s;
                final Bitmap bm = BitmapFactory.decodeByteArray(r.data, 0, r.data.length, o);
                if (bm == null) return;
                CACHE.put(key, bm);
                UI.post(() -> { if (key.equals(v.getTag())) v.setImageBitmap(bm); });
            } catch (Exception ignored) {}
        });
    }
}
