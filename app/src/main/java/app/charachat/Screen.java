package app.charachat;

import android.view.View;

abstract class Screen {
    private View root;
    abstract View build();
    void resume() {}
    View view() { if (root == null) root = build(); return root; }
    MainActivity a() { return U.a; }
}
