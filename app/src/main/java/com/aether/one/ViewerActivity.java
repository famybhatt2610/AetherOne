package com.aether.one;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Full-screen image viewer (LEFT / RIGHT browse the folder's pictures) and text
 * viewer. Images are decoded at screen size in RGB_565, so even huge photos use
 * only a few MB.
 */
public class ViewerActivity extends Activity {

    @Override protected void attachBaseContext(android.content.Context base) { super.attachBaseContext(Fit.wrap(base)); }

    private ImageView image;
    private TextView caption;
    private final List<File> pics = new ArrayList<>();
    private int index;
    private Bitmap current;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String path = getIntent().getStringExtra("path");
        String mode = getIntent().getStringExtra("mode");
        if (path == null) { finish(); return; }
        File f = new File(path);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        float d = getResources().getDisplayMetrics().density;

        if ("text".equals(mode)) {
            ScrollView sv = new ScrollView(this);
            sv.setFocusable(true);
            TextView t = new TextView(this);
            t.setTextColor(0xFFE8F6FF);
            t.setTextSize(15);
            t.setTypeface(Typeface.MONOSPACE);
            t.setPadding((int) (48 * d), (int) (28 * d), (int) (48 * d), (int) (28 * d));
            String text;
            try {
                text = FileOps.readText(f, 512 * 1024);
                if (f.length() > 512 * 1024) text += "\n\n… (showing the first 512 KB)";
            } catch (Exception e) {
                text = "Can't open this file.";
            }
            t.setText(text);
            sv.addView(t);
            root.addView(sv);
            setContentView(root);
            sv.requestFocus();
            return;
        }

        image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(image, new FrameLayout.LayoutParams(-1, -1));
        caption = new TextView(this);
        caption.setTextColor(0xCCFFFFFF);
        caption.setTextSize(14);
        caption.setShadowLayer(6, 0, 0, 0xFF000000);
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        cl.bottomMargin = (int) (24 * d);
        root.addView(caption, cl);
        setContentView(root);

        File parent = f.getParentFile();
        if (parent != null) {
            for (File x : FileOps.list(parent, false, FileOps.SORT_NAME)) if ("image".equals(FileOps.kind(x))) pics.add(x);
        }
        index = Math.max(0, pics.indexOf(f));
        if (pics.isEmpty()) pics.add(f);
        show();
    }

    private void show() {
        File f = pics.get(index);
        DisplayMetrics m = getResources().getDisplayMetrics();
        Bitmap bmp = decode(f, Math.max(m.widthPixels, 1280), Math.max(m.heightPixels, 720));
        image.setImageBitmap(bmp);
        if (current != null && current != bmp) current.recycle();
        current = bmp;
        caption.setText(f.getName() + "   ·   " + (index + 1) + " / " + pics.size() + "   ·   ◀ ▶ to browse");
        if (bmp == null) caption.setText(f.getName() + "  —  can't display this image");
    }

    static Bitmap decode(File f, int maxW, int maxH) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            int s = 1;
            while (o.outWidth / (s * 2) >= maxW || o.outHeight / (s * 2) >= maxH) s *= 2;
            o.inJustDecodeBounds = false;
            o.inSampleSize = s;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        } catch (Throwable t) {
            return null;
        }
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (image != null && pics.size() > 1) {
            if (code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_MEDIA_NEXT) { index = (index + 1) % pics.size(); show(); return true; }
            if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_MEDIA_PREVIOUS) { index = (index - 1 + pics.size()) % pics.size(); show(); return true; }
        }
        return super.onKeyDown(code, e);
    }

    @Override protected void onDestroy() {
        if (image != null) image.setImageDrawable(null);
        if (current != null) current.recycle();
        current = null;
        super.onDestroy();
    }
}
