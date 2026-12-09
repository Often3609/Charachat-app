package app.charachat;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.ViewGroup;
import android.webkit.*;
import android.widget.EditText;
import android.widget.FrameLayout;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/** A thin shell: shows the CharaChat server in a WebView. All rules are enforced by the server. */
public class MainActivity extends Activity {
    private WebView web;
    private SharedPreferences prefs;
    private ValueCallback<Uri[]> chooser;
    private String base;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("cc", MODE_PRIVATE);
        web = new WebView(this);
        setContentView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setUserAgentString(s.getUserAgentString() + " CharaChatApp/" + BuildConfig.APP_VERSION);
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
                if (r.isForMainFrame()) askRetry("Can't reach the server. It may be offline, or the address changed.");
            }
            @Override public void onPageFinished(WebView v, String url) { CookieManager.getInstance().flush(); }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onJsAlert(WebView v, String url, String msg, JsResult r) {
                new AlertDialog.Builder(MainActivity.this).setMessage(msg)
                    .setPositiveButton(android.R.string.ok, (d, w) -> r.confirm()).setOnCancelListener(d -> r.cancel()).show();
                return true;
            }
            @Override public boolean onJsConfirm(WebView v, String url, String msg, JsResult r) {
                new AlertDialog.Builder(MainActivity.this).setMessage(msg)
                    .setPositiveButton(android.R.string.ok, (d, w) -> r.confirm())
                    .setNegativeButton(android.R.string.cancel, (d, w) -> r.cancel())
                    .setOnCancelListener(d -> r.cancel()).show();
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
    }

    /** Address order: the owner's server.json in the GitHub repo (it follows the changing tunnel link), then the saved one. */
    private void start() {
        new Thread(() -> {
            String found = null;
            try {
                URL u = new URL("https://raw.githubusercontent.com/" + BuildConfig.GITHUB_REPO + "/main/server.json?t=" + System.currentTimeMillis());
                HttpURLConnection c = (HttpURLConnection) u.openConnection();
                c.setConnectTimeout(5000); c.setReadTimeout(5000);
                if (c.getResponseCode() == 200) {
                    BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream()));
                    StringBuilder sb = new StringBuilder(); String l;
                    while ((l = r.readLine()) != null) sb.append(l);
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"url\"\\s*:\\s*\"(https://[^\"]+)\"").matcher(sb);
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
        web.loadUrl(base + "/");
    }

    private void askAddress() {
        EditText t = new EditText(this);
        t.setHint("https://your-server-address");
        t.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(this).setTitle("Server address").setMessage("Ask the site owner for the address.").setView(t)
            .setCancelable(false)
            .setPositiveButton("Connect", (d, w) -> {
                String v = t.getText().toString().trim();
                if (!v.startsWith("https://")) { askAddress(); return; }
                prefs.edit().putString("url", v).apply();
                open(v);
            }).show();
    }

    private void askRetry(String msg) {
        new AlertDialog.Builder(this).setMessage(msg)
            .setPositiveButton("Retry", (d, w) -> start())
            .setNeutralButton("Change address", (d, w) -> askAddress())
            .setNegativeButton("Close", null).show();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req == 7 && chooser != null) { chooser.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data)); chooser = null; }
    }
    @Override public void onBackPressed() { if (web.canGoBack()) web.goBack(); else super.onBackPressed(); }
    @Override protected void onPause() { super.onPause(); CookieManager.getInstance().flush(); }
}
