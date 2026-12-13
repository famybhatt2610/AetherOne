package com.aether.one;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Home: customisable widget row, Favourites, TV inputs (HDMI), your apps and
 * suggested apps to get. Rows scroll horizontally, the page scrolls vertically,
 * exactly like Android TV's own home screen.
 */
final class HomePage extends Page {

    final List<Widgets.W> widgets = new ArrayList<>();
    private LinearLayout widgetRow, favRow, inputRow, appRow, getRow;
    private View favBlock, inputBlock, getBlock;
    private ScrollView scroll;

    HomePage(MainActivity a) { super(a); }

    @Override String title() { return "Home"; }

    @Override String glyph() { return "home"; }

    @Override View build() {
        scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setSmoothScrollingEnabled(true);
        Ui.noClip(scroll);
        LinearLayout col = ui.col();
        col.setPadding(0, ui.dp(4), 0, ui.dp(40));
        scroll.addView(col, new FrameLayout.LayoutParams(-1, -2));

        widgetRow = ui.row();
        col.addView(hscroll(widgetRow, Widgets.HEIGHT + 24));
        buildWidgets();

        favRow = ui.row();
        favBlock = block(col, "Favourites", favRow, 150);
        inputRow = ui.row();
        inputBlock = block(col, "Inputs", inputRow, 130);
        appRow = ui.row();
        block(col, "Your apps", appRow, 150);
        getRow = ui.row();
        getBlock = block(col, "Get more apps", getRow, 150);
        onAppsChanged();
        fillInputs();
        return scroll;
    }

    private View block(LinearLayout parent, String title, LinearLayout row, int hDp) {
        LinearLayout b = ui.col();
        TextView h = ui.section(title);
        b.addView(h, ui.lpm(-2, -2, 6, 14, 0, 2));
        b.addView(hscroll(row, hDp));
        parent.addView(b);
        return b;
    }

    private HorizontalScrollView hscroll(LinearLayout row, int hDp) {
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        Ui.noClip(hs);
        hs.setPadding(ui.dp(6), ui.dp(10), ui.dp(30), ui.dp(10));
        row.setGravity(Gravity.CENTER_VERTICAL);
        hs.addView(row, new FrameLayout.LayoutParams(-2, ui.dp(hDp)));
        return hs;
    }

    // ------------------------------------------------------------------ widgets

    void buildWidgets() {
        if (widgetRow == null) return;
        widgetRow.removeAllViews();
        widgets.clear();
        for (String id : a.prefs.getString("widgets", Widgets.DEFAULT).split(",")) {
            Widgets.W w = Widgets.create(a, id.trim());
            if (w == null) continue;
            widgets.add(w);
            widgetRow.addView(w.build(), ui.lpm(w.widthDp(), Widgets.HEIGHT, 0, 0, Ui.GAP, 0));
        }
        FrameLayout add = ui.tile("widget", "Add widget", "Customise this row", 170, Widgets.HEIGHT, v -> a.addWidgetDialog());
        widgetRow.addView(add, ui.lpm(170, Widgets.HEIGHT, 0, 0, Ui.GAP, 0));
    }

    @Override void onTick(int what) {
        for (Widgets.W w : widgets) w.update(what);
        if ((what & Page.TICK_APPS) != 0) onAppsChanged();
    }

    // ------------------------------------------------------------------ rows

