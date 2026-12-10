package app.charachat;

import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;

class AuthScreen extends Screen {
    private boolean register, invite;
    private int taken, max;
    private LinearLayout form;

    AuthScreen() { this(false, 0, 0); }
    AuthScreen(boolean invite, int taken, int max) { this.invite = invite; this.taken = taken; this.max = max; }

    @Override View build() {
        LinearLayout c = U.col();
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(U.dp(24), U.dp(40), U.dp(24), U.dp(24));
        ImageView logo = new ImageView(a());
        logo.setImageResource(R.drawable.logo);
        c.addView(logo, new LinearLayout.LayoutParams(U.dp(110), U.dp(110)));
        c.addView(U.text("CharaChat", 28, U.TXT, true));
        TextView sub = U.text("Chat with characters. Bring your own AI.", 14, U.MUTED, false);
        sub.setPadding(0, U.dp(4), 0, U.dp(18));
        c.addView(sub);
        form = U.col();
        c.addView(form, new LinearLayout.LayoutParams(Math.min(U.dp(420), a().getResources().getDisplayMetrics().widthPixels - U.dp(48)), U.WRAP));
        draw();
        return U.scroll(c);
    }

    private void draw() {
        form.removeAllViews();
        final EditText user = U.edit(register ? "Username (3-24, letters/numbers/_)" : "Username or email", "", false);
        final EditText pass = U.edit("Password", "", false);
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final EditText name = U.edit("Display name (optional)", "", false);
        final EditText mail = U.edit("Email (optional)", "", false);
        mail.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        final EditText inv = U.edit("Invite code", "", false);
        form.addView(user, U.lp(U.MATCH, U.WRAP, 0, 4, 0, 4));
        if (register) {
            form.addView(name, U.lp(U.MATCH, U.WRAP, 0, 4, 0, 4));
            form.addView(mail, U.lp(U.MATCH, U.WRAP, 0, 4, 0, 4));
        }
        form.addView(pass, U.lp(U.MATCH, U.WRAP, 0, 4, 0, 4));
        if (register && invite) form.addView(inv, U.lp(U.MATCH, U.WRAP, 0, 4, 0, 4));
        if (register) {
            TextView w = U.text("Your AI key stays on this device. Never share your password, and use a password you don't use elsewhere. "
                    + "Closed beta" + (max > 0 ? ": " + taken + " of " + max + " seats taken." : "."), 12, U.MUTED, false);
            w.setPadding(U.dp(2), U.dp(6), U.dp(2), U.dp(6));
            form.addView(w);
        }
        final TextView err = U.text("", 13, U.RED, false);
        err.setPadding(U.dp(2), U.dp(4), 0, U.dp(4));
        form.addView(err);
        form.addView(U.button(register ? "Create account" : "Log in", true, v -> {
            v.setEnabled(false);
            Net.CB cb = (j, e) -> {
                v.setEnabled(true);
                if (j == null) { err.setText(e); return; }
                if (j.optBoolean("ok")) { a().signedIn(); return; }
                JSONArray m = j.optJSONArray("msgs");
                err.setText(m != null && m.length() > 0 ? m.optString(0) : "That didn't work.");
            };
            if (register) Net.post("/register", cb, "username", user.getText().toString().trim(), "password", pass.getText().toString(),
                    "display_name", name.getText().toString(), "email", mail.getText().toString(), "invite", inv.getText().toString());
            else Net.post("/login", cb, "username", user.getText().toString().trim(), "password", pass.getText().toString());
        }), U.lp(U.MATCH, U.WRAP, 0, 8, 0, 0));
        TextView sw = U.text(register ? "Have an account? Log in" : "New here? Create an account", 14, U.LIME, true);
        sw.setGravity(Gravity.CENTER);
        sw.setPadding(0, U.dp(16), 0, U.dp(16));
        sw.setOnClickListener(v -> { register = !register; draw(); });
        form.addView(sw);
    }
}
