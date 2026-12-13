package com.aether.one;

import android.content.Intent;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

/**
 * Store: popular TV apps by category with one-click Open (if installed) or Get
 * (opens the app's Play Store page; when an app's exact Play ID isn't certain,
 * it opens a Play Store search by name instead, which always finds it).
 */
final class StorePage extends Page {

    static final int CARD_W = 210, CARD_H = 110;

    static final class Item {
        final String name, category, desc;
        final String[] pkgs;      // possible package names (TV and phone variants)
        final boolean exact;      // pkgs[0] is a verified Play Store ID
        final boolean featured;   // shown in Home's "Get more apps"
        final int color;

        Item(String name, String category, String desc, boolean exact, boolean featured, int color, String... pkgs) {
            this.name = name; this.category = category; this.desc = desc; this.exact = exact;
            this.featured = featured; this.color = color; this.pkgs = pkgs;
        }
    }

    static final String[] CATEGORIES = {"Streaming", "India", "Music", "Kids", "Cast & mirror", "Browsers", "Tools"};

    static final Item[] CATALOG = {
            new Item("YouTube", "Streaming", "Videos, live and music", true, true, 0xFFCC2B2B, "com.google.android.youtube.tv", "com.amazon.firetv.youtube"),
            new Item("Netflix", "Streaming", "Films and series", true, true, 0xFFB20710, "com.netflix.ninja"),
            new Item("Prime Video", "Streaming", "Amazon originals", true, true, 0xFF1A98FF, "com.amazon.amazonvideo.livingroom", "com.amazon.firebat", "com.amazon.avod.thirdpartyclient"),
            new Item("Disney+", "Streaming", "Disney, Pixar, Marvel", false, false, 0xFF113CCF, "com.disney.disneyplus"),
            new Item("Apple TV", "Streaming", "Apple originals", false, false, 0xFF555555, "com.apple.atve.androidtv.appletv"),
            new Item("Plex", "Streaming", "Your media + free TV", true, false, 0xFFE5A00D, "com.plexapp.android"),
            new Item("Pluto TV", "Streaming", "Free live channels", false, false, 0xFF2E2E2E, "tv.pluto.android"),
            new Item("Twitch", "Streaming", "Live streams", false, false, 0xFF6441A5, "tv.twitch.android.app", "tv.twitch.android.viewer"),

            new Item("JioHotstar", "India", "Cricket, films, shows", false, true, 0xFF0F1D5C, "in.startv.hotstar", "in.startv.hotstartv", "in.startv.hotstar.tv"),
            new Item("ZEE5", "India", "Films, shows, live TV", true, true, 0xFF8230C6, "com.graymatrix.did"),
            new Item("SonyLIV", "India", "Sports, originals", false, true, 0xFF2B2B2B, "com.sonyliv", "com.sonyliv.tv"),
            new Item("JioTV", "India", "Live TV channels", false, false, 0xFF0A2885, "com.jio.jioplay.tv", "com.jio.jioplay.tv.tv"),
            new Item("Sun NXT", "India", "South Indian content", false, false, 0xFFD35400, "com.suntv.sunnxt"),
            new Item("Airtel Xstream", "India", "Live TV + OTT", false, false, 0xFFE40000, "tv.accedo.airtel.wynk"),
            new Item("MX Player", "India", "Free films and shows", false, false, 0xFF1565C0, "com.mxtech.videoplayer.television", "com.mxtech.videoplayer.ad"),
            new Item("Aha", "India", "Telugu and Tamil", false, false, 0xFFE65100, "ahaflix.tv"),

            new Item("YouTube Music", "Music", "Songs and videos", true, false, 0xFFCC2B2B, "com.google.android.youtube.tvmusic"),
            new Item("Spotify", "Music", "Music and podcasts", false, true, 0xFF1DB954, "com.spotify.tv.android"),
            new Item("JioSaavn", "Music", "Bollywood music", false, false, 0xFF2BC5B4, "com.jio.media.jiobeats"),

            new Item("YouTube Kids", "Kids", "Safe videos for kids", true, false, 0xFFE53935, "com.google.android.youtube.tvkids", "com.amazon.firetv.youtube.kids"),

            new Item("AirScreen", "Cast & mirror", "AirPlay, Cast, Miracast", false, true, 0xFF1E88E5, "com.ionitech.airscreen"),

            new Item("Aether Browser", "Browsers", "Built in — with mouse pointer", true, false, 0xFF00838F, "com.aether.one"),
            new Item("TV Bro", "Browsers", "TV web browser", false, false, 0xFF37474F, "com.phlox.tvwebbrowser"),
            new Item("Puffin TV", "Browsers", "Fast cloud browser", false, false, 0xFF4E342E, "com.cloudmosa.puffinTV"),

            new Item("VLC", "Tools", "Plays any video file", true, true, 0xFFEF6C00, "org.videolan.vlc"),
            new Item("Kodi", "Tools", "Media centre", true, false, 0xFF1F7AA8, "org.xbmc.kodi"),
            new Item("Send Files to TV", "Tools", "Phone → TV transfer", false, false, 0xFF00897B, "com.yablio.sendfilestotv"),
            new Item("Downloader", "Tools", "Download apps by URL", false, false, 0xFFF57C00, "com.esaba.downloader"),
            new Item("X-plore", "Tools", "Dual-pane file manager", false, false, 0xFF455A64, "com.lonelycatgames.Xplore"),
    };

    StorePage(MainActivity a) { super(a); }

    @Override String title() { return "Store"; }

    @Override String glyph() { return "store"; }

    private LinearLayout col;

