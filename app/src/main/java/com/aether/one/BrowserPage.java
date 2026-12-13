package com.aether.one;

import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Browser start page inside the launcher: search box, quick links, bookmarks. */
final class BrowserPage extends Page {

    private LinearLayout bookmarks;
    private EditText search;

    BrowserPage(MainActivity a) { super(a); }

    @Override String title() { return "Browser"; }

    @Override String glyph() { return "browser"; }

    @Override View build() {
        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        Ui.noClip(sv);
        LinearLayout col = ui.col();
        col.setPadding(ui.dp(6), ui.dp(8), 0, ui.dp(40));
        sv.addView(col, new FrameLayout.LayoutParams(-1, -2));

        TextView t = ui.title("Search the web");
        col.addView(t);
        TextView sub = ui.text("The Aether Browser has a mouse pointer: move it with the arrows, press OK to click, MENU for the address bar.", 13, Ui.FAINT);
        col.addView(sub, ui.lpm(-1, -2, 0, 4, 0, 14));

        LinearLayout bar = ui.row();
        bar.setGravity(Gravity.CENTER_VERTICAL);
        search = new EditText(a);
        search.setSingleLine(true);
        search.setHint("Search Google or type a website (e.g. wikipedia.org)");
        search.setHintTextColor(Ui.FAINT);
        search.setTextColor(Ui.TEXT);
        search.setTextSize(16);
        search.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setPadding(ui.dp(22), ui.dp(12), ui.dp(22), ui.dp(12));
        final GradientDrawable sbg = ui.solid(0x14FFFFFF, 40);
        sbg.setStroke(ui.dp(1), Ui.STROKE);
        search.setBackground(sbg);
        Glyph g = new Glyph("search", Ui.FAINT);
        g.setBounds(0, 0, ui.dp(20), ui.dp(20));
        search.setCompoundDrawables(g, null, null, null);
        search.setCompoundDrawablePadding(ui.dp(12));
        search.setOnFocusChangeListener((v, has) -> sbg.setStroke(ui.dp(has ? 2 : 1), has ? ui.accent : Ui.STROKE));
        search.setOnEditorActionListener((v, id, e) -> { go(); return true; });
        bar.addView(search, ui.lp(560, -2));
        bar.addView(ui.button("Go", "forward", true, v -> go()), ui.lpm(-2, -2, 12, 0, 0, 0));
        bar.addView(ui.button("Voice search", "mic", false, v -> a.startTalk()), ui.lpm(-2, -2, 10, 0, 0, 0));
        col.addView(bar);

        col.addView(ui.section("Quick links"), ui.lpm(-2, -2, 0, 22, 0, 2));
        LinearLayout links = ui.row();
        String[][] l = {{"Google", "https://www.google.com", "search"}, {"YouTube web", "https://www.youtube.com", "video"},
                {"Wikipedia", "https://www.wikipedia.org", "globe"}, {"News", "https://news.google.com", "text"},
                {"Gmail", "https://mail.google.com", "chat"}, {"Translate", "https://translate.google.com", "language"},
                {"Maps", "https://maps.google.com", "globe"}, {"Cricket scores", "https://www.google.com/search?q=cricket+score", "game"}};
        for (final String[] x : l) links.addView(tile(x[2], x[0], x[1].replace("https://", "")), ui.lpm(190, 104, 0, 0, Ui.GAP, 0));
        col.addView(hscroll(links));

        col.addView(ui.section("Bookmarks & recent"), ui.lpm(-2, -2, 0, 18, 0, 2));
        bookmarks = ui.row();
        col.addView(hscroll(bookmarks));
        fillBookmarks();
        return sv;
    }

    private View tile(String glyph, String title, final String url) {
        return ui.tile(glyph, title, url, 190, 104, v -> a.openBrowser(url.startsWith("http") ? url : "https://" + url));
    }

    private HorizontalScrollView hscroll(LinearLayout row) {
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        Ui.noClip(hs);
        hs.setPadding(ui.dp(4), ui.dp(10), ui.dp(30), ui.dp(10));
        hs.addView(row);
        return hs;
    }

    private void go() {
        String q = search.getText().toString().trim();
        a.openBrowser(q.isEmpty() ? null : q);
    }

    private void fillBookmarks() {
        bookmarks.removeAllViews();
        List<String[]> items = read("bookmarks.txt");
        List<String[]> hist = read("history.txt");
        for (int i = 0; i < hist.size() && i < 6; i++) items.add(hist.get(i));
        if (items.isEmpty()) {
            bookmarks.addView(ui.tile("bookmark", "No bookmarks yet", "Press BOOKMARK in the browser", 260, 104, v -> a.openBrowser(null)),
                    ui.lpm(260, 104, 0, 0, Ui.GAP, 0));
            return;
        }
        for (final String[] b : items) {
            String host = b[1].replaceFirst("^https?://(www\\.)?", "");
            int s = host.indexOf('/');
            if (s > 0) host = host.substring(0, s);
            bookmarks.addView(ui.tile("bookmark", b[0], host, 220, 104, v -> a.openBrowser(b[1])), ui.lpm(220, 104, 0, 0, Ui.GAP, 0));
        }
    }

    private List<String[]> read(String name) {
        List<String[]> out = new ArrayList<>();
        File f = new File(a.getFilesDir(), name);
        if (!f.exists()) return out;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                int t = line.indexOf('\t');
                if (t > 0) out.add(new String[]{line.substring(0, t), line.substring(t + 1)});
            }
        } catch (Exception ignored) { }
        return out;
    }

    @Override void onShow() { if (bookmarks != null) fillBookmarks(); }

    @Override boolean focusContent() { return search != null && search.requestFocus(); }
}
