package com.aether.one;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ComponentCallbacks2;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Debug;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.text.InputType;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.LruCache;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.text.Collator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Aether One: a futuristic Android TV home screen with a hologram AI assistant.
 *
 * The activity is the shell: top navigation, page switching, the Jarvis
 * hologram overlay, voice, dialogs and system integration. Each screen lives
 * in its own Page class (HomePage, AppsPage, JarvisPage, FilesPage,
 * BrowserPage, StorePage, SettingsPage).
 *
 * Memory: pages build lazily; icons are pre-scaled and cached (<= 3 MB); voice
 * starts on first use; everything image-related is dropped when another app is
 * in front; the browser runs in its own process and ends with it.
 */
public class MainActivity extends Activity implements VoiceIO.Listener, Brain.Host {

    static final int PAGE_HOME = 0, PAGE_APPS = 1, PAGE_JARVIS = 2, PAGE_FILES = 3, PAGE_BROWSER = 4, PAGE_STORE = 5, PAGE_SETTINGS = 6;
    private static final int REQ_MIC = 7, REQ_SPEECH = 42, REQ_HOME = 43, REQ_STORAGE = 44;
    private static final long AMBIENT_MS = 5 * 60_000L, RELEASE_VOICE_MS = 10 * 60_000L;
    private static final String[] LANG_TAGS = {"auto", "en-IN", "en-GB", "hi-IN"};
    private static final String[] LANG_NAMES = {"Auto (TV language)", "English (India)", "English (UK)", "Hindi"};
    static final String[] BACKGROUNDS = {"Aurora", "Holo grid", "Pure black"};

    static final class Icon {
        final Bitmap bmp; final boolean banner;
        Icon(Bitmap bmp, boolean banner) { this.bmp = bmp; this.banner = banner; }
    }

    static final class TimerItem {
        final long due; final String what; Runnable run;
        TimerItem(long due, String what) { this.due = due; this.what = what; }
    }

    /** Forwards voice events to the screen without keeping it alive. */
    private static final class WeakVoice implements VoiceIO.Listener {
        private final java.lang.ref.WeakReference<MainActivity> ref;
        WeakVoice(MainActivity a) { ref = new java.lang.ref.WeakReference<>(a); }
        private MainActivity a() { MainActivity m = ref.get(); return m == null || m.isDestroyed() ? null : m; }
        @Override public void onListening() { MainActivity m = a(); if (m != null) m.onListening(); }
        @Override public void onLevel(float db) { MainActivity m = a(); if (m != null) m.onLevel(db); }
        @Override public void onPartial(String t) { MainActivity m = a(); if (m != null) m.onPartial(t); }
        @Override public void onHeard(String t) { MainActivity m = a(); if (m != null) m.onHeard(t); }
        @Override public void onWake(String r) { MainActivity m = a(); if (m != null) m.onWake(r); }
        @Override public void onNothing() { MainActivity m = a(); if (m != null) m.onNothing(); }
        @Override public void onSpoken() { MainActivity m = a(); if (m != null) m.onSpoken(); }
    }

    static final class Exchange {
        final String q, a, source;
        Exchange(String q, String a, String source) { this.q = q; this.a = a; this.source = source; }
    }

    final Handler handler = new Handler(Looper.getMainLooper());
    final ExecutorService io = Executors.newSingleThreadExecutor();
    final ExecutorService think = Executors.newSingleThreadExecutor();
    final List<App> apps = new ArrayList<>();
    private volatile List<App> appsSnap = Collections.emptyList();
    private final Map<String, App> byKey = new HashMap<>();
    final LinkedHashSet<String> pins = new LinkedHashSet<>();
    final Set<String> hidden = new HashSet<>();
    final Map<String, Integer> uses = new HashMap<>();
    final List<TimerItem> timers = new ArrayList<>();
    final List<Exchange> history = new ArrayList<>();
    private LruCache<String, Icon> icons;

    SharedPreferences prefs;
    Ui ui;
    float den;
    private boolean resumed, pendingTalk, listenAfterSpeak, released;
    private long readyMs = -1;
    volatile int appRamMb = -1;
    float memUsed = -1, stoUsed = -1;
    String lastReply = "";
    private int holo = HoloView.IDLE;
    private String lastQuestion;

    VoiceIO voice;
    Brain brain;
    Ai ai;
    SmartHome home;
    Weather weather;

    Page[] pages;
    private int current = -1;
    private final TextView[] tabs = new TextView[7];
    private final GradientDrawable[] tabBgs = new GradientDrawable[7];
    private FrameLayout content, ambient, overlay, onboarding;
    private TextView status, clockText, ambientClock, ambientInfo, ovYou, ovReply, ovSource;
    private HoloView ovHolo;
    private ScrollView ovScroll;
    private PhoneSetup phone;
    private AlertDialog phoneDialog;
    private Runnable storageCallback;
    /** Increases whenever the user cancels, so late AI answers are ignored. */
    private int requestSeq;
    /** Last remote key, so tab focus switches pages only when the user moves along the tab row. */
    private int lastKey;
    private long lastKeyAt;
    private boolean keyFromTab, forwarded;
    /** The live home screen. A newer copy closes an older one, so two never stay in memory. */
    private static java.lang.ref.WeakReference<MainActivity> live;
    /** True for the copy Android runs as the TV's Home screen (started by the HOME button). */
    private boolean homeInstance;

    // ================================================================== lifecycle

    @Override protected void attachBaseContext(Context base) { super.attachBaseContext(Fit.wrap(base)); }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        homeInstance = getIntent() != null && getIntent().hasCategory(Intent.CATEGORY_HOME);
        if (forwardToHomeTask()) return;
        MainActivity prev = live == null ? null : live.get();
        live = new java.lang.ref.WeakReference<>(this);
        if (prev != null && prev != this && !prev.isFinishing() && !prev.isDestroyed()) {
            prev.finish();
            handler.postDelayed(collect, 3000);   // let the closed copy's memory go right away
        }
        final long createdAt = SystemClock.uptimeMillis();
        den = getResources().getDisplayMetrics().density;
        prefs = getSharedPreferences("aether", MODE_PRIVATE);
        Net.init(getApplicationContext());
        ui = new Ui(this, prefs.getInt("accent", 0), prefs.getBoolean("anim", true));
        loadSets();

        int kb = (int) Math.min(2048, Runtime.getRuntime().maxMemory() / 1024 / 16);
        icons = new LruCache<String, Icon>(kb) {
            @Override protected int sizeOf(String k, Icon v) { return Math.max(1, v.bmp.getByteCount() / 1024); }
        };

        ai = new Ai(prefs);
        home = new SmartHome(prefs);
        weather = new Weather(prefs);
        brain = new Brain(this, prefs, home, ai);
        // App context + weak link: the speech services may keep their callbacks long after
        // shutdown, and must never keep a closed home screen (and its pictures) in memory.
        voice = new VoiceIO(getApplicationContext(), new WeakVoice(this));
        voice.setWakeWord(brain.name());
        voice.setLanguage(prefs.getString("lang", "auto"));

        List<App> cached = readCache();
        if (!cached.isEmpty()) setAppsQuiet(cached);

        pages = new Page[7];
        for (int i = 0; i < pages.length; i++) pages[i] = newPage(i);
        setContentView(buildShell());
        int start = pageFromIntent(getIntent());
        showPage(start >= 0 ? start : PAGE_HOME, false);
        handler.post(() -> { if (tabs[current] != null) tabs[current].requestFocus(); });

        refreshApps(false);
        registerPackageReceiver();

        getWindow().getDecorView().post(() -> {
            long now = SystemClock.uptimeMillis();
            long fromProcess = Build.VERSION.SDK_INT >= 24 ? now - android.os.Process.getStartUptimeMillis() : -1;
            readyMs = fromProcess > 0 && fromProcess < 5000 ? fromProcess : now - createdAt;
        });

