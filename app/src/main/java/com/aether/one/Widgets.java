package com.aether.one;

import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.text.InputType;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Home-screen widgets. Each widget is a glass card on the Home row; the row can be
 * customised (add, remove, reorder). Widgets refresh only when Home is visible.
 */
final class Widgets {

    static final String[] IDS = {"clock", "weather", "jarvis", "system", "quick", "timers", "calendar", "note", "worldclock", "tip"};
    static final String[] NAMES = {"Clock", "Weather", "Jarvis hologram", "System status", "Quick settings", "Timers & reminders",
            "Calendar", "Sticky note", "World clock", "Tip of the day"};
    static final String DEFAULT = "clock,weather,jarvis,system,quick";
    static final int HEIGHT = 156;

    static String name(String id) {
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return NAMES[i];
        return id;
    }

    /** One widget instance on screen. */
    abstract static class W {
        final MainActivity a;
        final Ui ui;
        final String id;
        FrameLayout card;
        GradientDrawable bg, ring;

        W(MainActivity a, String id) { this.a = a; this.ui = a.ui; this.id = id; }

        abstract int widthDp();

        abstract View content();

        void update(int what) { }

        /** OK pressed on the widget. */
        void click() { }

        /** Extra configuration (shown in the widget's menu), or null. */
        String configLabel() { return null; }

        void configure() { }

        View build() {
            card = new FrameLayout(a);
            bg = ui.gradient(Ui.alpha(ui.accent, 0x14), 0x0DFFFFFF, Ui.RADIUS);
            bg.setStroke(ui.dp(1), Ui.STROKE);
            ring = ui.ring(Ui.RADIUS);
            card.setBackground(bg);
            card.setForeground(ring);
            View c = content();
            card.addView(c, new FrameLayout.LayoutParams(-1, -1));
            ui.card(card, null, ring, 1.04f, null);
            card.setOnClickListener(v -> click());
            card.setOnLongClickListener(v -> { a.homeWidgetMenu(this); return true; });
            update(0xFFFF);
            return card;
        }
    }

    static W create(MainActivity a, String id) {
        switch (id) {
            case "clock": return new Clock(a);
            case "weather": return new Weather(a);
            case "jarvis": return new Jarvis(a);
            case "system": return new SystemW(a);
            case "quick": return new Quick(a);
            case "timers": return new Timers(a);
            case "calendar": return new CalendarW(a);
            case "note": return new Note(a);
            case "worldclock": return new WorldClock(a);
            case "tip": return new Tip(a);
            default: return null;
        }
    }

    // ================================================================== clock

    static final class Clock extends W {
        HudView hud;
        TextView date, day, greet;

        Clock(MainActivity a) { super(a, "clock"); }

        @Override int widthDp() { return 340; }

        @Override View content() {
            LinearLayout r = ui.row();
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(ui.dp(10), 0, ui.dp(16), 0);
            hud = new HudView(a);
            hud.setAnimate(false);
            hud.setName("");
            hud.setSub("");
            r.addView(hud, ui.lp(136, 136));
            LinearLayout col = ui.col();
            day = ui.section("");
            date = ui.light("", 24, Ui.TEXT);
            greet = ui.text("", 13, Ui.FAINT);
            Ui.oneLine(date);
            Ui.oneLine(greet);
            col.addView(day);
            col.addView(date);
            col.addView(greet);
            LinearLayout.LayoutParams lp = ui.lp(0, -2);
            lp.weight = 1;
            lp.leftMargin = ui.dp(10);
            r.addView(col, lp);
            return r;
        }

        @Override void update(int what) {
            if ((what & Page.TICK_MINUTE) == 0) return;
            Date now = new Date();
            String p = DateFormat.is24HourFormat(a) ? "HH:mm" : "h:mm";
            hud.setTime(new SimpleDateFormat(p, Locale.getDefault()).format(now));
            hud.setStats(a.memUsed, a.stoUsed);
            hud.setName(new SimpleDateFormat("EEE", Locale.getDefault()).format(now));
            day.setText(new SimpleDateFormat("EEEE", Locale.getDefault()).format(now).toUpperCase(Locale.getDefault()));
            date.setText(new SimpleDateFormat("d MMMM", Locale.getDefault()).format(now));
            greet.setText(a.brain.greetingShort());
        }

