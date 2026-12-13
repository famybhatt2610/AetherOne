package com.aether.one;

import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;

/**
 * One top-level screen of the launcher (Home, Apps, Jarvis, Files, Browser,
 * Store, Settings). Pages build their views lazily the first time they are shown
 * and can drop them again when the TV needs memory.
 */
abstract class Page {

    static final int TICK_MINUTE = 1, TICK_SECOND = 2, TICK_WEATHER = 4, TICK_STATS = 8, TICK_JARVIS = 16, TICK_APPS = 32;

    final MainActivity a;
    final Ui ui;
    View view;

    Page(MainActivity a) {
        this.a = a;
        this.ui = a.ui;
    }

    abstract String title();

    abstract String glyph();

    /** Builds the page's view tree. Called once (again after release()). */
    abstract View build();

    View view() {
        if (view == null) view = build();
        return view;
    }

    void onShow() { }

    void onHide() { }

    /** Moves focus into the page's main content; returns false if nothing focusable. */
    boolean focusContent() {
        return view != null && view.requestFocus(View.FOCUS_DOWN);
    }

    /** Page-specific keys (e.g. MENU). Return true if handled. */
    boolean onKey(int code, KeyEvent e) { return false; }

    /** BACK pressed while focus is inside this page. Return true if handled. */
    boolean onBack() { return false; }

    void onAppsChanged() { }

    void onTick(int what) { }

    /** Frees the page's views (memory trimming). They are rebuilt on next show. */
    void release() { view = null; }

    /** The page was chosen again while already showing: back to the top, like Android TV. */
    void onReselect() {
        ScrollView sv = firstScroll(view);
        if (sv != null) sv.smoothScrollTo(0, 0);
    }

    private static ScrollView firstScroll(View v) {
        if (v instanceof ScrollView) return (ScrollView) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                ScrollView s = firstScroll(g.getChildAt(i));
                if (s != null) return s;
            }
        }
        return null;
    }
}
