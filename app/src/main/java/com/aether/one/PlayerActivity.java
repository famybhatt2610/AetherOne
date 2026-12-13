package com.aether.one;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.VideoView;

import java.io.File;
import java.util.Locale;

/**
 * Built-in video and music player for the file manager.
 * OK / PLAY: pause-resume.  LEFT / RIGHT: back / forward 10 s.  UP: show info.
 * Uses Android's own media engine, so no extra codecs are bundled; for exotic
 * formats the file manager's "Open with" can hand the file to VLC.
 */
public class PlayerActivity extends Activity {

    @Override protected void attachBaseContext(android.content.Context base) { super.attachBaseContext(Fit.wrap(base)); }

    private VideoView video;
    private LinearLayout overlay;
    private TextView title, time;
    private ProgressBar bar;
    private ImageView playIcon;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean audio;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (video != null) {
                int pos = video.getCurrentPosition(), dur = Math.max(1, video.getDuration());
                bar.setMax(dur);
                bar.setProgress(pos);
                time.setText(fmt(pos) + " / " + fmt(dur));
                playIcon.setImageDrawable(new Glyph(video.isPlaying() ? "pause" : "play", 0xFFEAF6FF));
            }
            h.postDelayed(this, 500);
        }
    };

    private final Runnable hide = () -> { if (overlay != null && !audio && video != null && video.isPlaying()) overlay.animate().alpha(0f).setDuration(400).start(); };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String path = getIntent().getStringExtra("path");
        if (path == null) { finish(); return; }
        File f = new File(path);
        audio = "audio".equals(FileOps.kind(f));
        float d = getResources().getDisplayMetrics().density;

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        video = new VideoView(this);
        FrameLayout.LayoutParams vl = new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER);
        root.addView(video, vl);

        if (audio) {
            HoloView holo = new HoloView(this);
            holo.setState(HoloView.SPEAKING);
            holo.setBeam(false);
            root.addView(holo, new FrameLayout.LayoutParams((int) (360 * d), (int) (300 * d), Gravity.CENTER));
        }

        overlay = new LinearLayout(this);
        overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setPadding((int) (48 * d), (int) (20 * d), (int) (48 * d), (int) (28 * d));
        GradientDrawable shade = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xE6000000, 0x00000000});
        overlay.setBackground(shade);
        title = new TextView(this);
        title.setTextColor(0xFFEAF6FF);
        title.setTextSize(20);
        title.setSingleLine(true);
        title.setText(f.getName());
        overlay.addView(title);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        playIcon = new ImageView(this);
        row.addView(playIcon, new LinearLayout.LayoutParams((int) (26 * d), (int) (26 * d)));
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFF00E5FF));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, (int) (6 * d), 1f);
        bl.leftMargin = (int) (16 * d);
        bl.rightMargin = (int) (16 * d);
        row.addView(bar, bl);
        time = new TextView(this);
        time.setTextColor(0xCCEAF6FF);
        time.setTextSize(14);
        row.addView(time);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
        rl.topMargin = (int) (10 * d);
        overlay.addView(row, rl);
        TextView hint = new TextView(this);
        hint.setTextColor(0x80EAF6FF);
        hint.setTextSize(12);
        hint.setText("OK: pause / play    ◀ ▶: 10 seconds    BACK: close");
        overlay.addView(hint);
        root.addView(overlay, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        setContentView(root);

        video.setOnPreparedListener(mp -> { video.start(); showOverlay(); });
        video.setOnCompletionListener(mp -> finish());
        video.setOnErrorListener((mp, what, extra) -> {
            title.setText(f.getName() + "  —  this format isn't supported here. Use Open with → VLC.");
            return true;
        });
        video.setVideoPath(f.getAbsolutePath());
        h.post(tick);
    }

    private void showOverlay() {
        overlay.animate().cancel();
        overlay.setAlpha(1f);
        h.removeCallbacks(hide);
        h.postDelayed(hide, 3500);
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (video == null) return super.onKeyDown(code, e);
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                if (video.isPlaying()) video.pause(); else video.start();
                showOverlay();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY: video.start(); showOverlay(); return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE: video.pause(); showOverlay(); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                video.seekTo(Math.min(video.getDuration(), video.getCurrentPosition() + 10_000)); showOverlay(); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                video.seekTo(Math.max(0, video.getCurrentPosition() - 10_000)); showOverlay(); return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                showOverlay(); return true;
        }
        return super.onKeyDown(code, e);
    }

    private static String fmt(int ms) {
        int s = ms / 1000;
        return s >= 3600 ? String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    @Override protected void onPause() {
        super.onPause();
        if (video != null) video.pause();
    }

    @Override protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (video != null) video.stopPlayback();
        super.onDestroy();
    }

    static boolean unused(View v) { return v == null; }

    static MediaPlayer none() { return null; }
}
