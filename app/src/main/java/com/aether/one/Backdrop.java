package com.aether.one;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/**
 * The launcher background, drawn once (no animation, so it costs nothing while
 * you browse): "Aurora" soft colour glows, "Holo grid" a perspective grid floor
 * like a sci-fi hangar, or "Pure black" for OLED TVs.
 */
final class Backdrop extends View {

    private final int accent, style;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);

    Backdrop(Context c, int accent, int style) {
        super(c);
        this.accent = accent;
        this.style = style;
        line.setStrokeWidth(c.getResources().getDisplayMetrics().density);
        setWillNotDraw(false);
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (style == 2) { c.drawColor(0xFF000000); return; }
        p.setShader(new LinearGradient(0, 0, 0, h, new int[]{Ui.BG_TOP, Ui.BG_MID, Ui.BG_BOTTOM}, null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        int a1 = (accent & 0x00FFFFFF) | 0x30000000, a2 = 0x26B388FF;
        p.setShader(new RadialGradient(w * 0.15f, h * 0.05f, Math.max(w, h) * 0.55f, a1, 0, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(new RadialGradient(w * 0.9f, h * 0.95f, Math.max(w, h) * 0.5f, a2, 0, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        if (style == 1) drawGrid(c, w, h);
    }

    /** Perspective grid floor fading into the horizon. */
    private void drawGrid(Canvas c, int w, int h) {
        float horizon = h * 0.55f, cx = w / 2f;
        int base = accent & 0x00FFFFFF;
        for (int i = 0; i <= 14; i++) {
            float t = i / 14f;
            float y = horizon + (h - horizon) * t * t;
            line.setColor(base | ((int) (10 + 60 * t) << 24));
            c.drawLine(0, y, w, y, line);
        }
        for (int i = -16; i <= 16; i++) {
            float xb = cx + i * (w / 10f);
            line.setColor(base | 0x2A000000);
            c.drawLine(cx + i * (w / 90f), horizon, xb, h, line);
        }
        p.setShader(new LinearGradient(0, horizon - h * 0.08f, 0, horizon + h * 0.05f,
                new int[]{0x00000000, base | 0x22000000, 0x00000000}, null, Shader.TileMode.CLAMP));
        c.drawRect(0, horizon - h * 0.08f, w, horizon + h * 0.05f, p);
        p.setShader(null);
    }
}
