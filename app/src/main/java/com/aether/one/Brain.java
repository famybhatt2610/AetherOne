package com.aether.one;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.text.format.DateFormat;

import org.json.JSONObject;

import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The assistant's brain.
 *  1. Instant offline commands in English, Hindi and Hinglish: apps, volume,
 *     time, weather, timers, reminders, YouTube, settings, smart home, modes.
 *  2. Everything else goes to the selected AI (Claude, ChatGPT, Gemini, ...).
 *     The AI can act by adding [[command]] tags, which run through step 1.
 * handle() blocks on the network: call it from one background thread.
 */
final class Brain {

    static final String[] MODES = {"Assistant", "Translator", "Teacher", "Storyteller", "Movie guide", "Chef", "Quiz master"};
    private static final String[] MODE_RULES = {
            "",
            "MODE: TRANSLATOR. Translate whatever the user says: Hindi or Hinglish into natural English, and English into natural Hindi written in Devanagari. Reply with ONLY the translation.",
            "MODE: TEACHER. Explain clearly and simply like a patient teacher, with one small example, in under five short sentences. Then ask one quick question to check understanding.",
            "MODE: STORYTELLER. Tell short, gentle, imaginative stories suitable for children, about 120 words, with a warm ending. Then ask what the next story should be about.",
            "MODE: MOVIE GUIDE. Recommend what to watch based on the user's mood: two or three titles with one line each, and which installed app may have it. Offer to open that app.",
            "MODE: CHEF. Help the user cook: suggest dishes from the ingredients they mention and give short spoken steps, a few at a time. Indian home cooking is welcome.",
            "MODE: QUIZ MASTER. Run a fun trivia quiz by voice: one multiple-choice question at a time with options A to D. Say if the answer was right, keep score, then ask the next."
    };
    private static final Pattern CMD = Pattern.compile("\\[\\[\\s*(.+?)\\s*\\]\\]");

    static final class Reply {
        final String text, image, source;
        Reply(String text, String image, String source) { this.text = text; this.image = image; this.source = source; }
    }

    interface Host {
        List<App> apps();
        void launch(App a);
        void open(Intent i);
        Context context();
        String statusReport();
        String weatherReport();
        /** Today's weather if already known, else "" (no network, never asks the user). */
        String weatherBrief();
        void schedule(long ms, String what);
        int cancelTimers();
        void modeChanged(int mode);
        void ambient();
        /** Opens the built-in browser with a URL or a search (null = start page). */
        void openBrowser(String urlOrQuery);
        /** Shows a launcher page (MainActivity.PAGE_*). */
        void openPage(int page);
        /** Opens an app's Play Store page (or the Store); returns the spoken reply. */
        String storeGet(String name);
        /** Opens a system settings screen by key ("bluetooth", "display", ...). */
        boolean openSetting(String key);
        void castHelp();
        void signIn();
        /** Weather for today (0) or a following day (1, 2...). */
        String weatherDay(int offset);
    }

    private final Host host;
    private final SharedPreferences prefs;
    private final SmartHome home;
    private final Ai ai;
    private final List<JSONObject> history = new ArrayList<>();
    private int mode;
    private String pendingImage, source;

    Brain(Host host, SharedPreferences prefs, SmartHome home, Ai ai) {
        this.host = host; this.prefs = prefs; this.home = home; this.ai = ai;
        mode = Math.max(0, Math.min(MODES.length - 1, prefs.getInt("mode", 0)));
    }

    Reply handle(String raw) {
        pendingImage = null;
        source = null;
        String r = mode == 1 ? null : smart(raw);
        if (r == null) r = local(raw, true);
        if (r == null) r = askAi(raw);
        return new Reply(r, pendingImage, source);
    }

    /** Instant built-in skills: calculator, units, currency, world time. */
    private String smart(String raw) {
        String t = norm(raw);
        String r = Smart.calc(t);
        if (r == null) r = Smart.units(t);
        if (r == null) r = Smart.worldTime(t);
        if (r == null) r = Smart.currency(t);
        return r;
    }

    int mode() { return mode; }

