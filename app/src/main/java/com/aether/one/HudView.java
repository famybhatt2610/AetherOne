package com.aether.one;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

import java.util.Locale;

/**
 * The holographic "reactor" core of the HUD.
 *
 * Rings (outside to inside):
 *  1. rotating tick dial
 *  2. three counter-rotating glowing arc segments (speed = assistant state)
 *  3. live stat arcs: memory (left) and storage (right)
 *  4. voice ring that pulses with microphone level while listening
 *  5. core disc with the clock, assistant name and state
 *
 * Power-on: everything scales and fades in over 1.6 s when boot() is called.
 * LOW-POWER: it only animates while booting or while the assistant is active
 * (listening / thinking / speaking). In standby it draws one still frame per
 * minute (clock change), so it costs zero CPU/GPU while you browse apps.
 */
public class HudView extends View {

    public static final int IDLE = 0, LISTENING = 1, THINKING = 2, SPEAKING = 3, ERROR = 4;
    private static final int[] COLOR = {0xFF00E5FF, 0xFF5CF6FF, 0xFFFFB300, 0xFFE8F6FF, 0xFFFF4D5E};
    private static final String[] LABEL = {"STANDBY", "LISTENING", "PROCESSING", "SPEAKING", "ALERT"};
    private static final float[] SPEED = {0.6f, 2.2f, 3.6f, 1.4f, 0.3f};

    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint big = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final float d;

    private float[] ticks = new float[0];
    private int state = IDLE;
    private float level, shownLevel, spin;
    private float mem = -1, sto = -1;
    private String time = "", name = "JARVIS";
    private long bootStart = -1, last = SystemClock.uptimeMillis();
    private final long t0 = last;
    private boolean running = true, animate = true;

    private final Runnable frame = new Runnable() {
        @Override public void run() {
            invalidate();
            if (running && (booting() || (animate && state != IDLE))) postDelayed(this, 33);
        }
    };

