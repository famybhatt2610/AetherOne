package com.aether.one;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;

/**
 * Google TV fix: Google TV keeps sending the remote's HOME button to its own
 * launcher even after you choose another default Home app. When this optional
 * service is switched on (Settings > Accessibility), it notices the stock TV
 * home screen opening and brings Aether One to the front instead.
 *
 * It only receives "window changed" events from the stock launcher packages
 * listed in res/xml/home_button_service.xml, never from other apps, and it
 * reads no screen content.
 */
public class HomeButtonService extends AccessibilityService {

    private long last;

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null || e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        if (!getSharedPreferences("aether", MODE_PRIVATE).getBoolean("home_override", true)) return;
        long now = SystemClock.uptimeMillis();
        if (now - last < 1500) return;   // never loop
        last = now;
        Intent i = new Intent(this, MainActivity.class)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try { startActivity(i); } catch (Exception ignored) { }
    }

    @Override public void onInterrupt() { }
}
