package app.charachat;

import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;

/** Discover feed: search, tags, popular/new, and recent chats. */
class HomeScreen extends Screen {
    private LinearLayout list;
    private EditText search;
    private String tag = "", sort = "new";
    private TextView sortBtn;

    @Override View build() {
        LinearLayout c = U.col();
        c.setPadding(U.dp(14), U.dp(14), U.dp(14), 0);
        LinearLayout top = U.row();
        top.addView(U.text("Discover", 24, U.TXT, true), new LinearLayout.LayoutParams(0, U.WRAP, 1f));
        sortBtn = U.text("Newest", 13, U.LIME, true);
        sortBtn.setPadding(U.dp(12), U.dp(8), U.dp(12), U.dp(8));
        sortBtn.setOnClickListener(v -> { sort = sort.equals("new") ? "popular" : "new"; sortBtn.setText(sort.equals("new") ? "Newest" : "Popular"); load(); });
        top.addView(sortBtn);
        c.addView(top);
        search = U.edit("Search characters", "", false);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((v, id, ev) -> { load(); return true; });
        c.addView(search, U.lp(U.MATCH, U.WRAP, 0, 8, 0, 8));
        list = U.col();
        c.addView(U.scroll(list), new LinearLayout.LayoutParams(U.MATCH, 0, 1f));
        return c;
    }

    @Override void resume() { load(); }

    private void load() {
        String q = "/api/feed?sort=" + sort + "&tag=" + enc(tag) + "&q=" + enc(search.getText().toString().trim());
        Net.get(q, (j, e) -> {
            list.removeAllViews();
            if (j == null) { list.addView(U.text(e, 14, U.MUTED, false)); return; }
            JSONArray rec = j.optJSONArray("recent");
            if (rec != null && rec.length() > 0) {
                list.addView(U.label("CONTINUE"));
                HorizontalScrollView hs = new HorizontalScrollView(a());
                hs.setHorizontalScrollBarEnabled(false);
                LinearLayout r = U.row();
                for (int i = 0; i < rec.length(); i++) {
                    final JSONObject o = rec.optJSONObject(i);
                    LinearLayout chip = U.row();
                    chip.setBackground(U.box(U.CARD, U.LINE, 16));
                    chip.setPadding(U.dp(8), U.dp(8), U.dp(14), U.dp(8));
                    chip.addView(U.avatar(o.optInt("img"), o.optString("name"), 40, 20), new LinearLayout.LayoutParams(U.dp(40), U.dp(40)));
                    chip.addView(U.text(o.optString("name"), 14, U.TXT, true), U.lp(U.WRAP, U.WRAP, 8, 0, 0, 0));
                    chip.setOnClickListener(v -> a().go(new ChatScreen(o.optInt("id"))));
                    r.addView(chip, U.lp(U.WRAP, U.WRAP, 0, 0, 8, 0));
                }
                hs.addView(r);
                list.addView(hs);
            }
            JSONArray tags = j.optJSONArray("tags");
            if (tags != null && tags.length() > 0) {
                HorizontalScrollView hs = new HorizontalScrollView(a());
                hs.setHorizontalScrollBarEnabled(false);
                LinearLayout r = U.row();
                r.addView(chip("All", tag.isEmpty(), ""), U.lp(U.WRAP, U.WRAP, 0, 10, 6, 6));
                for (int i = 0; i < tags.length(); i++) r.addView(chip(tags.optString(i), tag.equals(tags.optString(i)), tags.optString(i)), U.lp(U.WRAP, U.WRAP, 0, 10, 6, 6));
                hs.addView(r);
                list.addView(hs);
            }
            JSONArray ch = j.optJSONArray("chars");
            if (ch == null || ch.length() == 0) { list.addView(U.text("No characters yet. Tap + to make the first one.", 14, U.MUTED, false)); return; }
            grid(list, ch, false);
        });
    }

    private TextView chip(String s, boolean on, final String value) {
        TextView t = U.text(s, 13, on ? U.BG : U.TXT, true);
        t.setBackground(U.box(on ? U.LIME : U.CARD, on ? 0 : U.LINE, 16));
        t.setPadding(U.dp(14), U.dp(8), U.dp(14), U.dp(8));
        t.setOnClickListener(v -> { tag = value; load(); });
        return t;
    }

    static String enc(String s) { try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return ""; } }

    /** responsive grid of bot cards */
    static void grid(LinearLayout into, JSONArray chars, boolean mine) {
        int w = U.a.getResources().getDisplayMetrics().widthPixels;
        int cols = Math.max(2, Math.min(5, w / U.dp(170)));
        int side = (w - U.dp(28)) / cols - U.dp(24);
        LinearLayout row = null;
        for (int i = 0; i < chars.length(); i++) {
            if (i % cols == 0) {
                row = U.row();
                row.setBaselineAligned(false);
                row.setGravity(Gravity.TOP);
                into.addView(row, U.lp(U.MATCH, U.WRAP, 0, 0, 0, 10));
            }
            row.addView(card(chars.optJSONObject(i), mine, side), U.lp(0, U.WRAP, 4, 0, 4, 0));
            ((LinearLayout.LayoutParams) row.getChildAt(row.getChildCount() - 1).getLayoutParams()).weight = 1f;
        }
        if (row != null) for (int k = chars.length() % cols; k != 0 && k < cols; k++) {
            LinearLayout.LayoutParams fp = U.lp(0, 1, 4, 0, 4, 0);
            fp.weight = 1f;
            row.addView(new View(U.a), fp);
        }
        into.addView(new View(U.a), new LinearLayout.LayoutParams(1, U.dp(16)));
    }

    private static View card(final JSONObject o, boolean mine, int side) {
        LinearLayout c = U.col();
        c.setBackground(U.box(U.CARD, U.LINE, 16));
        c.setPadding(U.dp(8), U.dp(8), U.dp(8), U.dp(10));
        View img = U.avatar(o.optInt("img"), o.optString("name"), 120, 12);
        c.addView(img, new LinearLayout.LayoutParams(U.MATCH, side));
        TextView n = U.text(o.optString("name"), 15, U.TXT, true);
        n.setSingleLine(true);
        n.setPadding(U.dp(2), U.dp(8), 0, 0);
        c.addView(n);
        TextView t = U.text(o.optString("tagline"), 12, U.MUTED, false);
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPadding(U.dp(2), U.dp(2), 0, 0);
        c.addView(t);
        String meta = mine ? (o.optBoolean("moderated") ? "Moderated" : o.optBoolean("public") ? "Public" : "Private") + " · " + o.optInt("plays") + " plays"
                : "by " + o.optString("owner") + " · " + o.optInt("plays") + " plays";
        TextView m = U.text(meta, 11, o.optBoolean("moderated") && mine ? U.RED : U.DIM, false);
        m.setSingleLine(true);
        m.setPadding(U.dp(2), U.dp(4), 0, 0);
        c.addView(m);
        c.setOnClickListener(v -> U.a.go(new BotScreen(o.optInt("id"))));
        return c;
    }
}