    public HudView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        tick.setStrokeCap(Paint.Cap.ROUND);
        tick.setStrokeWidth(1.5f * d);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeCap(Paint.Cap.ROUND);
        glow.setStyle(Paint.Style.STROKE);
        glow.setStrokeCap(Paint.Cap.ROUND);
        big.setTextAlign(Paint.Align.CENTER);
        big.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        big.setColor(0xFFE8F6FF);
        small.setTextAlign(Paint.Align.CENTER);
        small.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        small.setLetterSpacing(0.3f);
    }

    public void setState(int s) { state = s; if (s != LISTENING) level = 0; kick(); }
    public int getState() { return state; }
    /** Microphone level in dB as given by SpeechRecognizer (about -2..10). */
    public void setLevel(float db) { level = Math.max(0f, Math.min(1f, (db + 2f) / 12f)); }
    public void setStats(float memUsed, float stoUsed) { mem = memUsed; sto = stoUsed; }
    public void setTime(String t) { time = t; invalidate(); }
    public void setName(String n) { name = n.toUpperCase(Locale.ROOT); invalidate(); }
    private String sub;
    /** Replaces the state label under the clock (null = show the assistant state). */
    public void setSub(String s) { sub = s; invalidate(); }
    public void boot() { bootStart = SystemClock.uptimeMillis(); kick(); }

    public void setRunning(boolean on) { running = on; kick(); }
    public void setAnimate(boolean on) { animate = on; kick(); }

    private void kick() { removeCallbacks(frame); post(frame); }

    private boolean booting() { return bootStart >= 0 && SystemClock.uptimeMillis() - bootStart < 1700; }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        float cx = w / 2f, cy = h / 2f, r = Math.min(w, h) / 2f - 4 * d;
        int n = 72;
        ticks = new float[n * 4];
        for (int i = 0; i < n; i++) {
            double a = Math.toRadians(i * 5);
            float len = (i % 6 == 0 ? 11 : 5) * d;
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
            ticks[i * 4] = cx + cos * r;
            ticks[i * 4 + 1] = cy + sin * r;
            ticks[i * 4 + 2] = cx + cos * (r - len);
            ticks[i * 4 + 3] = cy + sin * (r - len);
        }
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        float cx = w / 2f, cy = h / 2f, R = Math.min(w, h) / 2f - 4 * d;
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(0.1f, (now - last) / 1000f);
        last = now;
        float t = (now - t0) / 1000f;
        if (running && animate) spin += dt * SPEED[state] * 40f;

        float boot = bootStart < 0 ? 1f : Math.min(1f, (now - bootStart) / 1600f);
        float e = 1f - (1f - boot) * (1f - boot) * (1f - boot);
        int col = COLOR[state];

        c.save();
        float s = 0.55f + 0.45f * e;
        c.scale(s, s, cx, cy);

        // 1. tick dial
        tick.setColor(col);
        tick.setAlpha((int) (150 * e));
        c.save();
        c.rotate(spin * 0.4f, cx, cy);
        c.drawLines(ticks, tick);
        c.restore();

        // 2. glowing arc segments
        float r2 = R * 0.84f;
        oval.set(cx - r2, cy - r2, cx + r2, cy + r2);
        glow.setColor(col);
        glow.setAlpha((int) (45 * e));
        glow.setStrokeWidth(10 * d);
        ring.setColor(col);
        ring.setAlpha((int) (230 * e));
        ring.setStrokeWidth(3 * d);
        for (int k = 0; k < 3; k++) {
            float start = -spin + k * 120f;
            c.drawArc(oval, start, 78f, false, glow);
            c.drawArc(oval, start, 78f, false, ring);
        }

        // 3. stat arcs
        float r3 = R * 0.70f;
        oval.set(cx - r3, cy - r3, cx + r3, cy + r3);
        ring.setStrokeWidth(1.5f * d);
        ring.setAlpha((int) (45 * e));
        c.drawArc(oval, 0, 360, false, ring);
        ring.setStrokeWidth(4 * d);
        ring.setAlpha((int) (220 * e));
        if (mem >= 0) c.drawArc(oval, 220f, -100f * mem, false, ring);   // left side, grows downward
        if (sto >= 0) c.drawArc(oval, -40f, 100f * sto, false, ring);    // right side, grows downward

        // 4. voice ring
        shownLevel += (level - shownLevel) * 0.35f;
        float idlePulse = 0.08f + 0.05f * (float) Math.sin(t * 2.2f);
        float lv = state == LISTENING ? Math.max(shownLevel, 0.12f)
                : state == SPEAKING ? 0.25f + 0.2f * (float) Math.abs(Math.sin(t * 9f))
                : idlePulse;
        float r4 = R * 0.57f;
        glow.setStrokeWidth((4 + lv * 18) * d);
        glow.setAlpha((int) ((40 + lv * 120) * e));
        c.drawCircle(cx, cy, r4, glow);
        ring.setStrokeWidth(2 * d);
        ring.setAlpha((int) (200 * e));
        c.drawCircle(cx, cy, r4, ring);

        // 5. core
        fill.setColor(col);
        fill.setAlpha((int) (28 * e));
        c.drawCircle(cx, cy, R * 0.50f, fill);

        big.setTextSize(R * 0.30f);
        big.setAlpha((int) (255 * e));
        c.drawText(time, cx, cy + R * 0.06f, big);
        small.setTextSize(R * 0.075f);
        small.setColor(col);
        small.setAlpha((int) (255 * e));
        c.drawText(name, cx, cy + R * 0.21f, small);
        small.setAlpha((int) (150 * e));
        c.drawText(boot < 1f ? "INITIALISING" : sub != null ? sub : LABEL[state], cx, cy + R * 0.33f, small);

        c.restore();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(frame);
        super.onDetachedFromWindow();
    }
}
