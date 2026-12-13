package com.aether.one.home;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;

/**
 * Google TV (and some Android TV models) always send the remote's HOME button to
 * their own launcher. This service is told only when one of those launchers opens
 * (see res/xml) and then opens Aether One instead. It can't read the screen and the
 * app has no internet access.
 */
public class HomeButtonService extends AccessibilityService {

    private long last;

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null || e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        long now = SystemClock.uptimeMillis();
        if (now - last < 1500) return;   // never loop
        last = now;
        Intent i = new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .setClassName("com.aether.one", "com.aether.one.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try { startActivity(i); } catch (Exception ignored) { }   // Aether One not installed: do nothing
    }

    @Override public void onInterrupt() { }
}
