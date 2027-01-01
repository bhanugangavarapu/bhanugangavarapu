package com.hourflow.app;

import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.UUID;

/**
 * Represents one diary entry spanning one or more contiguous 15-minute blocks on a calendar day.
 * Full day = 96 slots (0 = 12:00 AM..12:15 AM, ..., 95 = 11:45 PM..12:00 AM).
 * Default waking window = slots 24..87 (6:00 AM..10:00 PM, 64 slots).
 */
public class DiaryBlock {
    public static final int SLOTS_PER_DAY = 96;
    public static final int DEFAULT_START_SLOT = 24; // 6:00 AM
    public static final int DEFAULT_END_SLOT = 88;   // exclusive -> up to 10:00 PM

    public static final String[] CATEGORIES = new String[] {
            "Work", "Meeting", "Personal", "Health", "Break", "Idea", "Family", "Study"
    };

    public static final String[] MOODS = new String[] {
            "", "Great", "Good", "Okay", "Tired", "Stressed"
    };

    public String id;
    public String dateKey; // YYYY-MM-DD
    public int startSlot;  // 0..95
    public int spanSlots = 1; // 1..32 (15 min each)
    public String englishText = "";
    public String originalTeluguText = "";
    public String sourceLang = "en"; // "en", "te", "mixed"
    public String category = "Work";
    public String mood = "";
    public String linkedNoteId = "";
    public String linkedTaskId = "";
    public long updatedAtMs;

    public DiaryBlock() {
        this.id = UUID.randomUUID().toString();
        this.dateKey = todayKey();
        this.updatedAtMs = System.currentTimeMillis();
    }

    public int endSlotExclusive() {
        return Math.min(SLOTS_PER_DAY, startSlot + Math.max(1, spanSlots));
    }

    public int durationMinutes() {
        return Math.max(1, spanSlots) * 15;
    }

    public String formattedRange() {
        return formatSlot(startSlot) + " – " + formatSlot(endSlotExclusive());
    }

    public String formattedDuration() {
        int m = durationMinutes();
        if (m < 60) return m + "m";
        int h = m / 60;
        int rem = m % 60;
        return rem == 0 ? (h + "h") : (h + "h " + rem + "m");
    }

    public boolean overlaps(int otherStart, int otherSpan) {
        int a1 = this.startSlot;
        int a2 = this.endSlotExclusive();
        int b1 = otherStart;
        int b2 = Math.min(SLOTS_PER_DAY, otherStart + Math.max(1, otherSpan));
        return a1 < b2 && b1 < a2;
    }

    public static String todayKey() {
        return keyFromCalendar(Calendar.getInstance());
    }

    public static String keyFromCalendar(Calendar c) {
        return String.format(Locale.US, "%04d-%02d-%02d",
                c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    public static Calendar calendarFromKey(String dateKey) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 12);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (dateKey != null && dateKey.length() == 10) {
            try {
                int y = Integer.parseInt(dateKey.substring(0, 4));
                int m = Integer.parseInt(dateKey.substring(5, 7)) - 1;
                int d = Integer.parseInt(dateKey.substring(8, 10));
                c.set(Calendar.YEAR, y);
                c.set(Calendar.MONTH, m);
                c.set(Calendar.DAY_OF_MONTH, d);
            } catch (Throwable ignored) {}
        }
        return c;
    }

    public static int yearFromKey(String dateKey) {
        if (dateKey != null && dateKey.length() >= 4) {
            try { return Integer.parseInt(dateKey.substring(0, 4)); } catch (Throwable ignored) {}
        }
        return Calendar.getInstance().get(Calendar.YEAR);
    }

    public static int currentSlotNow() {
        Calendar c = Calendar.getInstance();
        return Math.max(0, Math.min(95, c.get(Calendar.HOUR_OF_DAY) * 4 + (c.get(Calendar.MINUTE) / 15)));
    }

