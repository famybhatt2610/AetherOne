package com.aether.one;

import android.content.Context;
import android.content.res.Configuration;
import android.util.DisplayMetrics;

/**
 * Makes every TV show the same layout. TV makers pick very different pixel
 * densities (a 1080p TV may say 160, 240 or 320 dpi; a 4K box 320 or 640), which
 * would make the interface tiny on some sets and huge on others. Here the screen
 * always becomes a 960 x 540 dp canvas, the Android TV design size, whatever the
 * resolution (720p, 1080p, 4K) or the density the maker chose.
 */
final class Fit {

    static final float CANVAS_W = 960f, CANVAS_H = 540f;
    /** Large accessibility text still fits the layout up to this scale. */
    static final float MAX_FONT_SCALE = 1.15f;

    private Fit() { }

    static Context wrap(Context base) {
        try {
            DisplayMetrics dm = base.getResources().getDisplayMetrics();
            int w = Math.max(dm.widthPixels, dm.heightPixels), h = Math.min(dm.widthPixels, dm.heightPixels);
            if (w <= 0 || h <= 0) return base;
            float pxPerDp = Math.min(w / CANVAS_W, h / CANVAS_H);
            int dpi = Math.max(80, Math.round(pxPerDp * DisplayMetrics.DENSITY_DEFAULT));
            Configuration cur = base.getResources().getConfiguration();
            if (Math.abs(cur.densityDpi - dpi) <= 2 && cur.fontScale <= MAX_FONT_SCALE) return base;
            Configuration c = new Configuration(cur);
            c.densityDpi = dpi;
            float realPxPerDp = dpi / (float) DisplayMetrics.DENSITY_DEFAULT;
            c.screenWidthDp = Math.round(dm.widthPixels / realPxPerDp);
            c.screenHeightDp = Math.round(dm.heightPixels / realPxPerDp);
            c.smallestScreenWidthDp = Math.min(c.screenWidthDp, c.screenHeightDp);
            c.fontScale = Math.min(cur.fontScale, MAX_FONT_SCALE);
            return base.createConfigurationContext(c);
        } catch (Throwable t) {
            return base;
        }
    }

    /** Pixel scale for cached pictures: sharp up to 1080p, capped so a 4K TV doesn't need 4x the memory. */
    static float imageScale(float density) { return Math.min(density, 2f); }
}
