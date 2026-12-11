package app.charachat;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

/** All your chats. Long-press a chat to delete it. */
class LibraryScreen extends Screen {
    private LinearLayout list;

    @Override View build() {
        LinearLayout c = U.col();
        c.setPadding(U.dp(14), U.dp(14), U.dp(14), 0);
        c.addView(U.text("Chats", 24, U.TXT, true), U.lp(U.MATCH, U.WRAP, 0, 0, 0, 8));
        list = U.col();
        c.addView(U.scroll(list), new LinearLayout.LayoutParams(U.MATCH, 0, 1f));
        return c;
    }

    @Override void resume() {
        Net.get("/api/library", (j, e) -> {
            list.removeAllViews();
            if (j == null) { list.addView(U.text(e, 14, U.MUTED, false)); return; }
            JSONArray a = j.optJSONArray("chats");
            if (a == null || a.length() == 0) { list.addView(U.text("No chats yet. Open a character and say hi.", 14, U.MUTED, false)); return; }
            for (int i = 0; i < a.length(); i++) {
                final JSONObject o = a.optJSONObject(i);
                LinearLayout r = U.row();
                r.setBackground(U.box(U.CARD, U.LINE, 16));
                r.setPadding(U.dp(10), U.dp(10), U.dp(12), U.dp(10));
                r.addView(U.avatar(o.optInt("img"), o.optString("name"), 52, 26), new LinearLayout.LayoutParams(U.dp(52), U.dp(52)));
                LinearLayout t = U.col();
                t.addView(U.text(o.optString("name"), 16, U.TXT, true));
                TextView l = U.text(o.optString("last").replace('\n', ' '), 13, U.MUTED, false);
                l.setSingleLine(true);
                l.setEllipsize(android.text.TextUtils.TruncateAt.END);
                t.addView(l);
                r.addView(t, U.lp(0, U.WRAP, 12, 0, 0, 0));
                ((LinearLayout.LayoutParams) t.getLayoutParams()).weight = 1f;
                r.setOnClickListener(v -> a().go(new ChatScreen(o.optInt("id"))));
                r.setOnLongClickListener(v -> {
                    U.confirm("Delete chat?", "This deletes the whole conversation with " + o.optString("name") + ".", "Delete",
                            () -> Net.post("/chat/" + o.optInt("id") + "/delete", (x, y) -> resume()));
                    return true;
                });
                list.addView(r, U.lp(U.MATCH, U.WRAP, 0, 0, 0, 8));
            }
        });
    }
}
