package com.aether.one;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Aether design system: one place for colours, spacing, type and focus behaviour,
 * so every screen looks and moves the same.
 *
 * Spacing grid is 8 dp. TV-safe margins are 48 dp left/right and 24 dp top/bottom
 * (inside the 5% overscan area every TV respects). Focused items glow in the
 * accent colour, get a thicker ring and grow slightly.
 */
final class Ui {

    static final int BG_TOP = 0xFF06101E, BG_MID = 0xFF03050A, BG_BOTTOM = 0xFF0A0614;
    static final int TEXT = 0xFFEAF6FF, DIM = 0xB3EAF6FF, FAINT = 0x80EAF6FF, GHOST = 0x40EAF6FF;
    static final int GLASS = 0x16FFFFFF, GLASS_ON = 0x30FFFFFF, STROKE = 0x26FFFFFF;
    static final int AMBER = 0xFFFFB300, RED = 0xFFFF4D5E, GREEN = 0xFF36F1A6;
    static final int[] ACCENTS = {0xFF00E5FF, 0xFFB388FF, 0xFFFFC857, 0xFF36F1A6, 0xFFFF5C7A, 0xFFDDEEFF};
    static final String[] ACCENT_NAMES = {"Cyan", "Violet", "Gold", "Emerald", "Crimson", "Ice white"};

    static final int MARGIN_H = 48, MARGIN_V = 27, GAP = 16, RADIUS = 16;
    static final DecelerateInterpolator EASE = new DecelerateInterpolator(2f);

    final Context c;
    final float d;
    int accent;
    boolean anim;

    Ui(Context c, int accentIndex, boolean anim) {
        this.c = c;
        this.d = c.getResources().getDisplayMetrics().density;
        setAccent(accentIndex);
        this.anim = anim;
    }

    void setAccent(int i) { accent = ACCENTS[Math.max(0, Math.min(ACCENTS.length - 1, i))]; }

    int dp(float v) { return Math.round(v * d); }

    static int alpha(int color, int a) { return (color & 0x00FFFFFF) | ((a & 0xFF) << 24); }

    // ------------------------------------------------------------------ text

    TextView text(float sp, int color) {
        TextView t = new TextView(c);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setIncludeFontPadding(true);
        return t;
    }

    TextView text(String s, float sp, int color) {
        TextView t = text(sp, color);
        t.setText(s);
        return t;
    }

    TextView light(String s, float sp, int color) {
        TextView t = text(s, sp, color);
        t.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        return t;
    }

    TextView medium(String s, float sp, int color) {
        TextView t = text(s, sp, color);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    /** Small letter-spaced heading in the accent colour, used above every row. */
    TextView section(String s) {
        TextView t = medium(s.toUpperCase(java.util.Locale.ROOT), 12, alpha(accent, 0xCC));
        t.setLetterSpacing(0.28f);
        t.setSingleLine(true);
        return t;
    }

    TextView title(String s) {
        TextView t = light(s, 26, TEXT);
        t.setLetterSpacing(0.04f);
        return t;
    }

    static void oneLine(TextView t) {
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
    }

    // ------------------------------------------------------------------ shapes

    GradientDrawable glass(float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(radiusDp));
        g.setColor(GLASS);
        g.setStroke(dp(1), STROKE);
        return g;
    }

