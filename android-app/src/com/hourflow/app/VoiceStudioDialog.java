package com.hourflow.app;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

/**
 * Liquid Glass Personal Voice Studio (Proposal 4):
 * Record or import your own real human voice clips for:
 *   - A shared Default Reminder Clip (played before the natural spoken time)
 *   - A guided Hourly Clock Pack (one clip per active hour, e.g. 9 AM .. 9 PM)
 */
public class VoiceStudioDialog {
    public interface Callbacks {
        void onUpdated();
        boolean hasMicPermission();
        void onRequestMicPermission(Runnable onGranted);
        void onRequestImportAudio(String slot, Runnable onImported);
    }

    private static final int MAX_CLIP_MS = 30_000; // 30 sec per personal clip

    private final Activity act;
    private final AppConfig cfg;
    private final ThemePalette theme;
    private final Callbacks cb;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Dialog dialog;
    private LinearLayout listContainer;
    private TextView progressLabel;
    private View progressFill;

    private MediaRecorder recorder;
    private String recordingSlot;
    private File recordingFile;
    private long recStartMs = 0L;

    private final Runnable recTick = new Runnable() {
        @Override
        public void run() {
            if (recorder == null || recordingSlot == null) return;
            long elapsed = System.currentTimeMillis() - recStartMs;
            if (elapsed >= MAX_CLIP_MS) {
                stopAndSaveRecording(true);
                return;
            }
            rebuild();
            handler.postDelayed(this, 1000L);
        }
    };

    public VoiceStudioDialog(Activity act, AppConfig cfg, ThemePalette theme, Callbacks cb) {
        this.act = act;
        this.cfg = cfg;
        this.theme = theme;
        this.cb = cb;
    }

    public void show() {
        dialog = new Dialog(act);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout outer = col();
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

        // Header
        LinearLayout hdr = row();
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titleCol = col();
        titleCol.addView(text("Personal Voice Studio", 19f, theme.textPrimary, true));
        titleCol.addView(text("Record your real voice or import clips (max 30s each)", 11.5f, theme.textSecondary, false));
        hdr.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView closeBtn = GlassViews.icon(act, R.drawable.ic_close, theme.textSecondary, 22);
        closeBtn.setPadding(dp(9), dp(9), dp(9), dp(9));
        closeBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        closeBtn.setOnClickListener(v -> dismissClean());
        GlassViews.attachPressScale(closeBtn);
        hdr.addView(closeBtn);
        outer.addView(hdr);
        spacer(outer, 10);

        // Progress bar for hourly clock pack
        progressLabel = text("", 11.5f, theme.accent, true);
        outer.addView(progressLabel);
        spacer(outer, 5);
        LinearLayout pTrack = row();
        pTrack.setBackground(GlassViews.inputSurface(act, theme, 8));
        pTrack.setPadding(dp(2), dp(2), dp(2), dp(2));
        progressFill = new View(act);
        progressFill.setBackground(GlassViews.accentPill(act, theme, 6));
        pTrack.addView(progressFill, new LinearLayout.LayoutParams(dp(12), dp(7)));
        outer.addView(pTrack, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        spacer(outer, 12);

        ScrollView sv = new ScrollView(act);
        sv.setVerticalScrollBarEnabled(false);
        listContainer = col();
        sv.addView(listContainer);
        int maxH = Math.round(act.getResources().getDisplayMetrics().heightPixels * 0.62f);
        outer.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxH));
        spacer(outer, 12);

        TextView doneBtn = text("Done", 14f, theme.onAccent, true);
        doneBtn.setGravity(Gravity.CENTER);
        doneBtn.setBackground(GlassViews.accentPill(act, theme, 20));
        doneBtn.setPadding(dp(16), dp(12), dp(16), dp(12));
        doneBtn.setOnClickListener(v -> dismissClean());
        GlassViews.attachPressScale(doneBtn);
        outer.addView(doneBtn);

        dialog.setContentView(outer);
        dialog.setOnDismissListener(d -> {
            discardRecording();
            cb.onUpdated();
        });
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int maxW = Math.min(Math.round(act.getResources().getDisplayMetrics().widthPixels * 0.94f), dp(520));
            w.setLayout(maxW, ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        rebuild();

        outer.setAlpha(0f);
        outer.setScaleX(0.95f);
        outer.setScaleY(0.95f);
        dialog.show();
        outer.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(240L)
                .setInterpolator(new DecelerateInterpolator(1.6f)).start();
    }

