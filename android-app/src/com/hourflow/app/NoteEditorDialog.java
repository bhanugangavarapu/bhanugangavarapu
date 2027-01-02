package com.hourflow.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

public class NoteEditorDialog {
    public interface Callbacks {
        void onSaved(NoteItem item);
        void onDeleted(NoteItem item);
        void onRequestMicPermission(Runnable onGranted);
        boolean hasMicPermission();
    }

    private final Activity act;
    private final ThemePalette theme;
    private final NoteItem draft;
    private final boolean isExisting;
    private final boolean autoStartRecord;
    private final Callbacks cb;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final AudioHelper.VoiceRecorder recorder = new AudioHelper.VoiceRecorder();
    private final AudioHelper.VoicePlayer player = new AudioHelper.VoicePlayer();
    private SpeechRecognizer speechRecognizer;
    private AudioManager.OnAudioFocusChangeListener focusListener;

    private Dialog dialog;
    private ScrollView formScroll;
    private LinearLayout audioSection;
    private LinearLayout checklistSection;
    private LinearLayout taskSection;
    private TextView recTimerView;
    private View ampBar;
    private SeekBar seekBar;
    private TextView playTimeView;
    private ImageView playIconView;
    private EditText titleInputRef;
    private EditText bodyInputRef;
    private EditText projectInputRef;
    private EditText ownerInputRef;
    private EditText transcriptInput;
    private EditText originalTeluguInput;
    private LinearLayout originalTeluguWrap;
    private TextView statusPill;
    private String initialSnapshotJson = "";
    private boolean hasPersistedOnce = false;
    private boolean suppressedOnExit = false;
    private boolean dirty = false;
    private final Runnable autoSaveRunnable = this::performAutoSaveNow;
    private String activeDictLang = BilingualVoiceHelper.LANG_AUTO;
    private float playSpeed = 1.0f;
    private boolean userSeeking = false;

    private final Runnable recTick = new Runnable() {
        @Override
        public void run() {
            if (!recorder.isRecording()) return;
            int elapsed = recorder.elapsedMs();
            if (elapsed >= AudioHelper.MAX_DURATION_MS) {
                finishRecording(true);
                return;
            }
            if (recTimerView != null) {
                recTimerView.setText((recorder.isPaused() ? "Paused  " : "Recording  ")
                        + NoteItem.formatDuration(elapsed) + " / 5:00");
            }
            if (ampBar != null) {
                int amp = recorder.maxAmplitude();
                float frac = Math.min(1f, amp / 22000f);
                ViewGroup.LayoutParams lp = ampBar.getLayoutParams();
                int parentW = ((View) ampBar.getParent()).getWidth();
                int maxW = Math.max(dp(120), parentW - dp(8));
                lp.width = Math.max(dp(12), Math.round(maxW * Math.max(0.08f, frac)));
                ampBar.setLayoutParams(lp);
            }
            handler.postDelayed(this, 160L);
        }
    };

    private final Runnable playTick = new Runnable() {
        @Override
        public void run() {
            if (!player.isPlaying()) return;
            int pos = player.currentPositionMs();
            int dur = Math.max(1, player.durationMs());
            if (seekBar != null && !userSeeking) {
                seekBar.setMax(dur);
                seekBar.setProgress(pos);
            }
            if (playTimeView != null) {
                playTimeView.setText(NoteItem.formatDuration(pos) + " / " + NoteItem.formatDuration(dur));
            }
            handler.postDelayed(this, 180L);
        }
    };

    public NoteEditorDialog(Activity act, ThemePalette theme, NoteItem existing,
                            boolean autoStartRecord, Callbacks cb) {
        this.act = act;
        this.theme = theme;
        this.isExisting = existing != null;
        this.draft = existing != null ? cloneItem(existing) : new NoteItem();
        this.autoStartRecord = autoStartRecord;
        this.cb = cb;
    }

    private static NoteItem cloneItem(NoteItem src) {
        try { return NoteItem.fromJson(src.toJson()); }
        catch (Throwable ignored) { return src; }
    }

    public void show() {
        dialog = new Dialog(act);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        final LinearLayout outer = col();
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[] {
                        ThemePalette.withAlpha(theme.bgBase, 250),
                        ThemePalette.withAlpha(theme.glassStrong, 248)
                }
        );
        bg.setCornerRadius(dpf(26));
        bg.setStroke(Math.max(1, dp(1.2f)), theme.glassBorder);
        outer.setBackground(bg);
        outer.setPadding(dp(18), dp(16), dp(18), dp(16));

        hasPersistedOnce = isExisting;
        try { initialSnapshotJson = draft.toJson().toString(); } catch (Throwable ignored) { initialSnapshotJson = ""; }