    void setMode(int m) {
        mode = Math.max(0, Math.min(MODES.length - 1, m));
        prefs.edit().putInt("mode", mode).apply();
        history.clear();
        host.modeChanged(mode);
    }

    void forget() { history.clear(); }

    String title() { return prefs.getString("title", "sir").trim(); }
    String name() { return prefs.getString("name", "Jarvis").trim(); }

    String greetingShort() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String part = h < 5 ? "evening" : h < 12 ? "morning" : h < 17 ? "afternoon" : "evening";
        return "Good " + part + ", " + title() + ".";
    }

    String greeting() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String part = h < 5 ? "evening" : h < 12 ? "morning" : h < 17 ? "afternoon" : "evening";
        return "Good " + part + ", " + title() + ". All systems are online.";
    }

    // ================================================================ local engine

    /** Spoken reply, "" for silent success, or null = not understood (send to AI). */
    String local(String raw, boolean fromUser) {
        String t = norm(raw);
        if (t.isEmpty()) return fromUser ? "Yes, " + title() + "?" : "";
        Matcher m;

        if (t.matches("(stop|cancel|never ?mind|nothing|that's all|thats all|standby|bas|ruko|chup|रुको|बस)")) return "Standing by.";

        // ---- modes
        m = Pattern.compile("^(?:switch to |change to |go to |start |activate |enable )?(?:the )?(.+?) mode(?: on| karo| chalu karo| lagao)?$").matcher(t);
        if (m.find()) { int i = modeIndex(m.group(1)); if (i >= 0) { setMode(i); return MODES[i] + " mode, " + title() + "."; } }
        m = Pattern.compile("^(?:switch|change) to (?:the )?(.+)$").matcher(t);
        if (m.find()) { int i = modeIndex(m.group(1)); if (i >= 0) { setMode(i); return MODES[i] + " mode, " + title() + "."; } }

        // In translator mode, everything else is translated by the AI.
        if (mode == 1 && fromUser) return null;

        // ---- AI images
        m = Pattern.compile("^(?:generate|create|make|draw|paint|show me|imagine|design)(?: me)?(?: an?| the| some)? ?(?:image|picture|photo|drawing|painting|art|artwork|wallpaper|poster)s? (?:of |about |showing |with )?(.+)$").matcher(t);
        if (m.find()) return image(m.group(1));
        m = Pattern.compile("^(?:image|picture|draw|imagine|paint):? (.+)$").matcher(t);
        if (m.find()) return image(m.group(1));
        m = Pattern.compile("^(.+?) (?:ki|ka|ke) (?:photo|image|tasveer|tasvir|picture|chitra|wallpaper) (?:banao|bana do|dikhao|banaiye)$").matcher(t);
        if (m.find()) return image(m.group(1));

        // ---- timers & reminders
        if (t.matches("(cancel|stop|clear|delete) (all )?(the )?(timers?|reminders?|alarms?)|(timer|reminder) (cancel|band) karo")) {
            int n = host.cancelTimers();
            return n == 0 ? "There are no timers running." : "Cancelled " + n + (n == 1 ? " timer." : " timers.");
        }
        m = Pattern.compile("^remind(?: me)? (?:in |after )?(\\d+) ?(seconds?|secs?|minutes?|mins?|hours?|hrs?) (?:to |about |that )?(.+)$").matcher(t);
        if (m.find()) return timer(m.group(1), m.group(2), m.group(3));
        m = Pattern.compile("^(?:set (?:a |an )?)?(?:timer|alarm) (?:for |of )?(\\d+) ?(seconds?|secs?|minutes?|mins?|hours?|hrs?)$").matcher(t);
        if (m.find()) return timer(m.group(1), m.group(2), "");
        m = Pattern.compile("^(?:set )?(?:a )?(\\d+) ?(seconds?|secs?|minutes?|mins?|hours?|hrs?|ghante?|ghanta|minat) (?:ka |ki |का |की )?(?:timer|alarm)(?: lagao| set karo| laga do)?$").matcher(t);
        if (m.find()) return timer(m.group(1), m.group(2), "");

        // ---- YouTube
        m = Pattern.compile("^(?:search|find|play|look up|show) (?:for )?(.+?) on youtube$").matcher(t);
        if (m.find()) return youtube(m.group(1));
        m = Pattern.compile("^(?:search )?youtube (?:pe |par |for |on )?(.+?)(?: (?:chalao|lagao|search karo|dikhao))?$").matcher(t);
        if (m.find() && !m.group(1).matches("(kholo|open|chalao|khol do|open karo)")) return youtube(m.group(1));
        m = Pattern.compile("^(.+?) youtube (?:pe|par) (?:chalao|lagao|dikhao|search karo)$").matcher(t);
        if (m.find()) return youtube(m.group(1));

        // ---- volume (English + Hinglish + Hindi)
        if (t.matches("(volume up|louder|turn (it )?up( the volume)?|increase (the )?volume|raise (the )?volume)")
                || t.matches("(volume|awaaz|aawaz|awaz|आवाज़|आवाज) ?(badhao|badha do|tez karo|upar karo|increase karo|बढ़ाओ|बढ़ा दो|तेज़ करो|तेज करो)"))
        { vol(1); return ""; }
        if (t.matches("(volume down|quieter|softer|turn (it )?down( the volume)?|decrease (the )?volume|lower (the )?volume)")
                || t.matches("(volume|awaaz|aawaz|awaz|आवाज़|आवाज) ?(kam karo|kam kar do|ghatao|dheere karo|neeche karo|कम करो|कम कर दो|धीरे करो)"))
        { vol(-1); return ""; }
        if (t.matches("(mute|silence|mute (the )?(tv|sound|volume|audio))|(awaaz|aawaz|awaz|sound|volume|आवाज़|आवाज) (band karo|band kar do|mute karo|बंद करो)|mute karo"))
        { mute(true); return ""; }
        if (t.matches("unmute( (the )?(tv|sound|volume|audio))?|(awaaz|aawaz|awaz|sound|आवाज़|आवाज) (chalu karo|wapas lao|चालू करो)|unmute karo"))
        { mute(false); return "Sound restored."; }
        m = Pattern.compile("^(?:set )?(?:the )?(?:volume|awaaz) (?:to |at |ko )?(\\d{1,3})(?: percent| %|%| par| pe| karo| kar do)*$").matcher(t);
        if (m.find()) { int p = Math.min(100, Integer.parseInt(m.group(1))); setVol(p); return "Volume " + p + " percent."; }

        // ---- time / date / weather / status
        if (t.matches("(what time is it|what's the time|whats the time|what is the time|time|tell me the time|current time)( now)?|(kitne baje hai|kitne baje hain|kitna baja hai|time kya hai|time kya hua|samay kya hai|टाइम क्या है|कितने बजे हैं|कितने बजे है|समय क्या है)"))
            return "It's " + clock() + ".";
        if (t.matches("(what's the date|whats the date|what is the date|what day is it|today's date|todays date|date)( today)?|(aaj kya date hai|aaj ki date|aaj kaun sa din hai|आज क्या तारीख है|आज कौन सा दिन है)"))
            return "Today is " + new SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(new Date()) + ".";
        if (t.matches(".*(tomorrow|kal ka mausam|kal mausam|कल का मौसम).*") && (t.contains("weather") || t.contains("mausam") || t.contains("मौसम") || t.contains("forecast") || t.contains("rain") || t.contains("baarish")))
            return host.weatherDay(1);
        if (t.startsWith("weather") || t.contains("the weather") || t.contains("temperature outside") || t.equals("temperature")
                || t.contains("mausam") || t.contains("मौसम") || t.contains("forecast"))
            return host.weatherReport();
        if (t.matches("(status|status report|system status|systems? check|diagnostics|run diagnostics|system report|report|system kaisa hai)"))
            return host.statusReport();
        if (t.matches("(screensaver|screen saver|ambient|ambient mode|sleep screen|clock mode)")) { host.ambient(); return ""; }

        // ---- launcher pages
        if (t.matches("(go )?(back )?(to )?(the )?home( screen| page)?|home par jao|home pe jao")) { host.openPage(MainActivity.PAGE_HOME); return "Home, " + title() + "."; }
        if (t.matches("(open |show )?(me )?(all |my )?apps( list)?|saare apps( dikhao)?")) { host.openPage(MainActivity.PAGE_APPS); return "Here are all your apps."; }
        if (t.matches("(open )?(my )?(files|file manager|downloads|my files|storage files)( kholo)?|files? dikhao")) { host.openPage(MainActivity.PAGE_FILES); return "Opening Files."; }
        if (t.matches("(open )?(the )?(app store|store|play store|google play|playstore)( kholo)?")) { host.openPage(MainActivity.PAGE_STORE); return "Opening the Store."; }

        // ---- browser & web search
        if (t.matches("(open )?(the )?(web )?(browser|internet browser|chrome)( kholo)?")) { host.openBrowser(null); return "Opening the browser."; }
        m = Pattern.compile("^(?:open|go to|visit) (?:the )?(?:website )?((?:https?://)?[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.(?:com|in|org|net|io|co|tv|app|edu|gov|info|me)(?:/\\S*)?)$").matcher(t);
        if (m.find()) { host.openBrowser(m.group(1)); return "Opening " + m.group(1) + "."; }
        m = Pattern.compile("^(?:google|search (?:the )?(?:web|internet|google|online) for|search online for|browse|web search(?: for)?) (.+)$").matcher(t);
        if (m.find()) { host.openBrowser(m.group(1)); return "Searching the web for " + m.group(1) + "."; }
        m = Pattern.compile("^(.+?) (?:google|internet) (?:pe|par) (?:search karo|dhundo|khojo)$").matcher(t);
        if (m.find()) { host.openBrowser(m.group(1)); return "Searching the web for " + m.group(1) + "."; }

        // ---- store / install apps
        m = Pattern.compile("^(?:install|download|get) (?:the )?(.+?)(?: app)?(?: from (?:the )?(?:play )?store)?$").matcher(t);
        if (m.find() && !m.group(1).matches(".*\\b(file|files|update|updates)\\b.*")) return host.storeGet(m.group(1));
        m = Pattern.compile("^(.+?) (?:install|download) (?:karo|kar do)$").matcher(t);
        if (m.find()) return host.storeGet(m.group(1));

        // ---- accounts & cast
        if (t.matches("(sign in|signin|log in|login|add (a )?(google )?account|google account|sign in with google|account add karo|login karo)( to google)?")) { host.signIn(); return "Opening Google sign-in. You can use an existing account or create a new one."; }
        if (t.matches(".*(screen ?mirror|mirror my|cast my|how (do i|to) cast|casting|phone (ko|se) tv|airplay|miracast).*")) { host.castHelp(); return "Here's how to show your phone on this TV."; }

        // ---- settings
        if (t.matches("(open )?(the )?(wi-?fi|wifi|network|internet)( settings| kholo)?")) { host.openSetting("wifi"); return "Opening network settings."; }
        if (t.matches("(open )?bluetooth( settings| kholo)?")) { host.openSetting("bluetooth"); return "Opening Bluetooth."; }
        m = Pattern.compile("^(?:open )?(?:the )?(display|picture|sound|audio|date and time|date & time|time zone|language|keyboard|accessibility|storage|apps|app|developer options|developer|about|about tv|system update|software update|update|accounts?|screen ?saver|security|privacy|cast|inputs?|hdmi)(?: settings)?(?: kholo)?$").matcher(t);
        if (m.find() && host.openSetting(m.group(1))) return "Opening " + m.group(1) + " settings.";
        if (t.matches("(open )?(the )?(tv |all )?settings( kholo)?|setting kholo|(tv|system) settings")) { host.openPage(MainActivity.PAGE_SETTINGS); return "Opening settings."; }

        // ---- smart home (English)
        m = Pattern.compile("^(?:turn|switch|put) (on|off) (?:the )?(.+)$").matcher(t);
        if (m.find()) return homeTurn(m.group(1).equals("on"), m.group(2));
        m = Pattern.compile("^(?:turn|switch|put) (?:the )?(.+?) (on|off)$").matcher(t);
        if (m.find()) return homeTurn(m.group(2).equals("on"), m.group(1));
        m = Pattern.compile("^(lights?|lamps?) (on|off)$").matcher(t);
        if (m.find()) return homeTurn(m.group(2).equals("on"), "lights");
        m = Pattern.compile("^(?:activate |run |start |set )?(?:the )?scene (.+)$").matcher(t);
        if (m.find()) return homeScene(m.group(1));
        m = Pattern.compile("^(?:activate|run|start|set|enable) (?:the )?(.+?) scene$").matcher(t);
        if (m.find()) return homeScene(m.group(1));
        // ---- smart home (Hinglish)
        m = Pattern.compile("^(.+?) (?:on|chalu|start|jala|jalao) ?(?:karo|kar do|do)?$").matcher(t);
        if (m.find() && home.configured() && !isAppish(m.group(1))) return homeTurn(true, m.group(1));
        m = Pattern.compile("^(.+?) (?:off|band|bujha|bujhao) ?(?:karo|kar do|do)?$").matcher(t);
        if (m.find() && home.configured() && !isAppish(m.group(1))) return homeTurn(false, m.group(1));

        // ---- apps (English + Hinglish)
        m = Pattern.compile("^(open|launch|start|run|play|go to|show me|show) (?:the )?(?:app )?(.+?)(?: app)?$").matcher(t);
        if (m.find()) {
            App a = findApp(m.group(2));
            if (a != null) { host.launch(a); return "Opening " + a.label + "."; }
            if (m.group(1).equals("play")) return youtube(m.group(2));
            if (!fromUser) return "";
            if (!ai.ready()) return "I couldn't find an app called " + m.group(2) + ".";
        }
        m = Pattern.compile("^(.+?) (?:kholo|khol do|kholiye|chalao|chala do|open karo|open kar do|start karo|lagao|खोलो|चलाओ|खोल दो)$").matcher(t);
        if (m.find()) {
            App a = findApp(m.group(1));
            if (a != null) { host.launch(a); return "Opening " + a.label + "."; }
            if (!fromUser) return "";
        }
        App exact = exactApp(t);
        if (exact != null) { host.launch(exact); return "Opening " + exact.label + "."; }

        if (!ai.ready()) {
            if (t.matches("(hi|hello|hey|namaste|namaskar|good (morning|afternoon|evening))( .*)?")) return "Hello, " + title() + ". How can I help?";
            if (t.contains("who are you") || t.contains("your name") || t.contains("tum kaun ho")) return "I'm " + name() + ", your television's assistant.";
            if (t.matches("(thanks|thank you|cheers|shukriya|dhanyavaad|dhanyawad).*")) return "Always a pleasure, " + title() + ".";
            if (t.contains("what can you do") || t.equals("help") || t.contains("kya kar sakte"))
                return "I can open apps, browse the web, manage files, convert units and currencies, tell the time anywhere, the weather, set timers, control your home and create images.";
            return fromUser ? "My AI core is offline, " + title() + ". Add an AI key in Setup and I can answer anything." : "";
        }
        return null;
    }

    private static int modeIndex(String s) {
        s = s.toLowerCase(Locale.ROOT);
        if (s.contains("transl") || s.contains("anuvad")) return 1;
        if (s.contains("teach") || s.contains("tutor") || s.contains("study") || s.contains("padhai")) return 2;
        if (s.contains("story") || s.contains("kahani") || s.contains("kids") || s.contains("bacch")) return 3;
        if (s.contains("movie") || s.contains("film") || s.contains("watch")) return 4;
        if (s.contains("chef") || s.contains("cook") || s.contains("recipe") || s.contains("khana") || s.contains("kitchen")) return 5;
        if (s.contains("quiz") || s.contains("trivia") || s.contains("game")) return 6;
        if (s.contains("assistant") || s.contains("normal") || s.contains("default") || s.contains("jarvis")) return 0;
        return -1;
    }

    private String norm(String raw) {
        String t = raw.toLowerCase(Locale.ROOT).trim().replaceAll("[.?!,।]", " ").replaceAll("\\s+", " ").trim();
        String nm = name().toLowerCase(Locale.ROOT);
        t = t.replaceFirst("^(hey |ok |okay |hi |hello )?(" + Pattern.quote(nm) + "|जार्विस) ?", "");
        t = t.replaceFirst("^(please |plz |can you |could you |would you |will you |i want to |i'd like to |let's |zara |jara )+", "");
        t = t.replaceFirst(" (please|plz|for me|now|zara|jaldi)$", "");
        return t.trim();
    }

    private boolean isAppish(String name) { return findApp(name) != null; }

    private App findApp(String name) {
        String n = name.toLowerCase(Locale.ROOT).trim();
        if (n.isEmpty()) return null;
        App best = null;
        int bestScore = 0;
        for (App a : host.apps()) {
            String l = a.label.toLowerCase(Locale.ROOT);
            int s = l.equals(n) ? 100 : l.startsWith(n) ? 80 : l.contains(n) ? 60 : (l.length() >= 3 && n.contains(l)) ? 50 : 0;
            if (s == 0) for (String w : n.split(" ")) if (w.length() >= 3 && l.contains(w)) s += 20;
            if (s > bestScore) { bestScore = s; best = a; }
        }
        return bestScore >= 40 ? best : null;
    }

    private App exactApp(String t) {
        for (App a : host.apps()) if (a.label.toLowerCase(Locale.ROOT).equals(t)) return a;
        return null;
    }

    private String image(String prompt) {
        prompt = prompt.trim();
        if (!ai.imageReady()) return "Image creation needs an OpenAI key, " + title() + ". Add it in Setup.";
        pendingImage = prompt;
        return "Creating an image of " + prompt + ".";
    }

    private String timer(String num, String unit, String what) {
        long n = Long.parseLong(num);
        String u = unit.toLowerCase(Locale.ROOT);
        long ms = u.startsWith("s") ? n * 1000 : (u.startsWith("h") || u.startsWith("g")) ? n * 3_600_000 : n * 60_000;
        if (ms <= 0 || ms > 24 * 3_600_000L) return "Please choose a time under 24 hours.";
        host.schedule(ms, what.trim());
        String span = n + " " + (u.startsWith("s") ? "second" : (u.startsWith("h") || u.startsWith("g")) ? "hour" : "minute") + (n == 1 ? "" : "s");
        return what.trim().isEmpty() ? "Timer set for " + span + "." : "I'll remind you in " + span + ".";
    }

    private String youtube(String q) {
        try {
            Context c = host.context();
            Intent s = new Intent(Intent.ACTION_SEARCH).setPackage("com.google.android.youtube.tv").putExtra("query", q);
            if (s.resolveActivity(c.getPackageManager()) != null) host.open(s);
            else host.open(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://www.youtube.com/results?search_query=" + URLEncoder.encode(q, "UTF-8"))));
            return "Searching YouTube for " + q + ".";
        } catch (Exception e) {
            return "YouTube isn't available.";
        }
    }

    private AudioManager audio() { return (AudioManager) host.context().getSystemService(Context.AUDIO_SERVICE); }

    private void vol(int dir) {
        AudioManager am = audio();
        for (int i = 0; i < 2; i++)
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir > 0 ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
    }

    @SuppressWarnings("deprecation")
    private void mute(boolean on) {
        AudioManager am = audio();
        if (Build.VERSION.SDK_INT >= 23)
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, on ? AudioManager.ADJUST_MUTE : AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI);
        else am.setStreamMute(AudioManager.STREAM_MUSIC, on);
    }

    private void setVol(int pct) {
        AudioManager am = audio();
        int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(max * pct / 100f), AudioManager.FLAG_SHOW_UI);
    }

    private String clock() {
        String p = DateFormat.is24HourFormat(host.context()) ? "HH:mm" : "h:mm a";
        return new SimpleDateFormat(p, Locale.getDefault()).format(new Date());
    }

    private String homeTurn(boolean on, String what) {
        if (!home.configured()) return "Home control isn't linked yet, " + title() + ". Add Home Assistant in Setup.";
        try { return home.turn(on, what); } catch (Exception e) { return "I can't reach your home system right now."; }
    }

    private String homeScene(String what) {
        if (!home.configured()) return "Home control isn't linked yet, " + title() + ". Add Home Assistant in Setup.";
        try { return home.scene(what); } catch (Exception e) { return "I can't reach your home system right now."; }
    }

    String homeSummary() { return home.configured() ? home.summary() : "Home link not configured."; }

    // ================================================================ AI

    private String systemPrompt() {
        StringBuilder apps = new StringBuilder();
        int n = 0;
        for (App a : host.apps()) { if (n++ > 0) apps.append(", "); apps.append(a.label); if (n >= 100) break; }
        String w = host.weatherBrief();
        return "You are " + name() + ", the AI assistant built into the user's Android TV. "
                + "Personality: calm, quick-witted, loyal and polite, like a highly capable butler. Address the user as \"" + title() + "\". "
                + "Reply in the same language the user speaks: English, Hindi (Devanagari) or Hinglish. "
                + "Be accurate. When web context is provided, rely on it for facts and mention the source briefly (for example 'According to Wikipedia'). "
                + "If you are not sure, say so honestly instead of guessing. "
                + "Your words are spoken aloud by text-to-speech, so keep replies to one to three short sentences unless asked for more, "
                + "and never use markdown, lists, emojis or URLs. "
                + "You can act on the TV and home by adding commands at the very end of your reply, each in double square brackets: "
                + "[[open YouTube]] [[volume 30]] [[volume up]] [[mute]] [[search youtube for lofi music]] "
                + "[[turn on living room light]] [[turn off bedroom fan]] [[scene movie night]] [[timer 5 minutes]] "
                + "[[remind me in 10 minutes to take medicine]] [[image: a neon city at night]] [[status report]] "
                + "[[google best biryani recipe]] [[open browser]] [[open files]] [[install Netflix]] [[bluetooth settings]] [[home]]. "
                + "Use [[image: ...]] when the user asks you to create, draw or show a picture. Only add a command when the user wants that action. "
                + (home.configured() ? "Smart home control is linked. " : "Smart home control is not linked. ")
                + (w.startsWith("In ") ? "Local weather: " + w + " " : "")
                + "Installed apps: " + apps + ". "
                + "Current local time: " + new SimpleDateFormat("EEEE d MMMM yyyy, HH:mm", Locale.US).format(new Date()) + ". "
                + MODE_RULES[mode];
    }

    private String askAi(String user) {
        // Look facts up on the web first (not for translation / stories / quizzes).
        WebSearch.Result web = null;
        if ((mode == 0 || mode == 2 || mode == 4 || mode == 5) && WebSearch.isQuestion(user)) web = WebSearch.lookup(user);
        String prompt = user;
        if (web != null) {
            prompt = user + "\n\n[Web context from " + web.source + " \u2014 use it if relevant]\n" + web.text;
        }
        if (!ai.ready()) {
            if (web != null) { source = web.source; return "According to " + web.source.replace(" \u2014 ", ", ") + ": " + WebSearch.brief(web.text); }
            return "My AI core is offline, " + title() + ". Add an AI key in Setup.";
        }
        String text;
        try {
            text = ai.chat(systemPrompt(), history, prompt);
        } catch (Ai.AiException e) {
            // AI busy or unreachable: answer from the web facts instead of failing.
            if (web != null) { source = web.source; return "According to " + web.source.replace(" \u2014 ", ", ") + ": " + WebSearch.brief(web.text); }
            return e.getMessage();
        }
        if (web != null) source = web.source;
        try {
            history.add(new JSONObject().put("role", "user").put("content", user));
            history.add(new JSONObject().put("role", "assistant").put("content", text.isEmpty() ? "Done." : text));
        } catch (Exception ignored) { }
        while (history.size() > 12) history.remove(0);

        Matcher m = CMD.matcher(text);
        while (m.find()) {
            String c = m.group(1).trim();
            if (c.toLowerCase(Locale.ROOT).startsWith("image")) {
                String p = c.replaceFirst("(?i)^image:?\\s*", "");
                if (ai.imageReady() && !p.isEmpty()) pendingImage = p;
            } else {
                local(c, false);
            }
        }
        String speak = CMD.matcher(text).replaceAll("").replaceAll("[*#_`]", "").trim();
        return speak.isEmpty() ? "Done." : speak;
    }
}
