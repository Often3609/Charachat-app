package app.charachat;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Exposed to the site as window.CharaLocal. Results come back through window.CharaLocalEvent({...}). */
public class LocalBridge {
    static final int REQ_IMPORT = 8;
    private final Activity act;
    private final WebView web;
    private final File dir;
    private volatile String loaded = "";
    private volatile boolean busy;
    private boolean inited;

    LocalBridge(Activity a, WebView w) {
        act = a; web = w;
        dir = new File(a.getFilesDir(), "models");
        dir.mkdirs();
    }

    private void emit(JSONObject o) {
        final String js = "window.CharaLocalEvent&&window.CharaLocalEvent(" + o.toString() + ")";
        act.runOnUiThread(() -> web.evaluateJavascript(js, null));
    }

    private JSONObject ev(String type) {
        JSONObject o = new JSONObject();
        try { o.put("type", type); } catch (Exception ignored) {}
        return o;
    }

    private boolean engine() {
        if (!LocalLlm.ok) return false;
        if (!inited) { LocalLlm.nInit(act.getApplicationInfo().nativeLibraryDir); inited = true; }
        return true;
    }

    @JavascriptInterface public String status() {
        JSONObject o = new JSONObject();
        try {
            JSONArray arr = new JSONArray();
            File[] fs = dir.listFiles();
            if (fs != null) for (File f : fs) if (f.getName().toLowerCase().endsWith(".gguf")) {
                JSONObject m = new JSONObject();
                m.put("name", f.getName());
                m.put("mb", f.length() / 1048576);
                arr.put(m);
            }
            o.put("models", arr);
            o.put("loaded", loaded);
            o.put("engine", LocalLlm.ok);
        } catch (Exception ignored) {}
        return o.toString();
    }

