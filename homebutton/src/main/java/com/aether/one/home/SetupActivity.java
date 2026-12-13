package com.aether.one.home;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The add-on's only screen. Opening it once also lets newer Android versions (15+)
 * start the HOME-button service, which they don't do for an app that was never opened.
 */
public class SetupActivity extends Activity {

    private TextView status;
    private Button open;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        float d = getResources().getDisplayMetrics().density;
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setBackgroundColor(0xFF05080F);
        int pad = Math.round(48 * d);
        col.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("Aether One Home button");
        title.setTextColor(0xFF00E5FF);
        title.setTextSize(28);
        title.setGravity(Gravity.CENTER);
        col.addView(title);

        status = new TextView(this);
        status.setTextColor(0xFFEAF6FF);
        status.setTextSize(17);
        status.setGravity(Gravity.CENTER);
        status.setLineSpacing(0, 1.25f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Math.round(620 * d), -2);
        lp.topMargin = Math.round(18 * d);
        col.addView(status, lp);

        open = new Button(this);
        open.setAllCaps(false);
        open.setTextSize(18);
        open.setTextColor(Color.BLACK);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF00E5FF);
        bg.setCornerRadius(40 * d);
        open.setBackground(bg);
        open.setPadding(Math.round(32 * d), Math.round(10 * d), Math.round(32 * d), Math.round(10 * d));
        open.setOnClickListener(v -> {
            try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (Exception ignored) { }
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
        bp.topMargin = Math.round(24 * d);
        col.addView(open, bp);
        setContentView(col);
        open.requestFocus();
    }

    @Override protected void onResume() {
        super.onResume();
        boolean on = false;
        try {
            String list = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            on = list != null && list.contains(getPackageName() + "/");
        } catch (Exception ignored) { }
        if (on) {
            status.setText("On. The remote's HOME button now opens Aether One.\n\nTo get the TV's original home screen back, switch it off in Accessibility or uninstall this add-on.");
            open.setText("Accessibility settings");
        } else {
            status.setText("Makes the remote's HOME button open Aether One. It only notices when the TV's own home screen opens; it reads nothing on screen and has no internet access.\n\n"
                    + "Press the button, choose “Aether One Home button” and switch it on.\n\n"
                    + "If the switch is greyed out, Android blocks it for apps installed from a browser or file manager. From a computer run:\n"
                    + "adb shell appops set " + getPackageName() + " ACCESS_RESTRICTED_SETTINGS allow");
            open.setText("Open accessibility settings");
        }
    }
}
