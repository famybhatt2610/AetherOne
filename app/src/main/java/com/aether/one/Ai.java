package com.aether.one;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.SocketTimeoutException;
import java.util.List;

/**
 * One AI core, many brains. Speaks two protocols:
 *  - Anthropic Messages API (Claude)
 *  - OpenAI-compatible Chat Completions (OpenAI, Gemini, Groq, OpenRouter,
 *    DeepSeek, and local models via Ollama / LM Studio)
 * Plus image generation through the OpenAI Images API.
 * All methods block; call them from a background thread.
 */
final class Ai {

    static final String[] NAMES = {
            "Claude (Anthropic)", "OpenAI (ChatGPT)", "Google Gemini", "Groq (very fast)",
            "OpenRouter (hundreds of models)", "DeepSeek", "Local AI on your network (Ollama / LM Studio)"};
    static final String[] IDS = {"anthropic", "openai", "gemini", "groq", "openrouter", "deepseek", "local"};
    static final String[] BASES = {
            "https://api.anthropic.com/v1", "https://api.openai.com/v1",
            "https://generativelanguage.googleapis.com/v1beta/openai", "https://api.groq.com/openai/v1",
            "https://openrouter.ai/api/v1", "https://api.deepseek.com/v1", "http://192.168.1.10:11434/v1"};
    // Defaults are editable in Setup (providers rename models over time).
    static final String[] MODELS = {
            "claude-haiku-5-5", "gpt-4.1-mini", "gemini-2.5-flash", "llama-3.3-70b-versatile",
            "openrouter/auto", "deepseek-chat", "llama3.2"};
    static final String DEFAULT_IMAGE_MODEL = "gpt-image-1";

    static final class AiException extends Exception {
        AiException(String m) { super(m); }
    }

    private final SharedPreferences p;

    Ai(SharedPreferences p) { this.p = p; }

    static int index(String id) {
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return i;
        return 0;
    }

    String id() { return p.getString("ai_provider", "anthropic"); }
    String name() { return NAMES[index(id())]; }
    String shortName() { String n = name(); int i = n.indexOf(' '); return (i > 0 ? n.substring(0, i) : n).toUpperCase(); }
    String key() { return p.getString("ai_key", "").trim(); }

    String model() {
        String m = p.getString("ai_model", "").trim();
        return m.isEmpty() ? MODELS[index(id())] : m;
    }

    String base() {
        String b = p.getString("ai_base", "").trim();
        if (b.isEmpty()) b = BASES[index(id())];
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        return b;
    }

    boolean ready() { return "local".equals(id()) || !key().isEmpty(); }

    String imageKey() {
        String k = p.getString("img_key", "").trim();
        return k.isEmpty() && "openai".equals(id()) ? key() : k;
    }

    boolean imageReady() { return !imageKey().isEmpty(); }

    // ------------------------------------------------------------------ chat

    String chat(String system, List<JSONObject> history, String user) throws AiException {
        try {
            JSONArray msgs = new JSONArray();
            boolean anthropic = "anthropic".equals(id());
            if (!anthropic) msgs.put(new JSONObject().put("role", "system").put("content", system));
            for (JSONObject h : history) msgs.put(h);
            msgs.put(new JSONObject().put("role", "user").put("content", user));

            JSONObject body = new JSONObject().put("model", model()).put("max_tokens", 450).put("messages", msgs);
            Net.Resp r;
            if (anthropic) {
                body.put("system", system);
                r = Net.call("POST", base() + "/messages", body.toString(), 40000,
                        "content-type", "application/json", "x-api-key", key(), "anthropic-version", "2023-06-01");
            } else {
                r = Net.call("POST", base() + "/chat/completions", body.toString(), 40000,
                        "content-type", "application/json", "Authorization", "Bearer " + key(),
                        "HTTP-Referer", "https://aether.one", "X-Title", "Aether One");
            }
            check(r);
            JSONObject j = new JSONObject(r.body);
            if (anthropic) {
                JSONArray content = j.getJSONArray("content");
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < content.length(); i++) {
                    JSONObject b = content.getJSONObject(i);
                    if ("text".equals(b.optString("type"))) sb.append(b.optString("text"));
                }
                return sb.toString().trim();
            }
            return j.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content", "").trim();
        } catch (AiException e) {
            throw e;
        } catch (SocketTimeoutException e) {
            throw new AiException("My AI core took too long to answer.");
        } catch (Exception e) {
            throw new AiException("I can't reach my AI core right now. Check the internet or the AI settings.");
        }
    }

    private static void check(Net.Resp r) throws AiException {
        if (r.code < 400) return;
        if (r.code == 401 || r.code == 403) throw new AiException("My AI key was rejected. Please check it in Setup.");
        if (r.code == 404) throw new AiException("That AI model or address wasn't found. Please check Setup.");
        if (r.code == 429) throw new AiException("The AI service says the limit or credit is used up. Try again later.");
        if (r.code >= 500) throw new AiException("The AI service is having trouble right now.");
        String m = Net.errorMessage(r.body);
        if (m.length() > 120) m = m.substring(0, 120);
        throw new AiException("AI error " + r.code + (m.isEmpty() ? "." : ": " + m));
    }

    // ------------------------------------------------------------------ images

    /** Generates an image and decodes it no larger than maxPx on its long side (RGB_565 = half memory). */
    Bitmap image(String prompt, int maxPx) throws AiException {
        String k = imageKey();
        if (k.isEmpty()) throw new AiException("Image creation needs an OpenAI key. Add it in Setup.");
        try {
            String model = p.getString("img_model", "").trim();
            if (model.isEmpty()) model = DEFAULT_IMAGE_MODEL;
            JSONObject body = new JSONObject().put("model", model).put("prompt", prompt).put("n", 1).put("size", "1024x1024");
            Net.Resp r = Net.call("POST", "https://api.openai.com/v1/images/generations", body.toString(), 120000,
                    "content-type", "application/json", "Authorization", "Bearer " + k);
            check(r);
            JSONObject d = new JSONObject(r.body).getJSONArray("data").getJSONObject(0);
            byte[] bytes;
            String b64 = d.optString("b64_json", "");
            if (!b64.isEmpty()) bytes = Base64.decode(b64, Base64.DEFAULT);
            else bytes = Net.bytes(d.getString("url"));

            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
            int s = 1;
            while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= maxPx) s *= 2;
            o.inJustDecodeBounds = false;
            o.inSampleSize = s;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
            if (bmp == null) throw new AiException("The image couldn't be decoded.");
            return bmp;
        } catch (AiException e) {
            throw e;
        } catch (SocketTimeoutException e) {
            throw new AiException("Image creation took too long.");
        } catch (Exception e) {
            throw new AiException("I couldn't create that image right now.");
        }
    }
}
