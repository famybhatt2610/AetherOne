package com.aether.one;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Turns any app's icon into a J.A.R.V.I.S-style holographic tile: the original
 * icon (so you still recognise it) inside a glowing HUD emblem with rotating-ring
 * arcs, tick marks, scanlines and corner brackets, lit in the icon's own colour.
 * Drawn once per app on a background thread into an opaque RGB_565 bitmap
 * (2 bytes per pixel), so it costs no more memory than a normal TV banner.
 */
final class HoloIcon {

    private HoloIcon() { }

    static Bitmap render(Drawable icon, int w, int h, int accent) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int glow = dominant(icon, accent);
        int rgbGlow = glow & 0x00FFFFFF, rgbAccent = accent & 0x00FFFFFF;

        // deep space background
        p.setShader(new LinearGradient(0, 0, 0, h, 0xFF0C1626, 0xFF05080F, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        float cx = w / 2f, cy = h / 2f, R = h * 0.30f;
        // light of the projection, in the app's own colour
        p.setShader(new RadialGradient(cx, cy, R * 2.3f, rgbGlow | 0x66000000, rgbGlow, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        // scanlines
        p.setColor(rgbAccent | 0x0E000000);
        float step = Math.max(2f, h / 56f);
        for (float y = 0; y < h; y += step * 2) c.drawRect(0, y, w, y + step * 0.6f, p);

        // horizontal HUD rails
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, h * 0.008f));
        p.setColor(rgbAccent | 0x55000000);
        c.drawLine(w * 0.06f, cy, cx - R * 1.55f, cy, p);
        c.drawLine(cx + R * 1.55f, cy, w * 0.94f, cy, p);
        p.setColor(rgbAccent | 0x99000000);
        c.drawCircle(w * 0.06f, cy, h * 0.012f, p);
        c.drawCircle(w * 0.94f, cy, h * 0.012f, p);

        // tick ring
        p.setStrokeWidth(Math.max(1f, h * 0.007f));
        for (int i = 0; i < 48; i++) {
            double a = i * Math.PI / 24;
            float r1 = R * 1.36f, r2 = R * (i % 4 == 0 ? 1.50f : 1.43f);
            p.setColor(rgbAccent | (i % 4 == 0 ? 0x99000000 : 0x55000000));
            float co = (float) Math.cos(a), si = (float) Math.sin(a);
            c.drawLine(cx + co * r1, cy + si * r1, cx + co * r2, cy + si * r2, p);
        }
        // segmented arcs (the "reactor" rings)
        RectF o = new RectF(cx - R * 1.2f, cy - R * 1.2f, cx + R * 1.2f, cy + R * 1.2f);
        p.setStrokeWidth(Math.max(2f, h * 0.022f));
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(rgbGlow | 0xDD000000);
        c.drawArc(o, -70, 110, false, p);
        c.drawArc(o, 110, 110, false, p);
        p.setColor(rgbAccent | 0xAA000000);
        p.setStrokeWidth(Math.max(1f, h * 0.010f));
        RectF o2 = new RectF(cx - R * 1.06f, cy - R * 1.06f, cx + R * 1.06f, cy + R * 1.06f);
        c.drawArc(o2, 50, 70, false, p);
        c.drawArc(o2, 230, 70, false, p);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setColor(rgbGlow | 0x77000000);
        c.drawCircle(cx, cy, R * 0.96f, p);

        // inner lens
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(cx, cy - R * 0.2f, R, 0xFF16263C, 0xFF070C16, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, R * 0.9f, p);
        p.setShader(null);

        // the app's own icon, as it is
        if (icon != null) {
            int s = Math.round(R * 1.18f);
            int l = Math.round(cx - s / 2f), t = Math.round(cy - s / 2f);
            icon.setBounds(l, t, l + s, t + s);
            icon.draw(c);
        }

        // corner brackets
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.5f, h * 0.014f));
        p.setColor(rgbAccent | 0xAA000000);
        float m = h * 0.09f, L = h * 0.14f;
        c.drawLine(m, m, m + L, m, p); c.drawLine(m, m, m, m + L, p);
        c.drawLine(w - m, m, w - m - L, m, p); c.drawLine(w - m, m, w - m, m + L, p);
        c.drawLine(m, h - m, m + L, h - m, p); c.drawLine(m, h - m, m, h - m - L, p);
        c.drawLine(w - m, h - m, w - m - L, h - m, p); c.drawLine(w - m, h - m, w - m, h - m - L, p);
        return b;
    }

    /** The icon's strongest colour, so Netflix glows red and Spotify green. */
    static int dominant(Drawable d, int fallback) {
        if (d == null) return fallback;
        try {
            Bitmap s = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(s);
            d.setBounds(0, 0, 16, 16);
            d.draw(c);
            float[] hsv = new float[3];
            double r = 0, g = 0, bl = 0, wsum = 0;
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    int px = s.getPixel(x, y);
                    if (Color.alpha(px) < 128) continue;
                    Color.colorToHSV(px, hsv);
                    if (hsv[1] < 0.35f || hsv[2] < 0.3f) continue;
                    double wgt = hsv[1] * hsv[2];
                    r += Color.red(px) * wgt; g += Color.green(px) * wgt; bl += Color.blue(px) * wgt; wsum += wgt;
                }
            }
            s.recycle();
            if (wsum < 2) return fallback;
            int col = Color.rgb((int) (r / wsum), (int) (g / wsum), (int) (bl / wsum));
            Color.colorToHSV(col, hsv);
            hsv[1] = Math.min(1f, hsv[1] * 1.15f);
            hsv[2] = Math.max(0.85f, hsv[2]);   // bright enough to glow on the dark tile
            return Color.HSVToColor(hsv);
        } catch (Throwable t) {
            return fallback;
        }
    }
}
