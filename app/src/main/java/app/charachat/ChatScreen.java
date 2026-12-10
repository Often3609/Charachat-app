package app.charachat;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The chat: swipe / regenerate / edit / delete / rewind / copy, personas, wallpaper. The AI is called from the phone. */
class ChatScreen extends Screen {
    private final int id;
    private LinearLayout log, banner;
    private ScrollView sv;
    private EditText input;
    private View sendBtn;
    private FrameLayout root;
    private ImageView bgImg;
    private JSONObject cp = new JSONObject();
    private JSONArray msgs = new JSONArray(), personas = new JSONArray();
    private String name = "", uname = "You";
    private int img, persona;
    private boolean busy;
    private TextView title;
    private static final Pattern TOK = Pattern.compile("(\\*[^*\\n]+\\*|\"[^\"\\n]+\"|\u201c[^\u201d\\n]+\u201d)");

    ChatScreen(int id) { this.id = id; }

    @Override View build() {
        root = new FrameLayout(a());
        root.setBackgroundColor(U.BG);
        bgImg = new ImageView(a());
        bgImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(bgImg, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        LinearLayout col = U.col();
        LinearLayout bar = U.row();
        bar.setBackgroundColor(0xCC14161D);
        bar.setPadding(U.dp(6), 0, U.dp(6), 0);
        TextView back = U.text("‹", 30, U.LIME, true);
        back.setGravity(Gravity.CENTER);
        back.setOnClickListener(v -> a().back());
        bar.addView(back, new LinearLayout.LayoutParams(U.dp(44), U.dp(56)));
        title = U.text("", 17, U.TXT, true);
        title.setSingleLine(true);
        title.setOnClickListener(v -> { if (cid > 0) a().go(new BotScreen(cid)); });
        bar.addView(title, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
        TextView me = U.text("Persona", 13, U.LIME, true);
        me.setPadding(U.dp(12), U.dp(10), U.dp(12), U.dp(10));
        me.setOnClickListener(v -> pickPersona());
        bar.addView(me);
        col.addView(bar, new LinearLayout.LayoutParams(U.MATCH, U.dp(56)));
        banner = U.col();
        col.addView(banner);
        sv = new ScrollView(a());
        sv.setVerticalScrollBarEnabled(false);
        log = U.col();
        log.setPadding(U.dp(12), U.dp(8), U.dp(12), U.dp(8));
        sv.addView(log);
        col.addView(sv, new LinearLayout.LayoutParams(U.MATCH, 0, 1f));
        LinearLayout in = U.row();
        in.setBackgroundColor(0xCC14161D);
        in.setPadding(U.dp(10), U.dp(8), U.dp(10), U.dp(8));
        input = U.edit("Message", "", true);
        input.setMinLines(1);
        input.setMaxLines(5);
        input.setGravity(Gravity.CENTER_VERTICAL);
        in.addView(input, new LinearLayout.LayoutParams(0, U.WRAP, 1f));
        TextView send = U.text("Send", 15, U.BG, true);
        send.setGravity(Gravity.CENTER);
        send.setBackground(U.box(U.LIME, 0, 14));
        send.setOnClickListener(v -> send());
        sendBtn = send;
        in.addView(send, U.lp(U.dp(64), U.dp(46), 8, 0, 0, 0));
        col.addView(in);
        root.addView(col, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));
        return root;
    }

    private int cid;

    @Override void resume() { if (!busy) load(); }

    private void load() {
        Net.get("/api/chat/" + id, (j, e) -> {
            if (j == null) { U.toast(e == null ? "Chat not found." : e); a().back(); return; }
            name = j.optString("name");
            cid = j.optInt("cid");
            img = j.optInt("img");
            uname = j.optString("uname", "You");
            msgs = j.optJSONArray("msgs");
            personas = j.optJSONArray("personas");
            persona = j.optInt("persona");
            cp = j.optJSONObject("chat") == null ? new JSONObject() : j.optJSONObject("chat");
            title.setText(name);
            applyBg();
            banner.removeAllViews();
            if (!Llm.ready()) {
                TextView b = U.text("No AI connected. Tap here to add your API URL and key.", 13, U.BG, true);
                b.setBackgroundColor(U.LIME);
                b.setPadding(U.dp(14), U.dp(10), U.dp(14), U.dp(10));
                b.setOnClickListener(v -> a().go(new SettingsScreen()));
                banner.addView(b);
            }
            render();
            toBottom();
        });
    }

    private void applyBg() {
        String bg = cp.optString("bg");
        float op = cp.optInt("bg_opacity", 35) / 100f;
        bgImg.setAlpha(Math.max(0.15f, op));
        if (bg.startsWith("media:")) { try { Net.image(bgImg, Integer.parseInt(bg.substring(6))); return; } catch (Exception ignored) {} }
        bgImg.setTag(null);
        if (bg.startsWith("preset:")) {
            String k = bg.substring(7);
            int[] cols = k.equals("limelight") ? new int[]{0xFF3B4A0A, 0xFF05060A, 0xFF0F2F6B}
                    : k.equals("midnight") ? new int[]{0xFF0B1F57, 0xFF03040A} : new int[]{0xFF1558C9, 0xFF04050A, 0xFF2B3A06};
            bgImg.setImageDrawable(new GradientDrawable(GradientDrawable.Orientation.TL_BR, cols));
            bgImg.setAlpha(1f);
        } else bgImg.setImageDrawable(null);
    }

    private void toBottom() { if (cp.optBoolean("autoscroll", true)) sv.post(() -> sv.fullScroll(View.FOCUS_DOWN)); }

    // ---------- rendering ----------
    private CharSequence styled(String t) {
        int ca = parse(cp.optString("color_action", "#8fb0ff")), cq = parse(cp.optString("color_quote", "#ecffa6"));
        SpannableStringBuilder sb = new SpannableStringBuilder();
        Matcher m = TOK.matcher(t);
        int last = 0;
        while (m.find()) {
            sb.append(t, last, m.start());
            String tok = m.group();
            boolean act = tok.charAt(0) == '*';
            int s = sb.length();
            sb.append(act ? tok.substring(1, tok.length() - 1) : tok);
            sb.setSpan(new ForegroundColorSpan(act ? ca : cq), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (act) sb.setSpan(new StyleSpan(Typeface.ITALIC), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            last = m.end();
        }
        sb.append(t, last, t.length());
        return sb;
    }

    private static int parse(String c) { try { return android.graphics.Color.parseColor(c); } catch (Exception e) { return 0xFFFFFFFF; } }

    private TextView bubble(boolean user, String text) {
        TextView t = U.text("", 16, U.TXT, false);
        t.setTextSize(cp.optInt("font_size", 16));
        String ff = cp.optString("font_family", "system");
        t.setTypeface(ff.equals("serif") ? Typeface.SERIF : ff.equals("mono") ? Typeface.MONOSPACE : Typeface.SANS_SERIF);
        t.setText(styled(text));
        t.setLineSpacing(0, 1.12f);
        t.setBackground(U.box(user ? 0xE61558C9 : 0xE614161D, user ? 0 : U.LINE, 18));
        t.setPadding(U.dp(14), U.dp(10), U.dp(14), U.dp(10));
        t.setMaxWidth((int) (a().getResources().getDisplayMetrics().widthPixels * (user ? 0.82f : 0.9f)));
        t.setTextIsSelectable(false);
        return t;
    }

    private TextView lastBody;

    private void render() {
        log.removeAllViews();
        lastBody = null;
        for (int i = 0; i < msgs.length(); i++) {
            final JSONObject m = msgs.optJSONObject(i);
            final boolean user = m.optString("role").equals("user"), last = i == msgs.length() - 1;
            LinearLayout w = U.col();
            w.setGravity(user ? Gravity.END : Gravity.START);
            if (!user) {
                LinearLayout who = U.row();
                who.addView(U.avatar(img, name, 22, 11), new LinearLayout.LayoutParams(U.dp(22), U.dp(22)));
                who.addView(U.text(name, 12, U.MUTED, true), U.lp(U.WRAP, U.WRAP, 6, 0, 0, 0));
                w.addView(who, U.lp(U.WRAP, U.WRAP, 2, 6, 0, 3));
            } else w.setPadding(0, U.dp(6), 0, 0);
            TextView b = bubble(user, m.optString("content"));
            b.setOnClickListener(v -> actions(m, last));
            w.addView(b);
            if (!user && last) {
                LinearLayout sw = U.row();
                int n = m.optInt("n", 1), k = m.optInt("i", 0);
                TextView prev = U.text("‹", 22, k > 0 ? U.LIME : U.DIM, true);
                prev.setPadding(U.dp(12), U.dp(2), U.dp(12), U.dp(2));
                if (k > 0) prev.setOnClickListener(v -> swipe(m, -1));
                TextView cnt = U.text((k + 1) + "/" + n, 13, U.MUTED, false);
                TextView next = U.text(k < n - 1 ? "›" : "↻", 22, U.LIME, true);
                next.setPadding(U.dp(12), U.dp(2), U.dp(12), U.dp(2));
                next.setOnClickListener(v -> { if (k < n - 1) swipe(m, 1); else regen(); });
                sw.addView(prev);
                sw.addView(cnt);
                sw.addView(next);
                w.addView(sw);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(U.MATCH, U.WRAP);
            log.addView(w, lp);
            if (last && !user) lastBody = b;
        }
    }

    // ---------- message tools ----------
    private void actions(final JSONObject m, boolean last) {
        if (busy) return;
        final int mid = m.optInt("id");
        U.pick("Message", new String[]{"Copy", "Edit", "Rewind to here", "Delete"}, which -> {
            if (which == 0) {
                ((ClipboardManager) a().getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("message", m.optString("content")));
                U.toast("Copied");
            } else if (which == 1) {
                final EditText t = U.edit("", m.optString("content"), true);
                U.card("Edit message", null, t, "Save", () -> {
                    String v = t.getText().toString().trim();
                    if (!v.isEmpty()) tool("/chat/" + id + "/msg/" + mid + "/edit", jo("content", v));
                }, "Cancel", null, true);
            } else if (which == 2) {
                U.confirm("Rewind?", "Everything after this message will be deleted.", "Rewind", () -> tool("/chat/" + id + "/msg/" + mid + "/rewind", new JSONObject()));
            } else U.confirm("Delete message?", "This can't be undone.", "Delete", () -> tool("/chat/" + id + "/msg/" + mid + "/delete", new JSONObject()));
        });
    }

    private static JSONObject jo(String k, String v) {
        JSONObject o = new JSONObject();
        try { o.put(k, v); } catch (Exception ignored) {}
        return o;
    }

    private void tool(String path, JSONObject body) {
        Net.postJson(path, body, (j, e) -> { if (j == null || !j.optBoolean("ok", true)) U.toast(e == null ? "That didn't work." : e); load(); });
    }

    private void swipe(JSONObject m, int dir) {
        if (busy) return;
        JSONObject b = new JSONObject();
        try { b.put("dir", dir); } catch (Exception ignored) {}
        tool("/chat/" + id + "/msg/" + m.optInt("id") + "/swipe", b);
    }

    private void pickPersona() {
        if (personas == null) return;
        final String[] names = new String[personas.length() + 1];
        names[0] = "Use my default";
        for (int i = 0; i < personas.length(); i++) names[i + 1] = personas.optJSONObject(i).optString("name") + (personas.optJSONObject(i).optInt("id") == persona ? "  ✓" : "");
        U.pick("Who are you in this chat?", names, which -> {
            JSONObject b = new JSONObject();
            try { b.put("persona_id", which == 0 ? JSONObject.NULL : personas.optJSONObject(which - 1).optInt("id")); } catch (Exception ignored) {}
            Net.postJson("/chat/" + id + "/persona", b, (j, e) -> { U.toast("Saved"); load(); });
        });
    }

    // ---------- sending ----------
    private void send() {
        final String text = input.getText().toString().trim();
        if (text.isEmpty() || busy) return;
        if (!Llm.ready()) { a().go(new SettingsScreen()); return; }
        input.setText("");
        run(text, false);
    }

    private void regen() { if (!busy) { if (!Llm.ready()) { a().go(new SettingsScreen()); return; } run("", true); } }

    private void run(final String text, final boolean regen) {
        busy = true;
        sendBtn.setAlpha(0.4f);
        final TextView body;
        if (regen && lastBody != null) body = lastBody;
        else {
            LinearLayout u = U.col();
            u.setGravity(Gravity.END);
            u.addView(bubble(true, text));
            log.addView(u, U.lp(U.MATCH, U.WRAP, 0, 6, 0, 0));
            body = bubble(false, "…");
            log.addView(body, U.lp(U.WRAP, U.WRAP, 0, 8, 0, 0));
        }
        body.setText("…");
        toBottom();
        JSONObject pb = new JSONObject();
        try { pb.put("message", text); pb.put("regen", regen); } catch (Exception ignored) {}
        Net.postJson("/chat/" + id + "/prepare", pb, (pj, pe) -> {
            if (pj == null || pj.optJSONArray("messages") == null) { fail(body, pe == null ? "Couldn't prepare the message." : pe); return; }
            Llm.chat(pj.optJSONArray("messages"), pj.optInt("max_tokens", 900), new Llm.Listener() {
                @Override public void part(String s) { if (cp.optBoolean("streaming", true) && !s.isEmpty()) { body.setText(styled(s)); toBottom(); } }
                @Override public void done(String full, String err) {
                    if (err != null && full.isEmpty()) { fail(body, err); return; }
                    if (full.isEmpty()) { fail(body, "Your AI sent an empty reply. Try again."); return; }
                    body.setText(styled(full));
                    JSONObject cb = new JSONObject();
                    try { cb.put("message", text); cb.put("reply", full); cb.put("regen", regen); } catch (Exception ignored) {}
                    Net.postJson("/chat/" + id + "/commit", cb, (j, e) -> { busy = false; sendBtn.setAlpha(1f); load(); });
                }
            });
        });
    }

    private void fail(TextView body, String msg) {
        body.setText(msg);
        busy = false;
        sendBtn.setAlpha(1f);
        Net.UI.postDelayed(this::load, 2500);
    }
}