        // Header bar with live Auto-Save status pill & crisp vector icons
        LinearLayout hdr = row();
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout hTitleCol = col();
        TextView hTitle = text(isExisting ? "Edit Note / Task" : "New Note / Task", 17.5f, theme.textPrimary, true);
        hTitle.setMaxLines(1);
        hTitle.setEllipsize(TextUtils.TruncateAt.END);
        hTitleCol.addView(hTitle);
        statusPill = text(isExisting ? "Saved ✓" : "Auto-save ready", 10.5f,
                isExisting ? theme.success : theme.textMuted, true);
        hTitleCol.addView(statusPill);
        hdr.addView(hTitleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final ImageView pinBtn = GlassViews.icon(act,
                draft.isPinned ? R.drawable.ic_pin_filled : R.drawable.ic_pin,
                draft.isPinned ? theme.warning : theme.textMuted, 22);
        pinBtn.setPadding(dp(8), dp(8), dp(8), dp(8));
        pinBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        pinBtn.setOnClickListener(v -> {
            draft.isPinned = !draft.isPinned;
            pinBtn.setImageResource(draft.isPinned ? R.drawable.ic_pin_filled : R.drawable.ic_pin);
            pinBtn.setColorFilter(draft.isPinned ? theme.warning : theme.textMuted);
            performAutoSaveNow();
        });
        GlassViews.attachPressScale(pinBtn);
        hdr.addView(pinBtn);

        ImageView closeBtn = GlassViews.icon(act, R.drawable.ic_close, theme.textSecondary, 22);
        closeBtn.setPadding(dp(9), dp(9), dp(9), dp(9));
        closeBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        closeBtn.setOnClickListener(v -> dismissClean());
        GlassViews.attachPressScale(closeBtn);
        hdr.addView(closeBtn);

        outer.addView(hdr);
        spacer(outer, 10);

        // Scrollable form body (dynamically resized when keyboard opens so nothing overlaps!)
        formScroll = new ScrollView(act);
        formScroll.setVerticalScrollBarEnabled(false);
        formScroll.setClipToPadding(false);
        LinearLayout body = col();

        final EditText titleInput = inputField("Title (optional)", draft.title, 1);
        titleInputRef = titleInput;
        titleInput.setTextSize(15.5f);
        titleInput.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        titleInput.setSingleLine(true);
        attachAutoSaveWatcher(titleInput);
        body.addView(titleInput);
        spacer(body, 8);

        final EditText bodyInput = inputField("Write note, meeting points, or action items…", draft.body, 3);
        bodyInputRef = bodyInput;
        attachAutoSaveWatcher(bodyInput);
        body.addView(bodyInput);
        spacer(body, 12);

        audioSection = col();
        audioSection.setBackground(GlassViews.tintedPill(act, theme.accent, 18, theme.isLight ? 24 : 26, 75));
        audioSection.setPadding(dp(12), dp(12), dp(12), dp(12));
        rebuildAudioSection();
        body.addView(audioSection);
        spacer(body, 12);

        body.addView(sectionLabel("TRANSCRIPT (ENGLISH • AUTO-TRANSLATES TELUGU)"));
        spacer(body, 5);
        transcriptInput = inputField("Speak in English or Telugu — saved in clean English…", draft.transcript, 2);
        attachAutoSaveWatcher(transcriptInput);
        body.addView(transcriptInput);
        spacer(body, 6);

        originalTeluguWrap = col();
        originalTeluguWrap.addView(sectionLabel("ORIGINAL TELUGU TRANSCRIPT"));
        spacer(originalTeluguWrap, 4);
        originalTeluguInput = inputField("Original Telugu text is kept here…", draft.originalTeluguText, 2);
        originalTeluguInput.setTextSize(12f);
        originalTeluguInput.setTextColor(theme.textSecondary);
        attachAutoSaveWatcher(originalTeluguInput);
        originalTeluguWrap.addView(originalTeluguInput);
        spacer(originalTeluguWrap, 6);
        originalTeluguWrap.setVisibility((draft.originalTeluguText != null && !draft.originalTeluguText.trim().isEmpty())
                ? View.VISIBLE : View.GONE);
        body.addView(originalTeluguWrap);

        activeDictLang = AppConfig.load(act).dictationLangDefault;
        final LinearLayout dictRow = row();
        dictRow.setGravity(Gravity.CENTER_VERTICAL);
        final String[] dLangs = new String[] {
                BilingualVoiceHelper.LANG_AUTO,
                BilingualVoiceHelper.LANG_TE,
                BilingualVoiceHelper.LANG_EN
        };
        for (final String lg : dLangs) {
            boolean sel = lg.equals(activeDictLang);
            TextView pill = text(BilingualVoiceHelper.langLabel(lg), 11f, sel ? theme.onAccent : theme.textSecondary, sel);
            pill.setBackground(sel ? GlassViews.accentPill(act, theme, 12) : GlassViews.inputSurface(act, theme, 12));
            pill.setPadding(dp(10), dp(8), dp(10), dp(8));
            pill.setOnClickListener(v -> {
                activeDictLang = lg;
                for (int i = 0; i < 3; i++) {
                    TextView p = (TextView) dictRow.getChildAt(i);
                    boolean s = dLangs[i].equals(activeDictLang);
                    p.setTextColor(s ? theme.onAccent : theme.textSecondary);
                    p.setBackground(s ? GlassViews.accentPill(act, theme, 12) : GlassViews.inputSurface(act, theme, 12));
                }
            });
            GlassViews.attachPressScale(pill);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            plp.rightMargin = dp(5);
            dictRow.addView(pill, plp);
        }

        final LinearLayout dictateBtn = iconBtn(R.drawable.ic_mic, "Dictate → EN", theme.accent, theme.textPrimary);
        dictateBtn.setOnClickListener(v -> {
            if (recorder.isRecording()) {
                toast("Stop audio recording before dictating transcript");
                return;
            }
            if (!cb.hasMicPermission()) {
                cb.onRequestMicPermission(() -> startDictation(dictateBtn));
            } else {
                startDictation(dictateBtn);
            }
        });
        dictRow.addView(dictateBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        body.addView(dictRow);
        spacer(body, 12);

        body.addView(sectionLabel("CHECKLIST / SUBTASKS"));
        spacer(body, 6);
        checklistSection = col();
        rebuildChecklist();
        body.addView(checklistSection);
        spacer(body, 12);

        body.addView(sectionLabel("TAG / CATEGORY"));
        spacer(body, 6);
        HorizontalScrollView chsv = new HorizontalScrollView(act);
        chsv.setHorizontalScrollBarEnabled(false);
        final LinearLayout catRow = row();
        final Runnable[] refreshCats = new Runnable[1];
        refreshCats[0] = () -> {
            catRow.removeAllViews();
            for (String c : NoteItem.CATEGORIES) {
                boolean sel = c.equals(draft.category);
                int cc = NoteItem.categoryColor(c);
                TextView p = text(c, 12f, sel ? theme.textPrimary : theme.textSecondary, sel);
                p.setMaxLines(1);
                p.setBackground(sel ? GlassViews.tintedPill(act, cc, 16, 86, 210)
                        : GlassViews.inputSurface(act, theme, 16));
                p.setPadding(dp(13), dp(8), dp(13), dp(8));
                p.setOnClickListener(v -> { draft.category = c; refreshCats[0].run(); });
                GlassViews.attachPressScale(p);
                catRow.addView(p, marginRight(7));
            }
        };
        refreshCats[0].run();
        chsv.addView(catRow);
        body.addView(chsv);
        spacer(body, 12);

        // Actionable Task switch
        final LinearLayout taskToggle = row();
        taskToggle.setGravity(Gravity.CENTER_VERTICAL);
        taskToggle.setBackground(GlassViews.tintedPill(act, theme.accent, 16, theme.isLight ? 24 : 32, 85));
        taskToggle.setPadding(dp(12), dp(11), dp(12), dp(11));
        LinearLayout tCol = col();
        tCol.addView(text("Actionable Task", 13.5f, theme.textPrimary, true));
        tCol.addView(text("Status, priority, due date & alarm", 11.5f, theme.textSecondary, false));
        taskToggle.addView(tCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView tPill = text(draft.isTask ? "ON" : "OFF", 11f,
                draft.isTask ? theme.onAccent : theme.textSecondary, true);
        tPill.setBackground(draft.isTask ? GlassViews.accentPill(act, theme, 14)
                : GlassViews.inputSurface(act, theme, 14));
        tPill.setPadding(dp(14), dp(6), dp(14), dp(6));
        taskToggle.addView(tPill);
        GlassViews.attachPressScale(taskToggle);
        body.addView(taskToggle);
        spacer(body, 8);

        taskSection = col();
        rebuildTaskSection();
        taskSection.setVisibility(draft.isTask ? View.VISIBLE : View.GONE);
        body.addView(taskSection);

        taskToggle.setOnClickListener(v -> {
            draft.isTask = !draft.isTask;
            tPill.setText(draft.isTask ? "ON" : "OFF");
            tPill.setTextColor(draft.isTask ? theme.onAccent : theme.textSecondary);
            tPill.setBackground(draft.isTask ? GlassViews.accentPill(act, theme, 14)
                    : GlassViews.inputSurface(act, theme, 14));
            taskSection.setVisibility(draft.isTask ? View.VISIBLE : View.GONE);
            performAutoSaveNow();
        });
        spacer(body, 10);

        LinearLayout metaRow = row();
        final EditText projectInput = inputField("Project / Meeting", draft.project, 1);
        projectInputRef = projectInput;
        projectInput.setSingleLine(true);
        attachAutoSaveWatcher(projectInput);
        final EditText ownerInput = inputField("Owner / Delegate", draft.delegateTo, 1);
        ownerInputRef = ownerInput;
        ownerInput.setSingleLine(true);
        attachAutoSaveWatcher(ownerInput);
        metaRow.addView(projectInput, weightLp(1f, 0, 4));
        metaRow.addView(ownerInput, weightLp(1f, 4, 0));
        body.addView(metaRow);
        spacer(body, 10);

        if (isExisting) {
            LinearLayout utilRow = row();
            LinearLayout shareB = iconBtn(R.drawable.ic_share, "Share", theme.accent, theme.textPrimary);
            shareB.setOnClickListener(v -> {
                pullInputsIntoDraft();
                showShareOptions();
            });
            utilRow.addView(shareB, weightLp(1f, 0, 3));

            TextView revB = miniBtn("Revert", theme.warning, this::confirmRevert);
            utilRow.addView(revB, weightLp(0.85f, 3, 3));

            TextView archB = miniBtn(draft.isArchived ? "Restore" : "Archive", theme.textSecondary, () -> {
                suppressedOnExit = true;
                handler.removeCallbacks(autoSaveRunnable);
                draft.isArchived = !draft.isArchived;
                NoteStore.upsert(act, draft);
                AlarmScheduler.scheduleTaskAlarm(act, draft);
                dismissClean();
                cb.onSaved(draft);
                toast(draft.isArchived ? "Archived" : "Restored");
            });
            utilRow.addView(archB, weightLp(0.85f, 3, 3));

            LinearLayout delB = iconBtn(R.drawable.ic_trash, "Trash", theme.danger, theme.textPrimary);
            delB.setOnClickListener(v -> {
                suppressedOnExit = true;
                handler.removeCallbacks(autoSaveRunnable);
                NoteStore.softDelete(act, draft.id);
                dismissClean();
                cb.onDeleted(draft);
            });
            utilRow.addView(delB, weightLp(0.95f, 3, 0));
            body.addView(utilRow);
        } else {
            TextView discB = miniBtn("Discard Draft", theme.danger, this::confirmDiscardDraft);
            body.addView(discB);
        }

        formScroll.addView(body);
        int initMaxH = Math.round(act.getResources().getDisplayMetrics().heightPixels * 0.62f);
        outer.addView(formScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, initMaxH));
        spacer(outer, 12);

        TextView doneBtn = text("Done", 14.5f, theme.onAccent, true);
        doneBtn.setGravity(Gravity.CENTER);
        doneBtn.setBackground(GlassViews.accentPill(act, theme, 22));
        doneBtn.setPadding(dp(18), dp(14), dp(18), dp(14));
        doneBtn.setOnClickListener(v -> {
            if (recorder.isRecording()) finishRecording(false);
            flushAutoSave();
            dismissClean();
        });
        GlassViews.attachPressScale(doneBtn);
        outer.addView(doneBtn);

        dialog.setContentView(outer);
        dialog.setOnDismissListener(d -> {
            if (!suppressedOnExit) {
                if (recorder.isRecording()) finishRecording(false);
                flushAutoSave();
            }
            cleanupMedia();
            if (hasPersistedOnce && !suppressedOnExit) {
                AlarmScheduler.scheduleTaskAlarm(act, draft);
                HourFlowWidgetProvider.updateAll(act);
                cb.onSaved(draft);
            }
        });

        // Dynamic keyboard height listener so dialog NEVER hides behind the keyboard
        outer.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            if (dialog == null || !dialog.isShowing() || formScroll == null) return;
            Rect r = new Rect();
            outer.getWindowVisibleDisplayFrame(r);
            int availH = r.height() - dp(156); // reserve header + Save button + breathing margin
            int maxAllowed = Math.round(act.getResources().getDisplayMetrics().heightPixels * 0.64f);
            int targetH = Math.max(dp(140), Math.min(maxAllowed, availH));
            ViewGroup.LayoutParams lp = formScroll.getLayoutParams();
            if (lp != null && Math.abs(lp.height - targetH) > dp(12)) {
                lp.height = targetH;
                formScroll.setLayoutParams(lp);
            }
        });

        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            int maxW = Math.min(Math.round(act.getResources().getDisplayMetrics().widthPixels * 0.94f), dp(520));
            w.setLayout(maxW, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        // Smooth scale-in dialog entrance
        outer.setAlpha(0f);
        outer.setScaleX(0.95f);
        outer.setScaleY(0.95f);
        dialog.show();
        outer.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(240L)
                .setInterpolator(new DecelerateInterpolator(1.6f)).start();

        if (autoStartRecord && !draft.hasAudio()) {
            handler.postDelayed(this::tryStartRecording, 220L);
        }
    }

