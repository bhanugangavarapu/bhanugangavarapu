package com.hourflow.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

public class ExportProvider extends ContentProvider {
    public static final String AUTHORITY = "com.hourflow.app.export";

    public static Uri uriForExport(String fileName) {
        return Uri.parse("content://" + AUTHORITY + "/exports/" + Uri.encode(fileName));
    }

    public static Uri uriForAudio(String audioFileName) {
        return Uri.parse("content://" + AUTHORITY + "/audio/" + Uri.encode(audioFileName));
    }

    private File resolveFile(Uri uri) {
        if (getContext() == null) return null;
        String path = uri.getPath();
        if (path == null || path.contains("..")) return null;
        if (path.startsWith("/audio/")) {
            String name = path.substring("/audio/".length());
            return new File(new File(getContext().getFilesDir(), "audio"), name);
        }
        if (path.startsWith("/exports/")) {
            String name = path.substring("/exports/".length());
            return new File(new File(getContext().getCacheDir(), "exports"), name);
        }
        return null;
    }

    @Override public boolean onCreate() { return true; }

    @Override
    public String getType(Uri uri) {
        String p = uri.toString().toLowerCase();
        if (p.endsWith(".m4a")) return "audio/mp4";
        if (p.endsWith(".csv")) return "text/csv";
        if (p.endsWith(".md")) return "text/markdown";
        if (p.endsWith(".html") || p.endsWith(".htm")) return "text/html";
        return "text/plain";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        File f = resolveFile(uri);
        if (f == null || !f.exists()) return null;
        String[] cols = projection != null ? projection : new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor mc = new MatrixCursor(cols);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = f.getName();
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.length();
        }
        mc.addRow(row);
        return mc;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = resolveFile(uri);
        if (f == null || !f.exists()) throw new FileNotFoundException("File not found");
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { return 0; }
}
