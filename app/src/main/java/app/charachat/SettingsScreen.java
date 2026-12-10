package app.charachat;

import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

/** Profile, AI connection, chat look, wallpapers, blocked, devices, password, delete account. */
class SettingsScreen extends Screen {
    private LinearLayout body;

    @Override View build() {
        LinearLayout c = U.col();
        c.addView(Bars.top("Settings"));
        body = U.col();
        body.setPadding(U.dp(18), U.dp(4), U.dp(18), U.dp(30));
        c.addView(U.scroll(body), new LinearLayout.LayoutParams(U.MATCH, 0, 1f));
        return c;
    }

    @Override void resume() {
        Net.get("/api/settings", (j, e) -> {
            if (j == null) { body.removeAllViews(); body.addView(U.text(e, 14, U.MUTED, false)); return; }
            draw(j);
        });
    }

    private static JSONObject o(String k, Object v) {
        JSONObject x = new JSONObject();
        try { x.put(k, v); } catch (Exception ignored) {}
        return x;
    }

    private TextView head(String s) {
        TextView t = U.text(s, 18, U.LIME, true);
        t.setPadding(0, U.dp(24), 0, U.dp(4));
        return t;
    }

    private void msg(JSONObject j, String e) {
        if (j == null) { U.toast(e); return; }
        JSONArray m = j.optJSONArray("msgs");
        U.toast(m != null && m.length() > 0 ? m.optString(0) : j.optBoolean("ok") ? "Done" : "That didn't work.");
        resume();
    }

