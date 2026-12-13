package com.aether.one;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Line-art icon set drawn in code on a 24 x 24 grid (neon outline style).
 * Drawing in code means no image files, perfect sharpness on every TV and
 * nothing that can fail to load. Unknown names draw a simple ring.
 */
final class Glyph extends Drawable {

    private final String name;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF o = new RectF();
    private int alpha = 255;

    Glyph(String name, int color) {
        this.name = name == null ? "" : name;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(1.8f);
        f.setStyle(Paint.Style.FILL);
        setColor(color);
    }

    void setColor(int color) {
        p.setColor(color);
        f.setColor(color);
        invalidateSelf();
    }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        float s = Math.min(b.width(), b.height()) / 24f;
        if (s <= 0) return;
        c.save();
        c.translate(b.left + (b.width() - 24 * s) / 2f, b.top + (b.height() - 24 * s) / 2f);
        c.scale(s, s);
        p.setAlpha(alpha);
        f.setAlpha(alpha);
        drawGlyph(c);
        c.restore();
    }

    // ------------------------------------------------------------------ primitives

    private void l(Canvas c, float x1, float y1, float x2, float y2) { c.drawLine(x1, y1, x2, y2, p); }

    private void poly(Canvas c, boolean close, float... xy) {
        path.reset();
        path.moveTo(xy[0], xy[1]);
        for (int i = 2; i + 1 < xy.length; i += 2) path.lineTo(xy[i], xy[i + 1]);
        if (close) path.close();
        c.drawPath(path, p);
    }

    private void polyFill(Canvas c, float... xy) {
        path.reset();
        path.moveTo(xy[0], xy[1]);
        for (int i = 2; i + 1 < xy.length; i += 2) path.lineTo(xy[i], xy[i + 1]);
        path.close();
        c.drawPath(path, f);
    }

    private void circ(Canvas c, float cx, float cy, float r) { c.drawCircle(cx, cy, r, p); }

    private void dot(Canvas c, float cx, float cy, float r) { c.drawCircle(cx, cy, r, f); }

    private void rect(Canvas c, float l, float t, float r, float b, float rx) {
        o.set(l, t, r, b);
        c.drawRoundRect(o, rx, rx, p);
    }

    private void rectFill(Canvas c, float l, float t, float r, float b, float rx) {
        o.set(l, t, r, b);
        c.drawRoundRect(o, rx, rx, f);
    }

    private void arc(Canvas c, float l, float t, float r, float b, float start, float sweep) {
        o.set(l, t, r, b);
        c.drawArc(o, start, sweep, false, p);
    }

    private void oval(Canvas c, float l, float t, float r, float b) {
        o.set(l, t, r, b);
        c.drawOval(o, p);
    }

    private void fileOutline(Canvas c) {
        poly(c, true, 6, 3, 14, 3, 19, 8, 19, 21, 6, 21);
        poly(c, false, 14, 3, 14, 8, 19, 8);
    }

    private void cloud(Canvas c, float dy) {
        arc(c, 3.5f, 9.5f + dy, 11.5f, 17.5f + dy, 90, 180);
        arc(c, 7f, 5f + dy, 16.5f, 14.5f + dy, 180, 180);
        arc(c, 12.5f, 9.5f + dy, 20.5f, 17.5f + dy, 270, 180);
        l(c, 7.5f, 17.5f + dy, 16.5f, 17.5f + dy);
    }

    private void star(Canvas c, boolean fill) {
        path.reset();
        for (int i = 0; i < 10; i++) {
            double a = Math.toRadians(-90 + i * 36);
            float r = i % 2 == 0 ? 9.5f : 4.2f;
            float x = 12 + (float) Math.cos(a) * r, y = 12.5f + (float) Math.sin(a) * r;
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
        c.drawPath(path, fill ? f : p);
    }

    private void gear(Canvas c) {
        path.reset();
        int n = 16;
        for (int i = 0; i <= n; i++) {
            double a = Math.toRadians(i * 360.0 / n + 11.25);
            float r = (i / 2) % 2 == 0 ? 9.6f : 7.4f;
            float x = 12 + (float) Math.cos(a) * r, y = 12 + (float) Math.sin(a) * r;
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
        c.drawPath(path, p);
        circ(c, 12, 12, 3.2f);
    }

    // ------------------------------------------------------------------ icons

    private void drawGlyph(Canvas c) {
        switch (name) {
            case "home":
                poly(c, false, 3, 11.5f, 12, 3.8f, 21, 11.5f);
                poly(c, false, 5.5f, 9.8f, 5.5f, 20.5f, 18.5f, 20.5f, 18.5f, 9.8f);
                rect(c, 10, 14.5f, 14, 20.5f, 0.6f);
                break;
            case "apps":
                for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) rect(c, 3.5f + i * 6.5f, 3.5f + j * 6.5f, 7.5f + i * 6.5f, 7.5f + j * 6.5f, 1.2f);
                break;
            case "jarvis":
                circ(c, 12, 12, 9);
                circ(c, 12, 12, 4.4f);
                arc(c, 1.5f, 1.5f, 22.5f, 22.5f, 200, 55);
                arc(c, 1.5f, 1.5f, 22.5f, 22.5f, 20, 55);
                dot(c, 12, 12, 1.6f);
                break;
            case "files":
            case "folder":
                path.reset();
                path.moveTo(3, 6.5f); path.lineTo(9.5f, 6.5f); path.lineTo(11.5f, 8.8f); path.lineTo(21, 8.8f);
                path.lineTo(21, 19.5f); path.lineTo(3, 19.5f); path.close();
                c.drawPath(path, p);
                break;
            case "browser":
            case "globe":
                circ(c, 12, 12, 9);
                oval(c, 8, 3, 16, 21);
                l(c, 3, 12, 21, 12);
                l(c, 4.6f, 7.5f, 19.4f, 7.5f);
                l(c, 4.6f, 16.5f, 19.4f, 16.5f);
                break;
            case "store":
                rect(c, 4, 8, 20, 21, 2);
                arc(c, 8.5f, 3.5f, 15.5f, 11.5f, 180, 180);
                break;
            case "settings": gear(c); break;
            case "search":
                circ(c, 10.5f, 10.5f, 6.5f);
                l(c, 15.3f, 15.3f, 20.5f, 20.5f);
                break;
            case "mic":
                rect(c, 9, 3, 15, 14, 3);
                arc(c, 5.5f, 5.5f, 18.5f, 16.5f, 0, 180);
                l(c, 12, 16.5f, 12, 20.5f);
                l(c, 8.5f, 20.5f, 15.5f, 20.5f);
                break;
            case "plus": l(c, 12, 5, 12, 19); l(c, 5, 12, 19, 12); break;
            case "close": l(c, 6, 6, 18, 18); l(c, 18, 6, 6, 18); break;
            case "check": poly(c, false, 5, 12.5f, 10, 17.5f, 19, 7); break;
            case "edit":
                poly(c, true, 4, 20, 5, 15.5f, 15.5f, 5, 19, 8.5f, 8.5f, 19);
                l(c, 13.5f, 7, 17, 10.5f);
                break;
            case "trash":
                rect(c, 6, 7, 18, 20.5f, 1.5f);
                l(c, 4, 7, 20, 7);
                rect(c, 9.5f, 3.5f, 14.5f, 7, 1);
                l(c, 10, 10.5f, 10, 17); l(c, 14, 10.5f, 14, 17);
                break;
            case "copy":
                rect(c, 8.5f, 8.5f, 20, 20, 2);
                poly(c, false, 15.5f, 5.5f, 15.5f, 4, 4, 4, 4, 15.5f, 5.5f, 15.5f);
                break;
            case "cut":
                circ(c, 7, 17.5f, 2.8f); circ(c, 17, 17.5f, 2.8f);
                l(c, 8.8f, 15.3f, 17.5f, 4); l(c, 15.2f, 15.3f, 6.5f, 4);
                break;
            case "paste":
                rect(c, 5, 5, 19, 21, 2);
                rect(c, 9, 3, 15, 7, 1);
                l(c, 8.5f, 11.5f, 15.5f, 11.5f); l(c, 8.5f, 15.5f, 13.5f, 15.5f);
                break;
            case "rename":
                l(c, 12, 5, 12, 19); l(c, 9, 5, 15, 5); l(c, 9, 19, 15, 19);
                l(c, 3, 9, 7, 9); l(c, 17, 15, 21, 15);
                break;
            case "info":
                circ(c, 12, 12, 9);
                l(c, 12, 11, 12, 16.5f);
                dot(c, 12, 7.8f, 1.2f);
                break;
            case "sort":
                l(c, 5, 7, 19, 7); l(c, 5, 12, 15, 12); l(c, 5, 17, 11, 17);
                break;
            case "star": star(c, false); break;
            case "starfill": star(c, true); break;
            case "file": fileOutline(c); break;
            case "text":
                fileOutline(c);
                l(c, 8.5f, 12, 15.5f, 12); l(c, 8.5f, 15, 15.5f, 15); l(c, 8.5f, 18, 13, 18);
                break;
            case "image":
                rect(c, 3.5f, 5, 20.5f, 19, 2);
                circ(c, 9, 10, 1.8f);
                poly(c, false, 4, 17, 9.5f, 12, 13.5f, 15.5f, 16, 13.5f, 20, 17);
                break;
            case "video":
                rect(c, 3, 6.5f, 15.5f, 17.5f, 2);
                poly(c, true, 15.5f, 10.5f, 21, 7.5f, 21, 16.5f, 15.5f, 13.5f);
                break;
            case "audio":
            case "music":
                circ(c, 7.5f, 17.5f, 2.5f); circ(c, 16.5f, 15.5f, 2.5f);
                l(c, 10, 17.5f, 10, 5.5f); l(c, 19, 15.5f, 19, 4); l(c, 10, 5.5f, 19, 4);
                break;
            case "apk":
                arc(c, 6, 7, 18, 19, 180, 180);
                l(c, 6, 13, 18, 13);
                l(c, 8.5f, 8, 7, 5.5f); l(c, 15.5f, 8, 17, 5.5f);
                dot(c, 9.5f, 10.5f, 0.9f); dot(c, 14.5f, 10.5f, 0.9f);
                rect(c, 6, 14.5f, 18, 20.5f, 1.5f);
                break;
            case "zip":
                fileOutline(c);
                rectFill(c, 10.5f, 5, 12.5f, 6.6f, 0.3f);
                rectFill(c, 10.5f, 8.4f, 12.5f, 10, 0.3f);
                rect(c, 10, 12, 13, 16, 1);
                break;
            case "pdf":
                fileOutline(c);
                l(c, 8.5f, 13, 15.5f, 13); l(c, 8.5f, 16.5f, 15.5f, 16.5f);
                break;
            case "back": poly(c, false, 15, 5, 8, 12, 15, 19); break;
            case "forward": poly(c, false, 9, 5, 16, 12, 9, 19); break;
            case "up": poly(c, false, 5, 15, 12, 8, 19, 15); break;
            case "down": poly(c, false, 5, 9, 12, 16, 19, 9); break;
            case "wifi":
                arc(c, 9, 16, 15, 22, 225, 90);
                arc(c, 5, 12, 19, 26, 225, 90);
                arc(c, 1, 8, 23, 30, 225, 90);
                dot(c, 12, 19.5f, 1.3f);
                break;
            case "bluetooth": poly(c, false, 7, 7.5f, 17, 16.5f, 12, 21, 12, 3, 17, 7.5f, 7, 16.5f); break;
            case "account":
            case "user":
                circ(c, 12, 8.5f, 4);
                arc(c, 4.5f, 14, 19.5f, 29, 180, 180);
                break;
            case "update":
            case "refresh":
                arc(c, 4.5f, 4.5f, 19.5f, 19.5f, -60, 300);
                poly(c, false, 15.4f, 2.6f, 15.8f, 6.3f, 19.4f, 5.6f);
                break;
            case "reset":
                arc(c, 4.5f, 4.5f, 19.5f, 19.5f, 230, 280);
                poly(c, false, 3.6f, 3.8f, 6.6f, 6.5f, 9.6f, 3.8f);
                break;
            case "cast":
                poly(c, false, 3, 8.5f, 3, 5, 21, 5, 21, 19, 14, 19);
                arc(c, -1, 15, 7, 23, 270, 90);
                arc(c, -5, 11, 11, 27, 270, 90);
                dot(c, 3.4f, 18.6f, 1.3f);
                break;
            case "display":
            case "tv":
                rect(c, 3, 4.5f, 21, 16.5f, 1.5f);
                l(c, 12, 16.5f, 12, 20); l(c, 8.5f, 20.5f, 15.5f, 20.5f);
                break;
            case "sound":
                poly(c, true, 4, 9.5f, 7.5f, 9.5f, 12, 5.5f, 12, 18.5f, 7.5f, 14.5f, 4, 14.5f);
                arc(c, 9, 8, 17, 16, -45, 90);
                arc(c, 7, 5, 21, 19, -45, 90);
                break;
            case "clock":
                circ(c, 12, 12, 9);
                poly(c, false, 12, 7, 12, 12, 15.5f, 14);
                break;
            case "calendar":
                rect(c, 3.5f, 5.5f, 20.5f, 20.5f, 2);
                l(c, 3.5f, 10, 20.5f, 10);
                l(c, 8, 3.5f, 8, 7); l(c, 16, 3.5f, 16, 7);
                dot(c, 8, 14, 1); dot(c, 12, 14, 1); dot(c, 16, 14, 1); dot(c, 8, 17.5f, 1); dot(c, 12, 17.5f, 1);
                break;
            case "lock":
                rect(c, 5, 11, 19, 21, 2);
                arc(c, 8, 4, 16, 14, 180, 180);
                l(c, 8, 9, 8, 11); l(c, 16, 9, 16, 11);
                dot(c, 12, 16, 1.3f);
                break;
            case "accessibility":
                dot(c, 12, 4.5f, 1.8f);
                l(c, 5, 8.5f, 19, 8.5f); l(c, 12, 8.5f, 12, 14);
                l(c, 12, 14, 8.5f, 20.5f); l(c, 12, 14, 15.5f, 20.5f);
                break;
            case "language":
                poly(c, false, 3.5f, 19, 8, 6, 12.5f, 19);
                l(c, 5.2f, 14.5f, 10.8f, 14.5f);
                l(c, 14, 7, 21, 7); l(c, 17.5f, 4.5f, 17.5f, 7);
                poly(c, false, 15, 9.5f, 17.8f, 15, 20.5f, 19.5f);
                l(c, 19.5f, 9.5f, 14.5f, 19.5f);
                break;
            case "storage":
                oval(c, 5, 3.5f, 19, 8.5f);
                l(c, 5, 6, 5, 18); l(c, 19, 6, 19, 18);
                arc(c, 5, 9.5f, 19, 14.5f, 0, 180);
                arc(c, 5, 15.5f, 19, 20.5f, 0, 180);
                break;
            case "dev":
                poly(c, false, 8, 7, 3, 12, 8, 17);
                poly(c, false, 16, 7, 21, 12, 16, 17);
                l(c, 13.5f, 5, 10.5f, 19);
                break;
            case "power":
                arc(c, 4.5f, 4.5f, 19.5f, 19.5f, -60, 300);
                l(c, 12, 3, 12, 11.5f);
                break;
            case "sun":
                circ(c, 12, 12, 4);
                for (int i = 0; i < 8; i++) {
                    double a = Math.toRadians(i * 45);
                    l(c, 12 + (float) Math.cos(a) * 6.5f, 12 + (float) Math.sin(a) * 6.5f,
                            12 + (float) Math.cos(a) * 9, 12 + (float) Math.sin(a) * 9);
                }
                break;
            case "cloud": cloud(c, 0); break;
            case "partly":
                arc(c, 9.5f, 2.5f, 19.5f, 12.5f, 160, 220);
                cloud(c, 2.5f);
                break;
            case "rain":
                cloud(c, -2.5f);
                l(c, 8, 18.5f, 7, 21); l(c, 12, 18.5f, 11, 21); l(c, 16, 18.5f, 15, 21);
                break;
            case "snow":
                cloud(c, -2.5f);
                dot(c, 8, 19.5f, 1); dot(c, 12, 21, 1); dot(c, 16, 19.5f, 1);
                break;
            case "storm":
                cloud(c, -3);
                poly(c, false, 12.5f, 16, 10.5f, 19.5f, 13.5f, 19.5f, 11.5f, 23);
                break;
            case "fog": l(c, 4, 9, 20, 9); l(c, 6, 13, 18, 13); l(c, 4, 17, 20, 17); break;
            case "moon":
                arc(c, 3.5f, 3.5f, 20.5f, 20.5f, 60, 240);
                arc(c, 9, 1.5f, 23, 15.5f, 100, 140);
                break;
            case "widget":
                rect(c, 3.5f, 3.5f, 10.5f, 10.5f, 1.5f); rect(c, 13.5f, 3.5f, 20.5f, 10.5f, 1.5f);
                rect(c, 3.5f, 13.5f, 10.5f, 20.5f, 1.5f);
                l(c, 17, 14, 17, 20); l(c, 14, 17, 20, 17);
                break;
            case "play": polyFill(c, 8, 5, 19, 12, 8, 19); break;
            case "pause": rectFill(c, 7, 5, 10, 19, 0.8f); rectFill(c, 14, 5, 17, 19, 0.8f); break;
            case "usb":
                l(c, 12, 4, 12, 19); dot(c, 12, 20, 1.6f);
                poly(c, false, 12, 13, 7.5f, 10.5f, 7.5f, 8.5f);
                poly(c, false, 12, 15.5f, 16.5f, 13, 16.5f, 10);
                rect(c, 15.5f, 8, 17.5f, 10, 0.3f);
                circ(c, 7.5f, 7.3f, 1.2f);
                poly(c, false, 10, 6, 12, 3, 14, 6);
                break;
            case "phone":
                rect(c, 7, 2.5f, 17, 21.5f, 2);
                l(c, 10.5f, 18.5f, 13.5f, 18.5f);
                break;
            case "download":
                l(c, 12, 4, 12, 15); poly(c, false, 7.5f, 10.5f, 12, 15, 16.5f, 10.5f); l(c, 5, 20, 19, 20);
                break;
            case "upload":
                l(c, 12, 15, 12, 4); poly(c, false, 7.5f, 8.5f, 12, 4, 16.5f, 8.5f); l(c, 5, 20, 19, 20);
                break;
            case "bookmark": poly(c, true, 6.5f, 3.5f, 17.5f, 3.5f, 17.5f, 20.5f, 12, 16.5f, 6.5f, 20.5f); break;
            case "note":
                rect(c, 4.5f, 3.5f, 19.5f, 20.5f, 2);
                l(c, 8, 8, 16, 8); l(c, 8, 12, 16, 12); l(c, 8, 16, 13, 16);
                break;
            case "timer":
                circ(c, 12, 13, 8);
                l(c, 12, 13, 12, 8.5f); l(c, 10, 2.5f, 14, 2.5f); l(c, 12, 2.5f, 12, 5);
                break;
            case "bolt": poly(c, true, 13, 2.5f, 5.5f, 13.5f, 11.5f, 13.5f, 10.5f, 21.5f, 18.5f, 10, 12.5f, 10); break;
            case "bulb":
                arc(c, 6, 3, 18, 15, 135, 270);
                l(c, 9.5f, 14, 9.5f, 17.5f); l(c, 14.5f, 14, 14.5f, 17.5f);
                l(c, 9.5f, 17.5f, 14.5f, 17.5f); l(c, 10.5f, 20.5f, 13.5f, 20.5f);
                break;
            case "chip":
                rect(c, 6, 6, 18, 18, 1.5f); rect(c, 9.5f, 9.5f, 14.5f, 14.5f, 0.5f);
                for (int k = 0; k < 3; k++) {
                    float x = 9 + 3 * k;
                    l(c, x, 3, x, 6); l(c, x, 18, x, 21); l(c, 3, x, 6, x); l(c, 18, x, 21, x);
                }
                break;
            case "keyboard":
                rect(c, 2.5f, 6, 21.5f, 18, 2);
                for (int i = 0; i < 5; i++) { dot(c, 6 + i * 3, 10, 0.8f); dot(c, 6 + i * 3, 13, 0.8f); }
                l(c, 7.5f, 15.5f, 16.5f, 15.5f);
                break;
            case "pointer": poly(c, true, 5, 3, 5, 19, 9.5f, 14.5f, 12.5f, 21, 15, 20, 12, 13.5f, 18, 13.5f); break;
            case "eye":
                arc(c, 2.5f, 5, 21.5f, 25, 205, 130);
                arc(c, 2.5f, -1, 21.5f, 19, 25, 130);
                circ(c, 12, 12, 3);
                break;
            case "hide":
                arc(c, 2.5f, 5, 21.5f, 25, 205, 130);
                arc(c, 2.5f, -1, 21.5f, 19, 25, 130);
                circ(c, 12, 12, 3);
                l(c, 4, 20, 20, 4);
                break;
            case "open":
                poly(c, false, 11, 5, 5, 5, 5, 19, 19, 19, 19, 13);
                l(c, 11, 13, 19.5f, 4.5f); poly(c, false, 14, 4.5f, 19.5f, 4.5f, 19.5f, 10);
                break;
            case "image_ai":
                rect(c, 3.5f, 5, 20.5f, 19, 2);
                poly(c, false, 4, 17, 9.5f, 12, 13.5f, 15.5f, 16, 13.5f, 20, 17);
                poly(c, true, 16, 6.5f, 16.8f, 8.7f, 19, 9.5f, 16.8f, 10.3f, 16, 12.5f, 15.2f, 10.3f, 13, 9.5f, 15.2f, 8.7f);
                break;
            case "chat":
                rect(c, 3, 4, 21, 16.5f, 3);
                poly(c, false, 8, 16.5f, 7, 21, 12, 16.5f);
                break;
            case "grid": for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) rect(c, 4 + i * 9, 4 + j * 9, 11 + i * 9, 11 + j * 9, 1.5f); break;
            case "kids": circ(c, 12, 12, 9); dot(c, 9, 10.5f, 1.1f); dot(c, 15, 10.5f, 1.1f); arc(c, 8, 9, 16, 17, 20, 140); break;
            case "game":
                rect(c, 2.5f, 7, 21.5f, 17, 5);
                l(c, 7.5f, 10, 7.5f, 14); l(c, 5.5f, 12, 9.5f, 12);
                dot(c, 15.5f, 11, 1.1f); dot(c, 18, 13, 1.1f);
                break;
            case "shield": poly(c, true, 12, 3, 19.5f, 6, 19, 13, 12, 21, 5, 13, 4.5f, 6); break;
            default:
                circ(c, 12, 12, 8);
                break;
        }
    }

    @Override public void setAlpha(int a) { alpha = a; invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); f.setColorFilter(cf); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public int getIntrinsicWidth() { return -1; }
    @Override public int getIntrinsicHeight() { return -1; }
}