        // Greet once per TV boot (Android may recreate the app after memory trimming).
        long bootId = (System.currentTimeMillis() - SystemClock.elapsedRealtime()) / 60_000L;
        boolean firstRun = !prefs.contains("boot_id");
        if (Math.abs(prefs.getLong("boot_id", -10) - bootId) > 1) {
            prefs.edit().putLong("boot_id", bootId).apply();
            if (prefs.getBoolean("greet", true) && !firstRun) {
                handler.postDelayed(() -> { if (holo == HoloView.IDLE) speakOnly(brain.greeting()); }, 1800);
            }
        }
        if (!prefs.getBoolean("onboarded", false)) handler.postDelayed(this::showOnboarding, 400);
        else if (System.currentTimeMillis() - prefs.getLong("update_check", 0) > 24 * 3_600_000L) handler.postDelayed(() -> checkUpdate(false), 8000);
    }

    /**
     * When Aether One is the TV's Home app, opening it from an app list would
     * create a second copy of the whole home screen (Android keeps Home in its
     * own task). Hand such launches to the existing Home copy instead.
     */
    private boolean forwardToHomeTask() {
        Intent in = getIntent();
        if (in == null || homeInstance || !isDefaultHome()) return false;
        try {
            Intent h = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(getPackageName())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (in.getExtras() != null) h.putExtras(in.getExtras());
            startActivity(h);
            forwarded = true;
            finish();
            overridePendingTransition(0, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean isDefaultHome() {
        try {
            ResolveInfo ri = getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
            return ri != null && ri.activityInfo != null && getPackageName().equals(ri.activityInfo.packageName);
        } catch (Exception e) {
            return false;
        }
    }

    /** This copy was opened as an app and Aether One has just become the Home app: hand over to Home. */
    private boolean handOverToHome() {
        if (homeInstance || !isDefaultHome()) return false;
        if (onboarding != null && onboarding.getVisibility() == View.VISIBLE) prefs.edit().putInt("ob_step", obStep + 1).apply();
        try {
            startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(getPackageName())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
            overridePendingTransition(0, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (handOverToHome()) return;
        resumed = true;
        handler.removeCallbacks(releaseVoice);
        handler.removeCallbacks(stopRelease);
        if (released) {
            released = false;
            for (Page p : pages) if (p instanceof AppsPage && p.view != null) ((AppsPage) p).reloadImages();
            if (current >= 0 && pages[current].view != null) rebindImages(pages[current].view);
            handler.removeCallbacks(collect);
            handler.postDelayed(collect, 4000);
        }
        handler.removeCallbacks(tick);
        tick.run();
        handler.removeCallbacks(statsTick);
        statsTick.run();
        if (weather.configured() && weather.stale()) refreshWeather();
        if (storageCallback != null && hasStorage()) { Runnable r = storageCallback; storageCallback = null; r.run(); }
        if (current == PAGE_FILES) pages[PAGE_FILES].onShow();
        applyWake();
        bumpAmbient();
    }

    @Override protected void onPause() {
        resumed = false;
        voice.stopPassive();
        if (voice.isActive()) voice.cancel();
        handler.removeCallbacks(tick);
        handler.removeCallbacks(statsTick);
        handler.removeCallbacks(secondTick);
        handler.removeCallbacks(showAmbient);
        handler.postDelayed(releaseVoice, RELEASE_VOICE_MS);
        super.onPause();
    }

    /** Leaving the home screen: give memory back to the app you are watching. */
    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (forwarded) return;
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN && !resumed) releaseForBackground();
        if (level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE) voice.release();
    }

    /**
     * Another app is in front: give its memory back. Called from onStop too, because
     * Android doesn't always send TRIM_MEMORY_UI_HIDDEN (for example while the
     * Google TV HOME-button service keeps the process "important").
     */
    private void releaseForBackground() {
        if (released || pages == null) return;
        icons.evictAll();
        for (int i = 0; i < pages.length; i++) {
            if (i == current || pages[i].view == null) continue;
            pages[i].release();
            pages[i] = newPage(i);   // a page's fields keep its old views alive: start it fresh
        }
        for (Page p : pages) if (p instanceof AppsPage) ((AppsPage) p).dropImages();
        if (current >= 0 && pages[current].view != null) dropImages(pages[current].view);
        released = true;
        handler.postDelayed(() -> { if (!resumed) { System.gc(); System.runFinalization(); } }, 400);
    }

    private final Runnable stopRelease = () -> { if (!resumed) releaseForBackground(); };

    @Override protected void onStop() {
        super.onStop();
        if (!forwarded && !isChangingConfigurations()) handler.postDelayed(stopRelease, 1500);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.hasCategory(Intent.CATEGORY_HOME)) homeInstance = true;
        hideAmbient();
        hideOverlay();
        int p = pageFromIntent(intent);
        showPage(p >= 0 ? p : PAGE_HOME, false);
        handler.post(() -> tabs[current].requestFocus());
    }

    private static int pageFromIntent(Intent i) {
        String p = i == null ? null : i.getStringExtra("page");
        if (p == null) return -1;
        switch (p) {
            case "home": return PAGE_HOME;
            case "apps": return PAGE_APPS;
            case "jarvis": return PAGE_JARVIS;
            case "files": return PAGE_FILES;
            case "browser": return PAGE_BROWSER;
            case "store": return PAGE_STORE;
            case "settings": return PAGE_SETTINGS;
            default: return -1;
        }
    }

    @Override public void onBackPressed() {
        if (ambient.getVisibility() == View.VISIBLE) { hideAmbient(); return; }
        if (onboarding != null && onboarding.getVisibility() == View.VISIBLE) { finishOnboarding(); return; }
        if (holo != HoloView.IDLE) {
            requestSeq++;
            voice.cancel();
            voice.stopSpeaking();
            setIdle();
            hideOverlay();
            return;
        }
        if (overlay.getVisibility() == View.VISIBLE) { hideOverlay(); return; }
        if (current >= 0 && pages[current].onBack()) return;
        View f = getCurrentFocus();
        boolean inContent = f != null && isInside(f, content);
        if (inContent) { tabs[current].requestFocus(); return; }
        if (current != PAGE_HOME) { showPage(PAGE_HOME, false); tabs[PAGE_HOME].requestFocus(); }
    }

    private static boolean isInside(View v, View parent) {
        while (v != null) {
            if (v == parent) return true;
            if (!(v.getParent() instanceof View)) return false;
            v = (View) v.getParent();
        }
        return false;
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        bumpAmbient();
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            lastKey = e.getKeyCode();
            lastKeyAt = SystemClock.uptimeMillis();
            View f = getCurrentFocus();
            keyFromTab = false;
            for (TextView t : tabs) if (t != null && t == f) keyFromTab = true;
        }
        if (ambient.getVisibility() == View.VISIBLE) {
            if (e.getAction() == KeyEvent.ACTION_UP) hideAmbient();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_SEARCH || code == KeyEvent.KEYCODE_VOICE_ASSIST || code == KeyEvent.KEYCODE_ASSIST) {
            startTalk();
            return true;
        }
        if (code == KeyEvent.KEYCODE_MENU) return true;   // handled on key-up
        return super.onKeyDown(code, e);
    }

    @Override public boolean onKeyUp(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_MENU && current >= 0 && pages[current].onKey(code, e)) return true;
        return super.onKeyUp(code, e);
    }

    @Override protected void onDestroy() {
        if (forwarded) { super.onDestroy(); return; }
        if (live != null && live.get() == this) live = null;
        try { unregisterReceiver(pkgReceiver); } catch (Exception ignored) { }
        if (phone != null) phone.stop();
        // Drop every page and picture, and detach our views from the window, so nothing
        // large survives even if Android holds on to this finished screen for a while.
        for (int i = 0; i < pages.length; i++) { pages[i].release(); pages[i] = newPage(i); }
        icons.evictAll();
        View c = findViewById(android.R.id.content);
        if (c instanceof ViewGroup) ((ViewGroup) c).removeAllViews();
        handler.removeCallbacksAndMessages(null);
        timers.clear();
        voice.release();
        io.shutdownNow();
        think.shutdownNow();
        super.onDestroy();
    }

    private final Runnable releaseVoice = () -> { if (!resumed) voice.release(); };

    // ================================================================== shell UI

    private View buildShell() {
        FrameLayout root = new FrameLayout(this);
        root.addView(new Backdrop(this, ui.accent, prefs.getInt("bg", 0)), new FrameLayout.LayoutParams(-1, -1));

        LinearLayout main = ui.col();
        main.setPadding(ui.dp(Ui.MARGIN_H), ui.dp(Ui.MARGIN_V), ui.dp(Ui.MARGIN_H), 0);
        root.addView(main, new FrameLayout.LayoutParams(-1, -1));

        // ---- top bar: brand, tabs, status
        LinearLayout top = ui.row();
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(ui.glyph("jarvis", 24, ui.accent));
        TextView brand = ui.light("AETHER", 16, Ui.TEXT);
        brand.setLetterSpacing(0.3f);
        top.addView(brand, ui.lpm(-2, -2, 8, 0, 18, 0));
        HorizontalScrollView tabScroll = new HorizontalScrollView(this);
        tabScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tabRow = ui.row();
        tabRow.setPadding(0, ui.dp(6), ui.dp(4), ui.dp(6));
        for (int i = 0; i < pages.length; i++) {
            final int idx = i;
            final TextView t = ui.medium(pages[i].title().toUpperCase(Locale.ROOT), 12, Ui.DIM);
            t.setLetterSpacing(0.14f);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setPadding(ui.dp(13), ui.dp(7), ui.dp(13), ui.dp(7));
            tabBgs[i] = new GradientDrawable();
            tabBgs[i].setCornerRadius(ui.dp(30));
            t.setBackground(tabBgs[i]);
            t.setFocusable(true);
            t.setClickable(true);
            t.setOnFocusChangeListener((v, has) -> {
                styleTab(idx);
                if (!has || idx == current) return;
                boolean alongTabs = keyFromTab && SystemClock.uptimeMillis() - lastKeyAt < 600
                        && (lastKey == KeyEvent.KEYCODE_DPAD_LEFT || lastKey == KeyEvent.KEYCODE_DPAD_RIGHT);
                if (alongTabs) handler.postDelayed(() -> { if (t.hasFocus()) showPage(idx, false); }, 180);
                // Focus arrived some other way (UP from a page, a dialog closing, touch):
                // stay on the page you're on and highlight its tab.
                else handler.post(() -> { if (t.hasFocus() && current >= 0 && current != idx) tabs[current].requestFocus(); });
            });
            t.setOnClickListener(v -> showPage(idx, true));
            tabs[i] = t;
            tabRow.addView(t, ui.lpm(-2, -2, 0, 0, 4, 0));
        }
        tabScroll.addView(tabRow);
        top.addView(tabScroll, new LinearLayout.LayoutParams(0, -2, 1f));
        status = ui.text("", 10, Ui.FAINT);
        status.setLetterSpacing(0.12f);
        status.setSingleLine(true);
        top.addView(status, ui.lpm(-2, -2, 10, 0, 10, 0));
        clockText = ui.light("", 22, Ui.TEXT);
        top.addView(clockText);
        main.addView(top, ui.lpm(-1, -2, 0, 0, 0, 0));

        content = new FrameLayout(this);
        // Pages scroll under the top bar but never draw over it; the 8 dp strip lets
        // a focused card in the first row grow without being cut.
        content.setClipChildren(true);
        content.setClipToPadding(false);
        content.setPadding(0, ui.dp(8), 0, 0);
        main.addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));

        overlay = buildOverlay();
        root.addView(overlay, new FrameLayout.LayoutParams(-1, -1));

        ambient = new FrameLayout(this);
        ambient.setBackgroundColor(0xF5000000);
        ambient.setVisibility(View.GONE);
        LinearLayout ab = ui.col();
        ab.setGravity(Gravity.CENTER_HORIZONTAL);
        ambientClock = ui.light("", 110, 0xCCEAF6FF);
        ambientClock.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        ambientInfo = ui.text("", 16, Ui.alpha(ui.accent, 0x99));
        ambientInfo.setLetterSpacing(0.25f);
        ab.addView(ambientClock);
        ab.addView(ambientInfo);
        ambient.addView(ab, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        root.addView(ambient, new FrameLayout.LayoutParams(-1, -1));
        return root;
    }

    private void styleTab(int i) {
        TextView t = tabs[i];
        if (t == null) return;
        boolean sel = i == current, foc = t.hasFocus();
        tabBgs[i].setColor(foc ? Ui.alpha(ui.accent, 0x40) : sel ? Ui.alpha(ui.accent, 0x18) : 0);
        tabBgs[i].setStroke(foc || sel ? ui.dp(foc ? 2 : 1) : 0, foc ? ui.accent : Ui.alpha(ui.accent, 0x66));
        t.setTextColor(foc ? Ui.TEXT : sel ? ui.accent : Ui.DIM);
    }

    private Page newPage(int i) {
        switch (i) {
            case PAGE_HOME: return new HomePage(this);
            case PAGE_APPS: return new AppsPage(this);
            case PAGE_JARVIS: return new JarvisPage(this);
            case PAGE_FILES: return new FilesPage(this);
            case PAGE_BROWSER: return new BrowserPage(this);
            case PAGE_STORE: return new StorePage(this);
            default: return new SettingsPage(this);
        }
    }

    void showPage(final int i, boolean focus) {
        if (i < 0 || i >= pages.length) return;
        if (i == current) pages[i].onReselect();
        if (i != current) {
            if (current >= 0) pages[current].onHide();
            content.removeAllViews();
            current = i;
            View v = pages[i].view();
            if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
            content.addView(v, new FrameLayout.LayoutParams(-1, -1));
            if (ui.anim) { v.setAlpha(0f); v.animate().alpha(1f).setDuration(180).start(); }
            pages[i].onShow();
            pages[i].onTick(Page.TICK_MINUTE | Page.TICK_WEATHER | Page.TICK_STATS | Page.TICK_JARVIS);
            for (int k = 0; k < tabs.length; k++) styleTab(k);
            if (i == PAGE_HOME && !timers.isEmpty()) { handler.removeCallbacks(secondTick); handler.post(secondTick); }
        }
        if (focus) handler.post(() -> { if (!pages[i].focusContent()) tabs[i].requestFocus(); });
    }

    /** Rebuilds a page's views in place (after its options changed). */
    void reshowPage(Page p) {
        for (int i = 0; i < pages.length; i++) {
            if (pages[i] == p && i == current) {
                current = -1;
                p.release();
                showPage(i, true);
            }
        }
    }

    @Override public void openPage(int page) { handler.post(() -> showPage(page, true)); }

    // ================================================================== Jarvis overlay

    private FrameLayout buildOverlay() {
        FrameLayout f = new FrameLayout(this);
        f.setBackgroundColor(0xB0000000);
        f.setVisibility(View.GONE);
        LinearLayout panel = ui.row();
        panel.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable pb = ui.gradient(0xF2081322, 0xF20A0614, 24);
        pb.setStroke(ui.dp(1), Ui.alpha(ui.accent, 0x66));
        panel.setBackground(pb);
        panel.setPadding(ui.dp(10), ui.dp(10), ui.dp(28), ui.dp(16));
        ovHolo = new HoloView(this);
        ovHolo.setAccent(ui.accent);
        ovHolo.setAnimate(ui.anim);
        panel.addView(ovHolo, ui.lp(290, 300));
        LinearLayout col = ui.col();
        col.addView(ui.section(brain.name()));
        ovYou = ui.text("", 15, Ui.alpha(ui.accent, 0xDD));
        ovYou.setTypeface(Typeface.create("sans-serif-light", Typeface.ITALIC));
        col.addView(ovYou, ui.lpm(-1, -2, 0, 8, 0, 6));
        ovScroll = new ScrollView(this);
        ovScroll.setVerticalScrollBarEnabled(false);
        ovScroll.setFocusable(true);
        ovReply = ui.light("", 21, Ui.TEXT);
        ovReply.setLineSpacing(0, 1.18f);
        ovScroll.addView(ovReply);
        col.addView(ovScroll, new LinearLayout.LayoutParams(-1, ui.dp(170)));
        ovSource = ui.text("", 11, Ui.FAINT);
        col.addView(ovSource, ui.lpm(-1, -2, 0, 6, 0, 0));
        TextView hint = ui.text("BACK to close  ·  more in the JARVIS tab", 11, Ui.GHOST);
        hint.setLetterSpacing(0.1f);
        col.addView(hint, ui.lpm(-1, -2, 0, 4, 0, 0));
        panel.addView(col, ui.lpm(470, -2, 6, 0, 0, 0));
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        f.addView(panel, pl);
        return f;
    }

    private void showOverlay() {
        if (current == PAGE_JARVIS) return;
        if (overlay.getVisibility() != View.VISIBLE) {
            overlay.setVisibility(View.VISIBLE);
            if (ui.anim) { overlay.setAlpha(0f); overlay.animate().alpha(1f).setDuration(200).start(); }
        }
        handler.removeCallbacks(autoHide);
    }

    private void hideOverlay() {
        handler.removeCallbacks(autoHide);
        overlay.setVisibility(View.GONE);
    }

    private final Runnable autoHide = () -> { if (holo == HoloView.IDLE) hideOverlay(); };

    private void setHolo(int s) {
        holo = s;
        ovHolo.setState(s);
        if (s == HoloView.LISTENING || s == HoloView.THINKING) showOverlay();
        if (s == HoloView.IDLE && overlay.getVisibility() == View.VISIBLE) {
            handler.removeCallbacks(autoHide);
            handler.postDelayed(autoHide, 7000);
        }
        tickPages(Page.TICK_JARVIS);
    }

    int holoState() { return holo; }

    // ================================================================== voice flow

    void startTalk() {
        if (needMic()) { pendingTalk = true; requestMic(); return; }
        hideAmbient();
        voice.stopSpeaking();
        listenAfterSpeak = false;
        if (voice.canListen()) {
            ovYou.setText("Listening…");
            ovReply.setText("");
            ovSource.setText("");
            setHolo(HoloView.LISTENING);
            voice.listen();
        } else {
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to " + brain.name());
            String lang = prefs.getString("lang", "auto");
            if (!"auto".equals(lang)) i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
            try { startActivityForResult(i, REQ_SPEECH); }
            catch (Exception ex) { askTyped(); toast("This TV has no speech recognition — type instead."); }
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_SPEECH && res == RESULT_OK && data != null) {
            ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (r != null && !r.isEmpty()) onHeard(r.get(0));
        }
    }

    @Override public void onListening() { setHolo(HoloView.LISTENING); }
    @Override public void onLevel(float db) { ovHolo.setLevel(db); }
    @Override public void onPartial(String text) { ovYou.setText("“" + text + "”"); }

    void askText(String q) { onHeard(q); }

    @Override public void onHeard(final String text) {
        lastQuestion = text;
        ovYou.setText("“" + text + "”");
        ovReply.setTextColor(Ui.AMBER);
        ovReply.setText("Thinking…");
        ovSource.setText("");
        setHolo(HoloView.THINKING);
        final int seq = ++requestSeq;
        think.execute(() -> {
            final Brain.Reply r = brain.handle(text);
            handler.post(() -> {
                if (seq != requestSeq || isFinishing()) return;
                if (r.text != null && !r.text.isEmpty()) {
                    history.add(new Exchange(text, r.text, r.source));
                    while (history.size() > 14) history.remove(0);
                }
                ovSource.setText(r.source == null ? "" : "Source: " + r.source);
                respond(r.text);
                if (r.image != null) makeImage(r.image);
            });
        });
    }

    @Override public void onWake(String rest) {
        hideAmbient();
        if (rest.isEmpty()) { listenAfterSpeak = true; ovYou.setText(""); respond("Yes, " + brain.title() + "?"); }
        else onHeard(rest);
    }

    @Override public void onNothing() { ovYou.setText("Didn't catch that."); setIdle(); }

    @Override public void onSpoken() {
        if (listenAfterSpeak && resumed) {
            listenAfterSpeak = false;
            ovYou.setText("Listening…");
            setHolo(HoloView.LISTENING);
            voice.listen();
            return;
        }
        if (holo == HoloView.SPEAKING) setIdle();
    }

    void respond(String reply) {
        if (reply == null || reply.isEmpty()) { setIdle(); return; }
        lastReply = reply;
        ovReply.setTextColor(Ui.TEXT);
        ovReply.setText(reply);
        ovScroll.scrollTo(0, 0);
        showOverlay();
        setHolo(HoloView.SPEAKING);
        voice.speak(reply);
    }

    /** Speaks without opening the overlay (greeting). */
    private void speakOnly(String s) {
        lastReply = s;
        holo = HoloView.SPEAKING;
        tickPages(Page.TICK_JARVIS);
        voice.speak(s);
    }

    void clearConversation() {
        history.clear();
        think.execute(brain::forget);
    }

    private void setIdle() { setHolo(HoloView.IDLE); applyWake(); }

    private void applyWake() {
        boolean want = prefs.getBoolean("wake", false) && resumed && !needMic() && voice.canListen() && holo == HoloView.IDLE;
        if (want) voice.listenPassive(); else if (!voice.isActive()) voice.stopPassive();
    }

    private boolean needMic() {
        return Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED;
    }

    private void requestMic() {
        if (Build.VERSION.SDK_INT >= 23) requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
    }

    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        if (req == REQ_STORAGE) {
            if (storageCallback != null && hasStorage()) { Runnable r = storageCallback; storageCallback = null; r.run(); }
            else if (!hasStorage()) storageHelp();
            return;
        }
        if (req != REQ_MIC) return;
        boolean ok = res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED;
        if (ok && pendingTalk) startTalk();
        else if (!ok) toast("Microphone permission is needed for voice. You can still type with ASK.");
        pendingTalk = false;
        applyWake();
    }

    // ================================================================== AI image

    void makeImage(final String prompt) {
        ovYou.setText("“" + prompt + "”");
        ovReply.setTextColor(Ui.AMBER);
        ovReply.setText("Creating the image… (10–60 seconds)");
        setHolo(HoloView.THINKING);
        final int max = (int) (getResources().getDisplayMetrics().heightPixels * 0.75f);
        final int seq = requestSeq;
        think.execute(() -> {
            try {
                final Bitmap b = ai.image(prompt, max);
                handler.post(() -> {
                    if (seq != requestSeq || isFinishing() || (Build.VERSION.SDK_INT >= 17 && isDestroyed())) { b.recycle(); return; }
                    showImage(b, prompt);
                });
            } catch (final Ai.AiException e) {
                handler.post(() -> { if (seq == requestSeq) respond(e.getMessage()); });
            }
        });
    }

    private void showImage(final Bitmap b, String prompt) {
        setIdle();
        hideOverlay();
        final ImageView iv = new ImageView(this);
        iv.setImageBitmap(b);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        AlertDialog d = dialog()
                .setTitle(prompt.length() > 60 ? prompt.substring(0, 60) + "…" : prompt)
                .setView(iv)
                .setPositiveButton("Close", null)
                .setNeutralButton("Save to Pictures", (x, w) -> saveImage(b, prompt))
                .create();
        d.setOnDismissListener(di -> handler.postDelayed(() -> { iv.setImageDrawable(null); if (!b.isRecycled()) b.recycle(); }, 1500));
        d.show();
        lastReply = "Here is your image.";
        tickPages(Page.TICK_JARVIS);
    }

    private void saveImage(final Bitmap b, String prompt) {
        if (!hasStorage()) { requestStorage(() -> toast("Access allowed — create the image again to save it.")); return; }
        final File dir = new File(Environment.getExternalStorageDirectory(), "Pictures/Aether");
        final String name = prompt.replaceAll("[^A-Za-z0-9 ]", "").trim().replace(' ', '_');
        io.execute(() -> {
            try {
                dir.mkdirs();
                File f = FileOps.unique(dir, (name.isEmpty() ? "image" : name.substring(0, Math.min(40, name.length()))) + ".jpg");
                try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.JPEG, 92, o); }
                handler.post(() -> toast("Saved to Pictures/Aether"));
            } catch (Exception e) {
                handler.post(() -> toast("Couldn't save the image"));
            }
        });
    }

    // ================================================================== Brain.Host

    @Override public List<App> apps() { return appsSnap; }

    @Override public void launch(final App a) { handler.post(() -> launchApp(a, null)); }

    @Override public void open(final Intent i) { handler.post(() -> openIntent(i)); }

    @Override public Context context() { return getApplicationContext(); }

    @Override public String statusReport() {
        StringBuilder sb = new StringBuilder("All systems nominal. ");
        if (appRamMb > 0) sb.append("I'm using ").append(appRamMb).append(" megabytes of memory. ");
        if (memUsed >= 0) sb.append("TV memory is ").append(Math.round(memUsed * 100)).append(" percent used. ");
        if (stoUsed >= 0) sb.append("Storage is ").append(Math.round(stoUsed * 100)).append(" percent full. ");
        sb.append("Network: ").append(netName().toLowerCase(Locale.ROOT)).append(". ");
        sb.append(ai.ready() ? "AI core online with " + ai.spokenName() + ". " : "AI core offline. ");
        sb.append(brain.homeSummary());
        return sb.toString();
    }

    @Override public String weatherReport() {
        if (!weather.configured()) { handler.post(this::askCity); return "Tell me your city and I'll show the weather."; }
        if (weather.report.isEmpty() || weather.stale()) { weather.refresh(); handler.post(() -> tickPages(Page.TICK_WEATHER)); }
        String r = weather.report;
        return r.isEmpty() ? "The weather service isn't responding right now." : r;
    }

    @Override public String weatherBrief() {
        String r = weather.report;
        return weather.configured() && r != null && !weather.stale() ? r : "";
    }

    @Override public String weatherDay(int offset) {
        if (!weather.configured()) { handler.post(this::askCity); return "Tell me your city and I'll show the forecast."; }
        if (weather.dName == null || weather.stale()) weather.refresh();
        String r = weather.day(offset);
        return r == null ? "The forecast isn't available right now." : r;
    }

    @Override public void schedule(final long ms, final String what) {
        handler.post(() -> {
            final TimerItem t = new TimerItem(System.currentTimeMillis() + ms, what);
            t.run = () -> {
                timers.remove(t);
                String msg = what.isEmpty() ? "Time's up, " + brain.title() + "." : "Reminder, " + brain.title() + ": " + what + ".";
                Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show();
                if (resumed) respond(msg); else voice.speak(msg);
                tickPages(Page.TICK_SECOND);
            };
            timers.add(t);
            handler.postDelayed(t.run, ms);
            handler.removeCallbacks(secondTick);
            handler.post(secondTick);
        });
    }

    @Override public int cancelTimers() {
        final int n = timers.size();
        handler.post(() -> {
            for (TimerItem t : timers) handler.removeCallbacks(t.run);
            timers.clear();
            tickPages(Page.TICK_SECOND);
        });
        return n;
    }

    @Override public void modeChanged(final int mode) { handler.post(() -> tickPages(Page.TICK_JARVIS)); }

    @Override public void ambient() { handler.post(showAmbient); }

    @Override public void openBrowser(final String q) {
        handler.post(() -> {
            Intent i = new Intent(this, BrowserActivity.class).putExtra("accent", prefs.getInt("accent", 0));
            if (q != null) i.putExtra("url", q);
            try { startActivity(i); } catch (Exception e) { toast("The browser couldn't start"); }
        });
    }

    @Override public String storeGet(String name) {
        final StorePage.Item it = StorePage.find(name);
        if (it != null) {
            final App inst = installedPkg(it);
            if (inst != null) { launch(inst); return it.name + " is already installed — opening it."; }
            handler.post(() -> getApp(it));
            return "Opening " + it.name + " in the Play Store. Press Install there.";
        }
        handler.post(() -> openAny(new Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(name) + "&c=apps")),
                new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/search?q=" + Uri.encode(name) + "&c=apps"))));
        return "Searching the Play Store for " + name + ".";
    }

    @Override public boolean openSetting(String key) {
        final Intent[] chain;
        String k = key.toLowerCase(Locale.ROOT);
        if (k.contains("wifi") || k.contains("wi-fi") || k.contains("network")) chain = new Intent[]{new Intent(Settings.ACTION_WIFI_SETTINGS), new Intent(Settings.ACTION_WIRELESS_SETTINGS)};
        else if (k.contains("bluetooth")) chain = new Intent[]{new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)};
        else if (k.contains("display") || k.contains("picture")) chain = new Intent[]{new Intent(Settings.ACTION_DISPLAY_SETTINGS)};
        else if (k.contains("sound") || k.contains("audio")) chain = new Intent[]{new Intent(Settings.ACTION_SOUND_SETTINGS), new Intent(Settings.ACTION_DISPLAY_SETTINGS)};
        else if (k.contains("date") || k.contains("time")) chain = new Intent[]{new Intent(Settings.ACTION_DATE_SETTINGS)};
        else if (k.contains("language")) chain = new Intent[]{new Intent(Settings.ACTION_LOCALE_SETTINGS)};
        else if (k.contains("keyboard")) chain = new Intent[]{new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)};
        else if (k.contains("accessib")) chain = new Intent[]{new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)};
        else if (k.contains("storage")) chain = new Intent[]{new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)};
        else if (k.startsWith("app")) chain = new Intent[]{new Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS), new Intent(Settings.ACTION_APPLICATION_SETTINGS)};
        else if (k.contains("developer")) chain = new Intent[]{new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)};
        else if (k.contains("update")) chain = new Intent[]{new Intent("android.settings.SYSTEM_UPDATE_SETTINGS"), new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)};
        else if (k.contains("about")) chain = new Intent[]{new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)};
        else if (k.contains("account")) chain = new Intent[]{new Intent(Settings.ACTION_SYNC_SETTINGS)};
        else if (k.contains("saver")) chain = new Intent[]{new Intent("android.settings.DREAM_SETTINGS")};
        else if (k.contains("security")) chain = new Intent[]{new Intent(Settings.ACTION_SECURITY_SETTINGS)};
        else if (k.contains("privacy")) chain = new Intent[]{new Intent(Settings.ACTION_PRIVACY_SETTINGS)};
        else if (k.contains("cast")) { castHelp(); return true; }
        else if (k.contains("input") || k.contains("hdmi")) chain = new Intent[]{new Intent("android.settings.TV_INPUT_SETTINGS")};
        else return false;
        handler.post(() -> { if (!openAny(chain)) openAny(new Intent(Settings.ACTION_SETTINGS)); });
        return true;
    }

    @Override public void castHelp() { handler.post(this::showCastHelp); }

    @Override public void signIn() { handler.post(this::signInGoogle); }

    // ================================================================== ticks

    void tickPages(int what) {
        if (current >= 0) pages[current].onTick(what);
        if (what == Page.TICK_JARVIS && current != PAGE_JARVIS && pages[PAGE_JARVIS].view != null) pages[PAGE_JARVIS].onTick(what);
    }

    void tickHome() { if (current == PAGE_HOME) pages[PAGE_HOME].onTick(0xFFFF); }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            String p = DateFormat.is24HourFormat(MainActivity.this) ? "HH:mm" : "h:mm";
            clockText.setText(new SimpleDateFormat(p, Locale.getDefault()).format(new Date()));
            updateStatus();
            tickPages(Page.TICK_MINUTE);
            if (ambient.getVisibility() == View.VISIBLE) updateAmbient();
            if (weather.configured() && weather.stale()) refreshWeather();
            handler.postDelayed(this, 60_000 - (System.currentTimeMillis() % 60_000) + 50);
        }
    };

    private final Runnable secondTick = new Runnable() {
        @Override public void run() {
            if (timers.isEmpty() || !resumed) return;
            if (current == PAGE_HOME) pages[PAGE_HOME].onTick(Page.TICK_SECOND);
            handler.postDelayed(this, 1000);
        }
    };

    private final Runnable statsTick = new Runnable() {
        @Override public void run() {
            try {
                ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                memUsed = mi.totalMem > 0 ? 1f - (float) mi.availMem / mi.totalMem : -1;
                long[] sp = FileOps.space(Environment.getDataDirectory());
                stoUsed = sp[0] > 0 ? 1f - (float) sp[1] / sp[0] : -1;
            } catch (Exception ignored) { }
            io.execute(() -> {
                Debug.MemoryInfo dm = new Debug.MemoryInfo();
                Debug.getMemoryInfo(dm);
                appRamMb = Math.round(dm.getTotalPss() / 1024f);
                handler.post(() -> {
                    tickPages(Page.TICK_STATS);
                    if (appRamMb >= SOFT_LIMIT_MB && resumed) trimSoft();
                });
            });
            updateStatus();
            handler.postDelayed(this, 10_000);
        }
    };

    private void updateStatus() {
        String n = netName();
        status.setText(n.equals("ETHERNET") ? "LAN" : n);
        status.setTextColor(n.equals("OFFLINE") ? Ui.RED : Ui.FAINT);
    }

    void refreshWeather() {
        io.execute(() -> { weather.refresh(); handler.post(() -> { updateStatus(); tickPages(Page.TICK_WEATHER); }); });
    }

    @SuppressWarnings("deprecation")
    String netName() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            NetworkInfo ni = cm.getActiveNetworkInfo();
            if (ni == null || !ni.isConnected()) return "OFFLINE";
            if (ni.getType() == ConnectivityManager.TYPE_ETHERNET) return "ETHERNET";
            if (ni.getType() == ConnectivityManager.TYPE_WIFI) return "WI-FI";
            return ni.getTypeName().toUpperCase(Locale.ROOT);
        } catch (Exception e) {
            return "NETWORK";
        }
    }

    // ================================================================== ambient (screensaver)

    private final Runnable showAmbient = new Runnable() {
        @Override public void run() {
            if (!resumed || holo != HoloView.IDLE) return;
            if (!hasWindowFocus()) { bumpAmbient(); return; }
            updateAmbient();
            ambient.setAlpha(0f);
            ambient.setVisibility(View.VISIBLE);
            ambient.animate().alpha(1f).setDuration(600).start();
        }
    };

    private void bumpAmbient() {
        handler.removeCallbacks(showAmbient);
        if (resumed && prefs.getBoolean("saver", true)) handler.postDelayed(showAmbient, AMBIENT_MS);
    }

    private void hideAmbient() {
        if (ambient.getVisibility() == View.VISIBLE) ambient.setVisibility(View.GONE);
        bumpAmbient();
    }

    private void updateAmbient() {
        String p = DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm";
        ambientClock.setText(new SimpleDateFormat(p, Locale.getDefault()).format(new Date()));
        String d = new SimpleDateFormat("EEEE  d MMMM", Locale.getDefault()).format(new Date()).toUpperCase(Locale.getDefault());
        ambientInfo.setText(weather.shortText.isEmpty() ? d : d + "   ·   " + weather.shortText);
    }

    // ================================================================== app tiles & icons

    /** App card for Home rows: banner (or icon on a glass card) + name. */
    View appTile(final App a) {
        LinearLayout t = ui.col();
        FrameLayout card = new FrameLayout(this);
        GradientDrawable bg = ui.solid(Ui.GLASS, 12);
        GradientDrawable ring = ui.ring(12);
        card.setBackground(bg);
        card.setForeground(ring);
        card.setClipToOutline(true);
        ImageView iv = new ImageView(this);
        card.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        t.addView(card, ui.lp(AppsPage.TILE_W, AppsPage.TILE_H));
        final TextView lb = ui.text(a.label, 12, Ui.DIM);
        Ui.oneLine(lb);
        lb.setGravity(Gravity.CENTER);
        t.addView(lb, ui.lpm(AppsPage.TILE_W, -2, 0, 6, 0, 0));
        bindIcon(a, iv);
        ui.card(t, bg, ring, 1.08f, (v, has) -> lb.setTextColor(has ? Ui.TEXT : Ui.DIM));
        t.setOnClickListener(v -> launchApp(a, v));
        t.setOnLongClickListener(v -> { appOptions(a); return true; });
        t.setOnKeyListener((v, code, e) -> {
            if (code == KeyEvent.KEYCODE_MENU && e.getAction() == KeyEvent.ACTION_UP) { appOptions(a); return true; }
            return false;
        });
        return t;
    }

    LinearLayout.LayoutParams tileParams() { return ui.lpm(-2, -2, 0, 0, Ui.GAP, 0); }

    /** Loads (from cache or in the background) the banner/icon into an ImageView. */
    void bindIcon(final App a, final ImageView iv) {
        iv.setTag(a);
        Icon cached = icons.get(a.key());
        if (cached != null) { applyIcon(iv, cached, false); return; }
        iv.setImageDrawable(null);
        io.execute(() -> {
            if (iv.getTag() != a) return;
            final Icon ic = loadIcon(a);
            if (ic == null) return;
            icons.put(a.key(), ic);
            handler.post(() -> { if (iv.getTag() == a) applyIcon(iv, ic, ui.anim); });
        });
    }

    void bindSmallIcon(App a, ImageView iv) {
        try { iv.setImageDrawable(getPackageManager().getApplicationIcon(a.pkg)); } catch (Exception ignored) { }
    }

    private void applyIcon(ImageView iv, Icon ic, boolean fade) {
        iv.setScaleType(ic.banner ? ImageView.ScaleType.FIT_XY : ImageView.ScaleType.CENTER);
        iv.setImageBitmap(ic.bmp);
        if (fade) { iv.setAlpha(0f); iv.animate().alpha(1f).setDuration(140).start(); } else iv.setAlpha(1f);
    }

    int dp(float v) { return Math.round(v * den); }

    /** Lets go of app pictures in a page while another app is on screen. */
    private static void dropImages(View v) {
        if (v instanceof ImageView && v.getTag() instanceof App) ((ImageView) v).setImageDrawable(null);
        else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) dropImages(g.getChildAt(i));
        }
    }

    private void rebindImages(View v) {
        if (v instanceof ImageView && v.getTag() instanceof App) bindIcon((App) v.getTag(), (ImageView) v);
        else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) rebindImages(g.getChildAt(i));
        }
    }

    // ================================================================== apps

    App byKey(String k) { return byKey.get(k); }

    App installedPkg(StorePage.Item it) {
        for (String p : it.pkgs) for (App a : apps) if (a.pkg.equals(p)) return a;
        return null;
    }

    private void setAppsQuiet(List<App> list) {
        apps.clear();
        apps.addAll(list);
        appsSnap = Collections.unmodifiableList(new ArrayList<>(list));
        byKey.clear();
        for (App a : apps) byKey.put(a.key(), a);
    }

    private void setApps(List<App> list) {
        setAppsQuiet(list);
        appsChanged();
    }

    void appsChanged() {
        for (Page p : pages) if (p.view != null) p.onAppsChanged();
    }

    /** Visible apps (no hidden ones), A-Z or by most used. */
    List<App> sortedApps(boolean pinnedFirst) {
        List<App> out = new ArrayList<>();
        if (pinnedFirst) for (String k : pins) { App a = byKey.get(k); if (a != null && !hidden.contains(k)) out.add(a); }
        List<App> rest = new ArrayList<>();
        for (App a : apps) if (!hidden.contains(a.key()) && !(pinnedFirst && pins.contains(a.key()))) rest.add(a);
        if (prefs.getBoolean("most_used", false)) Collections.sort(rest, (x, y) -> Integer.compare(count(y), count(x)));
        out.addAll(rest);
        return out;
    }

    private int count(App a) { Integer c = uses.get(a.pkg); return c == null ? 0 : c; }

    private void refreshApps(final boolean force) {
        io.execute(() -> {
            final List<App> fresh = queryApps();
            final String sig = signature(fresh);
            handler.post(() -> {
                if (force || !sig.equals(signature(apps))) setApps(fresh);
                firstRunSetup();
            });
            writeCache(fresh);
        });
    }

    // ================================================================== actions

    void launchApp(App a, View from) {
        Integer c = uses.get(a.pkg);
        uses.put(a.pkg, c == null ? 1 : c + 1);
        saveSets();
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.addCategory(a.tv ? Intent.CATEGORY_LEANBACK_LAUNCHER : Intent.CATEGORY_LAUNCHER);
        i.setComponent(a.cn());
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        Bundle opts = from != null && from.getWidth() > 0
                ? ActivityOptions.makeScaleUpAnimation(from, 0, 0, from.getWidth(), from.getHeight()).toBundle() : null;
        try {
            startActivity(i, opts);
        } catch (Exception e) {
            Intent fb = getPackageManager().getLeanbackLaunchIntentForPackage(a.pkg);
            if (fb == null) fb = getPackageManager().getLaunchIntentForPackage(a.pkg);
            if (fb == null || !openIntent(fb)) toast("Can't open " + a.label);
        }
    }

    boolean openIntent(Intent i) {
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Tries each intent in turn (TV brands differ); tells the user if none works. */
    boolean openAny(Intent... intents) {
        for (Intent i : intents) if (openIntent(i)) return true;
        toast("Not available on this TV");
        return false;
    }

    void appOptions(final App a) {
        final boolean pinned = pins.contains(a.key());
        final List<String> items = new ArrayList<>();
        items.add("Open");
        items.add(pinned ? "Remove from Favourites" : "Add to Favourites");
        if (pinned) { items.add("Move left"); items.add("Move right"); }
        items.add("Hide app");
        items.add("App info");
        items.add("Uninstall");
        dialog().setTitle(a.label).setItems(items.toArray(new String[0]), (dlg, which) -> {
            switch (items.get(which)) {
                case "Open": launchApp(a, null); break;
                case "Add to Favourites": pins.add(a.key()); saveSets(); appsChanged(); toast(a.label + " added to Favourites"); break;
                case "Remove from Favourites": pins.remove(a.key()); saveSets(); appsChanged(); break;
                case "Move left": movePin(a.key(), -1); break;
                case "Move right": movePin(a.key(), 1); break;
                case "Hide app": hidden.add(a.key()); pins.remove(a.key()); saveSets(); appsChanged(); toast(a.label + " hidden. Show it again in Settings → Hidden apps."); break;
                case "App info": openAny(SettingsPage.appDetails(a.pkg)); break;
                case "Uninstall": openAny(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + a.pkg))); break;
            }
        }).show();
    }

    private void movePin(String key, int dir) {
        List<String> l = new ArrayList<>(pins);
        int i = l.indexOf(key), j = i + dir;
        if (i < 0 || j < 0 || j >= l.size()) return;
        Collections.swap(l, i, j);
        pins.clear();
        pins.addAll(l);
        saveSets();
        appsChanged();
    }

    void unhideAll() {
        int n = hidden.size();
        hidden.clear();
        saveSets();
        appsChanged();
        toast(n == 0 ? "No hidden apps" : n + " app(s) visible again");
    }

    // ================================================================== store

    void getApp(StorePage.Item it) {
        openAny(StorePage.playIntent(it),
                new Intent(Intent.ACTION_VIEW, Uri.parse("amzn://apps/android?p=" + it.pkgs[0])),
                new Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(it.name) + "&c=apps")),
                new Intent(this, BrowserActivity.class).putExtra("url", "https://play.google.com/store/search?q=" + Uri.encode(it.name) + "&c=apps"));
    }

    void openPlayStore(String pkg) {
        Intent launch = getPackageManager().getLeanbackLaunchIntentForPackage("com.android.vending");
        if (launch == null) launch = getPackageManager().getLaunchIntentForPackage("com.android.vending");
        if (pkg != null) openAny(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + pkg)),
                new Intent(Intent.ACTION_VIEW, Uri.parse("amzn://apps/android?p=" + pkg)));
        else if (launch == null || !openIntent(launch)) {
            Intent amazon = getPackageManager().getLaunchIntentForPackage("com.amazon.venezia");   // Fire TV Appstore
            if (amazon == null || !openIntent(amazon)) toast("No app store is installed on this TV");
        }
    }

    void searchPlayStore() {
        final EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setHint("App name, e.g. JioHotstar");
        e.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        dialog().setTitle("SEARCH GOOGLE PLAY").setView(wrap(e)).setPositiveButton("Search", (d, w) -> {
            String q = e.getText().toString().trim();
            if (!q.isEmpty()) openAny(new Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(q) + "&c=apps")),
                    new Intent(this, BrowserActivity.class).putExtra("url", "https://play.google.com/store/search?q=" + Uri.encode(q) + "&c=apps"));
        }).setNegativeButton("Cancel", null).show();
    }

    void openPlayStoreUpdates() {
        if (!openIntent(new Intent("com.google.android.finsky.VIEW_MY_DOWNLOADS"))) {
            openPlayStore(null);
            toast("In Google Play open your profile → Manage apps → Updates");
        }
    }

    // ================================================================== accounts, cast, home

    void signInGoogle() {
        Intent add = new Intent(Settings.ACTION_ADD_ACCOUNT);
        add.putExtra(Settings.EXTRA_ACCOUNT_TYPES, new String[]{"com.google"});
        openAny(add, new Intent(Settings.ACTION_SYNC_SETTINGS), new Intent(Settings.ACTION_SETTINGS));
    }

    void streamingSignInHelp() {
        final List<App> stream = new ArrayList<>();
        for (StorePage.Item it : StorePage.CATALOG) {
            if (!(it.category.equals("Streaming") || it.category.equals("India") || it.category.equals("Music"))) continue;
            App a = installedPkg(it);
            if (a != null && !stream.contains(a)) stream.add(a);
        }
        String msg = "Each streaming app keeps its own account, so sign in once inside the app:\n\n"
                + "• Open the app and choose Sign in.\n"
                + "• Most apps show a code or QR — finish on your phone (Netflix, Prime Video, JioHotstar, YouTube).\n"
                + "• Or sign in with your mobile number + OTP / email on the TV.\n\n"
                + (stream.isEmpty() ? "No streaming apps installed yet — get them from the Store." : "Open an app now:");
        String[] names = new String[stream.size()];
        for (int i = 0; i < names.length; i++) names[i] = stream.get(i).label;
        AlertDialog.Builder b = dialog().setTitle("STREAMING SIGN-IN").setMessage(msg).setNegativeButton("Close", null);
        if (stream.isEmpty()) b.setPositiveButton("Open Store", (d, w) -> showPage(PAGE_STORE, true));
        AlertDialog d = b.create();
        d.show();
        if (!stream.isEmpty()) {
            dialog().setTitle("OPEN TO SIGN IN").setItems(names, (x, w) -> launchApp(stream.get(w), null)).setNegativeButton("Close", null).show();
            d.dismiss();
            toast("Pick an app — it will show its own sign-in");
        }
    }

    void showCastHelp() {
        String name = null;
        try { name = Settings.Global.getString(getContentResolver(), "device_name"); } catch (Exception ignored) { }
        if (name == null || name.isEmpty()) name = Build.MODEL;
        final StorePage.Item air = StorePage.find("AirScreen");
        final boolean hasAir = air != null && installedPkg(air) != null;
        String msg = "This TV's name: " + name + "   \u00B7   Phone and TV on the same Wi-Fi.\n\n"
                + "ANY PHONE \u2014 photos and videos (iPhone too, no app):\n"
                + "Press SHOW FROM PHONE, scan the code, pick photos or videos. They open on the TV.\n\n"
                + "YOUTUBE, NETFLIX, PRIME, JIOHOTSTAR, SPOTIFY \u2014 iPhone and Android:\n"
                + "Tap the Cast icon inside the app on your phone and choose \u201C" + name + "\u201D. No extra app.\n\n"
                + "ANDROID PHONE \u2014 mirror the whole screen:\n"
                + "Quick Settings \u2192 Screen cast / Smart View \u2192 \u201C" + name + "\u201D.\n\n"
                + "IPHONE \u2014 mirror the whole screen (AirPlay):\n"
                + "Apple keeps AirPlay for its own devices, so Android TVs need a free AirPlay receiver. "
                + (hasAir ? "Press OPEN AIRPLAY, then Screen Mirroring on the iPhone." : "Press GET AIRPLAY once; after that it's one click.");
        AlertDialog.Builder b = dialog().setTitle("CAST & MIRROR").setMessage(msg)
                .setPositiveButton("Show from phone", (d, w) -> showFromPhone())
                .setNegativeButton("Close", null);
        if (air != null) b.setNeutralButton(hasAir ? "Open AirPlay" : "Get AirPlay", (d, w) -> {
            App a = installedPkg(air);
            if (a != null) launchApp(a, null); else getApp(air);
        });
        b.show();
    }

    void returnToOriginalHome() {
        String msg = "Aether One won't redirect the HOME button any more.\n\n"
                + "To make the original Android TV home permanent:\n"
                + "1.  Settings → Apps → Default apps → Home app → choose the original.\n"
                + "2.  If you added the Google TV HOME button add-on, switch it off in Accessibility (or uninstall it).\n"
                + "3.  Or simply uninstall Aether One — the TV goes back to its original home automatically.";
        dialog().setTitle("ORIGINAL TV HOME").setMessage(msg)
                .setPositiveButton("Open original home", (d, w) -> openOriginalHome())
                .setNeutralButton("Uninstall Aether One", (d, w) -> openAny(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + getPackageName()))))
                .setNegativeButton("Accessibility", (d, w) -> openAny(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))).show();
    }

    private void openOriginalHome() {
        String[] stock = {"com.google.android.apps.tv.launcherx", "com.google.android.tvlauncher", "com.google.android.leanbacklauncher", "com.amazon.tv.launcher"};
        for (String p : stock) {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(p);
            if (openIntent(i)) return;
        }
        openAny(new Intent(Settings.ACTION_HOME_SETTINGS), new Intent(Settings.ACTION_SETTINGS));
    }

    void factoryResetTv() {
        dialog().setTitle("Factory reset the TV?")
                .setMessage("This erases EVERYTHING on the TV \u2014 apps, accounts, settings \u2014 and brings back the original Android TV software, exactly as it came from the shop. Aether One is removed too.\n\n"
                        + "Tip: back up first. After the reset, install Aether One again and choose Restore: your whole setup comes back in one step.\n\n"
                        + "The TV's own reset screen opens next and asks again before anything is erased.")
                .setPositiveButton("Continue", (x, w) -> openFactoryReset())
                .setNeutralButton("Back up first", (x, w) -> backupSettings())
                .setNegativeButton("Cancel", null).show();
    }

    private void openFactoryReset() {
        // Android TV 11+ and Google TV: the TV's own "Factory reset" screen (it asks again).
        if (openIntent(new Intent("android.settings.FACTORY_RESET_TV_OEM_LINK"))) return;
        // Android TV 8-9: "Storage & reset".
        if (openIntent(new Intent().setClassName("com.android.tv.settings", "com.android.tv.settings.device.StorageResetActivity"))) {
            toast("Choose \u201CFactory data reset\u201D");
            return;
        }
        if (openAny(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS), new Intent(Settings.ACTION_SETTINGS)))
            toast("Choose \u201CFactory reset\u201D (Device Preferences / System \u2192 About)");
    }

    // ================================================================== resets

    void reset(final String what) {
        String title, msg;
        switch (what) {
            case "cache": title = "Clear cache?"; msg = "Frees space used by icons, downloads of updates and temporary files. Nothing personal is removed."; break;
            case "ai": title = "Reset Jarvis & AI?"; msg = "Removes AI keys, the AI provider, voice settings, smart-home link and the conversation."; break;
            case "layout": title = "Reset home layout?"; msg = "Widgets, favourites, hidden apps, theme colour and background go back to the defaults."; break;
            case "browser": title = "Reset browser?"; msg = "Deletes bookmarks, history, cookies and saved logins of the Aether Browser."; break;
            default: title = "Reset Aether One?"; msg = "Everything in Aether One returns to how it was on first start: settings, keys, layout, browser data. Your files and other apps are not touched."; break;
        }
        confirm(title, msg, "Reset", () -> doReset(what));
    }

    private void doReset(String what) {
        switch (what) {
            case "cache":
                icons.evictAll();
                deleteChildren(getCacheDir());
                new File(getFilesDir(), "apps.v1").delete();
                refreshApps(true);
                toast("Cache cleared");
                break;
            case "ai":
                SharedPreferences.Editor e = prefs.edit();
                for (String k : new String[]{"ai_provider", "ai_key", "ai_model", "ai_base", "img_key", "mode", "name", "title", "lang", "wake", "ha_url", "ha_token"}) e.remove(k);
                e.apply();
                clearConversation();
                applySettings(false);
                toast("Jarvis reset — the free AI is active again");
                break;
            case "layout":
                SharedPreferences.Editor l = prefs.edit();
                for (String k : new String[]{"widgets", "pins", "hidden", "uses", "accent", "bg", "anim", "saver", "most_used", "note", "wc1", "wc2", "tip_shift", "files_sort", "files_hidden"}) l.remove(k);
                l.commit();
                recreate();
                break;
            case "browser":
                new File(getFilesDir(), "bookmarks.txt").delete();
                new File(getFilesDir(), "history.txt").delete();
                getSharedPreferences("web", MODE_PRIVATE).edit().clear().apply();
                deleteRecursive(new File(getApplicationInfo().dataDir, "app_webview"));
                deleteRecursive(new File(getApplicationInfo().dataDir, "app_webview_web"));
                toast("Browser data deleted");
                break;
            default:
                prefs.edit().clear().commit();
                getSharedPreferences("web", MODE_PRIVATE).edit().clear().commit();
                deleteChildren(getFilesDir());
                deleteChildren(getCacheDir());
                deleteRecursive(new File(getApplicationInfo().dataDir, "app_webview"));
                recreate();
                break;
        }
    }

    private static void deleteChildren(File dir) {
        File[] fs = dir == null ? null : dir.listFiles();
        if (fs != null) for (File f : fs) deleteRecursive(f);
    }

    private static void deleteRecursive(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) deleteChildren(f);
        f.delete();
    }

    // ================================================================== customise

    void pickAccent() {
        dialog().setTitle("THEME COLOUR").setSingleChoiceItems(Ui.ACCENT_NAMES, prefs.getInt("accent", 0), (d, w) -> {
            prefs.edit().putInt("accent", w).commit();
            d.dismiss();
            recreate();
        }).show();
    }

    String backgroundName() { return BACKGROUNDS[Math.max(0, Math.min(BACKGROUNDS.length - 1, prefs.getInt("bg", 0)))]; }

    void pickBackground() {
        dialog().setTitle("BACKGROUND").setSingleChoiceItems(BACKGROUNDS, prefs.getInt("bg", 0), (d, w) -> {
            prefs.edit().putInt("bg", w).commit();
            d.dismiss();
            recreate();
        }).show();
    }

    void toggleAnimations() {
        prefs.edit().putBoolean("anim", !prefs.getBoolean("anim", true)).commit();
        recreate();
    }

    void toggleSaver() {
        prefs.edit().putBoolean("saver", !prefs.getBoolean("saver", true)).apply();
        bumpAmbient();
        ((SettingsPage) pages[PAGE_SETTINGS]).refresh();
    }

    void setPin() {
        final EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        e.setHint("4 digits — leave empty for no lock");
        dialog().setTitle("PIN LOCK").setMessage("Protects Setup, phone setup and keys.").setView(wrap(e)).setPositiveButton("Save", (d, w) -> {
            prefs.edit().putString("pin", e.getText().toString().trim()).apply();
            toast(e.getText().toString().trim().isEmpty() ? "PIN lock off" : "PIN lock on");
            ((SettingsPage) pages[PAGE_SETTINGS]).refresh();
        }).setNegativeButton("Cancel", null).show();
    }

    void addWidgetDialog() {
        final List<String> on = new ArrayList<>();
        for (String id : prefs.getString("widgets", Widgets.DEFAULT).split(",")) if (!id.trim().isEmpty()) on.add(id.trim());
        final boolean[] checked = new boolean[Widgets.IDS.length];
        for (int i = 0; i < Widgets.IDS.length; i++) checked[i] = on.contains(Widgets.IDS[i]);
        dialog().setTitle("HOME WIDGETS").setMultiChoiceItems(Widgets.NAMES, checked, (d, w, isOn) -> checked[w] = isOn)
                .setPositiveButton("Save", (d, w) -> {
                    List<String> out = new ArrayList<>();
                    for (String id : on) for (int i = 0; i < Widgets.IDS.length; i++) if (Widgets.IDS[i].equals(id) && checked[i]) out.add(id);
                    for (int i = 0; i < Widgets.IDS.length; i++) if (checked[i] && !out.contains(Widgets.IDS[i])) out.add(Widgets.IDS[i]);
                    prefs.edit().putString("widgets", TextUtils.join(",", out)).apply();
                    ((HomePage) pages[PAGE_HOME]).buildWidgets();
                    tickHome();
                    showPage(PAGE_HOME, true);
                })
                .setNegativeButton("Cancel", null).show();
    }

    void homeWidgetMenu(final Widgets.W w) {
        final List<String> opts = new ArrayList<>();
        opts.add("Move left");
        opts.add("Move right");
        if (w.configLabel() != null) opts.add(w.configLabel());
        opts.add("Remove widget");
        opts.add("Add or remove widgets…");
        dialog().setTitle(Widgets.name(w.id).toUpperCase(Locale.ROOT)).setItems(opts.toArray(new String[0]), (d, i) -> {
            String o = opts.get(i);
            List<String> ids = new ArrayList<>();
            for (String id : prefs.getString("widgets", Widgets.DEFAULT).split(",")) if (!id.trim().isEmpty()) ids.add(id.trim());
            int at = ids.indexOf(w.id);
            if (o.equals("Move left") && at > 0) Collections.swap(ids, at, at - 1);
            else if (o.equals("Move right") && at >= 0 && at < ids.size() - 1) Collections.swap(ids, at, at + 1);
            else if (o.equals("Remove widget")) ids.remove(w.id);
            else if (o.equals(w.configLabel())) { w.configure(); return; }
            else if (o.startsWith("Add or remove")) { addWidgetDialog(); return; }
            prefs.edit().putString("widgets", TextUtils.join(",", ids)).apply();
            ((HomePage) pages[PAGE_HOME]).buildWidgets();
            tickHome();
        }).show();
    }

    void askCity() {
        final EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setText(prefs.getString("city", ""));
        e.setHint("e.g. Mumbai, Delhi, London");
        dialog().setTitle("YOUR CITY").setView(wrap(e)).setPositiveButton("Save", (d, w) -> {
            prefs.edit().putString("city", e.getText().toString().trim()).apply();
            weather.invalidate();
            refreshWeather();
        }).setNegativeButton("Cancel", null).show();
    }

    // ================================================================== ready on first launch

    /**
     * First start: put the apps you already use (and are already signed in to) on
     * the home screen and find your city for the weather. Other apps and their
     * sign-ins are never touched; Aether One only opens them.
     */
    private void firstRunSetup() {
        if (!prefs.getBoolean("auto_pinned", false) && !apps.isEmpty()) {
            prefs.edit().putBoolean("auto_pinned", true).apply();
            if (pins.isEmpty()) {
                String[] order = {"YouTube", "Netflix", "Prime Video", "JioHotstar", "Disney+", "ZEE5", "SonyLIV", "JioTV",
                        "Spotify", "YouTube Music", "Plex", "Sun NXT", "MX Player", "Kodi", "VLC", "YouTube Kids"};
                int n = 0;
                for (String name : order) {
                    StorePage.Item it = StorePage.find(name);
                    App a = it == null ? null : installedPkg(it);
                    if (a == null || hidden.contains(a.key()) || pins.contains(a.key())) continue;
                    pins.add(a.key());
                    if (++n >= 8) break;
                }
                if (n > 0) { saveSets(); appsChanged(); }
            }
        }
        if (prefs.getString("city", "").isEmpty() && !cityLookupStarted) {
            cityLookupStarted = true;
            io.execute(() -> {
                final String city = Weather.guessCity();
                if (city == null || city.isEmpty()) return;
                handler.post(() -> {
                    if (!prefs.getString("city", "").isEmpty()) return;
                    prefs.edit().putString("city", city).putBoolean("city_auto", true).apply();
                    weather.invalidate();
                    refreshWeather();
                });
            });
        }
    }

    private boolean cityLookupStarted;

    // ================================================================== memory: stay within 40 MB

    /** Above this, pages you aren't looking at and spare pictures are let go. */
    private static final int SOFT_LIMIT_MB = 34;
    private long lastSoftTrim;
    private final Runnable collect = () -> { System.gc(); System.runFinalization(); };

    private void trimSoft() {
        long now = SystemClock.uptimeMillis();
        if (pages == null || now - lastSoftTrim < 15_000) return;
        lastSoftTrim = now;
        for (int i = 0; i < pages.length; i++) {
            if (i == current || pages[i].view == null) continue;
            pages[i].release();
            pages[i] = newPage(i);
        }
        icons.trimToSize(Math.max(256, icons.maxSize() / 2));
        handler.removeCallbacks(collect);
        handler.postDelayed(collect, 300);
    }

    // ================================================================== show from any phone (iPhone too)

    private TransferServer showServer;

    /** Photos and videos from any phone browser open straight on the TV: no app, no account. */
    void showFromPhone() {
        if (!hasStorage()) { requestStorage(this::showFromPhone); return; }
        final File target = new File(Environment.getExternalStorageDirectory(), "Download/From phone");
        target.mkdirs();
        if (showServer != null) showServer.stop();
        showServer = new TransferServer(FileOps.volumes(), target, f -> handler.post(() -> showOnTv(f)));
        String url = showServer.start();
        if (url == null) { showServer = null; toast("Connect the TV to Wi-Fi or Ethernet first"); return; }
        LinearLayout l = ui.row();
        l.setPadding(dp(24), dp(12), dp(24), dp(4));
        l.setGravity(Gravity.CENTER_VERTICAL);
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(qrBitmap(url, dp(200)));
        l.addView(iv, ui.lp(200, 200));
        TextView t = ui.text("Works with iPhone, iPad and Android — no app needed.\n\n"
                + "1.  Connect the phone to the same Wi-Fi as the TV.\n"
                + "2.  Scan this code with the phone camera.\n"
                + "3.  Tap Choose files and pick photos or videos.\n"
                + "     They open on the TV straight away.\n\n" + url, 14, Ui.TEXT);
        t.setLineSpacing(0, 1.15f);
        l.addView(t, ui.lpm(0, -2, 24, 0, 0, 0));
        ((LinearLayout.LayoutParams) t.getLayoutParams()).weight = 1;
        AlertDialog d = dialog().setTitle("SHOW FROM YOUR PHONE").setView(l).setNegativeButton("Stop", null).create();
        d.setOnDismissListener(x -> { if (showServer != null) { showServer.stop(); showServer = null; } });
        d.show();
    }

    private void showOnTv(File f) {
        String k = FileOps.kind(f);
        Intent i = null;
        if (k.equals("image")) i = new Intent(this, ViewerActivity.class).putExtra("path", f.getAbsolutePath()).putExtra("mode", "image");
        else if (k.equals("video") || k.equals("audio")) i = new Intent(this, PlayerActivity.class).putExtra("path", f.getAbsolutePath());
        if (i != null && openIntent(i)) return;
        toast("Received " + f.getName());
    }

    // ================================================================== backup & restore

    private static final String BACKUP = "Aether-backup.json";
    private static final Set<String> NOT_BACKED_UP = new HashSet<>(java.util.Arrays.asList(
            "ai_key", "img_key", "ha_token", "pin", "boot_id", "update_check", "ob_step"));

    /** Saves the whole Aether setup to a file that survives a factory reset when it's on a USB drive or phone. */
    void backupSettings() {
        if (!hasStorage()) { requestStorage(this::backupSettings); return; }
        try {
            org.json.JSONObject root = new org.json.JSONObject();
            root.put("aether_backup", 1);
            org.json.JSONObject p = new org.json.JSONObject();
            for (Map.Entry<String, ?> e : prefs.getAll().entrySet()) {
                if (NOT_BACKED_UP.contains(e.getKey()) || e.getValue() == null) continue;
                Object v = e.getValue();
                org.json.JSONObject one = new org.json.JSONObject();
                one.put("t", v instanceof Boolean ? "b" : v instanceof Integer ? "i" : v instanceof Long ? "l" : v instanceof Float ? "f" : "s");
                one.put("v", v instanceof Float ? (double) (Float) v : v);
                p.put(e.getKey(), one);
            }
            root.put("prefs", p);
            File bm = new File(getFilesDir(), "bookmarks.txt");
            if (bm.exists()) root.put("bookmarks", readSmall(bm));
            byte[] data = root.toString(1).getBytes(java.nio.charset.StandardCharsets.UTF_8);
            List<String> saved = new ArrayList<>();
            File usb = null;
            for (FileOps.Volume v : FileOps.volumes()) {
                if (!v.removable) continue;
                File f = new File(v.dir, BACKUP);
                if (writeSmall(f, data)) { saved.add(v.name); if (usb == null) usb = f; }
            }
            final File local = new File(Environment.getExternalStorageDirectory(), "Download/" + BACKUP);
            if (writeSmall(local, data)) saved.add("Download folder");
            if (saved.isEmpty()) { toast("Couldn't save the backup"); return; }
            String msg = "Saved to: " + TextUtils.join(", ", saved) + ".\n\n"
                    + (usb != null ? "Keep the USB drive: after a factory reset, install Aether One again and choose Restore."
                    : "A factory reset erases the TV's storage, so also keep a copy on your phone (or plug in a USB drive and back up again).");
            AlertDialog.Builder b = dialog().setTitle("BACKUP SAVED").setMessage(msg).setPositiveButton("OK", null);
            if (usb == null) b.setNeutralButton("Copy to my phone", (d, w) -> sendToPhone(local));
            b.show();
        } catch (Exception e) {
            toast("Couldn't save the backup");
        }
    }

    /** Shows a QR code that downloads one file to the phone. */
    private void sendToPhone(File f) {
        if (showServer != null) showServer.stop();
        showServer = new TransferServer(FileOps.volumes(), f.getParentFile(), null);
        String url = showServer.start();
        if (url == null) { showServer = null; toast("Connect the TV to Wi-Fi or Ethernet first"); return; }
        String dl = url + "/dl?path=" + Uri.encode(f.getAbsolutePath());
        LinearLayout l = ui.row();
        l.setPadding(dp(24), dp(12), dp(24), dp(4));
        l.setGravity(Gravity.CENTER_VERTICAL);
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(qrBitmap(dl, dp(200)));
        l.addView(iv, ui.lp(200, 200));
        TextView t = ui.text("Scan with the phone camera (same Wi-Fi) to download " + f.getName()
                + ".\n\nAfter a reset: Files → Phone transfer → upload it, then Settings → Restore backup.", 14, Ui.TEXT);
        l.addView(t, ui.lpm(0, -2, 24, 0, 0, 0));
        ((LinearLayout.LayoutParams) t.getLayoutParams()).weight = 1;
        AlertDialog d = dialog().setTitle("COPY TO PHONE").setView(l).setNegativeButton("Done", null).create();
        d.setOnDismissListener(x -> { if (showServer != null) { showServer.stop(); showServer = null; } });
        d.show();
    }

    /** Backups on USB drives and in Download (also ones sent from a phone). Newest first. */
    List<File> findBackups() {
        List<File> out = new ArrayList<>();
        if (!hasStorage()) return out;
        for (FileOps.Volume v : FileOps.volumes()) addBackups(v.dir, out);
        File dl = new File(Environment.getExternalStorageDirectory(), "Download");
        addBackups(dl, out);
        addBackups(new File(dl, "From phone"), out);
        Collections.sort(out, (x, y) -> Long.compare(y.lastModified(), x.lastModified()));
        return out;
    }

    private static void addBackups(File dir, List<File> out) {
        File[] fs = dir == null ? null : dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            String n = f.getName();
            if (f.isFile() && n.startsWith("Aether-backup") && n.endsWith(".json") && f.length() < 512 * 1024 && !out.contains(f)) out.add(f);
        }
    }

    void restoreSettings() {
        if (!hasStorage()) { requestStorage(this::restoreSettings); return; }
        final List<File> found = findBackups();
        if (found.isEmpty()) {
            dialog().setTitle("RESTORE BACKUP").setMessage("No backup found.\n\nPlug in the USB drive with " + BACKUP
                    + ", or send the file from your phone: Files → Phone transfer.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        String[] names = new String[found.size()];
        java.text.DateFormat df = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT);
        for (int i = 0; i < names.length; i++) names[i] = found.get(i).getParent() + "  ·  " + df.format(new Date(found.get(i).lastModified()));
        dialog().setTitle("RESTORE WHICH BACKUP?").setItems(names, (d, w) -> applyBackup(found.get(w))).setNegativeButton("Cancel", null).show();
    }

    private void applyBackup(File f) {
        try {
            org.json.JSONObject root = new org.json.JSONObject(readSmall(f));
            if (root.optInt("aether_backup") != 1) throw new IllegalArgumentException();
            org.json.JSONObject p = root.getJSONObject("prefs");
            SharedPreferences.Editor e = prefs.edit();
            java.util.Iterator<String> it = p.keys();
            while (it.hasNext()) {
                String k = it.next();
                if (NOT_BACKED_UP.contains(k)) continue;
                org.json.JSONObject one = p.getJSONObject(k);
                switch (one.optString("t")) {
                    case "b": e.putBoolean(k, one.getBoolean("v")); break;
                    case "i": e.putInt(k, one.getInt("v")); break;
                    case "l": e.putLong(k, one.getLong("v")); break;
                    case "f": e.putFloat(k, (float) one.getDouble("v")); break;
                    default: e.putString(k, one.getString("v"));
                }
            }
            e.putBoolean("onboarded", true).remove("ob_step").commit();
            if (root.has("bookmarks")) writeSmall(new File(getFilesDir(), "bookmarks.txt"), root.getString("bookmarks").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            toast("Your Aether setup is back");
            recreate();
        } catch (Exception ex) {
            toast("That file isn't an Aether backup");
        }
    }

    private static String readSmall(File f) throws java.io.IOException {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[4096];
            int n;
            while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
            return sb.toString();
        }
    }

    private static boolean writeSmall(File f, byte[] data) {
        try {
            File dir = f.getParentFile();
            if (dir != null) dir.mkdirs();
            try (FileOutputStream o = new FileOutputStream(f)) { o.write(data); }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // ================================================================== third-party apps from a link

    void installFromLink() {
        final EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setHint("https://…/app.apk");
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        e.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        dialog().setTitle("INSTALL AN APP FROM A LINK")
                .setMessage("Type the web address of an Android app (APK). Only install apps from makers you trust.")
                .setView(wrap(e))
                .setPositiveButton("Download", (d, w) -> {
                    String u = e.getText().toString().trim();
                    if (u.isEmpty()) return;
                    if (!u.matches("(?i)^https?://.*")) u = "https://" + u;
                    downloadApk(u);
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void downloadApk(final String link) {
        final File dir = new File(getCacheDir(), "update");
        dir.mkdirs();
        final File out = new File(dir, "download.apk");
        final boolean[] cancel = {false};
        final AlertDialog d = dialog().setTitle("DOWNLOADING").setMessage("Connecting…")
                .setNegativeButton("Cancel", (x, w) -> cancel[0] = true).setCancelable(false).create();
        d.show();
        io.execute(() -> {
            String err = null;
            java.net.HttpURLConnection c = null;
            try {
                String u = link;
                for (int hop = 0; ; hop++) {
                    c = (java.net.HttpURLConnection) new java.net.URL(u).openConnection();
                    c.setInstanceFollowRedirects(false);
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(30000);
                    c.setRequestProperty("User-Agent", "AetherOne/4 (Android TV)");
                    int code = c.getResponseCode();
                    String loc = c.getHeaderField("Location");
                    if (code >= 300 && code < 400 && loc != null && hop < 6) { u = new java.net.URL(new java.net.URL(u), loc).toString(); c.disconnect(); continue; }
                    if (code >= 400) throw new java.io.IOException("The server answered " + code);
                    break;
                }
                final long total = c.getContentLength();
                long done = 0, lastUi = 0;
                try (java.io.InputStream in = c.getInputStream(); FileOutputStream o = new FileOutputStream(out)) {
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        if (cancel[0]) throw new java.io.IOException("Cancelled");
                        o.write(buf, 0, n);
                        done += n;
                        if (done > 2048L * 1024 * 1024) throw new java.io.IOException("The file is too large");
                        long now = SystemClock.uptimeMillis();
                        if (now - lastUi > 400) {
                            lastUi = now;
                            final long dn = done;
                            handler.post(() -> d.setMessage(FileOps.size(dn) + (total > 0 ? " of " + FileOps.size(total) : "")));
                        }
                    }
                }
                if (getPackageManager().getPackageArchiveInfo(out.getPath(), 0) == null) throw new java.io.IOException("That link isn't an Android app (APK)");
            } catch (Exception ex) {
                err = ex.getMessage() == null ? "The download failed" : ex.getMessage();
            } finally {
                if (c != null) c.disconnect();
            }
            final String fe = err;
            handler.post(() -> {
                try { d.dismiss(); } catch (Exception ignored) { }
                if (fe == null) installApk(out);
                else { out.delete(); toast(fe); }
            });
        });
    }

    // ================================================================== app icon style

    boolean jarvisIcons() { return !"original".equals(prefs.getString("icons", "jarvis")); }

    void toggleIconStyle() {
        prefs.edit().putString("icons", jarvisIcons() ? "original" : "jarvis").commit();
        icons.evictAll();
        recreate();
    }

    // ================================================================== dialogs

    AlertDialog.Builder dialog() { return new AlertDialog.Builder(this, R.style.AetherDialog); }

    View wrap(View v) {
        FrameLayout f = new FrameLayout(this);
        f.setPadding(dp(22), dp(8), dp(22), 0);
        f.addView(v);
        return f;
    }

    void confirm(String title, String msg, String yes, final Runnable onYes) {
        dialog().setTitle(title).setMessage(msg).setPositiveButton(yes, (d, w) -> onYes.run()).setNegativeButton("Cancel", null).show();
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    void askTyped() {
        final EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setHint("Ask " + brain.name() + " anything…");
        e.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        final AlertDialog d = dialog()
                .setTitle("ASK " + brain.name().toUpperCase(Locale.ROOT))
                .setView(wrap(e))
                .setPositiveButton("Ask", (di, w) -> { String s = e.getText().toString().trim(); if (!s.isEmpty()) onHeard(s); })
                .setNegativeButton("Cancel", null)
                .create();
        e.setOnEditorActionListener((v, id, ev) -> {
            if (ev != null && ev.getAction() != KeyEvent.ACTION_DOWN) return true;
            if (!d.isShowing()) return true;
            String s = e.getText().toString().trim();
            d.dismiss();
            if (!s.isEmpty()) onHeard(s);
            return true;
        });
        d.show();
    }

    void askImage() {
        final EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setHint("Describe the image, e.g. a neon tiger in the rain");
        e.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        dialog().setTitle("CREATE IMAGE").setView(wrap(e))
                .setPositiveButton("Create", (di, w) -> { String s = e.getText().toString().trim(); if (!s.isEmpty()) makeImage(s); })
                .setNegativeButton("Cancel", null).show();
    }

    void pickMode() {
        dialog().setTitle("AI MODE").setSingleChoiceItems(Brain.MODES, brain.mode(), (d, i) -> {
            d.dismiss();
            think.execute(() -> brain.setMode(i));
            respond(Brain.MODES[i] + " mode, " + brain.title() + ".");
        }).show();
    }

    void withPin(final Runnable next) {
        final String pin = prefs.getString("pin", "");
        if (pin.isEmpty()) { next.run(); return; }
        final EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        dialog().setTitle("ENTER PIN").setView(wrap(e))
                .setPositiveButton("OK", (d, w) -> { if (pin.equals(e.getText().toString().trim())) next.run(); else toast("Wrong PIN"); })
                .setNegativeButton("Cancel", null).show();
    }

    /** Jarvis & AI setup (the remote-friendly version; PHONE setup is easier for keys). */
    void showSetup() {
        ScrollView sv = new ScrollView(this);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(24), dp(4), dp(24), dp(8));
        sv.addView(l);

        header(l, "ASSISTANT");
        final EditText title = field(l, "How should I address you?", prefs.getString("title", "sir"), false);
        final EditText name = field(l, "Assistant name (also the wake word)", prefs.getString("name", "Jarvis"), false);
        final Spinner lang = spinner(l, "Voice language", LANG_NAMES, indexOf(LANG_TAGS, prefs.getString("lang", "auto")));

        header(l, "AI");
        final Spinner prov = spinner(l, "AI provider (tip: Settings → Set up from phone makes keys easy)", Ai.NAMES, Ai.index(prefs.getString("ai_provider", "free")));
        final EditText key = field(l, "API key (not needed for Free AI or local AI)", prefs.getString("ai_key", ""), true);
        final EditText model = field(l, "Model (leave empty for the default)", prefs.getString("ai_model", ""), false);
        final EditText base = field(l, "Server address (only for local AI or a custom server)", prefs.getString("ai_base", ""), false);
        final EditText imgKey = field(l, "OpenAI key for images (optional; free images work without it)", prefs.getString("img_key", ""), true);
        prov.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int i, long id) {
                model.setHint("Default: " + Ai.MODELS[i]);
                base.setHint("Default: " + Ai.BASES[i]);
            }
            @Override public void onNothingSelected(AdapterView<?> p) { }
        });

        header(l, "HOME & WEATHER");
        final EditText city = field(l, "Your city (for weather)", prefs.getString("city", ""), false);
        final EditText haUrl = field(l, "Home Assistant address, e.g. http://192.168.1.20:8123", prefs.getString("ha_url", ""), false);
        final EditText haTok = field(l, "Home Assistant long-lived access token", prefs.getString("ha_token", ""), true);

        header(l, "VOICE");
        final CheckBox wake = check(l, "Hands-free: listen for the wake word on the home screen", prefs.getBoolean("wake", false));
        final CheckBox greet = check(l, "Spoken greeting when the TV starts", prefs.getBoolean("greet", true));

        dialog().setTitle("JARVIS & AI").setView(sv)
                .setPositiveButton("Save", (d, w) -> {
                    boolean cityChanged = !city.getText().toString().trim().equalsIgnoreCase(prefs.getString("city", ""));
                    prefs.edit()
                            .putString("title", orDefault(title, "sir"))
                            .putString("name", orDefault(name, "Jarvis"))
                            .putString("lang", LANG_TAGS[lang.getSelectedItemPosition()])
                            .putString("ai_provider", Ai.IDS[prov.getSelectedItemPosition()])
                            .putString("ai_key", key.getText().toString().trim())
                            .putString("ai_model", model.getText().toString().trim())
                            .putString("ai_base", base.getText().toString().trim())
                            .putString("img_key", imgKey.getText().toString().trim())
                            .putString("city", city.getText().toString().trim())
                            .putString("ha_url", haUrl.getText().toString().trim())
                            .putString("ha_token", haTok.getText().toString().trim())
                            .putBoolean("wake", wake.isChecked())
                            .putBoolean("greet", greet.isChecked())
                            .apply();
                    applySettings(cityChanged);
                    respond("Configuration saved, " + brain.title() + ".");
                })
                .setNegativeButton("Cancel", null).show();
    }

    /** Re-applies every setting after Setup or the phone page saved them. */
    void applySettings(boolean cityChanged) {
        think.execute(brain::forget);
        voice.setWakeWord(brain.name());
        voice.setLanguage(prefs.getString("lang", "auto"));
        if (prefs.getBoolean("wake", false) && needMic()) requestMic();
        voice.stopPassive();
        applyWake();
        if (cityChanged) { weather.invalidate(); refreshWeather(); }
        tickPages(Page.TICK_JARVIS | Page.TICK_WEATHER);
    }

    /** Asks Android to make Aether One the TV's Home app (the system shows its own dialog). */
    void askDefaultHome(boolean userAsked) {
        if (isFinishing()) return;
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                android.app.role.RoleManager rm = getSystemService(android.app.role.RoleManager.class);
                if (rm == null || !rm.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME)) throw new IllegalStateException();
                if (rm.isRoleHeld(android.app.role.RoleManager.ROLE_HOME)) {
                    if (userAsked) toast("Aether One is already your Home screen");
                    return;
                }
                startActivityForResult(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME), REQ_HOME);
            } else {
                if (!openIntent(new Intent(Settings.ACTION_HOME_SETTINGS)) && userAsked)
                    toast("Press the HOME button and choose Aether One → Always");
            }
        } catch (Exception e) {
            if (userAsked) toast("This TV doesn't let apps change the Home screen. Use the Google TV HOME fix instead.");
        }
    }

    static final String HOME_ADDON = "com.aether.one.home";
    static final String HOME_ADDON_URL = "https://github.com/famybhatt2610/AetherOne/releases/download/latest/AetherHomeButton.apk";

    /** True when the optional Aether One Home button add-on is switched on. */
    boolean homeServiceOn() {
        try {
            String list = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return list != null && list.contains(HOME_ADDON + "/");
        } catch (Exception e) {
            return false;
        }
    }

    private boolean homeAddonInstalled() {
        try { getPackageManager().getPackageInfo(HOME_ADDON, 0); return true; } catch (Exception e) { return false; }
    }

    /**
     * Google TV always sends the HOME button to its own home screen. Changing that needs
     * Android's accessibility access, which Play Protect blocks for sideloaded apps in some
     * countries (India included), so it lives in a small separate add-on and Aether One
     * itself stays clean.
     */
    void openHomeServiceSettings() {
        if (homeServiceOn()) { toast("The HOME button already opens Aether One"); return; }
        if (homeAddonInstalled()) {
            // Its setup screen also lets Android 15+ start the add-on (never-opened apps stay asleep).
            if (!openIntent(new Intent(Intent.ACTION_MAIN).setClassName(HOME_ADDON, HOME_ADDON + ".SetupActivity"))) {
                toast("Open \u201CAether One Home button\u201D and switch it on");
                openAny(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }
            return;
        }
        String msg = "Google TV always sends the HOME button to Google's own home screen. The small, optional "
                + "\u201CAether One Home button\u201D add-on changes that: it only notices when that screen opens and "
                + "opens Aether One instead. It has no internet access and reads nothing on screen.\n\n"
                + "It needs Android's accessibility access, so it's a separate app: Google Play Protect blocks sideloaded "
                + "apps that ask for accessibility in some countries (India included), and Aether One itself never asks.\n\n"
                + "Where Play Protect blocks it, install it from a computer instead:\n"
                + "adb install AetherHomeButton.apk\n"
                + "adb shell appops set " + HOME_ADDON + " ACCESS_RESTRICTED_SETTINGS allow\n"
                + "then switch it on in Settings \u2192 Accessibility.\n\n"
                + "Without it, Aether One works fully; open it from the apps row, or set it as Home where the TV allows.";
        dialog().setTitle("HOME BUTTON ON GOOGLE TV").setMessage(msg)
                .setPositiveButton("Get the add-on", (d, w) -> downloadApk(HOME_ADDON_URL))
                .setNegativeButton("Not now", null).show();
    }

    // ================================================================== storage permission (file manager)

    boolean hasStorage() {
        if (Build.VERSION.SDK_INT < 23) return true;
        if (Build.VERSION.SDK_INT >= 30) {
            if (Environment.isExternalStorageManager()) return true;
            if (Build.VERSION.SDK_INT >= 33) return checkSelfPermission("android.permission.READ_MEDIA_VIDEO") == PackageManager.PERMISSION_GRANTED;
        }
        return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    void requestStorage(Runnable after) {
        storageCallback = after;
        if (Build.VERSION.SDK_INT < 23) { storageCallback = null; after.run(); return; }
        if (Build.VERSION.SDK_INT >= 30) {
            Intent app = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName()));
            if (openIntent(app) || openIntent(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))) {
                toast("Switch on “Allow access to manage all files”, then press BACK");
                return;
            }
            String[] media = Build.VERSION.SDK_INT >= 33
                    ? new String[]{"android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO", "android.permission.READ_MEDIA_AUDIO"}
                    : new String[]{Manifest.permission.READ_EXTERNAL_STORAGE};
            requestPermissions(media, REQ_STORAGE);
            return;
        }
        requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
    }

    private void storageHelp() {
        dialog().setTitle("FILE ACCESS").setMessage("This TV didn't allow file access.\n\nYou can allow it in Settings → Apps → Aether One → Permissions, "
                + "or once from a computer with:\n\nadb shell appops set --uid com.aether.one MANAGE_EXTERNAL_STORAGE allow")
                .setPositiveButton("App settings", (d, w) -> openAny(SettingsPage.appDetails(getPackageName()))).setNegativeButton("Close", null).show();
    }

    // ================================================================== install APK + self update

    void installApk(File f) {
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            confirm("Allow installing apps?", "To install APK files, allow Aether One to install unknown apps (one time). Then open the APK again.", "Allow",
                    () -> openAny(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))));
            return;
        }
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(FilesProvider.uriFor(this, f), "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        if (!openIntent(i)) toast("This TV can't install APK files from here");
    }

    void checkUpdate(final boolean userAsked) {
        prefs.edit().putLong("update_check", System.currentTimeMillis()).apply();
        if (userAsked) toast("Checking for updates…");
        io.execute(() -> {
            final Updater.Result r = Updater.check(getApplicationContext());
            handler.post(() -> {
                if (r.apk != null) {
                    confirm("Update available", "Aether One " + r.version + " is ready to install. Your settings are kept.", "Install", () -> installApk(r.apk));
                } else if (userAsked) {
                    toast(r.error != null ? r.error : "You have the latest version (" + r.version + ")");
                }
            });
        });
    }

    // ================================================================== onboarding

    private int obStep;

    private void showOnboarding() {
        if (isFinishing()) return;
        int resumeAt = Math.max(0, Math.min(3, prefs.getInt("ob_step", 0)));
        FrameLayout root = (FrameLayout) content.getRootView().findViewById(android.R.id.content);
        if (onboarding == null) {
            onboarding = new FrameLayout(this);
            onboarding.setBackgroundColor(0xF2030509);
            root.addView(onboarding, new FrameLayout.LayoutParams(-1, -1));
        }
        onboarding.setVisibility(View.VISIBLE);
        obStep = resumeAt;
        renderOnboarding();
    }

    private void renderOnboarding() {
        onboarding.removeAllViews();
        LinearLayout box = ui.col();
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        HoloView h = new HoloView(this);
        h.setAccent(ui.accent);
        h.setAnimate(ui.anim);
        box.addView(h, ui.lp(260, 200));
        TextView step = ui.section("Step " + (obStep + 1) + " of 4");
        step.setGravity(Gravity.CENTER);
        box.addView(step);
        String[] titles = {"Welcome to Aether One", "Make Aether One your TV home", "Sign in with Google", "Meet Jarvis"};
        String[] texts = {
                "A futuristic home screen with a hologram AI assistant.\nChoose the language Jarvis should listen in.",
                "So the HOME button always brings you here. On Google TV also switch on the HOME button fix.",
                "Use your existing email or phone number, or create a new account. It's needed for Google Play and YouTube.\nStreaming apps (Netflix, Prime, Hotstar) ask you to sign in inside each app.",
                "Free AI is ready — no sign-in needed. Press TALK or the mic button and ask anything in Hindi, English or Hinglish.\nAdd other AIs (ChatGPT, Gemini, Claude) any time from your phone: Settings → Set up from phone."};
        TextView t = ui.light(titles[obStep], 30, Ui.TEXT);
        t.setGravity(Gravity.CENTER);
        box.addView(t, ui.lpm(-2, -2, 0, 8, 0, 8));
        TextView s = ui.text(texts[obStep], 15, Ui.DIM);
        s.setGravity(Gravity.CENTER);
        s.setLineSpacing(0, 1.25f);
        box.addView(s, ui.lp(680, -2));
        LinearLayout buttons = ui.row();
        buttons.setGravity(Gravity.CENTER);
        View first = null;
        switch (obStep) {
            case 0:
                first = ui.button("English", "language", true, v -> { prefs.edit().putString("lang", "en-IN").apply(); voice.setLanguage("en-IN"); nextStep(); });
                buttons.addView(first);
                buttons.addView(ui.button("हिन्दी Hindi", "language", false, v -> { prefs.edit().putString("lang", "hi-IN").apply(); voice.setLanguage("hi-IN"); nextStep(); }), ui.lpm(-2, -2, 12, 0, 0, 0));
                buttons.addView(ui.button("Auto", null, false, v -> nextStep()), ui.lpm(-2, -2, 12, 0, 0, 0));
                buttons.addView(ui.button("Restore a backup", "download", false, v -> restoreSettings()), ui.lpm(-2, -2, 12, 0, 0, 0));
                break;
            case 1:
                first = ui.button("Set as Home", "home", true, v -> askDefaultHome(true));
                buttons.addView(first);
                buttons.addView(ui.button("Google TV HOME fix", "bolt", false, v -> openHomeServiceSettings()), ui.lpm(-2, -2, 12, 0, 0, 0));
                buttons.addView(ui.button("Next", "forward", false, v -> nextStep()), ui.lpm(-2, -2, 12, 0, 0, 0));
                break;
            case 2:
                first = ui.button("Sign in with Google", "account", true, v -> signInGoogle());
                buttons.addView(first);
                buttons.addView(ui.button("Next", "forward", false, v -> nextStep()), ui.lpm(-2, -2, 12, 0, 0, 0));
                break;
            default:
                first = ui.button("Start", "check", true, v -> finishOnboarding());
                buttons.addView(first);
                buttons.addView(ui.button("Set up from phone", "phone", false, v -> { finishOnboarding(); openPhoneSetup(); }), ui.lpm(-2, -2, 12, 0, 0, 0));
                break;
        }
        box.addView(buttons, ui.lpm(-2, -2, 0, 26, 0, 0));
        TextView skip = ui.button("Skip setup", null, false, v -> finishOnboarding());
        box.addView(skip, ui.lpm(-2, -2, 0, 16, 0, 0));
        onboarding.addView(box, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        final View f = first;
        handler.post(() -> { if (f != null) f.requestFocus(); });
    }

    private void nextStep() {
        obStep++;
        if (obStep > 3) finishOnboarding(); else renderOnboarding();
    }

    private void finishOnboarding() {
        prefs.edit().putBoolean("onboarded", true).remove("ob_step").apply();
        if (onboarding != null) {
            onboarding.setVisibility(View.GONE);
            onboarding.removeAllViews();
        }
        tabs[current].requestFocus();
        speakOnly(brain.greeting());
    }

    // ================================================================== carried, tested code

    void openPhoneSetup() {
        final PhoneSetup ps = new PhoneSetup(new PhoneSetup.Callback() {
            @Override public String page(String action) { return phonePage(action); }
            @Override public void received(final Map<String, String> form) {
                handler.post(() -> applyPhoneForm(form));
            }
        });
        String url = ps.start();
        if (url == null) {
            respond("Please connect the TV to Wi-Fi or Ethernet first, " + brain.title() + ".");
            return;
        }
        phone = ps;
        final Bitmap qr = qrBitmap(url, dp(200));
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setPadding(dp(24), dp(12), dp(24), dp(4));
        l.setGravity(Gravity.CENTER_VERTICAL);
        final ImageView iv = new ImageView(this);
        iv.setImageBitmap(qr);
        l.addView(iv, new LinearLayout.LayoutParams(dp(200), dp(200)));
        TextView t = new TextView(this);
        t.setTextSize(15);
        t.setLineSpacing(0, 1.25f);
        t.setText("1.  Connect your phone to the same Wi-Fi as the TV.\n"
                + "2.  Open the phone camera and scan this code.\n"
                + "3.  Choose your AI, paste the key, add your city, tap SAVE.\n\n"
                + "No QR scanner? Type this into the phone's browser:\n" + url);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
        tl.leftMargin = dp(24);
        l.addView(t, tl);
        phoneDialog = dialog()
                .setTitle("SET UP FROM YOUR PHONE")
                .setView(l)
                .setNegativeButton("Close", null)
                .create();
        phoneDialog.setOnDismissListener(d -> {
            ps.stop();
            if (phone == ps) phone = null;
            phoneDialog = null;
            iv.setImageDrawable(null);
            qr.recycle();
        });
        phoneDialog.show();
    }

    /** QR code as a crisp black-on-white bitmap with a quiet zone. */
    static Bitmap qrBitmap(String text, int px) {
        boolean[][] m = QR.encode(text);
        int n = (m == null ? 21 : m.length) + 8;
        int scale = Math.max(1, px / n), size = n * scale;
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565);
        int[] row = new int[size];
        for (int y = 0; y < size; y++) {
            int my = y / scale - 4;
            for (int x = 0; x < size; x++) {
                int mx = x / scale - 4;
                boolean dark = m != null && my >= 0 && mx >= 0 && my < m.length && mx < m.length && m[my][mx];
                row[x] = dark ? 0xFF000000 : 0xFFFFFFFF;
            }
            b.setPixels(row, 0, size, 0, y, size, 1);
        }
        return b;
    }

    private void applyPhoneForm(Map<String, String> f) {
        if (!"1".equals(f.get("form"))) return;
        boolean cityChanged = !trim(f.get("city")).equalsIgnoreCase(prefs.getString("city", ""));
        SharedPreferences.Editor e = prefs.edit();
        putOrDefault(e, f, "title", "sir");
        putOrDefault(e, f, "name", "Jarvis");
        String lang = trim(f.get("lang"));
        if (indexOfTag(lang) >= 0) e.putString("lang", lang);
        String prov = trim(f.get("ai_provider"));
        for (String id : Ai.IDS) if (id.equals(prov)) e.putString("ai_provider", prov);
        e.putString("ai_model", trim(f.get("ai_model")));
        e.putString("ai_base", trim(f.get("ai_base")));
        e.putString("city", trim(f.get("city")));
        e.putString("ha_url", trim(f.get("ha_url")));
        boolean clear = "on".equals(f.get("clear_keys"));
        for (String k : new String[]{"ai_key", "img_key", "ha_token"}) {
            String v = trim(f.get(k));
            if (clear || !v.isEmpty()) e.putString(k, v); // empty = keep the saved secret
        }
        e.putBoolean("wake", "on".equals(f.get("wake")));
        e.putBoolean("greet", "on".equals(f.get("greet")));
        e.apply();
        if (phoneDialog != null) phoneDialog.dismiss();
        applySettings(cityChanged);
        respond("Settings received from your phone, " + brain.title() + ".");
    }

    private boolean isInstalled(String pkg) {
        try { getPackageManager().getPackageInfo(pkg, 0); return true; } catch (Exception e) { return false; }
    }

    private static void putOrDefault(SharedPreferences.Editor e, Map<String, String> f, String key, String def) {
        String v = trim(f.get(key));
        e.putString(key, v.isEmpty() ? def : v);
    }

    private static String trim(String s) { return s == null ? "" : s.trim(); }

    private static int indexOfTag(String tag) {
        for (int i = 0; i < LANG_TAGS.length; i++) if (LANG_TAGS[i].equals(tag)) return i;
        return -1;
    }

    /** The phone setup page. Saved secrets are never sent back to the phone. */
    private String phonePage(String action) {
        StringBuilder o = new StringBuilder(9000);
        String prov = prefs.getString("ai_provider", "free");
        o.append("<!DOCTYPE html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>")
         .append("<title>Aether One setup</title><style>")
         .append("body{background:#04050b;color:#e8f6ff;font-family:system-ui,sans-serif;margin:0 auto;padding:18px;max-width:560px}")
         .append("h1{font-weight:300;letter-spacing:.2em;color:#00e5ff;font-size:22px}h2{font-size:13px;letter-spacing:.25em;color:#00e5ff;margin-top:28px}")
         .append("label{display:block;font-size:14px;margin:14px 0 6px;color:#a9c7d6}")
         .append("input,select{width:100%;box-sizing:border-box;padding:12px;border-radius:10px;border:1px solid #234;background:#0d1522;color:#fff;font-size:16px}")
         .append("input[type=checkbox]{width:auto;margin-right:10px;transform:scale(1.3)}.cb{display:flex;align-items:center;margin:14px 0}")
         .append(".tip{font-size:13px;color:#7f9aa8;line-height:1.6}a{color:#00e5ff}")
         .append("button{margin:26px 0 40px;width:100%;padding:16px;font-size:18px;border:0;border-radius:12px;background:#00e5ff;color:#04050b;font-weight:600}")
         .append("</style></head><body><h1>AETHER ONE</h1>")
         .append("<p class='tip'>Settings are saved on your TV only. Leave key boxes empty to keep keys that are already saved.</p>")
         .append("<form method='post' action='").append(PhoneSetup.esc(action)).append("'><input type='hidden' name='form' value='1'>");

        o.append("<h2>AI</h2><label>AI provider</label><select name='ai_provider'>");
        for (int i = 0; i < Ai.IDS.length; i++)
            o.append("<option value='").append(Ai.IDS[i]).append("'").append(Ai.IDS[i].equals(prov) ? " selected" : "")
             .append(">").append(PhoneSetup.esc(Ai.NAMES[i])).append("</option>");
        o.append("</select>");
        boolean hasKey = !prefs.getString("ai_key", "").isEmpty();
        o.append("<label>API key</label><input name='ai_key' type='password' autocomplete='off' placeholder='")
         .append(hasKey ? "saved ✓ (leave empty to keep)" : "not needed for Free AI").append("'>")
         .append("<p class='tip'>Where to get a key (sign in there, create a key, copy it, paste above):<br>")
         .append("• Free AI: nothing needed. Optional free key for higher limits: <a href='https://enter.pollinations.ai'>enter.pollinations.ai</a><br>")
         .append("• Google Gemini (free tier): <a href='https://aistudio.google.com/apikey'>aistudio.google.com/apikey</a><br>")
         .append("• Groq (free tier): <a href='https://console.groq.com/keys'>console.groq.com/keys</a><br>")
         .append("• ChatGPT / OpenAI: <a href='https://platform.openai.com/api-keys'>platform.openai.com/api-keys</a><br>")
         .append("• Claude: <a href='https://console.anthropic.com/settings/keys'>console.anthropic.com</a><br>")
         .append("• OpenRouter (hundreds of models): <a href='https://openrouter.ai/keys'>openrouter.ai/keys</a><br>")
         .append("• DeepSeek: <a href='https://platform.deepseek.com/api_keys'>platform.deepseek.com</a></p>");
        o.append("<label>Model (optional; empty = recommended default)</label><input name='ai_model' value='")
         .append(PhoneSetup.esc(prefs.getString("ai_model", ""))).append("'>");
        o.append("<label>Server address (only for local AI, e.g. http://192.168.1.10:11434/v1)</label><input name='ai_base' value='")
         .append(PhoneSetup.esc(prefs.getString("ai_base", ""))).append("'>");
        boolean hasImg = !prefs.getString("img_key", "").isEmpty();
        o.append("<label>OpenAI key for images (optional — free images work without it)</label><input name='img_key' type='password' autocomplete='off' placeholder='")
         .append(hasImg ? "saved ✓" : "optional").append("'>");

        o.append("<h2>YOU</h2><label>How should the assistant address you?</label><input name='title' value='")
         .append(PhoneSetup.esc(prefs.getString("title", "sir"))).append("'>")
         .append("<label>Assistant name (also the wake word)</label><input name='name' value='")
         .append(PhoneSetup.esc(prefs.getString("name", "Jarvis"))).append("'>")
         .append("<label>Voice language</label><select name='lang'>");
        String lang = prefs.getString("lang", "auto");
        for (int i = 0; i < LANG_TAGS.length; i++)
            o.append("<option value='").append(LANG_TAGS[i]).append("'").append(LANG_TAGS[i].equals(lang) ? " selected" : "")
             .append(">").append(LANG_NAMES[i]).append("</option>");
        o.append("</select><label>Your city (for weather)</label><input name='city' value='")
         .append(PhoneSetup.esc(prefs.getString("city", ""))).append("' placeholder='e.g. Mumbai'>");

        o.append("<h2>SMART HOME (optional)</h2><label>Home Assistant address</label><input name='ha_url' value='")
         .append(PhoneSetup.esc(prefs.getString("ha_url", ""))).append("' placeholder='http://192.168.1.20:8123'>");
        boolean hasHa = !prefs.getString("ha_token", "").isEmpty();
        o.append("<label>Home Assistant long-lived token</label><input name='ha_token' type='password' autocomplete='off' placeholder='")
         .append(hasHa ? "saved ✓" : "optional").append("'>");

        o.append("<h2>OPTIONS</h2>")
         .append("<div class='cb'><input type='checkbox' name='wake' id='w'").append(prefs.getBoolean("wake", false) ? " checked" : "")
         .append("><label for='w' style='margin:0'>Hands-free wake word on the home screen</label></div>")
         .append("<div class='cb'><input type='checkbox' name='greet' id='g'").append(prefs.getBoolean("greet", true) ? " checked" : "")
         .append("><label for='g' style='margin:0'>Spoken greeting when the TV starts</label></div>")
         .append("<div class='cb'><input type='checkbox' name='clear_keys' id='c'><label for='c' style='margin:0'>Replace or delete saved keys with exactly what I typed</label></div>")
         .append("<button type='submit'>SAVE TO TV</button></form></body></html>");
        return o.toString();
    }

    private void header(LinearLayout parent, String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(11);
        t.setLetterSpacing(0.3f);
        t.setTextColor(ui.accent);
        t.setPadding(0, dp(18), 0, dp(2));
        parent.addView(t);
    }

    private EditText field(LinearLayout parent, String label, String value, boolean secret) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(12);
        t.setPadding(0, dp(8), 0, 0);
        parent.addView(t);
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setText(value);
        e.setTextSize(15);
        e.setInputType(secret ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        e.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        parent.addView(e, new LinearLayout.LayoutParams(-1, -2));
        return e;
    }

    private Spinner spinner(LinearLayout parent, String label, String[] items, int sel) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(12);
        t.setPadding(0, dp(8), 0, 0);
        parent.addView(t);
        Spinner s = new Spinner(this);
        ArrayAdapter<String> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, items);
        s.setAdapter(a);
        s.setSelection(Math.max(0, sel));
        parent.addView(s, new LinearLayout.LayoutParams(-1, -2));
        return s;
    }

    private CheckBox check(LinearLayout parent, String label, boolean on) {
        CheckBox c = new CheckBox(this);
        c.setText(label);
        c.setChecked(on);
        c.setPadding(dp(4), dp(8), 0, dp(8));
        parent.addView(c);
        return c;
    }

    private static int indexOf(String[] a, String v) {
        for (int i = 0; i < a.length; i++) if (a[i].equals(v)) return i;
        return 0;
    }

    private static String orDefault(EditText e, String def) {
        String s = e.getText().toString().trim();
        return s.isEmpty() ? def : s;
    }


    /** Banner (or icon) pre-rendered at exact tile size. RGB_565 banners use half the memory. */
    private Icon loadIcon(App a) {
        try {
            PackageManager pm = getPackageManager();
            ActivityInfo ai = pm.getActivityInfo(a.cn(), 0);
            float rs = Fit.imageScale(den);
            if (jarvisIcons()) {
                Drawable ic = ai.loadIcon(pm);
                return new Icon(HoloIcon.render(ic, Math.round(AppsPage.TILE_W * rs), Math.round(AppsPage.TILE_H * rs), ui.accent), true);
            }
            Drawable d = null;
            boolean banner = false;
            if (a.tv) { d = ai.loadBanner(pm); banner = d != null; }
            if (d == null) d = ai.loadIcon(pm);
            if (d == null) return null;
            int w, h;
            Bitmap bmp;
            if (banner) {
                w = Math.round(AppsPage.TILE_W * rs); h = Math.round(AppsPage.TILE_H * rs);
                bmp = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
            } else {
                w = h = Math.round(48 * rs);
                bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            }
            Canvas c = new Canvas(bmp);
            if (banner) {
                c.drawColor(0xFF0E1018);
                int iw = d.getIntrinsicWidth(), ih = d.getIntrinsicHeight();
                if (iw <= 0 || ih <= 0) { iw = w; ih = h; }
                float s = Math.max((float) w / iw, (float) h / ih);
                int dw = Math.round(iw * s), dh = Math.round(ih * s);
                int x = (w - dw) / 2, y = (h - dh) / 2;
                d.setBounds(x, y, x + dw, y + dh);
            } else {
                d.setBounds(0, 0, w, h);
            }
            d.draw(c);
            return new Icon(bmp, banner);
        } catch (Throwable t) {
            return null;
        }
    }


    private List<App> queryApps() {
        PackageManager pm = getPackageManager();
        LinkedHashMap<String, App> map = new LinkedHashMap<>();
        collect(pm, Intent.CATEGORY_LEANBACK_LAUNCHER, true, map);
        collect(pm, Intent.CATEGORY_LAUNCHER, false, map);
        List<App> list = new ArrayList<>(map.values());
        final Collator col = Collator.getInstance();
        Collections.sort(list, (x, y) -> col.compare(x.label, y.label));
        return list;
    }

    private void collect(PackageManager pm, String category, boolean tv, Map<String, App> out) {
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(category);
        String self = getPackageName();
        for (ResolveInfo r : pm.queryIntentActivities(i, 0)) {
            String pkg = r.activityInfo.packageName;
            if (pkg.equals(self) || out.containsKey(pkg)) continue;
            CharSequence l = r.loadLabel(pm);
            out.put(pkg, new App(l == null ? pkg : l.toString().trim(), pkg, r.activityInfo.name, tv));
        }
    }

    private static String signature(List<App> list) {
        StringBuilder sb = new StringBuilder();
        for (App a : list) sb.append(a.key()).append('|').append(a.label).append('|').append(a.tv).append('\n');
        return sb.toString();
    }

    private File cacheFile() { return new File(getFilesDir(), "apps.v1"); }

    private List<App> readCache() {
        List<App> out = new ArrayList<>();
        File f = cacheFile();
        if (!f.exists()) return out;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] p = line.split("\t");
                if (p.length == 4) out.add(new App(p[0], p[1], p[2], "1".equals(p[3])));
            }
        } catch (Exception ignored) { out.clear(); }
        return out;
    }

    private void writeCache(List<App> list) {
        try (Writer w = new OutputStreamWriter(new FileOutputStream(cacheFile()), StandardCharsets.UTF_8)) {
            for (App a : list) {
                w.write(a.label.replace('\t', ' ').replace('\n', ' '));
                w.write('\t'); w.write(a.pkg);
                w.write('\t'); w.write(a.cls);
                w.write('\t'); w.write(a.tv ? "1" : "0");
                w.write('\n');
            }
        } catch (Exception ignored) { }
    }

    private void loadSets() {
        for (String s : prefs.getString("pins", "").split("\n")) if (!s.isEmpty()) pins.add(s);
        for (String s : prefs.getString("hidden", "").split("\n")) if (!s.isEmpty()) hidden.add(s);
        for (String s : prefs.getString("uses", "").split("\n")) {
            int i = s.lastIndexOf('=');
            if (i > 0) try { uses.put(s.substring(0, i), Integer.parseInt(s.substring(i + 1))); } catch (NumberFormatException ignored) { }
        }
    }

    void saveSets() {
        StringBuilder u = new StringBuilder();
        for (Map.Entry<String, Integer> e : uses.entrySet()) u.append(e.getKey()).append('=').append(e.getValue()).append('\n');
        prefs.edit()
                .putString("pins", TextUtils.join("\n", pins))
                .putString("hidden", TextUtils.join("\n", hidden))
                .putString("uses", u.toString())
                .apply();
    }

    private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            Uri data = i.getData();
            if (data != null) {
                String prefix = data.getSchemeSpecificPart() + "/";
                for (String k : new ArrayList<>(icons.snapshot().keySet())) if (k.startsWith(prefix)) icons.remove(k);
            }
            refreshApps(true);
        }
    };

    private void registerPackageReceiver() {
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addAction(Intent.ACTION_PACKAGE_REPLACED);
        f.addDataScheme("package");
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(pkgReceiver, f, Context.RECEIVER_EXPORTED);
        else registerReceiver(pkgReceiver, f);
    }


}
