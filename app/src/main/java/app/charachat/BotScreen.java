package app.charachat;

import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

/** One character: info, start / continue chat, and owner tools. */
class BotScreen extends Screen {
    private final int id;
    private LinearLayout body;

    BotScreen(int id) { this.id = id; }

    @Override View build() {
        LinearLayout c = U.col();
        c.addView(Bars.top("Character"));
        body = U.col();
        body.setPadding(U.dp(18), U.dp(8), U.dp(18), U.dp(24));
        c.addView(U.scroll(body), new LinearLayout.LayoutParams(U.MATCH, 0, 1f));
        return c;
    }

    @Override void resume() {
        Net.get("/api/character/" + id, (j, e) -> {
            body.removeAllViews();
            if (j == null) { body.addView(U.text(e == null ? "Not found." : e, 14, U.MUTED, false)); return; }
            draw(j);
        });
    }

    private void draw(final JSONObject j) {
        boolean mine = j.optBoolean("mine");
        View av = U.avatar(j.optInt("img"), j.optString("name"), 160, 24);
        int side = Math.min(U.dp(240), a().getResources().getDisplayMetrics().widthPixels - U.dp(36));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(side, side);
        ip.gravity = Gravity.CENTER_HORIZONTAL;
        body.addView(av, ip);
        TextView n = U.text(j.optString("name"), 26, U.TXT, true);
        n.setPadding(0, U.dp(12), 0, 0);
        body.addView(n);
        body.addView(U.text(j.optString("tagline"), 15, U.MUTED, false));
        TextView by = U.text("by " + (mine ? "you" : j.optString("owner")) + " · " + j.optInt("plays") + " plays", 12, U.DIM, false);
        by.setPadding(0, U.dp(4), 0, U.dp(8));
        body.addView(by);
        JSONArray tg = j.optJSONArray("tags");
        if (tg != null && tg.length() > 0) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < tg.length(); i++) sb.append('#').append(tg.optString(i)).append("  ");
            body.addView(U.text(sb.toString(), 13, U.LIME, false));
        }
        if (j.optBoolean("moderated")) {
            TextView m = U.text("Moderated: this bot is hidden until you fix it.\n" + j.optString("reason"), 13, U.RED, false);
            m.setBackground(U.box(U.CARD, U.RED, 12));
            m.setPadding(U.dp(12), U.dp(10), U.dp(12), U.dp(10));
            body.addView(m, U.lp(U.MATCH, U.WRAP, 0, 10, 0, 0));
        }
        TextView bio = U.text(j.optString("bio"), 15, U.TXT, false);
        bio.setLineSpacing(0, 1.15f);
        bio.setPadding(0, U.dp(14), 0, U.dp(14));
        body.addView(bio);
        final int chat = j.optInt("chat", 0);
        if (chat > 0) {
            body.addView(U.button("Continue chat", true, v -> a().go(new ChatScreen(chat))), U.lp(U.MATCH, U.WRAP, 0, 4, 0, 6));
            body.addView(U.button("New chat", false, v -> startChat(true)), U.lp(U.MATCH, U.WRAP, 0, 0, 0, 6));
        } else body.addView(U.button("Start chat", true, v -> startChat(false)), U.lp(U.MATCH, U.WRAP, 0, 4, 0, 6));
        if (mine) {
            body.addView(U.button("Edit", false, v -> a().go(new EditScreen(id, j))), U.lp(U.MATCH, U.WRAP, 0, 0, 0, 6));
            body.addView(U.button(j.optBoolean("public") ? "Make private" : "Make public", false, v ->
                    Net.post("/character/" + id + "/visibility", (x, y) -> {
                        if (x != null && x.optJSONArray("msgs") != null && x.optJSONArray("msgs").length() > 0) U.toast(x.optJSONArray("msgs").optString(0));
                        resume();
                    })), U.lp(U.MATCH, U.WRAP, 0, 0, 0, 6));
            body.addView(U.button("Delete bot", false, v -> U.confirm("Delete this bot?", "The bot and every chat with it will be deleted for good.", "Delete",
                    () -> Net.post("/character/" + id + "/delete", (x, y) -> a().back()))), U.lp(U.MATCH, U.WRAP, 0, 0, 0, 6));
        } else {
            body.addView(U.button("Hide this creator", false, v -> U.confirm("Hide creator?", "You won't see their bots in Discover. Undo it in Settings.", "Hide",
                    () -> Net.post("/block", (x, y) -> a().back(), "kind", "user", "value", String.valueOf(j.optInt("ownerId"))))), U.lp(U.MATCH, U.WRAP, 0, 0, 0, 6));
        }
    }

    private void startChat(boolean fresh) {
        String[] kv = fresh ? new String[]{"new", "1"} : new String[0];
        Net.post("/character/" + id + "/start", (x, y) -> {
            if (x == null) { U.toast(y); return; }
            String to = x.optString("to");
            try { a().go(new ChatScreen(Integer.parseInt(to.substring(to.lastIndexOf('/') + 1)))); } catch (Exception ex) { U.toast("Couldn't start the chat."); }
        }, kv);
    }
}

/** shared top bar */
final class Bars {
    static View top(String title) {
        LinearLayout r = U.row();
        r.setBackgroundColor(U.CARD);
        r.setPadding(U.dp(6), 0, U.dp(12), 0);
        TextView b = U.text("‹", 30, U.LIME, true);
        b.setGravity(Gravity.CENTER);
        b.setOnClickListener(v -> U.a.back());
        r.addView(b, new LinearLayout.LayoutParams(U.dp(48), U.dp(52)));
        r.addView(U.text(title, 18, U.TXT, true));
        return r;
    }
}
