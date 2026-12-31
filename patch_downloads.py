# Makes file downloads (bot cards, scripts) work inside the app. Safe to run twice.
import re, sys
p = "app/src/main/java/app/charachat/MainActivity.java"
s = open(p, encoding="utf-8").read()
if "setDownloadListener" in s:
    print("Already patched."); sys.exit(0)
mark = "        web.setWebChromeClient(new WebChromeClient() {"
if mark not in s:
    print("Could not find the spot to patch. Tell Claude."); sys.exit(1)
code = '''        web.setDownloadListener((url, ua, cd, mime, len) -> {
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
'''
open(p, "w", encoding="utf-8").write(s.replace(mark, code + mark, 1))
print("Patched.")
