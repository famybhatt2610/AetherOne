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
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Debug;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.util.LruCache;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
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
 * Aether One: holographic home screen + multi-AI voice assistant for Android TV,
 * built for very low memory.
 *
 * Memory design:
 *  - GridView recycles tiles: only on-screen tiles hold icon bitmaps.
 *  - Icons pre-scaled to tile size; banners RGB_565; LRU cache capped (<= 3 MB).
 *  - Voice / TTS created lazily, released after 10 min away from home.
 *  - Leaving the home screen (onTrimMemory UI_HIDDEN) drops every bitmap.
 *  - No full-screen animation: the HUD only animates while the assistant is active.
 *  - The app shows its own live RAM use (PSS) so you can verify it.
 */
public class MainActivity extends Activity implements VoiceIO.Listener, Brain.Host {

    private static final int ACCENT = 0xFF00E5FF, AMBER = 0xFFFFB300, RED = 0xFFFF4D5E;
    private static final int TEXT = 0xFFE8F6FF, DIM = 0x99E8F6FF, FAINT = 0x66E8F6FF;
    private static final int CARD = 0x1AFFFFFF, CARD_ON = 0x30FFFFFF, STROKE = 0x22FFFFFF;
    private static final int TILE_W = 150, TILE_H = 84;
    private static final int REQ_MIC = 7, REQ_SPEECH = 42, REQ_HOME = 43;
    private static final long AMBIENT_MS = 5 * 60_000L, RELEASE_VOICE_MS = 10 * 60_000L;
    private static final String[] LANG_TAGS = {"auto", "en-IN", "en-GB", "hi-IN"};
    private static final String[] LANG_NAMES = {"Auto (TV language)", "English (India)", "English (UK)", "Hindi"};

    static final class Icon {
        final Bitmap bmp; final boolean banner;
        Icon(Bitmap bmp, boolean banner) { this.bmp = bmp; this.banner = banner; }
    }

    static final class Holder {
        ImageView image; TextView label; GradientDrawable bg, ring; App app; boolean lit;
    }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ExecutorService think = Executors.newSingleThreadExecutor();
    private final List<App> apps = new ArrayList<>();
    private final List<App> shown = new ArrayList<>();
    private volatile List<App> appsSnap = Collections.emptyList();
    private final LinkedHashSet<String> pins = new LinkedHashSet<>();
    private final Set<String> hidden = new HashSet<>();
    private final Map<String, Integer> uses = new HashMap<>();
    private final List<Runnable> timers = new ArrayList<>();
    private LruCache<String, Icon> icons;

    private SharedPreferences prefs;
    private float den;
    private boolean resumed, pendingTalk, listenAfterSpeak, released, animations, firstFocus = true;
    private long readyMs = -1;
    private volatile int appRamMb = -1;
    private float memUsed = -1;

    private VoiceIO voice;
    private Brain brain;
    private Ai ai;
    private SmartHome home;
    private Weather weather;

    private HudView hud;
    private GridView grid;
    private Tiles adapter;
    private TextView info, youText, replyText, footer, talkChip, modeChip, ambientClock, ambientInfo;
    private EditText search;
    private FrameLayout ambient;
    private PhoneSetup phone;
    private AlertDialog phoneDialog;
    /** Increases whenever the user cancels, so late AI answers are ignored. */
    private int requestSeq;

    // ================================================================== lifecycle

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        final long createdAt = SystemClock.uptimeMillis();
        den = getResources().getDisplayMetrics().density;
        prefs = getSharedPreferences("aether", MODE_PRIVATE);
        animations = prefs.getBoolean("anim", true);
        loadSets();

        int kb = (int) Math.min(3072, Runtime.getRuntime().maxMemory() / 1024 / 16);
        icons = new LruCache<String, Icon>(kb) {
            @Override protected int sizeOf(String k, Icon v) { return Math.max(1, v.bmp.getByteCount() / 1024); }
        };

        ai = new Ai(prefs);
        home = new SmartHome(prefs);
        weather = new Weather(prefs);
        brain = new Brain(this, prefs, home, ai);
        voice = new VoiceIO(this, this);
        voice.setWakeWord(brain.name());
        voice.setLanguage(prefs.getString("lang", "auto"));

        setContentView(buildUi());
        hud.setName(brain.name());
        hud.setAnimate(animations);

        List<App> cached = readCache();
        if (!cached.isEmpty()) setApps(cached);
        refreshApps(false);
        registerPackageReceiver();

