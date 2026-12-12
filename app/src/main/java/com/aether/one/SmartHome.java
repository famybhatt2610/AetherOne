package com.aether.one;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Home control through the Home Assistant REST API (works with almost every
 * smart-home brand that Home Assistant supports: Philips Hue, Tuya/Smart Life,
 * Xiaomi, TP-Link, Sonoff, Google/Nest, Alexa devices, etc.).
 *
 * Devices are found by their friendly name, so "turn on the bedroom lamp"
 * matches an entity called "Bedroom Lamp". Call from a background thread.
 */
final class SmartHome {

    private static final Set<String> SWITCHABLE = new HashSet<>(Arrays.asList(
            "light", "switch", "fan", "media_player", "climate", "input_boolean",
            "cover", "lock", "humidifier", "siren", "remote", "vacuum", "water_heater"));
    private static final Set<String> STOP = new HashSet<>(Arrays.asList("the", "a", "my", "in", "of", "please", "all"));

    private final SharedPreferences prefs;

    SmartHome(SharedPreferences prefs) { this.prefs = prefs; }

    boolean configured() { return !url().isEmpty() && !token().isEmpty(); }

    private String url() {
        String u = prefs.getString("ha_url", "").trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    private String token() { return prefs.getString("ha_token", "").trim(); }

    String turn(boolean on, String name) throws Exception {
        String n = name.trim();
        if (n.matches("(all )?(the )?(lights?|lamps?)( everywhere)?")) {
            call("light", on ? "turn_on" : "turn_off", new JSONObject().put("entity_id", "all"));
            return on ? "All lights on." : "All lights off.";
        }
        JSONObject e = find(n, SWITCHABLE);
        if (e == null) return "I couldn't find a device called " + n + ".";
        String id = e.getString("entity_id");
        String domain = id.substring(0, id.indexOf('.'));
        String svcDomain = "homeassistant", svc = on ? "turn_on" : "turn_off";
        if (domain.equals("cover")) { svcDomain = "cover"; svc = on ? "open_cover" : "close_cover"; }
        if (domain.equals("lock")) { svcDomain = "lock"; svc = on ? "lock" : "unlock"; }
        call(svcDomain, svc, new JSONObject().put("entity_id", id));
        return (on ? "Turning on " : "Turning off ") + friendly(e) + ".";
    }

    String scene(String name) throws Exception {
        JSONObject e = find(name, new HashSet<>(Arrays.asList("scene", "script")));
        if (e == null) return "I couldn't find a scene called " + name + ".";
        String id = e.getString("entity_id");
        call(id.substring(0, id.indexOf('.')), "turn_on", new JSONObject().put("entity_id", id));
        return "Activating " + friendly(e) + ".";
    }

    /** Short sentence for the status report. */
    String summary() {
        try {
            JSONArray s = new JSONArray(http("GET", "/api/states", null));
            int lightsOn = 0;
            for (int i = 0; i < s.length(); i++) {
                JSONObject e = s.getJSONObject(i);
                if (e.getString("entity_id").startsWith("light.") && "on".equals(e.optString("state"))) lightsOn++;
            }
            return "Home link active, " + lightsOn + (lightsOn == 1 ? " light" : " lights") + " on.";
        } catch (Exception ex) {
            return "Home link is not responding.";
        }
    }

    private JSONObject find(String query, Set<String> domains) throws Exception {
        List<String> q = words(query);
        if (q.isEmpty()) return null;
        JSONArray states = new JSONArray(http("GET", "/api/states", null));
        JSONObject best = null;
        double bestScore = 0;
        String ql = query.toLowerCase(Locale.ROOT).trim();
        for (int i = 0; i < states.length(); i++) {
            JSONObject e = states.getJSONObject(i);
            String id = e.optString("entity_id", "");
            int dot = id.indexOf('.');
            if (dot < 0 || !domains.contains(id.substring(0, dot))) continue;
            String fn = friendly(e).toLowerCase(Locale.ROOT);
            List<String> fw = words(fn + " " + id.substring(dot + 1).replace('_', ' '));
            int hit = 0;
            for (String w : q) if (fw.contains(w) || fw.contains(w.endsWith("s") ? w.substring(0, w.length() - 1) : w + "s")) hit++;
            double score = (double) hit / q.size();
            if (fn.equals(ql)) score += 2;
            else if (fn.contains(ql)) score += 1;
            if (score > bestScore) { bestScore = score; best = e; }
        }
        return bestScore >= 0.5 ? best : null;
    }

    private static String friendly(JSONObject e) {
        JSONObject a = e.optJSONObject("attributes");
        String f = a == null ? null : a.optString("friendly_name", null);
        return f == null || f.isEmpty() ? e.optString("entity_id") : f;
    }

    private static List<String> words(String s) {
        List<String> out = new ArrayList<>();
        for (String w : s.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) if (!w.isEmpty() && !STOP.contains(w)) out.add(w);
        return out;
    }

    private void call(String domain, String service, JSONObject body) throws Exception {
        http("POST", "/api/services/" + domain + "/" + service, body.toString());
    }

    private String http(String method, String path, String body) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url() + path).openConnection();
        c.setConnectTimeout(5000);
        c.setReadTimeout(8000);
        c.setRequestMethod(method);
        c.setRequestProperty("Authorization", "Bearer " + token());
        c.setRequestProperty("Content-Type", "application/json");
        if (body != null) {
            c.setDoOutput(true);
            try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
        }
        int code = c.getResponseCode();
        if (code >= 400) throw new IOException("Home Assistant HTTP " + code);
        return read(c.getInputStream());
    }

    static String read(InputStream in) throws IOException {
        if (in == null) return "";
        try (InputStream i = in) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = i.read(buf)) > 0) b.write(buf, 0, n);
            return new String(b.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
