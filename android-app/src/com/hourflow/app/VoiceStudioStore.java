package com.hourflow.app;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

/**
 * Manages personal human voice clips saved locally in app-private storage:
 *   filesDir/voice_studio/phrase_default.m4a
 *   filesDir/voice_studio/hour_00.m4a .. hour_23.m4a
 * (Imported audio files also overwrite the slot file so lookup is O(1) and 100% offline.)
 */
public class VoiceStudioStore {
    private static final String DIR_NAME = "voice_studio";
    public static final String PHRASE_SLOT = "phrase_default";

    public static File dir(Context ctx) {
        File d = new File(ctx.getFilesDir(), DIR_NAME);
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static String hourSlot(int hourOfDay) {
        return String.format(Locale.US, "hour_%02d", Math.max(0, Math.min(23, hourOfDay)));
    }

    public static File slotFile(Context ctx, String slot) {
        File d = dir(ctx);
        // Check common imported extensions first, default to .m4a
        String[] exts = new String[] {".m4a", ".mp3", ".wav", ".ogg", ".aac"};
        for (String e : exts) {
            File f = new File(d, slot + e);
            if (f.exists() && f.length() > 100L) return f;
        }
        return new File(d, slot + ".m4a");
    }

    public static boolean hasSlot(Context ctx, String slot) {
        File f = slotFile(ctx, slot);
        return f.exists() && f.length() > 100L;
    }

    public static File phraseFile(Context ctx) {
        return slotFile(ctx, PHRASE_SLOT);
    }

    public static boolean hasPhrase(Context ctx) {
        return hasSlot(ctx, PHRASE_SLOT);
    }

    public static File fileForHour(Context ctx, int hourOfDay) {
        return slotFile(ctx, hourSlot(hourOfDay));
    }

    public static boolean hasHour(Context ctx, int hourOfDay) {
        return hasSlot(ctx, hourSlot(hourOfDay));
    }

    public static void deleteSlot(Context ctx, String slot) {
        File d = dir(ctx);
        String[] exts = new String[] {".m4a", ".mp3", ".wav", ".ogg", ".aac"};
        for (String e : exts) {
            File f = new File(d, slot + e);
            if (f.exists()) {
                try { f.delete(); } catch (Throwable ignored) {}
            }
        }
    }

    public static File newRecordTarget(Context ctx, String slot) {
        deleteSlot(ctx, slot);
        return new File(dir(ctx), slot + ".m4a");
    }

    public static boolean importFromUri(Context ctx, String slot, Uri uri, String mimeType) {
        if (uri == null || slot == null) return false;
        String ext = ".m4a";
        if (mimeType != null) {
            String m = mimeType.toLowerCase(Locale.US);
            if (m.contains("mpeg") || m.contains("mp3")) ext = ".mp3";
            else if (m.contains("wav")) ext = ".wav";
            else if (m.contains("ogg")) ext = ".ogg";
            else if (m.contains("aac")) ext = ".aac";
        }
        deleteSlot(ctx, slot);
        File dst = new File(dir(ctx), slot + ext);
        try (InputStream is = ctx.getContentResolver().openInputStream(uri);
             FileOutputStream fos = new FileOutputStream(dst)) {
            if (is == null) return false;
            byte[] buf = new byte[8192];
            int n;
            long total = 0L;
            while ((n = is.read(buf)) > 0) {
                total += n;
                if (total > 12L * 1024L * 1024L) { // 12 MB safety cap
                    fos.close();
                    dst.delete();
                    return false;
                }
                fos.write(buf, 0, n);
            }
            fos.flush();
            return dst.length() > 100L;
        } catch (Throwable ignored) {
            if (dst.exists()) dst.delete();
            return false;
        }
    }

    public static int countRecordedInWindow(Context ctx, AppConfig cfg) {
        int cnt = 0;
        int start = Math.max(0, Math.min(23, cfg.startHour));
        int end = Math.max(start, Math.min(23, cfg.endHour));
        for (int h = start; h <= end; h++) {
            if (hasHour(ctx, h)) cnt++;
        }
        return cnt;
    }

    public static int totalWindowHours(AppConfig cfg) {
        int start = Math.max(0, Math.min(23, cfg.startHour));
        int end = Math.max(start, Math.min(23, cfg.endHour));
        return Math.max(1, end - start + 1);
    }

    public static String suggestedPrompt(int hourOfDay) {
        String label = formatHour(hourOfDay);
        if (hourOfDay < 10) return "It's " + label + ". Good morning, let's start focused.";
        if (hourOfDay == 12 || hourOfDay == 13) return "It's " + label + ". Time for a quick break and water.";
        if (hourOfDay < 17) return "It's " + label + ". Stay hydrated and keep going.";
        if (hourOfDay < 20) return "It's " + label + ". Wrap up key tasks calmly.";
        return "It's " + label + ". Time to wind down for the day.";
    }

    public static String formatHour(int hourOfDay) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, hourOfDay);
        c.set(Calendar.MINUTE, 0);
        return new SimpleDateFormat("h a", Locale.getDefault()).format(c.getTime());
    }

    public static String naturalTimePhrase(long timestampMs) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(timestampMs);
        int h = c.get(Calendar.HOUR_OF_DAY);
        int m = c.get(Calendar.MINUTE);
        int h12 = h % 12;
        if (h12 == 0) h12 = 12;
        String period = h < 12 ? "in the morning" : (h < 17 ? "in the afternoon" : "in the evening");
        if (m == 0) return "It's " + h12 + " o'clock " + period + ".";
        if (m == 15) return "It's quarter past " + h12 + ".";
        if (m == 30) return "It's half past " + h12 + ".";
        if (m == 45) {
            int nextH = (h12 % 12) + 1;
            return "It's quarter to " + nextH + ".";
        }
        return "It's " + new SimpleDateFormat("h:mm a", Locale.getDefault()).format(c.getTime()) + ".";
    }
}
