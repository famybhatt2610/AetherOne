package com.aether.one;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Tiny HTTP helper on top of HttpURLConnection (no OkHttp = smaller APK, less RAM). */
final class Net {

    static final class Resp {
        final int code; final String body;
        Resp(int code, String body) { this.code = code; this.body = body; }
    }

    /** headers = name, value, name, value ... */
    static Resp call(String method, String url, String body, int readTimeoutMs, String... headers) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(8000);
            c.setReadTimeout(readTimeoutMs);
            c.setRequestMethod(method);
            for (int i = 0; i + 1 < headers.length; i += 2) c.setRequestProperty(headers[i], headers[i + 1]);
            if (body != null) {
                byte[] b = body.getBytes(StandardCharsets.UTF_8);
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(b.length);
                try (OutputStream o = c.getOutputStream()) { o.write(b); }
            }
            int code = c.getResponseCode();
            String s = new String(read(code >= 400 ? c.getErrorStream() : c.getInputStream()), StandardCharsets.UTF_8);
            return new Resp(code, s);
        } finally {
            c.disconnect();
        }
    }

    static String get(String url) throws IOException {
        Resp r = call("GET", url, null, 10000);
        if (r.code >= 400) throw new IOException("HTTP " + r.code);
        return r.body;
    }

    static byte[] bytes(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(8000);
            c.setReadTimeout(30000);
            return read(c.getInputStream());
        } finally {
            c.disconnect();
        }
    }

    static byte[] read(InputStream in) throws IOException {
        if (in == null) return new byte[0];
        try (InputStream i = in) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = i.read(buf)) > 0) b.write(buf, 0, n);
            return b.toByteArray();
        }
    }

    /** Pulls a human-readable message out of a JSON error body, if there is one. */
    static String errorMessage(String body) {
        try {
            Object e = new JSONObject(body).opt("error");
            if (e instanceof JSONObject) return ((JSONObject) e).optString("message", "");
            if (e instanceof String) return (String) e;
        } catch (Exception ignored) { }
        return "";
    }
}
