package com.hourflow.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.graphics.Color;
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
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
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
    private LinearLayout audioSection;
    private LinearLayout checklistSection;
    private LinearLayout taskSection;
    private TextView recTimerView;
    private View ampBar;
    private SeekBar seekBar;
    private TextView playTimeView;
    private TextView playBtnView;
    private EditText transcriptInput;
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
                recTimerView.setText((recorder.isPaused() ? "⏸ " : "● ")
                        + NoteItem.formatDuration(elapsed) + " / 5:00");
            }
            if (ampBar != null) {
                int amp = recorder.maxAmplitude();
                float frac = Math.min(1f, amp / 22000f);
                ViewGroup.LayoutParams lp = ampBar.getLayoutParams();
                lp.width = Math.max(dp(12), Math.round(dp(180) * Math.max(0.08f, frac)));
                ampBar.setLayoutParams(lp);
            }
            handler.postDelayed(this, 180L);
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
            handler.postDelayed(this, 200L);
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
        try {
            return NoteItem.fromJson(src.toJson());
        } catch (Throwable ignored) {
            return src;
        }
    }

    public void show() {
        dialog = new Dialog(act);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout outer = col();
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[] {
                        ThemePalette.withAlpha(theme.bgBase, 248),
                        ThemePalette.withAlpha(theme.orb2, theme.isLight ? 238 : 225)
                }
        );
        bg.setCornerRadius(dpf(26));
        bg.setStroke(Math.max(1, dp(1.2f)), theme.glassBorder);
        outer.setBackground(bg);
        outer.setPadding(dp(18), dp(16), dp(18), dp(16));

        // Header bar
        LinearLayout hdr = row();
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.addView(text(isExisting ? "Edit Note / Task" : "New Note / Task", 19f, theme.textPrimary, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView pinBtn = text(draft.isPinned ? "★" : "☆", 19f,
                draft.isPinned ? theme.warning : theme.textMuted, true);
        pinBtn.setPadding(dp(10), dp(4), dp(10), dp(4));
        pinBtn.setOnClickListener(v -> {
            draft.isPinned = !draft.isPinned;
            pinBtn.setText(draft.isPinned ? "★" : "☆");
            pinBtn.setTextColor(draft.isPinned ? theme.warning : theme.textMuted);
        });
        hdr.addView(pinBtn);

        TextView closeX = text("✕", 18f, theme.textSecondary, true);
        closeX.setPadding(dp(10), dp(4), dp(2), dp(4));
        closeX.setOnClickListener(v -> dismissClean());
        hdr.addView(closeX);
        outer.addView(hdr);
        spacer(outer, 10);

        // Scrollable form body
        ScrollView sv = new ScrollView(act);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout body = col();

        // Title
        final EditText titleInput = inputField("Title (optional)", draft.title, 1);
        titleInput.setTextSize(15.5f);
        titleInput.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        body.addView(titleInput);
        spacer(body, 8);

        // Note body
        final EditText bodyInput = inputField("Write note, meeting points, or action items…", draft.body, 3);
        body.addView(bodyInput);
        spacer(body, 12);

        // AUDIO RECORD / PLAYER SECTION
        audioSection = col();
        audioSection.setBackground(GlassViews.tintedPill(act, theme.textPrimary, 16, theme.isLight ? 16 : 22, 42));
        audioSection.setPadding(dp(12), dp(11), dp(12), dp(11));
        rebuildAudioSection();
        body.addView(audioSection);
        spacer(body, 10);

        // TRANSCRIPT SECTION (editable STT, separate from MediaRecorder to avoid mic contention!)
        body.addView(text("TRANSCRIPT / DICTATION (EDITABLE)", 9.5f, theme.textMuted, true));
        spacer(body, 5);
        transcriptInput = inputField("Tap 'Dictate' to capture speech-to-text, or edit here…", draft.transcript, 2);
        body.addView(transcriptInput);
        spacer(body, 6);
        final TextView dictateBtn = text("🎙 Dictate Transcript (Speech-to-Text)", 12f, theme.accent, true);
        dictateBtn.setGravity(Gravity.CENTER);
        dictateBtn.setBackground(GlassViews.tintedPill(act, theme.accent, 14, 34, 95));
        dictateBtn.setPadding(dp(12), dp(9), dp(12), dp(9));
        dictateBtn.setOnClickListener(v -> {
            if (recorder.isRecording()) {
                toast("Stop voice recording first before dictating transcript");
                return;
            }
            if (!cb.hasMicPermission()) {
                cb.onRequestMicPermission(() -> startDictation(dictateBtn));
            } else {
                startDictation(dictateBtn);
            }
        });
        body.addView(dictateBtn);
        spacer(body, 12);

        // CHECKLIST / SUBTASKS SECTION
        body.addView(text("CHECKLIST / SUBTASKS", 9.5f, theme.textMuted, true));
        spacer(body, 6);
        checklistSection = col();
        rebuildChecklist();
        body.addView(checklistSection);
        spacer(body, 12);

        // CATEGORY TAGS
        body.addView(text("TAG / CATEGORY", 9.5f, theme.textMuted, true));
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
                TextView p = text(c, 11.5f, sel ? theme.textPrimary : theme.textSecondary, sel);
                p.setBackground(sel ? GlassViews.tintedPill(act, cc, 16, 75, 190)
                        : GlassViews.tintedPill(act, theme.textPrimary, 16, 18, 36));
                p.setPadding(dp(12), dp(7), dp(12), dp(7));
                p.setOnClickListener(v -> {
                    draft.category = c;
                    refreshCats[0].run();
                });
                catRow.addView(p, marginRight(6));
            }
        };
        refreshCats[0].run();
        chsv.addView(catRow);
        body.addView(chsv);
        spacer(body, 12);

        // MAKE ACTIONABLE TASK TOGGLE
        final LinearLayout taskToggle = row();
        taskToggle.setGravity(Gravity.CENTER_VERTICAL);
        taskToggle.setBackground(GlassViews.tintedPill(act, theme.accent, 16, 30, 80));
        taskToggle.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout tCol = col();
        tCol.addView(text("Actionable Task", 13.5f, theme.textPrimary, true));
        tCol.addView(text("Enable status, priority, due date & follow-up alarm", 11f, theme.textSecondary, false));
        taskToggle.addView(tCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView tPill = text(draft.isTask ? "ON" : "OFF", 11f,
                draft.isTask ? theme.onAccent : theme.textSecondary, true);
        tPill.setBackground(draft.isTask ? GlassViews.accentPill(act, theme, 14)
                : GlassViews.tintedPill(act, theme.textPrimary, 14, 18, 42));
        tPill.setPadding(dp(13), dp(5), dp(13), dp(5));
        taskToggle.addView(tPill);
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
                    : GlassViews.tintedPill(act, theme.textPrimary, 14, 18, 42));
            taskSection.setVisibility(draft.isTask ? View.VISIBLE : View.GONE);
        });
        spacer(body, 10);

        // Project & Delegate fields
        LinearLayout metaRow = row();
        final EditText projectInput = inputField("Project / Meeting", draft.project, 1);
        final EditText ownerInput = inputField("Owner / Delegate", draft.delegateTo, 1);
        metaRow.addView(projectInput, weightLp(1f, 0, 4));
        metaRow.addView(ownerInput, weightLp(1f, 4, 0));
        body.addView(metaRow);
        spacer(body, 10);

        // Secondary actions for existing notes (Share / Archive / Trash)
        if (isExisting) {
            LinearLayout utilRow = row();
            utilRow.addView(miniBtn("Share", theme.accent, () -> {
                draft.title = titleInput.getText().toString().trim();
                draft.body = bodyInput.getText().toString().trim();
                draft.transcript = transcriptInput.getText().toString().trim();
                draft.project = projectInput.getText().toString().trim();
                draft.delegateTo = ownerInput.getText().toString().trim();
                showShareOptions();
            }), weightLp(1f, 0, 4));
            utilRow.addView(miniBtn(draft.isArchived ? "Unarchive" : "Archive", theme.textSecondary, () -> {
                draft.isArchived = !draft.isArchived;
                NoteStore.upsert(act, draft);
                AlarmScheduler.scheduleTaskAlarm(act, draft);
                dismissClean();
                cb.onSaved(draft);
                toast(draft.isArchived ? "Archived" : "Restored to active");
            }), weightLp(1f, 4, 4));
            utilRow.addView(miniBtn("Trash", theme.danger, () -> {
                NoteStore.softDelete(act, draft.id);
                dismissClean();
                cb.onDeleted(draft);
            }), weightLp(1f, 4, 0));
            body.addView(utilRow);
        }

        sv.addView(body);
        int maxH = Math.round(act.getResources().getDisplayMetrics().heightPixels * 0.68f);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, maxH);
        outer.addView(sv, svLp);
        spacer(outer, 12);

        // Save button
        TextView saveBtn = text(isExisting ? "Save Changes" : "Save Note / Task", 14.5f, theme.onAccent, true);
        saveBtn.setGravity(Gravity.CENTER);
        saveBtn.setBackground(GlassViews.accentPill(act, theme, 22));
        saveBtn.setPadding(dp(18), dp(13), dp(18), dp(13));
        saveBtn.setOnClickListener(v -> {
            if (recorder.isRecording()) {
                finishRecording(false);
            }
            draft.title = titleInput.getText().toString().trim();
            draft.body = bodyInput.getText().toString().trim();
            draft.transcript = transcriptInput.getText().toString().trim();
            draft.project = projectInput.getText().toString().trim();
            draft.delegateTo = ownerInput.getText().toString().trim();

            if (draft.title.isEmpty() && draft.body.isEmpty() && draft.transcript.isEmpty()
                    && !draft.hasAudio() && draft.checklist.isEmpty()) {
                toast("Add text, a checklist item, or a voice clip first");
                return;
            }

            NoteStore.upsert(act, draft);
            AlarmScheduler.scheduleTaskAlarm(act, draft);
            HourFlowWidgetProvider.updateAll(act);
            dismissClean();
            cb.onSaved(draft);
            toast(draft.isTask ? "Task saved" : "Note saved");
        });
        outer.addView(saveBtn);

        dialog.setContentView(outer);
        dialog.setOnDismissListener(d -> cleanupMedia());
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (act.getResources().getDisplayMetrics().widthPixels * 0.94f),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dialog.show();

        if (autoStartRecord && !draft.hasAudio()) {
            handler.postDelayed(this::tryStartRecording, 180L);
        }
    }

    private void rebuildAudioSection() {
        audioSection.removeAllViews();
        audioSection.addView(text("VOICE RECORDING (.M4A • MAX 5 MIN)", 9.5f, theme.textMuted, true));
        spacer(audioSection, 6);

        if (recorder.isRecording()) {
            recTimerView = text((recorder.isPaused() ? "⏸ " : "● ")
                    + NoteItem.formatDuration(recorder.elapsedMs()) + " / 5:00", 16f, theme.danger, true);
            audioSection.addView(recTimerView);
            spacer(audioSection, 6);

            LinearLayout meterTrack = row();
            meterTrack.setBackground(GlassViews.tintedPill(act, theme.danger, 8, 25, 50));
            meterTrack.setPadding(dp(3), dp(3), dp(3), dp(3));
            ampBar = new View(act);
            GradientDrawable ab = new GradientDrawable();
            ab.setColor(theme.danger);
            ab.setCornerRadius(dpf(6));
            ampBar.setBackground(ab);
            meterTrack.addView(ampBar, new LinearLayout.LayoutParams(dp(24), dp(8)));
            audioSection.addView(meterTrack, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            spacer(audioSection, 8);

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
            playBtnView = text(player.isPlaying() ? "⏸" : "▶", 15f, theme.onAccent, true);
            playBtnView.setGravity(Gravity.CENTER);
            playBtnView.setBackground(GlassViews.accentPill(act, theme, 20));
            playBtnView.setLayoutParams(new LinearLayout.LayoutParams(dp(38), dp(38)));
            playBtnView.setOnClickListener(v -> {
                boolean playing = player.toggle(f, () -> {
                    if (playBtnView != null) playBtnView.setText("▶");
                    if (seekBar != null) seekBar.setProgress(0);
                    handler.removeCallbacks(playTick);
                }, () -> toast("Could not play audio clip"));
                playBtnView.setText(playing ? "⏸" : "▶");
                if (playing) {
                    handler.removeCallbacks(playTick);
                    handler.post(playTick);
                } else {
                    handler.removeCallbacks(playTick);
                }
            });
            pRow.addView(playBtnView, marginRight(10));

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
                    + "  •  " + Math.max(1, draft.audioSizeBytes / 1024) + " KB", 10.5f, theme.textSecondary, false);
            mid.addView(playTimeView);
            pRow.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            audioSection.addView(pRow);
            spacer(audioSection, 8);

            LinearLayout aRow = row();
            final TextView spdBtn = miniBtn("Speed " + formatSpeed(playSpeed), theme.accent, () -> {
                playSpeed = (playSpeed < 1.2f) ? 1.5f : (playSpeed < 1.8f ? 2.0f : 1.0f);
                player.setSpeed(playSpeed);
                rebuildAudioSection();
            });
            aRow.addView(spdBtn, weightLp(1f, 0, 4));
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
            return;
        }

        TextView recBtn = miniBtn("● Record Voice Note (up to 5 min)", theme.danger, this::tryStartRecording);
        audioSection.addView(recBtn);
    }

    private void tryStartRecording() {
        if (speechRecognizer != null) {
            stopDictation();
        }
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
            if (am != null && focusListener != null) {
                am.abandonAudioFocus(focusListener);
            }
        } catch (Throwable ignored) {}
    }

    private void startDictation(final TextView btn) {
        stopDictation();
        if (!SpeechRecognizer.isRecognitionAvailable(act)) {
            toast("Speech-to-text unavailable offline on this device. Use Record Voice instead.");
            return;
        }
        try {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(act);
            speechRecognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) {
                    btn.setText("● Listening… speak now");
                    btn.setTextColor(theme.danger);
                }
                @Override public void onBeginningOfSpeech() {}
                @Override public void onRmsChanged(float rmsdB) {}
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() { btn.setText("Processing…"); }
                @Override public void onError(int error) {
                    btn.setText("🎙 Dictate Transcript (Speech-to-Text)");
                    btn.setTextColor(theme.accent);
                    toast("Dictation unavailable — audio recording works offline");
                }
                @Override public void onResults(Bundle results) {
                    ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (matches != null && !matches.isEmpty()) {
                        String cur = transcriptInput.getText().toString().trim();
                        String spoken = matches.get(0);
                        String next = cur.isEmpty() ? spoken : cur + " " + spoken;
                        transcriptInput.setText(next);
                        transcriptInput.setSelection(next.length());
                        draft.transcript = next;
                    }
                    btn.setText("🎙 Dictate Transcript (Speech-to-Text)");
                    btn.setTextColor(theme.accent);
                }
                @Override public void onPartialResults(Bundle partialResults) {}
                @Override public void onEvent(int eventType, Bundle params) {}
            });
            Intent ri = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            ri.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            ri.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
            ri.putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your note transcript");
            speechRecognizer.startListening(ri);
        } catch (Throwable e) {
            toast("Unable to start speech-to-text");
        }
    }

    private void stopDictation() {
        if (speechRecognizer != null) {
            try { speechRecognizer.stopListening(); speechRecognizer.cancel(); speechRecognizer.destroy(); }
            catch (Throwable ignored) {}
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
            r.setBackground(GlassViews.tintedPill(act, theme.textPrimary, 12, theme.isLight ? 14 : 18, 30));
            r.setPadding(dp(10), dp(7), dp(10), dp(7));
            TextView box = text(ci.done ? "☑  " : "☐  ", 15f, ci.done ? theme.success : theme.textSecondary, true);
            box.setOnClickListener(v -> { ci.done = !ci.done; rebuildChecklist(); });
            r.addView(box);
            TextView txt = text(ci.text, 12.5f, ci.done ? theme.textMuted : theme.textPrimary, false);
            r.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView del = text("✕", 13f, theme.danger, true);
            del.setPadding(dp(8), dp(2), dp(2), dp(2));
            del.setOnClickListener(v -> { draft.checklist.remove(idx); rebuildChecklist(); });
            r.addView(del);
            checklistSection.addView(r);
            spacer(checklistSection, 5);
        }

        LinearLayout addRow = row();
        addRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText newItem = inputField("Add checklist item…", "", 1);
        addRow.addView(newItem, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView addBtn = text("+ Add", 12f, theme.accent, true);
        addBtn.setBackground(GlassViews.tintedPill(act, theme.accent, 14, 38, 105));
        addBtn.setPadding(dp(12), dp(10), dp(12), dp(10));
        addBtn.setOnClickListener(v -> {
            String t = newItem.getText().toString().trim();
            if (!t.isEmpty()) {
                draft.checklist.add(new NoteItem.ChecklistItem(null, t, false));
                rebuildChecklist();
            }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.leftMargin = dp(6);
        addRow.addView(addBtn, alp);
        checklistSection.addView(addRow);
    }

    private void rebuildTaskSection() {
        taskSection.removeAllViews();

        // Status
        taskSection.addView(text("STATUS", 9.5f, theme.textMuted, true));
        spacer(taskSection, 5);
        LinearLayout sRow = row();
        String[] statuses = new String[] {NoteItem.STATUS_TODO, NoteItem.STATUS_IN_PROGRESS, NoteItem.STATUS_DONE};
        for (int i = 0; i < statuses.length; i++) {
            final String st = statuses[i];
            boolean sel = st.equals(draft.status);
            TextView p = text(NoteItem.statusLabel(st), 11.5f, sel ? theme.onAccent : theme.textPrimary, true);
            p.setGravity(Gravity.CENTER);
            p.setBackground(sel ? GlassViews.accentPill(act, theme, 14)
                    : GlassViews.tintedPill(act, theme.textPrimary, 14, 18, 36));
            p.setPadding(dp(6), dp(8), dp(6), dp(8));
            p.setOnClickListener(v -> { draft.status = st; rebuildTaskSection(); });
            sRow.addView(p, weightLp(1f, i == 0 ? 0 : 3, i == 2 ? 0 : 3));
        }
        taskSection.addView(sRow);
        spacer(taskSection, 9);

        // Priority
        taskSection.addView(text("PRIORITY", 9.5f, theme.textMuted, true));
        spacer(taskSection, 5);
        LinearLayout pRow = row();
        String[] prios = new String[] {NoteItem.PRIO_HIGH, NoteItem.PRIO_MEDIUM, NoteItem.PRIO_LOW};
        for (int i = 0; i < prios.length; i++) {
            final String pr = prios[i];
            boolean sel = pr.equals(draft.priority);
            int pc = NoteItem.priorityColor(pr);
            TextView p = text(NoteItem.priorityLabel(pr), 11.5f, sel ? theme.textPrimary : theme.textSecondary, sel);
            p.setGravity(Gravity.CENTER);
            p.setBackground(sel ? GlassViews.tintedPill(act, pc, 14, 80, 200)
                    : GlassViews.tintedPill(act, theme.textPrimary, 14, 18, 36));
            p.setPadding(dp(6), dp(8), dp(6), dp(8));
            p.setOnClickListener(v -> { draft.priority = pr; rebuildTaskSection(); });
            pRow.addView(p, weightLp(1f, i == 0 ? 0 : 3, i == 2 ? 0 : 3));
        }
        taskSection.addView(pRow);
        spacer(taskSection, 9);

        // Due Date + Follow-Up Alarm
        LinearLayout dRow = row();
        dRow.addView(miniBtn(draft.dueAtMs > 0 ? "Due: " + NoteItem.formatShortDue(draft.dueAtMs) : "Set Due Date",
                theme.accent, () -> pickDateTime(ms -> {
                    draft.dueAtMs = ms;
                    if (draft.reminderAtMs == 0L && ms > System.currentTimeMillis()) {
                        draft.reminderAtMs = ms;
                    }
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
            spacer(taskSection, 5);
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

    private void cleanupMedia() {
        handler.removeCallbacks(recTick);
        handler.removeCallbacks(playTick);
        stopDictation();
        if (recorder.isRecording()) {
            recorder.stopAndDiscard();
            abandonFocus();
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

    private EditText inputField(String hint, String val, int minLines) {
        EditText et = new EditText(act);
        et.setHint(hint);
        et.setText(val);
        et.setHintTextColor(theme.textMuted);
        et.setTextColor(theme.textPrimary);
        et.setTextSize(13.5f);
        et.setMinLines(minLines);
        et.setGravity(Gravity.TOP | Gravity.START);
        et.setBackground(GlassViews.tintedPill(act, theme.textPrimary, 14, theme.isLight ? 165 : 22, 46));
        et.setPadding(dp(12), dp(9), dp(12), dp(9));
        return et;
    }

    private TextView miniBtn(String label, int color, Runnable onClick) {
        TextView tv = text(label, 12f, theme.textPrimary, true);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(GlassViews.tintedPill(act, color, 14, 48, 130));
        tv.setPadding(dp(10), dp(9), dp(10), dp(9));
        tv.setOnClickListener(v -> onClick.run());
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