        @Override void click() { a.ambient(); }
    }

    // ================================================================== weather

    static final class Weather extends W {
        android.widget.ImageView icon;
        TextView temp, cond, city, range;
        LinearLayout days;

        Weather(MainActivity a) { super(a, "weather"); }

        @Override int widthDp() { return 370; }

        @Override View content() {
            LinearLayout col = ui.col();
            col.setPadding(ui.dp(18), ui.dp(14), ui.dp(16), ui.dp(10));
            LinearLayout top = ui.row();
            top.setGravity(Gravity.CENTER_VERTICAL);
            icon = ui.glyph("sun", 50, ui.accent);
            top.addView(icon);
            temp = ui.light("--°", 40, Ui.TEXT);
            top.addView(temp, ui.lpm(-2, -2, 12, 0, 0, 0));
            LinearLayout info = ui.col();
            cond = ui.medium("Weather", 14, Ui.TEXT);
            city = ui.text("Add your city in Settings", 12, Ui.FAINT);
            range = ui.text("", 12, Ui.FAINT);
            Ui.oneLine(cond); Ui.oneLine(city); Ui.oneLine(range);
            info.addView(cond); info.addView(city); info.addView(range);
            LinearLayout.LayoutParams il = ui.lp(0, -2);
            il.weight = 1;
            il.leftMargin = ui.dp(14);
            top.addView(info, il);
            col.addView(top);
            days = ui.row();
            col.addView(days, ui.lpm(-1, -2, 0, 8, 0, 0));
            return col;
        }

        @Override void update(int what) {
            if ((what & (Page.TICK_WEATHER | Page.TICK_MINUTE)) == 0) return;
            com.aether.one.Weather w = a.weather;
            if (!w.configured()) {
                cond.setText("Weather");
                city.setText("Press OK to add your city");
                temp.setText("--°");
                range.setText("");
                days.removeAllViews();
                return;
            }
            if (w.code < 0) { city.setText(w.shortText.isEmpty() ? "Loading…" : w.shortText); return; }
            icon.setImageDrawable(new Glyph(com.aether.one.Weather.glyph(w.code), ui.accent));
            temp.setText(w.temp + "°");
            cond.setText(cap(com.aether.one.Weather.describe(w.code)));
            city.setText(w.place);
            range.setText("H " + w.hi + "°  ·  L " + w.lo + "°");
            days.removeAllViews();
            if (w.dName != null) {
                for (int i = 1; i < w.dName.length && i <= 3; i++) {
                    LinearLayout d = ui.row();
                    d.setGravity(Gravity.CENTER_VERTICAL);
                    d.addView(ui.glyph(com.aether.one.Weather.glyph(w.dCode[i]), 16, Ui.DIM));
                    TextView t = ui.text(" " + w.dName[i] + " " + w.dMax[i] + "°/" + w.dMin[i] + "°", 12, Ui.DIM);
                    d.addView(t);
                    days.addView(d, ui.lpm(-2, -2, 0, 0, 14, 0));
                }
            }
        }

        @Override void click() {
            if (!a.weather.configured()) a.askCity();
            else a.askText("what is the weather forecast");
        }

        @Override String configLabel() { return "Change city"; }

        @Override void configure() { a.askCity(); }
    }

