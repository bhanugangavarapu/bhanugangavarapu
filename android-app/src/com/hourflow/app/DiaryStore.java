package com.hourflow.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Sparse per-year JSON storage for HourFlow's 15-minute Yearly Daily Diary.
 * Files live at filesDir/diary/diary_YYYY.json (empty slots consume 0 bytes).
 * Supports atomic writes, overlap detection, yearly heatmap stats, On This Day,
 * and Markdown / CSV / Printable HTML exports.
 */
public class DiaryStore {
    private static final Object LOCK = new Object();

    public static File diaryDir(Context ctx) {
        File d = new File(ctx.getFilesDir(), "diary");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File yearFile(Context ctx, int year) {
        return new File(diaryDir(ctx), "diary_" + year + ".json");
    }

    public static List<DiaryBlock> loadYear(Context ctx, int year) {
        synchronized (LOCK) {
            List<DiaryBlock> out = new ArrayList<>();
            File f = yearFile(ctx, year);
            if (!f.exists()) return out;
            try (FileInputStream fis = new FileInputStream(f);
                 ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = fis.read(buf)) > 0) bos.write(buf, 0, n);
                String raw = new String(bos.toByteArray(), StandardCharsets.UTF_8);
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o != null) out.add(DiaryBlock.fromJson(o));
                }
            } catch (Throwable ignored) {}
            return out;
        }
    }

    public static void saveYear(Context ctx, int year, List<DiaryBlock> blocks) {
        synchronized (LOCK) {
            try {
                JSONArray arr = new JSONArray();
                for (DiaryBlock b : blocks) arr.put(b.toJson());
                File target = yearFile(ctx, year);
                File tmp = new File(diaryDir(ctx), "diary_" + year + ".json.tmp");
                try (FileOutputStream fos = new FileOutputStream(tmp)) {
                    fos.write(arr.toString().getBytes(StandardCharsets.UTF_8));
                    fos.flush();
                    try { fos.getFD().sync(); } catch (Throwable ignored) {}
                }
                if (!tmp.renameTo(target)) {
                    try (FileOutputStream fos = new FileOutputStream(target)) {
                        fos.write(arr.toString().getBytes(StandardCharsets.UTF_8));
                        fos.flush();
                    }
                    tmp.delete();
                }
            } catch (Throwable ignored) {}
        }
    }

    public static List<DiaryBlock> blocksForDate(Context ctx, String dateKey) {
        int year = DiaryBlock.yearFromKey(dateKey);
        List<DiaryBlock> res = new ArrayList<>();
        for (DiaryBlock b : loadYear(ctx, year)) {
            if (dateKey.equals(b.dateKey)) res.add(b);
        }
        res.sort(Comparator.comparingInt(a -> a.startSlot));
        return res;
    }

    public static Map<String, Integer> blockCountsByDate(Context ctx, int year) {
        Map<String, Integer> map = new HashMap<>();
        for (DiaryBlock b : loadYear(ctx, year)) {
            Integer prev = map.get(b.dateKey);
            map.put(b.dateKey, (prev == null ? 0 : prev) + Math.max(1, b.spanSlots));
        }
        return map;
    }

    public static class YearStats {
        public int daysLogged = 0;
        public int totalSlots = 0;
        public String topCategory = "—";
    }

    public static YearStats computeYearStats(Context ctx, int year) {
        YearStats s = new YearStats();
        Set<String> days = new HashSet<>();
        Map<String, Integer> catCounts = new HashMap<>();
        for (DiaryBlock b : loadYear(ctx, year)) {
            days.add(b.dateKey);
            int span = Math.max(1, b.spanSlots);
            s.totalSlots += span;
            String cat = b.category == null ? "Work" : b.category;
            Integer prev = catCounts.get(cat);
            catCounts.put(cat, (prev == null ? 0 : prev) + span);
        }
        s.daysLogged = days.size();
        int best = 0;
        for (Map.Entry<String, Integer> e : catCounts.entrySet()) {
            if (e.getValue() > best) {
                best = e.getValue();
                s.topCategory = e.getKey();
            }
        }
        return s;
    }

    public static List<DiaryBlock> findOverlaps(Context ctx, DiaryBlock candidate) {
        List<DiaryBlock> hits = new ArrayList<>();
        for (DiaryBlock b : blocksForDate(ctx, candidate.dateKey)) {
            if (!b.id.equals(candidate.id) && b.overlaps(candidate.startSlot, candidate.spanSlots)) {
                hits.add(b);
            }
        }
        return hits;
    }

    public static void upsert(Context ctx, DiaryBlock block, boolean replaceOverlaps) {
        int year = DiaryBlock.yearFromKey(block.dateKey);
        synchronized (LOCK) {
            block.updatedAtMs = System.currentTimeMillis();
            List<DiaryBlock> list = loadYear(ctx, year);
            List<DiaryBlock> next = new ArrayList<>();
            boolean placed = false;
            for (DiaryBlock b : list) {
                if (b.id.equals(block.id)) {
                    next.add(block);
                    placed = true;
                } else if (replaceOverlaps && b.dateKey.equals(block.dateKey)
                        && b.overlaps(block.startSlot, block.spanSlots)) {
                    // drop conflicting block when user chooses Replace
                } else {
                    next.add(b);
                }
            }
            if (!placed) next.add(block);
            saveYear(ctx, year, next);
        }
        StorageMirror.syncDiaryYearAsync(ctx, year);
    }

    public static void deleteBlock(Context ctx, String dateKey, String blockId) {
        int year = DiaryBlock.yearFromKey(dateKey);
        synchronized (LOCK) {
            List<DiaryBlock> list = loadYear(ctx, year);
            List<DiaryBlock> next = new ArrayList<>();
            for (DiaryBlock b : list) {
                if (!b.id.equals(blockId)) next.add(b);
            }
            saveYear(ctx, year, next);
        }
        StorageMirror.syncDiaryYearAsync(ctx, year);
    }

    public static List<DiaryBlock> onThisDayPriorYears(Context ctx, String dateKey) {
        List<DiaryBlock> out = new ArrayList<>();
        if (dateKey == null || dateKey.length() != 10) return out;
        String mmdd = dateKey.substring(4); // "-MM-DD"
        int curYear = DiaryBlock.yearFromKey(dateKey);
        File[] files = diaryDir(ctx).listFiles();
        if (files == null) return out;
        for (File f : files) {
            String n = f.getName();
            if (n.startsWith("diary_") && n.endsWith(".json")) {
                try {
                    int y = Integer.parseInt(n.substring(6, 10));
                    if (y != curYear) {
                        for (DiaryBlock b : loadYear(ctx, y)) {
                            if (b.dateKey.endsWith(mmdd)) out.add(b);
                        }
                    }
                } catch (Throwable ignored) {}
            }
        }
        out.sort((a, b) -> {
            int dc = b.dateKey.compareTo(a.dateKey);
            return dc != 0 ? dc : Integer.compare(a.startSlot, b.startSlot);
        });
        return out;
    }

    public static List<Integer> availableYears(Context ctx) {
        Set<Integer> yrs = new HashSet<>();
        int nowY = Calendar.getInstance().get(Calendar.YEAR);
        yrs.add(nowY);
        File[] files = diaryDir(ctx).listFiles();
        if (files != null) {
            for (File f : files) {
                String n = f.getName();
                if (n.startsWith("diary_") && n.endsWith(".json") && n.length() >= 15) {
                    try { yrs.add(Integer.parseInt(n.substring(6, 10))); } catch (Throwable ignored) {}
                }
            }
        }
        List<Integer> list = new ArrayList<>(yrs);
        Collections.sort(list);
        return list;
    }

    private static List<DiaryBlock> filterForExport(Context ctx, int year, int monthZeroBasedOrMinusOne) {
        List<DiaryBlock> out = new ArrayList<>();
        String prefix = monthZeroBasedOrMinusOne >= 0
                ? String.format(Locale.US, "%04d-%02d-", year, monthZeroBasedOrMinusOne + 1)
                : String.format(Locale.US, "%04d-", year);
        for (DiaryBlock b : loadYear(ctx, year)) {
            if (b.dateKey.startsWith(prefix)) out.add(b);
        }
        out.sort((a, b) -> {
            int dc = a.dateKey.compareTo(b.dateKey);
            return dc != 0 ? dc : Integer.compare(a.startSlot, b.startSlot);
        });
        return out;
    }

    public static String exportMarkdown(Context ctx, int year, int monthZeroBasedOrMinusOne) {
        List<DiaryBlock> list = filterForExport(ctx, year, monthZeroBasedOrMinusOne);
        String heading = monthZeroBasedOrMinusOne >= 0
                ? String.format(Locale.US, "HourFlow Diary — %04d-%02d", year, monthZeroBasedOrMinusOne + 1)
                : "HourFlow Diary — " + year;
        StringBuilder sb = new StringBuilder();
        sb.append("# ").append(heading).append("\n\n");
        if (list.isEmpty()) {
            sb.append("_No entries logged for this period._\n");
            return sb.toString();
        }
        String lastDate = "";
        for (DiaryBlock b : list) {
            if (!b.dateKey.equals(lastDate)) {
                lastDate = b.dateKey;
                sb.append("\n## ").append(DiaryBlock.formatReadableDate(b.dateKey)).append("\n\n");
            }
            sb.append("- **").append(b.formattedRange()).append("** (").append(b.formattedDuration()).append(")");
            if (b.category != null && !b.category.isEmpty()) sb.append(" • `").append(b.category).append("`");
            if (b.mood != null && !b.mood.isEmpty()) sb.append(" • _").append(b.mood).append("_");
            sb.append("\n  ").append(b.englishText == null ? "" : b.englishText.replace("\n", "\n  ")).append("\n");
            if (b.originalTeluguText != null && !b.originalTeluguText.trim().isEmpty()) {
                sb.append("  > _TE: ").append(b.originalTeluguText.trim().replace("\n", " ")).append("_\n");
            }
        }
        return sb.toString();
    }

    public static String exportCsv(Context ctx, int year, int monthZeroBasedOrMinusOne) {
        List<DiaryBlock> list = filterForExport(ctx, year, monthZeroBasedOrMinusOne);
        StringBuilder sb = new StringBuilder("date,start,end,duration_min,category,mood,english_note,original_telugu,linked_note_id,linked_task_id\n");
        for (DiaryBlock b : list) {
            sb.append(b.dateKey).append(",")
              .append("\"").append(DiaryBlock.formatSlot(b.startSlot)).append("\",")
              .append("\"").append(DiaryBlock.formatSlot(b.endSlotExclusive())).append("\",")
              .append(b.durationMinutes()).append(",")
              .append("\"").append(csvEsc(b.category)).append("\",")
              .append("\"").append(csvEsc(b.mood)).append("\",")
              .append("\"").append(csvEsc(b.englishText)).append("\",")
              .append("\"").append(csvEsc(b.originalTeluguText)).append("\",")
              .append("\"").append(csvEsc(b.linkedNoteId)).append("\",")
              .append("\"").append(csvEsc(b.linkedTaskId)).append("\"\n");
        }
        return sb.toString();
    }

    public static String exportPrintableHtml(Context ctx, int year, int monthZeroBasedOrMinusOne) {
        List<DiaryBlock> list = filterForExport(ctx, year, monthZeroBasedOrMinusOne);
        String heading = monthZeroBasedOrMinusOne >= 0
                ? String.format(Locale.US, "HourFlow Diary — %04d-%02d", year, monthZeroBasedOrMinusOne + 1)
                : "HourFlow Yearly Diary — " + year;
        StringBuilder sb = new StringBuilder();
        sb.append("<!doctype html><html><head><meta charset='utf-8'>")
          .append("<meta name='viewport' content='width=device-width,initial-scale=1'>")
          .append("<title>").append(htmlEsc(heading)).append("</title>")
          .append("<style>")
          .append("body{font-family:-apple-system,Segoe UI,Roboto,sans-serif;max-width:780px;margin:28px auto;padding:0 18px;color:#0f172a;background:#f8fafc;}")
          .append("h1{font-size:24px;margin-bottom:4px;} .sub{color:#64748b;font-size:13px;margin-bottom:24px;}")
          .append("h2{font-size:16px;margin-top:26px;padding-bottom:6px;border-bottom:2px solid #e2e8f0;color:#1e293b;}")
          .append(".card{background:#fff;border:1px solid #e2e8f0;border-left:4px solid #38bdf8;border-radius:10px;padding:12px 14px;margin:10px 0;page-break-inside:avoid;}")
          .append(".meta{font-size:12px;color:#475569;font-weight:600;margin-bottom:4px;}")
          .append(".en{font-size:14px;line-height:1.45;color:#0f172a;white-space:pre-wrap;}")
          .append(".te{font-size:12px;color:#64748b;font-style:italic;margin-top:5px;border-top:1px dashed #e2e8f0;padding-top:4px;}")
          .append("@media print{body{background:#fff;margin:10px;} .card{box-shadow:none;}}")
          .append("</style></head><body>")
          .append("<h1>").append(htmlEsc(heading)).append("</h1>")
          .append("<div class='sub'>Generated by HourFlow • Use Print → Save as PDF for offline archive (")
          .append(list.size()).append(" entries)</div>");
        String lastDate = "";
        for (DiaryBlock b : list) {
            if (!b.dateKey.equals(lastDate)) {
                lastDate = b.dateKey;
                sb.append("<h2>").append(htmlEsc(DiaryBlock.formatReadableDate(b.dateKey))).append("</h2>");
            }
            String hex = String.format(Locale.US, "#%06X", (0xFFFFFF & DiaryBlock.categoryColor(b.category)));
            sb.append("<div class='card' style='border-left-color:").append(hex).append("'>")
              .append("<div class='meta'>").append(htmlEsc(b.formattedRange())).append(" • ")
              .append(htmlEsc(b.formattedDuration()));
            if (b.category != null && !b.category.isEmpty()) sb.append(" • ").append(htmlEsc(b.category));
            if (b.mood != null && !b.mood.isEmpty()) sb.append(" • ").append(htmlEsc(b.mood));
            sb.append("</div><div class='en'>").append(htmlEsc(b.englishText)).append("</div>");
            if (b.originalTeluguText != null && !b.originalTeluguText.trim().isEmpty()) {
                sb.append("<div class='te'>TE: ").append(htmlEsc(b.originalTeluguText)).append("</div>");
            }
            sb.append("</div>");
        }
        if (list.isEmpty()) {
            sb.append("<p style='color:#64748b;'>No entries logged for this period.</p>");
        }
        sb.append("</body></html>");
        return sb.toString();
    }

    private static String csvEsc(String s) {
        return s == null ? "" : s.replace("\"", "\"\"").replace("\n", " ");
    }

    private static String htmlEsc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
