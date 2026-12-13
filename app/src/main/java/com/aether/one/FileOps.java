package com.aether.one;

import android.os.Environment;
import android.os.StatFs;
import android.webkit.MimeTypeMap;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** File engine for the file manager. Pure java.io so it works on every Android version. */
final class FileOps {

    interface Progress {
        /** Return false to cancel. */
        boolean update(long done, long total, String current);
    }

    static final class Cancelled extends IOException {
        Cancelled() { super("Cancelled"); }
    }

    // ------------------------------------------------------------------ volumes

    static final class Volume {
        final String name; final File dir; final boolean removable;
        Volume(String name, File dir, boolean removable) { this.name = name; this.dir = dir; this.removable = removable; }
    }

    /** Internal storage plus USB drives / SD cards (found under /storage). */
    static List<Volume> volumes() {
        List<Volume> out = new ArrayList<>();
        File internal = Environment.getExternalStorageDirectory();
        out.add(new Volume("Internal storage", internal, false));
        String internalPath = canonical(internal);
        File storage = new File("/storage");
        File[] list = storage.listFiles();
        if (list != null) {
            Arrays.sort(list);
            int n = 1;
            for (File f : list) {
                String nm = f.getName();
                if (nm.equals("emulated") || nm.equals("self") || nm.equals("sdcard0") || !f.isDirectory()) continue;
                // Older Android also mounts the main storage under /storage (e.g. /storage/sdcard).
                if (canonical(f).equals(internalPath)) continue;
                if (f.canRead()) out.add(new Volume("USB / SD drive" + (n > 1 ? " " + n : "") + "  (" + nm + ")", f, true));
                n++;
            }
        }
        return out;
    }

    private static String canonical(File f) {
        try { return f.getCanonicalPath(); } catch (Exception e) { return f.getAbsolutePath(); }
    }

    static long[] space(File dir) {
        try {
            StatFs s = new StatFs(dir.getPath());
            return new long[]{s.getTotalBytes(), s.getAvailableBytes()};
        } catch (Exception e) {
            return new long[]{0, 0};
        }
    }

    // ------------------------------------------------------------------ listing

    static final int SORT_NAME = 0, SORT_DATE = 1, SORT_SIZE = 2, SORT_TYPE = 3;

    static List<File> list(File dir, boolean hidden, final int sort) {
        List<File> out = new ArrayList<>();
        File[] fs = dir.listFiles();
        if (fs == null) return out;
        for (File f : fs) if (hidden || !f.getName().startsWith(".")) out.add(f);
        Collections.sort(out, (x, y) -> {
            if (x.isDirectory() != y.isDirectory()) return x.isDirectory() ? -1 : 1;
            switch (sort) {
                case SORT_DATE: return Long.compare(y.lastModified(), x.lastModified());
                case SORT_SIZE: return Long.compare(y.length(), x.length());
                case SORT_TYPE: {
                    int c = ext(x.getName()).compareTo(ext(y.getName()));
                    if (c != 0) return c;
                }
                // fall through
                default: return x.getName().compareToIgnoreCase(y.getName());
            }
        });
        return out;
    }

    // ------------------------------------------------------------------ types