    GradientDrawable solid(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(radiusDp));
        g.setColor(color);
        return g;
    }

    GradientDrawable gradient(int from, int to, float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{from, to});
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    GradientDrawable ring(float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(radiusDp));
        g.setColor(0);
        g.setStroke(dp(1), STROKE);
        return g;
    }

    // ------------------------------------------------------------------ focus

    interface FocusHook { void onFocus(View v, boolean has); }

    /**
     * Makes a view a focusable card. bg is the fill drawable, ring (optional) is
     * drawn on top (FrameLayout foreground) so the glow is visible over images.
     */
    void card(final View v, final GradientDrawable bg, final GradientDrawable ring, final float scale, final FocusHook hook) {
        v.setFocusable(true);
        v.setClickable(true);
        v.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View view, boolean has) {
                if (bg != null) bg.setColor(has ? GLASS_ON : GLASS);
                GradientDrawable r = ring != null ? ring : bg;
                if (r != null) r.setStroke(dp(has ? 2.5f : 1), has ? accent : STROKE);
                float s = has ? scale : 1f;
                if (anim) {
                    view.animate().scaleX(s).scaleY(s).translationZ(has ? dp(8) : 0).setDuration(140).setInterpolator(EASE).start();
                } else {
                    view.setScaleX(s);
                    view.setScaleY(s);
                }
                if (hook != null) hook.onFocus(view, has);
            }
        });
    }

    /** Pill button with an optional icon. Primary buttons are tinted with the accent. */
    TextView button(String label, String glyph, final boolean primary, View.OnClickListener click) {
        final TextView b = medium(label.toUpperCase(java.util.Locale.ROOT), 13, primary ? TEXT : DIM);
        b.setLetterSpacing(0.14f);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPadding(dp(18), dp(10), dp(20), dp(10));
        oneLine(b);
        if (glyph != null) {
            Glyph g = new Glyph(glyph, primary ? accent : DIM);
            g.setBounds(0, 0, dp(18), dp(18));
            b.setCompoundDrawables(g, null, null, null);
            b.setCompoundDrawablePadding(dp(10));
        }
        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(40));
        final int rest = primary ? alpha(accent, 0x26) : GLASS;
        final int restStroke = primary ? alpha(accent, 0x99) : STROKE;
        bg.setColor(rest);
        bg.setStroke(dp(1), restStroke);
        b.setBackground(bg);
        b.setFocusable(true);
        b.setClickable(true);
        b.setOnClickListener(click);
        b.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean has) {
                bg.setColor(has ? alpha(accent, 0x40) : rest);
                bg.setStroke(dp(has ? 2 : 1), has ? accent : restStroke);
                b.setTextColor(has || primary ? TEXT : DIM);
                float s = has ? 1.06f : 1f;
                if (anim) v.animate().scaleX(s).scaleY(s).setDuration(110).start();
                else { v.setScaleX(s); v.setScaleY(s); }
            }
        });
        return b;
    }

    ImageView glyph(String name, int sizeDp, int color) {
        ImageView iv = new ImageView(c);
        iv.setImageDrawable(new Glyph(name, color));
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return iv;
    }

    /**
     * Standard tile: icon + title + optional subtitle on a glass card. Used by
     * Settings, Store, Files sidebar and dialogs, so they all feel the same.
     */
    FrameLayout tile(String glyph, String title, String subtitle, int widthDp, int heightDp, View.OnClickListener click) {
        FrameLayout f = new FrameLayout(c);
        GradientDrawable bg = glass(RADIUS);
        GradientDrawable ring = ring(RADIUS);
        f.setBackground(bg);
        f.setForeground(ring);
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(14), dp(16), dp(12));
        ImageView ic = glyph(glyph, 26, accent);
        col.addView(ic);
        TextView t = medium(title, 15, TEXT);
        oneLine(t);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        tl.topMargin = dp(10);
        col.addView(t, tl);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView s = text(subtitle, 12, FAINT);
            s.setMaxLines(2);
            s.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(s);
        }
        f.addView(col, new FrameLayout.LayoutParams(-1, -1));
        f.setLayoutParams(new ViewGroup.MarginLayoutParams(dp(widthDp), dp(heightDp)));
        card(f, bg, ring, 1.06f, null);
        if (click != null) f.setOnClickListener(click);
        return f;
    }

    /**
     * Wraps a scrolling panel so its scrolled-away content is cut at its edges. (Rows and
     * columns here let focused cards grow past their bounds, and a child is only clipped
     * when its parent clips.)
     */
    static android.widget.FrameLayout clipped(View v) {
        android.widget.FrameLayout f = new android.widget.FrameLayout(v.getContext());
        f.setClipChildren(true);
        f.addView(v, new android.widget.FrameLayout.LayoutParams(-1, -1));
        return f;
    }

    static void noClip(ViewGroup g) {
        g.setClipChildren(false);
        g.setClipToPadding(false);
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        noClip(l);
        return l;
    }

    LinearLayout col() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        noClip(l);
        return l;
    }

    LinearLayout.LayoutParams lp(int wDp, int hDp) {
        return new LinearLayout.LayoutParams(wDp < 0 ? wDp : dp(wDp), hDp < 0 ? hDp : dp(hDp));
    }

    LinearLayout.LayoutParams lpm(int wDp, int hDp, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = lp(wDp, hDp);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }
}
