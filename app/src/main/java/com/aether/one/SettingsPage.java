package com.aether.one;

import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;

/**
 * Settings hub, organised like Android TV's own settings: every system screen
 * (network, Bluetooth, display, apps, storage, date, language, accessibility,
 * about/update), accounts and sign-in, cast, updates, customisation and resets.
 * System screens open the TV's own settings, with fallbacks for every TV brand.
 */
final class SettingsPage extends Page {

    static final int W = 200, H = 118;
    private LinearLayout col;

    SettingsPage(MainActivity a) { super(a); }

    @Override String title() { return "Settings"; }

    @Override String glyph() { return "settings"; }

    @Override View build() {
        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        Ui.noClip(sv);
        col = ui.col();
        col.setPadding(0, 0, 0, ui.dp(48));
        sv.addView(col, new FrameLayout.LayoutParams(-1, -2));

        LinearLayout r;

        r = section("Accounts & sign-in");
        r.addView(t("account", "Sign in with Google", "Existing or new email / phone", v -> a.signInGoogle()));
        r.addView(t("user", "Accounts & sync", "Manage your accounts", v -> a.openAny(
                new Intent(Settings.ACTION_SYNC_SETTINGS), new Intent("android.settings.ACCOUNT_SETTINGS"), new Intent(Settings.ACTION_SETTINGS))));
        r.addView(t("chat", "Streaming sign-in", "Netflix, Prime, Hotstar…", v -> a.streamingSignInHelp()));
        r.addView(t("phone", "Set up from phone", "Paste AI keys, city, more", v -> a.withPin(a::openPhoneSetup)));

        r = section("Network & connections");
        r.addView(t("wifi", "Network & Internet", "Wi-Fi, Ethernet", v -> a.openAny(new Intent(Settings.ACTION_WIFI_SETTINGS),
                new Intent(Settings.ACTION_WIRELESS_SETTINGS), new Intent(Settings.ACTION_SETTINGS))));
        r.addView(t("bluetooth", "Bluetooth & remotes", "Pair remotes, speakers", v -> a.openAny(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS),
                new Intent(Settings.ACTION_SETTINGS))));
        r.addView(t("cast", "Cast & mirror", "Phone → TV screen", v -> a.castHelp()));
        r.addView(t("phone", "Show from phone", "Photos & videos, iPhone too", v -> a.showFromPhone()));
        r.addView(t("tv", "Inputs", "HDMI and Live TV", v -> a.openAny(new Intent("android.settings.TV_INPUT_SETTINGS"),
                new Intent("com.android.tv.settings.inputs"), new Intent(Settings.ACTION_SETTINGS))));

