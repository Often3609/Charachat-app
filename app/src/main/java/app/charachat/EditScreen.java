package app.charachat;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Create or edit a bot, including image upload and PNG/JSON card import. */
class EditScreen extends Screen {
    private static final String[] KEYS = {"name", "tagline", "bio", "description", "personality", "scenario", "greeting", "example_dialogue", "tags"};
    private static final String[] LABELS = {"Name", "Tagline (shown on cards)", "Bio (shown to people, never sent to the AI)", "Description (who they are)",
            "Personality", "Scenario (optional)", "Greeting (first message)", "Example dialogue (optional)", "Tags (comma separated, 1-5)"};
    private final int id;
    private final JSONObject src;
    private final EditText[] f = new EditText[KEYS.length];
    private final TextView[] errs = new TextView[KEYS.length];
    private Switch pub;
    private ImageView preview;
    private byte[] imgBytes;
    private String imgName = "bot.png";
    private int imageId;
    private boolean removeImg;
    private LinearLayout body;
    private TextView top;

    EditScreen(int id, JSONObject src) { this.id = id; this.src = src; if (src != null) imageId = src.optInt("img"); }

    @Override View build() {
        LinearLayout c = U.col();
        c.addView(Bars.top(id > 0 ? "Edit bot" : "New bot"));
        body = U.col();
        body.setPadding(U.dp(18), U.dp(8), U.dp(18), U.dp(30));
        c.addView(U.scroll(body), new LinearLayout.LayoutParams(U.MATCH, 0, 1f));
        draw(src);
        return c;
    }

    private void draw(JSONObject d) {
        body.removeAllViews();
        preview = new ImageView(a());
        preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        preview.setBackground(U.box(U.CARD, U.LINE, 20));
        preview.setClipToOutline(true);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(U.dp(120), U.dp(120));
        ip.gravity = Gravity.CENTER_HORIZONTAL;
        body.addView(preview, ip);
        showImage();
        LinearLayout br = U.row();
        br.setGravity(Gravity.CENTER);
        br.addView(U.button("Upload image", false, v -> a().pick("image/*", (n, b) -> { imgBytes = b; imgName = n; removeImg = false; showImage(); })), U.lp(U.WRAP, U.WRAP, 0, 8, 6, 0));
        br.addView(U.button("Remove", false, v -> { imgBytes = null; imageId = 0; removeImg = true; showImage(); }), U.lp(U.WRAP, U.WRAP, 0, 8, 0, 0));
        body.addView(br);
        if (id == 0) {
            body.addView(U.button("Import a PNG / JSON card", false, v -> a().pick("*/*", (n, b) ->
                    Net.upload("/api/import", "card", n, b, (j, e) -> {
                        if (j == null) { U.toast(e); return; }
                        if (!j.optBoolean("ok")) { U.toast(j.optString("message")); return; }
                        JSONObject card = j.optJSONObject("card");
                        imageId = card.optInt("image_id");
                        imgBytes = null;
                        draw(card);
                        U.toast("Imported. Check every field, add a bio and tagline.");
                    }))), U.lp(U.MATCH, U.WRAP, 0, 8, 0, 0));
        }
        for (int i = 0; i < KEYS.length; i++) {
            body.addView(U.label(LABELS[i]));
            String v = d == null ? "" : d.optString(KEYS[i]);
            if (KEYS[i].equals("tags") && d != null && d.optJSONArray("tags") != null) {
                JSONArray t = d.optJSONArray("tags");
                StringBuilder sb = new StringBuilder();
                for (int k = 0; k < t.length(); k++) { if (k > 0) sb.append(", "); sb.append(t.optString(k)); }
                v = sb.toString();
            }
            f[i] = U.edit("", v, !(i == 0 || i == 1 || i == 8));
            body.addView(f[i]);
            errs[i] = U.text("", 12, U.RED, false);
            errs[i].setVisibility(View.GONE);
            body.addView(errs[i]);
        }
        boolean isPub = d != null && (d.optBoolean("public") || "public".equals(d.optString("visibility")));
        pub = U.toggle("Public (everyone can find this bot)", isPub);
        body.addView(pub, U.lp(U.MATCH, U.WRAP, 0, 12, 0, 0));
        top = U.text("", 13, U.RED, false);
        body.addView(top);
        body.addView(U.button("Save", true, v -> save(v)), U.lp(U.MATCH, U.WRAP, 0, 10, 0, 6));
        body.addView(U.button("Bot rules", false, v -> Net.get("/api/rules", (j, e) -> {
            if (j == null) return;
            StringBuilder sb = new StringBuilder();
            JSONArray r = j.optJSONArray("rules");
            for (int i = 0; r != null && i < r.length(); i++) sb.append("• ").append(r.optString(i)).append("\n");
            U.card("Bot rules", sb.toString(), null, "OK", null, null, null, true);
        })));
    }

    private void showImage() {
        if (imgBytes != null) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = Math.max(1, imgBytes.length / 400000);
            Bitmap b = BitmapFactory.decodeByteArray(imgBytes, 0, imgBytes.length, o);
            if (b != null) { preview.setImageBitmap(b); return; }
        }
        if (imageId > 0) Net.image(preview, imageId); else { preview.setTag(null); preview.setImageDrawable(null); }
    }

    private void save(final View btn) {
        List<String> kv = new ArrayList<>();
        if (id > 0) { kv.add("id"); kv.add(String.valueOf(id)); }
        for (int i = 0; i < KEYS.length; i++) { kv.add(KEYS[i]); kv.add(f[i].getText().toString()); errs[i].setVisibility(View.GONE); }
        kv.add("visibility"); kv.add(pub.isChecked() ? "public" : "private");
        if (imgBytes == null && imageId > 0) { kv.add("image_id"); kv.add(String.valueOf(imageId)); }
        if (removeImg) { kv.add("remove_image"); kv.add("1"); }
        btn.setEnabled(false);
        top.setText("");
        Net.upload("/api/character/save", "image", imgName, imgBytes, (j, e) -> {
            btn.setEnabled(true);
            if (j == null) { top.setText(e); return; }
            if (!j.optBoolean("ok")) {
                JSONObject er = j.optJSONObject("errors");
                if (er == null) return;
                top.setText("Please fix the highlighted fields.");
                for (int i = 0; i < KEYS.length; i++) if (er.has(KEYS[i])) { errs[i].setText(er.optString(KEYS[i])); errs[i].setVisibility(View.VISIBLE); }
                if (er.has("image")) top.setText(er.optString("image"));
                if (er.has("_form")) top.setText(er.optString("_form"));
                return;
            }
            if (j.optBoolean("moderated")) U.toast("Saved, but moderated: it stays private. Open it to see why.");
            else U.toast(j.optBoolean("public") ? "Saved and public." : "Saved.");
            final int nid = j.optInt("id");
            if (id > 0) a().back(); else { a().back(); a().go(new BotScreen(nid)); }
        }, kv.toArray(new String[0]));
    }
}
