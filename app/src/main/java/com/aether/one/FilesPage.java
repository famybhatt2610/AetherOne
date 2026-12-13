package com.aether.one;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Environment;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * File manager: internal storage and USB drives, copy / cut / paste, rename,
 * delete, new folder, multi-select, ZIP and unzip, sort, hidden files, built-in
 * image / text viewer and video / music player, APK install, open-with other
 * apps, and phone <-> TV transfer over Wi-Fi.
 */
final class FilesPage extends Page {

    private static final String[] SORTS = {"Name", "Date", "Size", "Type"};

    private File dir;
    private final List<File> items = new ArrayList<>();
    private final Set<File> selected = new LinkedHashSet<>();
    static final List<File> clip = new ArrayList<>();
    static boolean clipCut;
    private final ExecutorService ops = Executors.newSingleThreadExecutor();

    private LinearLayout volumesBox, toolbar;
    private TextView pathText, emptyText;
    private ListView list;
    private Adapter adapter;
    private View noAccess, browser;
    private TransferServer transfer;

    FilesPage(MainActivity a) { super(a); }

    @Override String title() { return "Files"; }

    @Override String glyph() { return "files"; }

    @Override View build() {
        LinearLayout root = ui.row();

        // ---- left: storage + places
        ScrollView leftScroll = new ScrollView(a);
        leftScroll.setVerticalScrollBarEnabled(false);
        Ui.noClip(leftScroll);
        LinearLayout left = ui.col();
        left.setPadding(ui.dp(8), ui.dp(4), ui.dp(10), ui.dp(30));
        left.addView(ui.section("Storage"), ui.lpm(-2, -2, 2, 2, 0, 6));
        volumesBox = ui.col();
        left.addView(volumesBox);
        left.addView(ui.section("Phone"), ui.lpm(-2, -2, 2, 14, 0, 6));
        left.addView(ui.button("Phone transfer", "phone", true, v -> startTransfer()), ui.lpm(-1, -2, 0, 0, 0, 0));
        left.addView(ui.section("Places"), ui.lpm(-2, -2, 2, 14, 0, 6));
        String[][] places = {{"Download", "download"}, {"Movies", "video"}, {"Music", "audio"}, {"Pictures", "image"}, {"DCIM", "image"}, {"Documents", "text"}};
        for (final String[] pl : places) {
            TextView b = ui.button(pl[0], pl[1], false, v -> open(new File(Environment.getExternalStorageDirectory(), pl[0])));
            left.addView(b, ui.lpm(-1, -2, 0, 0, 0, 8));
        }
        root.addView(Ui.clipped(leftScroll), ui.lp(230, -1));
        leftScroll.addView(left);

        // ---- right: path, toolbar, list
        FrameLayout rightFrame = new FrameLayout(a);
        LinearLayout right = ui.col();
        browser = right;
        pathText = ui.light("", 18, Ui.TEXT);
        Ui.oneLine(pathText);
        right.addView(pathText, ui.lpm(-1, -2, 4, 0, 0, 4));
        toolbar = ui.row();
        toolbar.setPadding(ui.dp(2), ui.dp(4), ui.dp(12), ui.dp(4));
        android.widget.HorizontalScrollView tools = new android.widget.HorizontalScrollView(a);
        tools.setHorizontalScrollBarEnabled(false);
        tools.addView(toolbar);
        right.addView(tools, ui.lpm(-1, -2, 0, 0, 0, 2));
        list = new ListView(a);
        list.setDivider(null);
        list.setVerticalScrollBarEnabled(true);
        list.setSelector(ui.solid(Ui.alpha(ui.accent, 0x30), 12));
        android.graphics.drawable.GradientDrawable sel = ui.solid(Ui.alpha(ui.accent, 0x30), 12);
        sel.setStroke(ui.dp(2), ui.accent);
        list.setSelector(sel);
        list.setDrawSelectorOnTop(false);
        list.setBackground(ui.glass(Ui.RADIUS));
        list.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), ui.dp(8));
        list.setClipToPadding(false);
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> { if (pos < items.size()) openItem(items.get(pos)); });
        list.setOnItemLongClickListener((p, v, pos, id) -> { if (pos < items.size()) itemMenu(items.get(pos)); return true; });
        list.setOnKeyListener((v, code, e) -> {
            if (code == KeyEvent.KEYCODE_MENU && e.getAction() == KeyEvent.ACTION_UP) {
                int pos = list.getSelectedItemPosition();
                if (pos >= 0 && pos < items.size()) { itemMenu(items.get(pos)); return true; }
            }
            return false;
        });
        right.addView(Ui.clipped(list), new LinearLayout.LayoutParams(-1, 0, 1f));
        emptyText = ui.text("", 14, Ui.FAINT);
        right.addView(emptyText, ui.lpm(-2, -2, 8, 6, 0, 0));
        rightFrame.addView(right, new FrameLayout.LayoutParams(-1, -1));

        noAccess = buildNoAccess();
        rightFrame.addView(noAccess, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(0, -1, 1f);
        rl.leftMargin = ui.dp(10);
        root.addView(rightFrame, rl);

        if (dir == null) dir = Environment.getExternalStorageDirectory();
        refreshAccess();
        return root;
    }

    private View buildNoAccess() {
        LinearLayout c = ui.col();
        c.setGravity(Gravity.CENTER);
        c.setBackground(ui.glass(Ui.RADIUS));
        c.addView(ui.glyph("lock", 54, ui.accent));
        TextView t = ui.light("Allow Aether One to manage your files", 22, Ui.TEXT);
        t.setGravity(Gravity.CENTER);
        c.addView(t, ui.lpm(-2, -2, 0, 16, 0, 6));
        TextView s = ui.text("Needed to browse, copy and play files on the TV and USB drives.\nOnly you decide — you can turn it off any time in Settings → Apps.", 14, Ui.DIM);
        s.setGravity(Gravity.CENTER);
        c.addView(s);
        c.addView(ui.button("Allow access", "check", true, v -> a.requestStorage(this::refreshAccess)), ui.lpm(-2, -2, 0, 22, 0, 0));
        return c;
    }

    void refreshAccess() {
        if (list == null) return;
        boolean ok = a.hasStorage();
        noAccess.setVisibility(ok ? View.GONE : View.VISIBLE);
        browser.setVisibility(ok ? View.VISIBLE : View.INVISIBLE);
        fillVolumes();
        if (ok) open(dir);
    }

    private void fillVolumes() {
        volumesBox.removeAllViews();
        for (final FileOps.Volume v : FileOps.volumes()) {
            long[] sp = FileOps.space(v.dir);
            FrameLayout t = ui.tile(v.removable ? "usb" : "storage", v.name,
                    sp[0] > 0 ? FileOps.size(sp[1]) + " free of " + FileOps.size(sp[0]) : v.dir.getPath(), 214, 96, x -> open(v.dir));
            if (sp[0] > 0) {
                ProgressBar pb = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
                pb.setMax(100);
                pb.setProgress((int) (100 - sp[1] * 100 / Math.max(1, sp[0])));
                pb.setProgressTintList(android.content.res.ColorStateList.valueOf(ui.accent));
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, ui.dp(4), Gravity.BOTTOM);
                lp.setMargins(ui.dp(16), 0, ui.dp(16), ui.dp(8));
                t.addView(pb, lp);
            }
            volumesBox.addView(t, ui.lpm(214, 96, 0, 0, 0, 10));
        }
    }

    // ------------------------------------------------------------------ navigation

    void open(File d) {
        if (d == null) return;
        if (!d.exists()) d.mkdirs();
        if (!d.isDirectory()) return;
        dir = d;
        reload();
    }

    void reload() {
        if (list == null) return;
        items.clear();
        boolean hidden = a.prefs.getBoolean("files_hidden", false);
        items.addAll(FileOps.list(dir, hidden, a.prefs.getInt("files_sort", 0)));
        selected.retainAll(items);
        adapter.notifyDataSetChanged();
        pathText.setText(dir.getAbsolutePath());
        emptyText.setText(items.isEmpty() ? (dir.canRead() ? "This folder is empty." : "This folder can't be opened.")
                : items.size() + " items" + (selected.isEmpty() ? "" : "  ·  " + selected.size() + " selected"));
        buildToolbar();
    }

    private void buildToolbar() {
        toolbar.removeAllViews();
        add(ui.button("Up", "up", false, v -> up()));
        if (!selected.isEmpty()) {
            add(ui.button("Copy " + selected.size(), "copy", true, v -> toClip(false)));
            add(ui.button("Cut", "cut", false, v -> toClip(true)));
            add(ui.button("Delete", "trash", false, v -> confirmDelete(new ArrayList<>(selected))));
            add(ui.button("Zip", "zip", false, v -> zipSelected()));
            add(ui.button("Clear", "close", false, v -> { selected.clear(); reload(); }));
        } else {
            if (!clip.isEmpty()) add(ui.button("Paste " + clip.size(), "paste", true, v -> paste()));
            add(ui.button("New folder", "plus", false, v -> newFolder()));
            add(ui.button("Sort: " + SORTS[a.prefs.getInt("files_sort", 0)], "sort", false, v -> pickSort()));
            add(ui.button(a.prefs.getBoolean("files_hidden", false) ? "Hide hidden" : "Show hidden", "eye", false, v -> {
                a.prefs.edit().putBoolean("files_hidden", !a.prefs.getBoolean("files_hidden", false)).apply();
                reload();
            }));
        }
    }

    private void add(View v) { toolbar.addView(v, ui.lpm(-2, -2, 0, 0, 10, 0)); }

    private void up() {
        File p = dir.getParentFile();
        if (p != null && p.canRead() && !p.getAbsolutePath().equals("/") && !p.getAbsolutePath().equals("/storage/emulated")) open(p);
        else a.toast("This is the top of the drive");
    }

    @Override boolean onBack() {
        if (!selected.isEmpty()) { selected.clear(); reload(); return true; }
        File p = dir == null ? null : dir.getParentFile();
        File top = Environment.getExternalStorageDirectory();
        if (list != null && list.hasFocus() && p != null && !dir.equals(top) && p.canRead()) { open(p); return true; }
        return false;
    }

    @Override boolean onKey(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_MENU && list != null && list.hasFocus()) {
            int pos = list.getSelectedItemPosition();
            if (pos >= 0 && pos < items.size()) { itemMenu(items.get(pos)); return true; }
        }
        return false;
    }

    @Override boolean focusContent() {
        if (list != null && list.getVisibility() == View.VISIBLE && browser.getVisibility() == View.VISIBLE && !items.isEmpty()) return list.requestFocus();
        return super.focusContent();
    }

    @Override void onShow() { refreshAccess(); }

    // ------------------------------------------------------------------ opening

    private void openItem(File f) {
        if (f.isDirectory()) { open(f); return; }
        String k = FileOps.kind(f);
        switch (k) {
            case "image": a.startActivity(new Intent(a, ViewerActivity.class).putExtra("path", f.getAbsolutePath()).putExtra("mode", "image")); break;
            case "text": a.startActivity(new Intent(a, ViewerActivity.class).putExtra("path", f.getAbsolutePath()).putExtra("mode", "text")); break;
            case "video":
            case "audio": a.startActivity(new Intent(a, PlayerActivity.class).putExtra("path", f.getAbsolutePath())); break;
            case "apk": a.installApk(f); break;
            case "zip":
                a.dialog().setTitle(f.getName()).setItems(new String[]{"Extract here", "Open with another app"}, (d, w) -> {
                    if (w == 0) extract(f); else openWith(f);
                }).show();
                break;
            default: openWith(f);
        }
    }

    void openWith(File f) {
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(FilesProvider.uriFor(a, f), FileOps.mime(f.getName()));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            a.startActivity(Intent.createChooser(i, "Open " + f.getName() + " with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            a.toast("No app on this TV can open this file. Get one from the Store (e.g. VLC).");
        }
    }

    private void itemMenu(final File f) {
        final List<String> opts = new ArrayList<>();
        opts.add(selected.contains(f) ? "Unselect" : "Select");
        opts.add("Open");
        if (!f.isDirectory()) opts.add("Open with…");
        opts.add("Copy");
        opts.add("Cut (move)");
        opts.add("Rename");
        opts.add("Delete");
        opts.add("Compress to ZIP");
        if (FileOps.ext(f.getName()).equals("zip")) opts.add("Extract here");
        if (FileOps.ext(f.getName()).equals("apk")) opts.add("Install");
        opts.add("Details");
        a.dialog().setTitle(f.getName()).setItems(opts.toArray(new String[0]), (d, w) -> {
            switch (opts.get(w)) {
                case "Select": selected.add(f); reload(); break;
                case "Unselect": selected.remove(f); reload(); break;
                case "Open": openItem(f); break;
                case "Open with…": openWith(f); break;
                case "Copy": clip.clear(); clip.add(f); clipCut = false; a.toast("Copied. Open a folder and press PASTE."); reload(); break;
                case "Cut (move)": clip.clear(); clip.add(f); clipCut = true; a.toast("Cut. Open a folder and press PASTE."); reload(); break;
                case "Rename": rename(f); break;
                case "Delete": List<File> one = new ArrayList<>(); one.add(f); confirmDelete(one); break;
                case "Compress to ZIP": List<File> z = new ArrayList<>(); z.add(f); zip(z, f.getName()); break;
                case "Extract here": extract(f); break;
                case "Install": a.installApk(f); break;
                case "Details": details(f); break;
            }
        }).show();
    }

    private void details(final File f) {
        final TextView t = ui.text("Calculating…", 15, Ui.TEXT);
        t.setPadding(ui.dp(24), ui.dp(10), ui.dp(24), 0);
        a.dialog().setTitle(f.getName()).setView(t).setPositiveButton("Close", null).show();
        ops.execute(() -> {
            final String info = "Location: " + f.getParent() + "\nSize: " + FileOps.size(FileOps.totalSize(f))
                    + (f.isDirectory() ? "\nFiles: " + FileOps.countFiles(f) : "\nType: " + FileOps.mime(f.getName()))
                    + "\nModified: " + new SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(new Date(f.lastModified()))
                    + "\nReadable: " + (f.canRead() ? "yes" : "no") + "   Writable: " + (f.canWrite() ? "yes" : "no");
            a.handler.post(() -> t.setText(info));
        });
    }

    // ------------------------------------------------------------------ operations

    private void toClip(boolean cut) {
        clip.clear();
        clip.addAll(selected);
        clipCut = cut;
        selected.clear();
        a.toast((cut ? "Cut " : "Copied ") + clip.size() + " item(s). Open a folder and press PASTE.");
        reload();
    }

    private void paste() {
        final List<File> src = new ArrayList<>(clip);
        final boolean cut = clipCut;
        final File target = dir;
        run(cut ? "Moving" : "Copying", p -> {
            if (cut) FileOps.move(src, target, p); else FileOps.copy(src, target, p);
        }, () -> { if (cut) clip.clear(); });
    }

    private void confirmDelete(final List<File> fs) {
        a.confirm("Delete " + (fs.size() == 1 ? "“" + fs.get(0).getName() + "”" : fs.size() + " items") + "?",
                "This can't be undone.", "Delete", () -> run("Deleting", p -> { for (File f : fs) FileOps.delete(f, p); }, () -> selected.clear()));
    }

    private void zipSelected() {
        List<File> fs = new ArrayList<>(selected);
        zip(fs, fs.size() == 1 ? fs.get(0).getName() : "Archive " + TransferServer.stamp());
        selected.clear();
    }

    private void zip(final List<File> fs, String baseName) {
        final File out = FileOps.unique(dir, baseName.replaceAll("\\.zip$", "") + ".zip");
        run("Compressing", p -> FileOps.zip(fs, out, p), null);
    }

    private void extract(final File zip) {
        String base = zip.getName().replaceAll("(?i)\\.zip$", "");
        final File out = FileOps.unique(zip.getParentFile(), base);
        run("Extracting", p -> FileOps.unzip(zip, out, p), null);
    }

    private void newFolder() {
        final EditText e = new EditText(a);
        e.setSingleLine(true);
        e.setText("New folder");
        e.selectAll();
        a.dialog().setTitle("NEW FOLDER").setView(a.wrap(e)).setPositiveButton("Create", (d, w) -> {
            String n = e.getText().toString().trim();
            if (!FileOps.validName(n)) { a.toast("That name can't be used"); return; }
            File f = new File(dir, n);
            if (f.exists()) a.toast("Something with that name already exists");
            else if (!f.mkdirs()) a.toast("Can't create a folder here");
            reload();
        }).setNegativeButton("Cancel", null).show();
    }

    private void rename(final File f) {
        final EditText e = new EditText(a);
        e.setSingleLine(true);
        e.setText(f.getName());
        int dot = f.getName().lastIndexOf('.');
        if (dot > 0 && !f.isDirectory()) e.setSelection(0, dot); else e.selectAll();
        a.dialog().setTitle("RENAME").setView(a.wrap(e)).setPositiveButton("Rename", (d, w) -> {
            String n = e.getText().toString().trim();
            if (!FileOps.validName(n)) { a.toast("That name can't be used"); return; }
            File t = new File(f.getParentFile(), n);
            if (t.exists()) a.toast("Something with that name already exists");
            else if (!f.renameTo(t)) a.toast("Can't rename here");
            reload();
        }).setNegativeButton("Cancel", null).show();
    }

    private void pickSort() {
        a.dialog().setTitle("SORT BY").setSingleChoiceItems(SORTS, a.prefs.getInt("files_sort", 0), (d, w) -> {
            a.prefs.edit().putInt("files_sort", w).apply();
            d.dismiss();
            reload();
        }).show();
    }

    interface Job { void run(FileOps.Progress p) throws IOException; }

    /** Runs a file job in the background with a progress dialog and a Cancel button. */
    private void run(final String title, final Job job, final Runnable after) {
        final boolean[] cancelled = {false};
        LinearLayout box = ui.col();
        box.setPadding(ui.dp(24), ui.dp(12), ui.dp(24), ui.dp(4));
        final TextView t = ui.text("Starting…", 14, Ui.DIM);
        Ui.oneLine(t);
        final ProgressBar pb = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(1000);
        pb.setProgressTintList(android.content.res.ColorStateList.valueOf(ui.accent));
        box.addView(t);
        box.addView(pb, ui.lpm(-1, -2, 0, 10, 0, 0));
        final AlertDialog dlg = a.dialog().setTitle(title.toUpperCase(Locale.ROOT)).setView(box)
                .setNegativeButton("Cancel", (d, w) -> cancelled[0] = true).setCancelable(false).create();
        dlg.show();
        ops.execute(() -> {
            String error = null;
            try {
                job.run((done, total, cur) -> {
                    a.handler.post(() -> {
                        t.setText(cur);
                        if (total > 0) pb.setProgress((int) (done * 1000 / total));
                    });
                    return !cancelled[0];
                });
            } catch (FileOps.Cancelled c) {
                error = "Cancelled";
            } catch (Exception e) {
                error = e.getMessage() == null ? "Something went wrong" : e.getMessage();
            }
            final String err = error;
            a.handler.post(() -> {
                try { dlg.dismiss(); } catch (Exception ignored) { }
                if (after != null && err == null) after.run();
                a.toast(err == null ? title + " finished" : err);
                reload();
            });
        });
    }

    // ------------------------------------------------------------------ phone transfer

    private void startTransfer() {
        final File target = dir != null && dir.canWrite() ? dir : new File(Environment.getExternalStorageDirectory(), "Download");
        target.mkdirs();
        transfer = new TransferServer(FileOps.volumes(), target, f -> a.handler.post(() -> { a.toast("Received " + f.getName()); reload(); }));
        String url = transfer.start();
        if (url == null) { a.toast("Connect the TV to Wi-Fi or Ethernet first"); transfer = null; return; }
        final Bitmap qr = MainActivity.qrBitmap(url, ui.dp(200));
        LinearLayout l = ui.row();
        l.setPadding(ui.dp(24), ui.dp(12), ui.dp(24), ui.dp(4));
        l.setGravity(Gravity.CENTER_VERTICAL);
        final ImageView iv = new ImageView(a);
        iv.setImageBitmap(qr);
        l.addView(iv, ui.lp(200, 200));
        TextView t = ui.text("Send files between your phone and this TV:\n\n"
                + "1.  Connect the phone to the same Wi-Fi.\n"
                + "2.  Scan this code with the phone camera.\n"
                + "3.  Upload photos, videos, music or APKs — or tap a TV file to download it.\n\n"
                + "Saving into: " + target.getAbsolutePath() + "\n\n" + url, 14, Ui.TEXT);
        t.setLineSpacing(0, 1.15f);
        l.addView(t, ui.lpm(0, -2, 24, 0, 0, 0));
        ((LinearLayout.LayoutParams) t.getLayoutParams()).weight = 1;
        AlertDialog d = a.dialog().setTitle("PHONE ⇄ TV TRANSFER").setView(l).setNegativeButton("Stop", null).create();
        d.setOnDismissListener(x -> {
            if (transfer != null) transfer.stop();
            transfer = null;
            iv.setImageDrawable(null);
            qr.recycle();
            reload();
        });
        d.show();
    }

    // ------------------------------------------------------------------ list adapter

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int i) { return items.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int pos, View convert, ViewGroup parent) {
            Row r;
            if (convert == null) {
                r = new Row();
                LinearLayout l = ui.row();
                l.setGravity(Gravity.CENTER_VERTICAL);
                l.setPadding(ui.dp(14), ui.dp(9), ui.dp(16), ui.dp(9));
                r.icon = new ImageView(a);
                l.addView(r.icon, ui.lp(28, 28));
                r.name = ui.text(15, Ui.TEXT);
                Ui.oneLine(r.name);
                LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1f);
                nl.leftMargin = ui.dp(14);
                l.addView(r.name, nl);
                r.info = ui.text(12, Ui.FAINT);
                l.addView(r.info, ui.lpm(-2, -2, 12, 0, 0, 0));
                r.check = new ImageView(a);
                l.addView(r.check, ui.lpm(22, 22, 12, 0, 0, 0));
                l.setTag(r);
                convert = l;
            } else {
                r = (Row) convert.getTag();
            }
            File f = items.get(pos);
            String kind = FileOps.kind(f);
            r.icon.setImageDrawable(new Glyph(kind, kind.equals("folder") ? ui.accent : Ui.DIM));
            r.name.setText(f.getName());
            String date = new SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(new Date(f.lastModified()));
            r.info.setText(f.isDirectory() ? date : FileOps.size(f.length()) + "  ·  " + date);
            boolean sel = selected.contains(f), inClip = clip.contains(f);
            r.check.setImageDrawable(sel ? new Glyph("check", ui.accent) : inClip ? new Glyph(clipCut ? "cut" : "copy", Ui.FAINT) : null);
            r.name.setTextColor(sel ? ui.accent : Ui.TEXT);
            return convert;
        }
    }

    static final class Row { ImageView icon, check; TextView name, info; }

    @Override void release() {
        if (transfer != null) { transfer.stop(); transfer = null; }
        super.release();
        list = null;
        adapter = null;
    }

    static boolean apiAtLeast(int v) { return Build.VERSION.SDK_INT >= v; }
}
