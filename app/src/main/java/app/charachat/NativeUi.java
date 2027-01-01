package app.charachat;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;

/** The native app: sign in, home, library, profile, bot pages and chat. Anything not built yet opens the website inside the app. */
final class NativeUi {
    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    final MainActivity act;
    final FrameLayout layer, content;
    final NavBar nav;
    final ArrayList<Screen> stack = new ArrayList<>();
    final Screen[] tabs = new Screen[5];
    JSONObject me;
    int tab = 0;
    Screen shown;

    NativeUi(MainActivity a, FrameLayout root) {
        act = a;
        Ui.init(a);
        layer = new FrameLayout(a);
        layer.setBackground(new Ui.Ambient());
        layer.setVisibility(View.GONE);
        root.addView(layer, new FrameLayout.LayoutParams(MATCH, MATCH));
        content = new FrameLayout(a);
        layer.addView(content, new FrameLayout.LayoutParams(MATCH, MATCH));
        nav = new NavBar(a, new String[]{"Home", "Create", "Library", "Scripts", "Profile"},
                new int[]{Ui.HOME, Ui.PLUS, Ui.LIB, Ui.CODE, Ui.USER}, i -> pick(i));
        FrameLayout.LayoutParams nl = new FrameLayout.LayoutParams(MATCH, Ui.dp(64), Gravity.BOTTOM);
        nl.setMargins(Ui.dp(14), 0, Ui.dp(14), Ui.dp(12));
        layer.addView(nav, nl);
        nav.setVisibility(View.GONE);
    }

    // ---------- start and navigation ----------
    void start(String base) {
        Api.base = base;
        layer.setVisibility(View.VISIBLE);
        boot();
    }

    void showLayer(boolean on) { layer.setVisibility(on ? View.VISIBLE : View.GONE); }

    /** After the website closes, reload the screen that was open (a bot may have been created). */
    void refreshCurrent() { if (shown != null) shown.onShow(); }

    void boot() {
        showMsg("Connecting…");
        Api.get("/api/boot", (j, err) -> {
            if (err != null || j == null) { showError(err == null || "auth".equals(err) ? "Unexpected answer from the server." : err); return; }
            Api.csrf = j.optString("csrf");
            JSONObject u = j.optJSONObject("user");
            if (u == null) { me = null; stack.clear(); show(new AuthScreen(j.optBoolean("invite"))); }
            else { me = u; for (int i = 0; i < tabs.length; i++) tabs[i] = null; setTab(0); }
        });
    }

    boolean authFail(String err) {
        if (!"auth".equals(err)) return false;
        me = null;
        boot();
        return true;
    }

    void pick(int i) {
        if (i == 1) { act.openWeb("/create"); return; }
        if (i == 3) { act.openWeb("/scripts"); return; }
        setTab(i);
    }

    void setTab(int i) {
        tab = i;
        stack.clear();
        if (tabs[i] == null) tabs[i] = i == 0 ? new HomeScreen() : i == 2 ? new LibraryScreen() : new ProfileScreen();
        nav.select(i);
        show(tabs[i]);
    }

    void push(Screen s) { stack.add(s); show(s); }

    boolean back() {
        if (stack.isEmpty()) return false;
        Screen old = stack.remove(stack.size() - 1);
        old.onLeave();
        show(stack.isEmpty() ? tabs[tab] : stack.get(stack.size() - 1));
        return true;
    }

    void show(Screen s) {
        if (shown != null && shown != s) shown.onLeave();
        shown = s;
        content.removeAllViews();
        content.addView(s.view(), new FrameLayout.LayoutParams(MATCH, MATCH));
        boolean navOn = me != null && stack.isEmpty() && !(s instanceof AuthScreen);
        nav.setVisibility(navOn ? View.VISIBLE : View.GONE);
        content.setPadding(0, 0, 0, navOn ? Ui.dp(88) : 0);
        s.onShow();
    }

    void showMsg(String m) {
        LinearLayout c = new LinearLayout(act);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        c.addView(new ProgressBar(act));
        TextView t = Ui.tv(act, m, 14, Ui.MUTED, false);
        t.setPadding(0, Ui.dp(12), 0, 0);
        c.addView(t);
        content.removeAllViews();
        content.addView(c, new FrameLayout.LayoutParams(MATCH, MATCH));
        nav.setVisibility(View.GONE);
        content.setPadding(0, 0, 0, 0);
    }

    void showError(String m) {
        LinearLayout c = new LinearLayout(act);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        c.setPadding(Ui.dp(28), 0, Ui.dp(28), 0);
        TextView t = Ui.tv(act, m, 15, Ui.TXT, false);
        t.setGravity(Gravity.CENTER);
        c.addView(t);
        c.addView(Ui.space(act, 16));
        c.addView(Ui.btn(act, "Try again", true, v -> boot()));
        c.addView(Ui.space(act, 10));
        c.addView(Ui.btn(act, "Use classic mode", false, v -> act.setNative(false)));
        content.removeAllViews();
        content.addView(c, new FrameLayout.LayoutParams(MATCH, MATCH));
        nav.setVisibility(View.GONE);
        content.setPadding(0, 0, 0, 0);
    }

    void toast(String s) { Toast.makeText(act, s, Toast.LENGTH_SHORT).show(); }
    SharedPreferences sp() { return act.prefs; }

    int screenW() {
        DisplayMetrics dm = act.getResources().getDisplayMetrics();
        return dm.widthPixels;
    }

    // ---------- shared pieces ----------
    abstract class Screen {
        View v;
        View view() { if (v == null) v = build(); return v; }
        abstract View build();
        void onShow() {}
        void onLeave() {}
    }

