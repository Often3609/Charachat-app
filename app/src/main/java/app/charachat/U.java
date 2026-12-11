package app.charachat;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Themed view helpers (lime / cobalt / black). */
final class U {
    static final int LIME = 0xFFD4FF24, COBALT = 0xFF1558C9, BG = 0xFF0A0B0F, CARD = 0xFF14161D, LINE = 0xFF2A2F3A,
            TXT = 0xFFFFFFFF, MUTED = 0xFFB4BAC8, DIM = 0xFF6B7280, RED = 0xFFFF6B6B;
    static MainActivity a;
    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    static int dp(int v) { return Math.round(v * a.getResources().getDisplayMetrics().density); }

    static GradientDrawable box(int fill, int stroke, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radius));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }

    static TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    static Button button(String s, boolean primary, View.OnClickListener l) {
        Button b = new Button(a);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTypeface(null, Typeface.BOLD);
        b.setTextColor(primary ? BG : LIME);
        b.setBackground(box(primary ? LIME : 0, primary ? 0 : LINE, 14));
        b.setStateListAnimator(null);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(dp(44));
        b.setMinimumHeight(dp(44));
        b.setPadding(dp(18), 0, dp(18), 0);
        b.setOnClickListener(l);
        return b;
    }

    static EditText edit(String hint, String value, boolean multi) {
        EditText t = new EditText(a);
        t.setHint(hint);
        t.setHintTextColor(DIM);
        t.setTextColor(TXT);
        t.setTextSize(15);
        t.setText(value == null ? "" : value);
        t.setBackground(box(BG, LINE, 12));
        t.setPadding(dp(14), dp(12), dp(14), dp(12));
        if (multi) { t.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES); t.setMinLines(3); t.setGravity(Gravity.TOP); }
        else t.setSingleLine(true);
        return t;
    }

    static LinearLayout.LayoutParams lp(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    static LinearLayout col() { LinearLayout l = new LinearLayout(a); l.setOrientation(LinearLayout.VERTICAL); return l; }
    static LinearLayout row() { LinearLayout l = new LinearLayout(a); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL); return l; }

    static TextView label(String s) { TextView t = text(s, 12, MUTED, true); t.setPadding(dp(2), dp(12), 0, dp(4)); return t; }

    static ScrollView scroll(View inner) {
        ScrollView s = new ScrollView(a);
        s.setFillViewport(true);
        s.setVerticalScrollBarEnabled(false);
        s.addView(inner);
        return s;
    }

    /** round avatar / thumbnail: image if id != 0, else the first letter on cobalt */
    static View avatar(int id, String name, int size, int radius) {
        if (id > 0) {
            ImageView v = new ImageView(a);
            v.setScaleType(ImageView.ScaleType.CENTER_CROP);
            v.setBackground(box(CARD, 0, radius));
            v.setClipToOutline(true);
            Net.image(v, id);
            return v;
        }
        TextView t = text(name == null || name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(), Math.max(14, size / 3), LIME, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(box(COBALT, 0, radius));
        return t;
    }

    static void toast(String s) { Toast.makeText(a, s, Toast.LENGTH_SHORT).show(); }

    static Dialog card(String title, String msg, View body, String pos, Runnable onPos, String neg, Runnable onNeg, boolean cancelable) {
        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout c = col();
        c.setPadding(dp(22), dp(20), dp(22), dp(14));
        c.setBackground(box(CARD, LINE, 22));
        c.addView(text(title, 20, TXT, true));
        if (msg != null) {
            TextView m = text(msg, 14, MUTED, false);
            m.setPadding(0, dp(8), 0, 0);
            m.setLineSpacing(0, 1.15f);
            c.addView(m);
        }
        if (body != null) c.addView(body, lp(MATCH, WRAP, 0, 14, 0, 0));
        if (pos != null || neg != null) {
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            if (neg != null) row.addView(button(neg, false, x -> { d.dismiss(); if (onNeg != null) onNeg.run(); }));
            if (pos != null) row.addView(button(pos, true, x -> { d.dismiss(); if (onPos != null) onPos.run(); }), lp(WRAP, WRAP, 8, 0, 0, 0));
            c.addView(row, lp(MATCH, WRAP, 0, 16, 0, 0));
        }
        d.setContentView(c);
        d.setCancelable(cancelable);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(Math.min(dp(400), (int) (a.getResources().getDisplayMetrics().widthPixels * 0.92f)), WRAP);
        }
        if (!a.isFinishing()) d.show();
        return d;
    }

    static void confirm(String title, String msg, String yes, Runnable onYes) { card(title, msg, null, yes, onYes, "Cancel", null, true); }

    /** a simple pick list; items shown as buttons */
    static void pick(String title, String[] items, java.util.function.IntConsumer onPick) {
        LinearLayout l = col();
        final Dialog[] dd = new Dialog[1];
        for (int i = 0; i < items.length; i++) {
            final int k = i;
            Button b = button(items[i], false, x -> { dd[0].dismiss(); onPick.accept(k); });
            b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            l.addView(b, lp(MATCH, WRAP, 0, 4, 0, 0));
        }
        dd[0] = card(title, null, scroll(l), null, null, "Close", null, true);
    }

    static android.widget.Switch toggle(String s, boolean on) {
        android.widget.Switch sw = new android.widget.Switch(a);
        sw.setText(s);
        sw.setTextColor(TXT);
        sw.setChecked(on);
        sw.setThumbTintList(ColorStateList.valueOf(LIME));
        sw.setTrackTintList(ColorStateList.valueOf(COBALT));
        sw.setPadding(0, dp(8), 0, dp(8));
        return sw;
    }
}
