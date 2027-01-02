package com.hourflow.app;

import android.content.Context;
import android.database.Cursor;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Locale;

/**
 * Manages a user-selected custom chime from phone storage or Android's system tone picker.
 * Imported audio files are copied into app-private storage (filesDir/custom_chimes/) so they
 * remain playable offline and on the locked screen even if the original file is moved or deleted.
 */
public class CustomChimeHelper {
    private static final String DIR_NAME = "custom_chimes";
    private static final String BASE_NAME = "custom_chime";
    private static final String[] EXTS = new String[] {".mp3", ".m4a", ".wav", ".ogg", ".aac", ".flac"};
    private static final long MAX_BYTES = 10L * 1024L * 1024L;

    public static File dir(Context ctx) {
        File d = new File(ctx.getFilesDir(), DIR_NAME);
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File savedFile(Context ctx) {
        File d = dir(ctx);
        for (String ext : EXTS) {
            File f = new File(d, BASE_NAME + ext);
            if (f.exists() && f.length() > 100L) return f;
        }
        return null;
    }

    public static boolean hasSavedFile(Context ctx) {
        return savedFile(ctx) != null;
    }

    public static void deleteSavedFile(Context ctx) {
        File d = dir(ctx);
        for (String ext : EXTS) {
            File f = new File(d, BASE_NAME + ext);
            if (f.exists()) {
                try { f.delete(); } catch (Throwable ignored) {}
            }
        }
    }

    public static boolean hasCustomChime(Context ctx, AppConfig cfg) {
        if (cfg == null) return false;
        if (cfg.customChimeUri != null && !cfg.customChimeUri.trim().isEmpty()) return true;
        return hasSavedFile(ctx);
    }

    public static Uri resolveCustomUri(Context ctx, AppConfig cfg) {
        if (cfg == null) return null;
        if (cfg.customChimeUri != null && !cfg.customChimeUri.trim().isEmpty()) {
            try {
                return Uri.parse(cfg.customChimeUri.trim());
            } catch (Throwable ignored) {}
        }
        File f = savedFile(ctx);
        if (f != null && f.exists() && f.length() > 100L) {
            return Uri.fromFile(f);
        }
        return null;
    }

    public static String importFromUri(Context ctx, Uri uri, String mimeType) {
        if (uri == null) return null;
        String displayName = queryDisplayName(ctx, uri);
        String ext = pickExtension(displayName, mimeType);

        File tmp = new File(dir(ctx), BASE_NAME + ".tmp");
        try (InputStream is = ctx.getContentResolver().openInputStream(uri);
             FileOutputStream fos = new FileOutputStream(tmp)) {
            if (is == null) return null;
            byte[] buf = new byte[8192];
            int n;
            long total = 0L;
            while ((n = is.read(buf)) > 0) {
                total += n;
                if (total > MAX_BYTES) {
                    fos.close();
                    tmp.delete();
                    return null;
                }
                fos.write(buf, 0, n);
            }
            fos.flush();
            if (tmp.length() <= 100L) {
                tmp.delete();
                return null;
            }
        } catch (Throwable ignored) {
            if (tmp.exists()) tmp.delete();
            return null;
        }

        deleteSavedFile(ctx);
        File dst = new File(dir(ctx), BASE_NAME + ext);
        if (!tmp.renameTo(dst)) {
            try (InputStream is = ctx.getContentResolver().openInputStream(uri);
                 FileOutputStream fos = new FileOutputStream(dst)) {
                if (is == null) { tmp.delete(); return null; }
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) > 0) fos.write(buf, 0, n);
                fos.flush();
            } catch (Throwable ignored) {
                if (tmp.exists()) tmp.delete();
                if (dst.exists()) dst.delete();
                return null;
            }
            tmp.delete();
        }
        return cleanTitle(displayName, "Custom Chime");
    }

    public static String ringtoneTitle(Context ctx, Uri uri) {
        if (uri == null) return "Phone Tone";
        try {
            Ringtone r = RingtoneManager.getRingtone(ctx, uri);
            if (r != null) {
                String t = r.getTitle(ctx);
                if (t != null && !t.trim().isEmpty()) return t.trim();
            }
        } catch (Throwable ignored) {}
        return "Phone Tone";
    }

    private static String queryDisplayName(Context ctx, Uri uri) {
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    String name = c.getString(idx);
                    if (name != null && !name.trim().isEmpty()) return name.trim();
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) try { c.close(); } catch (Throwable ignored) {}
        }
        String last = uri.getLastPathSegment();
        return last == null ? "" : last;
    }

    private static String pickExtension(String fileName, String mimeType) {
        if (fileName != null) {
            String low = fileName.toLowerCase(Locale.US);
            for (String e : EXTS) {
                if (low.endsWith(e)) return e;
            }
        }
        if (mimeType != null) {
            String m = mimeType.toLowerCase(Locale.US);
            if (m.contains("mpeg") || m.contains("mp3")) return ".mp3";
            if (m.contains("wav")) return ".wav";
            if (m.contains("ogg")) return ".ogg";
            if (m.contains("aac")) return ".aac";
            if (m.contains("flac")) return ".flac";
        }
        return ".m4a";
    }

    private static String cleanTitle(String name, String fallback) {
        if (name == null || name.trim().isEmpty()) return fallback;
        String t = name.trim();
        int slash = Math.max(t.lastIndexOf('/'), t.lastIndexOf(':'));
        if (slash >= 0 && slash + 1 < t.length()) t = t.substring(slash + 1);
        int dot = t.lastIndexOf('.');
        if (dot > 0) t = t.substring(0, dot);
        t = t.replace('_', ' ').replace('-', ' ').trim();
        if (t.length() > 36) t = t.substring(0, 35) + "…";
        return t.isEmpty() ? fallback : t;
    }
}