    @Override void onAppsChanged() {
        if (favRow == null) return;
        favRow.removeAllViews();
        for (String k : a.pins) {
            App app = a.byKey(k);
            if (app != null && !a.hidden.contains(k)) favRow.addView(a.appTile(app), a.tileParams());
        }
        if (favRow.getChildCount() == 0) {
            favRow.addView(ui.tile("star", "Pin your favourites", "Hold OK on any app → Pin", 260, 110, v -> a.showPage(MainActivity.PAGE_APPS, true)),
                    ui.lpm(260, 110, 0, 0, Ui.GAP, 0));
        }

        appRow.removeAllViews();
        List<App> sorted = a.sortedApps(true);
        int n = 0;
        for (App app : sorted) {
            if (a.pins.contains(app.key())) continue;
            appRow.addView(a.appTile(app), a.tileParams());
            if (++n >= 14) break;
        }
        appRow.addView(ui.tile("apps", "All apps", sorted.size() + " installed", 180, 110, v -> a.showPage(MainActivity.PAGE_APPS, true)),
                ui.lpm(180, 110, 0, 0, Ui.GAP, 0));

        getRow.removeAllViews();
        int g = 0;
        for (StorePage.Item it : StorePage.CATALOG) {
            if (it.featured && a.installedPkg(it) == null) {
                getRow.addView(StorePage.card(a, it), ui.lpm(StorePage.CARD_W, StorePage.CARD_H, 0, 0, Ui.GAP, 0));
                if (++g >= 8) break;
            }
        }
        getRow.addView(ui.tile("store", "Store", "Every app, one click", 180, StorePage.CARD_H, v -> a.showPage(MainActivity.PAGE_STORE, true)),
                ui.lpm(180, StorePage.CARD_H, 0, 0, Ui.GAP, 0));
        getBlock.setVisibility(View.VISIBLE);
    }

    /** HDMI and other TV inputs, like Android TV's Inputs row. */
    private void fillInputs() {
        inputRow.removeAllViews();
        try {
            TvInputManager tim = (TvInputManager) a.getSystemService(Context.TV_INPUT_SERVICE);
            if (tim != null) {
                for (final TvInputInfo info : tim.getTvInputList()) {
                    if (info.isPassthroughInput() || info.getType() == TvInputInfo.TYPE_TUNER) {
                        String label = String.valueOf(info.loadLabel(a));
                        FrameLayout t = ui.tile(info.isPassthroughInput() ? "tv" : "display", label,
                                info.isPassthroughInput() ? "Input" : "Live TV", 190, 100, null);
                        Drawable icon = null;
                        try { icon = info.loadIcon(a); } catch (Exception ignored) { }
                        if (icon != null) {
                            LinearLayout colView = (LinearLayout) t.getChildAt(0);
                            ImageView iv = (ImageView) colView.getChildAt(0);
                            iv.setImageDrawable(icon);
                        }
                        t.setOnClickListener(v -> {
                            Intent i = new Intent(Intent.ACTION_VIEW,
                                    info.isPassthroughInput() ? TvContract.buildChannelUriForPassthroughInput(info.getId()) : TvContract.Channels.CONTENT_URI);
                            if (!a.openIntent(i)) a.toast("This input can't be opened from here");
                        });
                        inputRow.addView(t, ui.lpm(190, 100, 0, 0, Ui.GAP, 0));
                    }
                }
            }
        } catch (Throwable ignored) { }
        inputBlock.setVisibility(inputRow.getChildCount() > 0 ? View.VISIBLE : View.GONE);
    }

    @Override void onShow() {
        a.tickHome();
        if (inputRow != null && inputRow.getChildCount() == 0) fillInputs();
    }

    @Override boolean focusContent() {
        if (widgetRow != null && widgetRow.getChildCount() > 0) {
            for (int i = 0; i < widgetRow.getChildCount(); i++) {
                View v = widgetRow.getChildAt(i);
                if (v.isFocusable()) return v.requestFocus();
                if (v.requestFocus(View.FOCUS_DOWN)) return true;
            }
        }
        return super.focusContent();
    }

    @Override boolean onKey(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_MENU && widgetRow != null) {
            View f = a.getCurrentFocus();
            for (Widgets.W w : widgets) {
                if (w.card != null && (f == w.card || isChild(w.card, f))) { a.homeWidgetMenu(w); return true; }
            }
        }
        return false;
    }

    private static boolean isChild(View parent, View v) {
        while (v != null) {
            if (v == parent) return true;
            if (!(v.getParent() instanceof View)) return false;
            v = (View) v.getParent();
        }
        return false;
    }

    @Override boolean onBack() {
        if (scroll != null && scroll.getScrollY() > 0) { scroll.smoothScrollTo(0, 0); return false; }
        return false;
    }

    @Override void release() {
        super.release();
        widgets.clear();
        widgetRow = favRow = inputRow = appRow = getRow = null;
    }
}
