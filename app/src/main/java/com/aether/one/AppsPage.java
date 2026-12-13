package com.aether.one;

import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** All installed apps in a recycling grid (only visible tiles use memory). */
final class AppsPage extends Page {

    static final int TILE_W = 150, TILE_H = 84;

    final List<App> shown = new ArrayList<>();
    private GridView grid;
    private Tiles adapter;
    private EditText search;
    private TextView count;

    static final class Holder {
        ImageView image; TextView label; GradientDrawable bg, ring; App app; boolean lit;
    }

    AppsPage(MainActivity a) { super(a); }

    @Override String title() { return "Apps"; }

    @Override String glyph() { return "apps"; }

    @Override View build() {
        LinearLayout col = ui.col();
        LinearLayout bar = ui.row();
        bar.setGravity(Gravity.CENTER_VERTICAL);
        search = new EditText(a);
        search.setSingleLine(true);
        search.setHint("Search apps");
        search.setHintTextColor(Ui.FAINT);
        search.setTextColor(Ui.TEXT);
        search.setTextSize(14);
        search.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setPadding(ui.dp(20), ui.dp(9), ui.dp(20), ui.dp(9));
        final GradientDrawable sbg = ui.solid(0x14FFFFFF, 40);
        sbg.setStroke(ui.dp(1), Ui.STROKE);
        search.setBackground(sbg);
        Glyph sg = new Glyph("search", Ui.FAINT);
        sg.setBounds(0, 0, ui.dp(18), ui.dp(18));
        search.setCompoundDrawables(sg, null, null, null);
        search.setCompoundDrawablePadding(ui.dp(10));
        search.setOnFocusChangeListener((v, has) -> sbg.setStroke(ui.dp(has ? 2 : 1), has ? ui.accent : Ui.STROKE));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void onTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void afterTextChanged(Editable s) { rebuild(); }
        });
        search.setOnEditorActionListener((v, id, e) -> {
            if (!shown.isEmpty()) { a.launchApp(shown.get(0), search); return true; }
            return false;
        });
        bar.addView(search, ui.lp(360, -2));
        TextView sort = ui.button(a.prefs.getBoolean("most_used", false) ? "Most used" : "A – Z", "sort", false, null);
        sort.setOnClickListener(v -> {
            boolean m = !a.prefs.getBoolean("most_used", false);
            a.prefs.edit().putBoolean("most_used", m).apply();
            ((TextView) v).setText((m ? "Most used" : "A – Z").toUpperCase(Locale.ROOT));
            a.appsChanged();
        });
        bar.addView(sort, ui.lpm(-2, -2, Ui.GAP, 0, 0, 0));
        bar.addView(ui.button("Get apps", "store", false, v -> a.showPage(MainActivity.PAGE_STORE, true)), ui.lpm(-2, -2, 10, 0, 0, 0));
        count = ui.text("", 12, Ui.FAINT);
        bar.addView(count, ui.lpm(-2, -2, Ui.GAP, 0, 0, 0));
        col.addView(bar, ui.lpm(-1, -2, 6, 4, 0, 0));

        grid = new GridView(a);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(ui.dp(TILE_W));
        grid.setStretchMode(GridView.STRETCH_SPACING_UNIFORM);
        grid.setHorizontalSpacing(ui.dp(14));
        grid.setVerticalSpacing(ui.dp(16));
        grid.setPadding(ui.dp(12), ui.dp(16), ui.dp(12), ui.dp(24));
        grid.setClipToPadding(false);
        grid.setClipChildren(false);
        grid.setSelector(new ColorDrawable(0));
        grid.setVerticalScrollBarEnabled(false);
        grid.setOverScrollMode(View.OVER_SCROLL_NEVER);
        adapter = new Tiles();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((p, v, pos, id) -> { if (pos < shown.size()) a.launchApp(shown.get(pos), v); });
        grid.setOnItemLongClickListener((p, v, pos, id) -> { if (pos < shown.size()) a.appOptions(shown.get(pos)); return true; });
        grid.setOnKeyListener((v, code, e) -> {
            if (code == KeyEvent.KEYCODE_MENU && e.getAction() == KeyEvent.ACTION_UP) {
                int pos = grid.getSelectedItemPosition();
                if (pos >= 0 && pos < shown.size()) { a.appOptions(shown.get(pos)); return true; }
            }
            grid.post(refresher);
            return false;
        });
        grid.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) { refresh(); }
            @Override public void onNothingSelected(AdapterView<?> p) { refresh(); }
        });
        grid.setOnFocusChangeListener((v, has) -> refresh());
        grid.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView view, int state) { refresh(); }
            @Override public void onScroll(AbsListView view, int first, int visible, int total) { }
        });
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-1, 0, 1f);
        col.addView(Ui.clipped(grid), glp);
        rebuild();
        return col;
    }

    void rebuild() {
        if (grid == null) return;
        String q = search.getText().toString().trim().toLowerCase(Locale.getDefault());
        shown.clear();
        for (App app : a.sortedApps(true)) {
            if (q.isEmpty() || app.label.toLowerCase(Locale.getDefault()).contains(q)) shown.add(app);
        }
        adapter.notifyDataSetChanged();
        grid.post(refresher);
        count.setText(shown.size() + (q.isEmpty() ? " apps" : " found"));
    }

    @Override void onAppsChanged() { rebuild(); }

    @Override boolean focusContent() { return grid != null && grid.requestFocus(); }

    @Override boolean onKey(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_MENU && grid != null && grid.hasFocus()) {
            int pos = grid.getSelectedItemPosition();
            if (pos >= 0 && pos < shown.size()) { a.appOptions(shown.get(pos)); return true; }
        }
        return false;
    }

    @Override boolean onBack() {
        if (search != null && search.getText().length() > 0) { search.setText(""); return true; }
        return false;
    }

    void dropImages() {
        if (grid == null) return;
        for (int i = 0; i < grid.getChildCount(); i++) {
            Object t = grid.getChildAt(i).getTag();
            if (t instanceof Holder) { ((Holder) t).image.setImageDrawable(null); ((Holder) t).app = null; }
        }
    }

    void reloadImages() { if (adapter != null) adapter.notifyDataSetChanged(); }

    private final Runnable refresher = this::refresh;

    /** Lights exactly the tile the grid really has selected, only while the grid has focus. */
    private void refresh() {
        if (grid == null) return;
        int sel = grid.hasFocus() ? grid.getSelectedItemPosition() : -1;
        int first = grid.getFirstVisiblePosition();
        for (int i = 0; i < grid.getChildCount(); i++) {
            View c = grid.getChildAt(i);
            Object t = c.getTag();
            if (!(t instanceof Holder)) continue;
            Holder h = (Holder) t;
            boolean on = first + i == sel;
            if (h.lit != on) { h.lit = on; style(c, h, on, ui.anim); }
        }
    }

    private void style(View v, Holder h, boolean on, boolean animate) {
        h.bg.setColor(on ? Ui.GLASS_ON : Ui.GLASS);
        h.ring.setStroke(ui.dp(on ? 3 : 1), on ? ui.accent : Ui.STROKE);
        h.label.setTextColor(on ? Ui.TEXT : (a.pins.contains(h.app == null ? "" : h.app.key()) ? ui.accent : Ui.DIM));
        float s = on ? 1.08f : 1f;
        if (animate) v.animate().scaleX(s).scaleY(s).setDuration(110).start();
        else { v.animate().cancel(); v.setScaleX(s); v.setScaleY(s); }
    }

    private final class Tiles extends BaseAdapter {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int pos, View convert, ViewGroup parent) {
            Holder h;
            View v = convert;
            if (v == null) {
                LinearLayout t = new LinearLayout(a);
                t.setOrientation(LinearLayout.VERTICAL);
                t.setLayoutParams(new AbsListView.LayoutParams(ui.dp(TILE_W), -2));
                FrameLayout card = new FrameLayout(a);
                h = new Holder();
                h.bg = ui.solid(Ui.GLASS, 12);
                h.ring = ui.ring(12);
                card.setBackground(h.bg);
                card.setForeground(h.ring);
                card.setClipToOutline(true);
                h.image = new ImageView(a);
                card.addView(h.image, new FrameLayout.LayoutParams(-1, -1));
                t.addView(card, new LinearLayout.LayoutParams(ui.dp(TILE_W), ui.dp(TILE_H)));
                h.label = ui.text(12, Ui.DIM);
                Ui.oneLine(h.label);
                h.label.setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ui.dp(TILE_W), -2);
                lp.topMargin = ui.dp(6);
                t.addView(h.label, lp);
                t.setTag(h);
                v = t;
            } else {
                h = (Holder) v.getTag();
            }
            App app = shown.get(pos);
            boolean pinned = a.pins.contains(app.key());
            h.label.setText(pinned ? "★ " + app.label : app.label);
            boolean sel = grid.hasFocus() && pos == grid.getSelectedItemPosition();
            h.lit = sel;
            if (h.app != app) { h.app = app; a.bindIcon(app, h.image); }
            style(v, h, sel, false);
            return v;
        }
    }

    @Override void release() {
        super.release();
        grid = null;
        adapter = null;
        search = null;
    }

    static boolean empty(String s) { return TextUtils.isEmpty(s); }
}
