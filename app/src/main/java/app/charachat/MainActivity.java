package app.charachat;

import android.app.Activity;
import android.app.Dialog;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/** Native CharaChat app. The server enforces every rule and moderation check; this app only shows and sends. */
public class MainActivity extends Activity {
    interface PickCB { void got(String name, byte[] data); }

    SharedPreferences prefs;
    private String pendingApk;
    private LinearLayout overlay, ovBtns, nav;
    private TextView ovMsg;
    private ProgressBar ovSpin;
    private FrameLayout content;
    private final List<Screen> stack = new ArrayList<>();
    private PickCB pickCb;
    JSONObject user;                       // current account (from /api/boot)
    private final TextView[] tabs = new TextView[3];

    int dp(int v) { return U.dp(v); }

    // ---------- loading / error overlay ----------
    private void buildOverlay(FrameLayout root) {
        overlay = new LinearLayout(this);
        overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setGravity(Gravity.CENTER);
        overlay.setBackgroundColor(U.BG);
        overlay.setClickable(true);
        overlay.setPadding(dp(32), dp(32), dp(32), dp(32));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo);
        overlay.addView(logo, new LinearLayout.LayoutParams(dp(140), dp(140)));
        TextView name = U.text("CharaChat", 28, U.TXT, true);
        name.setPadding(0, dp(10), 0, 0);
        overlay.addView(name);
        ovMsg = U.text("", 14, U.MUTED, false);
        ovMsg.setGravity(Gravity.CENTER);
        ovMsg.setPadding(0, dp(8), 0, dp(14));
        overlay.addView(ovMsg);
        ovSpin = new ProgressBar(this);
        ovSpin.setIndeterminateTintList(ColorStateList.valueOf(U.LIME));
        overlay.addView(ovSpin, new LinearLayout.LayoutParams(dp(36), dp(36)));
        ovBtns = new LinearLayout(this);
        ovBtns.setGravity(Gravity.CENTER);
        ovBtns.addView(U.button("Change address", false, x -> askAddress()), U.lp(U.WRAP, U.WRAP, 0, 0, 8, 0));
        ovBtns.addView(U.button("Retry", true, x -> start()));
        overlay.addView(ovBtns);
        root.addView(overlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void showLoading(String msg) {
        ovMsg.setText(msg);
        ovSpin.setVisibility(View.VISIBLE);
        ovBtns.setVisibility(View.GONE);
        overlay.setAlpha(1f);
        overlay.setVisibility(View.VISIBLE);
    }

    private void showError(String msg) {
        ovMsg.setText(msg);
        ovSpin.setVisibility(View.GONE);
        ovBtns.setVisibility(View.VISIBLE);
        overlay.setAlpha(1f);
        overlay.setVisibility(View.VISIBLE);
    }

    private void hideOverlay() {
        if (overlay.getVisibility() == View.VISIBLE)
            overlay.animate().alpha(0f).setDuration(220).withEndAction(() -> overlay.setVisibility(View.GONE)).start();
    }

    // ---------- lifecycle ----------
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        U.a = this;
        prefs = getSharedPreferences("cc", MODE_PRIVATE);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(U.BG);
        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.VERTICAL);
        content = new FrameLayout(this);
        main.addView(content, new LinearLayout.LayoutParams(U.MATCH, 0, 1f));
        buildNav();
        main.addView(nav, new LinearLayout.LayoutParams(U.MATCH, dp(56)));
        root.addView(main, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        buildOverlay(root);
        setContentView(root);
        Net.onAuth = () -> { if (!(top() instanceof AuthScreen)) { user = null; reset(new AuthScreen()); } };
        start();
        checkUpdate();
    }

    private void buildNav() {
        nav = new LinearLayout(this);
        nav.setBackgroundColor(U.CARD);
        String[] names = {"Home", "Chats", "Me"};
        for (int i = 0; i < 3; i++) {
            final int k = i;
            TextView t = U.text(names[i], 13, U.MUTED, true);
            t.setGravity(Gravity.CENTER);
            t.setOnClickListener(v -> tab(k));
            tabs[i] = t;
            nav.addView(t, new LinearLayout.LayoutParams(0, U.MATCH, 1f));
            if (i == 1) {
                TextView plus = U.text("+", 26, U.BG, true);
                plus.setGravity(Gravity.CENTER);
                plus.setBackground(U.box(U.LIME, 0, 16));
                plus.setOnClickListener(v -> go(new EditScreen(0, null)));
                nav.addView(plus, U.lp(dp(52), dp(40), 6, 8, 6, 8));
            }
        }
    }

    // ---------- navigation ----------
    Screen top() { return stack.isEmpty() ? null : stack.get(stack.size() - 1); }