    LinearLayout page() {
        LinearLayout c = new LinearLayout(act);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(16), Ui.dp(24));
        return c;
    }

    ScrollView scroll(View child) {
        ScrollView sv = new ScrollView(act);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(child, new FrameLayout.LayoutParams(MATCH, WRAP));
        return sv;
    }

    LinearLayout topBar(String title, View.OnClickListener onBack, View right) {
        LinearLayout r = new LinearLayout(act);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(10), Ui.dp(8), Ui.dp(10), Ui.dp(8));
        FrameLayout b = new FrameLayout(act);
        b.setBackground(Ui.glass(22));
        b.addView(Ui.icon(act, Ui.BACK, Ui.TXT, 22), new FrameLayout.LayoutParams(Ui.dp(22), Ui.dp(22), Gravity.CENTER));
        b.setOnClickListener(onBack);
        r.addView(b, new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(44)));
        TextView t = Ui.tv(act, title, 18, Ui.TXT, true);
        t.setSingleLine(true);
        t.setPadding(Ui.dp(12), 0, Ui.dp(8), 0);
        r.addView(t, new LinearLayout.LayoutParams(0, WRAP, 1f));
        if (right != null) r.addView(right);
        return r;
    }

    EditText field(String hint, boolean pw) {
        EditText e = new EditText(act);
        e.setHint(hint);
        e.setHintTextColor(0xFF7C8496);
        e.setTextColor(Ui.TXT);
        e.setTextSize(15);
        e.setSingleLine(true);
        e.setBackground(Ui.glass(16));
        e.setPadding(Ui.dp(16), Ui.dp(13), Ui.dp(16), Ui.dp(13));
        e.setInputType(pw ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD) : InputType.TYPE_CLASS_TEXT);
        return e;
    }

    ImageView picture(int imgId, int px, String fallbackLetter) {
        ImageView iv = new ImageView(act);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF1558C9, 0xFF0B2A66});
        iv.setBackground(g);
        if (imgId > 0) Api.image(iv, imgId, px);
        return iv;
    }

    int imgOf(JSONObject o, String key) { return o.isNull(key) ? 0 : o.optInt(key, 0); }

    String letter(String s) { return s == null || s.isEmpty() ? "?" : s.substring(0, 1).toUpperCase(); }

    LinearLayout charCard(final JSONObject c, int w) {
        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.glass(20));
        card.setClipToOutline(true);
        FrameLayout box = new FrameLayout(act);
        ImageView iv = picture(imgOf(c, "img"), w, "");
        box.addView(iv, new FrameLayout.LayoutParams(MATCH, MATCH));
        if (imgOf(c, "img") == 0) {
            TextView l = Ui.tv(act, letter(c.optString("name")), 40, Ui.TXT, true);
            l.setGravity(Gravity.CENTER);
            box.addView(l, new FrameLayout.LayoutParams(MATCH, MATCH));
        }
        if (!c.optBoolean("public", true)) {
            TextView p = Ui.tv(act, "Private", 11, Ui.DARK, true);
            p.setBackground(Ui.rr(Ui.LIME, 0, 10));
            p.setPadding(Ui.dp(8), Ui.dp(3), Ui.dp(8), Ui.dp(3));
            FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP | Gravity.START);
            pl.setMargins(Ui.dp(8), Ui.dp(8), 0, 0);
            box.addView(p, pl);
        }
        card.addView(box, new LinearLayout.LayoutParams(w, w));
        LinearLayout tx = new LinearLayout(act);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(12));
        TextView n = Ui.tv(act, c.optString("name"), 15, Ui.TXT, true);
        n.setSingleLine(true);
        tx.addView(n);
        TextView t = Ui.tv(act, c.optString("tagline"), 12, Ui.MUTED, false);
        t.setMaxLines(2);
        tx.addView(t);
        String own = c.optString("owner", "");
        TextView o = Ui.tv(act, (own.isEmpty() ? "" : own + "  ·  ") + c.optInt("plays", 0) + " chats", 11, 0xFF7C8496, false);
        o.setPadding(0, Ui.dp(6), 0, 0);
        o.setSingleLine(true);
        tx.addView(o);
        card.addView(tx);
        card.setOnClickListener(v -> push(new CharacterScreen(c.optInt("id"))));
        return card;
    }

    /** Lays cards out in rows that fit the screen width. */
    void fillGrid(LinearLayout grid, JSONArray arr) {
        grid.removeAllViews();
        int gap = Ui.dp(12), sw = screenW() - Ui.dp(32);
        int cols = Math.max(2, sw / Ui.dp(190));
        int w = (sw - gap * (cols - 1)) / cols;
        LinearLayout row = null;
        for (int i = 0; i < arr.length(); i++) {
            if (i % cols == 0) {
                row = new LinearLayout(act);
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(MATCH, WRAP);
                rp.bottomMargin = gap;
                grid.addView(row, rp);
            }
            JSONObject c = arr.optJSONObject(i);
            if (c == null) continue;
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(w, WRAP);
            if (i % cols != 0) cp.leftMargin = gap;
            row.addView(charCard(c, w), cp);
        }
        if (arr.length() == 0) grid.addView(Ui.tv(act, "Nothing here yet.", 14, Ui.MUTED, false));
    }

    // ---------- sign in / create account ----------
    final class AuthScreen extends Screen {
        final boolean invite;
        boolean register;
        LinearLayout form;
        EditText name, user, email, pass, code;
        TextView err, submit;

        AuthScreen(boolean invite) { this.invite = invite; }

        View build() {
            LinearLayout c = page();
            c.setGravity(Gravity.CENTER_HORIZONTAL);
            c.setPadding(Ui.dp(22), Ui.dp(60), Ui.dp(22), Ui.dp(30));
            TextView w = Ui.tv(act, "Chara", 34, Ui.TXT, true);
            TextView w2 = Ui.tv(act, "Chat", 34, Ui.LIME, true);
            LinearLayout wm = new LinearLayout(act);
            wm.addView(w);
            wm.addView(w2);
            c.addView(wm);
            TextView sub = Ui.tv(act, "Chat with characters. Bring your own AI.", 14, Ui.MUTED, false);
            sub.setPadding(0, Ui.dp(6), 0, Ui.dp(26));
            c.addView(sub);
            form = new LinearLayout(act);
            form.setOrientation(LinearLayout.VERTICAL);
            form.setBackground(Ui.glass(26));
            form.setPadding(Ui.dp(18), Ui.dp(18), Ui.dp(18), Ui.dp(18));
            c.addView(form, new LinearLayout.LayoutParams(MATCH, WRAP));
            render();
            return scroll(c);
        }

        void render() {
            form.removeAllViews();
            user = field("Username or email", false);
            pass = field("Password", true);
            if (register) {
                name = field("Display name", false);
                email = field("Email (optional)", false);
                user.setHint("Username");
                form.addView(name);
                form.addView(Ui.space(act, 10));
                form.addView(user);
                form.addView(Ui.space(act, 10));
                form.addView(email);
                form.addView(Ui.space(act, 10));
                form.addView(pass);
                if (invite) { code = field("Invite code", false); form.addView(Ui.space(act, 10)); form.addView(code); }
            } else {
                form.addView(user);
                form.addView(Ui.space(act, 10));
                form.addView(pass);
            }
            err = Ui.tv(act, "", 13, Ui.RED, false);
            err.setPadding(0, Ui.dp(10), 0, 0);
            form.addView(err);
            form.addView(Ui.space(act, 12));
            submit = Ui.btn(act, register ? "Create account" : "Sign in", true, v -> go());
            form.addView(submit, new LinearLayout.LayoutParams(MATCH, WRAP));
            TextView t = Ui.tv(act, register ? "I already have an account" : "Create an account", 14, Ui.LIME, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Ui.dp(16), 0, Ui.dp(4));
            t.setOnClickListener(v -> { register = !register; render(); });
            form.addView(t);
        }

        void go() {
            String u = user.getText().toString().trim(), p = pass.getText().toString();
            if (u.isEmpty() || p.isEmpty()) { err.setText("Fill in both fields."); return; }
            err.setText("");
            submit.setEnabled(false);
            submit.setAlpha(.6f);
            String[] kv = register
                    ? new String[]{"display_name", name.getText().toString().trim(), "username", u, "email", email.getText().toString().trim(),
                        "password", p, "invite", code == null ? "" : code.getText().toString().trim()}
                    : new String[]{"username", u, "password", p};
            Api.form(register ? "/register" : "/login", kv, (j, e) -> {
                submit.setEnabled(true);
                submit.setAlpha(1f);
                if (e != null) { err.setText("auth".equals(e) ? "Unexpected answer from the server." : e); return; }
                if (j.optBoolean("ok")) { boot(); return; }
                JSONArray m = j.optJSONArray("msgs");
                err.setText(m != null && m.length() > 0 ? m.optString(0) : "Something went wrong.");
            });
        }
    }

    // ---------- home ----------
    final class HomeScreen extends Screen {
        String q = "", tag = "", sort = "new";
        boolean following, loaded;
        LinearLayout grid, chips, recent;
        EditText search;
        TextView recentTitle;

        View build() {
            LinearLayout c = page();
            LinearLayout head = new LinearLayout(act);
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView w = Ui.tv(act, "Chara", 24, Ui.TXT, true);
            TextView w2 = Ui.tv(act, "Chat", 24, Ui.LIME, true);
            head.addView(w);
            head.addView(w2);
            View sp = new View(act);
            head.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
            c.addView(head);
            c.addView(Ui.space(act, 12));
            LinearLayout sr = new LinearLayout(act);
            sr.setGravity(Gravity.CENTER_VERTICAL);
            sr.setBackground(Ui.glass(24));
            sr.setPadding(Ui.dp(14), 0, Ui.dp(8), 0);
            sr.addView(Ui.icon(act, Ui.SEARCH, Ui.MUTED, 20));
            search = new EditText(act);
            search.setHint("Search characters…");
            search.setHintTextColor(0xFF7C8496);
            search.setTextColor(Ui.TXT);
            search.setTextSize(15);
            search.setSingleLine(true);
            search.setBackground(null);
            search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            search.setPadding(Ui.dp(10), Ui.dp(13), Ui.dp(6), Ui.dp(13));
            search.setOnEditorActionListener((tv, id, ev) -> { q = search.getText().toString().trim(); load(); return true; });
            sr.addView(search, new LinearLayout.LayoutParams(0, WRAP, 1f));
            c.addView(sr, new LinearLayout.LayoutParams(MATCH, WRAP));
            c.addView(Ui.space(act, 12));
            HorizontalScrollView hs = new HorizontalScrollView(act);
            hs.setHorizontalScrollBarEnabled(false);
            chips = new LinearLayout(act);
            hs.addView(chips);
            c.addView(hs);
            recentTitle = Ui.tv(act, "Continue chatting", 18, Ui.TXT, true);
            recentTitle.setPadding(0, Ui.dp(18), 0, Ui.dp(10));
            recentTitle.setVisibility(View.GONE);
            c.addView(recentTitle);
            HorizontalScrollView rs = new HorizontalScrollView(act);
            rs.setHorizontalScrollBarEnabled(false);
            recent = new LinearLayout(act);
            rs.addView(recent);
            c.addView(rs);
            TextView t = Ui.tv(act, "Discover", 22, Ui.TXT, true);
            t.setPadding(0, Ui.dp(18), 0, Ui.dp(12));
            c.addView(t);
            grid = new LinearLayout(act);
            grid.setOrientation(LinearLayout.VERTICAL);
            c.addView(grid);
            return scroll(c);
        }

        void onShow() { if (!loaded) load(); }

        void chipRow(JSONArray tags) {
            chips.removeAllViews();
            addChip("New", !following && sort.equals("new") && tag.isEmpty(), () -> { following = false; sort = "new"; tag = ""; load(); });
            addChip("Popular", !following && sort.equals("popular"), () -> { following = false; sort = "popular"; tag = ""; load(); });
            addChip("Following", following, () -> { following = true; tag = ""; load(); });
            for (int i = 0; tags != null && i < tags.length(); i++) {
                final String tg = tags.optString(i);
                addChip(tg, tg.equals(tag), () -> { tag = tg.equals(tag) ? "" : tg; following = false; load(); });
            }
        }

        void addChip(String s, boolean on, final Runnable r) {
            TextView ch = Ui.chip(act, s, on, v -> r.run());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, WRAP);
            lp.rightMargin = Ui.dp(8);
            chips.addView(ch, lp);
        }

        void load() {
            loaded = true;
            String path = "/api/feed?q=" + Api.enc(q) + "&tag=" + Api.enc(tag) + "&sort=" + sort + (following ? "&feed=following" : "");
            Api.get(path, (j, e) -> {
                if (e != null) { if (authFail(e)) return; toast(e); return; }
                chipRow(j.optJSONArray("tags"));
                fillGrid(grid, j.optJSONArray("chars"));
                recent.removeAllViews();
                JSONArray r = j.optJSONArray("recent");
                recentTitle.setVisibility(r != null && r.length() > 0 ? View.VISIBLE : View.GONE);
                for (int i = 0; r != null && i < r.length(); i++) {
                    final JSONObject ch = r.optJSONObject(i);
                    if (ch == null) continue;
                    LinearLayout it = new LinearLayout(act);
                    it.setOrientation(LinearLayout.VERTICAL);
                    it.setGravity(Gravity.CENTER_HORIZONTAL);
                    ImageView iv = picture(imgOf(ch, "img"), 160, "");
                    Ui.circle(iv);
                    it.addView(iv, new LinearLayout.LayoutParams(Ui.dp(68), Ui.dp(68)));
                    TextView n = Ui.tv(act, ch.optString("name"), 12, Ui.TXT, false);
                    n.setSingleLine(true);
                    n.setGravity(Gravity.CENTER);
                    n.setPadding(0, Ui.dp(6), 0, 0);
                    it.addView(n, new LinearLayout.LayoutParams(Ui.dp(76), WRAP));
                    it.setOnClickListener(v -> push(new ChatScreen(ch.optInt("id"), ch.optString("name"), imgOf(ch, "img"), ch.optInt("cid"))));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, WRAP);
                    lp.rightMargin = Ui.dp(10);
                    recent.addView(it, lp);
                }
            });
        }
    }

    // ---------- a bot's page ----------
    final class CharacterScreen extends Screen {
        final int id;
        LinearLayout body;

        CharacterScreen(int id) { this.id = id; }

        View build() {
            LinearLayout root = new LinearLayout(act);
            root.setOrientation(LinearLayout.VERTICAL);
            root.addView(topBar("", v -> back(), null));
            body = page();
            body.addView(Ui.tv(act, "Loading…", 14, Ui.MUTED, false));
            root.addView(scroll(body), new LinearLayout.LayoutParams(MATCH, 0, 1f));
            return root;
        }

        void onShow() {
            Api.get("/api/character/" + id, (j, e) -> {
                if (e != null) { if (authFail(e)) return; body.removeAllViews(); body.addView(Ui.tv(act, e.equals("The server answered 404.") ? "This bot isn't available." : e, 14, Ui.MUTED, false)); return; }
                render(j);
            });
        }

        void render(final JSONObject c) {
            body.removeAllViews();
            int w = Math.min(screenW() - Ui.dp(32), Ui.dp(380));
            ImageView iv = picture(imgOf(c, "img"), w, "");
            GradientDrawable clip = Ui.rr(Ui.COBALT, 0, 26);
            iv.setBackground(clip);
            iv.setClipToOutline(true);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(w, w);
            ip.gravity = Gravity.CENTER_HORIZONTAL;
            body.addView(iv, ip);
            TextView n = Ui.tv(act, c.optString("name"), 26, Ui.TXT, true);
            n.setPadding(0, Ui.dp(16), 0, 0);
            body.addView(n);
            TextView o = Ui.tv(act, "by " + c.optString("owner", "someone") + "  ·  " + c.optInt("plays") + " chats", 13, Ui.LIME, false);
            o.setPadding(0, Ui.dp(4), 0, Ui.dp(8));
            o.setOnClickListener(v -> act.openWeb("/user/" + c.optInt("ownerId")));
            body.addView(o);
            if (!c.optString("tagline").isEmpty()) body.addView(Ui.tv(act, c.optString("tagline"), 15, Ui.TXT, false));
            LinearLayout tg = new LinearLayout(act);
            JSONArray tags = c.optJSONArray("tags");
            HorizontalScrollView hs = new HorizontalScrollView(act);
            hs.setHorizontalScrollBarEnabled(false);
            for (int i = 0; tags != null && i < tags.length(); i++) {
                TextView t = Ui.tv(act, tags.optString(i), 12, Ui.MUTED, false);
                t.setBackground(Ui.glass(14));
                t.setPadding(Ui.dp(10), Ui.dp(4), Ui.dp(10), Ui.dp(4));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, WRAP);
                lp.rightMargin = Ui.dp(6);
                tg.addView(t, lp);
            }
            hs.addView(tg);
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(MATCH, WRAP);
            hp.topMargin = Ui.dp(10);
            body.addView(hs, hp);
            if (!c.optString("bio").isEmpty()) {
                TextView b = Ui.tv(act, c.optString("bio"), 14, 0xFFD3D8E3, false);
                b.setPadding(0, Ui.dp(14), 0, 0);
                b.setLineSpacing(0, 1.15f);
                body.addView(b);
            }
            body.addView(Ui.space(act, 18));
            final int existing = c.isNull("chat") ? 0 : c.optInt("chat");
            if (existing > 0) {
                body.addView(Ui.btn(act, "Continue chat", true, v -> push(new ChatScreen(existing, c.optString("name"), imgOf(c, "img"), id))), new LinearLayout.LayoutParams(MATCH, WRAP));
                body.addView(Ui.space(act, 10));
                body.addView(Ui.btn(act, "Start a new chat", false, v -> startChat(c, true)), new LinearLayout.LayoutParams(MATCH, WRAP));
            } else {
                body.addView(Ui.btn(act, "Chat", true, v -> startChat(c, false)), new LinearLayout.LayoutParams(MATCH, WRAP));
            }
            if (c.optBoolean("mine")) {
                body.addView(Ui.space(act, 10));
                body.addView(Ui.btn(act, "Edit bot", false, v -> act.openWeb("/character/" + id + "/edit")), new LinearLayout.LayoutParams(MATCH, WRAP));
            }
        }

        void startChat(final JSONObject c, boolean fresh) {
            Api.form("/api/character/" + id + "/start", fresh ? new String[]{"new", "1"} : new String[0], (j, e) -> {
                if (e != null) { if (authFail(e)) return; toast(e); return; }
                int chat = j.optInt("chat");
                if (chat > 0) { stack.remove(this); push(new ChatScreen(chat, c.optString("name"), imgOf(c, "img"), id)); }
            });
        }
    }

    // ---------- library ----------
    final class LibraryScreen extends Screen {
        LinearLayout list;

        View build() {
            LinearLayout c = page();
            c.addView(Ui.tv(act, "Library", 28, Ui.TXT, true));
            c.addView(Ui.space(act, 12));
            list = new LinearLayout(act);
            list.setOrientation(LinearLayout.VERTICAL);
            c.addView(list);
            return scroll(c);
        }

        void onShow() {
            Api.get("/api/library", (j, e) -> {
                if (e != null) { if (authFail(e)) return; toast(e); return; }
                list.removeAllViews();
                JSONArray a = j.optJSONArray("chats");
                if (a == null || a.length() == 0) { list.addView(Ui.tv(act, "No chats yet. Pick a bot on Home to start one.", 14, Ui.MUTED, false)); return; }
                for (int i = 0; i < a.length(); i++) {
                    final JSONObject ch = a.optJSONObject(i);
                    if (ch == null) continue;
                    LinearLayout row = new LinearLayout(act);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setBackground(Ui.glass(20));
                    row.setPadding(Ui.dp(12), Ui.dp(12), Ui.dp(14), Ui.dp(12));
                    ImageView iv = picture(imgOf(ch, "img"), 160, "");
                    Ui.circle(iv);
                    row.addView(iv, new LinearLayout.LayoutParams(Ui.dp(52), Ui.dp(52)));
                    LinearLayout tx = new LinearLayout(act);
                    tx.setOrientation(LinearLayout.VERTICAL);
                    tx.setPadding(Ui.dp(12), 0, 0, 0);
                    TextView n = Ui.tv(act, ch.optString("name"), 16, Ui.TXT, true);
                    n.setSingleLine(true);
                    tx.addView(n);
                    TextView l = Ui.tv(act, ch.optString("last").replace('\n', ' '), 13, Ui.MUTED, false);
                    l.setSingleLine(true);
                    tx.addView(l);
                    row.addView(tx, new LinearLayout.LayoutParams(0, WRAP, 1f));
                    String at = ch.optString("at");
                    if (at.length() >= 10) row.addView(Ui.tv(act, at.substring(5, 10), 11, 0xFF7C8496, false));
                    row.setOnClickListener(v -> push(new ChatScreen(ch.optInt("id"), ch.optString("name"), imgOf(ch, "img"), ch.optInt("cid"))));
                    row.setOnLongClickListener(v -> {
                        new AlertDialog.Builder(act).setTitle("Delete this chat?").setMessage(ch.optString("name"))
                                .setPositiveButton("Delete", (d, w) -> Api.form("/chat/" + ch.optInt("id") + "/delete", new String[0], (r, er) -> onShow()))
                                .setNegativeButton("Cancel", null).show();
                        return true;
                    });
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
                    lp.bottomMargin = Ui.dp(10);
                    list.addView(row, lp);
                }
            });
        }
    }

    // ---------- profile ----------
    final class ProfileScreen extends Screen {
        LinearLayout box, grid;

        View build() {
            LinearLayout c = page();
            box = new LinearLayout(act);
            box.setOrientation(LinearLayout.VERTICAL);
            c.addView(box);
            grid = new LinearLayout(act);
            grid.setOrientation(LinearLayout.VERTICAL);
            c.addView(grid);
            return scroll(c);
        }

        void onShow() {
            Api.get("/api/profile", (j, e) -> {
                if (e != null) { if (authFail(e)) return; toast(e); return; }
                JSONObject u = j.optJSONObject("user");
                box.removeAllViews();
                LinearLayout card = new LinearLayout(act);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setBackground(Ui.glass(26));
                card.setPadding(Ui.dp(18), Ui.dp(18), Ui.dp(18), Ui.dp(18));
                ImageView av = picture(u == null ? 0 : imgOf(u, "avatar"), 220, "");
                Ui.circle(av);
                card.addView(av, new LinearLayout.LayoutParams(Ui.dp(84), Ui.dp(84)));
                TextView n = Ui.tv(act, u == null ? "" : u.optString("name"), 26, Ui.TXT, true);
                n.setPadding(0, Ui.dp(12), 0, 0);
                card.addView(n);
                card.addView(Ui.tv(act, "@" + (u == null ? "" : u.optString("username")) + "  ·  " + j.optJSONArray("mine").length() + " bots  ·  " + j.optInt("chats") + " chats", 13, Ui.MUTED, false));
                LinearLayout br = new LinearLayout(act);
                br.setPadding(0, Ui.dp(14), 0, 0);
                br.addView(Ui.btn(act, "Create a bot", true, v -> act.openWeb("/create")));
                View gap = new View(act);
                br.addView(gap, new LinearLayout.LayoutParams(Ui.dp(8), 1));
                br.addView(Ui.btn(act, "Settings", false, v -> push(new SettingsScreen())));
                card.addView(br);
                box.addView(card, new LinearLayout.LayoutParams(MATCH, WRAP));
                TextView t = Ui.tv(act, "Your bots", 22, Ui.TXT, true);
                t.setPadding(0, Ui.dp(22), 0, Ui.dp(12));
                box.addView(t);
                fillGrid(grid, j.optJSONArray("mine"));
            });
        }
    }

    // ---------- settings ----------
    final class SettingsScreen extends Screen {
        View build() {
            LinearLayout root = new LinearLayout(act);
            root.setOrientation(LinearLayout.VERTICAL);
            root.addView(topBar("Settings", v -> back(), null));
            LinearLayout c = page();
            SharedPreferences p = sp();
            c.addView(Ui.tv(act, "AI connection", 18, Ui.TXT, true));
            TextView hint = Ui.tv(act, "Your own API. Any OpenAI-style address works, for example https://api.openai.com/v1", 12, Ui.MUTED, false);
            hint.setPadding(0, Ui.dp(4), 0, Ui.dp(10));
            c.addView(hint);
            final EditText base = field("API URL", false), key = field("API key", true), model = field("Model name", false);
            base.setText(p.getString("llm_base", ""));
            key.setText(p.getString("llm_key", ""));
            model.setText(p.getString("llm_model", ""));
            final EditText temp = field("Temperature (0 to 2)", false), maxt = field("Max reply tokens (0 = default)", false);
            temp.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
            maxt.setInputType(InputType.TYPE_CLASS_NUMBER);
            temp.setText(p.getString("gen_temp", "0.8"));
            maxt.setText(p.getString("gen_max", "0"));
            c.addView(base);
            c.addView(Ui.space(act, 8));
            c.addView(key);
            c.addView(Ui.space(act, 8));
            c.addView(model);
            c.addView(Ui.space(act, 8));
            c.addView(temp);
            c.addView(Ui.space(act, 8));
            c.addView(maxt);
            c.addView(Ui.space(act, 12));
            c.addView(Ui.btn(act, "Save", true, v -> {
                sp().edit().putString("llm_base", base.getText().toString().trim()).putString("llm_key", key.getText().toString().trim())
                        .putString("llm_model", model.getText().toString().trim()).putString("gen_temp", temp.getText().toString().trim())
                        .putString("gen_max", maxt.getText().toString().trim()).apply();
                toast("Saved");
            }), new LinearLayout.LayoutParams(MATCH, WRAP));
            TextView more = Ui.tv(act, "More", 18, Ui.TXT, true);
            more.setPadding(0, Ui.dp(26), 0, Ui.dp(10));
            c.addView(more);
            c.addView(row("On-device models, themes and all settings", () -> act.openWeb("/settings")));
            c.addView(row("Personas", () -> act.openWeb("/personas")));
            c.addView(row("Check for updates", () -> { toast("Checking…"); act.checkUpdate(); }));
            c.addView(row("Use the classic app (website view)", () -> act.setNative(false)));
            c.addView(row("Sign out", () -> Api.form("/logout", new String[0], (j, e) -> { me = null; boot(); })));
            TextView ver = Ui.tv(act, "CharaChat " + BuildConfig.APP_VERSION + " · native beta", 12, 0xFF7C8496, false);
            ver.setPadding(0, Ui.dp(18), 0, 0);
            c.addView(ver);
            root.addView(scroll(c), new LinearLayout.LayoutParams(MATCH, 0, 1f));
            return root;
        }

        View row(String s, final Runnable r) {
            TextView t = Ui.tv(act, s, 15, Ui.TXT, false);
            t.setBackground(Ui.glass(16));
            t.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(16), Ui.dp(14));
            t.setOnClickListener(v -> r.run());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
            lp.bottomMargin = Ui.dp(8);
            t.setLayoutParams(lp);
            return t;
        }
    }

    // ---------- chat ----------
    final class ChatScreen extends Screen {
        final int chatId, cid, img;
        final String name;
        LinearLayout list, bar;
        ScrollView sv;
        EditText input;
        FrameLayout sendBtn;
        Ui.Icon sendIcon;
        Api.Handle handle;
        TextView live;
        boolean busy;
        String liveText = "";
        JSONArray msgs = new JSONArray();

        ChatScreen(int chatId, String name, int img, int cid) { this.chatId = chatId; this.name = name; this.img = img; this.cid = cid; }

        View build() {
            LinearLayout root = new LinearLayout(act);
            root.setOrientation(LinearLayout.VERTICAL);
            LinearLayout head = new LinearLayout(act);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.setPadding(Ui.dp(10), Ui.dp(8), Ui.dp(10), Ui.dp(8));
            head.setBackground(Ui.glass(0));
            FrameLayout b = new FrameLayout(act);
            b.addView(Ui.icon(act, Ui.BACK, Ui.TXT, 24), new FrameLayout.LayoutParams(Ui.dp(24), Ui.dp(24), Gravity.CENTER));
            b.setOnClickListener(v -> back());
            head.addView(b, new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(40)));
            ImageView iv = picture(img, 120, "");
            Ui.circle(iv);
            head.addView(iv, new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(40)));
            TextView n = Ui.tv(act, name, 17, Ui.TXT, true);
            n.setSingleLine(true);
            n.setPadding(Ui.dp(10), 0, 0, 0);
            head.addView(n, new LinearLayout.LayoutParams(0, WRAP, 1f));
            FrameLayout mo = new FrameLayout(act);
            mo.addView(Ui.icon(act, Ui.MORE, Ui.TXT, 24), new FrameLayout.LayoutParams(Ui.dp(24), Ui.dp(24), Gravity.CENTER));
            mo.setOnClickListener(v -> menu());
            head.addView(mo, new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(40)));
            root.addView(head, new LinearLayout.LayoutParams(MATCH, WRAP));

            list = new LinearLayout(act);
            list.setOrientation(LinearLayout.VERTICAL);
            list.setPadding(Ui.dp(12), Ui.dp(12), Ui.dp(12), Ui.dp(12));
            sv = new ScrollView(act);
            sv.setVerticalScrollBarEnabled(false);
            sv.addView(list, new FrameLayout.LayoutParams(MATCH, WRAP));
            root.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1f));

            bar = new LinearLayout(act);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setPadding(Ui.dp(10), Ui.dp(8), Ui.dp(10), Ui.dp(10));
            input = new EditText(act);
            input.setHint("Message " + name + "…");
            input.setHintTextColor(0xFF7C8496);
            input.setTextColor(Ui.TXT);
            input.setTextSize(15);
            input.setMaxLines(5);
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            input.setBackground(Ui.glass(24));
            input.setPadding(Ui.dp(16), Ui.dp(11), Ui.dp(16), Ui.dp(11));
            bar.addView(input, new LinearLayout.LayoutParams(0, WRAP, 1f));
            sendBtn = new FrameLayout(act);
            sendIcon = Ui.icon(act, Ui.SEND, Ui.DARK, 22);
            sendBtn.addView(sendIcon, new FrameLayout.LayoutParams(Ui.dp(22), Ui.dp(22), Gravity.CENTER));
            sendBtn.setBackground(Ui.rr(Ui.LIME, 0, 24));
            sendBtn.setOnClickListener(v -> { if (busy) stopGen(); else send(false); });
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(Ui.dp(48), Ui.dp(48));
            sl.leftMargin = Ui.dp(8);
            bar.addView(sendBtn, sl);
            root.addView(bar, new LinearLayout.LayoutParams(MATCH, WRAP));
            return root;
        }

        void onShow() { refresh(); }
        void onLeave() { if (handle != null) handle.cancel(); }

        void setBusy(boolean b) {
            busy = b;
            sendIcon.kind = b ? Ui.STOP : Ui.SEND;
            sendIcon.invalidate();
            sendBtn.setBackground(Ui.rr(b ? Ui.RED : Ui.LIME, 0, 24));
            sendIcon.set(b ? Ui.TXT : Ui.DARK);
        }

        void refresh() {
            Api.get("/api/chat/" + chatId, (j, e) -> {
                if (e != null) { if (authFail(e)) return; toast(e); return; }
                msgs = j.optJSONArray("msgs") == null ? new JSONArray() : j.optJSONArray("msgs");
                render();
            });
        }

        void render() {
            list.removeAllViews();
            live = null;
            int lastBot = -1;
            for (int i = 0; i < msgs.length(); i++) if ("assistant".equals(msgs.optJSONObject(i).optString("role"))) lastBot = i;
            for (int i = 0; i < msgs.length(); i++) {
                final JSONObject m = msgs.optJSONObject(i);
                boolean user = "user".equals(m.optString("role"));
                list.addView(bubble(m.optString("content"), user, m));
                if (i == lastBot && i == msgs.length() - 1 && !busy && msgs.length() > 1) {
                    TextView rg = Ui.tv(act, "↻ Regenerate", 12, Ui.MUTED, false);
                    rg.setPadding(Ui.dp(6), Ui.dp(2), Ui.dp(6), Ui.dp(8));
                    rg.setOnClickListener(v -> send(true));
                    list.addView(rg);
                }
            }
            toEnd();
        }

        View bubble(String text, boolean user, final JSONObject m) {
            LinearLayout row = new LinearLayout(act);
            row.setGravity(user ? Gravity.END : Gravity.START);
            TextView t = Ui.tv(act, "", 15, Ui.TXT, false);
            t.setText(Ui.rich(text));
            t.setLineSpacing(0, 1.12f);
            t.setMaxWidth((int) (screenW() * 0.86f));
            t.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(14), Ui.dp(10));
            t.setBackground(user ? Ui.tint(Ui.COBALT, 20) : Ui.glass(20));
            if (m != null) t.setOnLongClickListener(v -> { msgMenu(m); return true; });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, WRAP);
            lp.bottomMargin = Ui.dp(8);
            row.addView(t, lp);
            row.setTag(t);
            return row;
        }

        void toEnd() { sv.post(() -> sv.fullScroll(View.FOCUS_DOWN)); }

        void msgMenu(final JSONObject m) {
            new AlertDialog.Builder(act).setItems(new String[]{"Copy", "Delete this message"}, (d, w) -> {
                if (w == 0) {
                    ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("message", m.optString("content")));
                    toast("Copied");
                } else {
                    Api.form("/chat/" + chatId + "/msg/" + m.optInt("id") + "/delete", new String[0], (j, e) -> refresh());
                }
            }).show();
        }

        void menu() {
            new AlertDialog.Builder(act).setItems(new String[]{"Open in classic view (on-device AI, swipes)", "Start a new chat", "Delete this chat"}, (d, w) -> {
                if (w == 0) act.openWeb("/chat/" + chatId);
                else if (w == 1) Api.form("/api/character/" + cid + "/start", new String[]{"new", "1"}, (j, e) -> {
                    if (e != null) { toast(e); return; }
                    int c = j.optInt("chat");
                    if (c > 0) { stack.remove(this); push(new ChatScreen(c, name, img, cid)); }
                });
                else Api.form("/chat/" + chatId + "/delete", new String[0], (j, e) -> { back(); });
            }).show();
        }

        JSONObject buildBody(String text, boolean regen) throws JSONException {
            JSONObject b = new JSONObject();
            if (!regen) b.put("message", text);
            if (regen) b.put("regen", true);
            SharedPreferences p = sp();
            String base = p.getString("llm_base", "");
            if (!base.isEmpty()) {
                JSONObject l = new JSONObject();
                l.put("base_url", base);
                l.put("api_key", p.getString("llm_key", ""));
                l.put("model", p.getString("llm_model", ""));
                b.put("llm", l);
            }
            JSONObject g = new JSONObject();
            try { g.put("temperature", Double.parseDouble(p.getString("gen_temp", "0.8"))); } catch (Exception ignored) {}
            try { g.put("max_tokens", Integer.parseInt(p.getString("gen_max", "0"))); } catch (Exception ignored) {}
            g.put("show_think", false);
            b.put("gen", g);
            return b;
        }

        void send(boolean regen) {
            if (busy) return;
            String text = input.getText().toString().trim();
            if (!regen && text.isEmpty()) return;
            JSONObject body;
            try { body = buildBody(text, regen); } catch (JSONException e) { return; }
            if (!regen) {
                input.setText("");
                list.addView(bubble(text, true, null));
            } else {
                // drop the old reply from the screen while the new one is written
                if (list.getChildCount() > 0) list.removeViewAt(list.getChildCount() - 1);
                if (list.getChildCount() > 0) list.removeViewAt(list.getChildCount() - 1);
                if (msgs.length() > 0) {
                    JSONObject last = msgs.optJSONObject(msgs.length() - 1);
                    if (last != null && "assistant".equals(last.optString("role"))) { /* the server keeps it as another version */ }
                }
            }
            View lb = bubble("…", false, null);
            live = (TextView) lb.getTag();
            list.addView(lb);
            liveText = "";
            setBusy(true);
            toEnd();
            handle = Api.stream("/chat/" + chatId + "/send", body, piece -> {
                liveText += piece;
                if (live != null) { live.setText(Ui.rich(liveText)); toEnd(); }
            }, (r, err) -> {
                setBusy(false);
                String t = liveText.trim();
                boolean bad = err != null || (t.startsWith("[") && t.endsWith("]"));
                if (err != null && authFail(err.equals("auth") ? "auth" : "")) return;
                if (bad) {
                    String why = err != null ? err : t;
                    if (live != null) {
                        live.setText(why.startsWith("[") ? why.substring(1, why.length() - 1) : why);
                        live.setTextColor(0xFFFFB4B4);
                        live.setBackground(Ui.rr(0x33E5484D, 0x66E5484D, 20));
                    }
                    if (why.contains("No AI connection")) {
                        TextView c = Ui.btn(act, "Set up AI connection", false, v -> push(new SettingsScreen()));
                        list.addView(c);
                    }
                    return;
                }
                refresh();
            });
        }

        void stopGen() {
            if (handle != null) handle.cancel();
            setBusy(false);
            // what was written so far is kept by the server; reload to show it
            Api.UI.postDelayed(this::refresh, 600);
        }
    }

    // ---------- bottom bar: glass pill, soft marker on the current tab, lens bubble on press ----------
    static final class NavBar extends FrameLayout {
        interface Pick { void pick(int i); }
        final View ind, pop;
        final LinearLayout row;
        final View[] items;
        final Ui.Icon[] icons;
        final TextView[] labels;
        int sel = 0;

        NavBar(Context c, String[] names, int[] kinds, final Pick pick) {
            super(c);
            setClipChildren(false);
            setClipToPadding(false);
            setBackground(Ui.rr(0xCC12141C, 0x44FFFFFF, 32));
            setElevation(Ui.dp(8));
            ind = new View(c);
            ind.setBackground(Ui.glass(26));
            addView(ind, new LayoutParams(0, 0));
            pop = new View(c);
            GradientDrawable pg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0x77FFFFFF, 0x14FFFFFF, 0x44FFFFFF});
            pg.setCornerRadius(Ui.dp(40));
            pg.setStroke(Ui.dp(1), 0xAAFFFFFF);
            pop.setBackground(pg);
            pop.setAlpha(0f);
            addView(pop, new LayoutParams(0, 0));
            row = new LinearLayout(c);
            row.setPadding(Ui.dp(6), 0, Ui.dp(6), 0);
            addView(row, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            items = new View[names.length];
            icons = new Ui.Icon[names.length];
            labels = new TextView[names.length];
            for (int i = 0; i < names.length; i++) {
                final int k = i;
                LinearLayout it = new LinearLayout(c);
                it.setOrientation(LinearLayout.VERTICAL);
                it.setGravity(Gravity.CENTER);
                icons[i] = Ui.icon(c, kinds[i], Ui.MUTED, 22);
                labels[i] = Ui.tv(c, names[i], 10, Ui.MUTED, false);
                it.addView(icons[i]);
                it.addView(labels[i]);
                it.setOnClickListener(v -> pick.pick(k));
                it.setOnTouchListener((v, e) -> {
                    int a = e.getAction();
                    if (a == MotionEvent.ACTION_DOWN) popOn(v);
                    else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) popOff();
                    return false;
                });
                items[i] = it;
                row.addView(it, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            }
            addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> place(false));
        }

        void popOn(View v) {
            LayoutParams lp = new LayoutParams(v.getWidth() + Ui.dp(10), getHeight() + Ui.dp(18));
            pop.setLayoutParams(lp);
            pop.setTranslationX(v.getLeft() + row.getPaddingLeft() - Ui.dp(5));
            pop.setTranslationY(-Ui.dp(9));
            pop.setScaleX(0.6f);
            pop.setScaleY(0.6f);
            pop.animate().cancel();
            pop.animate().alpha(1f).scaleX(1.06f).scaleY(1.06f).setDuration(320).setInterpolator(new OvershootInterpolator(2f)).start();
        }

        void popOff() { pop.animate().alpha(0f).setStartDelay(120).setDuration(180).start(); }

        void select(int i) { sel = i; place(true); }

        void place(boolean animate) {
            for (int i = 0; i < items.length; i++) {
                int col = i == sel ? Ui.TXT : Ui.MUTED;
                icons[i].set(col);
                labels[i].setTextColor(col);
                labels[i].setTypeface(null, i == sel ? Typeface.BOLD : Typeface.NORMAL);
            }
            View it = items[sel];
            if (it.getWidth() == 0) return;
            LayoutParams lp = new LayoutParams(it.getWidth() - Ui.dp(4), getHeight() - Ui.dp(12));
            ind.setLayoutParams(lp);
            float x = it.getLeft() + row.getPaddingLeft() + Ui.dp(2);
            ind.setTranslationY(Ui.dp(6));
            if (animate) ind.animate().translationX(x).setDuration(280).setInterpolator(new OvershootInterpolator(1.2f)).start();
            else ind.setTranslationX(x);
        }
    }
}