    private void rebuildAudioSection() {
        audioSection.removeAllViews();
        audioSection.addView(sectionLabel("VOICE RECORDING (.M4A • MAX 5 MIN)"));
        spacer(audioSection, 8);

        if (recorder.isRecording()) {
            LinearLayout top = row();
            top.setGravity(Gravity.CENTER_VERTICAL);
            ImageView micDot = GlassViews.icon(act, R.drawable.ic_mic, theme.danger, 20);
            top.addView(micDot, marginRight(8));
            recTimerView = text((recorder.isPaused() ? "Paused  " : "Recording  ")
                    + NoteItem.formatDuration(recorder.elapsedMs()) + " / 5:00", 15f, theme.danger, true);
            top.addView(recTimerView);
            audioSection.addView(top);
            spacer(audioSection, 8);

            LinearLayout meterTrack = row();
            meterTrack.setBackground(GlassViews.tintedPill(act, theme.danger, 8, 28, 60));
            meterTrack.setPadding(dp(3), dp(3), dp(3), dp(3));
            ampBar = new View(act);
            GradientDrawable ab = new GradientDrawable();
            ab.setColor(theme.danger);
            ab.setCornerRadius(dpf(6));
            ampBar.setBackground(ab);
            meterTrack.addView(ampBar, new LinearLayout.LayoutParams(dp(24), dp(8)));
            audioSection.addView(meterTrack, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            spacer(audioSection, 10);

            LinearLayout rRow = row();
            rRow.addView(miniBtn(recorder.isPaused() ? "Resume" : "Pause", theme.warning, () -> {
                if (recorder.isPaused()) recorder.resume();
                else recorder.pause();
                rebuildAudioSection();
            }), weightLp(1f, 0, 4));
            rRow.addView(miniBtn("Save Clip", theme.success, () -> finishRecording(false)), weightLp(1f, 4, 4));
            rRow.addView(miniBtn("Discard", theme.danger, () -> {
                recorder.stopAndDiscard();
                abandonFocus();
                handler.removeCallbacks(recTick);
                rebuildAudioSection();
            }), weightLp(1f, 4, 0));
            audioSection.addView(rRow);
            handler.removeCallbacks(recTick);
            handler.post(recTick);
            return;
        }

        if (draft.hasAudio()) {
            final File f = NoteStore.resolveAudioFile(act, draft.audioPath);
            if (f == null || !f.exists()) {
                audioSection.addView(text("Audio file unavailable.", 12.5f, theme.warning, false));
                spacer(audioSection, 6);
                audioSection.addView(miniBtn("Remove Missing Clip", theme.danger, () -> {
                    draft.audioPath = "";
                    draft.audioDurationMs = 0;
                    draft.audioSizeBytes = 0L;
                    rebuildAudioSection();
                }));
                return;
            }

            LinearLayout pRow = row();
            pRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout playCircle = row();
            playCircle.setGravity(Gravity.CENTER);
            playCircle.setBackground(GlassViews.accentPill(act, theme, 22));
            playCircle.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(42)));
            playIconView = GlassViews.icon(act,
                    player.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play,
                    theme.onAccent, 18);
            playCircle.addView(playIconView);
            playCircle.setOnClickListener(v -> {
                boolean playing = player.toggle(f, () -> {
                    if (playIconView != null) playIconView.setImageResource(R.drawable.ic_play);
                    if (seekBar != null) seekBar.setProgress(0);
                    handler.removeCallbacks(playTick);
                }, () -> toast("Could not play audio clip"));
                playIconView.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
                if (playing) {
                    handler.removeCallbacks(playTick);
                    handler.post(playTick);
                } else {
                    handler.removeCallbacks(playTick);
                }
            });
            GlassViews.attachPressScale(playCircle);
            pRow.addView(playCircle, marginRight(10));

            LinearLayout mid = col();
            seekBar = new SeekBar(act);
            seekBar.setMax(Math.max(1000, draft.audioDurationMs));
            seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                    if (fromUser && player.getLoadedPath() != null) player.seekTo(progress);
                }
                @Override public void onStartTrackingTouch(SeekBar sb) { userSeeking = true; }
                @Override public void onStopTrackingTouch(SeekBar sb) { userSeeking = false; }
            });
            mid.addView(seekBar);
            playTimeView = text("0:00 / " + NoteItem.formatDuration(draft.audioDurationMs)
                    + "  •  " + Math.max(1, draft.audioSizeBytes / 1024) + " KB", 11f, theme.textSecondary, false);
            mid.addView(playTimeView);
            pRow.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            audioSection.addView(pRow);
            spacer(audioSection, 9);

            LinearLayout aRow = row();
            aRow.addView(miniBtn("Speed " + formatSpeed(playSpeed), theme.accent, () -> {
                playSpeed = (playSpeed < 1.2f) ? 1.5f : (playSpeed < 1.8f ? 2.0f : 1.0f);
                player.setSpeed(playSpeed);
                rebuildAudioSection();
            }), weightLp(1f, 0, 4));
            aRow.addView(miniBtn("Share .m4a", theme.accentSecondary, () -> shareAudio(f)), weightLp(1f, 4, 4));
            aRow.addView(miniBtn("Delete", theme.danger, () -> {
                player.release();
                handler.removeCallbacks(playTick);
                NoteStore.deleteAudioIfExists(act, draft.audioPath);
                draft.audioPath = "";
                draft.audioDurationMs = 0;
                draft.audioSizeBytes = 0L;
                rebuildAudioSection();
            }), weightLp(1f, 4, 0));
            audioSection.addView(aRow);
            spacer(audioSection, 7);
            final LinearLayout convBtn = iconBtn(R.drawable.ic_translate, "Convert Audio → English (EN/TE)", theme.accentSecondary, theme.textPrimary);
            convBtn.setOnClickListener(v -> {
                final TextView lbl = (TextView) convBtn.getChildAt(1);
                lbl.setText("Converting audio to English…");
                BilingualVoiceHelper.transcribeAudioFileAsync(act, AppConfig.load(act), f, res -> {
                    lbl.setText("Convert Audio → English (EN/TE)");
                    if (!res.ok) {
                        toast(res.errorMessage.isEmpty() ? "Conversion failed" : res.errorMessage);
                        return;
                    }
                    String cur = transcriptInput.getText().toString().trim();
                    String next = cur.isEmpty() ? res.englishText : cur + "\n" + res.englishText;
                    transcriptInput.setText(next);
                    draft.transcript = next;
                    if (!res.originalTeluguText.isEmpty() && originalTeluguInput != null) {
                        originalTeluguInput.setText(res.originalTeluguText);
                        draft.originalTeluguText = res.originalTeluguText;
                        if (originalTeluguWrap != null) originalTeluguWrap.setVisibility(View.VISIBLE);
                    }
                    draft.transcriptLang = res.sourceLang;
                    toast("Converted via " + res.engineUsed);
                });
            });
            audioSection.addView(convBtn);
            return;
        }

        LinearLayout recBtn = iconBtn(R.drawable.ic_mic, "Record Voice Note (up to 5 min)", theme.danger, theme.textPrimary);
        recBtn.setOnClickListener(v -> tryStartRecording());
        audioSection.addView(recBtn);
    }

    private void tryStartRecording() {
        if (speechRecognizer != null) stopDictation();
        if (!AudioHelper.hasEnoughSpace(act)) {
            toast("Not enough storage space (< 20 MB free)");
            return;
        }
        if (!cb.hasMicPermission()) {
            cb.onRequestMicPermission(this::startRecordingNow);
            return;
        }
        startRecordingNow();
    }

    private void startRecordingNow() {
        try {
            player.release();
            requestFocusForRecord();
            recorder.start(act, draft.id);
            rebuildAudioSection();
        } catch (Throwable e) {
            abandonFocus();
            toast("Could not start microphone: " + e.getMessage());
        }
    }

    private void finishRecording(boolean hitLimit) {
        handler.removeCallbacks(recTick);
        AudioHelper.SavedClip clip = recorder.stopAndSave();
        abandonFocus();
        if (clip != null) {
            if (draft.hasAudio()) NoteStore.deleteAudioIfExists(act, draft.audioPath);
            draft.audioPath = clip.relativePath;
            draft.audioDurationMs = clip.durationMs;
            draft.audioSizeBytes = clip.sizeBytes;
            if (hitLimit) toast("5 min limit reached — clip saved");
            performAutoSaveNow();
        }
        rebuildAudioSection();
    }

    private void requestFocusForRecord() {
        try {
            AudioManager am = AudioHelper.audioManager(act);
            if (am == null) return;
            focusListener = focusChange -> {
                if (focusChange == AudioManager.AUDIOFOCUS_LOSS
                        || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                    if (recorder.isRecording()) finishRecording(false);
                }
            };
            am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE);
        } catch (Throwable ignored) {}
    }

    private void abandonFocus() {
        try {
            AudioManager am = AudioHelper.audioManager(act);
            if (am != null && focusListener != null) am.abandonAudioFocus(focusListener);
        } catch (Throwable ignored) {}
    }

    private void startDictation(final LinearLayout btn) {
        stopDictation();
        final TextView label = (TextView) btn.getChildAt(1);
        final ImageView ic = (ImageView) btn.getChildAt(0);
        speechRecognizer = BilingualVoiceHelper.startLiveDictation(act, AppConfig.load(act), activeDictLang,
                status -> {
                    label.setText(status);
                    label.setTextColor(theme.danger);
                    ic.setColorFilter(theme.danger);
                },
                res -> {
                    speechRecognizer = null;
                    label.setText("Dictate → EN");
                    label.setTextColor(theme.textPrimary);
                    ic.setColorFilter(theme.accent);
                    if (!res.ok) {
                        toast(res.errorMessage.isEmpty() ? "Dictation unavailable — audio recording works offline" : res.errorMessage);
                        return;
                    }
                    String cur = transcriptInput.getText().toString().trim();
                    String next = cur.isEmpty() ? res.englishText : cur + " " + res.englishText;
                    transcriptInput.setText(next);
                    transcriptInput.setSelection(next.length());
                    draft.transcript = next;
                    if (!res.originalTeluguText.isEmpty() && originalTeluguInput != null) {
                        String curTe = originalTeluguInput.getText().toString().trim();
                        String nextTe = curTe.isEmpty() ? res.originalTeluguText : curTe + " " + res.originalTeluguText;
                        originalTeluguInput.setText(nextTe);
                        draft.originalTeluguText = nextTe;
                        if (originalTeluguWrap != null) originalTeluguWrap.setVisibility(View.VISIBLE);
                    }
                    draft.transcriptLang = res.sourceLang;
                    if (!res.errorMessage.isEmpty()) toast(res.errorMessage);
                });
    }

    private void stopDictation() {
        if (speechRecognizer != null) {
            BilingualVoiceHelper.stopDictation(speechRecognizer);
            speechRecognizer = null;
        }
    }

    private void rebuildChecklist() {
        checklistSection.removeAllViews();
        for (int i = 0; i < draft.checklist.size(); i++) {
            final NoteItem.ChecklistItem ci = draft.checklist.get(i);
            final int idx = i;
            LinearLayout r = row();
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setBackground(GlassViews.inputSurface(act, theme, 12));
            r.setPadding(dp(10), dp(8), dp(10), dp(8));

            ImageView box = GlassViews.icon(act,
                    ci.done ? R.drawable.ic_check_circle : R.drawable.ic_circle_empty,
                    ci.done ? theme.success : theme.textSecondary, 20);
            box.setOnClickListener(v -> { ci.done = !ci.done; rebuildChecklist(); });
            r.addView(box, marginRight(10));

            TextView txt = text(ci.text, 13f, ci.done ? theme.textMuted : theme.textPrimary, false);
            r.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            ImageView del = GlassViews.icon(act, R.drawable.ic_close, theme.danger, 18);
            del.setPadding(dp(6), dp(6), dp(2), dp(6));
            del.setLayoutParams(new LinearLayout.LayoutParams(dp(30), dp(30)));
            del.setOnClickListener(v -> { draft.checklist.remove(idx); rebuildChecklist(); });
            r.addView(del);

            checklistSection.addView(r);
            spacer(checklistSection, 6);
        }

        LinearLayout addRow = row();
        addRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText newItem = inputField("Add checklist item…", "", 1);
        newItem.setSingleLine(true);
        addRow.addView(newItem, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView addBtn = text("+ Add", 12.5f, theme.textPrimary, true);
        addBtn.setBackground(GlassViews.tintedPill(act, theme.accent, 14, 48, 125));
        addBtn.setPadding(dp(14), dp(11), dp(14), dp(11));
        addBtn.setOnClickListener(v -> {
            String t = newItem.getText().toString().trim();
            if (!t.isEmpty()) {
                draft.checklist.add(new NoteItem.ChecklistItem(null, t, false));
                rebuildChecklist();
            }
        });
        GlassViews.attachPressScale(addBtn);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.leftMargin = dp(8);
        addRow.addView(addBtn, alp);
        checklistSection.addView(addRow);
    }

    private void rebuildTaskSection() {
        taskSection.removeAllViews();

        taskSection.addView(sectionLabel("STATUS"));
        spacer(taskSection, 5);
        LinearLayout sRow = row();
        String[] statuses = new String[] {NoteItem.STATUS_TODO, NoteItem.STATUS_IN_PROGRESS, NoteItem.STATUS_DONE};
        for (int i = 0; i < statuses.length; i++) {
            final String st = statuses[i];
            boolean sel = st.equals(draft.status);
            TextView p = text(NoteItem.statusLabel(st), 11.5f, sel ? theme.onAccent : theme.textPrimary, true);
            p.setGravity(Gravity.CENTER);
            p.setMaxLines(1);
            p.setBackground(sel ? GlassViews.accentPill(act, theme, 14) : GlassViews.inputSurface(act, theme, 14));
            p.setPadding(dp(6), dp(9), dp(6), dp(9));
            p.setOnClickListener(v -> { draft.status = st; rebuildTaskSection(); });
            GlassViews.attachPressScale(p);
            sRow.addView(p, weightLp(1f, i == 0 ? 0 : 3, i == 2 ? 0 : 3));
        }
        taskSection.addView(sRow);
        spacer(taskSection, 9);

        taskSection.addView(sectionLabel("PRIORITY"));
        spacer(taskSection, 5);
        LinearLayout pRow = row();
        String[] prios = new String[] {NoteItem.PRIO_HIGH, NoteItem.PRIO_MEDIUM, NoteItem.PRIO_LOW};
        for (int i = 0; i < prios.length; i++) {
            final String pr = prios[i];
            boolean sel = pr.equals(draft.priority);
            int pc = NoteItem.priorityColor(pr);
            TextView p = text(NoteItem.priorityLabel(pr), 11.5f, sel ? theme.textPrimary : theme.textSecondary, sel);
            p.setGravity(Gravity.CENTER);
            p.setMaxLines(1);
            p.setBackground(sel ? GlassViews.tintedPill(act, pc, 14, 86, 210) : GlassViews.inputSurface(act, theme, 14));
            p.setPadding(dp(6), dp(9), dp(6), dp(9));
            p.setOnClickListener(v -> { draft.priority = pr; rebuildTaskSection(); });
            GlassViews.attachPressScale(p);
            pRow.addView(p, weightLp(1f, i == 0 ? 0 : 3, i == 2 ? 0 : 3));
        }
        taskSection.addView(pRow);
        spacer(taskSection, 9);

        LinearLayout dRow = row();
        dRow.addView(miniBtn(draft.dueAtMs > 0 ? "Due: " + NoteItem.formatShortDue(draft.dueAtMs) : "Set Due Date",
                theme.accent, () -> pickDateTime(ms -> {
                    draft.dueAtMs = ms;
                    if (draft.reminderAtMs == 0L && ms > System.currentTimeMillis()) draft.reminderAtMs = ms;
                    rebuildTaskSection();
                })), weightLp(1f, 0, 4));
        dRow.addView(miniBtn(draft.reminderAtMs > 0 ? "Alarm: " + NoteItem.formatShortDue(draft.reminderAtMs) : "Set Alarm",
                theme.warning, () -> pickDateTime(ms -> {
                    if (ms <= System.currentTimeMillis()) {
                        toast("Choose a future time for the alarm");
                        return;
                    }
                    draft.reminderAtMs = ms;
                    rebuildTaskSection();
                })), weightLp(1f, 4, 0));
        taskSection.addView(dRow);
        if (draft.dueAtMs > 0 || draft.reminderAtMs > 0) {
            spacer(taskSection, 6);
            taskSection.addView(miniBtn("Clear Due Date & Alarm", theme.textMuted, () -> {
                draft.dueAtMs = 0L;
                draft.reminderAtMs = 0L;
                rebuildTaskSection();
            }));
        }
    }

    private interface TimeCb { void onPicked(long ms); }

    private void pickDateTime(final TimeCb out) {
        final Calendar cal = Calendar.getInstance();
        cal.add(Calendar.HOUR_OF_DAY, 1);
        cal.set(Calendar.MINUTE, 0);
        new DatePickerDialog(act, (view, y, m, d) -> {
            cal.set(y, m, d);
            new TimePickerDialog(act, (tv, h, min) -> {
                cal.set(Calendar.HOUR_OF_DAY, h);
                cal.set(Calendar.MINUTE, min);
                cal.set(Calendar.SECOND, 0);
                out.onPicked(cal.getTimeInMillis());
            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), false).show();
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void showShareOptions() {
        String[] opts = draft.hasAudio()
                ? new String[] {"Share as Jira / Markdown Text", "Share Voice Recording (.m4a)"}
                : new String[] {"Share as Jira / Markdown Text"};
        new AlertDialog.Builder(act)
                .setTitle("Share Note / Task")
                .setItems(opts, (d, which) -> {
                    if (which == 0) {
                        Intent s = new Intent(Intent.ACTION_SEND);
                        s.setType("text/plain");
                        s.putExtra(Intent.EXTRA_SUBJECT, draft.displayTitle());
                        s.putExtra(Intent.EXTRA_TEXT, draft.toJiraMarkdown());
                        act.startActivity(Intent.createChooser(s, "Share Note"));
                    } else if (draft.hasAudio()) {
                        File f = NoteStore.resolveAudioFile(act, draft.audioPath);
                        if (f != null && f.exists()) shareAudio(f);
                    }
                }).show();
    }

    private void shareAudio(File f) {
        try {
            Uri uri = ExportProvider.uriForAudio(f.getName());
            Intent s = new Intent(Intent.ACTION_SEND);
            s.setType("audio/mp4");
            s.putExtra(Intent.EXTRA_STREAM, uri);
            s.putExtra(Intent.EXTRA_SUBJECT, draft.displayTitle());
            s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            act.startActivity(Intent.createChooser(s, "Share Voice Recording"));
        } catch (Throwable e) {
            toast("Unable to share audio clip");
        }
    }

    // ==================== AUTO-SAVE ENGINE (v5.1.0) ====================

    private void attachAutoSaveWatcher(EditText et) {
        if (et == null) return;
        et.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                if (suppressedOnExit) return;
                dirty = true;
                updateStatus("Saving…", theme.warning);
                handler.removeCallbacks(autoSaveRunnable);
                handler.postDelayed(autoSaveRunnable, 700L);
            }
        });
    }

    private void pullInputsIntoDraft() {
        if (titleInputRef != null) draft.title = titleInputRef.getText().toString().trim();
        if (bodyInputRef != null) draft.body = bodyInputRef.getText().toString().trim();
        if (transcriptInput != null) draft.transcript = transcriptInput.getText().toString().trim();
        if (originalTeluguInput != null) draft.originalTeluguText = originalTeluguInput.getText().toString().trim();
        if (projectInputRef != null) draft.project = projectInputRef.getText().toString().trim();
        if (ownerInputRef != null) draft.delegateTo = ownerInputRef.getText().toString().trim();
    }

    private boolean isDraftEmpty() {
        return (draft.title == null || draft.title.isEmpty())
                && (draft.body == null || draft.body.isEmpty())
                && (draft.transcript == null || draft.transcript.isEmpty())
                && (draft.originalTeluguText == null || draft.originalTeluguText.isEmpty())
                && !draft.hasAudio()
                && (draft.checklist == null || draft.checklist.isEmpty());
    }

    private void performAutoSaveNow() {
        if (suppressedOnExit) return;
        handler.removeCallbacks(autoSaveRunnable);
        pullInputsIntoDraft();
        // Empty-item guard: never create junk empty cards for untouched new notes
        if (!hasPersistedOnce && isDraftEmpty()) {
            dirty = false;
            updateStatus("Auto-save ready", theme.textMuted);
            return;
        }
        NoteStore.upsert(act, draft);
        hasPersistedOnce = true;
        dirty = false;
        updateStatus("Saved ✓", theme.success);
    }

    /** Called by MainActivity.onPause() or dialog close to synchronously flush any pending edits. */
    public void flushAutoSave() {
        if (suppressedOnExit) return;
        handler.removeCallbacks(autoSaveRunnable);
        if (recorder.isRecording()) finishRecording(false);
        pullInputsIntoDraft();
        if (!hasPersistedOnce && isDraftEmpty()) return;
        if (dirty || !hasPersistedOnce) {
            NoteStore.upsert(act, draft);
            hasPersistedOnce = true;
            dirty = false;
        } else {
            // Still ensure latest field edits are written on exit
            NoteStore.upsert(act, draft);
        }
        updateStatus("Saved ✓", theme.success);
    }

    private void confirmRevert() {
        if (initialSnapshotJson == null || initialSnapshotJson.isEmpty()) {
            toast("Nothing to revert");
            return;
        }
        new AlertDialog.Builder(act)
                .setTitle("Revert Changes?")
                .setMessage("Restore this note to how it looked when you opened it?")
                .setPositiveButton("Revert", (d, w) -> {
                    try {
                        suppressedOnExit = true;
                        handler.removeCallbacks(autoSaveRunnable);
                        NoteItem orig = NoteItem.fromJson(new org.json.JSONObject(initialSnapshotJson));
                        NoteStore.upsert(act, orig);
                        AlarmScheduler.scheduleTaskAlarm(act, orig);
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
                .setMessage("This will delete this draft and any audio recorded in it.")
                .setPositiveButton("Discard", (d, w) -> {
                    suppressedOnExit = true;
                    handler.removeCallbacks(autoSaveRunnable);
                    if (recorder.isRecording()) { recorder.stopAndDiscard(); abandonFocus(); }
                    if (draft.hasAudio()) NoteStore.deleteAudioIfExists(act, draft.audioPath);
                    if (hasPersistedOnce) NoteStore.softDelete(act, draft.id);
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
        handler.removeCallbacks(recTick);
        handler.removeCallbacks(playTick);
        handler.removeCallbacks(autoSaveRunnable);
        stopDictation();
        if (recorder.isRecording()) {
            // Save rather than discard if interrupted by call/dismiss
            AudioHelper.SavedClip clip = recorder.stopAndSave();
            abandonFocus();
            if (clip != null && !suppressedOnExit) {
                draft.audioPath = clip.relativePath;
                draft.audioDurationMs = clip.durationMs;
                draft.audioSizeBytes = clip.sizeBytes;
                NoteStore.upsert(act, draft);
                hasPersistedOnce = true;
            }
        }
        player.release();
    }

    private void dismissClean() {
        cleanupMedia();
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
    }

    private static String formatSpeed(float s) {
        return s == (int) s ? ((int) s) + "×" : s + "×";
    }

    private TextView sectionLabel(String s) {
        TextView tv = text(s, 10f, theme.textMuted, true);
        tv.setLetterSpacing(0.08f);
        return tv;
    }

    private EditText inputField(String hint, String val, int minLines) {
        EditText et = new EditText(act);
        et.setHint(hint);
        et.setText(val);
        et.setHintTextColor(theme.textMuted);
        et.setTextColor(theme.textPrimary);
        et.setTextSize(13.5f);
        et.setMinLines(minLines);
        et.setGravity(Gravity.TOP | Gravity.START);
        et.setBackground(GlassViews.inputSurface(act, theme, 14));
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        return et;
    }

    private LinearLayout iconBtn(int iconRes, String label, int accentColor, int textColor) {
        LinearLayout ll = row();
        ll.setGravity(Gravity.CENTER);
        ll.setBackground(GlassViews.tintedPill(act, accentColor, 14, 44, 125));
        ll.setPadding(dp(12), dp(10), dp(12), dp(10));
        ll.addView(GlassViews.icon(act, iconRes, accentColor, 17), marginRight(7));
        TextView tv = text(label, 12.5f, textColor, true);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        ll.addView(tv);
        GlassViews.attachPressScale(ll);
        return ll;
    }

    private TextView miniBtn(String label, int color, Runnable onClick) {
        TextView tv = text(label, 12f, theme.textPrimary, true);
        tv.setGravity(Gravity.CENTER);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setBackground(GlassViews.tintedPill(act, color, 14, 46, 125));
        tv.setPadding(dp(10), dp(10), dp(10), dp(10));
        tv.setOnClickListener(v -> onClick.run());
        GlassViews.attachPressScale(tv);
        return tv;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView tv = new TextView(act);
        tv.setText(s);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        tv.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        return tv;
    }

    private LinearLayout row() { LinearLayout l = new LinearLayout(act); l.setOrientation(LinearLayout.HORIZONTAL); return l; }
    private LinearLayout col() { LinearLayout l = new LinearLayout(act); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private void spacer(ViewGroup p, float h) { p.addView(new View(act), new LinearLayout.LayoutParams(1, dp(h))); }
    private LinearLayout.LayoutParams weightLp(float w, float l, float r) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
        lp.leftMargin = dp(l); lp.rightMargin = dp(r); return lp;
    }
    private LinearLayout.LayoutParams marginRight(float r) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(r); return lp;
    }
    private int dp(float v) { return GlassViews.dp(act, v); }
    private float dpf(float v) { return GlassViews.dpf(act, v); }
    private void toast(String m) { Toast.makeText(act, m, Toast.LENGTH_SHORT).show(); }
}