        r = section("Device");
        r.addView(t("display", "Display & sound", "Picture, resolution, audio", v -> a.openAny(new Intent(Settings.ACTION_DISPLAY_SETTINGS),
                new Intent(Settings.ACTION_SOUND_SETTINGS), new Intent(Settings.ACTION_SETTINGS))));
        r.addView(t("apps", "Apps", "Permissions, storage, defaults", v -> a.openAny(new Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS),
                new Intent(Settings.ACTION_APPLICATION_SETTINGS), new Intent(Settings.ACTION_SETTINGS))));
        r.addView(t("storage", "Storage", "Free up space", v -> a.openAny(new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
                new Intent(Settings.ACTION_SETTINGS))));
        r.addView(t("clock", "Date & time", "Time zone, 24-hour", v -> a.openAny(new Intent(Settings.ACTION_DATE_SETTINGS), new Intent(Settings.ACTION_SETTINGS))));
        r.addView(t("language", "Language", "TV language", v -> a.openAny(new Intent(Settings.ACTION_LOCALE_SETTINGS), new Intent(Settings.ACTION_SETTINGS))));
        r.addView(t("keyboard", "Keyboard", "On-screen keyboard", v -> a.openAny(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS), new Intent(Settings.ACTION_SETTINGS))));
        r.addView(t("accessibility", "Accessibility", "Captions, text size", v -> a.openAny(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), new Intent(Settings.ACTION_SETTINGS))));
        r.addView(t("moon", "Screen saver", "Ambient mode, sleep", v -> a.openAny(new Intent("android.settings.DREAM_SETTINGS"), new Intent(Settings.ACTION_DISPLAY_SETTINGS))));
        r.addView(t("lock", "Security & restrictions", "Unknown sources, PIN", v -> a.openAny(new Intent(Settings.ACTION_SECURITY_SETTINGS), new Intent(Settings.ACTION_SETTINGS))));
        r.addView(t("dev", "Developer options", "For advanced users", v -> a.openAny(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))));
        r.addView(t("info", "About", "Model, version, network", v -> a.openAny(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS), new Intent(Settings.ACTION_SETTINGS))));
        r.addView(t("settings", "All TV settings", "The TV's full settings", v -> a.openAny(new Intent(Settings.ACTION_SETTINGS))));

        r = section("Updates");
        r.addView(t("update", "Update Aether One", "Check for a new version", v -> a.checkUpdate(true)));
        r.addView(t("download", "System update", "Update the TV software", v -> a.openAny(new Intent("android.settings.SYSTEM_UPDATE_SETTINGS"),
                new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS), new Intent(Settings.ACTION_SETTINGS))));
        r.addView(t("store", "Update apps", "Play Store updates", v -> a.openPlayStoreUpdates()));

        r = section("Customise");
        r.addView(t("bolt", "Theme colour", Ui.ACCENT_NAMES[a.prefs.getInt("accent", 0)], v -> a.pickAccent()));
        r.addView(t("image", "Background", a.backgroundName(), v -> a.pickBackground()));
        r.addView(t("widget", "Home widgets", "Add, remove, reorder", v -> a.addWidgetDialog()));
        r.addView(t("jarvis", "App icons", a.jarvisIcons() ? "J.A.R.V.I.S style" : "Original banners", v -> a.toggleIconStyle()));
        r.addView(t("pointer", "Animations", a.prefs.getBoolean("anim", true) ? "On" : "Off (fastest)", v -> a.toggleAnimations()));
        r.addView(t("clock", "Screensaver", a.prefs.getBoolean("saver", true) ? "Clock after 5 min" : "Off", v -> a.toggleSaver()));

        r = section("Jarvis & home screen");
        r.addView(t("jarvis", "Jarvis & AI", "AI provider, voice, smart home", v -> a.withPin(a::showSetup)));
        r.addView(t("home", "Make default Home", "Use Aether One as TV home", v -> a.askDefaultHome(true)));
        r.addView(t("bolt", "Google TV HOME fix", a.homeServiceOn() ? "On" : "HOME button → Aether One", v -> a.openHomeServiceSettings()));
        r.addView(t("hide", "Hidden apps", a.hidden.size() + " hidden — show again", v -> a.unhideAll()));
        r.addView(t("lock", "PIN lock", a.prefs.getString("pin", "").isEmpty() ? "Off" : "On", v -> a.withPin(a::setPin)));

        r = section("Reset");
        r.addView(t("upload", "Back up Aether", "To USB drive or phone", v -> a.backupSettings()));
        r.addView(t("download", "Restore backup", "After a reset or on a new TV", v -> a.restoreSettings()));
        r.addView(t("trash", "Clear cache", "Free space used by Aether", v -> a.reset("cache")));
        r.addView(t("jarvis", "Reset Jarvis & AI", "Keys, modes, conversation", v -> a.reset("ai")));
        r.addView(t("widget", "Reset home layout", "Widgets, favourites, theme", v -> a.reset("layout")));
        r.addView(t("browser", "Reset browser", "Bookmarks, history, cookies", v -> a.reset("browser")));
        r.addView(t("reset", "Reset Aether One", "Back to first start", v -> a.reset("all")));
        r.addView(t("home", "Original TV home", "Return to Android TV's home", v -> a.returnToOriginalHome()));
        r.addView(t("power", "Factory reset TV", "Restores original Android TV", v -> a.factoryResetTv()));
        return sv;
    }

    private LinearLayout section(String title) {
        col.addView(ui.section(title), ui.lpm(-2, -2, 6, col.getChildCount() == 0 ? 4 : 18, 0, 2));
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        Ui.noClip(hs);
        hs.setPadding(ui.dp(6), ui.dp(10), ui.dp(30), ui.dp(10));
        LinearLayout row = ui.row();
        hs.addView(row);
        col.addView(hs);
        return row;
    }

    private View t(String glyph, String title, String sub, View.OnClickListener l) {
        FrameLayout f = ui.tile(glyph, title, sub, W, H, l);
        f.setLayoutParams(ui.lpm(W, H, 0, 0, Ui.GAP, 0));
        return f;
    }

    /** Rebuilds (after theme or option changes). */
    void refresh() {
        view = null;
        a.reshowPage(this);
    }

    static Intent appDetails(String pkg) {
        return new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg));
    }
}