    static String cap(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    // ================================================================== jarvis

    static final class Jarvis extends W {
        HoloView holo;
        TextView state, last;

        Jarvis(MainActivity a) { super(a, "jarvis"); }

        @Override int widthDp() { return 380; }

        @Override View content() {
            LinearLayout r = ui.row();
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(ui.dp(4), 0, ui.dp(16), 0);
            holo = new HoloView(a);
            holo.setAccent(ui.accent);
            holo.setAnimate(ui.anim);
            holo.setStillWhenIdle(true);
            r.addView(holo, ui.lp(140, 150));
            LinearLayout col = ui.col();
            state = ui.section(a.brain.name() + "  ·  standby");
            last = ui.light("Press OK to talk.\nHindi, English or Hinglish.", 15, Ui.TEXT);
            last.setMaxLines(3);
            last.setEllipsize(android.text.TextUtils.TruncateAt.END);
            col.addView(state);
            col.addView(last, ui.lpm(-1, -2, 0, 6, 0, 0));
            LinearLayout.LayoutParams lp = ui.lp(0, -2);
            lp.weight = 1;
            r.addView(col, lp);
            return r;
        }

        @Override void update(int what) {
            if ((what & Page.TICK_JARVIS) == 0) return;
            int s = a.holoState();
            holo.setState(s);
            String[] names = {"standby", "listening", "thinking", "speaking", "alert"};
            state.setText((a.brain.name() + "  ·  " + names[Math.max(0, Math.min(4, s))]).toUpperCase(Locale.ROOT));
            if (a.lastReply != null && !a.lastReply.isEmpty()) last.setText(a.lastReply);
        }

        @Override void click() { a.startTalk(); }
    }

    // ================================================================== system

    static final class SystemW extends W {
        ProgressBar mem, sto;
        TextView memT, stoT, net, app;

        SystemW(MainActivity a) { super(a, "system"); }

        @Override int widthDp() { return 290; }

        @Override View content() {
            LinearLayout col = ui.col();
            col.setPadding(ui.dp(18), ui.dp(14), ui.dp(18), ui.dp(10));
            col.addView(ui.section("System"));
            memT = ui.text("Memory", 12, Ui.DIM);
            col.addView(memT, ui.lpm(-1, -2, 0, 8, 0, 2));
            mem = bar();
            col.addView(mem, ui.lp(-1, 6));
            stoT = ui.text("Storage", 12, Ui.DIM);
            col.addView(stoT, ui.lpm(-1, -2, 0, 8, 0, 2));
            sto = bar();
            col.addView(sto, ui.lp(-1, 6));
            net = ui.text("", 12, Ui.FAINT);
            app = ui.text("", 12, Ui.FAINT);
            col.addView(net, ui.lpm(-1, -2, 0, 8, 0, 0));
            col.addView(app);
            return col;
        }

        ProgressBar bar() {
            ProgressBar p = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
            p.setMax(100);
            p.setProgressTintList(android.content.res.ColorStateList.valueOf(ui.accent));
            p.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x33FFFFFF));
            return p;
        }

        @Override void update(int what) {
            if ((what & (Page.TICK_STATS | Page.TICK_MINUTE)) == 0) return;
            int m = a.memUsed < 0 ? 0 : Math.round(a.memUsed * 100), s = a.stoUsed < 0 ? 0 : Math.round(a.stoUsed * 100);
            mem.setProgress(m);
            sto.setProgress(s);
            memT.setText("TV memory  " + m + "%");
            stoT.setText("Storage  " + s + "%");
            net.setText("Network  " + a.netName());
            app.setText("Aether One RAM  " + (a.appRamMb > 0 ? a.appRamMb + " MB" : "…"));
        }