    void go(Screen s) { stack.add(s); show(); }

    void back() {
        if (stack.size() > 1) { stack.remove(stack.size() - 1); show(); }
    }

    void reset(Screen s) { stack.clear(); stack.add(s); show(); }

    void tab(int i) { reset(i == 0 ? new HomeScreen() : i == 1 ? new LibraryScreen() : new MeScreen()); }

    private void show() {
        Screen s = top();
        content.removeAllViews();
        content.addView(s.view(), new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        boolean isTab = s instanceof HomeScreen || s instanceof LibraryScreen || s instanceof MeScreen;
        nav.setVisibility(isTab ? View.VISIBLE : View.GONE);
        for (int i = 0; i < 3; i++) tabs[i].setTextColor(isTab && ((i == 0 && s instanceof HomeScreen) || (i == 1 && s instanceof LibraryScreen) || (i == 2 && s instanceof MeScreen)) ? U.LIME : U.MUTED);
        s.resume();
    }

    @Override public void onBackPressed() { if (stack.size() > 1) back(); else super.onBackPressed(); }

    // ---------- connect: server address, then session ----------
    /** Address order: the owner's server.json in the GitHub repo (it follows the changing tunnel link), then the saved one. */
    private void start() {
        showLoading("Connecting…");
        new Thread(() -> {
            String found = null;
            try {
                URL u = new URL("https://raw.githubusercontent.com/" + BuildConfig.GITHUB_REPO + "/main/server.json?t=" + System.currentTimeMillis());
                HttpURLConnection c = (HttpURLConnection) u.openConnection();
                c.setConnectTimeout(5000);
                c.setReadTimeout(5000);
                if (c.getResponseCode() == 200) {
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"url\"\\s*:\\s*\"(https://[^\"]+)\"").matcher(read(c.getInputStream()));
                    if (m.find()) found = m.group(1);
                }
            } catch (Exception ignored) {}
            final String f = found;
            runOnUiThread(() -> {
                if (f != null) prefs.edit().putString("url", f).apply();
                String url = prefs.getString("url", null);
                if (url == null) askAddress(); else connect(url);
            });
        }).start();
    }

    private void connect(String url) {
        final String b = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
        Net.init(prefs, b);
        showLoading("Connecting…");
        Net.POOL.execute(() -> {
            JSONObject j = null;
            try { j = new JSONObject(Net.call("GET", "/api/boot", null, null).text()); } catch (Exception ignored) {}
            final JSONObject fj = j;
            runOnUiThread(() -> {
                if (fj == null) { showError("Can't reach the server. It may be offline, or the address changed."); return; }
                Net.csrf = fj.optString("csrf");
                user = fj.optJSONObject("user");
                if (user == null) reset(new AuthScreen(fj.optBoolean("invite"), fj.optInt("taken"), fj.optInt("max"))); else tab(0);
                hideOverlay();
            });
        });
    }

    /** called by AuthScreen after a successful login or signup */
    void signedIn() {
        Net.bootThen(() -> Net.get("/api/profile", (j, e) -> { if (j != null) user = j.optJSONObject("user"); tab(0); }));
    }

    void signOut() {
        Net.post("/logout", (j, e) -> Net.bootThen(() -> { user = null; reset(new AuthScreen()); }));
    }

    private void askAddress() {
        final EditText t = U.edit("https://xxxx.trycloudflare.com", prefs.getString("url", ""), false);
        t.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        U.card("Server address", "Ask the site owner for the address.", t, "Connect", () -> {
            String v = t.getText().toString().trim();
            if (!v.isEmpty() && !v.startsWith("https://")) v = "https://" + v;
            if (v.length() < 12) { askAddress(); return; }
            prefs.edit().putString("url", v).apply();
            connect(v);
        }, null, null, false);
    }

