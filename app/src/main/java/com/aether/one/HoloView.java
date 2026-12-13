package com.aether.one;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

/**
 * Jarvis as a hologram: a rotating 3D point-cloud sphere with orbit rings,
 * a projector beam from below, moving scanlines and an occasional glitch
 * flicker. It pulses with the microphone level while listening and with the
 * voice while speaking; colour shows the state (listening / thinking / speaking).
 *
 * Efficient: all point arrays are pre-allocated (no allocation per frame), it
 * runs at ~30 fps only while visible, and slows to ~15 fps when idle.
 */
public class HoloView extends View {

    public static final int IDLE = 0, LISTENING = 1, THINKING = 2, SPEAKING = 3, ERROR = 4;
    private static final int N = 240;

    private final float[] bx = new float[N], by = new float[N], bz = new float[N];
    private final float[] front = new float[N * 2], back = new float[N * 2];
    private final Paint pFront = new Paint(Paint.ANTI_ALIAS_FLAG), pBack = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint beam = new Paint(Paint.ANTI_ALIAS_FLAG), core = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint scan = new Paint();
    private final RectF oval = new RectF();
    private final Random rnd = new Random();
    private final float d;

    private int accent = 0xFF00E5FF, color = accent;
    private int state = IDLE;
    private float level, shown, yaw, glitch;
    private long last = SystemClock.uptimeMillis(), nextGlitch;
    private boolean running = true, animate = true, beamOn = true, stillWhenIdle;

    private final Runnable frame = new Runnable() {
        @Override public void run() {
            invalidate();
            // Only while really on screen, and (for the home widget) only while Jarvis is active.
            if (running && animate && isShown() && !(stillWhenIdle && state == IDLE && glitch <= 0.05f))
                postDelayed(this, state == IDLE ? 66 : 33);
        }
    };