    private void rebuild() {
        if (listContainer == null) return;
        listContainer.removeAllViews();

        int recHrs = VoiceStudioStore.countRecordedInWindow(act, cfg);
        int totalHrs = VoiceStudioStore.totalWindowHours(cfg);
        boolean hasPhrase = VoiceStudioStore.hasPhrase(act);
        if (progressLabel != null) {
            progressLabel.setText("Clock Pack: " + recHrs + " / " + totalHrs + " hours recorded"
                    + (hasPhrase ? "  •  Default clip ready" : ""));
        }
        if (progressFill != null) {
            final float frac = Math.max(0.03f, recHrs / (float) totalHrs);
            progressFill.post(() -> {
                View parent = (View) progressFill.getParent();
                int fullW = Math.max(dp(40), parent.getWidth() - dp(4));
                ViewGroup.LayoutParams lp = progressFill.getLayoutParams();
                lp.width = Math.round(fullW * frac);
                progressFill.setLayoutParams(lp);
            });
        }

        // Default shared clip card
        listContainer.addView(sectionLabel("DEFAULT REMINDER CLIP (FOR 'MY CLIP + TIME')"));
        spacer(listContainer, 6);
        listContainer.addView(slotCard(
                VoiceStudioStore.PHRASE_SLOT,
                "Default Personal Clip",
                "e.g. \"Hey, take a quick breath and drink some water.\"",
                true
        ));
        spacer(listContainer, 14);

        // Guided Hourly Clock Pack
        listContainer.addView(sectionLabel("HOURLY CLOCK PACK (" + VoiceStudioStore.formatHour(cfg.startHour)
                + " – " + VoiceStudioStore.formatHour(cfg.endHour) + ")"));
        spacer(listContainer, 6);
        int start = Math.max(0, Math.min(23, cfg.startHour));
        int end = Math.max(start, Math.min(23, cfg.endHour));
        for (int h = start; h <= end; h++) {
            listContainer.addView(slotCard(
                    VoiceStudioStore.hourSlot(h),
                    VoiceStudioStore.formatHour(h),
                    VoiceStudioStore.suggestedPrompt(h),
                    false
            ));
            spacer(listContainer, 8);
        }
    }

    private LinearLayout slotCard(final String slot, String title, String prompt, boolean featured) {
        boolean isRecThis = slot.equals(recordingSlot);
        boolean hasClip = VoiceStudioStore.hasSlot(act, slot);

        LinearLayout card = col();
        card.setBackground(featured
                ? GlassViews.tintedPill(act, theme.accent, 18, theme.isLight ? 30 : 38, 125)
                : (hasClip
                    ? GlassViews.tintedPill(act, theme.success, 16, theme.isLight ? 24 : 30, 105)
                    : GlassViews.inputSurface(act, theme, 16)));
        card.setPadding(dp(12), dp(11), dp(12), dp(11));

        LinearLayout top = row();
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout info = col();
        LinearLayout tRow = row();
        tRow.setGravity(Gravity.CENTER_VERTICAL);
        tRow.addView(text(title, 13.5f, theme.textPrimary, true));
        if (hasClip && !isRecThis) {
            TextView badge = text("  •  Saved", 11f, theme.success, true);
            tRow.addView(badge);
        } else if (isRecThis) {
            int sec = (int) ((System.currentTimeMillis() - recStartMs) / 1000L);
            tRow.addView(text("  •  " + sec + "s / 30s", 11f, theme.danger, true));
        }
        info.addView(tRow);
        TextView p = text(prompt, 11.5f, theme.textSecondary, false);
        p.setMaxLines(2);
        p.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(p);
        top.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(top);
        spacer(card, 9);

        LinearLayout btns = row();
        if (isRecThis) {
            btns.addView(actionBtn(R.drawable.ic_pause, "Stop & Save", theme.success, () -> stopAndSaveRecording(false)),
                    weightLp(1.2f, 0, 4));
            btns.addView(actionBtn(R.drawable.ic_close, "Cancel", theme.danger, () -> {
                discardRecording();
                rebuild();
            }), weightLp(0.8f, 4, 0));
        } else {
            btns.addView(actionBtn(R.drawable.ic_mic, hasClip ? "Re-record" : "Record", theme.danger,
                    () -> tryStartRecording(slot)), weightLp(1.05f, 0, 3));
            if (hasClip) {
                btns.addView(actionBtn(R.drawable.ic_play, "Play", theme.accent, () ->
                        TtsHelper.previewClipFile(act, VoiceStudioStore.slotFile(act, slot))), weightLp(0.85f, 3, 3));
                btns.addView(actionBtn(R.drawable.ic_trash, "Del", theme.textMuted, () -> {
                    VoiceStudioStore.deleteSlot(act, slot);
                    rebuild();
                    cb.onUpdated();
                }), weightLp(0.75f, 3, 0));
            } else {
                btns.addView(actionBtn(R.drawable.ic_folder, "Import", theme.accentSecondary, () ->
                        cb.onRequestImportAudio(slot, () -> {
                            rebuild();
                            cb.onUpdated();
                        })), weightLp(0.95f, 3, 0));
            }
        }
        card.addView(btns);
        return card;
    }