    // ---------- file picker ----------
    void pick(String mime, PickCB cb) {
        pickCb = cb;
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType(mime);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(Intent.createChooser(i, "Choose a file"), 7); } catch (Exception e) { pickCb = null; U.toast("No file picker found."); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req != 7 || pickCb == null) return;
        final PickCB cb = pickCb;
        pickCb = null;
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri u = data.getData();
        Net.POOL.execute(() -> {
            try {
                InputStream in = getContentResolver().openInputStream(u);
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) { bo.write(buf, 0, n); if (bo.size() > 7 * 1024 * 1024) break; }
                in.close();
                String nm = u.getLastPathSegment();
                if (nm == null) nm = "file";
                nm = nm.replaceAll("[^A-Za-z0-9._-]", "_");
                final String fn = nm;
                final byte[] d = bo.toByteArray();
                Net.UI.post(() -> {
                    if (d.length > 7 * 1024 * 1024) U.toast("That file is too big."); else cb.got(fn, d);
                });
            } catch (Exception e) { Net.UI.post(() -> U.toast("Couldn't read that file.")); }
        });
    }

    // ---------- in-app updates (checks the latest GitHub release) ----------
    private void checkUpdate() {
        new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL("https://api.github.com/repos/" + BuildConfig.GITHUB_REPO + "/releases/latest").openConnection();
                c.setRequestProperty("Accept", "application/vnd.github+json");
                c.setRequestProperty("User-Agent", "CharaChatApp");
                c.setConnectTimeout(6000);
                c.setReadTimeout(6000);
                if (c.getResponseCode() != 200) return;
                JSONObject j = new JSONObject(read(c.getInputStream()));
                final String tag = j.optString("tag_name");
                String digits = tag.replaceAll("[^0-9]", "");
                if (digits.isEmpty() || digits.length() > 9) return;
                if (Integer.parseInt(digits) <= BuildConfig.APP_VERSION) return;
                String apk = null;
                JSONArray assets = j.optJSONArray("assets");
                if (assets != null) for (int i = 0; i < assets.length(); i++) {
                    JSONObject o = assets.getJSONObject(i);
                    if (o.optString("name").endsWith(".apk")) apk = o.optString("browser_download_url");
                }
                if (apk == null || apk.isEmpty()) return;
                String n = j.optString("body", "").replaceAll("[#*`>]", "").trim();
                if (n.length() > 400) n = n.substring(0, 400) + "…";
                final String notes = n, url = apk;
                runOnUiThread(() -> U.card("Update available",
                        "CharaChat " + tag + " is ready." + (notes.isEmpty() ? "" : "\n\n" + notes),
                        null, "Update", () -> beginUpdate(url), "Later", null, true));
            } catch (Exception ignored) {}
        }).start();
    }

    private boolean canInstall() {
        return Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls();
    }

    private void beginUpdate(String url) {
        if (!canInstall()) {
            pendingApk = url;
            U.card("Allow installs", "To update, allow CharaChat to install apps. Tap Open settings, switch on the option, then come back here.",
                    null, "Open settings", () -> {
                        try { startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))); }
                        catch (Exception e) { pendingApk = null; }
                    }, "Cancel", () -> pendingApk = null, false);
            return;
        }
        download(url);
    }

    private void download(String url) {
        final ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setIndeterminate(false);
        pb.setMax(100);
        pb.setProgressTintList(ColorStateList.valueOf(U.LIME));
        final Dialog pd = U.card("Downloading update", "Keep the app open. The installer opens when it is done.", pb, null, null, null, null, false);
        final DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
        File old = new File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "CharaChat-update.apk");
        if (old.exists()) old.delete();
        DownloadManager.Request rq = new DownloadManager.Request(Uri.parse(url))
                .setTitle("CharaChat update")
                .setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, "CharaChat-update.apk");
        final long id = dm.enqueue(rq);
        new Thread(() -> {
            while (true) {
                int st = -1;
                long got = 0, tot = 0;
                Cursor c = dm.query(new DownloadManager.Query().setFilterById(id));
                if (c != null) {
                    if (c.moveToFirst()) {
                        st = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                        got = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                        tot = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                    }
                    c.close();
                }
                if (st == DownloadManager.STATUS_SUCCESSFUL) {
                    runOnUiThread(() -> { pd.dismiss(); install(dm.getUriForDownloadedFile(id)); });
                    return;
                }
                if (st == DownloadManager.STATUS_FAILED) {
                    runOnUiThread(() -> { pd.dismiss(); U.card("Download failed", "Check your connection and try again later.", null, "OK", null, null, null, true); });
                    return;
                }
                if (tot > 0) { final int p = (int) (got * 100 / tot); runOnUiThread(() -> pb.setProgress(p)); }
                try { Thread.sleep(400); } catch (InterruptedException e) { return; }
            }
        }).start();
    }

    private void install(Uri apk) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(apk, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            U.card("Almost there", "Open your Downloads app and tap CharaChat-update.apk to finish installing.", null, "OK", null, null, null, true);
        }
    }

    private static String read(InputStream in) throws java.io.IOException {
        BufferedReader r = new BufferedReader(new InputStreamReader(in));
        StringBuilder sb = new StringBuilder();
        String l;
        while ((l = r.readLine()) != null) sb.append(l).append('\n');
        return sb.toString();
    }

    @Override protected void onResume() {
        super.onResume();
        if (pendingApk != null && canInstall()) { String u = pendingApk; pendingApk = null; download(u); }
    }
}