    private void draw(final JSONObject j) {
        body.removeAllViews();
        JSONObject u = j.optJSONObject("user");
        final JSONObject prefs = j.optJSONObject("prefs"), chat = prefs.optJSONObject("chat");

        body.addView(head("Profile"));
        LinearLayout pr = U.row();
        pr.addView(U.avatar(u.optInt("avatar"), u.optString("name"), 64, 32), new LinearLayout.LayoutParams(U.dp(64), U.dp(64)));
        LinearLayout pb = U.row();
        pb.addView(U.button("Change photo", false, v -> a().pick("image/*", (n, b) -> Net.upload("/settings/avatar", "file", n, b, this::msg))), U.lp(U.WRAP, U.WRAP, 12, 0, 6, 0));
        pb.addView(U.button("Remove", false, v -> Net.post("/settings/avatar", this::msg, "remove", "1")));
        pr.addView(pb);
        body.addView(pr);
        body.addView(U.label("Display name"));
        final EditText dn = U.edit("", u.optString("name"), false);
        body.addView(dn);
        body.addView(U.label("Username"));
        final EditText un = U.edit("", u.optString("username"), false);
        body.addView(un);
        body.addView(U.button("Save profile", false, v -> Net.post("/settings/profile", this::msg,
                "display_name", dn.getText().toString(), "username", un.getText().toString().trim())), U.lp(U.WRAP, U.WRAP, 0, 10, 0, 0));

        body.addView(head("AI connection"));
        body.addView(U.text("Your key is saved on this phone only and goes straight to your AI provider.", 12, U.MUTED, false));
        body.addView(U.label("API URL (ends in /v1)"));
        final EditText bu = U.edit("https://api.openai.com/v1", Llm.base(), false);
        bu.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        body.addView(bu);
        body.addView(U.label("Model"));
        final EditText md = U.edit("model name", Llm.model(), false);
        body.addView(md);
        body.addView(U.label("API key"));
        final EditText ky = U.edit("sk-...", Llm.key(), false);
        ky.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        body.addView(ky);
        LinearLayout ab = U.row();
        ab.addView(U.button("Test", false, v -> {
            String b = bu.getText().toString().trim();
            while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
            Llm.test(b, ky.getText().toString().trim(), (x, m) -> U.card("AI test", m, null, "OK", null, null, null, true));
        }), U.lp(U.WRAP, U.WRAP, 0, 10, 8, 0));
        ab.addView(U.button("Save", true, v -> {
            Llm.save(bu.getText().toString(), md.getText().toString(), ky.getText().toString());
            U.toast("Saved on this phone");
        }), U.lp(U.WRAP, U.WRAP, 0, 10, 0, 0));
        body.addView(ab);

        body.addView(head("Chat look"));
        final Switch st = U.toggle("Show text as it streams", chat.optBoolean("streaming", true));
        st.setOnCheckedChangeListener((b, on) -> Net.postJson("/settings/prefs", o("chat", o("streaming", on)), (x, y) -> {}));
        body.addView(st);
        final Switch as = U.toggle("Auto-scroll to new messages", chat.optBoolean("autoscroll", true));
        as.setOnCheckedChangeListener((b, on) -> Net.postJson("/settings/prefs", o("chat", o("autoscroll", on)), (x, y) -> {}));
        body.addView(as);
        body.addView(U.button("Text size: " + chat.optInt("font_size", 16), false, v -> U.pick("Text size", new String[]{"14", "16", "18", "20", "22"}, i ->
                Net.postJson("/settings/prefs", o("chat", o("font_size", 14 + 2 * i)), (x, y) -> resume()))), U.lp(U.MATCH, U.WRAP, 0, 6, 0, 0));
        final JSONArray presets = j.optJSONArray("presets"), walls = j.optJSONArray("walls");
        body.addView(U.button("Chat wallpaper", false, v -> {
            int np = presets.length(), nw = walls.length();
            String[] items = new String[1 + np + nw];
            final String[] refs = new String[1 + np + nw];
            items[0] = "None"; refs[0] = "";
            for (int i = 0; i < np; i++) { items[1 + i] = presets.optJSONObject(i).optString("name"); refs[1 + i] = presets.optJSONObject(i).optString("ref"); }
            for (int i = 0; i < nw; i++) { items[1 + np + i] = "My upload #" + walls.optInt(i); refs[1 + np + i] = "media:" + walls.optInt(i); }
            U.pick("Chat wallpaper", items, i -> Net.postJson("/settings/prefs", o("chat", o("bg", refs[i])), (x, y) -> U.toast("Saved")));
        }), U.lp(U.MATCH, U.WRAP, 0, 6, 0, 0));
        LinearLayout wb = U.row();
        wb.addView(U.button("Upload wallpaper", false, v -> a().pick("image/*", (n, b) -> Net.upload("/media/upload", "file", n, b, (x, y) -> {
            if (x == null) U.toast(y); else U.toast(x.optBoolean("ok") ? "Uploaded" : x.optString("message"));
            resume();
        }))), U.lp(U.WRAP, U.WRAP, 0, 6, 8, 0));
        if (walls.length() > 0) wb.addView(U.button("Delete one", false, v -> {
            String[] items = new String[walls.length()];
            for (int i = 0; i < items.length; i++) items[i] = "Delete upload #" + walls.optInt(i);
            U.pick("Delete wallpaper", items, i -> Net.post("/media/" + walls.optInt(i) + "/delete", (x, y) -> resume()));
        }), U.lp(U.WRAP, U.WRAP, 0, 6, 0, 0));
        body.addView(wb);

        body.addView(head("Hidden"));
        JSONArray bt = j.optJSONArray("blockedTags"), bus = j.optJSONArray("blockedUsers");
        if (bt.length() + bus.length() == 0) body.addView(U.text("Nothing hidden.", 13, U.MUTED, false));
        for (int i = 0; i < bt.length(); i++) body.addView(unblock("#" + bt.optString(i), "tag", bt.optString(i)));
        for (int i = 0; i < bus.length(); i++) body.addView(unblock(bus.optJSONObject(i).optString("name"), "user", String.valueOf(bus.optJSONObject(i).optInt("id"))));

        body.addView(head("Devices"));
        JSONArray dv = j.optJSONArray("devices");
        for (int i = 0; i < dv.length(); i++) {
            JSONObject d = dv.optJSONObject(i);
            body.addView(U.text(d.optString("device") + (d.optBoolean("me") ? "  (this device)" : ""), 14, U.TXT, false), U.lp(U.WRAP, U.WRAP, 0, 4, 0, 4));
        }
        if (dv.length() > 1) body.addView(U.button("Sign out other devices", false, v -> Net.post("/settings/devices/revoke-others", this::msg)));

        body.addView(head("Password"));
        final EditText cur = U.edit("Current password", "", false), nw = U.edit("New password (8+)", "", false), cf = U.edit("Repeat new password", "", false);
        for (EditText t : new EditText[]{cur, nw, cf}) { t.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD); body.addView(t, U.lp(U.MATCH, U.WRAP, 0, 4, 0, 4)); }
        body.addView(U.button("Change password", false, v -> Net.post("/settings/password", this::msg,
                "current", cur.getText().toString(), "new", nw.getText().toString(), "confirm", cf.getText().toString())));

        body.addView(head("Danger zone"));
        body.addView(U.button("Delete my account", false, v -> {
            final EditText pw = U.edit("Your password", "", false);
            pw.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            U.card("Delete account?", "All your bots, chats and uploads are deleted for good.", pw, "Delete", () ->
                    Net.post("/settings/delete-account", (x, y) -> {
                        if (x != null && x.optBoolean("ok")) Net.bootThen(() -> { a().user = null; a().reset(new AuthScreen()); }); else msg(x, y);
                    }, "password", pw.getText().toString()), "Cancel", null, true);
        }));
    }

    private View unblock(String label, final String kind, final String value) {
        LinearLayout r = U.row();
        r.addView(U.text(label, 14, U.TXT, false), new LinearLayout.LayoutParams(0, U.WRAP, 1f));
        r.addView(U.button("Unhide", false, v -> Net.post("/block", this::msg, "kind", kind, "value", value, "undo", "1")));
        return r;
    }
}