    private void tryStartRecording(final String slot) {
        if (recorder != null) {
            stopAndSaveRecording(false);
        }
        if (!cb.hasMicPermission()) {
            cb.onRequestMicPermission(() -> startRecording(slot));
            return;
        }
        startRecording(slot);
    }

    private void startRecording(String slot) {
        try {
            File target = VoiceStudioStore.newRecordTarget(act, slot);
            MediaRecorder mr = (Build.VERSION.SDK_INT >= 31)
                    ? new MediaRecorder(act)
                    : new MediaRecorder();
            mr.setAudioSource(MediaRecorder.AudioSource.MIC);
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            mr.setAudioChannels(1);
            mr.setAudioSamplingRate(44100);
            mr.setAudioEncodingBitRate(48000); // Warm 48 kbps human voice quality
            mr.setMaxDuration(MAX_CLIP_MS);
            mr.setOutputFile(target.getAbsolutePath());
            mr.prepare();
            mr.start();

            recorder = mr;
            recordingSlot = slot;
            recordingFile = target;
            recStartMs = System.currentTimeMillis();
            handler.removeCallbacks(recTick);
            handler.postDelayed(recTick, 1000L);
            rebuild();
        } catch (Throwable e) {
            discardRecording();
            toast("Could not start microphone: " + e.getMessage());
        }
    }

    private void stopAndSaveRecording(boolean hitLimit) {
        handler.removeCallbacks(recTick);
        if (recorder == null) return;
        try { recorder.stop(); } catch (Throwable ignored) {}
        try { recorder.reset(); recorder.release(); } catch (Throwable ignored) {}
        boolean ok = recordingFile != null && recordingFile.exists() && recordingFile.length() > 100L;
        if (!ok && recordingFile != null) recordingFile.delete();
        recorder = null;
        recordingSlot = null;
        recordingFile = null;
        if (ok) {
            toast(hitLimit ? "Saved clip (30s max)" : "Voice clip saved!");
        }
        rebuild();
        cb.onUpdated();
    }

    private void discardRecording() {
        handler.removeCallbacks(recTick);
        if (recorder != null) {
            try { recorder.stop(); } catch (Throwable ignored) {}
            try { recorder.reset(); recorder.release(); } catch (Throwable ignored) {}
            recorder = null;
        }
        if (recordingFile != null && recordingFile.exists()) {
            try { recordingFile.delete(); } catch (Throwable ignored) {}
        }
        recordingSlot = null;
        recordingFile = null;
    }

    private void dismissClean() {
        discardRecording();
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
    }

    private LinearLayout actionBtn(int iconRes, String label, int color, Runnable onClick) {
        LinearLayout ll = row();
        ll.setGravity(Gravity.CENTER);
        ll.setBackground(GlassViews.tintedPill(act, color, 14, 42, 125));
        ll.setPadding(dp(8), dp(8), dp(8), dp(8));
        ll.addView(GlassViews.icon(act, iconRes, color, 15), marginRight(5));
        TextView tv = text(label, 11.5f, theme.textPrimary, true);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        ll.addView(tv);
        ll.setOnClickListener(v -> onClick.run());
        GlassViews.attachPressScale(ll);
        return ll;
    }

    private TextView sectionLabel(String s) {
        TextView tv = text(s, 10f, theme.textMuted, true);
        tv.setLetterSpacing(0.08f);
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