    public HoloView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        double golden = Math.PI * (3 - Math.sqrt(5));
        for (int i = 0; i < N; i++) {
            float y = 1 - (i / (float) (N - 1)) * 2;
            float r = (float) Math.sqrt(1 - y * y);
            double t = golden * i;
            bx[i] = (float) Math.cos(t) * r;
            by[i] = y;
            bz[i] = (float) Math.sin(t) * r;
        }
        pFront.setStrokeCap(Paint.Cap.ROUND);
        pBack.setStrokeCap(Paint.Cap.ROUND);
        ring.setStyle(Paint.Style.STROKE);
        glow.setStyle(Paint.Style.STROKE);
        scan.setStrokeWidth(1);
        setColors();
    }

    public void setAccent(int c) { accent = c; setColors(); invalidate(); }
    public void setBeam(boolean on) { beamOn = on; invalidate(); }
    public int getState() { return state; }

    public void setState(int s) {
        if (s != state) glitch = 1f;   // a little flicker on every change, like a projection re-syncing
        state = s;
        if (s != LISTENING && s != SPEAKING) level = 0;
        setColors();
        kick();
    }

    /** Microphone level in dB as given by the speech recogniser (about -2..10). */
    public void setLevel(float db) { level = Math.max(0f, Math.min(1f, (db + 2f) / 12f)); }

    public void setRunning(boolean on) { running = on; kick(); }
    /** A still hologram while idle (no CPU use); it comes alive when Jarvis listens, thinks or speaks. */
    public void setStillWhenIdle(boolean on) { stillWhenIdle = on; kick(); }
    public void setAnimate(boolean on) { animate = on; kick(); }

    private void kick() { removeCallbacks(frame); post(frame); }

    private void setColors() {
        switch (state) {
            case THINKING: color = 0xFFFFB300; break;
            case SPEAKING: color = 0xFFEAF6FF; break;
            case ERROR: color = 0xFFFF4D5E; break;
            case LISTENING: color = lighten(accent); break;
            default: color = accent;
        }
        pFront.setColor(color);
        pBack.setColor(color);
        ring.setColor(color);
        glow.setColor(color);
        scan.setColor((color & 0x00FFFFFF) | 0x14000000);
        updateShaders(getWidth(), getHeight());
    }

    private static int lighten(int c) {
        int r = Math.min(255, ((c >> 16) & 0xFF) + 60), g = Math.min(255, ((c >> 8) & 0xFF) + 60), b = Math.min(255, (c & 0xFF) + 60);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { updateShaders(w, h); }

    private void updateShaders(int w, int h) {
        if (w <= 0 || h <= 0) return;
        float cx = w / 2f, cy = h * 0.44f, R = Math.min(w, h * 0.9f) * 0.34f;
        beam.setShader(new LinearGradient(cx, h, cx, cy - R * 0.2f,
                (color & 0x00FFFFFF) | 0x55000000, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
        core.setShader(new RadialGradient(cx, cy, R * 1.15f,
                (color & 0x00FFFFFF) | 0x38000000, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
    }

    @Override protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        if (visibility == VISIBLE) kick();
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(0.1f, (now - last) / 1000f);
        last = now;
        float t = now / 1000f;

        float speed = state == THINKING ? 2.4f : state == LISTENING ? 1.4f : state == SPEAKING ? 1.1f : 0.45f;
        if (animate) yaw += dt * speed;

        float pulse;
        if (state == LISTENING) { shown += (level - shown) * 0.35f; pulse = Math.max(shown, 0.08f); }
        else if (state == SPEAKING) pulse = 0.25f + 0.25f * (float) Math.abs(Math.sin(t * 8.5f));
        else pulse = 0.05f + 0.04f * (float) Math.sin(t * 1.8f);

        // occasional glitch flicker
        if (animate && now > nextGlitch && !(stillWhenIdle && state == IDLE)) { glitch = 0.6f + rnd.nextFloat() * 0.4f; nextGlitch = now + 2500 + rnd.nextInt(4000); }
        float shift = 0;
        if (glitch > 0.05f) { shift = (rnd.nextFloat() - 0.5f) * glitch * 6 * d; glitch *= 0.75f; }

        float cx = w / 2f + shift, cy = h * 0.44f;
        float R = Math.min(w, h * 0.9f) * 0.34f * (1 + pulse * 0.18f);

        // projector beam + emitter
        if (beamOn) {
            float bw = R * 0.55f;
            android.graphics.Path p = beamPath;
            p.reset();
            p.moveTo(w / 2f - bw * 0.25f, h - 2 * d);
            p.lineTo(w / 2f + bw * 0.25f, h - 2 * d);
            p.lineTo(cx + R * 0.95f, cy + R * 0.25f);
            p.lineTo(cx - R * 0.95f, cy + R * 0.25f);
            p.close();
            c.drawPath(p, beam);
            ring.setAlpha(150);
            ring.setStrokeWidth(1.5f * d);
            oval.set(w / 2f - bw * 0.45f, h - 9 * d, w / 2f + bw * 0.45f, h - 1 * d);
            c.drawOval(oval, ring);
        }

        // soft core glow
        c.drawCircle(cx, cy, R * 1.15f, core);

        // rotating point sphere (yaw + fixed tilt), split into front/back for depth
        float cosY = (float) Math.cos(yaw), sinY = (float) Math.sin(yaw);
        float tilt = 0.38f, cosT = (float) Math.cos(tilt), sinT = (float) Math.sin(tilt);
        int nf = 0, nb = 0;
        float jitter = pulse * 0.06f;
        for (int i = 0; i < N; i++) {
            float x = bx[i] * cosY + bz[i] * sinY;
            float z = -bx[i] * sinY + bz[i] * cosY;
            float y = by[i] * cosT - z * sinT;
            float z2 = by[i] * sinT + z * cosT;
            float wob = 1 + (jitter > 0 ? (float) Math.sin(t * 9 + i) * jitter : 0);
            float persp = 2.8f / (2.8f + z2);
            float sx = cx + x * R * persp * wob, sy = cy + y * R * persp * wob;
            if (z2 < 0) { front[nf++] = sx; front[nf++] = sy; }
            else { back[nb++] = sx; back[nb++] = sy; }
        }
        pBack.setStrokeWidth(1.6f * d);
        pBack.setAlpha(70);
        c.drawPoints(back, 0, nb, pBack);
        pFront.setStrokeWidth(2.6f * d);
        pFront.setAlpha(state == IDLE ? 200 : 245);
        c.drawPoints(front, 0, nf, pFront);

        // orbit rings
        drawOrbit(c, cx, cy, R * 1.32f, R * 0.32f, yaw * 40, 2f, 170);
        drawOrbit(c, cx, cy, R * 1.18f, R * 0.22f, -yaw * 55 + 60, 1.3f, 110);
        drawOrbit(c, cx, cy, R * 1.45f, R * 0.12f, yaw * 25 - 30, 1f, 80);

        // equator ring that breathes with the voice
        ring.setAlpha(200);
        ring.setStrokeWidth((1.5f + pulse * 5) * d);
        oval.set(cx - R, cy - R * 0.28f, cx + R, cy + R * 0.28f);
        c.drawOval(oval, ring);
        glow.setAlpha((int) (40 + pulse * 120));
        glow.setStrokeWidth((6 + pulse * 14) * d);
        c.drawOval(oval, glow);

        // scanlines over the projection
        float step = 4 * d, off = (t * 18 * d) % step;
        float top = cy - R * 1.5f, bottom = Math.min(h, cy + R * 1.5f);
        for (float yy = top + off; yy < bottom; yy += step) c.drawLine(cx - R * 1.5f, yy, cx + R * 1.5f, yy, scan);
    }

    private final android.graphics.Path beamPath = new android.graphics.Path();

    private void drawOrbit(Canvas c, float cx, float cy, float rx, float ry, float angle, float widthDp, int a) {
        c.save();
        c.rotate(angle % 360 * 0.15f - 12, cx, cy);
        oval.set(cx - rx, cy - ry, cx + rx, cy + ry);
        ring.setAlpha(a);
        ring.setStrokeWidth(widthDp * d);
        c.drawOval(oval, ring);
        // a bright "satellite" travelling along the orbit
        double th = Math.toRadians(angle * 3);
        float sx = cx + (float) Math.cos(th) * rx, sy = cy + (float) Math.sin(th) * ry;
        pFront.setAlpha(a + 40 > 255 ? 255 : a + 40);
        pFront.setStrokeWidth(4 * d);
        c.drawPoint(sx, sy, pFront);
        c.restore();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(frame);
        super.onDetachedFromWindow();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        kick();
    }
}
