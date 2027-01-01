package com.hourflow.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class DataStore {
    private static final String FILE_NAME = "hourflow_entries.json";
    private static final Object LOCK = new Object();

    private static File getFile(Context ctx) {
        return new File(ctx.getFilesDir(), FILE_NAME);
    }

    public static List<CheckInEntry> loadAll(Context ctx) {
        synchronized (LOCK) {
            List<CheckInEntry> list = new ArrayList<>();
            File f = getFile(ctx);
            if (!f.exists()) return list;
            try (FileInputStream fis = new FileInputStream(f);
                 ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = fis.read(buf)) > 0) bos.write(buf, 0, n);
                String raw = new String(bos.toByteArray(), StandardCharsets.UTF_8);
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject obj = arr.optJSONObject(i);
                    if (obj != null) list.add(CheckInEntry.fromJson(obj));
                }
            } catch (Exception ignored) {
            }
            Collections.sort(list, (a, b) -> Long.compare(b.timestampMs, a.timestampMs));
            return list;
        }
    }

    public static void saveAll(Context ctx, List<CheckInEntry> entries) {
        synchronized (LOCK) {
            try {
                JSONArray arr = new JSONArray();
                for (CheckInEntry e : entries) arr.put(e.toJson());
                File f = getFile(ctx);
                try (FileOutputStream fos = new FileOutputStream(f)) {
                    fos.write(arr.toString().getBytes(StandardCharsets.UTF_8));
                    fos.flush();
                }
            } catch (Exception ignored) {
            }
        }
    }

    public static void upsert(Context ctx, CheckInEntry entry) {
        synchronized (LOCK) {
            List<CheckInEntry> list = loadAll(ctx);
            boolean replaced = false;
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).id.equals(entry.id)) {
                    list.set(i, entry);
                    replaced = true;
                    break;
                }
            }
            if (!replaced) list.add(0, entry);
            saveAll(ctx, list);
        }
    }

    public static void delete(Context ctx, String id) {
        synchronized (LOCK) {
            List<CheckInEntry> list = loadAll(ctx);
            List<CheckInEntry> keep = new ArrayList<>();
            for (CheckInEntry e : list) {
                if (!e.id.equals(id)) keep.add(e);
            }
            saveAll(ctx, keep);
        }
    }

    public static List<CheckInEntry> forDate(Context ctx, Calendar dayCal) {
        String key = dayKey(dayCal.getTimeInMillis());
        List<CheckInEntry> result = new ArrayList<>();
        for (CheckInEntry e : loadAll(ctx)) {
            if (key.equals(dayKey(e.timestampMs))) result.add(e);
        }
        Collections.sort(result, Comparator.comparingLong(a -> a.timestampMs));
        return result;
    }

    public static int countToday(Context ctx) {
        Calendar today = Calendar.getInstance();
        return forDate(ctx, today).size();
    }

    public static int computeStreak(List<CheckInEntry> all) {
        Set<String> days = new HashSet<>();
        for (CheckInEntry e : all) days.add(dayKey(e.timestampMs));
        int streak = 0;
        Calendar c = Calendar.getInstance();
        if (!days.contains(dayKey(c.getTimeInMillis()))) {
            c.add(Calendar.DAY_OF_YEAR, -1);
        }
        while (days.contains(dayKey(c.getTimeInMillis()))) {
            streak++;
            c.add(Calendar.DAY_OF_YEAR, -1);
        }
        return streak;
    }

    public static Map<String, Integer> categoryTotals(List<CheckInEntry> entries) {
        Map<String, Integer> map = new HashMap<>();
        for (CheckInEntry e : entries) {
            map.put(e.category, map.getOrDefault(e.category, 0) + 1);
        }
        return map;
    }

    public static String topCategory(List<CheckInEntry> entries) {
        Map<String, Integer> totals = categoryTotals(entries);
        String best = "None";
        int bestCount = 0;
        for (Map.Entry<String, Integer> en : totals.entrySet()) {
            if (en.getValue() > bestCount) {
                bestCount = en.getValue();
                best = en.getKey();
            }
        }
        return best;
    }

    public static String dayKey(long ms) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(ms));
    }

    public static void addDemoEntriesIfRequested(Context ctx) {
        List<CheckInEntry> existing = loadAll(ctx);
        Set<String> ids = new HashSet<>();
        for (CheckInEntry e : existing) ids.add(e.id);
        Calendar now = Calendar.getInstance();
        String[][] samples = new String[][] {
                {"Deep Work", "Designed core architecture & cleared critical sprint tasks"},
                {"Meeting", "Product standup & aligned on weekly priorities"},
                {"Deep Work", "Implemented UI polish and smooth animations"},
                {"Break", "Walk outside, stretched, hydrated"},
                {"Admin", "Cleared inbox, replied to reviews, updated roadmap"},
                {"Deep Work", "Focused writing session without distractions"},
                {"Personal", "Quick reading break & afternoon tea"}
        };
        for (int dayOffset = 6; dayOffset >= 0; dayOffset--) {
            int count = (dayOffset == 0) ? Math.min(4, Math.max(2, now.get(Calendar.HOUR_OF_DAY) - 8)) : (3 + (dayOffset % 4));
            for (int h = 0; h < count; h++) {
                Calendar c = Calendar.getInstance();
                c.add(Calendar.DAY_OF_YEAR, -dayOffset);
                int hour = 9 + h * (dayOffset % 2 == 0 ? 2 : 1);
                if (hour > 20) continue;
                c.set(Calendar.HOUR_OF_DAY, hour);
                c.set(Calendar.MINUTE, 0);
                c.set(Calendar.SECOND, 0);
                c.set(Calendar.MILLISECOND, 0);
                String id = "demo-" + dayOffset + "-" + hour;
                if (ids.contains(id)) continue;
                String[] pick = samples[(dayOffset * 3 + h) % samples.length];
                existing.add(new CheckInEntry(
                        id,
                        c.getTimeInMillis(),
                        pick[1],
                        pick[0],
                        h % 3 == 1 ? "quick_reply" : (h % 3 == 2 ? "voice" : "app")
                ));
            }
        }
        saveAll(ctx, existing);
    }

    public static String toCsv(List<CheckInEntry> entries) {
        StringBuilder sb = new StringBuilder();
        sb.append("id,date,time,category,source,note\n");
        for (CheckInEntry e : entries) {
            String note = e.note.replace("\"", "\"\"").replace("\n", " ");
            sb.append(e.id).append(",")
              .append(e.isoDate()).append(",")
              .append(e.formattedTime()).append(",")
              .append("\"").append(e.category).append("\",")
              .append("\"").append(e.sourceLabel()).append("\",")
              .append("\"").append(note).append("\"\n");
        }
        return sb.toString();
    }

    public static String toPrettyJson(List<CheckInEntry> entries) {
        try {
            JSONArray arr = new JSONArray();
            for (CheckInEntry e : entries) arr.put(e.toJson());
            return arr.toString(2);
        } catch (Exception ex) {
            return "[]";
        }
    }

    public static String toMarkdownSummary(List<CheckInEntry> entries, String title) {
        StringBuilder sb = new StringBuilder();
        sb.append("# HourFlow — ").append(title).append("\n\n");
        sb.append("Total check-ins: **").append(entries.size()).append("**\n");
        if (!entries.isEmpty()) {
            sb.append("Top category: **").append(topCategory(entries)).append("**\n\n");
            Map<String, Integer> totals = categoryTotals(entries);
            sb.append("## Category Breakdown\n");
            for (String cat : CheckInEntry.CATEGORIES) {
                int c = totals.getOrDefault(cat, 0);
                if (c > 0) sb.append("- ").append(ThemePalette.categoryEmoji(cat)).append(" ").append(cat).append(": ").append(c).append("\n");
            }
            sb.append("\n## Timeline\n");
            String lastDate = "";
            for (CheckInEntry e : entries) {
                String d = e.formattedDate();
                if (!d.equals(lastDate)) {
                    sb.append("\n### ").append(d).append("\n");
                    lastDate = d;
                }
                sb.append("- **").append(e.formattedTime()).append("** [").append(e.category).append("] ");
                sb.append(e.note.isEmpty() ? "(checked in)" : e.note).append("\n");
            }
        }
        return sb.toString();
    }

    public static File writeExportFile(Context ctx, String fileName, String content) {
        try {
            File dir = new File(ctx.getCacheDir(), "exports");
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, fileName);
            try (FileOutputStream fos = new FileOutputStream(f)) {
                fos.write(content.getBytes(StandardCharsets.UTF_8));
                fos.flush();
            }
            return f;
        } catch (Exception ex) {
            return null;
        }
    }
}
