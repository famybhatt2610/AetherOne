package com.aether.one;

import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

/**
 * Jarvis: a large hologram, the conversation (with web sources) and quick
 * suggestions. Typing (ASK) and voice (TALK) both work; answers are spoken.
 */
final class JarvisPage extends Page {

    private HoloView holo;
    private LinearLayout convo;
    private ScrollView convoScroll;
    private TextView status, mode;

    static final String[] SUGGEST = {
            "What's the weather tomorrow?", "25 times 48", "100 USD to INR", "Time in London",
            "Who was APJ Abdul Kalam?", "Tell me a joke", "Netflix kholo", "Draw a neon tiger in the rain",
            "Switch to quiz mode", "Status report"};

    JarvisPage(MainActivity a) { super(a); }

    @Override String title() { return "Jarvis"; }

    @Override String glyph() { return "jarvis"; }

    @Override View build() {
        LinearLayout root = ui.row();
        root.setPadding(0, ui.dp(4), 0, 0);

        // left: hologram + status + actions
        LinearLayout left = ui.col();
        left.setGravity(Gravity.CENTER_HORIZONTAL);
        holo = new HoloView(a);
        holo.setAccent(ui.accent);
        holo.setAnimate(ui.anim);
        left.addView(holo, ui.lp(300, 250));
        status = ui.section(a.brain.name() + "  ·  standby");
        status.setGravity(Gravity.CENTER);
        left.addView(status, ui.lpm(-1, -2, 0, 2, 0, 0));
        mode = ui.text("", 12, Ui.FAINT);
        mode.setGravity(Gravity.CENTER);
        left.addView(mode);
        LinearLayout b1 = ui.row();
        b1.setGravity(Gravity.CENTER);
        b1.addView(ui.button("Talk", "mic", true, v -> a.startTalk()));
        b1.addView(ui.button("Ask", "keyboard", false, v -> a.askTyped()), ui.lpm(-2, -2, 10, 0, 0, 0));
        left.addView(b1, ui.lpm(-1, -2, 0, 14, 0, 0));
        LinearLayout b2 = ui.row();
        b2.setGravity(Gravity.CENTER);
        b2.addView(ui.button("Image", "image_ai", false, v -> a.askImage()));
        b2.addView(ui.button("Mode", "jarvis", false, v -> a.pickMode()), ui.lpm(-2, -2, 10, 0, 0, 0));
        left.addView(b2, ui.lpm(-1, -2, 0, 10, 0, 0));
        LinearLayout b3 = ui.row();
        b3.setGravity(Gravity.CENTER);
        b3.addView(ui.button("AI setup", "settings", false, v -> a.withPin(a::showSetup)));
        b3.addView(ui.button("Clear", "trash", false, v -> { a.clearConversation(); fillConvo(); }), ui.lpm(-2, -2, 10, 0, 0, 0));
        left.addView(b3, ui.lpm(-1, -2, 0, 10, 0, 0));
        root.addView(left, ui.lp(320, -1));

        // right: conversation + suggestions
        LinearLayout right = ui.col();
        right.addView(ui.section("Conversation"), ui.lpm(-2, -2, 4, 6, 0, 6));
        convoScroll = new ScrollView(a);
        convoScroll.setVerticalScrollBarEnabled(false);
        convoScroll.setFocusable(true);   // lets the remote scroll long answers
        convoScroll.setBackground(ui.glass(Ui.RADIUS));
        convo = ui.col();
        convo.setPadding(ui.dp(20), ui.dp(14), ui.dp(20), ui.dp(14));
        convoScroll.addView(convo, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, 0, 1f);
        right.addView(Ui.clipped(convoScroll), cl);
        right.addView(ui.section("Try saying"), ui.lpm(-2, -2, 4, 12, 0, 0));
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        Ui.noClip(hs);
        hs.setPadding(ui.dp(4), ui.dp(8), ui.dp(30), ui.dp(8));
        LinearLayout chips = ui.row();
        for (final String s : SUGGEST) {
            TextView c = ui.button(s, null, false, v -> a.askText(s));
            c.setTextSize(12);
            c.setAllCaps(false);
            c.setText(s);
            chips.addView(c, ui.lpm(-2, -2, 0, 0, 10, 0));
        }
        hs.addView(chips);
        right.addView(hs);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(0, -1, 1f);
        rl.leftMargin = ui.dp(12);
        root.addView(right, rl);
        fillConvo();
        onTick(Page.TICK_JARVIS);
        return root;
    }

    void fillConvo() {
        if (convo == null) return;
        convo.removeAllViews();
        if (a.history.isEmpty()) {
            TextView t = ui.light("Hello, " + a.brain.title() + ". Ask me anything — in English, Hindi or Hinglish.\n\n"
                    + "I can open apps, search the web, convert units and currencies, tell the time anywhere, "
                    + "control your home, set timers and create images.", 17, Ui.DIM);
            t.setLineSpacing(0, 1.2f);
            convo.addView(t);
            return;
        }
        for (MainActivity.Exchange e : a.history) {
            TextView q = ui.text("“" + e.q + "”", 14, Ui.alpha(ui.accent, 0xDD));
            convo.addView(q, ui.lpm(-1, -2, 0, 10, 0, 2));
            TextView r = ui.light(e.a, 17, Ui.TEXT);
            r.setLineSpacing(0, 1.18f);
            convo.addView(r);
            if (e.source != null && !e.source.isEmpty()) {
                TextView s = ui.text("Source: " + e.source, 11, Ui.FAINT);
                convo.addView(s, ui.lpm(-1, -2, 0, 4, 0, 0));
            }
        }
        convoScroll.post(() -> convoScroll.fullScroll(View.FOCUS_DOWN));
    }

    @Override void onTick(int what) {
        if ((what & Page.TICK_JARVIS) == 0 || holo == null) return;
        int s = a.holoState();
        holo.setState(s);
        String[] names = {"standby", "listening", "thinking", "speaking", "alert"};
        status.setText((a.brain.name() + "  ·  " + names[Math.max(0, Math.min(4, s))]).toUpperCase(Locale.ROOT));
        mode.setText("Mode: " + Brain.MODES[a.brain.mode()] + "   ·   AI: " + a.ai.spokenName());
        if (s != HoloView.THINKING) fillConvo();
    }

    @Override void onShow() { if (holo != null) holo.setRunning(true); }

    @Override void onHide() { if (holo != null) holo.setRunning(false); }

    @Override void release() {
        super.release();
        holo = null;
        convo = null;
    }
}
