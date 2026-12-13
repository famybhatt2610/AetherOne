package com.aether.one;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.Locale;

/** Free weather + 4-day forecast from Open-Meteo (no account or key). Call refresh() off the main thread. */
final class Weather {

    private final SharedPreferences p;
    volatile String report = "", shortText = "", place = "";
    volatile int code = -1, temp, hi, lo;
    volatile String[] dName;
    volatile int[] dCode, dMax, dMin;
    private volatile long fetched;

    Weather(SharedPreferences p) { this.p = p; }

    boolean configured() { return !p.getString("city", "").trim().isEmpty(); }

    boolean stale() { return System.currentTimeMillis() - fetched > 30 * 60_000L; }

    void invalidate() { fetched = 0; code = -1; }

    /**
     * The TV's approximate city from its internet address (first start only, so the
     * weather works without typing). Two free services, no key. You can change it later.
     */
    static String guessCity() {
        String[] urls = {"https://ipwho.is/?fields=success,city", "https://ipapi.co/json/"};
        for (String u : urls) {
            try {
                JSONObject o = new JSONObject(Net.get(u));
                if (o.has("success") && !o.optBoolean("success")) continue;
                String c = o.optString("city", "").trim();
                if (!c.isEmpty() && c.length() < 60) return c;
            } catch (Exception ignored) { }
        }
        return null;
    }

    void refresh() {
        if (!configured()) { report = ""; shortText = ""; code = -1; return; }
        try {
            String city = p.getString("city", "").trim();
            if (!city.equalsIgnoreCase(p.getString("geo_city", ""))) {
                JSONObject g = new JSONObject(Net.get("https://geocoding-api.open-meteo.com/v1/search?count=1&name="
                        + URLEncoder.encode(city, "UTF-8")));
                JSONArray res = g.optJSONArray("results");
                if (res == null || res.length() == 0) { report = "I couldn't find the city " + city + "."; shortText = "CITY NOT FOUND"; return; }
                JSONObject c = res.getJSONObject(0);
                p.edit().putString("geo_city", city)
                        .putString("geo_name", c.optString("name", city))
                        .putFloat("geo_lat", (float) c.getDouble("latitude"))
                        .putFloat("geo_lon", (float) c.getDouble("longitude")).apply();
            }
            String name = p.getString("geo_name", city);
            JSONObject w = new JSONObject(Net.get(String.format(Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                            + "&current=temperature_2m,weather_code&daily=weather_code,temperature_2m_max,temperature_2m_min"
                            + "&timezone=auto&forecast_days=4",
                    p.getFloat("geo_lat", 0), p.getFloat("geo_lon", 0))));
            JSONObject cur = w.getJSONObject("current");
            JSONObject day = w.getJSONObject("daily");
            JSONArray times = day.getJSONArray("time"), codes = day.getJSONArray("weather_code"),
                    mx = day.getJSONArray("temperature_2m_max"), mn = day.getJSONArray("temperature_2m_min");
            int n = times.length();
            String[] names = new String[n];
            int[] c = new int[n], hiA = new int[n], loA = new int[n];
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US), out = new SimpleDateFormat("EEE", Locale.getDefault());
            for (int i = 0; i < n; i++) {
                names[i] = i == 0 ? "Today" : out.format(in.parse(times.getString(i)));
                c[i] = codes.getInt(i);
                hiA[i] = (int) Math.round(mx.getDouble(i));
                loA[i] = (int) Math.round(mn.getDouble(i));
            }
            dName = names; dCode = c; dMax = hiA; dMin = loA;
            temp = (int) Math.round(cur.getDouble("temperature_2m"));
            code = cur.getInt("weather_code");
            hi = hiA[0];
            lo = loA[0];
            place = name;
            String sky = describe(code);
            report = "In " + name + " it's " + temp + " degrees and " + sky + ", with a high of " + hi + " and a low of " + lo + ".";
            shortText = temp + "° " + sky.toUpperCase(Locale.ROOT) + " · " + name.toUpperCase(Locale.ROOT);
            fetched = System.currentTimeMillis();
        } catch (Exception e) {
            if (shortText.isEmpty()) shortText = "WEATHER OFFLINE";
        }
    }

    /** Spoken forecast for a following day (1 = tomorrow). */
    String day(int offset) {
        String[] n = dName;
        if (n == null || offset >= n.length) return null;
        String when = offset == 1 ? "Tomorrow" : "On " + n[offset];
        return when + " in " + place + ": " + describe(dCode[offset]) + ", with a high of " + dMax[offset] + " and a low of " + dMin[offset] + " degrees.";
    }

    static String describe(int c) {
        if (c == 0) return "clear";
        if (c <= 2) return "partly cloudy";
        if (c == 3) return "cloudy";
        if (c == 45 || c == 48) return "foggy";
        if (c >= 51 && c <= 57) return "drizzly";
        if (c >= 61 && c <= 67) return "rainy";
        if (c >= 71 && c <= 77) return "snowy";
        if (c >= 80 && c <= 82) return "showery";
        if (c == 85 || c == 86) return "snow showers";
        if (c >= 95) return "stormy";
        return "mixed";
    }

    static String glyph(int c) {
        if (c == 0) return "sun";
        if (c <= 2) return "partly";
        if (c == 3) return "cloud";
        if (c == 45 || c == 48) return "fog";
        if ((c >= 51 && c <= 67) || (c >= 80 && c <= 82)) return "rain";
        if ((c >= 71 && c <= 77) || c == 85 || c == 86) return "snow";
        if (c >= 95) return "storm";
        return "cloud";
    }
}
