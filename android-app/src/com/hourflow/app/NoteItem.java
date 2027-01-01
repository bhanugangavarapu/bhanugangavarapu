package com.hourflow.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public class NoteItem {
    public static final String STATUS_TODO = "todo";
    public static final String STATUS_IN_PROGRESS = "in_progress";
    public static final String STATUS_DONE = "done";

    public static final String PRIO_LOW = "low";
    public static final String PRIO_MEDIUM = "medium";
    public static final String PRIO_HIGH = "high";

    public static final String[] CATEGORIES = new String[] {
            "Idea", "Decision", "Stakeholder", "Backlog", "Bug", "Follow-up"
    };

    public static class ChecklistItem {
        public String id;
        public String text;
        public boolean done;

        public ChecklistItem(String id, String text, boolean done) {
            this.id = (id == null || id.isEmpty()) ? UUID.randomUUID().toString() : id;
            this.text = text == null ? "" : text.trim();
            this.done = done;
        }

        public JSONObject toJson() throws JSONException {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("text", text);
            o.put("done", done);
            return o;
        }

        public static ChecklistItem fromJson(JSONObject o) {
            return new ChecklistItem(
                    o.optString("id", UUID.randomUUID().toString()),
                    o.optString("text", ""),
                    o.optBoolean("done", false)
            );
        }
    }

    public String id;
    public int schemaVersion = 1;
    public String title = "";
    public String body = "";
    public String transcript = "";
    public String originalTeluguText = "";
    public String transcriptLang = ""; // "en", "te", "mixed"
    public String audioPath = ""; // relative to filesDir, e.g. "audio/<id>.m4a"
    public int audioDurationMs = 0;
    public long audioSizeBytes = 0L;

    public boolean isTask = false;
    public String status = STATUS_TODO;
    public String priority = PRIO_MEDIUM;
    public long dueAtMs = 0L;
    public long reminderAtMs = 0L;
    public int reminderAlarmId = 0;

    public String category = "Idea";
    public String project = "";
    public String delegateTo = "";

    public boolean isPinned = false;
    public boolean isArchived = false;
    public boolean isDeleted = false;
    public long deletedAtMs = 0L;

    public long createdAtMs;
    public long updatedAtMs;
    public List<ChecklistItem> checklist = new ArrayList<>();

    public NoteItem() {
        long now = System.currentTimeMillis();
        this.id = UUID.randomUUID().toString();
        this.reminderAlarmId = Math.abs(this.id.hashCode() % 50000) + 10000;
        this.createdAtMs = now;
        this.updatedAtMs = now;
    }

    public boolean hasAudio() {
        return audioPath != null && !audioPath.isEmpty();
    }

    public boolean isOverdue(long nowMs) {
        return isTask && !STATUS_DONE.equals(status) && !isArchived && !isDeleted
                && dueAtMs > 0L && dueAtMs < nowMs;
    }

    public String displayTitle() {
        if (title != null && !title.trim().isEmpty()) return title.trim();
        if (body != null && !body.trim().isEmpty()) {
            String first = body.trim().split("\\n")[0].trim();
            return first.length() > 54 ? first.substring(0, 54) + "…" : first;
        }
        if (transcript != null && !transcript.trim().isEmpty()) {
            String first = transcript.trim();
            return first.length() > 54 ? first.substring(0, 54) + "…" : first;
        }
        if (hasAudio()) return "Voice Note (" + formatDuration(audioDurationMs) + ")";
        if (!checklist.isEmpty()) return checklist.get(0).text;
        return "Untitled Note";
    }

    public int checklistDoneCount() {
        int c = 0;
        for (ChecklistItem ci : checklist) if (ci.done) c++;
        return c;
    }

    public int priorityRank() {
        if (PRIO_HIGH.equals(priority)) return 3;
        if (PRIO_MEDIUM.equals(priority)) return 2;
        return 1;
    }

    public static int priorityColor(String p) {
        if (PRIO_HIGH.equals(p)) return 0xFFFB7185;
        if (PRIO_MEDIUM.equals(p)) return 0xFFFBBF24;
        return 0xFF2DD4BF;
    }

    public static String priorityLabel(String p) {
        if (PRIO_HIGH.equals(p)) return "High";
        if (PRIO_MEDIUM.equals(p)) return "Medium";
        return "Low";
    }

    public static String statusLabel(String s) {
        if (STATUS_DONE.equals(s)) return "Done";
        if (STATUS_IN_PROGRESS.equals(s)) return "In Progress";
        return "To Do";
    }

    public static int categoryColor(String cat) {
        if (cat == null) return 0xFF38BDF8;
        switch (cat) {
            case "Idea": return 0xFF38BDF8;
            case "Decision": return 0xFFA855F7;
            case "Stakeholder": return 0xFFF472B6;
            case "Backlog": return 0xFF818CF8;
            case "Bug": return 0xFFFB7185;
            case "Follow-up": return 0xFFFBBF24;
            default: return 0xFF34D399;
        }
    }

    public static String formatDuration(int ms) {
        int sec = Math.max(0, ms / 1000);
        return String.format(Locale.US, "%d:%02d", sec / 60, sec % 60);
    }

    public static String formatDateTime(long ms) {
        if (ms <= 0L) return "";
        return new SimpleDateFormat("EEE, MMM d • h:mm a", Locale.getDefault()).format(new Date(ms));
    }

    public static String formatShortDue(long ms) {
        if (ms <= 0L) return "";
        String today = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
        String target = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date(ms));
        if (today.equals(target)) {
            return "Today " + new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date(ms));
        }
        return new SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(new Date(ms));
    }

    public String toJiraMarkdown() {
        StringBuilder sb = new StringBuilder();
        sb.append(isTask ? "[TASK] " : "[NOTE] ").append(displayTitle()).append("\n");
        if (isTask) {
            sb.append("Status: ").append(statusLabel(status))
              .append(" | Priority: ").append(priorityLabel(priority)).append("\n");
        }
        sb.append("Category: ").append(category);
        if (project != null && !project.trim().isEmpty()) sb.append(" | Project: ").append(project.trim());
        if (delegateTo != null && !delegateTo.trim().isEmpty()) sb.append(" | Owner: ").append(delegateTo.trim());
        sb.append("\n");
        if (dueAtMs > 0L) sb.append("Due: ").append(formatDateTime(dueAtMs)).append("\n");
        if (body != null && !body.trim().isEmpty()) sb.append("\n").append(body.trim()).append("\n");
        if (transcript != null && !transcript.trim().isEmpty()) {
            sb.append("\nTranscript (EN):\n").append(transcript.trim()).append("\n");
        }
        if (originalTeluguText != null && !originalTeluguText.trim().isEmpty()) {
            sb.append("Original (TE):\n").append(originalTeluguText.trim()).append("\n");
        }
        if (hasAudio()) {
            sb.append("\nVoice Recording: ").append(formatDuration(audioDurationMs)).append("\n");
        }
        if (!checklist.isEmpty()) {
            sb.append("\nChecklist:\n");
            for (ChecklistItem ci : checklist) {
                sb.append(ci.done ? "- [x] " : "- [ ] ").append(ci.text).append("\n");
            }
        }
        return sb.toString().trim();
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("schemaVersion", schemaVersion);
        o.put("title", title == null ? "" : title);
        o.put("body", body == null ? "" : body);
        o.put("transcript", transcript == null ? "" : transcript);
        o.put("originalTeluguText", originalTeluguText == null ? "" : originalTeluguText);
        o.put("transcriptLang", transcriptLang == null ? "" : transcriptLang);
        o.put("audioPath", audioPath == null ? "" : audioPath);
        o.put("audioDurationMs", audioDurationMs);
        o.put("audioSizeBytes", audioSizeBytes);
        o.put("isTask", isTask);
        o.put("status", status == null ? STATUS_TODO : status);
        o.put("priority", priority == null ? PRIO_MEDIUM : priority);
        o.put("dueAtMs", dueAtMs);
        o.put("reminderAtMs", reminderAtMs);
        o.put("reminderAlarmId", reminderAlarmId);
        o.put("category", category == null ? "Idea" : category);
        o.put("project", project == null ? "" : project);
        o.put("delegateTo", delegateTo == null ? "" : delegateTo);
        o.put("isPinned", isPinned);
        o.put("isArchived", isArchived);
        o.put("isDeleted", isDeleted);
        o.put("deletedAtMs", deletedAtMs);
        o.put("createdAtMs", createdAtMs);
        o.put("updatedAtMs", updatedAtMs);
        JSONArray arr = new JSONArray();
        for (ChecklistItem ci : checklist) arr.put(ci.toJson());
        o.put("checklist", arr);
        return o;
    }

    public static NoteItem fromJson(JSONObject o) {
        NoteItem n = new NoteItem();
        n.id = o.optString("id", n.id);
        n.schemaVersion = o.optInt("schemaVersion", 1);
        n.title = o.optString("title", "");
        n.body = o.optString("body", "");
        n.transcript = o.optString("transcript", "");
        n.originalTeluguText = o.optString("originalTeluguText", "");
        n.transcriptLang = o.optString("transcriptLang", "");
        n.audioPath = o.optString("audioPath", "");
        n.audioDurationMs = o.optInt("audioDurationMs", 0);
        n.audioSizeBytes = o.optLong("audioSizeBytes", 0L);
        n.isTask = o.optBoolean("isTask", false);
        n.status = o.optString("status", STATUS_TODO);
        n.priority = o.optString("priority", PRIO_MEDIUM);
        n.dueAtMs = o.optLong("dueAtMs", 0L);
        n.reminderAtMs = o.optLong("reminderAtMs", 0L);
        n.reminderAlarmId = o.optInt("reminderAlarmId", n.reminderAlarmId);
        n.category = o.optString("category", "Idea");
        n.project = o.optString("project", "");
        n.delegateTo = o.optString("delegateTo", "");
        n.isPinned = o.optBoolean("isPinned", false);
        n.isArchived = o.optBoolean("isArchived", false);
        n.isDeleted = o.optBoolean("isDeleted", false);
        n.deletedAtMs = o.optLong("deletedAtMs", 0L);
        n.createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis());
        n.updatedAtMs = o.optLong("updatedAtMs", n.createdAtMs);
        n.checklist = new ArrayList<>();
        JSONArray arr = o.optJSONArray("checklist");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject co = arr.optJSONObject(i);
                if (co != null) n.checklist.add(ChecklistItem.fromJson(co));
            }
        }
        return n;
    }
}
