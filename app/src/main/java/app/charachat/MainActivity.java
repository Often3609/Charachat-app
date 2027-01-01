package app.charachat;

import android.app.Activity;
import android.app.Dialog;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.CookieManager;
import android.webkit.JsResult;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/** CharaChat app shell: themed loading/error screens, in-app updates, and the site in a WebView.
 *  All rules and moderation are enforced by the server, never by this app. */
public class MainActivity extends Activity {
    static final int LIME = 0xFFD4FF24, BG = 0xFF0A0B0F, CARD = 0xFF14161D, LINE = 0xFF2A2F3A,
            TXT = 0xFFFFFFFF, MUTED = 0xFFB4BAC8;

    private WebView web;
    SharedPreferences prefs;
    private NativeUi nat;
    private boolean webMode, clearHist;
    private LinearLayout webBar;
    private ValueCallback<Uri[]> chooser;
    private String base;
    private boolean failed;
    private String pendingApk;
    private LocalBridge local;

    private LinearLayout overlay, ovBtns;
    private TextView ovMsg;
    private ProgressBar ovSpin;

    // ---------- small UI helpers (everything is themed lime / cobalt / black) ----------
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private GradientDrawable box(int fill, int stroke, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radius));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    private Button button(String s, boolean primary, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTypeface(null, Typeface.BOLD);
        b.setTextColor(primary ? BG : LIME);
        b.setBackground(box(primary ? LIME : 0, 0, 14));
        b.setStateListAnimator(null);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(dp(44));
        b.setMinimumHeight(dp(44));
        b.setPadding(dp(18), 0, dp(18), 0);
        b.setOnClickListener(l);
        return b;
    }

    private Dialog card(String title, String msg, View body, String pos, Runnable onPos,
                        String neg, Runnable onNeg, boolean cancelable) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(22), dp(20), dp(22), dp(14));
        c.setBackground(box(CARD, LINE, 22));
        c.addView(text(title, 20, TXT, true));
        if (msg != null) {
            TextView m = text(msg, 14, MUTED, false);
            m.setPadding(0, dp(8), 0, 0);
            m.setLineSpacing(0, 1.15f);
            c.addView(m);
        }
        if (body != null) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(14);
            c.addView(body, lp);
        }
        if (pos != null || neg != null) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rp.topMargin = dp(16);
            if (neg != null) row.addView(button(neg, false, x -> { d.dismiss(); if (onNeg != null) onNeg.run(); }));
            if (pos != null) {
                LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                bp.leftMargin = dp(8);
                row.addView(button(pos, true, x -> { d.dismiss(); if (onPos != null) onPos.run(); }), bp);
            }
            c.addView(row, rp);
        }
        d.setContentView(c);
        d.setCancelable(cancelable);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(Math.min(dp(380), (int) (getResources().getDisplayMetrics().widthPixels * 0.92f)), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        if (!isFinishing()) d.show();
        return d;
    }

    private void buildOverlay(FrameLayout root) {
        overlay = new LinearLayout(this);
        overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setGravity(Gravity.CENTER);
        overlay.setBackgroundColor(BG);
        overlay.setClickable(true);
        overlay.setPadding(dp(32), dp(32), dp(32), dp(32));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo);
        logo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        overlay.addView(logo, new LinearLayout.LayoutParams(dp(140), dp(140)));
        TextView name = text("CharaChat", 28, TXT, true);
        name.setPadding(0, dp(10), 0, 0);
        name.setGravity(Gravity.CENTER);
        name.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        overlay.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ovMsg = text("", 14, MUTED, false);
        ovMsg.setGravity(Gravity.CENTER);
        ovMsg.setPadding(0, dp(8), 0, dp(14));
        overlay.addView(ovMsg);
        ovSpin = new ProgressBar(this);
        ovSpin.setIndeterminateTintList(ColorStateList.valueOf(LIME));
        overlay.addView(ovSpin, new LinearLayout.LayoutParams(dp(36), dp(36)));
        ovBtns = new LinearLayout(this);
        ovBtns.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        a.rightMargin = dp(8);
        ovBtns.addView(button("Change address", false, x -> askAddress()), a);
        ovBtns.addView(button("Retry", true, x -> start()));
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
        failed = true;
        ovMsg.setText(msg);
        ovSpin.setVisibility(View.GONE);
        ovBtns.setVisibility(View.VISIBLE);
        overlay.setAlpha(1f);
        overlay.setVisibility(View.VISIBLE);
    }

    private void hideOverlay() {
        if (overlay.getVisibility() == View.VISIBLE) {
            overlay.animate().alpha(0f).setDuration(220).withEndAction(() -> overlay.setVisibility(View.GONE)).start();
        }
    }

    // ---------- lifecycle ----------
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("cc", MODE_PRIVATE);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        web = new WebView(this);
        web.setBackgroundColor(BG);
        root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (prefs.getBoolean("native", false)) {
            try { nat = new NativeUi(this, root); } catch (Throwable t) { nat = null; }
        }
        buildWebBar(root);
        buildOverlay(root);
        setContentView(root);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setUserAgentString("CharaChatApp/" + BuildConfig.APP_VERSION + " (Linux; Android " + Build.VERSION.RELEASE + ") AppleWebKit/537.36 (KHTML, like Gecko)");
        local = new LocalBridge(this, web);
        web.addJavascriptInterface(local, "CharaLocal");
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);

        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (base != null && u.toString().startsWith(base)) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) {}
                return true;
            }
            @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame()) showError("Can't reach the server. It may be offline, or the address changed.");
            }
            @Override public void onReceivedHttpError(WebView v, WebResourceRequest r, WebResourceResponse resp) {
                int c = resp.getStatusCode();
                if (r.isForMainFrame() && c >= 502 && c <= 530) showError("The server is offline right now. Try again in a moment.");
            }
            @Override public void onPageFinished(WebView v, String url) {
                CookieManager.getInstance().flush();
                if (clearHist && url != null && !url.startsWith("about:")) { clearHist = false; v.clearHistory(); }
                if (!failed) hideOverlay();
            }
        });
        web.setDownloadListener((url, ua, cd, mime, len) -> {
            try {
                String name = android.webkit.URLUtil.guessFileName(url, cd, mime);
                android.app.DownloadManager.Request r = new android.app.DownloadManager.Request(android.net.Uri.parse(url));
                r.addRequestHeader("Cookie", android.webkit.CookieManager.getInstance().getCookie(url));
                r.addRequestHeader("User-Agent", ua);
                r.setMimeType(mime);
                r.setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                try { r.setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS, name); }
                catch (Exception e) { r.setDestinationInExternalFilesDir(this, android.os.Environment.DIRECTORY_DOWNLOADS, name); }
                ((android.app.DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(r);
                android.widget.Toast.makeText(this, "Downloading " + name, android.widget.Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                android.widget.Toast.makeText(this, "Download failed", android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onJsAlert(WebView v, String url, String msg, JsResult r) {
                card("CharaChat", msg, null, "OK", r::confirm, null, null, false).setOnCancelListener(d -> r.cancel());
                return true;
            }
            @Override public boolean onJsConfirm(WebView v, String url, String msg, JsResult r) {
                card("CharaChat", msg, null, "OK", r::confirm, "Cancel", r::cancel, true).setOnCancelListener(d -> r.cancel());
                return true;
            }
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (chooser != null) chooser.onReceiveValue(null);
                chooser = cb;
                try { startActivityForResult(p.createIntent(), 7); }
                catch (Exception e) { chooser = null; return false; }
                return true;
            }
        });
        start();
        checkUpdate();
    }

    /** Address order: the owner's server.json in the GitHub repo (it follows the changing tunnel link), then the saved one. */
    private void start() {
        failed = false;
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
                if (url == null) askAddress(); else open(url);
            });
        }).start();
    }

    private void open(String url) {
        base = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
        failed = false;
        if (nat != null) {
            try { hideOverlay(); nat.start(base); return; } catch (Throwable t) { nat = null; }
        }
        showLoading("Connecting…");
        web.loadUrl(base + "/");
    }

    private void askAddress() {
        final EditText t = new EditText(this);
        t.setHint("https://xxxx.trycloudflare.com");
        t.setHintTextColor(0xFF6B7280);
        t.setTextColor(TXT);
        t.setTextSize(15);
        t.setSingleLine(true);
        t.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        t.setBackground(box(BG, LINE, 12));
        t.setPadding(dp(14), dp(12), dp(14), dp(12));
        String saved = prefs.getString("url", null);
        if (saved != null) t.setText(saved);
        card("Server address", "Ask the site owner for the address.", t, "Connect", () -> {
            String v = t.getText().toString().trim();
            if (!v.isEmpty() && !v.startsWith("https://")) v = "https://" + v;
            if (v.length() < 12) { askAddress(); return; }
            prefs.edit().putString("url", v).apply();
            open(v);
        }, null, null, false);
    }

    // ---------- in-app updates (checks the latest GitHub release) ----------
    void checkUpdate() {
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
                String n = j.optString("body", "").replaceAll("(?m)^#+\\s*", "").replaceAll("[*`>]", "").trim();
                long size = 0;
                if (assets != null) for (int i = 0; i < assets.length(); i++) {
                    JSONObject o = assets.getJSONObject(i);
                    if (o.optString("name").endsWith(".apk")) size = o.optLong("size");
                }
                final String notes = n, url = apk;
                final long bytes = size;
                runOnUiThread(() -> showUpdateSheet(tag, bytes, notes, url));
            } catch (Exception ignored) {}
        }).start();
    }


    // ---------- update bottom sheet (version, size, notes, inline progress) ----------
    private Dialog sheet;
    private Button sheetOk, sheetLater;
    private ProgressBar sheetBar;
    private TextView sheetPct, sheetNote;

    private void showUpdateSheet(String tag, long bytes, String notes, final String url) {
        if (isFinishing()) return;
        final Dialog d = new Dialog(this);
        sheet = d;
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(22), dp(10), dp(22), dp(18));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF2101218);
        bg.setCornerRadii(new float[]{dp(28), dp(28), dp(28), dp(28), 0, 0, 0, 0});
        bg.setStroke(dp(1), 0x33FFFFFF);
        c.setBackground(bg);
        View grab = new View(this);
        grab.setBackground(box(0x55FFFFFF, 0, 3));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(dp(40), dp(5));
        gp.gravity = Gravity.CENTER_HORIZONTAL;
        gp.bottomMargin = dp(14);
        c.addView(grab, gp);
        TextView title = text(tag + " available", 22, TXT, true);
        title.setGravity(Gravity.CENTER);
        c.addView(title);
        if (bytes > 0) {
            TextView sz = text(String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0), 14, MUTED, false);
            sz.setGravity(Gravity.CENTER);
            sz.setPadding(0, dp(2), 0, dp(10));
            c.addView(sz);
        }
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sheetNote = text(notes.isEmpty() ? "A new version of CharaChat is ready." : notes, 15, 0xFFE3E6EE, false);
        sheetNote.setLineSpacing(0, 1.2f);
        sv.addView(sheetNote);
        c.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        sheetBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        sheetBar.setMax(100);
        sheetBar.setProgressTintList(ColorStateList.valueOf(LIME));
        sheetBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8));
        bp.topMargin = dp(14);
        c.addView(sheetBar, bp);
        sheetPct = text("", 13, MUTED, false);
        sheetPct.setVisibility(View.GONE);
        sheetPct.setPadding(0, dp(6), 0, 0);
        c.addView(sheetPct);
        LinearLayout row = new LinearLayout(this);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = dp(16);
        sheetLater = button("Later", false, x -> d.dismiss());
        sheetLater.setBackground(box(0x22FFFFFF, 0, 22));
        sheetLater.setTextColor(TXT);
        sheetOk = button("Update", true, x -> beginUpdate(url));
        sheetOk.setBackground(box(LIME, 0, 22));
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, dp(52), 1f);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(0, dp(52), 1f);
        l1.rightMargin = dp(10);
        row.addView(sheetLater, l1);
        row.addView(sheetOk, l2);
        c.addView(row, rp);
        d.setContentView(c);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, (int) (getResources().getDisplayMetrics().heightPixels * 0.72f));
            w.setWindowAnimations(android.R.style.Animation_InputMethod);
        }
        d.show();
    }

    private void sheetProgress(int p, String label) {
        if (sheetBar == null) return;
        sheetBar.setVisibility(View.VISIBLE);
        sheetPct.setVisibility(View.VISIBLE);
        sheetBar.setProgress(p);
        sheetPct.setText(label);
    }

    private boolean canInstall() {
        return Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls();
    }

    private void beginUpdate(String url) {
        if (!canInstall()) {
            pendingApk = url;
            card("Allow installs", "To update, allow CharaChat to install apps. Tap Open settings, switch on the option, then come back here.",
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
        pb.setProgressTintList(ColorStateList.valueOf(LIME));
        final boolean inSheet = sheet != null && sheet.isShowing();
        final Dialog pd = inSheet ? null : card("Downloading update", "Keep the app open. The installer opens when it is done.", pb, null, null, null, null, false);
        if (inSheet) { sheetOk.setEnabled(false); sheetOk.setAlpha(.5f); sheetOk.setText("Downloading…"); sheetLater.setVisibility(View.GONE); sheetProgress(0, "0%"); }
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
                    runOnUiThread(() -> {
                        if (pd != null) pd.dismiss();
                        if (inSheet) { sheetProgress(100, "Done. Opening the installer…"); sheetOk.setText("Install"); sheetOk.setEnabled(true); sheetOk.setAlpha(1f); sheetOk.setOnClickListener(x -> install(dm.getUriForDownloadedFile(id))); }
                        install(dm.getUriForDownloadedFile(id));
                    });
                    return;
                }
                if (st == DownloadManager.STATUS_FAILED) {
                    runOnUiThread(() -> { if (pd != null) pd.dismiss(); if (inSheet) { sheet.dismiss(); } card("Download failed", "Check your connection and try again later.", null, "OK", null, null, null, true); });
                    return;
                }
                if (tot > 0) { final int p = (int) (got * 100 / tot); runOnUiThread(() -> { pb.setProgress(p); if (inSheet) sheetProgress(p, p + "%"); }); }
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
            card("Almost there", "Open your Downloads app and tap CharaChat-update.apk to finish installing.", null, "OK", null, null, null, true);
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
    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req == LocalBridge.REQ_IMPORT) { if (res == RESULT_OK && data != null && data.getData() != null) local.copyIn(data.getData()); return; }
        if (req == 7 && chooser != null) { chooser.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data)); chooser = null; }
    }
    // ---------- native app <-> website bridge ----------
    private void buildWebBar(FrameLayout root) {
        webBar = new LinearLayout(this);
        webBar.setGravity(Gravity.CENTER_VERTICAL);
        webBar.setBackgroundColor(BG);
        webBar.setPadding(dp(8), 0, dp(8), 0);
        TextView back = text("‹  Back to app", 15, LIME, true);
        back.setPadding(dp(10), dp(10), dp(14), dp(10));
        back.setOnClickListener(v -> closeWeb());
        webBar.addView(back);
        webBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46), Gravity.TOP);
        root.addView(webBar, lp);
    }

    /** Shows a page of the website (for features that aren't native yet). */
    void openWeb(String path) {
        if (nat == null || base == null) return;
        webMode = true;
        clearHist = true;
        nat.showLayer(false);
        webBar.setVisibility(View.VISIBLE);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) web.getLayoutParams();
        lp.topMargin = dp(46);
        web.setLayoutParams(lp);
        web.loadUrl(base + path);
    }

    void closeWeb() {
        webMode = false;
        webBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) web.getLayoutParams();
        lp.topMargin = 0;
        web.setLayoutParams(lp);
        web.loadUrl("about:blank");
        if (nat != null) { nat.showLayer(true); nat.refreshCurrent(); }
    }

    /** Switch between the native app and the classic website view. */
    void setNative(boolean on) {
        prefs.edit().putBoolean("native", on).apply();
        Toast.makeText(this, on ? "Native app on. Restarting…" : "Classic mode on. Restarting…", Toast.LENGTH_SHORT).show();
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        finish();
        startActivity(i);
    }

    @Override public void onBackPressed() {
        if (webMode) { if (web.canGoBack()) web.goBack(); else closeWeb(); return; }
        if (nat != null && nat.back()) return;
        if (nat == null && web.canGoBack()) { web.goBack(); return; }
        super.onBackPressed();
    }
    @Override protected void onPause() { super.onPause(); CookieManager.getInstance().flush(); }
}