    static String ext(String name) {
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    static String mime(String name) {
        String e = ext(name);
        String m = e.isEmpty() ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(e);
        if (m != null) return m;
        switch (e) {
            case "apk": return "application/vnd.android.package-archive";
            case "mkv": return "video/x-matroska";
            case "ts": case "m2ts": return "video/mp2t";
            case "flac": return "audio/flac";
            case "opus": return "audio/ogg";
            case "srt": case "log": case "md": case "ini": case "cfg": case "conf": case "csv": return "text/plain";
            case "json": return "application/json";
            default: return "*/*";
        }
    }

    static String kind(File f) {
        if (f.isDirectory()) return "folder";
        String m = mime(f.getName()), e = ext(f.getName());
        if (e.equals("apk")) return "apk";
        if (e.equals("zip")) return "zip";
        if (e.equals("pdf")) return "pdf";
        if (m.startsWith("image/")) return "image";
        if (m.startsWith("video/")) return "video";
        if (m.startsWith("audio/")) return "audio";
        if (m.startsWith("text/") || m.equals("application/json") || m.equals("application/xml")) return "text";
        return "file";
    }

    static String size(long b) {
        if (b < 1024) return b + " B";
        String[] u = {"KB", "MB", "GB", "TB"};
        double v = b;
        int i = -1;
        do { v /= 1024; i++; } while (v >= 1024 && i < u.length - 1);
        return new DecimalFormat(v >= 100 ? "0" : "0.#").format(v) + " " + u[i];
    }

    static long totalSize(File f) {
        if (!f.isDirectory()) return f.length();
        long t = 0;
        File[] fs = f.listFiles();
        if (fs != null) for (File c : fs) t += totalSize(c);
        return t;
    }

    static int countFiles(File f) {
        if (!f.isDirectory()) return 1;
        int n = 0;
        File[] fs = f.listFiles();
        if (fs != null) for (File c : fs) n += countFiles(c);
        return n;
    }

    /** "name (2).ext" if name already exists in dir. */
    static File unique(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists()) return f;
        String base = name, ex = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) { base = name.substring(0, dot); ex = name.substring(dot); }
        for (int i = 2; i < 10000; i++) {
            f = new File(dir, base + " (" + i + ")" + ex);
            if (!f.exists()) return f;
        }
        return new File(dir, base + " " + System.currentTimeMillis() + ex);
    }

    static boolean isInside(File child, File parent) {
        try {
            String c = child.getCanonicalPath(), p = parent.getCanonicalPath();
            return c.equals(p) || c.startsWith(p.endsWith("/") ? p : p + "/");
        } catch (IOException e) {
            return false;
        }
    }

    static boolean validName(String n) {
        return n != null && !n.trim().isEmpty() && !n.contains("/") && !n.equals(".") && !n.equals("..") && n.length() < 250;
    }

    // ------------------------------------------------------------------ copy / move / delete

    static void copy(List<File> sources, File destDir, Progress p) throws IOException {
        long total = 0;
        for (File s : sources) total += totalSize(s);
        long[] done = {0};
        for (File s : sources) {
            if (s.isDirectory() && isInside(destDir, s)) throw new IOException("Can't copy a folder into itself");
            copyOne(s, unique(destDir, s.getName()), done, total, p);
        }
    }

    private static void copyOne(File src, File dst, long[] done, long total, Progress p) throws IOException {
        if (src.isDirectory()) {
            if (!dst.mkdirs() && !dst.isDirectory()) throw new IOException("Can't create " + dst.getName());
            File[] fs = src.listFiles();
            if (fs != null) for (File c : fs) copyOne(c, new File(dst, c.getName()), done, total, p);
            return;
        }
        try (InputStream in = new BufferedInputStream(new FileInputStream(src));
             OutputStream out = new BufferedOutputStream(new FileOutputStream(dst))) {
            byte[] buf = new byte[64 * 1024];
            int n;
            long lastReport = 0;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                done[0] += n;
                if (done[0] - lastReport > 512 * 1024) {
                    lastReport = done[0];
                    if (p != null && !p.update(done[0], total, src.getName())) { out.close(); dst.delete(); throw new Cancelled(); }
                }
            }
        }
        dst.setLastModified(src.lastModified());
        if (p != null && !p.update(done[0], total, src.getName())) throw new Cancelled();
    }

    static void move(List<File> sources, File destDir, Progress p) throws IOException {
        List<File> needCopy = new ArrayList<>();
        for (File s : sources) {
            File target = unique(destDir, s.getName());
            if (s.isDirectory() && isInside(destDir, s)) throw new IOException("Can't move a folder into itself");
            if (!s.renameTo(target)) needCopy.add(s);   // different drive: copy then delete
        }
        if (!needCopy.isEmpty()) {
            copy(needCopy, destDir, p);
            for (File s : needCopy) delete(s, null);
        }
    }

    static void delete(File f, Progress p) throws IOException {
        if (f.isDirectory()) {
            File[] fs = f.listFiles();
            if (fs != null) for (File c : fs) delete(c, p);
        }
        if (p != null && !p.update(0, 0, f.getName())) throw new Cancelled();
        if (!f.delete() && f.exists()) throw new IOException("Can't delete " + f.getName());
    }

    // ------------------------------------------------------------------ zip

    static void zip(List<File> sources, File outZip, Progress p) throws IOException {
        long total = 0;
        for (File s : sources) total += totalSize(s);
        long[] done = {0};
        try (ZipOutputStream z = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(outZip)))) {
            for (File s : sources) zipOne(z, s, s.getName(), done, total, p);
        } catch (IOException e) {
            outZip.delete();
            throw e;
        }
    }

    private static void zipOne(ZipOutputStream z, File f, String name, long[] done, long total, Progress p) throws IOException {
        if (f.isDirectory()) {
            z.putNextEntry(new ZipEntry(name + "/"));
            z.closeEntry();
            File[] fs = f.listFiles();
            if (fs != null) for (File c : fs) zipOne(z, c, name + "/" + c.getName(), done, total, p);
            return;
        }
        ZipEntry e = new ZipEntry(name);
        e.setTime(f.lastModified());
        z.putNextEntry(e);
        try (InputStream in = new BufferedInputStream(new FileInputStream(f))) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                z.write(buf, 0, n);
                done[0] += n;
            }
        }
        z.closeEntry();
        if (p != null && !p.update(done[0], total, f.getName())) throw new Cancelled();
    }

    /** Extracts safely: entries that try to escape the target folder ("zip slip") are refused. */
    static void unzip(File zip, File outDir, Progress p) throws IOException {
        if (!outDir.mkdirs() && !outDir.isDirectory()) throw new IOException("Can't create " + outDir.getName());
        long total = zip.length(), done = 0;
        try (ZipInputStream z = new ZipInputStream(new BufferedInputStream(new FileInputStream(zip)))) {
            ZipEntry e;
            byte[] buf = new byte[64 * 1024];
            while ((e = z.getNextEntry()) != null) {
                File target = new File(outDir, e.getName());
                if (!isInside(target, outDir)) throw new IOException("Unsafe file name in ZIP: " + e.getName());
                if (e.isDirectory()) {
                    target.mkdirs();
                    continue;
                }
                File parent = target.getParentFile();
                if (parent != null) parent.mkdirs();
                try (OutputStream out = new BufferedOutputStream(new FileOutputStream(target))) {
                    int n;
                    while ((n = z.read(buf)) > 0) out.write(buf, 0, n);
                }
                done += Math.max(0, e.getCompressedSize());
                if (p != null && !p.update(Math.min(done, total), total, e.getName())) throw new Cancelled();
            }
        }
    }

    static String readText(File f, int maxBytes) throws IOException {
        byte[] b = new byte[(int) Math.min(f.length(), maxBytes)];
        try (InputStream in = new FileInputStream(f)) {
            int off = 0, n;
            while (off < b.length && (n = in.read(b, off, b.length - off)) > 0) off += n;
            return new String(b, 0, off, "UTF-8");
        }
    }
}
