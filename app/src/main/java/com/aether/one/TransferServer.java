package com.aether.one;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Phone <-> TV file transfer over the home Wi-Fi. Runs ONLY while the transfer
 * screen is open; a random secret in the address keeps other devices out, and
 * only shared storage / USB drives are reachable (never app-private data).
 * The phone just uses its normal web browser: upload with a button, download
 * by tapping a file.
 */
final class TransferServer implements Runnable {

    interface Listener { void onUploaded(File f); }

    private static final int PORT = 8766;

    private final List<FileOps.Volume> roots;
    private final File defaultDir;
    private final Listener listener;
    private final String token;
    private volatile boolean running;
    private ServerSocket ss;

    TransferServer(List<FileOps.Volume> roots, File defaultDir, Listener l) {
        this.roots = roots;
        this.defaultDir = defaultDir;
        this.listener = l;
        String chars = "abcdefghjkmnpqrstuvwxyz23456789";
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 6; i++) sb.append(chars.charAt(r.nextInt(chars.length())));
        token = sb.toString();
    }

    String start() {
        String ip = PhoneSetup.lanIp();
        if (ip == null) return null;
        try {
            ss = new ServerSocket();
            ss.setReuseAddress(true);
            try { ss.bind(new InetSocketAddress(PORT)); }
            catch (IOException busy) { ss.close(); ss = new ServerSocket(0); }
        } catch (IOException e) {
            return null;
        }
        running = true;
        Thread t = new Thread(this, "transfer");
        t.setDaemon(true);
        t.start();
        return "http://" + ip + ":" + ss.getLocalPort() + "/" + token;
    }

    void stop() {
        running = false;
        try { if (ss != null) ss.close(); } catch (IOException ignored) { }
    }

    @Override public void run() {
        while (running) {
            try {
                final Socket s = ss.accept();
                Thread t = new Thread(() -> {
                    try { s.setSoTimeout(30000); handle(s); }
                    catch (Exception ignored) { }
                    finally { try { s.close(); } catch (IOException ignored) { } }
                }, "transfer-conn");
                t.setDaemon(true);
                t.start();
            } catch (IOException e) {
                if (!running) break;
            }
        }
    }

    private boolean allowed(File f) {
        for (FileOps.Volume v : roots) if (FileOps.isInside(f, v.dir)) return true;
        return false;
    }

    private void handle(Socket s) throws IOException {
        InputStream in = new BufferedInputStream(s.getInputStream());
        String req = readLine(in);
        if (req == null) return;
        String[] parts = req.split(" ");
        if (parts.length < 2) return;
        String method = parts[0], target = parts[1];
        long len = -1;
        String line;
        while ((line = readLine(in)) != null && !line.isEmpty()) {
            int c = line.indexOf(':');
            if (c > 0 && line.substring(0, c).trim().equalsIgnoreCase("content-length")) {
                try { len = Long.parseLong(line.substring(c + 1).trim()); } catch (NumberFormatException ignored) { }
            }
        }
        String path = target, query = "";
        int q = target.indexOf('?');
        if (q >= 0) { path = target.substring(0, q); query = target.substring(q + 1); }
        OutputStream out = new BufferedOutputStream(s.getOutputStream());
        String base = "/" + token;

        if (method.equals("GET") && (path.equals(base) || path.equals(base + "/"))) {
            File dir = dirParam(query);
            sendHtml(out, 200, page(dir));
        } else if (method.equals("PUT") && path.equals(base + "/up")) {
            File dir = dirParam(query);
            String name = param(query, "name");
            if (!FileOps.validName(name) || len < 0) { sendHtml(out, 400, "Bad request"); return; }
            File dest = FileOps.unique(dir, name);
            long left = len;
            try (OutputStream fo = new BufferedOutputStream(new FileOutputStream(dest))) {
                byte[] buf = new byte[64 * 1024];
                while (left > 0) {
                    int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                    if (n < 0) break;
                    fo.write(buf, 0, n);
                    left -= n;
                }
            }
            if (left > 0) { dest.delete(); sendHtml(out, 400, "Upload interrupted"); return; }
            if (listener != null) listener.onUploaded(dest);
            sendHtml(out, 200, "OK");
        } else if (method.equals("GET") && path.equals(base + "/dl")) {
            File f = new File(param(query, "path"));
            if (!f.isFile() || !allowed(f)) { sendHtml(out, 404, "Not found"); return; }
            String head = "HTTP/1.1 200 OK\r\nContent-Type: " + FileOps.mime(f.getName()).replace("*/*", "application/octet-stream")
                    + "\r\nContent-Length: " + f.length()
                    + "\r\nContent-Disposition: attachment; filename*=UTF-8''" + URLEncoder.encode(f.getName(), "UTF-8").replace("+", "%20")
                    + "\r\nConnection: close\r\n\r\n";
            out.write(head.getBytes(StandardCharsets.ISO_8859_1));
            try (InputStream fi = new BufferedInputStream(new FileInputStream(f))) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = fi.read(buf)) > 0) out.write(buf, 0, n);
            }
            out.flush();
        } else {
            sendHtml(out, 404, PhoneSetup.msgPage("Not found. Scan the QR code on the TV again."));
        }
    }

    private File dirParam(String query) {
        String d = param(query, "dir");
        File f = d.isEmpty() ? defaultDir : new File(d);
        if (!f.isDirectory() || !allowed(f)) f = defaultDir;
        return f;
    }

    private static String param(String query, String key) {
        for (String kv : query.split("&")) {
            int e = kv.indexOf('=');
            if (e > 0 && kv.substring(0, e).equals(key)) {
                try { return URLDecoder.decode(kv.substring(e + 1), "UTF-8"); } catch (Exception ignored) { return ""; }
            }
        }
        return "";
    }

    private static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    private String page(File dir) {
        String base = "/" + token;
        StringBuilder o = new StringBuilder(8000);
        o.append("<!DOCTYPE html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>")
         .append("<title>Aether One — Files</title><style>")
         .append("body{background:#04050b;color:#e8f6ff;font-family:system-ui,sans-serif;margin:0 auto;padding:16px;max-width:640px}")
         .append("h1{font-weight:300;letter-spacing:.2em;color:#00e5ff;font-size:20px}.box{background:#0d1522;border:1px solid #234;border-radius:14px;padding:14px;margin:12px 0}")
         .append("a{color:#e8f6ff;text-decoration:none}.row{display:flex;justify-content:space-between;padding:11px 4px;border-bottom:1px solid #16202e}")
         .append(".dim{color:#7f9aa8;font-size:13px}button,.btn{background:#00e5ff;color:#04050b;border:0;border-radius:10px;padding:12px 18px;font-size:16px;font-weight:600}")
         .append("progress{width:100%;height:14px}</style></head><body><h1>AETHER ONE · FILES</h1>")
         .append("<div class='dim'>Folder on TV: ").append(PhoneSetup.esc(dir.getAbsolutePath())).append("</div>")
         .append("<div class='box'><b>Send files to the TV</b><p class='dim'>Choose photos, videos, music or APKs. They are saved into the folder above.</p>")
         .append("<input type='file' id='f' multiple><p><button onclick='up()'>UPLOAD TO TV</button></p><progress id='p' max='100' value='0'></progress><div id='s' class='dim'></div></div>")
         .append("<div class='box'><b>Files on the TV</b> <span class='dim'>(tap a file to download it)</span>");
        File parent = dir.getParentFile();
        if (parent != null && allowed(parent)) o.append("<div class='row'><a href='").append(base).append("?dir=").append(enc(parent.getAbsolutePath())).append("'>⬆️  Up one folder</a></div>");
        int n = 0;
        for (File f : FileOps.list(dir, false, FileOps.SORT_NAME)) {
            if (++n > 400) { o.append("<div class='dim'>…more files not shown</div>"); break; }
            String nm = PhoneSetup.esc(f.getName());
            if (f.isDirectory()) {
                o.append("<div class='row'><a href='").append(base).append("?dir=").append(enc(f.getAbsolutePath())).append("'>📁  ").append(nm).append("</a></div>");
            } else {
                o.append("<div class='row'><a href='").append(base).append("/dl?path=").append(enc(f.getAbsolutePath())).append("'>📄  ").append(nm)
                 .append("</a><span class='dim'>").append(FileOps.size(f.length())).append("</span></div>");
            }
        }
        if (n == 0) o.append("<div class='dim'>This folder is empty.</div>");
        o.append("</div><script>var D=").append(jsString(dir.getAbsolutePath())).append(";")
         .append("function up(){var fs=document.getElementById('f').files;if(!fs.length){alert('Choose files first');return;}var i=0;")
         .append("function next(){if(i>=fs.length){document.getElementById('s').textContent='Done! '+fs.length+' file(s) sent to the TV.';setTimeout(function(){location.reload()},1200);return;}")
         .append("var f=fs[i];var x=new XMLHttpRequest();x.open('PUT','").append(base).append("/up?dir='+encodeURIComponent(D)+'&name='+encodeURIComponent(f.name));")
         .append("x.upload.onprogress=function(e){if(e.lengthComputable)document.getElementById('p').value=e.loaded*100/e.total;};")
         .append("x.onload=function(){document.getElementById('s').textContent='Sent '+f.name;i++;next();};")
         .append("x.onerror=function(){document.getElementById('s').textContent='Failed: '+f.name;};")
         .append("document.getElementById('s').textContent='Sending '+f.name+' ('+(i+1)+'/'+fs.length+')';x.send(f);}next();}")
         .append("</script></body></html>");
        return o.toString();
    }

    private static String jsString(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 32 || c == '<' || c == '>') b.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
            else b.append(c);
        }
        return b.append('"').toString();
    }

    private static void sendHtml(OutputStream out, int code, String html) throws IOException {
        byte[] b = html.getBytes(StandardCharsets.UTF_8);
        String head = "HTTP/1.1 " + code + (code == 200 ? " OK" : " Error") + "\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: "
                + b.length + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.ISO_8859_1));
        out.write(b);
        out.flush();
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

    static String stamp() { return new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()); }
}
