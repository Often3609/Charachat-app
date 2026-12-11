package app.charachat;

import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;

import org.json.JSONArray;
import org.json.JSONObject;

class PersonasScreen extends Screen {
    private LinearLayout list;
    private int max = 10, count;

    @Override View build() {
        LinearLayout c = U.col();
        c.addView(Bars.top("Personas"));
        list = U.col();
        list.setPadding(U.dp(16), U.dp(8), U.dp(16), U.dp(20));
        c.addView(U.scroll(list), new LinearLayout.LayoutParams(U.MATCH, 0, 1f));
        return c;
    }

    @Override void resume() {
        Net.get("/api/personas", (j, e) -> {
            list.removeAllViews();
            if (j == null) { list.addView(U.text(e, 14, U.MUTED, false)); return; }
            max = j.optInt("max", 10);
            JSONArray rows = j.optJSONArray("rows");
            count = rows.length();
            list.addView(U.text("A persona is who you are in a chat: a name and a short description the character knows.", 13, U.MUTED, false));
            list.addView(U.button("New persona", true, v -> editor(null)), U.lp(U.WRAP, U.WRAP, 0, 10, 0, 10));
            for (int i = 0; i < rows.length(); i++) {
                final JSONObject r = rows.optJSONObject(i);
                LinearLayout card = U.col();
                card.setBackground(U.box(U.CARD, U.LINE, 16));
                card.setPadding(U.dp(14), U.dp(12), U.dp(14), U.dp(12));
                card.addView(U.text(r.optString("name") + (r.optBoolean("default") ? "  · default" : ""), 16, U.TXT, true));
                card.addView(U.text(r.optString("description"), 13, U.MUTED, false));
                LinearLayout b = U.row();
                b.addView(U.button("Edit", false, v -> editor(r)), U.lp(U.WRAP, U.WRAP, 0, 8, 6, 0));
                b.addView(U.button(r.optBoolean("default") ? "Unset default" : "Make default", false, v ->
                        Net.post("/personas/" + r.optInt("id") + "/default", (x, y) -> resume(), r.optBoolean("default") ? new String[]{"off", "1"} : new String[0])), U.lp(U.WRAP, U.WRAP, 0, 8, 6, 0));
                b.addView(U.button("Delete", false, v -> U.confirm("Delete persona?", null, "Delete", () -> Net.post("/personas/" + r.optInt("id") + "/delete", (x, y) -> resume()))), U.lp(U.WRAP, U.WRAP, 0, 8, 0, 0));
                card.addView(b);
                list.addView(card, U.lp(U.MATCH, U.WRAP, 0, 0, 0, 8));
            }
        });
    }

    private void editor(final JSONObject r) {
        if (r == null && count >= max) { U.toast("You can have up to " + max + " personas."); return; }
        LinearLayout f = U.col();
        final EditText n = U.edit("Name", r == null ? "" : r.optString("name"), false);
        final EditText d = U.edit("About you (optional)", r == null ? "" : r.optString("description"), true);
        f.addView(n, U.lp(U.MATCH, U.WRAP, 0, 0, 0, 8));
        f.addView(d);
        U.card(r == null ? "New persona" : "Edit persona", null, U.scroll(f), "Save", () -> {
            String[] kv = r == null ? new String[]{"name", n.getText().toString(), "description", d.getText().toString()}
                    : new String[]{"id", String.valueOf(r.optInt("id")), "name", n.getText().toString(), "description", d.getText().toString()};
            Net.post("/personas/save", (x, y) -> {
                if (x != null && !x.optBoolean("ok") && x.optJSONArray("msgs") != null && x.optJSONArray("msgs").length() > 0) U.toast(x.optJSONArray("msgs").optString(0));
                resume();
            }, kv);
        }, "Cancel", null, true);
    }
}
