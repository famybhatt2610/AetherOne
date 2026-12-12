package com.aether.one;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * "Set up from your phone": a tiny web server that runs ONLY while the
 * phone-setup screen is open. The TV shows a QR code; your phone opens a page
 * where you can comfortably paste AI keys, city, etc. A random secret in the
 * URL means other devices on the network can't use it. Pure Java.
 */
final class PhoneSetup implements Runnable {

    interface Callback {
        /** HTML of the setup page (called on the server thread). */
        String page(String formAction);
        /** Form received from the phone (called on the server thread). */
        void received(Map<String, String> form);
    }

    private static final int PREFERRED_PORT = 8765;
    private static final int MAX_BODY = 32 * 1024;

    private final Callback cb;
    private final String token;
    private volatile boolean running;
    private ServerSocket ss;
    private int port;

    PhoneSetup(Callback cb) {
        this.cb = cb;
        String chars = "abcdefghjkmnpqrstuvwxyz23456789";
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 6; i++) sb.append(chars.charAt(r.nextInt(chars.length())));
        token = sb.toString();
    }

    /** Starts the server; returns the URL to show, or null when there is no network. */
    String start() {
        String ip = lanIp();
        if (ip == null) return null;
        try {
            ss = new ServerSocket();
            ss.setReuseAddress(true);
            try { ss.bind(new InetSocketAddress(PREFERRED_PORT)); }
            catch (IOException busy) { ss.close(); ss = new ServerSocket(0); }
            port = ss.getLocalPort();
        } catch (IOException e) {
            return null;
        }
        running = true;
        Thread t = new Thread(this, "phone-setup");
        t.setDaemon(true);
        t.start();
        return "http://" + ip + ":" + port + "/" + token;
    }

    void stop() {
        running = false;
        try { if (ss != null) ss.close(); } catch (IOException ignored) { }
    }

    @Override public void run() {
        while (running) {
            try (Socket s = ss.accept()) {
                s.setSoTimeout(15000);
                handle(s);
            } catch (IOException e) {
                if (!running) break;
            } catch (RuntimeException ignored) {
                // never let one bad request kill the server
            }
        }
    }

    private void handle(Socket s) throws IOException {
        InputStream in = s.getInputStream();
        String requestLine = readLine(in);
        if (requestLine == null) return;
        String[] parts = requestLine.split(" ");
        if (parts.length < 2) return;
        String method = parts[0], path = parts[1];
        int contentLength = 0;
        String line;
        while ((line = readLine(in)) != null && !line.isEmpty()) {
            int c = line.indexOf(':');
            if (c > 0 && line.substring(0, c).trim().equalsIgnoreCase("content-length")) {
                try { contentLength = Integer.parseInt(line.substring(c + 1).trim()); } catch (NumberFormatException ignored) { }
            }
        }
        OutputStream out = s.getOutputStream();
        String base = "/" + token;
        if ("GET".equals(method) && (path.equals(base) || path.equals(base + "/"))) {
            send(out, 200, cb.page(base + "/save"));
        } else if ("POST".equals(method) && path.equals(base + "/save")) {
            if (contentLength <= 0 || contentLength > MAX_BODY) { send(out, 413, msgPage("Too large.")); return; }
            byte[] body = new byte[contentLength];
            int off = 0;
            while (off < contentLength) {
                int n = in.read(body, off, contentLength - off);
                if (n < 0) break;
                off += n;
            }
            cb.received(parseForm(new String(body, 0, off, StandardCharsets.UTF_8)));
            send(out, 200, msgPage("✅ Saved! Look at your TV. You can close this page."));
        } else {
            send(out, 404, msgPage("Not found. Scan the QR code on the TV again."));
        }
    }

    static Map<String, String> parseForm(String body) {
        Map<String, String> m = new HashMap<>();
        for (String pair : body.split("&")) {
            int e = pair.indexOf('=');
            if (e <= 0) continue;
            try {
                m.put(URLDecoder.decode(pair.substring(0, e), "UTF-8"), URLDecoder.decode(pair.substring(e + 1), "UTF-8"));
            } catch (Exception ignored) { }
        }
        return m;
    }

    private static void send(OutputStream out, int code, String html) throws IOException {
        byte[] b = html.getBytes(StandardCharsets.UTF_8);
        String status = code == 200 ? "OK" : code == 404 ? "Not Found" : "Error";
        String head = "HTTP/1.1 " + code + " " + status + "\r\n"
                + "Content-Type: text/html; charset=utf-8\r\n"
                + "Content-Length: " + b.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.ISO_8859_1));
        out.write(b);
        out.flush();
    }

    static String msgPage(String msg) {
        return "<!DOCTYPE html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<title>Aether One</title></head><body style='background:#04050b;color:#e8f6ff;font-family:sans-serif;"
                + "display:flex;align-items:center;justify-content:center;height:90vh;text-align:center;font-size:20px'>"
                + "<div>" + esc(msg) + "</div></body></html>";
    }

    static String esc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '<': b.append("&lt;"); break;
                case '>': b.append("&gt;"); break;
                case '&': b.append("&amp;"); break;
                case '"': b.append("&quot;"); break;
                case '\'': b.append("&#39;"); break;
                default: b.append(c);
            }
        }
        return b.toString();
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > 8192) throw new IOException("line too long");
        }
        if (c == -1 && b.size() == 0) return null;
        return new String(b.toByteArray(), StandardCharsets.ISO_8859_1);
    }

    /** First private IPv4 address (Wi-Fi or Ethernet), or null. */
    static String lanIp() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses()))
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a.getHostAddress();
            }
        } catch (Exception ignored) { }
        return null;
    }
}
