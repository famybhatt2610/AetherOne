package com.aether.one;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

/**
 * Self-update from this project's GitHub Releases. The release APK is tiny
 * (~150 KB). The release title says "(build N)", so a check first compares N
 * with the installed version and downloads only a newer APK, then confirms its
 * version code. Installing uses Android's own package installer.
 */
final class Updater {

    static final String RELEASES = "https://api.github.com/repos/famybhatt2610/AetherOne/releases/latest";

    static final class Result {
        final File apk; final String version; final String error;
        Result(File apk, String version, String error) { this.apk = apk; this.version = version; this.error = error; }
    }

    /** Blocks on the network. apk != null means a newer version was downloaded. */
    static Result check(Context c) {
        try {
            Net.Resp r = Net.call("GET", RELEASES, null, 10000, "Accept", "application/vnd.github+json", "User-Agent", "AetherOne-Updater");
            if (r.code >= 400) return new Result(null, null, "No release found yet.");
            JSONObject rel = new JSONObject(r.body);
            PackageInfo cur = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            // The release title carries "(build N)": skip the download when it isn't newer.
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("build (\\d+)").matcher(rel.optString("name"));
            if (m.find() && Long.parseLong(m.group(1)) <= code(cur)) return new Result(null, cur.versionName, null);
            JSONArray assets = rel.getJSONArray("assets");
            String url = null;
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                String n = a.optString("name");
                if (n.equals("AetherOne.apk")) { url = a.getString("browser_download_url"); break; }
                if (url == null && n.endsWith(".apk") && !n.contains("HomeButton")) url = a.getString("browser_download_url");
            }
            if (url == null) return new Result(null, null, "No APK in the latest release.");
            byte[] bytes = Net.bytes(url);
            File dir = new File(c.getCacheDir(), "update");
            dir.mkdirs();
            File apk = new File(dir, "AetherOne-update.apk");
            try (OutputStream o = new FileOutputStream(apk)) { o.write(bytes); }
            PackageInfo nu = c.getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(), 0);
            if (nu == null) { apk.delete(); return new Result(null, null, "The downloaded update is damaged. Try again later."); }
            if (code(nu) <= code(cur)) { apk.delete(); return new Result(null, cur.versionName, null); }
            return new Result(apk, nu.versionName, null);
        } catch (Exception e) {
            return new Result(null, null, "Couldn't check for updates. Check the internet connection.");
        }
    }

    @SuppressWarnings("deprecation")
    static long code(PackageInfo p) {
        return Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode;
    }
}
