package com.hourflow.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.speech.SpeechRecognizer;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Liquid Glass editor sheet for a 15-minute (or merged multi-block) Daily Diary entry.
 * Supports:
 *   - Duration span merging (15m..2h+) with overlap protection
 *   - Bilingual EN / TE / Auto dictation -> clean English + original Telugu subtitle
 *   - Direct Cloud AI audio clip capture (when Gemini/OpenAI key is set)
 *   - Pick existing Note or Voice Note (pulls English text & audio link)
 *   - 1-tap Category chips & Mood icons
 *   - 1-tap Promote to Actionable Task
 */
public class DiaryEditorDialog {
    public interface Callbacks {
        void onSaved(DiaryBlock block);
        void onDeleted(DiaryBlock block);
        boolean hasMicPermission();
        void onRequestMicPermission(Runnable onGranted);
    }

    private final Activity act;
    private final AppConfig cfg;
    private final ThemePalette theme;
    private final DiaryBlock draft;
    private final boolean isExisting;
    private final Callbacks cb;

    private Dialog dialog;
    private ScrollView formScroll;
    private EditText enInput;
    private EditText teInput;
    private LinearLayout teWrap;
    private TextView rangeBadge;
    private TextView statusPill;
    private LinearLayout overlapBanner;
    private TextView overlapText;
    private LinearLayout durationRow;
    private LinearLayout catContainer;
    private LinearLayout moodRow;
    private TextView linkBadge;
    private String activeLang;
    private SpeechRecognizer sr;

    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private String initialSnapshotJson = "";
    private boolean hasPersistedOnce = false;
    private boolean suppressedOnExit = false;
    private boolean dirty = false;
    private final Runnable autoSaveRunnable = this::performAutoSaveNow;

    private final AudioHelper.VoiceRecorder clipRecorder = new AudioHelper.VoiceRecorder();
    private boolean isCloudRecording = false;
    private TextView cloudRecLabel;
    private ImageView cloudRecIcon;

    public DiaryEditorDialog(Activity act, AppConfig cfg, ThemePalette theme,
                             DiaryBlock existingOrSeed, boolean isExisting, Callbacks cb) {
        this.act = act;
        this.cfg = cfg;
        this.theme = theme;
        this.draft = existingOrSeed;
        this.isExisting = isExisting;
        this.cb = cb;
        this.activeLang = cfg.dictationLangDefault != null ? cfg.dictationLangDefault : BilingualVoiceHelper.LANG_AUTO;
    }

    public void show() {
        dialog = new Dialog(act);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);

        LinearLayout outer = col();
        outer.setBackground(GlassViews.glassCard(act, theme, 26, true));
        outer.setPadding(dp(16), dp(16), dp(16), dp(14));

        hasPersistedOnce = isExisting;
        try { initialSnapshotJson = draft.toJson().toString(); } catch (Throwable ignored) { initialSnapshotJson = ""; }