    @Override View build() {
        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        Ui.noClip(sv);
        col = ui.col();
        col.setPadding(0, 0, 0, ui.dp(40));
        sv.addView(col, new FrameLayout.LayoutParams(-1, -2));
        fill();
        return sv;
    }

    private void fill() {
        col.removeAllViews();
        LinearLayout top = ui.row();
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(ui.button("Open Play Store", "store", true, v -> a.openPlayStore(null)));
        top.addView(ui.button("Search Play Store", "search", false, v -> a.searchPlayStore()), ui.lpm(-2, -2, 12, 0, 0, 0));
        top.addView(ui.button("Update apps", "update", false, v -> a.openPlayStoreUpdates()), ui.lpm(-2, -2, 12, 0, 0, 0));
        top.addView(ui.button("Install from link", "download", false, v -> a.installFromLink()), ui.lpm(-2, -2, 12, 0, 0, 0));
        // Buttons scroll sideways on narrow screens; the note has its own line, so nothing
        // in this row can be squeezed to zero width (which made the whole page look empty).
        top.setPadding(ui.dp(6), ui.dp(6), ui.dp(16), ui.dp(6));
        android.widget.HorizontalScrollView tops = new android.widget.HorizontalScrollView(a);
        tops.setHorizontalScrollBarEnabled(false);
        tops.addView(top);
        col.addView(tops, ui.lpm(-1, -2, 0, 0, 0, 0));
        TextView note = ui.text("Apps install from Google Play (Amazon Appstore on Fire TV). Your apps keep their own sign-in.", 12, Ui.FAINT);
        col.addView(note, ui.lpm(-1, -2, 8, 2, 0, 8));

        for (String cat : CATEGORIES) {
            LinearLayout row = ui.row();
            for (Item it : CATALOG) {
                if (!it.category.equals(cat)) continue;
                row.addView(card(a, it), ui.lpm(CARD_W, CARD_H, 0, 0, Ui.GAP, 0));
            }
            col.addView(ui.section(cat), ui.lpm(-2, -2, 6, 16, 0, 2));
            HorizontalScrollView hs = new HorizontalScrollView(a);
            hs.setHorizontalScrollBarEnabled(false);
            Ui.noClip(hs);
            hs.setPadding(ui.dp(6), ui.dp(10), ui.dp(30), ui.dp(10));
            hs.addView(row);
            col.addView(hs);
        }
    }

    @Override void onAppsChanged() { if (col != null) fill(); }

    /** Store card: real app icon when installed, otherwise a colour card with the name. */
    static View card(final MainActivity a, final Item it) {
        final Ui ui = a.ui;
        final App installed = a.installedPkg(it);
        FrameLayout f = new FrameLayout(a);
        android.graphics.drawable.GradientDrawable bg = ui.gradient(Ui.alpha(it.color, 0xD0), Ui.alpha(it.color, 0x50), Ui.RADIUS);
        android.graphics.drawable.GradientDrawable ring = ui.ring(Ui.RADIUS);
        f.setBackground(bg);
        f.setForeground(ring);
        LinearLayout col = ui.col();
        col.setPadding(ui.dp(16), ui.dp(12), ui.dp(14), ui.dp(10));
        LinearLayout head = ui.row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        if (installed != null) {
            ImageView iv = new ImageView(a);
            a.bindSmallIcon(installed, iv);
            head.addView(iv, ui.lp(30, 30));
        } else if (it.pkgs[0].equals(a.getPackageName())) {
            head.addView(ui.glyph("browser", 28, Ui.TEXT));
        } else {
            TextView letter = ui.medium(it.name.substring(0, 1), 18, 0xFFFFFFFF);
            letter.setGravity(Gravity.CENTER);
            letter.setBackground(ui.solid(0x33FFFFFF, 15));
            head.addView(letter, ui.lp(30, 30));
        }
        TextView name = ui.medium(it.name, 15, 0xFFFFFFFF);
        Ui.oneLine(name);
        head.addView(name, ui.lpm(-2, -2, 10, 0, 0, 0));
        col.addView(head);
        TextView desc = ui.text(it.desc, 12, 0xCCFFFFFF);
        Ui.oneLine(desc);
        col.addView(desc, ui.lpm(-1, -2, 0, 6, 0, 0));
        boolean builtIn = it.pkgs[0].equals(a.getPackageName());
        TextView act = ui.medium(builtIn || installed != null ? "OPEN" : "GET", 12, 0xFF000000);
        act.setLetterSpacing(0.15f);
        act.setGravity(Gravity.CENTER);
        act.setBackground(ui.solid(0xEEFFFFFF, 20));
        act.setPadding(ui.dp(14), ui.dp(3), ui.dp(14), ui.dp(3));
        LinearLayout.LayoutParams al = ui.lpm(-2, -2, 0, 8, 0, 0);
        col.addView(act, al);
        f.addView(col);
        ui.card(f, null, ring, 1.07f, null);
        f.setOnClickListener(v -> {
            if (builtIn) a.openBrowser(null);
            else if (installed != null) a.launchApp(installed, v);
            else a.getApp(it);
        });
        return f;
    }

    static Item find(String name) {
        String n = name.toLowerCase(Locale.ROOT).replace(" ", "");
        for (Item it : CATALOG) if (it.name.toLowerCase(Locale.ROOT).replace(" ", "").equals(n)) return it;
        for (Item it : CATALOG) if (it.name.toLowerCase(Locale.ROOT).replace(" ", "").contains(n) || n.contains(it.name.toLowerCase(Locale.ROOT).replace(" ", ""))) return it;
        return null;
    }

    static Intent playIntent(Item it) {
        if (it.exact) return new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + it.pkgs[0]));
        return new Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(it.name) + "&c=apps"));
    }
}
