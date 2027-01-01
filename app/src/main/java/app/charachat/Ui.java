package app.charachat;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Colours, glass-look drawables and small view helpers for the native screens. */
final class Ui {
    static final int BG = 0xFF07080C, LIME = 0xFFD4FF24, COBALT = 0xFF1558C9, TXT = 0xFFFFFFFF, MUTED = 0xFFA9B0C0,
            DARK = 0xFF0A0B0F, RED = 0xFFE5484D;
    static float D = 1f;

    static void init(Context c) { D = c.getResources().getDisplayMetrics().density; }
    static int dp(float v) { return Math.round(v * D); }

    static GradientDrawable rr(int fill, int stroke, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(r));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }

    /** Frosted panel look: a faint white gradient with a bright edge. */
    static GradientDrawable glass(float r) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0x33FFFFFF, 0x0DFFFFFF});
        g.setCornerRadius(dp(r));
        g.setStroke(dp(1), 0x33FFFFFF);
        return g;
    }

    static GradientDrawable tint(int rgb, float r) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{(rgb & 0xFFFFFF) | 0x99000000, (rgb & 0xFFFFFF) | 0x33000000});
        g.setCornerRadius(dp(r));
        g.setStroke(dp(1), 0x44FFFFFF);
        return g;
    }

    static TextView tv(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    static TextView btn(Context c, String s, boolean primary, View.OnClickListener l) {
        TextView t = tv(c, s, 15, primary ? DARK : TXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(20), dp(12), dp(20), dp(12));
        t.setBackground(primary ? rr(LIME, 0, 26) : glass(26));
        t.setOnClickListener(l);
        return t;
    }

    static TextView chip(Context c, String s, boolean on, View.OnClickListener l) {
        TextView t = tv(c, s, 13, on ? DARK : TXT, on);
        t.setPadding(dp(14), dp(7), dp(14), dp(7));
        t.setBackground(on ? rr(LIME, 0, 20) : glass(20));
        t.setOnClickListener(l);
        return t;
    }

    static View space(Context c, int h) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(h)));
        return v;
    }

    static void circle(View v) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) { o.setOval(0, 0, view.getWidth(), view.getHeight()); }
        });
        v.setClipToOutline(true);
    }

    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    static LinearLayout.LayoutParams lpw(float weight) { return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight); }

    /** *action* in italics and **bold**, like the website. */
    static CharSequence rich(String s) {
        SpannableStringBuilder b = new SpannableStringBuilder();
        int i = 0, n = s.length();
        while (i < n) {
            if (s.startsWith("**", i)) {
                int j = s.indexOf("**", i + 2);
                if (j > i + 2) {
                    int st = b.length();
                    b.append(s, i + 2, j);
                    b.setSpan(new StyleSpan(Typeface.BOLD), st, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = j + 2;
                    continue;
                }
            }
            char ch = s.charAt(i);
            if (ch == '*') {
                int j = s.indexOf('*', i + 1);
                if (j > i + 1) {
                    int st = b.length();
                    b.append(s, i + 1, j);
                    b.setSpan(new StyleSpan(Typeface.ITALIC), st, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    b.setSpan(new ForegroundColorSpan(0xFFC9D1E3), st, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = j + 1;
                    continue;
                }
            }
            b.append(ch);
            i++;
        }
        return b;
    }

    /** Soft lime and cobalt glows behind everything, so the glass panels have colour to sit on. */
    static final class Ambient extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float w = b.width(), h = b.height();
            c.drawColor(BG);
            glow(c, b, w * 0.05f, h * 0.02f, w * 1.0f, 0x30D4FF24);
            glow(c, b, w * 1.0f, h * 0.30f, w * 1.2f, 0x881558C9);
            glow(c, b, w * 0.25f, h * 1.0f, w * 1.0f, 0x401558C9);
        }
        private void glow(Canvas c, Rect b, float x, float y, float r, int color) {
            p.setShader(new RadialGradient(x, y, r, color, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawRect(b, p);
        }
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    // ---------- little line icons ----------
    static final int HOME = 0, PLUS = 1, LIB = 2, CODE = 3, USER = 4, SEND = 5, STOP = 6, BACK = 7, SEARCH = 8, MORE = 9, GEAR = 10;

    static final class Icon extends View {
        int kind, color;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Icon(Context c, int kind, int color) { super(c); this.kind = kind; this.color = color; }
        void set(int color) { this.color = color; invalidate(); }

        @Override protected void onDraw(Canvas c) {
            float s = Math.min(getWidth(), getHeight()) / 24f;
            c.save();
            c.scale(s, s);
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2f);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            Path q = new Path();
            switch (kind) {
                case HOME:
                    q.moveTo(3, 11); q.lineTo(12, 3); q.lineTo(21, 11);
                    q.moveTo(5, 10); q.lineTo(5, 21); q.lineTo(19, 21); q.lineTo(19, 10);
                    q.moveTo(10, 21); q.lineTo(10, 14); q.lineTo(14, 14); q.lineTo(14, 21);
                    c.drawPath(q, p);
                    break;
                case PLUS:
                    q.moveTo(12, 5); q.lineTo(12, 19); q.moveTo(5, 12); q.lineTo(19, 12);
                    c.drawPath(q, p);
                    break;
                case LIB:
                    q.moveTo(5, 4); q.lineTo(5, 20); q.moveTo(10, 4); q.lineTo(10, 20); q.moveTo(15, 5); q.lineTo(19, 20);
                    c.drawPath(q, p);
                    break;
                case CODE:
                    q.moveTo(8, 7); q.lineTo(3, 12); q.lineTo(8, 17);
                    q.moveTo(16, 7); q.lineTo(21, 12); q.lineTo(16, 17);
                    q.moveTo(14, 5); q.lineTo(10, 19);
                    c.drawPath(q, p);
                    break;
                case USER:
                    c.drawCircle(12, 8, 4, p);
                    q.moveTo(4, 21); q.cubicTo(4, 16, 8, 14, 12, 14); q.cubicTo(16, 14, 20, 16, 20, 21);
                    c.drawPath(q, p);
                    break;
                case SEND:
                    q.moveTo(12, 19); q.lineTo(12, 5); q.moveTo(5, 12); q.lineTo(12, 5); q.lineTo(19, 12);
                    c.drawPath(q, p);
                    break;
                case STOP:
                    p.setStyle(Paint.Style.FILL);
                    c.drawRoundRect(new RectF(6, 6, 18, 18), 2, 2, p);
                    break;
                case BACK:
                    q.moveTo(15, 5); q.lineTo(8, 12); q.lineTo(15, 19);
                    c.drawPath(q, p);
                    break;
                case SEARCH:
                    c.drawCircle(11, 11, 6, p);
                    q.moveTo(16, 16); q.lineTo(21, 21);
                    c.drawPath(q, p);
                    break;
                case MORE:
                    p.setStyle(Paint.Style.FILL);
                    c.drawCircle(5, 12, 1.8f, p); c.drawCircle(12, 12, 1.8f, p); c.drawCircle(19, 12, 1.8f, p);
                    break;
                default:
                    c.drawCircle(12, 12, 3, p);
                    c.drawCircle(12, 12, 8, p);
            }
            c.restore();
        }
    }

    static Icon icon(Context c, int kind, int color, int sizeDp) {
        Icon i = new Icon(c, kind, color);
        i.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return i;
    }
}