        // Header
        LinearLayout hdr = row();
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titleCol = col();
        LinearLayout tLine = row();
        tLine.setGravity(Gravity.CENTER_VERTICAL);
        TextView hTitle = text(isExisting ? "Edit Diary Block" : "Log 15-Min Block", 17f, theme.textPrimary, true);
        tLine.addView(hTitle);
        statusPill = text(isExisting ? "  •  Saved ✓" : "  •  Auto-save", 10.5f,
                isExisting ? theme.success : theme.textMuted, true);
        tLine.addView(statusPill);
        titleCol.addView(tLine);
        rangeBadge = text(DiaryBlock.formatReadableDate(draft.dateKey) + "  •  " + draft.formattedRange()
                + " (" + draft.formattedDuration() + ")", 11.5f, theme.accent, true);
        titleCol.addView(rangeBadge);
        hdr.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView closeBtn = GlassViews.icon(act, R.drawable.ic_close, theme.textSecondary, 20);
        closeBtn.setBackground(GlassViews.inputSurface(act, theme, 20));
        closeBtn.setPadding(dp(9), dp(9), dp(9), dp(9));
        closeBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(38), dp(38)));
        closeBtn.setOnClickListener(v -> dismissClean());
        GlassViews.attachPressScale(closeBtn);
        hdr.addView(closeBtn);
        outer.addView(hdr);
        spacer(outer, 10);

        formScroll = new ScrollView(act);
        formScroll.setVerticalScrollBarEnabled(false);
        formScroll.setClipToPadding(false);
        LinearLayout body = col();

        // Duration Span Selector (Block Merging)
        body.addView(sectionLabel("DURATION (MERGE 15-MIN BLOCKS)"));
        spacer(body, 5);
        durationRow = row();
        rebuildDurationRow();
        body.addView(durationRow);

        // Inline Overlap Warning Banner (never silently overwrites another block!)
        overlapBanner = row();
        overlapBanner.setGravity(Gravity.CENTER_VERTICAL);
        overlapBanner.setBackground(GlassViews.tintedPill(act, theme.warning, 12, 42, 140));
        overlapBanner.setPadding(dp(10), dp(7), dp(10), dp(7));
        overlapText = text("", 11f, theme.warning, true);
        overlapBanner.addView(overlapText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView repBtn = text("Replace", 11f, theme.danger, true);
        repBtn.setPadding(dp(8), dp(4), dp(8), dp(4));
        repBtn.setOnClickListener(v -> {
            pullInputsIntoDraft();
            DiaryStore.upsert(act, draft, true);
            hasPersistedOnce = true;
            dirty = false;
            updateStatus("  •  Saved ✓", theme.success);
            updateOverlapBanner();
            toast("Replaced overlapping block");
        });
        overlapBanner.addView(repBtn);
        TextView shrinkBtn = text("Shrink", 11f, theme.accent, true);
        shrinkBtn.setPadding(dp(6), dp(4), dp(4), dp(4));
        shrinkBtn.setOnClickListener(v -> {
            draft.spanSlots = computeMaxNonOverlappingSpan();
            rangeBadge.setText(DiaryBlock.formatReadableDate(draft.dateKey) + "  •  "
                    + draft.formattedRange() + " (" + draft.formattedDuration() + ")");
            rebuildDurationRow();
            updateOverlapBanner();
            performAutoSaveNow();
        });
        overlapBanner.addView(shrinkBtn);
        LinearLayout.LayoutParams obLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        obLp.topMargin = dp(6);
        body.addView(overlapBanner, obLp);
        updateOverlapBanner();
        spacer(body, 12);

        // English Primary Note Input
        body.addView(sectionLabel("DIARY NOTE (ENGLISH)"));
        spacer(body, 5);
        enInput = inputField("What did you do or plan? Or tap Voice below…", draft.englishText, 3);
        attachAutoSaveWatcher(enInput);
        body.addView(enInput);
        spacer(body, 7);

        // Original Telugu Subtitle (auto-shown when Telugu spoken or non-empty)
        teWrap = col();
        teWrap.addView(sectionLabel("ORIGINAL TELUGU TRANSCRIPT"));
        spacer(teWrap, 4);
        teInput = inputField("Original Telugu text is kept here…", draft.originalTeluguText, 2);
        teInput.setTextSize(12.5f);
        teInput.setTextColor(theme.textSecondary);
        attachAutoSaveWatcher(teInput);
        teWrap.addView(teInput);
        spacer(teWrap, 6);
        teWrap.setVisibility((draft.originalTeluguText != null && !draft.originalTeluguText.trim().isEmpty())
                ? View.VISIBLE : View.GONE);
        body.addView(teWrap);

        // Language toggle + Voice-to-English buttons
        LinearLayout voiceBar = row();
        voiceBar.setGravity(Gravity.CENTER_VERTICAL);
        final String[] langs = new String[] {
                BilingualVoiceHelper.LANG_AUTO,
                BilingualVoiceHelper.LANG_TE,
                BilingualVoiceHelper.LANG_EN
        };
        for (final String lg : langs) {
            boolean sel = lg.equals(activeLang);
            TextView pill = chip(BilingualVoiceHelper.langLabel(lg), sel, theme.accent);
            pill.setOnClickListener(v -> {
                activeLang = lg;
                dismissAndKeepDraft();
            });
            // Safer in-place refresh without closing dialog
            pill.setOnClickListener(v -> {
                activeLang = lg;
                for (int i = 0; i < 3; i++) {
                    TextView p = (TextView) voiceBar.getChildAt(i);
                    boolean s = langs[i].equals(activeLang);
                    p.setTextColor(s ? theme.onAccent : theme.textSecondary);
                    p.setBackground(s ? GlassViews.accentPill(act, theme, 12) : GlassViews.inputSurface(act, theme, 12));
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(5);
            voiceBar.addView(pill, lp);
        }

        final LinearLayout dictateBtn = iconBtn(R.drawable.ic_mic, "Dictate → EN", theme.accent);
        dictateBtn.setOnClickListener(v -> {
            if (isCloudRecording) stopCloudClipAndConvert();
            if (!cb.hasMicPermission()) {
                cb.onRequestMicPermission(() -> runDictation(dictateBtn));
            } else {
                runDictation(dictateBtn);
            }
        });
        voiceBar.addView(dictateBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        body.addView(voiceBar);

        if (BilingualVoiceHelper.hasCloudKey(cfg)) {
            spacer(body, 6);
            final LinearLayout aiBtn = iconBtn(R.drawable.ic_translate, "Record Audio → AI English (Best for Tenglish)", theme.accentSecondary);
            cloudRecIcon = (ImageView) aiBtn.getChildAt(0);
            cloudRecLabel = (TextView) aiBtn.getChildAt(1);
            aiBtn.setOnClickListener(v -> {
                if (!cb.hasMicPermission()) {
                    cb.onRequestMicPermission(this::toggleCloudAudioCapture);
                } else {
                    toggleCloudAudioCapture();
                }
            });
            body.addView(aiBtn);
        }
        spacer(body, 10);

        // Quick Bridge: Pick Existing Note / Voice Note + Promote to Task
        LinearLayout bridgeRow = row();
        LinearLayout pickNoteBtn = iconBtn(R.drawable.ic_nav_notes, "Pick Note", theme.accent);
        pickNoteBtn.setOnClickListener(v -> showPickNoteDialog());
        bridgeRow.addView(pickNoteBtn, weightLp(1f, 0, 4));

        LinearLayout taskBtn = iconBtn(R.drawable.ic_check_circle,
                !empty(draft.linkedTaskId) ? "Task Linked" : "Make Task", theme.success);
        taskBtn.setOnClickListener(v -> promoteToTask());
        bridgeRow.addView(taskBtn, weightLp(1f, 4, 0));
        body.addView(bridgeRow);

        linkBadge = text(buildLinkSummary(), 11f, theme.textSecondary, false);
        linkBadge.setVisibility(buildLinkSummary().isEmpty() ? View.GONE : View.VISIBLE);
        linkBadge.setPadding(dp(2), dp(5), dp(2), 0);
        body.addView(linkBadge);
        spacer(body, 12);

        // Category Chips (2 rows x 4)
        body.addView(sectionLabel("CATEGORY"));
        spacer(body, 5);
        catContainer = col();
        rebuildCategoryChips();
        body.addView(catContainer);
        spacer(body, 11);

        // Mood Chips
        body.addView(sectionLabel("MOOD (OPTIONAL)"));
        spacer(body, 5);
        moodRow = row();
        rebuildMoodRow();
        body.addView(moodRow);

        if (isExisting) {
            spacer(body, 12);
            LinearLayout uRow = row();
            LinearLayout revBtn = iconBtn(R.drawable.ic_clock, "Revert", theme.warning);
            revBtn.setOnClickListener(v -> confirmRevert());
            uRow.addView(revBtn, weightLp(1f, 0, 4));
            LinearLayout delBtn = iconBtn(R.drawable.ic_trash, "Delete", theme.danger);
            delBtn.setOnClickListener(v -> {
                suppressedOnExit = true;
                handler.removeCallbacks(autoSaveRunnable);
                DiaryStore.deleteBlock(act, draft.dateKey, draft.id);
                dismissClean();
                cb.onDeleted(draft);
            });
            uRow.addView(delBtn, weightLp(1f, 4, 0));
            body.addView(uRow);
        } else {
            spacer(body, 10);
            LinearLayout discBtn = iconBtn(R.drawable.ic_close, "Discard Draft", theme.danger);
            discBtn.setOnClickListener(v -> confirmDiscardDraft());
            body.addView(discBtn);
        }

        formScroll.addView(body);
        int maxH = Math.round(act.getResources().getDisplayMetrics().heightPixels * 0.62f);
        outer.addView(formScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, maxH));
        spacer(outer, 12);

        TextView doneBtn = text("Done", 14.5f, theme.onAccent, true);
        doneBtn.setGravity(Gravity.CENTER);
        doneBtn.setBackground(GlassViews.accentPill(act, theme, 22));
        doneBtn.setPadding(dp(18), dp(14), dp(18), dp(14));
        doneBtn.setOnClickListener(v -> {
            flushAutoSave();
            dismissClean();
        });
        GlassViews.attachPressScale(doneBtn);
        outer.addView(doneBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        dialog.setContentView(outer);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            int width = Math.min(act.getResources().getDisplayMetrics().widthPixels - dp(20), dp(540));
            w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
            if (Build.VERSION.SDK_INT >= 30) {
                w.getDecorView().setOnApplyWindowInsetsListener((vv, insets) -> {
                    int ime = insets.getInsets(WindowInsets.Type.ime()).bottom;
                    int screenH = act.getResources().getDisplayMetrics().heightPixels;
                    int avail = Math.max(dp(180), screenH - ime - dp(190));
                    ViewGroup.LayoutParams lp = formScroll.getLayoutParams();
                    lp.height = Math.min(Math.round(screenH * 0.62f), avail);
                    formScroll.setLayoutParams(lp);
                    return insets;
                });
            }
        }
        dialog.setOnDismissListener(d -> {
            if (!suppressedOnExit) flushAutoSave();
            cleanupMedia();
            if (hasPersistedOnce && !suppressedOnExit) cb.onSaved(draft);
        });
        dialog.show();
    }

    private void dismissAndKeepDraft() { /* unused placeholder */ }

    private void rebuildDurationRow() {
        durationRow.removeAllViews();
        int[] spans = new int[] {1, 2, 3, 4, 6, 8};
        String[] labels = new String[] {"15m", "30m", "45m", "1h", "1.5h", "2h"};
        int maxAllowed = DiaryBlock.SLOTS_PER_DAY - draft.startSlot;
        for (int i = 0; i < spans.length; i++) {
            final int sp = Math.min(spans[i], maxAllowed);
            if (spans[i] > maxAllowed && i > 0) continue;
            boolean sel = (draft.spanSlots == sp);
            TextView tv = chip(labels[i], sel, theme.accent);
            tv.setGravity(Gravity.CENTER);
            tv.setOnClickListener(v -> {
                draft.spanSlots = sp;
                rangeBadge.setText(DiaryBlock.formatReadableDate(draft.dateKey) + "  •  "
                        + draft.formattedRange() + " (" + draft.formattedDuration() + ")");
                rebuildDurationRow();
                updateOverlapBanner();
                performAutoSaveNow();
            });
            durationRow.addView(tv, weightLp(1f, i == 0 ? 0 : 2, i == spans.length - 1 ? 0 : 2));
        }
    }

    private void rebuildCategoryChips() {
        catContainer.removeAllViews();
        for (int i = 0; i < DiaryBlock.CATEGORIES.length; i += 4) {
            LinearLayout r = row();
            for (int j = 0; j < 4 && (i + j) < DiaryBlock.CATEGORIES.length; j++) {
                final String cat = DiaryBlock.CATEGORIES[i + j];
                boolean sel = cat.equals(draft.category);
                int cc = DiaryBlock.categoryColor(cat);
                TextView tv = text(cat, 11f, sel ? Color.WHITE : theme.textSecondary, sel);
                tv.setGravity(Gravity.CENTER);
                tv.setMaxLines(1);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                tv.setPadding(dp(4), dp(8), dp(4), dp(8));
                tv.setBackground(sel ? GlassViews.tintedPill(act, cc, 12, 165, 220)
                        : GlassViews.inputSurface(act, theme, 12));
                tv.setOnClickListener(v -> {
                    draft.category = cat;
                    rebuildCategoryChips();
                    performAutoSaveNow();
                });
                GlassViews.attachPressScale(tv);
                r.addView(tv, weightLp(1f, j == 0 ? 0 : 3, j == 3 ? 0 : 3));
            }
            catContainer.addView(r);
            if (i + 4 < DiaryBlock.CATEGORIES.length) spacer(catContainer, 6);
        }
    }

    private void rebuildMoodRow() {
        moodRow.removeAllViews();
        String[] moods = new String[] {"Great", "Good", "Okay", "Tired", "Stressed"};
        for (int i = 0; i < moods.length; i++) {
            final String m = moods[i];
            boolean sel = m.equals(draft.mood);
            int mc = DiaryBlock.moodColor(m);
            TextView tv = text(DiaryBlock.moodBadge(m), 11f, sel ? Color.WHITE : theme.textSecondary, sel);
            tv.setGravity(Gravity.CENTER);
            tv.setMaxLines(1);
            tv.setPadding(dp(3), dp(8), dp(3), dp(8));
            tv.setBackground(sel ? GlassViews.tintedPill(act, mc, 12, 165, 220)
                    : GlassViews.inputSurface(act, theme, 12));
            tv.setOnClickListener(v -> {
                draft.mood = m.equals(draft.mood) ? "" : m;
                rebuildMoodRow();
                performAutoSaveNow();
            });
            GlassViews.attachPressScale(tv);
            moodRow.addView(tv, weightLp(1f, i == 0 ? 0 : 2, i == moods.length - 1 ? 0 : 2));
        }
    }

    private void runDictation(final LinearLayout btn) {
        if (sr != null) {
            BilingualVoiceHelper.stopDictation(sr);
            sr = null;
            setBtnState(btn, "Dictate → EN", theme.accent);
            return;
        }
        sr = BilingualVoiceHelper.startLiveDictation(act, cfg, activeLang,
                status -> setBtnState(btn, status, theme.danger),
                res -> {
                    sr = null;
                    setBtnState(btn, "Dictate → EN", theme.accent);
                    if (!res.ok) {
                        toast(res.errorMessage.isEmpty() ? "Could not capture voice" : res.errorMessage);
                        return;
                    }
                    applyVoiceResult(res);
                });
    }

    private void toggleCloudAudioCapture() {
        if (isCloudRecording) {
            stopCloudClipAndConvert();
            return;
        }
        try {
            clipRecorder.start(act, "diary_tmp");
        } catch (Throwable e) {
            toast("Unable to start microphone");
            return;
        }
        isCloudRecording = true;
        if (cloudRecLabel != null) {
            cloudRecLabel.setText("Recording… Tap to Convert to English");
            cloudRecLabel.setTextColor(theme.danger);
        }
        if (cloudRecIcon != null) cloudRecIcon.setColorFilter(theme.danger);
    }

    private void stopCloudClipAndConvert() {
        isCloudRecording = false;
        AudioHelper.SavedClip clip = clipRecorder.stopAndSave();
        final File saved = (clip != null) ? NoteStore.resolveAudioFile(act, clip.relativePath) : null;
        if (cloudRecLabel != null) {
            cloudRecLabel.setText("Converting audio to English…");
            cloudRecLabel.setTextColor(theme.accentSecondary);
        }
        if (saved == null || !saved.exists()) {
            resetCloudBtn();
            toast("No audio recorded");
            return;
        }
        BilingualVoiceHelper.transcribeAudioFileAsync(act, cfg, saved, res -> {
            resetCloudBtn();
            try { saved.delete(); } catch (Throwable ignored) {}
            if (!res.ok) {
                toast(res.errorMessage.isEmpty() ? "Audio conversion failed" : res.errorMessage);
                return;
            }
            applyVoiceResult(res);
            toast("Converted via " + res.engineUsed);
        });
    }

    private void resetCloudBtn() {
        if (cloudRecLabel != null) {
            cloudRecLabel.setText("Record Audio → AI English (Best for Tenglish)");
            cloudRecLabel.setTextColor(theme.textPrimary);
        }
        if (cloudRecIcon != null) cloudRecIcon.setColorFilter(theme.accentSecondary);
    }

    private void applyVoiceResult(BilingualVoiceHelper.Result res) {
        String curEn = enInput.getText().toString().trim();
        String nextEn = curEn.isEmpty() ? res.englishText : curEn + " " + res.englishText;
        enInput.setText(nextEn);
        enInput.setSelection(nextEn.length());
        draft.englishText = nextEn;

        if (!res.originalTeluguText.isEmpty()) {
            String curTe = teInput.getText().toString().trim();
            String nextTe = curTe.isEmpty() ? res.originalTeluguText : curTe + " " + res.originalTeluguText;
            teInput.setText(nextTe);
            draft.originalTeluguText = nextTe;
            teWrap.setVisibility(View.VISIBLE);
        }
        if (!res.sourceLang.isEmpty()) draft.sourceLang = res.sourceLang;
        if (!res.errorMessage.isEmpty()) toast(res.errorMessage);
    }

    private void showPickNoteDialog() {
        List<NoteItem> active = new ArrayList<>();
        for (NoteItem n : NoteStore.loadAll(act)) {
            if (!n.isDeleted && !n.isArchived) active.add(n);
        }
        if (active.isEmpty()) {
            toast("No saved notes yet — create one in Notes tab");
            return;
        }
        String[] labels = new String[active.size()];
        for (int i = 0; i < active.size(); i++) {
            NoteItem n = active.get(i);
            labels[i] = (n.hasAudio() ? "♪ " : "") + n.displayTitle();
        }
        new AlertDialog.Builder(act)
                .setTitle("Pick Note / Voice Note")
                .setItems(labels, (d, which) -> {
                    NoteItem picked = active.get(which);
                    draft.linkedNoteId = picked.id;
                    String content = !empty(picked.transcript) ? picked.transcript
                            : (!empty(picked.body) ? picked.body : picked.displayTitle());
                    String cur = enInput.getText().toString().trim();
                    enInput.setText(cur.isEmpty() ? content : cur + "\n" + content);
                    if (!empty(picked.originalTeluguText)) {
                        teInput.setText(picked.originalTeluguText);
                        draft.originalTeluguText = picked.originalTeluguText;
                        teWrap.setVisibility(View.VISIBLE);
                    }
                    String sum = buildLinkSummary();
                    linkBadge.setText(sum);
                    linkBadge.setVisibility(sum.isEmpty() ? View.GONE : View.VISIBLE);
                    toast("Linked note: " + picked.displayTitle());
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void promoteToTask() {
        String en = enInput.getText().toString().trim();
        if (en.isEmpty()) {
            toast("Write or dictate a note first");
            return;
        }
        if (!empty(draft.linkedTaskId)) {
            toast("Already linked to a task in Notes");
            return;
        }
        NoteItem task = new NoteItem();
        task.title = en.length() > 60 ? en.substring(0, 60) + "…" : en;
        task.body = "From Diary (" + DiaryBlock.formatReadableDate(draft.dateKey) + ", " + draft.formattedRange() + ")\n" + en;
        task.originalTeluguText = teInput.getText().toString().trim();
        task.isTask = true;
        task.status = NoteItem.STATUS_TODO;
        task.priority = NoteItem.PRIO_MEDIUM;
        task.category = "Follow-up";
        NoteStore.upsert(act, task);
        draft.linkedTaskId = task.id;
        String sum = buildLinkSummary();
        linkBadge.setText(sum);
        linkBadge.setVisibility(View.VISIBLE);
        performAutoSaveNow();
        toast("Created actionable task in Notes tab!");
    }

    private void attemptSave() {
        String en = enInput.getText().toString().trim();
        String te = teInput.getText().toString().trim();
        if (en.isEmpty() && te.isEmpty() && empty(draft.linkedNoteId)) {
            toast("Write a note or pick a voice message first");
            return;
        }
        draft.englishText = en.isEmpty() ? te : en;
        draft.originalTeluguText = te;

        List<DiaryBlock> overlaps = DiaryStore.findOverlaps(act, draft);
        if (!overlaps.isEmpty()) {
            new AlertDialog.Builder(act)
                    .setTitle("Time Overlap Detected")
                    .setMessage("This block overlaps with " + overlaps.size()
                            + " existing entry (" + overlaps.get(0).formattedRange() + ").")
                    .setPositiveButton("Replace Existing", (d, w) -> finishSave(true))
                    .setNeutralButton("Keep as 15m", (d, w) -> {
                        draft.spanSlots = 1;
                        finishSave(false);
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        finishSave(false);
    }

    private void finishSave(boolean replaceOverlaps) {
        DiaryStore.upsert(act, draft, replaceOverlaps);
        dismissClean();
        cb.onSaved(draft);
    }

    private String buildLinkSummary() {
        StringBuilder sb = new StringBuilder();
        if (!empty(draft.linkedNoteId)) sb.append("Linked Note");
        if (!empty(draft.linkedTaskId)) {
            if (sb.length() > 0) sb.append("  •  ");
            sb.append("Promoted to Task");
        }
        return sb.toString();
    }

    private void setBtnState(LinearLayout btn, String label, int color) {
        ((ImageView) btn.getChildAt(0)).setColorFilter(color);
        TextView tv = (TextView) btn.getChildAt(1);
        tv.setText(label);
        tv.setTextColor(color == theme.danger ? theme.danger : theme.textPrimary);
    }

    // ==================== AUTO-SAVE & OVERLAP SAFETY (v5.1.0) ====================

    private void attachAutoSaveWatcher(EditText et) {
        if (et == null) return;
        et.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                if (suppressedOnExit) return;
                dirty = true;
                updateStatus("  •  Saving…", theme.warning);
                handler.removeCallbacks(autoSaveRunnable);
                handler.postDelayed(autoSaveRunnable, 700L);
            }
        });
    }

    private void pullInputsIntoDraft() {
        if (enInput != null) {
            String en = enInput.getText().toString().trim();
            String te = teInput != null ? teInput.getText().toString().trim() : "";
            draft.englishText = en.isEmpty() ? te : en;
            draft.originalTeluguText = te;
        }
    }

    private boolean isDraftEmpty() {
        return empty(draft.englishText) && empty(draft.originalTeluguText) && empty(draft.linkedNoteId);
    }

    private int computeMaxNonOverlappingSpan() {
        int maxAllowed = Math.max(1, draft.spanSlots);
        List<DiaryBlock> overlaps = DiaryStore.findOverlaps(act, draft);
        if (overlaps.isEmpty()) return maxAllowed;
        int earliest = DiaryBlock.SLOTS_PER_DAY;
        for (DiaryBlock o : overlaps) {
            if (o.startSlot > draft.startSlot && o.startSlot < earliest) {
                earliest = o.startSlot;
            }
        }
        return Math.max(1, earliest - draft.startSlot);
    }

    private void updateOverlapBanner() {
        if (overlapBanner == null || overlapText == null) return;
        List<DiaryBlock> overlaps = DiaryStore.findOverlaps(act, draft);
        if (overlaps.isEmpty()) {
            overlapBanner.setVisibility(View.GONE);
        } else {
            overlapText.setText("Overlaps " + overlaps.get(0).formattedRange());
            overlapBanner.setVisibility(View.VISIBLE);
        }
    }

    private void performAutoSaveNow() {
        if (suppressedOnExit) return;
        handler.removeCallbacks(autoSaveRunnable);
        pullInputsIntoDraft();
        if (!hasPersistedOnce && isDraftEmpty()) {
            dirty = false;
            updateStatus("  •  Auto-save", theme.textMuted);
            return;
        }
        // Safe non-overlapping auto-save: never silently deletes another diary entry
        int requested = draft.spanSlots;
        List<DiaryBlock> overlaps = DiaryStore.findOverlaps(act, draft);
        if (!overlaps.isEmpty()) {
            draft.spanSlots = computeMaxNonOverlappingSpan();
            DiaryStore.upsert(act, draft, false);
            draft.spanSlots = requested;
            updateOverlapBanner();
            updateStatus("  •  Saved (overlap!)", theme.warning);
        } else {
            DiaryStore.upsert(act, draft, false);
            updateOverlapBanner();
            updateStatus("  •  Saved ✓", theme.success);
        }
        hasPersistedOnce = true;
        dirty = false;
    }

    /** Called by MainActivity.onPause() or dialog close to flush pending edits safely. */
    public void flushAutoSave() {
        if (suppressedOnExit) return;
        handler.removeCallbacks(autoSaveRunnable);
        pullInputsIntoDraft();
        if (!hasPersistedOnce && isDraftEmpty()) return;
        performAutoSaveNow();
    }

    private void confirmRevert() {
        if (initialSnapshotJson == null || initialSnapshotJson.isEmpty()) {
            toast("Nothing to revert");
            return;
        }
        new AlertDialog.Builder(act)
                .setTitle("Revert Changes?")
                .setMessage("Restore this diary block to how it looked when you opened it?")
                .setPositiveButton("Revert", (d, w) -> {
                    try {
                        suppressedOnExit = true;
                        handler.removeCallbacks(autoSaveRunnable);
                        DiaryBlock orig = DiaryBlock.fromJson(new org.json.JSONObject(initialSnapshotJson));
                        DiaryStore.upsert(act, orig, false);
                        dismissClean();
                        cb.onSaved(orig);
                        toast("Reverted to original");
                    } catch (Throwable e) {
                        suppressedOnExit = false;
                        toast("Could not revert");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmDiscardDraft() {
        new AlertDialog.Builder(act)
                .setTitle("Discard New Draft?")
                .setMessage("Remove this draft entry from your diary?")
                .setPositiveButton("Discard", (d, w) -> {
                    suppressedOnExit = true;
                    handler.removeCallbacks(autoSaveRunnable);
                    if (hasPersistedOnce) DiaryStore.deleteBlock(act, draft.dateKey, draft.id);
                    dismissClean();
                    toast("Draft discarded");
                })
                .setNegativeButton("Keep", null)
                .show();
    }

    private void updateStatus(final String label, final int color) {
        if (statusPill == null) return;
        statusPill.post(() -> {
            if (statusPill != null) {
                statusPill.setText(label);
                statusPill.setTextColor(color);
            }
        });
    }

    private void cleanupMedia() {
        handler.removeCallbacks(autoSaveRunnable);
        if (sr != null) { BilingualVoiceHelper.stopDictation(sr); sr = null; }
        if (isCloudRecording) { clipRecorder.stopAndDiscard(); isCloudRecording = false; }
    }

    private void dismissClean() {
        cleanupMedia();
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
    }

    private LinearLayout iconBtn(int iconRes, String label, int iconColor) {
        LinearLayout b = row();
        b.setGravity(Gravity.CENTER);
        b.setBackground(GlassViews.tintedPill(act, iconColor, 14, theme.isLight ? 24 : 38, 100));
        b.setPadding(dp(10), dp(10), dp(10), dp(10));
        ImageView iv = GlassViews.icon(act, iconRes, iconColor, 16);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(16), dp(16));
        ilp.rightMargin = dp(6);
        b.addView(iv, ilp);
        TextView tv = text(label, 12f, theme.textPrimary, true);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        b.addView(tv);
        GlassViews.attachPressScale(b);
        return b;
    }

    private TextView chip(String label, boolean sel, int accent) {
        TextView tv = text(label, 11.5f, sel ? theme.onAccent : theme.textSecondary, sel);
        tv.setBackground(sel ? GlassViews.accentPill(act, theme, 12) : GlassViews.inputSurface(act, theme, 12));
        tv.setPadding(dp(10), dp(7), dp(10), dp(7));
        GlassViews.attachPressScale(tv);
        return tv;
    }

    private EditText inputField(String hint, String value, int minLines) {
        EditText et = new EditText(act);
        et.setHint(hint);
        et.setText(value == null ? "" : value);
        et.setTextColor(theme.textPrimary);
        et.setHintTextColor(theme.textMuted);
        et.setTextSize(13.5f);
        et.setMinLines(minLines);
        et.setGravity(Gravity.TOP | Gravity.START);
        et.setBackground(GlassViews.inputSurface(act, theme, 14));
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        return et;
    }

    private TextView sectionLabel(String s) {
        TextView tv = text(s, 10f, theme.textMuted, true);
        tv.setLetterSpacing(0.08f);
        return tv;
    }

    private LinearLayout row() { LinearLayout l = new LinearLayout(act); l.setOrientation(LinearLayout.HORIZONTAL); return l; }
    private LinearLayout col() { LinearLayout l = new LinearLayout(act); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private TextView text(String s, float sp, int color, boolean bold) {
        TextView tv = new TextView(act);
        tv.setText(s);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        tv.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        return tv;
    }
    private void spacer(ViewGroup p, float hDp) { p.addView(new View(act), new LinearLayout.LayoutParams(1, dp(hDp))); }
    private LinearLayout.LayoutParams weightLp(float w, float l, float r) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
        lp.leftMargin = dp(l); lp.rightMargin = dp(r); return lp;
    }
    private int dp(float v) { return GlassViews.dp(act, v); }
    private void toast(String m) { Toast.makeText(act, m, Toast.LENGTH_SHORT).show(); }
    private static boolean empty(String s) { return s == null || s.trim().isEmpty(); }
}
