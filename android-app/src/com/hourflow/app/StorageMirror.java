package com.hourflow.app;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Mirrors HourFlow notes (notes_v1.json + human-readable HourFlow_Notes.md)
 * and recorded audio clips (audio/*.m4a) into a user-chosen folder via either:
 *   1) Android Storage Access Framework (SAF tree URI — works on Android 7-16 with no storage permissions)
 *   2) Direct writable filesystem path (when permitted by the OS, e.g. Android 7-9 or app-specific dirs)
 *
 * Internal app-private storage remains the fast, atomic primary store so the app stays
 * reliable even if an SD card is removed or a folder permission is revoked.
 */
public class StorageMirror {
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final android.os.Handler MAIN_HANDLER = new android.os.Handler(android.os.Looper.getMainLooper());
    private static final long COALESCE_DELAY_MS = 4000L;
    private static Runnable pendingNotesSync;
    private static final java.util.Map<Integer, Runnable> pendingDiarySyncs = new java.util.HashMap<>();

    public interface SyncCallback {
        void onComplete(boolean ok, String message);
    }

    public static String readablePathFromTreeUri(Uri treeUri) {
        if (treeUri == null) return "";
        try {
            String docId = DocumentsContract.getTreeDocumentId(treeUri);
            if (docId == null) return treeUri.toString();
            int colon = docId.indexOf(':');
            if (colon >= 0) {
                String vol = docId.substring(0, colon);
                String rel = docId.substring(colon + 1);
                if ("primary".equalsIgnoreCase(vol)) {
                    return rel.isEmpty() ? "Internal Storage" : "Internal Storage/" + rel;
                }
                return vol + (rel.isEmpty() ? "" : "/" + rel);
            }
            return docId;
        } catch (Throwable ignored) {
            return treeUri.toString();
        }
    }

    public static boolean testWritableDirectory(String rawPath) {
        if (rawPath == null || rawPath.trim().isEmpty()) return false;
        try {
            File dir = new File(rawPath.trim());
            if (!dir.exists() && !dir.mkdirs()) return false;
            File probe = new File(dir, ".hourflow_write_test");
            try (FileOutputStream fos = new FileOutputStream(probe)) {
                fos.write("ok".getBytes(StandardCharsets.UTF_8));
                fos.flush();
            }
            probe.delete();
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void syncAllAsync(final Context ctx, final SyncCallback cb) {
        final Context appCtx = ctx.getApplicationContext();
        EXEC.execute(() -> {
            SyncResult r = syncAllBlocking(appCtx);
            if (cb != null) cb.onComplete(r.ok, r.message);
        });
    }

    public static void syncNotesOnlyAsync(final Context ctx) {
        final Context appCtx = ctx.getApplicationContext();
        MAIN_HANDLER.post(() -> {
            if (pendingNotesSync != null) MAIN_HANDLER.removeCallbacks(pendingNotesSync);
            pendingNotesSync = () -> {
                pendingNotesSync = null;
                EXEC.execute(() -> {
                    AppConfig cfg = AppConfig.load(appCtx);
                    if (!cfg.hasCustomStorage()) return;
                    try {
                        writeNotesDocuments(appCtx, cfg);
                        cfg.storageLastSyncMs = System.currentTimeMillis();
                        cfg.save(appCtx);
                    } catch (Throwable ignored) {}
                });
            };
            MAIN_HANDLER.postDelayed(pendingNotesSync, COALESCE_DELAY_MS);
        });
    }

    public static void syncAudioFileAsync(final Context ctx, final String relativeAudioPath) {
        if (relativeAudioPath == null || relativeAudioPath.isEmpty()) return;
        final Context appCtx = ctx.getApplicationContext();
        EXEC.execute(() -> {
            AppConfig cfg = AppConfig.load(appCtx);
            if (!cfg.hasCustomStorage()) return;
            File src = NoteStore.resolveAudioFile(appCtx, relativeAudioPath);
            if (src == null || !src.exists()) return;
            try {
                writeAudioDocument(appCtx, cfg, src);
                cfg.storageLastSyncMs = System.currentTimeMillis();
                cfg.save(appCtx);
            } catch (Throwable ignored) {}
        });
    }

    public static void deleteMirroredAudioAsync(final Context ctx, final String relativeAudioPath) {
        if (relativeAudioPath == null || relativeAudioPath.isEmpty()) return;
        final Context appCtx = ctx.getApplicationContext();
        EXEC.execute(() -> {
            AppConfig cfg = AppConfig.load(appCtx);
            if (!cfg.hasCustomStorage()) return;
            String name = new File(relativeAudioPath).getName();
            try {
                if (cfg.storageTreeUri != null && !cfg.storageTreeUri.isEmpty()) {
                    Uri treeUri = Uri.parse(cfg.storageTreeUri);
                    String rootId = DocumentsContract.getTreeDocumentId(treeUri);
                    Uri audioDir = findChild(appCtx.getContentResolver(), treeUri, rootId, "audio");
                    if (audioDir != null) {
                        String audioDirId = DocumentsContract.getDocumentId(audioDir);
                        Uri target = findChild(appCtx.getContentResolver(), treeUri, audioDirId, name);
                        if (target != null) {
                            DocumentsContract.deleteDocument(appCtx.getContentResolver(), target);
                        }
                    }
                } else if (cfg.storageCustomPath != null && !cfg.storageCustomPath.isEmpty()) {
                    File f = new File(new File(cfg.storageCustomPath, "audio"), name);
                    if (f.exists()) f.delete();
                }
            } catch (Throwable ignored) {}
        });
    }

    public static void syncDiaryYearAsync(final Context ctx, final int year) {
        final Context appCtx = ctx.getApplicationContext();
        MAIN_HANDLER.post(() -> {
            Runnable prev = pendingDiarySyncs.get(year);
            if (prev != null) MAIN_HANDLER.removeCallbacks(prev);
            Runnable next = () -> {
                pendingDiarySyncs.remove(year);
                EXEC.execute(() -> {
                    AppConfig cfg = AppConfig.load(appCtx);
                    if (!cfg.hasCustomStorage()) return;
                    try {
                        writeDiaryDocuments(appCtx, cfg, year);
                        cfg.storageLastSyncMs = System.currentTimeMillis();
                        cfg.save(appCtx);
                    } catch (Throwable ignored) {}
                });
            };
            pendingDiarySyncs.put(year, next);
            MAIN_HANDLER.postDelayed(next, COALESCE_DELAY_MS);
        });
    }

    public static void writeExportToCustomFolderAsync(final Context ctx, final String fileName,
                                                      final String content, final String mimeType,
                                                      final SyncCallback cb) {
        final Context appCtx = ctx.getApplicationContext();
        EXEC.execute(() -> {
            AppConfig cfg = AppConfig.load(appCtx);
            if (!cfg.hasCustomStorage()) {
                if (cb != null) MAIN_HANDLER.post(() -> cb.onComplete(false, "Choose a custom folder in Settings first"));
                return;
            }
            try {
                byte[] bytes = (content == null ? "" : content).getBytes(StandardCharsets.UTF_8);
                if (cfg.storageTreeUri != null && !cfg.storageTreeUri.isEmpty()) {
                    ContentResolver cr = appCtx.getContentResolver();
                    Uri treeUri = Uri.parse(cfg.storageTreeUri);
                    String rootId = DocumentsContract.getTreeDocumentId(treeUri);
                    Uri rootDoc = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId);
                    Uri expDir = getOrCreateFile(cr, treeUri, rootId, rootDoc, "Exports", DocumentsContract.Document.MIME_TYPE_DIR);
                    String expDirId = DocumentsContract.getDocumentId(expDir);
                    Uri outDoc = getOrCreateFile(cr, treeUri, expDirId, expDir, fileName, mimeType);
                    writeBytes(cr, outDoc, bytes);
                } else if (cfg.storageCustomPath != null && !cfg.storageCustomPath.isEmpty()) {
                    File expDir = new File(cfg.storageCustomPath, "Exports");
                    if (!expDir.exists() && !expDir.mkdirs()) {
                        throw new IllegalStateException("Exports folder is not writable");
                    }
                    try (FileOutputStream fos = new FileOutputStream(new File(expDir, fileName))) {
                        fos.write(bytes);
                        fos.flush();
                    }
                }
                String msg = "Saved to " + cfg.storageSummaryLabel() + "/Exports/" + fileName;
                if (cb != null) MAIN_HANDLER.post(() -> cb.onComplete(true, msg));
            } catch (Throwable e) {
                String err = "Save failed: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                if (cb != null) MAIN_HANDLER.post(() -> cb.onComplete(false, err));
            }
        });
    }

    private static class SyncResult {
        final boolean ok;
        final String message;
        SyncResult(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
        }
    }

    private static SyncResult syncAllBlocking(Context ctx) {
        AppConfig cfg = AppConfig.load(ctx);
        if (!cfg.hasCustomStorage()) {
            return new SyncResult(true, "Using default app-private storage");
        }
        try {
            int audioCount = 0;
            writeNotesDocuments(ctx, cfg);
            for (Integer yr : DiaryStore.availableYears(ctx)) {
                writeDiaryDocuments(ctx, cfg, yr);
            }
            List<NoteItem> items = NoteStore.loadAll(ctx);
            for (NoteItem n : items) {
                if (!n.isDeleted && n.hasAudio()) {
                    File f = NoteStore.resolveAudioFile(ctx, n.audioPath);
                    if (f != null && f.exists()) {
                        writeAudioDocument(ctx, cfg, f);
                        audioCount++;
                    }
                }
            }
            cfg.storageLastSyncMs = System.currentTimeMillis();
            cfg.save(ctx);
            int noteCount = 0;
            for (NoteItem n : items) if (!n.isDeleted) noteCount++;
            return new SyncResult(true, "Saved " + noteCount + " notes, diary & " + audioCount + " recordings");
        } catch (Throwable e) {
            return new SyncResult(false, "Sync failed: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        }
    }

    private static void writeDiaryDocuments(Context ctx, AppConfig cfg, int year) throws Exception {
        File jf = DiaryStore.yearFile(ctx, year);
        byte[] jsonBytes = jf.exists() ? readFileBytes(jf) : "[]".getBytes(StandardCharsets.UTF_8);
        byte[] mdBytes = DiaryStore.exportMarkdown(ctx, year, -1).getBytes(StandardCharsets.UTF_8);
        String jName = "diary_" + year + ".json";
        String mName = "HourFlow_Diary_" + year + ".md";

        if (cfg.storageTreeUri != null && !cfg.storageTreeUri.isEmpty()) {
            ContentResolver cr = ctx.getContentResolver();
            Uri treeUri = Uri.parse(cfg.storageTreeUri);
            String rootId = DocumentsContract.getTreeDocumentId(treeUri);
            Uri rootDoc = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId);
            writeBytes(cr, getOrCreateFile(cr, treeUri, rootId, rootDoc, jName, "application/json"), jsonBytes);
            writeBytes(cr, getOrCreateFile(cr, treeUri, rootId, rootDoc, mName, "text/markdown"), mdBytes);
        } else if (cfg.storageCustomPath != null && !cfg.storageCustomPath.isEmpty()) {
            File dir = new File(cfg.storageCustomPath);
            if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("Folder is not writable");
            try (FileOutputStream fos = new FileOutputStream(new File(dir, jName))) { fos.write(jsonBytes); fos.flush(); }
            try (FileOutputStream fos = new FileOutputStream(new File(dir, mName))) { fos.write(mdBytes); fos.flush(); }
        }
    }

    private static byte[] readFileBytes(File f) {
        try (FileInputStream fis = new FileInputStream(f)) {
            byte[] data = new byte[(int) f.length()];
            int off = 0, n;
            while (off < data.length && (n = fis.read(data, off, data.length - off)) > 0) off += n;
            return data;
        } catch (Throwable ignored) {
            return "[]".getBytes(StandardCharsets.UTF_8);
        }
    }

    private static void writeNotesDocuments(Context ctx, AppConfig cfg) throws Exception {
        byte[] jsonBytes = readRawNotesJson(ctx);
        byte[] mdBytes = NoteStore.exportAllMarkdown(ctx).getBytes(StandardCharsets.UTF_8);

        if (cfg.storageTreeUri != null && !cfg.storageTreeUri.isEmpty()) {
            ContentResolver cr = ctx.getContentResolver();
            Uri treeUri = Uri.parse(cfg.storageTreeUri);
            String rootId = DocumentsContract.getTreeDocumentId(treeUri);
            Uri rootDoc = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId);

            Uri jsonDoc = getOrCreateFile(cr, treeUri, rootId, rootDoc, "notes_v1.json", "application/json");
            writeBytes(cr, jsonDoc, jsonBytes);

            Uri mdDoc = getOrCreateFile(cr, treeUri, rootId, rootDoc, "HourFlow_Notes.md", "text/markdown");
            writeBytes(cr, mdDoc, mdBytes);
        } else if (cfg.storageCustomPath != null && !cfg.storageCustomPath.isEmpty()) {
            File dir = new File(cfg.storageCustomPath);
            if (!dir.exists() && !dir.mkdirs()) {
                throw new IllegalStateException("Folder is not writable");
            }
            try (FileOutputStream fos = new FileOutputStream(new File(dir, "notes_v1.json"))) {
                fos.write(jsonBytes);
                fos.flush();
            }
            try (FileOutputStream fos = new FileOutputStream(new File(dir, "HourFlow_Notes.md"))) {
                fos.write(mdBytes);
                fos.flush();
            }
        }
    }

    private static void writeAudioDocument(Context ctx, AppConfig cfg, File src) throws Exception {
        if (cfg.storageTreeUri != null && !cfg.storageTreeUri.isEmpty()) {
            ContentResolver cr = ctx.getContentResolver();
            Uri treeUri = Uri.parse(cfg.storageTreeUri);
            String rootId = DocumentsContract.getTreeDocumentId(treeUri);
            Uri rootDoc = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId);

            Uri audioDir = getOrCreateFile(cr, treeUri, rootId, rootDoc, "audio", DocumentsContract.Document.MIME_TYPE_DIR);
            String audioDirId = DocumentsContract.getDocumentId(audioDir);
            Uri audioFile = getOrCreateFile(cr, treeUri, audioDirId, audioDir, src.getName(), "audio/mp4");

            try (FileInputStream fis = new FileInputStream(src);
                 OutputStream os = cr.openOutputStream(audioFile, "wt")) {
                if (os == null) throw new IllegalStateException("Cannot open output stream");
                byte[] buf = new byte[8192];
                int n;
                while ((n = fis.read(buf)) > 0) os.write(buf, 0, n);
                os.flush();
            }
        } else if (cfg.storageCustomPath != null && !cfg.storageCustomPath.isEmpty()) {
            File dir = new File(cfg.storageCustomPath, "audio");
            if (!dir.exists() && !dir.mkdirs()) {
                throw new IllegalStateException("Audio folder is not writable");
            }
            File dst = new File(dir, src.getName());
            try (FileInputStream fis = new FileInputStream(src);
                 FileOutputStream fos = new FileOutputStream(dst)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = fis.read(buf)) > 0) fos.write(buf, 0, n);
                fos.flush();
            }
        }
    }

    private static byte[] readRawNotesJson(Context ctx) {
        File f = new File(ctx.getFilesDir(), "notes_v1.json");
        if (!f.exists()) return "[]".getBytes(StandardCharsets.UTF_8);
        try (FileInputStream fis = new FileInputStream(f)) {
            byte[] data = new byte[(int) f.length()];
            int off = 0, n;
            while (off < data.length && (n = fis.read(data, off, data.length - off)) > 0) off += n;
            return data;
        } catch (Throwable ignored) {
            return "[]".getBytes(StandardCharsets.UTF_8);
        }
    }

    private static void writeBytes(ContentResolver cr, Uri docUri, byte[] bytes) throws Exception {
        try (OutputStream os = cr.openOutputStream(docUri, "wt")) {
            if (os == null) throw new IllegalStateException("Cannot open output stream");
            os.write(bytes);
            os.flush();
        }
    }

    private static Uri getOrCreateFile(ContentResolver cr, Uri treeUri, String parentId,
                                       Uri parentDoc, String displayName, String mimeType) throws Exception {
        Uri existing = findChild(cr, treeUri, parentId, displayName);
        if (existing != null) return existing;
        Uri created = DocumentsContract.createDocument(cr, parentDoc, mimeType, displayName);
        if (created == null) throw new IllegalStateException("Could not create " + displayName);
        return created;
    }

    private static Uri findChild(ContentResolver cr, Uri treeUri, String parentId, String displayName) {
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId);
        String[] proj = new String[] {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME
        };
        try (Cursor c = cr.query(children, proj, null, null, null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    String name = c.getString(1);
                    if (displayName.equals(name)) {
                        String docId = c.getString(0);
                        return DocumentsContract.buildDocumentUriUsingTree(treeUri, docId);
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }
}
