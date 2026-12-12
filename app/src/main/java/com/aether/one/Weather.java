package com.aether.one;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.Locale;

/** Free weather from Open-Meteo (no account or key needed). Call refresh() off the main thread. */
final class Weather {

    private final SharedPreferences p;
    volatile String report = "";
    volatile String shortText = "";
    private volatile long fetched;

    Weather(SharedPreferences p) { this.p = p; }

    boolean configured() { return !p.getString("city", "").trim().isEmpty(); }

    boolean stale() { return System.currentTimeMillis() - fetched > 30 * 60_000L; }

    void invalidate() { fetched = 0; }

    void refresh() {
        if (!configured()) { report = ""; shortText = ""; return; }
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
                            + "&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min"
                            + "&timezone=auto&forecast_days=1",
                    p.getFloat("geo_lat", 0), p.getFloat("geo_lon", 0))));
            JSONObject cur = w.getJSONObject("current");
            JSONObject day = w.getJSONObject("daily");
            int t = (int) Math.round(cur.getDouble("temperature_2m"));
            int hi = (int) Math.round(day.getJSONArray("temperature_2m_max").getDouble(0));
            int lo = (int) Math.round(day.getJSONArray("temperature_2m_min").getDouble(0));
            String sky = describe(cur.getInt("weather_code"));
            report = "In " + name + " it's " + t + " degrees and " + sky + ", with a high of " + hi + " and a low of " + lo + ".";
            shortText = t + "° " + sky.toUpperCase(Locale.ROOT) + " · " + name.toUpperCase(Locale.ROOT);
            fetched = System.currentTimeMillis();
        } catch (Exception e) {
            if (shortText.isEmpty()) shortText = "WEATHER OFFLINE";
        }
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
}
