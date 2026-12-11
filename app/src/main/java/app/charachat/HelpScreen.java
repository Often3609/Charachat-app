package app.charachat;

import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

class HelpScreen extends Screen {
    @Override View build() {
        LinearLayout c = U.col();
        c.addView(Bars.top("Help"));
        LinearLayout b = U.col();
        b.setPadding(U.dp(18), U.dp(12), U.dp(18), U.dp(24));
        String[][] qa = {
            {"How do I chat?", "Open a character in Home and tap Start chat. Tap a message to copy, edit, rewind or delete it. Use ‹ › under the last reply to swipe between versions, and ↻ to get a new one."},
            {"Connect your AI", "Open Me → Settings → AI connection and enter your API URL (ending in /v1), model and key. The key stays on this phone."},
            {"Make a bot", "Tap + at the bottom. You can upload an image or import a PNG/JSON character card. Bots must follow the rules shown under Bot rules; broken ones are moderated and kept private."},
            {"Personas", "Me → Personas lets you choose who you are in a chat. Pick one per chat with the Persona button."},
            {"Updates", "When a new version is out, the app shows an update pop-up when you open it."},
        };
        for (String[] x : qa) {
            b.addView(U.text(x[0], 16, U.LIME, true), U.lp(U.WRAP, U.WRAP, 0, 14, 0, 2));
            TextView t = U.text(x[1], 14, U.TXT, false);
            t.setLineSpacing(0, 1.15f);
            b.addView(t);
        }
        b.addView(U.text("Questions or bugs? Message the owner on Instagram.", 14, U.MUTED, false), U.lp(U.WRAP, U.WRAP, 0, 22, 0, 6));
        b.addView(U.button("@oftenRTX on Instagram", true, v -> {
            try { a().startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://instagram.com/oftenRTX"))); } catch (Exception ignored) {}
        }));
        c.addView(U.scroll(b), new LinearLayout.LayoutParams(U.MATCH, 0, 1f));
        return c;
    }
}
