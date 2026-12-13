package com.aether.one;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.Locale;

/**
 * Web grounding for Jarvis: looks a question up on Wikipedia (Hindi Wikipedia
 * when asked in Hindi) and DuckDuckGo instant answers, both free and without
 * keys. The result is given to the AI as context so answers are factual and
 * up to date, and shown to the user as the source. If the AI is busy, the
 * summary itself becomes the answer.
 */
final class WebSearch {

    static final class Result {
        final String text, source, url;
        Result(String text, String source, String url) { this.text = text; this.source = source; this.url = url; }
    }

    private static final String UA = "AetherOne/4.0 (Android TV launcher; https://github.com/famybhatt2610/AetherOne)";

    /** True for questions that benefit from facts (who/what/when/where/why/how, Hindi question words, "?"). */
    static boolean isQuestion(String t) {
        String s = t.toLowerCase(Locale.ROOT).trim();
        return s.endsWith("?") || s.matches("^(who|what|when|where|why|how|which|whose|tell me about|explain|define|meaning of|history of|facts about|is|are|was|were|does|did|can) .*")
                || s.matches(".*\\b(kaun|kya hai|kya tha|kab|kahan|kyun|kaise|kitna|kitne|batao|bataiye|ke baare mein)\\b.*")
                || s.matches(".*(कौन|क्या|कब|कहाँ|क्यों|कैसे).*");
    }

    /** Removes question words so the search term is just the topic. */
    static String topic(String q) {
        String s = q.trim().replaceAll("[?!.।]+$", "");
        s = s.replaceFirst("(?i)^(who|what|when|where|why|how)( is| are| was| were| did| does| do)?( the| a| an)? ", "");
        s = s.replaceFirst("(?i)^(tell me about|explain|define|meaning of|facts about|history of) ", "");
        s = s.replaceFirst("(?i)( kaun (hai|hain|tha|the|thi)| kya (hai|tha|hota hai)| ke baare mein( batao| bataiye)?| batao| bataiye)$", "");
        return s.trim();
    }

    /** Blocks on the network: call from a background thread. Returns null if nothing useful was found. */
    static Result lookup(String question) {
        String term = topic(question);
        if (term.length() < 2) return null;
        boolean hindi = term.matches(".*[ऀ-ॿ].*");
        Result r = wikipedia(term, hindi ? "hi" : "en");
        if (r == null && hindi) r = wikipedia(term, "en");
        if (r == null) r = duck(term);
        return r;
    }

    private static Result wikipedia(String term, String lang) {
        try {
            String host = "https://" + lang + ".wikipedia.org";
            Net.Resp s = Net.call("GET", host + "/w/api.php?action=query&list=search&format=json&srlimit=1&utf8=1&srsearch="
                    + URLEncoder.encode(term, "UTF-8"), null, 6000, "User-Agent", UA);
            if (s.code >= 400) return null;
            JSONArray hits = new JSONObject(s.body).getJSONObject("query").getJSONArray("search");
            if (hits.length() == 0) return null;
            String title = hits.getJSONObject(0).getString("title");
            Net.Resp p = Net.call("GET", host + "/api/rest_v1/page/summary/" + URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("+", "%20"),
                    null, 6000, "User-Agent", UA);
            if (p.code >= 400) return null;
            JSONObject j = new JSONObject(p.body);
            String extract = j.optString("extract", "").trim();
            if (extract.length() < 40 || "disambiguation".equals(j.optString("type"))) return null;
            if (extract.length() > 1200) extract = extract.substring(0, 1200);
            String url = host + "/wiki/" + title.replace(' ', '_');
            JSONObject cu = j.optJSONObject("content_urls");
            if (cu != null && cu.optJSONObject("desktop") != null) url = cu.optJSONObject("desktop").optString("page", url);
            return new Result(extract, "Wikipedia — " + title, url);
        } catch (Exception e) {
            return null;
        }
    }

    private static Result duck(String term) {
        try {
            Net.Resp r = Net.call("GET", "https://api.duckduckgo.com/?format=json&no_html=1&skip_disambig=1&q=" + URLEncoder.encode(term, "UTF-8"),
                    null, 6000, "User-Agent", UA);
            if (r.code >= 400) return null;
            JSONObject j = new JSONObject(r.body);
            String text = j.optString("AbstractText", "");
            if (text.isEmpty()) text = j.optString("Answer", "");
            if (text.isEmpty()) text = j.optString("Definition", "");
            if (text.length() < 20) return null;
            String src = j.optString("AbstractSource", "DuckDuckGo");
            return new Result(text, src + (j.optString("Heading", "").isEmpty() ? "" : " — " + j.optString("Heading", "")), j.optString("AbstractURL", ""));
        } catch (Exception e) {
            return null;
        }
    }

    /** First one or two sentences, for speaking when there is no AI answer. */
    static String brief(String text) {
        String[] parts = text.split("(?<=[.!?।])\\s+");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (sb.length() > 0 && sb.length() + p.length() > 320) break;
            if (sb.length() > 0) sb.append(' ');
            sb.append(p);
            if (sb.length() > 200) break;
        }
        return sb.toString();
    }
}
