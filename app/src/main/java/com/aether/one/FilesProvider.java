package com.aether.one;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Shares one chosen file with another app (video player, APK installer, ...)
 * through a content:// link. The provider is not exported: other apps can only
 * open the exact files the user picked (granted per link), read-only, and never
 * Aether One's private data (AI keys etc.).
 */
public class FilesProvider extends ContentProvider {

    static final String AUTHORITY = "com.aether.one.files";

    static Uri uriFor(Context c, File f) {
        if (Build.VERSION.SDK_INT < 24) return Uri.fromFile(f);   // old Android: plain file links are allowed
        return new Uri.Builder().scheme("content").authority(AUTHORITY).appendPath("f").appendPath(f.getAbsolutePath()).build();
    }

    private File fileFor(Uri uri) throws FileNotFoundException {
        if (uri.getPathSegments().size() < 2) throw new FileNotFoundException();
        File f = new File(uri.getPathSegments().get(1));
        Context c = getContext();
        if (c == null) throw new FileNotFoundException();
        // Never serve our own private storage, except the downloaded update APK.
        File privateDir = c.getFilesDir().getParentFile();
        File updates = new File(c.getCacheDir(), "update");
        if (privateDir != null && FileOps.isInside(f, privateDir) && !FileOps.isInside(f, updates)) throw new FileNotFoundException("Not allowed");
        if (!f.isFile()) throw new FileNotFoundException(f.getName());
        return f;
    }

    @Override public boolean onCreate() { return true; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        return ParcelFileDescriptor.open(fileFor(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public String getType(Uri uri) {
        try { return FileOps.mime(fileFor(uri).getName()); } catch (FileNotFoundException e) { return null; }
    }

    @Override public Cursor query(Uri uri, String[] projection, String sel, String[] args, String sort) {
        File f;
        try { f = fileFor(uri); } catch (FileNotFoundException e) { return null; }
        String[] cols = projection != null ? projection : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor c = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = f.getName();
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.length();
        }
        c.addRow(row);
        return c;
    }

    @Override public Uri insert(Uri uri, ContentValues v) { return null; }

    @Override public int delete(Uri uri, String s, String[] a) { return 0; }

    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
