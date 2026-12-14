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
                    emit(ev("loaded").put("ok", true).put("info", LocalLlm.nInfo()));
                }
            } catch (Throwable t) {
                try { emit(ev("loaded").put("ok", false).put("err", String.valueOf(t))); } catch (Exception ignored) {}
            }
        }).start();
    }

    @JavascriptInterface public void chat(final String messagesJson, final float temp, final int maxTokens) {
        run(messagesJson, temp, maxTokens, 0, 0f, 0f, 0f);
    }

    /** Newer entry point: sampling settings arrive as JSON {temperature,max_tokens,top_k,top_p,rep_penalty,freq_penalty}. */
    @JavascriptInterface public void chat2(final String messagesJson, final String genJson) {
        try {
            JSONObject g = new JSONObject(genJson);
            run(messagesJson, (float) g.optDouble("temperature", 0.8), g.optInt("max_tokens", 400), g.optInt("top_k", 0),
                    (float) g.optDouble("top_p", 0), (float) g.optDouble("rep_penalty", 0), (float) g.optDouble("freq_penalty", 0));
        } catch (Exception e) { run(messagesJson, 0.8f, 400, 0, 0f, 0f, 0f); }
    }

    private void run(final String messagesJson, final float temp, final int maxTokens, final int topK, final float topP, final float rep, final float freq) {
        if (busy) return;
        busy = true;
        new Thread(() -> {
            String err = null;
            try {
                JSONArray a = new JSONArray(messagesJson);
                String[] roles = new String[a.length()], texts = new String[a.length()];
                for (int i = 0; i < a.length(); i++) {
                    JSONObject m = a.getJSONObject(i);
                    roles[i] = m.optString("role", "user");
                    texts[i] = m.optString("content", "");
                }
                synchronized (this) {
                    err = LocalLlm.nStart(roles, texts, temp, maxTokens, topK, topP, rep, freq);
                    if (err == null) {
                        byte[] b;
                        while ((b = LocalLlm.nNext()) != null) {
                            if (b.length > 0) emit(ev("token").put("t", new String(b, StandardCharsets.UTF_8)));
                        }
                    }
                }
            } catch (Throwable t) { err = String.valueOf(t); }
            busy = false;
            try { emit(ev("end").put("err", err == null ? JSONObject.NULL : err)); } catch (Exception ignored) {}
        }).start();
    }

    @JavascriptInterface public void stop() { if (LocalLlm.ok) LocalLlm.nStop(); }
}
