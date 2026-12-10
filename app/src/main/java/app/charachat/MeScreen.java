package app.charachat;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

class MeScreen extends Screen {
    private LinearLayout body;

    @Override View build() {
        body = U.col();
        body.setPadding(U.dp(16), U.dp(16), U.dp(16), U.dp(16));
        return U.scroll(body);
    }

    @Override void resume() {
        Net.get("/api/profile", (j, e) -> {
            body.removeAllViews();
            if (j == null) { body.addView(U.text(e, 14, U.MUTED, false)); return; }
            JSONObject u = j.optJSONObject("user");
            LinearLayout h = U.row();
            h.addView(U.avatar(u.optInt("avatar"), u.optString("name"), 72, 36), new LinearLayout.LayoutParams(U.dp(72), U.dp(72)));
            LinearLayout t = U.col();
            t.addView(U.text(u.optString("name"), 22, U.TXT, true));
            t.addView(U.text("@" + u.optString("username") + " · " + j.optInt("chats") + " chats", 13, U.MUTED, false));
            h.addView(t, U.lp(U.WRAP, U.WRAP, 14, 0, 0, 0));
            body.addView(h);
            LinearLayout nb = U.row();
            nb.addView(U.button("Personas", false, v -> a().go(new PersonasScreen())), U.lp(U.WRAP, U.WRAP, 0, 14, 8, 0));
            nb.addView(U.button("Settings", false, v -> a().go(new SettingsScreen())), U.lp(U.WRAP, U.WRAP, 0, 14, 8, 0));
            nb.addView(U.button("Help", false, v -> a().go(new HelpScreen())), U.lp(U.WRAP, U.WRAP, 0, 14, 0, 0));
            body.addView(nb);
            TextView mb = U.text("My bots", 18, U.TXT, true);
            mb.setPadding(0, U.dp(20), 0, U.dp(8));
            body.addView(mb);
            JSONArray mine = j.optJSONArray("mine");
            if (mine.length() == 0) body.addView(U.text("You haven't made a bot yet. Tap + below.", 14, U.MUTED, false));
            else HomeScreen.grid(body, mine, true);
            body.addView(U.button("Log out", false, v -> U.confirm("Log out?", null, "Log out", () -> a().signOut())), U.lp(U.WRAP, U.WRAP, 0, 12, 0, 0));
        });
    }
}
