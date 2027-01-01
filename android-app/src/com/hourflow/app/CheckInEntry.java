package com.hourflow.app;

import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;

public class CheckInEntry {
    public static final String[] CATEGORIES = new String[] {
            "Deep Work", "Meeting", "Break", "Admin", "Personal"
    };

    public String id;
    public long timestampMs;
    public String note;
    public String category;
    public String source; // "app", "voice", "quick_reply", "done_action"

    public CheckInEntry(String id, long timestampMs, String note, String category, String source) {
        this.id = (id == null || id.isEmpty()) ? UUID.randomUUID().toString() : id;
        this.timestampMs = timestampMs;
        this.note = note == null ? "" : note.trim();
        this.category = (category == null || category.isEmpty()) ? "Deep Work" : category;
        this.source = (source == null || source.isEmpty()) ? "app" : source;
    }

    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("id", id);
        obj.put("timestampMs", timestampMs);
        obj.put("note", note);
        obj.put("category", category);
        obj.put("source", source);
        return obj;
    }

    public static CheckInEntry fromJson(JSONObject obj) {
        return new CheckInEntry(
                obj.optString("id", UUID.randomUUID().toString()),
                obj.optLong("timestampMs", System.currentTimeMillis()),
                obj.optString("note", ""),
                obj.optString("category", "Deep Work"),
                obj.optString("source", "app")
        );
    }

    public String formattedTime() {
        return new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date(timestampMs));
    }

    public String formattedDate() {
        return new SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(new Date(timestampMs));
    }

    public String isoDate() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(timestampMs));
    }

    public int hourOfDay() {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(timestampMs);
        return cal.get(Calendar.HOUR_OF_DAY);
    }

    public String sourceLabel() {
        switch (source) {
            case "quick_reply": return "Quick Reply";
            case "voice": return "Voice Note";
            case "done_action": return "Marked Done";
            default: return "Logged";
        }
    }
}