    public static String formatSlot(int slot) {
        int clamped = Math.max(0, Math.min(96, slot));
        if (clamped == 96) return "12:00 AM";
        int totalMin = clamped * 15;
        int h24 = totalMin / 60;
        int min = totalMin % 60;
        int h12 = h24 % 12;
        if (h12 == 0) h12 = 12;
        String ampm = h24 < 12 ? "AM" : "PM";
        return String.format(Locale.US, "%d:%02d %s", h12, min, ampm);
    }

    public static String formatHourHeader(int hour24) {
        int h = Math.max(0, Math.min(23, hour24));
        int h12 = h % 12;
        if (h12 == 0) h12 = 12;
        return h12 + (h < 12 ? ":00 AM" : ":00 PM");
    }

    public static String formatReadableDate(String dateKey) {
        Calendar c = calendarFromKey(dateKey);
        return new SimpleDateFormat("EEE, MMM d, yyyy", Locale.getDefault()).format(c.getTime());
    }

    public static int categoryColor(String cat) {
        if (cat == null) return 0xFF38BDF8;
        switch (cat) {
            case "Work": return 0xFF38BDF8;
            case "Meeting": return 0xFFA855F7;
            case "Personal": return 0xFFF472B6;
            case "Health": return 0xFF34D399;
            case "Break": return 0xFFFBBF24;
            case "Idea": return 0xFF818CF8;
            case "Family": return 0xFFFB7185;
            case "Study": return 0xFF2DD4BF;
            default: return 0xFF38BDF8;
        }
    }

    public static String moodBadge(String mood) {
        if (mood == null || mood.isEmpty()) return "";
        switch (mood) {
            case "Great": return "Great";
            case "Good": return "Good";
            case "Okay": return "Okay";
            case "Tired": return "Tired";
            case "Stressed": return "Tense";
            default: return mood;
        }
    }

    public static int moodColor(String mood) {
        if ("Great".equals(mood)) return 0xFF34D399;
        if ("Good".equals(mood)) return 0xFF38BDF8;
        if ("Okay".equals(mood)) return 0xFFFBBF24;
        if ("Tired".equals(mood)) return 0xFF94A3B8;
        if ("Stressed".equals(mood)) return 0xFFFB7185;
        return 0xFF94A3B8;
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("dateKey", dateKey);
        o.put("startSlot", startSlot);
        o.put("spanSlots", spanSlots);
        o.put("englishText", englishText == null ? "" : englishText);
        o.put("originalTeluguText", originalTeluguText == null ? "" : originalTeluguText);
        o.put("sourceLang", sourceLang == null ? "en" : sourceLang);
        o.put("category", category == null ? "Work" : category);
        o.put("mood", mood == null ? "" : mood);
        o.put("linkedNoteId", linkedNoteId == null ? "" : linkedNoteId);
        o.put("linkedTaskId", linkedTaskId == null ? "" : linkedTaskId);
        o.put("updatedAtMs", updatedAtMs);
        return o;
    }

    public static DiaryBlock fromJson(JSONObject o) {
        DiaryBlock b = new DiaryBlock();
        b.id = o.optString("id", b.id);
        b.dateKey = o.optString("dateKey", todayKey());
        b.startSlot = Math.max(0, Math.min(95, o.optInt("startSlot", 0)));
        b.spanSlots = Math.max(1, Math.min(32, o.optInt("spanSlots", 1)));
        b.englishText = o.optString("englishText", "");
        b.originalTeluguText = o.optString("originalTeluguText", "");
        b.sourceLang = o.optString("sourceLang", "en");
        b.category = o.optString("category", "Work");
        b.mood = o.optString("mood", "");
        b.linkedNoteId = o.optString("linkedNoteId", "");
        b.linkedTaskId = o.optString("linkedTaskId", "");
        b.updatedAtMs = o.optLong("updatedAtMs", System.currentTimeMillis());
        return b;
    }
}