    @JavascriptInterface public void importModel() {
        act.runOnUiThread(() -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            try { act.startActivityForResult(i, REQ_IMPORT); }
            catch (Exception e) { try { emit(ev("import").put("done", true).put("err", "No file picker found.")); } catch (Exception ignored) {} }
        });
    }

    /** Called by MainActivity with the picked file. */
    void copyIn(final Uri uri) {
        new Thread(() -> {
            try {
                String name = "model.gguf";
                long total = 0;
                Cursor c = act.getContentResolver().query(uri, null, null, null, null);
                if (c != null) {
                    if (c.moveToFirst()) {
                        int n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME), s = c.getColumnIndex(OpenableColumns.SIZE);
                        if (n >= 0 && c.getString(n) != null) name = c.getString(n);
                        if (s >= 0) total = c.getLong(s);
                    }
                    c.close();
                }
                name = name.replaceAll("[^A-Za-z0-9._ -]", "_");
                if (!name.toLowerCase().endsWith(".gguf")) {
                    emit(ev("import").put("done", true).put("err", "That isn't a .gguf file."));
                    return;
                }
                File out = new File(dir, name), tmp = new File(dir, name + ".part");
                long free = dir.getUsableSpace();
                if (total > 0 && free < total + 50L * 1048576) {
                    emit(ev("import").put("done", true).put("err", "Not enough free storage."));
                    return;
                }
                try (InputStream in = act.getContentResolver().openInputStream(uri); OutputStream os = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[1 << 20];
                    long got = 0; int last = -1, r;
                    while ((r = in.read(buf)) > 0) {
                        os.write(buf, 0, r);
                        got += r;
                        int p = total > 0 ? (int) (got * 100 / total) : 0;
                        if (p != last) { last = p; emit(ev("import").put("pct", p).put("done", false)); }
                    }
                }
                if (out.exists()) out.delete();
                if (!tmp.renameTo(out)) throw new java.io.IOException("Couldn't save the file.");
                emit(ev("import").put("done", true));
            } catch (Throwable t) {
                try { emit(ev("import").put("done", true).put("err", String.valueOf(t.getMessage()))); } catch (Exception ignored) {}
            }
        }).start();
    }

    private volatile boolean dlCancel;
    private volatile boolean dlBusy;

    @JavascriptInterface public void cancelDownload() { dlCancel = true; }

    /** Downloads a .gguf from Hugging Face into the models folder. Resumes a partial file. */
    @JavascriptInterface public void downloadModel(final String url, final String fname) {
        if (dlBusy) return;
        dlBusy = true; dlCancel = false;
        new Thread(() -> {
            java.net.HttpURLConnection c = null;
            try {
                if (!url.startsWith("https://huggingface.co/")) throw new java.io.IOException("Download address not allowed.");
                String name = fname.replaceAll("[^A-Za-z0-9._ -]", "_");
                if (!name.toLowerCase().endsWith(".gguf")) throw new java.io.IOException("Bad file name.");
                File out = new File(dir, name), tmp = new File(dir, name + ".part");
                if (out.exists()) { emit(ev("download").put("done", true)); return; }
                long have = tmp.exists() ? tmp.length() : 0;
                c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                c.setConnectTimeout(20000); c.setReadTimeout(30000);
                if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
                int code = c.getResponseCode();
                if (code != 200 && code != 206) throw new java.io.IOException("Server said " + code + ".");
                if (code == 200) have = 0;
                long total = have + c.getContentLengthLong();
                if (dir.getUsableSpace() < (total - have) + 100L * 1048576) throw new java.io.IOException("Not enough free storage (needs about " + (total >> 30) + " GB).");
                int last = -1; long got = have, lastT = 0;
                try (InputStream in = c.getInputStream(); FileOutputStream os = new FileOutputStream(tmp, have > 0)) {
                    byte[] buf = new byte[1 << 18]; int r;
                    while ((r = in.read(buf)) > 0) {
                        if (dlCancel) { emit(ev("download").put("done", true).put("err", "Paused. Tap download again to continue.")); return; }
                        os.write(buf, 0, r); got += r;
                        long now = System.currentTimeMillis();
                        int p = total > 0 ? (int) (got * 100 / total) : 0;
                        if (p != last && now - lastT > 400) { last = p; lastT = now; emit(ev("download").put("pct", p).put("mb", got >> 20).put("total", total >> 20).put("done", false)); }
                    }
                }
                if (total > 0 && got < total) throw new java.io.IOException("Connection dropped. Tap download again to continue.");
                if (!tmp.renameTo(out)) throw new java.io.IOException("Couldn't save the file.");
                emit(ev("download").put("done", true));
            } catch (Throwable t) {
                try { emit(ev("download").put("done", true).put("err", String.valueOf(t.getMessage()) + " Tap download again to continue.")); } catch (Exception ignored) {}
            } finally { if (c != null) c.disconnect(); dlBusy = false; }
        }).start();
    }

    @JavascriptInterface public void deleteModel(String name) {
        File f = new File(dir, new File(name).getName());
        if (f.getName().equals(loaded)) { LocalLlm.nStop(); LocalLlm.nUnload(); loaded = ""; }
        f.delete();
    }

    @JavascriptInterface public void load(final String name, final int nctx) {
        new Thread(() -> {
            try {
                if (!engine()) { emit(ev("loaded").put("ok", false).put("err", "The on-device engine isn't available in this build (" + LocalLlm.loadError + ").")); return; }
                synchronized (this) {
                    File f = new File(dir, new File(name).getName());
                    if (!f.exists()) { emit(ev("loaded").put("ok", false).put("err", "That model isn't on this phone. Import it again.")); return; }
                    loaded = "";
                    String err = LocalLlm.nLoad(f.getAbsolutePath(), nctx);
                    if (err != null) { emit(ev("loaded").put("ok", false).put("err", err)); return; }
                    loaded = f.getName();
                    String info = LocalLlm.nInfo();
                    String warn = "";
                    String u = info.toUpperCase(java.util.Locale.ROOT);
                    if (u.contains("F16") || u.contains("F32") || u.contains("Q8") || u.contains("Q6") || u.contains("Q5"))
                        warn = "This model uses a large format (" + info.split(" \\| ")[0] + "). Q4 (Q4_0 or Q4_K_M) is much faster on a phone.";
                    android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
                    ((android.app.ActivityManager) act.getSystemService(Activity.ACTIVITY_SERVICE)).getMemoryInfo(mi);
                    if (f.length() > mi.totalMem * 0.55)
                        warn += (warn.isEmpty() ? "" : " ") + "This model is big for this phone's memory (" + (mi.totalMem >> 20) + " MB RAM). Expect it to be slow, or pick a smaller one.";
                    emit(ev("loaded").put("ok", true).put("info", info).put("warn", warn));
                }
            } catch (Throwable t) {
                try { emit(ev("loaded").put("ok", false).put("err", String.valueOf(t))); } catch (Exception ignored) {}
            }
        }).start();
    }

    @JavascriptInterface public void chat(final String messagesJson, final float temp, final int maxTokens) {
        run(messagesJson, temp, maxTokens, 0, 0f, 0f, 0f, false);
    }

    /** Newer entry point: sampling settings arrive as JSON {temperature,max_tokens,top_k,top_p,rep_penalty,freq_penalty}. */
    @JavascriptInterface public void chat2(final String messagesJson, final String genJson) {
        try {
            JSONObject g = new JSONObject(genJson);
            run(messagesJson, (float) g.optDouble("temperature", 0.8), g.optInt("max_tokens", 400), g.optInt("top_k", 0),
                    (float) g.optDouble("top_p", 0), (float) g.optDouble("rep_penalty", 0), (float) g.optDouble("freq_penalty", 0), g.optBoolean("skip_think", false));
        } catch (Exception e) { run(messagesJson, 0.8f, 400, 0, 0f, 0f, 0f, false); }
    }

    private void run(final String messagesJson, final float temp, final int maxTokens, final int topK, final float topP, final float rep, final float freq, final boolean skipThink) {
        if (busy) return;
        busy = true;
        new Thread(() -> {
            String err = null, stats = "";
            try {
                JSONArray a = new JSONArray(messagesJson);
                String[] roles = new String[a.length()], texts = new String[a.length()];
                for (int i = 0; i < a.length(); i++) {
                    JSONObject m = a.getJSONObject(i);
                    roles[i] = m.optString("role", "user");
                    texts[i] = m.optString("content", "");
                }
                long t0 = System.nanoTime(), t1 = t0;
                int gen = 0, reused = 0, ptoks = 0;
                synchronized (this) {
                    err = LocalLlm.nStart(roles, texts, temp, maxTokens, topK, topP, rep, freq, skipThink);
                    if (err == null) {
                        ptoks = LocalLlm.nPromptTokens();
                        reused = LocalLlm.nReused();
                        int last = -1, p;
                        emit(ev("progress").put("pct", 0).put("tokens", ptoks - reused));
                        while ((p = LocalLlm.nPrefill()) >= 0 && p < 100) {     // the chat is read in small chunks
                            if (p != last) { last = p; emit(ev("progress").put("pct", p).put("tokens", ptoks - reused)); }
                        }
                        if (p == -1) err = "The model failed while reading the chat. Try a smaller memory size.";
                        t1 = System.nanoTime();
                        if (err == null && p != -2) {
                            byte[] b;
                            while ((b = LocalLlm.nNext()) != null) {
                                gen++;
                                if (b.length > 0) emit(ev("token").put("t", new String(b, StandardCharsets.UTF_8)));
                            }
                        }
                    }
                }
                double read = (t1 - t0) / 1e9, wrote = (System.nanoTime() - t1) / 1e9;
                stats = String.format(java.util.Locale.US, "Read %d tokens in %.0fs. Wrote %d tokens at %.1f tokens/s.",
                        Math.max(ptoks - reused, 0), read, gen, wrote > 0 ? gen / wrote : 0);
            } catch (Throwable t) { err = String.valueOf(t); }
            busy = false;
            try { emit(ev("end").put("err", err == null ? JSONObject.NULL : err).put("stats", stats)); } catch (Exception ignored) {}
        }).start();
    }

    /** Speed test: reads about 300 tokens, writes 24, and reports tokens per second plus what the CPU engine found. */
    @JavascriptInterface public void bench() {
        if (busy) return;
        busy = true;
        new Thread(() -> {
            JSONObject o = ev("bench");
            try {
                synchronized (this) {
                    if (!LocalLlm.ok || loaded.isEmpty()) { o.put("err", "Load a model first (tap Use this model)."); }
                    else {
                        StringBuilder sb = new StringBuilder();
                        for (int i = 0; i < 160; i++) sb.append("The quick brown fox jumps over the lazy dog. ");
                        String err = LocalLlm.nStart(new String[]{"user"}, new String[]{sb.toString() + " Say hi."}, 0.8f, 24, 0, 0f, 0f, 0f, false);
                        if (err != null) o.put("err", err);
                        else {
                            int n = LocalLlm.nPromptTokens() - LocalLlm.nReused();
                            long t0 = System.nanoTime();
                            int p;
                            while ((p = LocalLlm.nPrefill()) >= 0 && p < 100) { }
                            long t1 = System.nanoTime();
                            int g = 0;
                            while (LocalLlm.nNext() != null) g++;
                            long t2 = System.nanoTime();
                            o.put("read_tps", n / Math.max((t1 - t0) / 1e9, 0.001));
                            o.put("write_tps", g / Math.max((t2 - t1) / 1e9, 0.001));
                            o.put("tokens", n);
                            o.put("threads", LocalLlm.nThreads());
                            o.put("sys", LocalLlm.nSysInfo());
                        }
                    }
                }
            } catch (Throwable t) { try { o.put("err", String.valueOf(t)); } catch (Exception ignored) {} }
            busy = false;
            emit(o);
        }).start();
    }

    @JavascriptInterface public void stop() { if (LocalLlm.ok) LocalLlm.nStop(); }
}
