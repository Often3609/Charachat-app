package app.charachat;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Talks to the user's own OpenAI-compatible API straight from the phone. The key never goes to the CharaChat server. */
final class Llm {
    interface Listener { void part(String textSoFar); void done(String full, String err); }

    static SharedPreferences sp() { return U.a.prefs; }
    static String base() { return sp().getString("llm_base", "").trim(); }
    static String model() { return sp().getString("llm_model", "").trim(); }
    static String key() { return sp().getString("llm_key", "").trim(); }
    static boolean ready() { return !base().isEmpty(); }

    static void save(String base, String model, String key) {
        base = base.trim();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        sp().edit().putString("llm_base", base).putString("llm_model", model.trim()).putString("llm_key", key.trim()).apply();
    }

    /** removes <think>…</think> blocks (also an unfinished one) */
    static String strip(String s) {
        s = s.replaceAll("(?s)<think>.*?</think>", "");
        int i = s.indexOf("<think>");
        if (i >= 0) s = s.substring(0, i);
        return s.trim();
    }

    static void chat(final JSONArray messages, final int maxTokens, final Listener l) {
        Net.POOL.execute(() -> {
            String err = null;
            StringBuilder full = new StringBuilder();
            try {
                JSONObject p = new JSONObject();
                p.put("model", model().isEmpty() ? "default" : model());
                p.put("stream", true);
                p.put("temperature", 0.8);
                p.put("max_tokens", maxTokens);
                p.put("messages", messages);
                HttpURLConnection c = (HttpURLConnection) new URL(base() + "/chat/completions").openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(120000);
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                c.setRequestProperty("Authorization", "Bearer " + (key().isEmpty() ? "none" : key()));
                byte[] b = p.toString().getBytes("UTF-8");
                OutputStream o = c.getOutputStream();
                o.write(b);
                o.close();
                int code = c.getResponseCode();
                if (code != 200) {
                    err = "Your AI answered with error " + code + (code == 401 || code == 403 ? " (check your API key)." : ".");
                } else {
                    BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                    String line;
                    while ((line = r.readLine()) != null) {
                        if (!line.startsWith("data:")) continue;
                        String d = line.substring(5).trim();
                        if (d.equals("[DONE]")) break;
                        try {
                            String t = new JSONObject(d).getJSONArray("choices").getJSONObject(0).getJSONObject("delta").optString("content", "");
                            if (!t.isEmpty() && !t.equals("null")) {
                                full.append(t);
                                final String so = strip(full.toString());
                                Net.UI.post(() -> l.part(so));
                            }
                        } catch (Exception ignored) {}
                    }
                    r.close();
                }
                c.disconnect();
            } catch (Exception e) {
                err = "Couldn't reach your AI. Check the URL in Settings, and that it is running.";
            }
            final String fe = err, ff = strip(full.toString());
            Net.UI.post(() -> l.done(ff, fe));
        });
    }

    /** quick check used by the Settings "Test" button */
    static void test(final String base, final String key, final Net.CB cb) {
        Net.POOL.execute(() -> {
            String msg;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(base + "/models").openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                c.setRequestProperty("Authorization", "Bearer " + (key.isEmpty() ? "none" : key));
                int code = c.getResponseCode();
                msg = code == 200 ? "Connected." : code == 401 || code == 403 ? "Connected, but the API key was rejected." : "Reached it (answered " + code + "). Chat may still work.";
            } catch (Exception e) { msg = "Couldn't connect. Check the URL."; }
            final String m = msg;
            Net.UI.post(() -> cb.done(null, m));
        });
    }
}
