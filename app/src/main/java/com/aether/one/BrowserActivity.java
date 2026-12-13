package com.aether.one;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.URLUtil;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Aether Browser: a TV web browser with a mouse pointer.
 *  - Arrow keys move the pointer (it speeds up while held); OK clicks.
 *  - Pointer at the top/bottom edge scrolls the page.
 *  - MENU (or UP at the very top) jumps to the address bar; BACK goes back.
 * Runs in its own process (":web") and ends that process on close, so all
 * WebView memory is returned to the TV immediately.
 */
public class BrowserActivity extends Activity {

    static final String HOME = "aether:home";
    private static final String DESKTOP_UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36";

    private WebView web;
    private EditText url;
    private ProgressBar progress;
    private Cursor cursor;
    private LinearLayout bar;
    private FrameLayout root, fullscreen;
    private WebChromeClient.CustomViewCallback fullscreenCb;
    private TextView bookmarkBtn, desktopBtn;
    private float d;
    private int accent;
    private boolean desktop = true;
    private final Handler h = new Handler(Looper.getMainLooper());

    @SuppressLint("SetJavaScriptEnabled")
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        d = getResources().getDisplayMetrics().density;
        accent = Ui.ACCENTS[Math.max(0, Math.min(Ui.ACCENTS.length - 1, getIntent().getIntExtra("accent", 0)))];
        desktop = getSharedPreferences("web", MODE_PRIVATE).getBoolean("desktop", true);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF03050A);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        // ---- toolbar
        bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(24), dp(8), dp(24), dp(6));
        bar.setBackgroundColor(0xFF070C16);
        bar.addView(btn("back", "Back", v -> { if (web.canGoBack()) web.goBack(); }));
        bar.addView(btn("forward", "Forward", v -> { if (web.canGoForward()) web.goForward(); }));
        bar.addView(btn("refresh", "Reload", v -> web.reload()));
        bar.addView(btn("home", "Home", v -> load(HOME)));
        url = new EditText(this);
        url.setSingleLine(true);
        url.setTextColor(0xFFEAF6FF);
        url.setHintTextColor(0x80EAF6FF);
        url.setHint("Search Google or type a web address");
        url.setTextSize(14);
        url.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        url.setSelectAllOnFocus(true);
        final GradientDrawable ub = new GradientDrawable();
        ub.setCornerRadius(dp(30));
        ub.setColor(0x1AFFFFFF);
        ub.setStroke(dp(1), 0x26FFFFFF);
        url.setBackground(ub);
        url.setPadding(dp(18), dp(8), dp(18), dp(8));
        url.setOnFocusChangeListener((v, has) -> ub.setStroke(dp(has ? 2 : 1), has ? accent : 0x26FFFFFF));
        url.setOnEditorActionListener((v, id, e) -> {
            load(url.getText().toString());
            hideKeyboard();
            web.requestFocus();
            return true;
        });
        LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(0, -2, 1f);
        ul.leftMargin = dp(10);
        ul.rightMargin = dp(10);
        bar.addView(url, ul);
        bookmarkBtn = btn("bookmark", "Bookmark", v -> toggleBookmark());
        bar.addView(bookmarkBtn);
        desktopBtn = btn("display", desktop ? "Desktop" : "Mobile", v -> toggleDesktop());
        bar.addView(desktopBtn);
        bar.addView(btn("plus", "Zoom in", v -> web.zoomIn()));
        bar.addView(btn("close", "Close", v -> finish()));
        col.addView(bar);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(accent));
        col.addView(progress, new LinearLayout.LayoutParams(-1, dp(3)));

        // ---- web view (fails gracefully if the TV has no WebView)
        FrameLayout page = new FrameLayout(this);
        col.addView(page, new LinearLayout.LayoutParams(-1, 0, 1f));
        try {
            web = new WebView(this);
        } catch (Throwable t) {
            TextView msg = new TextView(this);
            msg.setText("This TV has no web engine (Android System WebView).\nGet “TV Bro” from the Store instead.");
            msg.setTextColor(0xFFEAF6FF);
            msg.setTextSize(18);
            msg.setGravity(Gravity.CENTER);
            page.addView(msg, new FrameLayout.LayoutParams(-1, -1));
            setContentView(root);
            return;
        }
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        applyUa();
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setBackgroundColor(0xFF03050A);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, String u) {
                if (u.startsWith("http://") || u.startsWith("https://") || u.startsWith("about:") || u.startsWith("data:")) return false;
                try {
                    Intent i = u.startsWith("intent:") ? Intent.parseUri(u, Intent.URI_INTENT_SCHEME) : new Intent(Intent.ACTION_VIEW, Uri.parse(u));
                    i.addCategory(Intent.CATEGORY_BROWSABLE);
                    i.setComponent(null);
                    i.setSelector(null);
                    startActivity(i);
                } catch (Exception e) {
                    toast("This link needs an app that isn't installed");
                }
                return true;
            }

            @Override public void onPageStarted(WebView v, String u, android.graphics.Bitmap fav) {
                if (!url.hasFocus()) url.setText(display(u));
                updateBookmarkBtn(u);
            }

            @Override public void onPageFinished(WebView v, String u) {
                if (!url.hasFocus()) url.setText(display(u));
                if (!u.startsWith("data:")) addHistory(v.getTitle(), u);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView v, int p) {
                progress.setProgress(p);
                progress.setVisibility(p < 100 ? View.VISIBLE : View.INVISIBLE);
            }

            @Override public void onShowCustomView(View view, CustomViewCallback cb) {
                fullscreen = new FrameLayout(BrowserActivity.this);
                fullscreen.setBackgroundColor(0xFF000000);
                fullscreen.addView(view, new FrameLayout.LayoutParams(-1, -1));
                root.addView(fullscreen, new FrameLayout.LayoutParams(-1, -1));
                fullscreenCb = cb;
                cursor.setVisibility(View.GONE);
            }

            @Override public void onHideCustomView() { exitFullscreen(); }
        });
        web.setDownloadListener((u, ua, disposition, mime, length) -> download(u, disposition, mime));
        web.setFocusable(true);
        web.setFocusableInTouchMode(true);
        page.addView(web, new FrameLayout.LayoutParams(-1, -1));
        cursor = new Cursor(this);
        page.addView(cursor, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);

        String start = getIntent().getStringExtra("url");
        load(start == null || start.isEmpty() ? HOME : start);
        web.requestFocus();
    }

    private TextView btn(String glyph, String label, View.OnClickListener l) {
        final TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(12);
        t.setTextColor(0xB3EAF6FF);
        t.setGravity(Gravity.CENTER);
        Glyph g = new Glyph(glyph, 0xB3EAF6FF);
        g.setBounds(0, 0, dp(18), dp(18));
        t.setCompoundDrawables(g, null, null, null);
        t.setCompoundDrawablePadding(dp(6));
        t.setPadding(dp(12), dp(8), dp(12), dp(8));
        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(30));
        bg.setColor(0x00000000);
        t.setBackground(bg);
        t.setFocusable(true);
        t.setClickable(true);
        t.setOnClickListener(l);
        t.setOnFocusChangeListener((v, has) -> {
            bg.setColor(has ? (accent & 0x00FFFFFF) | 0x33000000 : 0);
            bg.setStroke(has ? dp(2) : 0, accent);
            t.setTextColor(has ? 0xFFEAF6FF : 0xB3EAF6FF);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = dp(4);
        t.setLayoutParams(lp);
        return t;
    }

    private int dp(float v) { return Math.round(v * d); }

    // ------------------------------------------------------------------ loading

    void load(String input) {
        if (web == null) return;
        String in = input == null ? "" : input.trim();
        if (in.isEmpty() || in.equals(HOME)) {
            web.loadDataWithBaseURL("https://aether.home/", homeHtml(), "text/html", "UTF-8", null);
            url.setText("");
            return;
        }
        String target;
        if (in.matches("(?i)^(https?|ftp)://.*")) target = in;
        else if (!in.contains(" ") && in.matches("(?i)^[a-z0-9.-]+\\.[a-z]{2,}(:\\d+)?(/.*)?$")) target = "https://" + in;
        else {
            try { target = "https://www.google.com/search?q=" + URLEncoder.encode(in, "UTF-8"); }
            catch (Exception e) { target = "https://www.google.com/"; }
        }
        web.loadUrl(target);
    }

    private String homeHtml() {
        StringBuilder o = new StringBuilder();
        String ac = String.format("#%06X", accent & 0xFFFFFF);
        o.append("<!DOCTYPE html><html><head><meta name='viewport' content='width=1280'><style>")
         .append("body{background:radial-gradient(circle at 30% 0%,#0b1a2e,#03050a 60%);color:#eaf6ff;font-family:sans-serif;margin:0;padding:48px 64px}")
         .append("h1{font-weight:200;letter-spacing:.3em;color:").append(ac).append(";font-size:34px;margin:10px 0 30px}")
         .append(".g{display:flex;flex-wrap:wrap;gap:18px}.t{width:200px;height:96px;border-radius:16px;background:rgba(255,255,255,.08);border:1px solid rgba(255,255,255,.15);")
         .append("display:flex;align-items:center;justify-content:center;font-size:20px;color:#eaf6ff;text-decoration:none}")
         .append("h2{font-size:13px;letter-spacing:.3em;color:").append(ac).append(";margin:34px 0 14px}p{color:#9fb3c0}</style></head><body>")
         .append("<h1>AETHER BROWSER</h1><p>Move the pointer with the arrow keys and press OK to click. Press MENU for the address bar.</p>")
         .append("<h2>QUICK LINKS</h2><div class='g'>");
        String[][] links = {{"Google", "https://www.google.com"}, {"YouTube", "https://www.youtube.com"}, {"Wikipedia", "https://www.wikipedia.org"},
                {"News", "https://news.google.com"}, {"Weather", "https://www.windy.com"}, {"Gmail", "https://mail.google.com"},
                {"Maps", "https://maps.google.com"}, {"Translate", "https://translate.google.com"}};
        for (String[] l : links) o.append("<a class='t' href='").append(l[1]).append("'>").append(l[0]).append("</a>");
        o.append("</div>");
        List<String[]> bm = readList("bookmarks.txt");
        if (!bm.isEmpty()) {
            o.append("<h2>BOOKMARKS</h2><div class='g'>");
            for (String[] b : bm) o.append("<a class='t' href='").append(TextUtils.htmlEncode(b[1])).append("'>").append(TextUtils.htmlEncode(shorten(b[0], 22))).append("</a>");
            o.append("</div>");
        }
        List<String[]> hist = readList("history.txt");
        if (!hist.isEmpty()) {
            o.append("<h2>RECENT</h2><div class='g'>");
            for (int i = 0; i < Math.min(8, hist.size()); i++) {
                String[] b = hist.get(i);
                o.append("<a class='t' href='").append(TextUtils.htmlEncode(b[1])).append("'>").append(TextUtils.htmlEncode(shorten(b[0], 22))).append("</a>");
            }
            o.append("</div>");
        }
        return o.append("</body></html>").toString();
    }

    private static String display(String u) {
        return u == null || u.startsWith("data:") || u.startsWith("https://aether.home") ? "" : u;
    }

    private static String shorten(String s, int n) { return s == null ? "" : s.length() > n ? s.substring(0, n - 1) + "…" : s; }

    private void applyUa() {
        WebSettings s = web.getSettings();
        s.setUserAgentString(desktop ? DESKTOP_UA : null);
    }

    private void toggleDesktop() {
        desktop = !desktop;
        getSharedPreferences("web", MODE_PRIVATE).edit().putBoolean("desktop", desktop).apply();
        desktopBtn.setText(desktop ? "Desktop" : "Mobile");
        applyUa();
        web.reload();
    }

    // ------------------------------------------------------------------ bookmarks & history (small text files)

    private List<String[]> readList(String name) {
        List<String[]> out = new ArrayList<>();
        File f = new File(getFilesDir(), name);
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

    private void writeList(String name, List<String[]> items) {
        try (Writer w = new OutputStreamWriter(new FileOutputStream(new File(getFilesDir(), name)), StandardCharsets.UTF_8)) {
            for (String[] i : items) w.write(i[0].replace('\t', ' ').replace('\n', ' ') + "\t" + i[1] + "\n");
        } catch (Exception ignored) { }
    }

    private void addHistory(String title, String u) {
        if (u == null || u.startsWith("https://aether.home")) return;
        List<String[]> h = readList("history.txt");
        for (int i = h.size() - 1; i >= 0; i--) if (h.get(i)[1].equals(u)) h.remove(i);
        h.add(0, new String[]{title == null || title.isEmpty() ? u : title, u});
        while (h.size() > 30) h.remove(h.size() - 1);
        writeList("history.txt", h);
    }

    private void toggleBookmark() {
        String u = web.getUrl();
        if (u == null || u.startsWith("https://aether.home") || u.startsWith("data:")) { toast("Open a web page first"); return; }
        List<String[]> bm = readList("bookmarks.txt");
        boolean removed = false;
        for (int i = bm.size() - 1; i >= 0; i--) if (bm.get(i)[1].equals(u)) { bm.remove(i); removed = true; }
        if (!removed) bm.add(new String[]{web.getTitle() == null ? u : web.getTitle(), u});
        writeList("bookmarks.txt", bm);
        toast(removed ? "Bookmark removed" : "Bookmarked — it's on the Home page");
        updateBookmarkBtn(u);
    }

    private void updateBookmarkBtn(String u) {
        boolean on = false;
        for (String[] b : readList("bookmarks.txt")) if (b[1].equals(u)) on = true;
        Glyph g = new Glyph(on ? "starfill" : "bookmark", on ? accent : 0xB3EAF6FF);
        g.setBounds(0, 0, dp(18), dp(18));
        bookmarkBtn.setCompoundDrawables(g, null, null, null);
    }

    // ------------------------------------------------------------------ downloads

    private void download(String u, String disposition, String mime) {
        String name = URLUtil.guessFileName(u, disposition, mime);
        try {
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(u));
            r.setMimeType(mime);
            r.addRequestHeader("User-Agent", web.getSettings().getUserAgentString());
            String cookies = CookieManager.getInstance().getCookie(u);
            if (cookies != null) r.addRequestHeader("Cookie", cookies);
            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
            DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            dm.enqueue(r);
            toast("Downloading " + name + " to Files → Download");
        } catch (Exception e) {
            toast("Can't download here. Allow file access in Aether One → Files first.");
        }
    }

    // ------------------------------------------------------------------ keys: pointer mode

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        if (fullscreen != null) {
            if (code == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) { exitFullscreen(); return true; }
            return super.dispatchKeyEvent(e);
        }
        if (web == null) return super.dispatchKeyEvent(e);
        if (code == KeyEvent.KEYCODE_MENU && e.getAction() == KeyEvent.ACTION_UP) {
            if (url.hasFocus()) web.requestFocus(); else url.requestFocus();
            return true;
        }
        boolean inPage = web.hasFocus();
        if (inPage) {
            boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
            int step = Math.min(dp(6) + e.getRepeatCount() * dp(4), dp(48));
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_LEFT: if (down) cursor.move(-step, 0); return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: if (down) cursor.move(step, 0); return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (down) {
                        if (cursor.y <= dp(4) && !web.canScrollVertically(-1)) { url.requestFocus(); return true; }
                        cursor.move(0, -step);
                    }
                    return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: if (down) cursor.move(0, step); return true;
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                    if (!down) click();
                    return true;
            }
        }
        if (code == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) {
            if (url.hasFocus()) { web.requestFocus(); return true; }
            if (web.canGoBack()) { web.goBack(); return true; }
            finish();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    /** Sends a real tap to the page at the pointer position. */
    private void click() {
        long t = SystemClock.uptimeMillis();
        float x = cursor.x, y = cursor.y;
        MotionEvent down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0);
        MotionEvent up = MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x, y, 0);
        down.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        up.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        web.dispatchTouchEvent(down);
        web.dispatchTouchEvent(up);
        down.recycle();
        up.recycle();
        cursor.pulse();
        // if a text box was clicked, open the keyboard
        h.postDelayed(() -> {
            WebView.HitTestResult r = web.getHitTestResult();
            if (r != null && r.getType() == WebView.HitTestResult.EDIT_TEXT_TYPE) {
                InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(web, InputMethodManager.SHOW_IMPLICIT);
            }
        }, 250);
    }

    private void exitFullscreen() {
        if (fullscreen == null) return;
        root.removeView(fullscreen);
        fullscreen = null;
        if (fullscreenCb != null) fullscreenCb.onCustomViewHidden();
        fullscreenCb = null;
        cursor.setVisibility(View.VISIBLE);
        web.requestFocus();
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(url.getWindowToken(), 0);
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    @Override protected void onPause() {
        super.onPause();
        if (web != null) web.onPause();
        CookieManager.getInstance().flush();
    }

    @Override protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }

    @Override protected void onDestroy() {
        if (web != null) {
            ((ViewGroup) web.getParent()).removeView(web);
            web.destroy();
            web = null;
        }
        super.onDestroy();
        // This activity lives in its own ":web" process: end it so the TV gets all the memory back.
        h.postDelayed(() -> android.os.Process.killProcess(android.os.Process.myPid()), 300);
    }

    /** The pointer drawn over the page; scrolls the page when pushed against the top or bottom edge. */
    final class Cursor extends View {
        float x, y;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path arrow = new Path();
        private float pulse;

        Cursor(Context c) {
            super(c);
            fill.setColor(0xFFFFFFFF);
            edge.setColor(accent);
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(2 * d);
            edge.setStrokeJoin(Paint.Join.ROUND);
            ring.setColor(accent);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(3 * d);
            setFocusable(false);
        }

        @Override protected void onSizeChanged(int w, int hh, int ow, int oh) {
            if (x == 0 && y == 0) { x = w / 2f; y = hh / 3f; }
        }

        void move(int dx, int dy) {
            float nx = x + dx, ny = y + dy;
            int w = getWidth(), hh = getHeight();
            int margin = dp(6);
            if (ny > hh - margin && dy > 0) { web.scrollBy(0, dy * 3); ny = hh - margin; }
            if (ny < margin && dy < 0) { web.scrollBy(0, dy * 3); ny = margin; }
            if (nx > w - margin && dx > 0) { web.scrollBy(dx * 3, 0); nx = w - margin; }
            if (nx < margin && dx < 0) { web.scrollBy(dx * 3, 0); nx = margin; }
            x = Math.max(0, Math.min(w, nx));
            y = Math.max(0, Math.min(hh, ny));
            invalidate();
        }

        void pulse() {
            pulse = 1f;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float s = d * 1.1f;
            arrow.reset();
            arrow.moveTo(x, y);
            arrow.lineTo(x, y + 18 * s);
            arrow.lineTo(x + 4.6f * s, y + 13.6f * s);
            arrow.lineTo(x + 7.8f * s, y + 20.5f * s);
            arrow.lineTo(x + 10.6f * s, y + 19.3f * s);
            arrow.lineTo(x + 7.4f * s, y + 12.6f * s);
            arrow.lineTo(x + 13.4f * s, y + 12.6f * s);
            arrow.close();
            c.drawPath(arrow, fill);
            c.drawPath(arrow, edge);
            if (pulse > 0.05f) {
                ring.setAlpha((int) (255 * pulse));
                c.drawCircle(x, y, (1.6f - pulse) * 22 * d, ring);
                pulse *= 0.8f;
                postInvalidateDelayed(16);
            }
        }
    }
}