        if (animations) hud.boot();
        getWindow().getDecorView().post(new Runnable() {
            @Override public void run() {
                long now = SystemClock.uptimeMillis();
                // Count from process start on a cold start; if the process was already alive
                // (e.g. started by the HOME-button service), count from this screen's creation.
                long fromProcess = Build.VERSION.SDK_INT >= 24 ? now - android.os.Process.getStartUptimeMillis() : -1;
                readyMs = fromProcess > 0 && fromProcess < 5000 ? fromProcess : now - createdAt;
                updateFooter();
            }
        });
        // Greet once per TV boot (Android may recreate the app after memory trimming).
        long bootId = (System.currentTimeMillis() - SystemClock.elapsedRealtime()) / 60_000L;
        boolean firstRun = !prefs.contains("boot_id");
        if (Math.abs(prefs.getLong("boot_id", -10) - bootId) > 1) {
            prefs.edit().putLong("boot_id", bootId).apply();
            if (prefs.getBoolean("greet", true)) {
                ui.postDelayed(new Runnable() {
                    @Override public void run() { if (hud.getState() == HudView.IDLE) respond(brain.greeting()); }
                }, 1700);
            }
        }
        if (firstRun) {
            ui.postDelayed(new Runnable() { @Override public void run() { askDefaultHome(false); } }, 5000);
            if (isInstalled("com.google.android.apps.tv.launcherx") || isInstalled("com.google.android.tvlauncher")) {
                ui.postDelayed(new Runnable() {
                    @Override public void run() {
                        if (!homeServiceOn() && hud.getState() == HudView.IDLE)
                            showReply("Tip: so the remote's HOME button opens Aether One, go to SETUP and tick \"Google TV fix\".", false);
                    }
                }, 20000);
            }
            replyText.setText("Welcome! Free AI is ready — press TALK or ASK. Press PHONE to set up comfortably from your phone.");
        }
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        ui.removeCallbacks(releaseVoice);
        hud.setRunning(true);
        if (released) { released = false; adapter.notifyDataSetChanged(); }
        ui.removeCallbacks(tick);
        tick.run();
        ui.removeCallbacks(statsTick);
        statsTick.run();
        if (weather.configured() && weather.stale()) refreshWeather();
        applyWake();
        bumpAmbient();
    }

    @Override protected void onPause() {
        resumed = false;
        voice.stopPassive();
        if (voice.isActive()) voice.cancel();
        hud.setRunning(false);
        ui.removeCallbacks(tick);
        ui.removeCallbacks(statsTick);
        ui.removeCallbacks(showAmbient);
        ui.postDelayed(releaseVoice, RELEASE_VOICE_MS);
        super.onPause();
    }

    /** Leaving the home screen: give memory back to the app you are watching. */
    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            icons.evictAll();
            for (int i = 0; i < grid.getChildCount(); i++) {
                Object tag = grid.getChildAt(i).getTag();
                if (tag instanceof Holder) { ((Holder) tag).image.setImageDrawable(null); ((Holder) tag).app = null; }
            }
            released = true;
            // Return the freed image memory to the system right away (UI is hidden, so no jank).
            ui.postDelayed(new Runnable() { @Override public void run() { if (!resumed) { System.gc(); System.runFinalization(); } } }, 400);
        }
        if (level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE) voice.release();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        hideAmbient();
        goHome();
    }

    @Override public void onBackPressed() {
        if (ambient.getVisibility() == View.VISIBLE) { hideAmbient(); return; }
        if (hud.getState() != HudView.IDLE) { requestSeq++; voice.cancel(); voice.stopSpeaking(); setIdle(); showReply("Cancelled.", false); return; }
        if (search.getText().length() > 0) search.setText("");
        else goHome();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        bumpAmbient();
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
        return super.onKeyDown(code, e);
    }

    @Override public boolean onKeyUp(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_MENU && grid.hasFocus()) {
            int pos = grid.getSelectedItemPosition();
            if (pos >= 0 && pos < shown.size()) { options(shown.get(pos)); return true; }
        }
        return super.onKeyUp(code, e);
    }

    @Override protected void onDestroy() {
        try { unregisterReceiver(pkgReceiver); } catch (Exception ignored) { }
        if (phone != null) phone.stop();
        ui.removeCallbacksAndMessages(null);   // timers, ticks, pending UI work
        timers.clear();
        voice.release();
        io.shutdownNow();
        think.shutdownNow();
        super.onDestroy();
    }

    private final Runnable releaseVoice = new Runnable() {
        @Override public void run() { if (!resumed) voice.release(); }
    };

    // ================================================================== voice flow

    private void startTalk() {
        if (needMic()) { pendingTalk = true; requestMic(); return; }
        hideAmbient();
        voice.stopSpeaking();
        listenAfterSpeak = false;
        if (voice.canListen()) {
            hud.setState(HudView.LISTENING);
            youText.setText("Listening…");
            voice.listen();
        } else {
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to " + brain.name());
            String lang = prefs.getString("lang", "auto");
            if (!"auto".equals(lang)) i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
            try { startActivityForResult(i, REQ_SPEECH); }
            catch (Exception ex) { showReply("This TV has no speech recognition. Use ASK to type, or install the Google app.", true); }
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_SPEECH && res == RESULT_OK && data != null) {
            ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (r != null && !r.isEmpty()) onHeard(r.get(0));
        }
    }

    @Override public void onListening() { hud.setState(HudView.LISTENING); }
    @Override public void onLevel(float db) { hud.setLevel(db); }
    @Override public void onPartial(String text) { youText.setText("“" + text + "”"); }

    @Override public void onHeard(final String text) {
        youText.setText("“" + text + "”");
        hud.setState(HudView.THINKING);
        replyText.setTextColor(AMBER);
        replyText.setText("Processing…");
        final int seq = ++requestSeq;
        think.execute(new Runnable() {
            @Override public void run() {
                final Brain.Reply r = brain.handle(text);
                ui.post(new Runnable() {
                    @Override public void run() {
                        if (seq != requestSeq || isFinishing()) return;
                        respond(r.text);
                        if (r.image != null) makeImage(r.image);
                    }
                });
            }
        });
    }

    @Override public void onWake(String rest) {
        hideAmbient();
        if (rest.isEmpty()) { listenAfterSpeak = true; youText.setText(""); respond("Yes, " + brain.title() + "?"); }
        else onHeard(rest);
    }

    @Override public void onNothing() { youText.setText("Didn't catch that."); setIdle(); }

    @Override public void onSpoken() {
        if (listenAfterSpeak && resumed) {
            listenAfterSpeak = false;
            hud.setState(HudView.LISTENING);
            youText.setText("Listening…");
            voice.listen();
            return;
        }
        if (hud.getState() == HudView.SPEAKING) setIdle();
    }

    private void respond(String reply) {
        if (reply == null || reply.isEmpty()) { setIdle(); return; }
        showReply(reply, false);
        hud.setState(HudView.SPEAKING);
        voice.speak(reply);
    }

    private void showReply(String s, boolean error) {
        replyText.setTextColor(error ? RED : TEXT);
        replyText.setText(s);
        if (animations) { replyText.setAlpha(0f); replyText.animate().alpha(1f).setDuration(200).start(); }
    }

    private void setIdle() { hud.setState(HudView.IDLE); applyWake(); }

    private void applyWake() {
        boolean want = prefs.getBoolean("wake", false) && resumed && !needMic() && voice.canListen()
                && hud.getState() == HudView.IDLE;
        if (want) voice.listenPassive(); else if (!voice.isActive()) voice.stopPassive();
    }

    private boolean needMic() {
        return Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED;
    }

    private void requestMic() {
        if (Build.VERSION.SDK_INT >= 23) requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
    }

    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        if (req != REQ_MIC) return;
        boolean ok = res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED;
        if (ok && pendingTalk) startTalk();
        else if (!ok) showReply("Microphone permission is needed for voice. You can still type with ASK.", true);
        pendingTalk = false;
        applyWake();
    }

    // ================================================================== AI image

    private void makeImage(final String prompt) {
        hud.setState(HudView.THINKING);
        replyText.setTextColor(AMBER);
        replyText.setText("Creating image… (about 10–30 seconds)");
        final int max = (int) (getResources().getDisplayMetrics().heightPixels * 0.75f);
        final int seq = requestSeq;
        think.execute(new Runnable() {
            @Override public void run() {
                try {
                    final Bitmap b = ai.image(prompt, max);
                    ui.post(new Runnable() {
                        @Override public void run() {
                            if (seq != requestSeq || isFinishing() || (Build.VERSION.SDK_INT >= 17 && isDestroyed())) { b.recycle(); return; }
                            showImage(b, prompt);
                        }
                    });
                } catch (final Ai.AiException e) {
                    ui.post(new Runnable() { @Override public void run() { if (seq == requestSeq) respond(e.getMessage()); } });
                }
            }
        });
    }

    private void showImage(final Bitmap b, String prompt) {
        setIdle();
        showReply("Here is your image.", false);
        final ImageView iv = new ImageView(this);
        iv.setImageBitmap(b);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        AlertDialog d = new AlertDialog.Builder(this, R.style.AetherDialog)
                .setTitle(prompt.length() > 60 ? prompt.substring(0, 60) + "…" : prompt)
                .setView(iv)
                .setPositiveButton("Close", null)
                .create();
        d.setOnDismissListener(di -> { iv.setImageDrawable(null); b.recycle(); });
        d.show();
    }

    // ================================================================== Brain.Host

    @Override public List<App> apps() { return appsSnap; }

    @Override public void launch(final App a) {
        ui.post(new Runnable() { @Override public void run() { launchApp(a, hud); } });
    }

    @Override public void open(final Intent i) {
        ui.post(new Runnable() { @Override public void run() { openIntent(i); } });
    }

    @Override public Context context() { return getApplicationContext(); }

    @Override public String statusReport() {
        StringBuilder sb = new StringBuilder("All systems nominal. ");
        if (appRamMb > 0) sb.append("I'm using ").append(appRamMb).append(" megabytes of memory. ");
        if (memUsed >= 0) sb.append("TV memory is ").append(Math.round(memUsed * 100)).append(" percent used. ");
        sb.append("Network: ").append(netName().toLowerCase(Locale.ROOT)).append(". ");
        sb.append(ai.ready() ? "AI core online with " + ai.spokenName() + ". " : "AI core offline. ");
        sb.append(brain.homeSummary());
        return sb.toString();
    }

    @Override public String weatherReport() {
        if (!weather.configured()) return "Add your city in Setup and I'll tell you the weather.";
        if (weather.report.isEmpty() || weather.stale()) weather.refresh();
        String r = weather.report;
        return r.isEmpty() ? "The weather service isn't responding right now." : r;
    }

    @Override public void schedule(final long ms, final String what) {
        ui.post(new Runnable() {
            @Override public void run() {
                final Runnable[] holder = new Runnable[1];
                holder[0] = new Runnable() {
                    @Override public void run() {
                        timers.remove(holder[0]);
                        String msg = what.isEmpty() ? "Time's up, " + brain.title() + "." : "Reminder, " + brain.title() + ": " + what + ".";
                        Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show();
                        if (resumed) showReply(msg, false);
                        voice.speak(msg);
                        updateFooter();
                    }
                };
                timers.add(holder[0]);
                ui.postDelayed(holder[0], ms);
                updateFooter();
            }
        });
    }

    @Override public int cancelTimers() {
        final int n = timers.size();
        ui.post(new Runnable() {
            @Override public void run() {
                for (Runnable r : timers) ui.removeCallbacks(r);
                timers.clear();
                updateFooter();
            }
        });
        return n;
    }

    @Override public void modeChanged(final int mode) {
        ui.post(new Runnable() {
            @Override public void run() { modeChip.setText(("Mode: " + Brain.MODES[mode]).toUpperCase(Locale.ROOT)); }
        });
    }

    @Override public void ambient() { ui.post(showAmbient); }

    // ================================================================== UI

    private View buildUi() {
        FrameLayout root = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF0A1626, 0xFF04050B, 0xFF0B0716});
        root.setBackground(bg);

        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.VERTICAL);
        main.setPadding(dp(48), dp(22), dp(48), dp(14));
        noClip(main);
        root.addView(main, new FrameLayout.LayoutParams(-1, -1));

        // ---- top: HUD + assistant panel
        LinearLayout top = new LinearLayout(this);
        noClip(top);
        hud = new HudView(this);
        top.addView(hud, new LinearLayout.LayoutParams(dp(196), dp(196)));

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        noClip(right);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, -2, 1f);
        rlp.leftMargin = dp(26);
        top.addView(right, rlp);

        HorizontalScrollView chipScroll = new HorizontalScrollView(this);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setClipToPadding(false);
        chipScroll.setPadding(0, dp(4), 0, dp(4));
        LinearLayout chips = new LinearLayout(this);
        noClip(chips);
        chipScroll.addView(chips);
        talkChip = chip("●  Talk", true, v -> startTalk());
        chips.addView(talkChip);
        chips.addView(chip("Ask", false, v -> askTyped()));
        chips.addView(chip("Image", false, v -> askImage()));
        modeChip = chip("Mode: " + Brain.MODES[brain.mode()], false, v -> pickMode());
        chips.addView(modeChip);
        chips.addView(chip("Phone", false, v -> withPin(this::openPhoneSetup)));
        chips.addView(chip("Setup", false, v -> withPin(this::showSetup)));
        chips.addView(chip("Wi-Fi", false, v -> openIntent(new Intent(Settings.ACTION_WIFI_SETTINGS))));
        chips.addView(chip("Settings", false, v -> openIntent(new Intent(Settings.ACTION_SETTINGS))));
        right.addView(chipScroll);

        info = text(12, DIM);
        info.setTypeface(Typeface.MONOSPACE);
        info.setSingleLine(true);
        info.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(-1, -2);
        il.topMargin = dp(10);
        right.addView(info, il);

        youText = text(14, FAINT);
        youText.setTypeface(Typeface.create("sans-serif-light", Typeface.ITALIC));
        youText.setSingleLine(true);
        youText.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams yl = new LinearLayout.LayoutParams(-1, -2);
        yl.topMargin = dp(12);
        right.addView(youText, yl);

        replyText = text(18, TEXT);
        replyText.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        replyText.setMaxLines(4);
        replyText.setEllipsize(TextUtils.TruncateAt.END);
        replyText.setText("Press TALK or the remote's mic button. Hindi, English or Hinglish.");
        right.addView(replyText, new LinearLayout.LayoutParams(-1, -2));
        main.addView(top);

        // ---- search
        search = new EditText(this);
        search.setSingleLine(true);
        search.setHint("Search apps");
        search.setHintTextColor(FAINT);
        search.setTextColor(TEXT);
        search.setTextSize(14);
        search.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setPadding(dp(20), dp(9), dp(20), dp(9));
        final GradientDrawable sbg = pill(0x12FFFFFF, STROKE);
        search.setBackground(sbg);
        search.setOnFocusChangeListener((v, has) -> sbg.setStroke(dp(has ? 2 : 1), has ? ACCENT : STROKE));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { rebuildShown(); }
        });
        search.setOnEditorActionListener((v, id, e) -> {
            if (!shown.isEmpty()) { launchApp(shown.get(0), search); return true; }
            return false;
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(380), -2);
        slp.topMargin = dp(8);
        main.addView(search, slp);

        // ---- app grid (recycling)
        grid = new GridView(this);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(dp(TILE_W));
        grid.setStretchMode(GridView.STRETCH_SPACING_UNIFORM);
        grid.setHorizontalSpacing(dp(14));
        grid.setVerticalSpacing(dp(16));
        grid.setPadding(dp(12), dp(16), dp(12), dp(16));
        grid.setClipToPadding(false);
        grid.setClipChildren(false);
        grid.setSelector(new ColorDrawable(0));
        grid.setVerticalScrollBarEnabled(false);
        grid.setOverScrollMode(View.OVER_SCROLL_NEVER);
        adapter = new Tiles();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((p, v, pos, id) -> launchApp(shown.get(pos), v));
        grid.setOnItemLongClickListener((p, v, pos, id) -> { options(shown.get(pos)); return true; });
        grid.setOnKeyListener((v, code, e) -> {
            if (code == KeyEvent.KEYCODE_MENU && e.getAction() == KeyEvent.ACTION_UP) {
                int pos = grid.getSelectedItemPosition();
                if (pos >= 0 && pos < shown.size()) { options(shown.get(pos)); return true; }
            }
            grid.post(highlightRefresher);   // keep the focus ring on the real selection
            return false;
        });
        grid.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) { refreshHighlight(); }
            @Override public void onNothingSelected(AdapterView<?> p) { refreshHighlight(); }
        });
        grid.setOnFocusChangeListener((v, has) -> refreshHighlight());
        grid.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView view, int state) { refreshHighlight(); }
            @Override public void onScroll(AbsListView view, int first, int visible, int total) { }
        });
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-1, 0, 1f);
        glp.topMargin = dp(2);
        main.addView(grid, glp);

        footer = text(10, FAINT);
        footer.setLetterSpacing(0.12f);
        footer.setSingleLine(true);
        main.addView(footer);

        // ---- ambient screensaver overlay
        ambient = new FrameLayout(this);
        ambient.setBackgroundColor(0xF5000000);
        ambient.setVisibility(View.GONE);
        LinearLayout ab = new LinearLayout(this);
        ab.setOrientation(LinearLayout.VERTICAL);
        ab.setGravity(Gravity.CENTER_HORIZONTAL);
        ambientClock = text(110, 0xCCE8F6FF);
        ambientClock.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        ambientInfo = text(16, 0x8800E5FF);
        ambientInfo.setLetterSpacing(0.25f);
        ab.addView(ambientClock);
        ab.addView(ambientInfo);
        ambient.addView(ab, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        root.addView(ambient, new FrameLayout.LayoutParams(-1, -1));
        return root;
    }

    private final class Tiles extends BaseAdapter {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int pos, View convert, ViewGroup parent) {
            Holder h;
            View v = convert;
            if (v == null) {
                LinearLayout t = new LinearLayout(MainActivity.this);
                t.setOrientation(LinearLayout.VERTICAL);
                t.setLayoutParams(new AbsListView.LayoutParams(dp(TILE_W), -2));
                FrameLayout card = new FrameLayout(MainActivity.this);
                h = new Holder();
                h.bg = new GradientDrawable();
                h.bg.setCornerRadius(dp(12));
                card.setBackground(h.bg);
                h.ring = new GradientDrawable();          // drawn ON TOP of the banner
                h.ring.setCornerRadius(dp(12));
                h.ring.setColor(0);
                card.setForeground(h.ring);
                card.setClipToOutline(true);
                h.image = new ImageView(MainActivity.this);
                card.addView(h.image, new FrameLayout.LayoutParams(-1, -1));
                t.addView(card, new LinearLayout.LayoutParams(dp(TILE_W), dp(TILE_H)));
                h.label = text(12, DIM);
                h.label.setSingleLine(true);
                h.label.setEllipsize(TextUtils.TruncateAt.END);
                h.label.setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(TILE_W), -2);
                lp.topMargin = dp(6);
                t.addView(h.label, lp);
                t.setTag(h);
                v = t;
            } else {
                h = (Holder) v.getTag();
            }
            App a = shown.get(pos);
            boolean pinned = pins.contains(a.key());
            h.label.setText(pinned ? "★ " + a.label : a.label);
            boolean sel = grid.hasFocus() && pos == grid.getSelectedItemPosition();
            h.lit = sel;
            styleTile(v, h, sel, false);
            if (h.app != a) { h.app = a; bindIcon(a, h); }
            return v;
        }
    }

    private final Runnable highlightRefresher = new Runnable() {
        @Override public void run() { refreshHighlight(); }
    };

    /** Lights exactly the tile the grid really has selected (and only while the grid has focus). */
    private void refreshHighlight() {
        int sel = grid.hasFocus() ? grid.getSelectedItemPosition() : -1;
        int first = grid.getFirstVisiblePosition();
        for (int i = 0; i < grid.getChildCount(); i++) {
            View c = grid.getChildAt(i);
            Object t = c.getTag();
            if (!(t instanceof Holder)) continue;
            Holder h = (Holder) t;
            boolean on = first + i == sel;
            if (h.lit != on) { h.lit = on; styleTile(c, h, on, animations); }
        }
    }

    private void styleTile(View v, Holder h, boolean on, boolean animate) {
        h.bg.setColor(on ? CARD_ON : CARD);
        h.ring.setStroke(dp(on ? 3 : 1), on ? ACCENT : STROKE);
        h.label.setTextColor(on ? TEXT : DIM);
        float s = on ? 1.08f : 1f;
        if (animate) v.animate().scaleX(s).scaleY(s).setDuration(110).start();
        else { v.animate().cancel(); v.setScaleX(s); v.setScaleY(s); }
    }

    private TextView chip(String label, boolean primary, View.OnClickListener click) {
        final TextView c = text(12, primary ? TEXT : DIM);
        c.setText(label.toUpperCase(Locale.ROOT));
        c.setLetterSpacing(0.18f);
        c.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        c.setPadding(dp(16), dp(9), dp(16), dp(9));
        c.setFocusable(true);
        c.setClickable(true);
        final int rest = primary ? 0x2200E5FF : 0x12FFFFFF;
        final int restStroke = primary ? 0x8800E5FF : STROKE;
        final GradientDrawable bg = pill(rest, restStroke);
        c.setBackground(bg);
        c.setOnClickListener(click);
        c.setOnFocusChangeListener((v, has) -> {
            bg.setColor(has ? 0x3300E5FF : rest);
            bg.setStroke(dp(has ? 2 : 1), has ? ACCENT : restStroke);
            c.setTextColor(has || primary ? TEXT : DIM);
            float s = has ? 1.06f : 1f;
            if (animations) v.animate().scaleX(s).scaleY(s).setDuration(110).start(); else { v.setScaleX(s); v.setScaleY(s); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = dp(9);
        c.setLayoutParams(lp);
        return c;
    }

    // ================================================================== dialogs

    private void askTyped() {
        final EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setHint("Ask " + brain.name() + " anything…");
        e.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        final AlertDialog d = new AlertDialog.Builder(this, R.style.AetherDialog)
                .setTitle("ASK " + brain.name().toUpperCase(Locale.ROOT))
                .setView(wrap(e))
                .setPositiveButton("Ask", (di, w) -> { String s = e.getText().toString().trim(); if (!s.isEmpty()) onHeard(s); })
                .setNegativeButton("Cancel", null)
                .create();
        e.setOnEditorActionListener((v, id, ev) -> {
            String s = e.getText().toString().trim();
            d.dismiss();
            if (!s.isEmpty()) onHeard(s);
            return true;
        });
        d.show();
    }

    private void askImage() {
        if (!ai.imageReady()) { respond("Image creation needs an OpenAI key, " + brain.title() + ". Add it in Setup."); return; }
        final EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setHint("Describe the image, e.g. a neon tiger in the rain");
        e.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        new AlertDialog.Builder(this, R.style.AetherDialog)
                .setTitle("CREATE IMAGE")
                .setView(wrap(e))
                .setPositiveButton("Create", (di, w) -> {
                    String s = e.getText().toString().trim();
                    if (!s.isEmpty()) { youText.setText("“" + s + "”"); makeImage(s); }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void pickMode() {
        new AlertDialog.Builder(this, R.style.AetherDialog)
                .setTitle("AI MODE")
                .setSingleChoiceItems(Brain.MODES, brain.mode(), (d, i) -> {
                    d.dismiss();
                    think.execute(() -> brain.setMode(i));
                    respond(Brain.MODES[i] + " mode, " + brain.title() + ".");
                })
                .show();
    }

    private View wrap(View v) {
        FrameLayout f = new FrameLayout(this);
        f.setPadding(dp(22), dp(8), dp(22), 0);
        f.addView(v);
        return f;
    }

    private void withPin(final Runnable next) {
        final String pin = prefs.getString("pin", "");
        if (pin.isEmpty()) { next.run(); return; }
        final EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        new AlertDialog.Builder(this, R.style.AetherDialog)
                .setTitle("ENTER PIN")
                .setView(wrap(e))
                .setPositiveButton("OK", (d, w) -> {
                    if (pin.equals(e.getText().toString().trim())) next.run(); else toast("Wrong PIN");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showSetup() {
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(24), dp(4), dp(24), dp(8));
        sv.addView(l);

        header(l, "ASSISTANT");
        final EditText title = field(l, "How should I address you?", prefs.getString("title", "sir"), false);
        final EditText name = field(l, "Assistant name (also the wake word)", prefs.getString("name", "Jarvis"), false);
        final Spinner lang = spinner(l, "Voice language", LANG_NAMES, indexOf(LANG_TAGS, prefs.getString("lang", "auto")));

        header(l, "AI");
        final Spinner prov = spinner(l, "AI provider (tip: the PHONE button makes keys easy to paste)", Ai.NAMES, Ai.index(prefs.getString("ai_provider", "free")));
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

        header(l, "SCREEN");
        final CheckBox wake = check(l, "Hands-free: listen for the wake word on the home screen", prefs.getBoolean("wake", false));
        final CheckBox greet = check(l, "Spoken greeting when the TV starts", prefs.getBoolean("greet", true));
        final CheckBox anim = check(l, "Animations (turn off for the lightest, fastest mode)", prefs.getBoolean("anim", true));
        final CheckBox most = check(l, "Sort apps by most used", prefs.getBoolean("most_used", false));
        final CheckBox saver = check(l, "Clock screensaver after 5 minutes idle", prefs.getBoolean("saver", true));
        final CheckBox unhide = check(l, "Show all hidden apps again (" + hidden.size() + " hidden)", false);
        final CheckBox makeHome = check(l, "Make Aether One the TV's Home screen (asks Android)", false);
        final CheckBox homeBtn = check(l, "Google TV fix: HOME button always opens Aether One" + (homeServiceOn() ? " (on)" : " (needs one-time permission)"), homeServiceOn() && prefs.getBoolean("home_override", true));
        final EditText pin = field(l, "PIN to lock Setup (empty = no lock)", prefs.getString("pin", ""), true);
        pin.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);

        new AlertDialog.Builder(this, R.style.AetherDialog)
                .setTitle("SETUP")
                .setView(sv)
                .setPositiveButton("Save", (d, w) -> {
                    boolean cityChanged = !city.getText().toString().trim().equalsIgnoreCase(prefs.getString("city", ""));
                    String newProv = Ai.IDS[prov.getSelectedItemPosition()];
                    prefs.edit()
                            .putString("title", orDefault(title, "sir"))
                            .putString("name", orDefault(name, "Jarvis"))
                            .putString("lang", LANG_TAGS[lang.getSelectedItemPosition()])
                            .putString("ai_provider", newProv)
                            .putString("ai_key", key.getText().toString().trim())
                            .putString("ai_model", model.getText().toString().trim())
                            .putString("ai_base", base.getText().toString().trim())
                            .putString("img_key", imgKey.getText().toString().trim())
                            .putString("city", city.getText().toString().trim())
                            .putString("ha_url", haUrl.getText().toString().trim())
                            .putString("ha_token", haTok.getText().toString().trim())
                            .putBoolean("wake", wake.isChecked())
                            .putBoolean("greet", greet.isChecked())
                            .putBoolean("anim", anim.isChecked())
                            .putBoolean("most_used", most.isChecked())
                            .putBoolean("saver", saver.isChecked())
                            .putString("pin", pin.getText().toString().trim())
                            .apply();
                    if (unhide.isChecked()) { hidden.clear(); saveSets(); }
                    applySettings(cityChanged);
                    if (makeHome.isChecked()) ui.postDelayed(() -> askDefaultHome(true), 600);
                    prefs.edit().putBoolean("home_override", homeBtn.isChecked()).apply();
                    if (homeBtn.isChecked() && !homeServiceOn()) ui.postDelayed(this::openHomeServiceSettings, 900);
                    respond("Configuration saved, " + brain.title() + ".");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Asks Android to make Aether One the TV's Home app (the system shows its own dialog). */
    private void askDefaultHome(boolean userAsked) {
        if (isFinishing()) return;
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                android.app.role.RoleManager rm = getSystemService(android.app.role.RoleManager.class);
                if (rm == null || !rm.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME)) throw new IllegalStateException();
                if (rm.isRoleHeld(android.app.role.RoleManager.ROLE_HOME)) {
                    if (userAsked) respond("Aether One is already your Home screen, " + brain.title() + ".");
                    return;
                }
                startActivityForResult(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME), REQ_HOME);
            } else {
                startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
            }
        } catch (Exception e) {
            if (userAsked) respond("This TV doesn't let apps change the Home screen. Open Aether One from the apps row instead, or see the guide for the ADB method.");
        }
    }

    /** True when the optional HOME-button accessibility service is switched on. */
    private boolean homeServiceOn() {
        try {
            String list = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return list != null && list.contains(getPackageName() + "/");
        } catch (Exception e) {
            return false;
        }
    }

    private void openHomeServiceSettings() {
        respond("In the next screen, open Aether One Home button and switch it on, " + brain.title() + ".");
        try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Exception e) { toast("Open Settings > Accessibility > Aether One Home button"); }
    }

    /** Re-applies every setting after Setup or the phone page saved them. */
    private void applySettings(boolean cityChanged) {
        animations = prefs.getBoolean("anim", true);
        hud.setAnimate(animations);
        think.execute(brain::forget);
        voice.setWakeWord(brain.name());
        voice.setLanguage(prefs.getString("lang", "auto"));
        hud.setName(brain.name());
        if (prefs.getBoolean("wake", false) && needMic()) requestMic();
        voice.stopPassive();
        applyWake();
        if (cityChanged) { weather.invalidate(); refreshWeather(); }
        rebuildShown();
        ui.removeCallbacks(statsTick);
        if (resumed) statsTick.run(); else updateInfo();
    }

    // ================================================================== phone setup (QR)

    private void openPhoneSetup() {
        final PhoneSetup ps = new PhoneSetup(new PhoneSetup.Callback() {
            @Override public String page(String action) { return phonePage(action); }
            @Override public void received(final Map<String, String> form) {
                ui.post(() -> applyPhoneForm(form));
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
        phoneDialog = new AlertDialog.Builder(this, R.style.AetherDialog)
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
    private static Bitmap qrBitmap(String text, int px) {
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
        t.setTextColor(ACCENT);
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

    // ================================================================== ambient

    private final Runnable showAmbient = new Runnable() {
        @Override public void run() {
            if (!resumed || hud.getState() != HudView.IDLE) return;
            if (!hasWindowFocus()) { bumpAmbient(); return; } // a dialog is open
            updateAmbient();
            ambient.setAlpha(0f);
            ambient.setVisibility(View.VISIBLE);
            ambient.animate().alpha(1f).setDuration(600).start();
        }
    };

    private void bumpAmbient() {
        ui.removeCallbacks(showAmbient);
        if (resumed && prefs.getBoolean("saver", true)) ui.postDelayed(showAmbient, AMBIENT_MS);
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

    // ================================================================== stats & info line

    private final Runnable statsTick = new Runnable() {
        @Override public void run() {
            try {
                ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                memUsed = mi.totalMem > 0 ? 1f - (float) mi.availMem / mi.totalMem : -1;
            } catch (Exception ignored) { }
            hud.setStats(memUsed, -1);
            io.execute(() -> {
                Debug.MemoryInfo dm = new Debug.MemoryInfo();
                Debug.getMemoryInfo(dm);
                appRamMb = Math.round(dm.getTotalPss() / 1024f);
                ui.post(MainActivity.this::updateInfo);
            });
            updateInfo();
            ui.postDelayed(this, 10_000);
        }
    };

    private void updateInfo() {
        StringBuilder sb = new StringBuilder();
        if (!weather.shortText.isEmpty()) sb.append(weather.shortText).append("   ");
        sb.append(new SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(new Date()).toUpperCase(Locale.getDefault()));
        sb.append("   APP RAM ").append(appRamMb > 0 ? appRamMb + " MB" : "--");
        sb.append("   ").append(netName());
        sb.append("   AI ").append(ai.ready() ? ai.shortName() : "OFF");
        if (prefs.getBoolean("wake", false)) sb.append("   WAKE \"").append(brain.name().toUpperCase(Locale.ROOT)).append('"');
        info.setText(sb);
        if (ambient.getVisibility() == View.VISIBLE) updateAmbient();
    }

    private void refreshWeather() {
        io.execute(() -> { weather.refresh(); ui.post(this::updateInfo); });
    }

    @SuppressWarnings("deprecation")
    private String netName() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            NetworkInfo ni = cm.getActiveNetworkInfo();
            if (ni == null || !ni.isConnected()) return "OFFLINE";
            if (ni.getType() == ConnectivityManager.TYPE_ETHERNET) return "ETHERNET";
            if (ni.getType() == ConnectivityManager.TYPE_WIFI) return "WI-FI";
            return ni.getTypeName().toUpperCase(Locale.ROOT);
        } catch (Exception e) {
            return "NET ?";
        }
    }

    private void updateFooter() {
        StringBuilder sb = new StringBuilder("AETHER ONE 3.0");
        if (readyMs > 0) sb.append("  ·  READY IN ").append(readyMs).append(" MS");
        sb.append("  ·  ").append(shown.size()).append(" APPS");
        if (!timers.isEmpty()) sb.append("  ·  ").append(timers.size()).append(timers.size() == 1 ? " TIMER" : " TIMERS");
        sb.append("  ·  MENU / HOLD OK: APP OPTIONS  ·  BACK: STOP");
        footer.setText(sb);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            String p = DateFormat.is24HourFormat(MainActivity.this) ? "HH:mm" : "h:mm";
            hud.setTime(new SimpleDateFormat(p, Locale.getDefault()).format(new Date()));
            if (ambient.getVisibility() == View.VISIBLE) updateAmbient();
            ui.postDelayed(this, 60_000 - (System.currentTimeMillis() % 60_000) + 50);
        }
    };

    // ================================================================== icons

    private void bindIcon(final App a, final Holder h) {
        Icon cached = icons.get(a.key());
        if (cached != null) { applyIcon(h.image, cached, false); return; }
        h.image.setImageDrawable(null);
        io.execute(() -> {
            if (h.app != a) return; // scrolled away before we got here
            final Icon ic = loadIcon(a);
            if (ic == null) return;
            icons.put(a.key(), ic);
            ui.post(() -> { if (h.app == a) applyIcon(h.image, ic, animations); });
        });
    }

    private void applyIcon(ImageView iv, Icon ic, boolean fade) {
        iv.setScaleType(ic.banner ? ImageView.ScaleType.FIT_XY : ImageView.ScaleType.CENTER);
        iv.setImageBitmap(ic.bmp);
        if (fade) { iv.setAlpha(0f); iv.animate().alpha(1f).setDuration(140).start(); } else iv.setAlpha(1f);
    }

    /** Banner (or icon) pre-rendered at exact tile size. RGB_565 banners use half the memory. */
    private Icon loadIcon(App a) {
        try {
            PackageManager pm = getPackageManager();
            ActivityInfo ai = pm.getActivityInfo(a.cn(), 0);
            Drawable d = null;
            boolean banner = false;
            if (a.tv) { d = ai.loadBanner(pm); banner = d != null; }
            if (d == null) d = ai.loadIcon(pm);
            if (d == null) return null;
            int w, h;
            Bitmap bmp;
            if (banner) {
                w = dp(TILE_W); h = dp(TILE_H);
                bmp = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
            } else {
                w = h = dp(48);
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

    // ================================================================== apps

    private void setApps(List<App> list) {
        apps.clear();
        apps.addAll(list);
        appsSnap = Collections.unmodifiableList(new ArrayList<>(list));
        rebuildShown();
    }

    /** Visible order: pinned first (in pin order), then the rest (A-Z or most used). Hidden apps excluded. */
    private void rebuildShown() {
        String q = search.getText().toString().trim().toLowerCase(Locale.getDefault());
        Map<String, App> byKey = new HashMap<>();
        for (App a : apps) byKey.put(a.key(), a);
        shown.clear();
        if (q.isEmpty()) for (String k : pins) { App a = byKey.get(k); if (a != null && !hidden.contains(k)) shown.add(a); }
        List<App> rest = new ArrayList<>();
        for (App a : apps) {
            if (hidden.contains(a.key())) continue;
            if (q.isEmpty() ? pins.contains(a.key()) : !a.label.toLowerCase(Locale.getDefault()).contains(q)) continue;
            rest.add(a);
        }
        if (prefs.getBoolean("most_used", false)) {
            Collections.sort(rest, (x, y) -> Integer.compare(count(y), count(x)));
        }
        shown.addAll(rest);
        adapter.notifyDataSetChanged();
        grid.post(highlightRefresher);
        updateFooter();
        if (firstFocus && !shown.isEmpty()) { firstFocus = false; talkChip.requestFocus(); }
    }

    private int count(App a) { Integer c = uses.get(a.pkg); return c == null ? 0 : c; }

    private void refreshApps(final boolean force) {
        io.execute(() -> {
            final List<App> fresh = queryApps();
            final String sig = signature(fresh);
            ui.post(() -> { if (force || !sig.equals(signature(apps))) setApps(fresh); });
            writeCache(fresh);
        });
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

    private void saveSets() {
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

    // ================================================================== actions

    private void launchApp(App a, View from) {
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
            if (fb != null) openIntent(fb); else toast("Can't open " + a.label);
        }
    }

    private void openIntent(Intent i) {
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            toast("Not available on this TV");
        }
    }

    private void options(final App a) {
        final boolean pinned = pins.contains(a.key());
        final List<String> items = new ArrayList<>();
        items.add("Open");
        items.add(pinned ? "Unpin" : "Pin to front");
        if (pinned) { items.add("Move left"); items.add("Move right"); }
        items.add("Hide app");
        items.add("App info");
        items.add("Uninstall");
        new AlertDialog.Builder(this, R.style.AetherDialog)
                .setTitle(a.label)
                .setItems(items.toArray(new String[0]), (dlg, which) -> {
                    switch (items.get(which)) {
                        case "Open": launchApp(a, grid.getSelectedView()); break;
                        case "Pin to front": pins.add(a.key()); saveSets(); rebuildShown(); break;
                        case "Unpin": pins.remove(a.key()); saveSets(); rebuildShown(); break;
                        case "Move left": movePin(a.key(), -1); break;
                        case "Move right": movePin(a.key(), 1); break;
                        case "Hide app": hidden.add(a.key()); pins.remove(a.key()); saveSets(); rebuildShown(); toast(a.label + " hidden. Unhide in Setup."); break;
                        case "App info": openIntent(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.pkg))); break;
                        case "Uninstall": openIntent(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + a.pkg))); break;
                    }
                })
                .show();
    }

    private void movePin(String key, int dir) {
        List<String> l = new ArrayList<>(pins);
        int i = l.indexOf(key), j = i + dir;
        if (i < 0 || j < 0 || j >= l.size()) return;
        Collections.swap(l, i, j);
        pins.clear();
        pins.addAll(l);
        saveSets();
        rebuildShown();
        grid.setSelection(j);
    }

    private void goHome() {
        if (search.getText().length() > 0) search.setText("");
        grid.setSelection(0);
        talkChip.requestFocus();
    }

    private void showKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(search, InputMethodManager.SHOW_IMPLICIT);
    }

    // ================================================================== helpers

    private int dp(float v) { return Math.round(v * den); }

    private TextView text(float sp, int color) {
        TextView t = new TextView(this);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    private GradientDrawable pill(int fill, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(40));
        g.setColor(fill);
        g.setStroke(dp(1), stroke);
        return g;
    }

    private static void noClip(ViewGroup g) {
        g.setClipChildren(false);
        g.setClipToPadding(false);
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