        @Override void click() { a.askText("status report"); }
    }

    // ================================================================== quick settings

    static final class Quick extends W {
        Quick(MainActivity a) { super(a, "quick"); }

        @Override int widthDp() { return 330; }

        @Override View content() {
            LinearLayout col = ui.col();
            col.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(10));
            col.addView(ui.section("Quick settings"));
            GridLayout g = new GridLayout(a);
            g.setColumnCount(2);
            Ui.noClip(g);
            g.addView(mini("wifi", "Wi-Fi", () -> a.openAny(new Intent(Settings.ACTION_WIFI_SETTINGS))));
            g.addView(mini("bluetooth", "Bluetooth", () -> a.openAny(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS))));
            g.addView(mini("cast", "Cast", () -> a.castHelp()));
            g.addView(mini("settings", "Settings", () -> a.showPage(MainActivity.PAGE_SETTINGS, true)));
            col.addView(g, ui.lpm(-1, -2, 0, 8, 0, 0));
            return col;
        }

        View mini(String glyph, String label, final Runnable r) {
            TextView b = ui.button(label, glyph, false, v -> r.run());
            b.setTextSize(11);
            b.setPadding(ui.dp(12), ui.dp(7), ui.dp(12), ui.dp(7));
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = ui.dp(140);
            lp.setMargins(0, 0, ui.dp(8), ui.dp(8));
            b.setLayoutParams(lp);
            b.setOnLongClickListener(v -> { a.homeWidgetMenu(this); return true; });
            return b;
        }

        @Override View build() {
            View v = super.build();
            // the inner buttons take focus; the card itself should not
            card.setFocusable(false);
            card.setClickable(false);
            return v;
        }
    }

    // ================================================================== timers

    static final class Timers extends W {
        TextView list;

        Timers(MainActivity a) { super(a, "timers"); }

        @Override int widthDp() { return 300; }

        @Override View content() {
            LinearLayout col = ui.col();
            col.setPadding(ui.dp(18), ui.dp(14), ui.dp(16), ui.dp(10));
            col.addView(ui.section("Timers"));
            list = ui.light("", 15, Ui.TEXT);
            list.setLineSpacing(0, 1.15f);
            col.addView(list, ui.lpm(-1, -2, 0, 8, 0, 0));
            return col;
        }

        @Override void update(int what) {
            if ((what & (Page.TICK_SECOND | Page.TICK_MINUTE)) == 0) return;
            List<MainActivity.TimerItem> t = a.timers;
            if (t.isEmpty()) { list.setText("No timers.\nPress OK to set one, or say\n“timer 10 minutes”."); return; }
            StringBuilder sb = new StringBuilder();
            long now = System.currentTimeMillis();
            for (int i = 0; i < t.size() && i < 3; i++) {
                MainActivity.TimerItem it = t.get(i);
                long left = Math.max(0, it.due - now) / 1000;
                if (sb.length() > 0) sb.append('\n');
                sb.append(String.format(Locale.US, "%d:%02d", left / 60, left % 60)).append("  ")
                        .append(it.what.isEmpty() ? "Timer" : it.what);
            }
            if (t.size() > 3) sb.append("\n+").append(t.size() - 3).append(" more");
            list.setText(sb);
        }

        @Override void click() {
            final EditText e = new EditText(a);
            e.setInputType(InputType.TYPE_CLASS_NUMBER);
            e.setHint("Minutes, e.g. 10");
            a.dialog().setTitle("NEW TIMER").setView(a.wrap(e))
                    .setPositiveButton("Start", (d, w) -> {
                        try {
                            int m = Integer.parseInt(e.getText().toString().trim());
                            if (m > 0 && m <= 24 * 60) a.schedule(m * 60_000L, "");
                        } catch (NumberFormatException ignored) { }
                    })
                    .setNeutralButton("Cancel all", (d, w) -> a.cancelTimers())
                    .setNegativeButton("Close", null).show();
        }
    }

    // ================================================================== calendar

    static final class CalendarW extends W {
        TextView month;
        GridLayout grid;

        CalendarW(MainActivity a) { super(a, "calendar"); }

        @Override int widthDp() { return 290; }

        @Override View content() {
            LinearLayout col = ui.col();
            col.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(8));
            month = ui.section("");
            col.addView(month);
            grid = new GridLayout(a);
            grid.setColumnCount(7);
            col.addView(grid, ui.lpm(-1, -2, 0, 4, 0, 0));
            return col;
        }

        @Override void update(int what) {
            if ((what & Page.TICK_MINUTE) == 0) return;
            Calendar c = Calendar.getInstance();
            int today = c.get(Calendar.DAY_OF_MONTH);
            month.setText(new SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(c.getTime()).toUpperCase(Locale.getDefault()));
            grid.removeAllViews();
            String[] heads = {"S", "M", "T", "W", "T", "F", "S"};
            for (String h : heads) grid.addView(cell(h, Ui.FAINT, false));
            c.set(Calendar.DAY_OF_MONTH, 1);
            int first = c.get(Calendar.DAY_OF_WEEK) - 1, max = c.getActualMaximum(Calendar.DAY_OF_MONTH);
            for (int i = 0; i < first; i++) grid.addView(cell("", Ui.FAINT, false));
            for (int dd = 1; dd <= max; dd++) grid.addView(cell(String.valueOf(dd), dd == today ? 0xFF000000 : Ui.DIM, dd == today));
        }

        TextView cell(String s, int color, boolean today) {
            TextView t = ui.text(s, 10, color);
            t.setGravity(Gravity.CENTER);
            if (today) {
                t.setBackground(ui.solid(ui.accent, 10));
                t.setTypeface(Typeface.DEFAULT_BOLD);
            }
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = ui.dp(34);
            lp.height = ui.dp(15);
            t.setLayoutParams(lp);
            return t;
        }
    }

    // ================================================================== note

    static final class Note extends W {
        TextView text;

        Note(MainActivity a) { super(a, "note"); }

        @Override int widthDp() { return 290; }

        @Override View content() {
            LinearLayout col = ui.col();
            col.setPadding(ui.dp(18), ui.dp(14), ui.dp(16), ui.dp(10));
            col.addView(ui.section("Note"));
            text = ui.light("", 16, Ui.TEXT);
            text.setMaxLines(4);
            text.setEllipsize(android.text.TextUtils.TruncateAt.END);
            col.addView(text, ui.lpm(-1, -2, 0, 8, 0, 0));
            return col;
        }

        @Override void update(int what) {
            String n = a.prefs.getString("note", "");
            text.setText(n.isEmpty() ? "Press OK to write a note." : n);
        }

        @Override void click() {
            final EditText e = new EditText(a);
            e.setText(a.prefs.getString("note", ""));
            e.setMinLines(3);
            e.setHint("Shopping list, Wi-Fi password for guests, ...");
            a.dialog().setTitle("STICKY NOTE").setView(a.wrap(e))
                    .setPositiveButton("Save", (d, w) -> { a.prefs.edit().putString("note", e.getText().toString().trim()).apply(); update(0xFFFF); })
                    .setNegativeButton("Cancel", null).show();
        }
    }

    // ================================================================== world clock

    static final String[] CITIES = {"London", "New York", "Dubai", "Singapore", "Tokyo", "Sydney", "Paris", "Toronto",
            "Los Angeles", "Hong Kong", "Kathmandu", "Dhaka", "Riyadh", "Doha", "Moscow", "Berlin", "Johannesburg", "Sao Paulo", "Kolkata"};
    static final String[] ZONES = {"Europe/London", "America/New_York", "Asia/Dubai", "Asia/Singapore", "Asia/Tokyo", "Australia/Sydney",
            "Europe/Paris", "America/Toronto", "America/Los_Angeles", "Asia/Hong_Kong", "Asia/Kathmandu", "Asia/Dhaka", "Asia/Riyadh",
            "Asia/Qatar", "Europe/Moscow", "Europe/Berlin", "Africa/Johannesburg", "America/Sao_Paulo", "Asia/Kolkata"};

    static final class WorldClock extends W {
        TextView t1, t2, c1, c2;

        WorldClock(MainActivity a) { super(a, "worldclock"); }

        @Override int widthDp() { return 300; }

        @Override View content() {
            LinearLayout col = ui.col();
            col.setPadding(ui.dp(18), ui.dp(14), ui.dp(16), ui.dp(10));
            col.addView(ui.section("World clock"));
            c1 = ui.text("", 12, Ui.FAINT); t1 = ui.light("", 24, Ui.TEXT);
            c2 = ui.text("", 12, Ui.FAINT); t2 = ui.light("", 24, Ui.TEXT);
            col.addView(c1, ui.lpm(-1, -2, 0, 6, 0, 0)); col.addView(t1);
            col.addView(c2, ui.lpm(-1, -2, 0, 4, 0, 0)); col.addView(t2);
            return col;
        }

        @Override void update(int what) {
            if ((what & Page.TICK_MINUTE) == 0) return;
            int i1 = a.prefs.getInt("wc1", 0), i2 = a.prefs.getInt("wc2", 1);
            show(c1, t1, i1);
            show(c2, t2, i2);
        }

        void show(TextView c, TextView t, int i) {
            i = Math.max(0, Math.min(CITIES.length - 1, i));
            SimpleDateFormat f = new SimpleDateFormat(DateFormat.is24HourFormat(a) ? "HH:mm  EEE" : "h:mm a  EEE", Locale.getDefault());
            f.setTimeZone(TimeZone.getTimeZone(ZONES[i]));
            c.setText(CITIES[i].toUpperCase(Locale.ROOT));
            t.setText(f.format(new Date()));
        }

        @Override void click() { configure(); }

        @Override String configLabel() { return "Choose cities"; }

        @Override void configure() {
            a.dialog().setTitle("FIRST CITY").setSingleChoiceItems(CITIES, a.prefs.getInt("wc1", 0), (d, i) -> {
                a.prefs.edit().putInt("wc1", i).apply();
                d.dismiss();
                a.dialog().setTitle("SECOND CITY").setSingleChoiceItems(CITIES, a.prefs.getInt("wc2", 1), (d2, j) -> {
                    a.prefs.edit().putInt("wc2", j).apply();
                    d2.dismiss();
                    update(0xFFFF);
                }).show();
            }).show();
        }
    }

    // ================================================================== tip of the day

    static final String[] TIPS = {
            "Hold OK (or press MENU) on any app to pin it to Favourites, hide it or uninstall it.",
            "Say “Netflix kholo” or “Open YouTube” to open apps by voice.",
            "Press PHONE in Settings to type keys and settings comfortably on your phone.",
            "Files → Phone transfer lets you send photos and videos from your phone to the TV.",
            "Ask Jarvis maths: “what is 18% of 2499” or “25 times 48”.",
            "Convert anything: “10 km in miles”, “100 USD to INR”.",
            "“Time in London” shows the time anywhere in the world.",
            "Change the accent colour in Settings → Customize to give the whole TV a new look.",
            "The Browser has a mouse pointer: move it with the arrows and press OK to click.",
            "Long-press a widget to move it, remove it or change its settings.",
            "Say “draw a dragon over Mumbai” and Jarvis paints it for you.",
            "Switch Jarvis to Teacher, Storyteller, Chef or Quiz mode for something different.",
            "Turn off Animations in Settings → Customize for the lightest, fastest mode.",
            "Settings → Reset lets you reset just one part (AI, layout, browser) without losing the rest."};

    static final class Tip extends W {
        TextView text;

        Tip(MainActivity a) { super(a, "tip"); }

        @Override int widthDp() { return 360; }

        @Override View content() {
            LinearLayout col = ui.col();
            col.setPadding(ui.dp(18), ui.dp(14), ui.dp(16), ui.dp(10));
            LinearLayout head = ui.row();
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.addView(ui.glyph("bulb", 18, ui.accent));
            head.addView(ui.section("  Tip of the day"));
            col.addView(head);
            text = ui.light("", 16, Ui.TEXT);
            text.setMaxLines(4);
            col.addView(text, ui.lpm(-1, -2, 0, 8, 0, 0));
            return col;
        }

        @Override void update(int what) {
            if ((what & Page.TICK_MINUTE) == 0) return;
            int day = Calendar.getInstance().get(Calendar.DAY_OF_YEAR);
            int i = (day + a.prefs.getInt("tip_shift", 0)) % TIPS.length;
            text.setText(TIPS[i]);
        }

        @Override void click() {
            a.prefs.edit().putInt("tip_shift", a.prefs.getInt("tip_shift", 0) + 1).apply();
            update(0xFFFF);
        }
    }
}
