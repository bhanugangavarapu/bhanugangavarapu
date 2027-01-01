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
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class NoteStore {
    private static final String FILE_NAME = "notes_v1.json";
    private static final String TMP_NAME = "notes_v1.json.tmp";
    private static final Object LOCK = new Object();

    private static File dataFile(Context ctx) {
        return new File(ctx.getFilesDir(), FILE_NAME);
    }

    public static File audioDir(Context ctx) {
        File d = new File(ctx.getFilesDir(), "audio");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File resolveAudioFile(Context ctx, String relativePath) {
        if (relativePath == null || relativePath.trim().isEmpty()) return null;
        if (relativePath.contains("..")) return null;
        return new File(ctx.getFilesDir(), relativePath);
    }

    public static List<NoteItem> loadAll(Context ctx) {
        synchronized (LOCK) {
            List<NoteItem> out = new ArrayList<>();
            File f = dataFile(ctx);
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
                    if (o != null) out.add(NoteItem.fromJson(o));
                }
            } catch (Throwable ignored) {
            }
            return out;
        }
    }

    public static void saveAll(Context ctx, List<NoteItem> items) {
        synchronized (LOCK) {
            try {
                JSONArray arr = new JSONArray();
                for (NoteItem n : items) arr.put(n.toJson());
                File tmp = new File(ctx.getFilesDir(), TMP_NAME);
                File target = dataFile(ctx);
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
            } catch (Throwable ignored) {
            }
        }
    }

    public static NoteItem getById(Context ctx, String id) {
        if (id == null) return null;
        for (NoteItem n : loadAll(ctx)) {
            if (id.equals(n.id)) return n;
        }
        return null;
    }

    public static void upsert(Context ctx, NoteItem item) {
        synchronized (LOCK) {
            item.updatedAtMs = System.currentTimeMillis();
            List<NoteItem> list = loadAll(ctx);
            boolean replaced = false;
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).id.equals(item.id)) {
                    list.set(i, item);
                    replaced = true;
                    break;
                }
            }
            if (!replaced) list.add(0, item);
            saveAll(ctx, list);
        }
        StorageMirror.syncNotesOnlyAsync(ctx);
        if (item.hasAudio()) {
            StorageMirror.syncAudioFileAsync(ctx, item.audioPath);
        }
    }

    public static void softDelete(Context ctx, String id) {
        synchronized (LOCK) {
            List<NoteItem> list = loadAll(ctx);
            for (NoteItem n : list) {
                if (n.id.equals(id)) {
                    n.isDeleted = true;
                    n.deletedAtMs = System.currentTimeMillis();
                    n.reminderAtMs = 0L;
                    n.updatedAtMs = System.currentTimeMillis();
                    AlarmScheduler.cancelTaskAlarm(ctx, n.reminderAlarmId);
                    break;
                }
            }
            saveAll(ctx, list);
        }
        StorageMirror.syncNotesOnlyAsync(ctx);
    }

    public static void restore(Context ctx, String id) {
        synchronized (LOCK) {
            List<NoteItem> list = loadAll(ctx);
            for (NoteItem n : list) {
                if (n.id.equals(id)) {
                    n.isDeleted = false;
                    n.deletedAtMs = 0L;
                    n.updatedAtMs = System.currentTimeMillis();
                    break;
                }
            }
            saveAll(ctx, list);
        }
        StorageMirror.syncNotesOnlyAsync(ctx);
    }

    public static void deletePermanently(Context ctx, String id) {
        String removedAudio = "";
        synchronized (LOCK) {
            List<NoteItem> list = loadAll(ctx);
            List<NoteItem> keep = new ArrayList<>();
            for (NoteItem n : list) {
                if (n.id.equals(id)) {
                    AlarmScheduler.cancelTaskAlarm(ctx, n.reminderAlarmId);
                    removedAudio = n.audioPath;
                    deleteAudioIfExists(ctx, n.audioPath);
                } else {
                    keep.add(n);
                }
            }
            saveAll(ctx, keep);
        }
        if (removedAudio != null && !removedAudio.isEmpty()) {
            StorageMirror.deleteMirroredAudioAsync(ctx, removedAudio);
        }
        StorageMirror.syncNotesOnlyAsync(ctx);
    }

    public static void emptyTrash(Context ctx) {
        List<String> removedAudios = new ArrayList<>();
        synchronized (LOCK) {
            List<NoteItem> list = loadAll(ctx);
            List<NoteItem> keep = new ArrayList<>();
            for (NoteItem n : list) {
                if (n.isDeleted) {
                    AlarmScheduler.cancelTaskAlarm(ctx, n.reminderAlarmId);
                    if (n.hasAudio()) removedAudios.add(n.audioPath);
                    deleteAudioIfExists(ctx, n.audioPath);
                } else {
                    keep.add(n);
                }
            }
            saveAll(ctx, keep);
        }
        for (String p : removedAudios) StorageMirror.deleteMirroredAudioAsync(ctx, p);
        StorageMirror.syncNotesOnlyAsync(ctx);
    }

    public static void deleteAudioIfExists(Context ctx, String relativePath) {
        File f = resolveAudioFile(ctx, relativePath);
        if (f != null && f.exists()) {
            try { f.delete(); } catch (Throwable ignored) {}
        }
    }

    public static int openTaskCount(Context ctx) {
        int count = 0;
        for (NoteItem n : loadAll(ctx)) {
            if (!n.isDeleted && !n.isArchived && n.isTask && !NoteItem.STATUS_DONE.equals(n.status)) {
                count++;
            }
        }
        return count;
    }

    public static int trashCount(Context ctx) {
        int count = 0;
        for (NoteItem n : loadAll(ctx)) {
            if (n.isDeleted) count++;
        }
        return count;
    }

    public static String topUrgentTaskTitle(Context ctx) {
        long now = System.currentTimeMillis();
        NoteItem best = null;
        for (NoteItem n : loadAll(ctx)) {
            if (n.isDeleted || n.isArchived || !n.isTask || NoteItem.STATUS_DONE.equals(n.status)) continue;
            if (best == null) {
                best = n;
                continue;
            }
            boolean nOver = n.isOverdue(now);
            boolean bOver = best.isOverdue(now);
            if (nOver != bOver) {
                if (nOver) best = n;
            } else if (n.priorityRank() != best.priorityRank()) {
                if (n.priorityRank() > best.priorityRank()) best = n;
            } else if (n.dueAtMs > 0L && (best.dueAtMs == 0L || n.dueAtMs < best.dueAtMs)) {
                best = n;
            }
        }
        if (best == null) return "";
        String t = best.displayTitle();
        return t.length() > 56 ? t.substring(0, 56) + "…" : t;
    }

    public static List<NoteItem> filterAndSort(Context ctx, String query, String filter, int sortMode) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();
        String todayKey = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date(now));
        List<NoteItem> result = new ArrayList<>();

        for (NoteItem n : loadAll(ctx)) {
            if (n.isDeleted) continue;

            if ("Archived".equals(filter)) {
                if (!n.isArchived) continue;
            } else {
                if (n.isArchived) continue;
            }

            if ("Open Tasks".equals(filter) && !(n.isTask && !NoteItem.STATUS_DONE.equals(n.status))) continue;
            if ("Overdue".equals(filter) && !n.isOverdue(now)) continue;
            if ("High".equals(filter) && !(n.isTask && NoteItem.PRIO_HIGH.equals(n.priority) && !NoteItem.STATUS_DONE.equals(n.status))) continue;
            if ("Audio".equals(filter) && !n.hasAudio()) continue;
            if ("Done".equals(filter) && !(n.isTask && NoteItem.STATUS_DONE.equals(n.status))) continue;
            if ("Today".equals(filter)) {
                String ck = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date(n.createdAtMs));
                String dk = n.dueAtMs > 0 ? new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date(n.dueAtMs)) : "";
                if (!todayKey.equals(ck) && !todayKey.equals(dk)) continue;
            }

            if (!q.isEmpty()) {
                StringBuilder hay = new StringBuilder();
                hay.append(n.title).append(' ').append(n.body).append(' ')
                   .append(n.transcript).append(' ').append(n.category).append(' ')
                   .append(n.project).append(' ').append(n.delegateTo);
                for (NoteItem.ChecklistItem ci : n.checklist) hay.append(' ').append(ci.text);
                if (!hay.toString().toLowerCase(Locale.ROOT).contains(q)) continue;
            }

            result.add(n);
        }

        result.sort((a, b) -> {
            if (a.isPinned != b.isPinned) return a.isPinned ? -1 : 1;
            if (sortMode == 1) { // Due Soon
                long ad = a.dueAtMs > 0 ? a.dueAtMs : Long.MAX_VALUE;
                long bd = b.dueAtMs > 0 ? b.dueAtMs : Long.MAX_VALUE;
                if (ad != bd) return Long.compare(ad, bd);
            } else if (sortMode == 2) { // Priority High -> Low
                if (a.priorityRank() != b.priorityRank()) return Integer.compare(b.priorityRank(), a.priorityRank());
            }
            return Long.compare(b.updatedAtMs, a.updatedAtMs);
        });
        return result;
    }

    public static String exportAllMarkdown(Context ctx) {
        StringBuilder sb = new StringBuilder();
        sb.append("# HourFlow Notes & Tasks\n\n");
        for (NoteItem n : loadAll(ctx)) {
            if (n.isDeleted || n.isArchived) continue;
            sb.append("## ").append(n.isTask ? (NoteItem.STATUS_DONE.equals(n.status) ? "[x] " : "[ ] ") : "")
              .append(n.displayTitle()).append("\n");
            sb.append(n.toJiraMarkdown()).append("\n\n---\n\n");
        }
        return sb.toString();
    }

    public static String exportAllCsv(Context ctx) {
        StringBuilder sb = new StringBuilder("id,type,title,status,priority,category,project,owner,due,has_audio,duration_sec,body\n");
        for (NoteItem n : loadAll(ctx)) {
            if (n.isDeleted) continue;
            String body = (n.body == null ? "" : n.body).replace("\"", "\"\"").replace("\n", " ");
            String title = n.displayTitle().replace("\"", "\"\"");
            sb.append(n.id).append(",")
              .append(n.isTask ? "Task" : "Note").append(",")
              .append("\"").append(title).append("\",")
              .append(n.isTask ? n.status : "").append(",")
              .append(n.isTask ? n.priority : "").append(",")
              .append("\"").append(n.category).append("\",")
              .append("\"").append(n.project.replace("\"", "\"\"")).append("\",")
              .append("\"").append(n.delegateTo.replace("\"", "\"\"")).append("\",")
              .append("\"").append(NoteItem.formatDateTime(n.dueAtMs)).append("\",")
              .append(n.hasAudio()).append(",")
              .append(n.audioDurationMs / 1000).append(",")
              .append("\"").append(body).append("\"\n");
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
        } catch (Throwable ex) {
            return null;
        }
    }
}
