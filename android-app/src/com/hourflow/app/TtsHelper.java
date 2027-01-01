package com.hourflow.app;

import android.app.NotificationManager;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.io.File;
import java.util.Calendar;
import java.util.Locale;
import java.util.UUID;

public class TtsHelper {
    private static TextToSpeech activeTts;
    private static MediaPlayer activePlayer;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static boolean shouldSkipForDnd(Context ctx, AppConfig cfg) {
        if (AppConfig.POLICY_ALWAYS.equals(cfg.silentPolicy)) return false;
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                int filter = nm.getCurrentInterruptionFilter();
                if (filter == NotificationManager.INTERRUPTION_FILTER_NONE
                        || filter == NotificationManager.INTERRUPTION_FILTER_ALARMS
                        || filter == NotificationManager.INTERRUPTION_FILTER_PRIORITY) {
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static boolean isRingerSilentOrVibrate(Context ctx) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return false;
            int mode = am.getRingerMode();
            return mode == AudioManager.RINGER_MODE_SILENT || mode == AudioManager.RINGER_MODE_VIBRATE;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static int soundResId(String soundId) {
        if ("marimba".equals(soundId)) return R.raw.chime_marimba;
        if ("bowl".equals(soundId)) return R.raw.chime_bowl;
        if ("ping".equals(soundId)) return R.raw.chime_ping;
        return R.raw.chime_crystal;
    }

    public static void playAlert(Context ctx, AppConfig cfg, String speechText, boolean forcePlay) {
        playAlert(ctx, cfg, speechText, System.currentTimeMillis(), forcePlay);
    }

    public static void playAlert(Context ctx, AppConfig cfg, String speechText, long timestampMs, boolean forcePlay) {
        final Context appCtx = ctx.getApplicationContext();
        boolean dnd = !forcePlay && shouldSkipForDnd(appCtx, cfg);
        if (dnd) return;

        boolean ringerMuted = !forcePlay && isRingerSilentOrVibrate(appCtx);
        boolean allowAudio = forcePlay
                || AppConfig.POLICY_ALWAYS.equals(cfg.silentPolicy)
                || !ringerMuted;

        if (cfg.vibrateEnabled) vibrate(appCtx);
        if (!allowAudio) return;

        final boolean useAlarmStream = AppConfig.POLICY_ALWAYS.equals(cfg.silentPolicy);
        final Runnable afterChime = () -> playVoiceForMode(appCtx, cfg, speechText, timestampMs, useAlarmStream, forcePlay);

        if (cfg.chimeEnabled) {
            playChimeWithDone(appCtx, cfg.chimeSound, useAlarmStream, afterChime);
        } else {
            afterChime.run();
        }
    }

    private static void playVoiceForMode(Context appCtx, AppConfig cfg, String speechText,
                                         long timestampMs, boolean useAlarmStream, boolean forcePlay) {
        boolean wantVoice = cfg.ttsEnabled || forcePlay;
        if (!wantVoice) return;

        String mode = cfg.voiceMode == null ? AppConfig.VOICE_MODE_TTS : cfg.voiceMode;

        // 1. Personal Hourly Clock Pack: exact clip for this hour
        if (AppConfig.VOICE_MODE_CLOCK_PACK.equals(mode)) {
            Calendar cal = Calendar.getInstance();
            cal.setTimeInMillis(timestampMs);
            int hr = cal.get(Calendar.HOUR_OF_DAY);
            if (VoiceStudioStore.hasHour(appCtx, hr)) {
                playClipFile(appCtx, VoiceStudioStore.fileForHour(appCtx, hr), useAlarmStream, null);
                return;
            }
            // Fallback to default phrase clip + natural spoken time
            if (VoiceStudioStore.hasPhrase(appCtx)) {
                final String naturalTime = VoiceStudioStore.naturalTimePhrase(timestampMs);
                playClipFile(appCtx, VoiceStudioStore.phraseFile(appCtx), useAlarmStream, () ->
                        MAIN.postDelayed(() -> speak(appCtx, naturalTime, cfg.ttsRate, cfg.ttsPitch, useAlarmStream), 220L));
                return;
            }
        }

        // 2. Shared Personal Clip + Natural Spoken Time
        if (AppConfig.VOICE_MODE_PHRASE_TIME.equals(mode) && VoiceStudioStore.hasPhrase(appCtx)) {
            final String naturalTime = VoiceStudioStore.naturalTimePhrase(timestampMs);
            playClipFile(appCtx, VoiceStudioStore.phraseFile(appCtx), useAlarmStream, () ->
                    MAIN.postDelayed(() -> speak(appCtx, naturalTime, cfg.ttsRate, cfg.ttsPitch, useAlarmStream), 220L));
            return;
        }

        // 3. Fallback / Standard System TTS
        if (speechText != null && !speechText.trim().isEmpty()) {
            speak(appCtx, speechText, cfg.ttsRate, cfg.ttsPitch, useAlarmStream);
        }
    }

    public static void previewChime(Context ctx, String soundId) {
        playChimeWithDone(ctx.getApplicationContext(), soundId, false, null);
    }

    public static void previewClipFile(Context ctx, File file) {
        playClipFile(ctx.getApplicationContext(), file, false, null);
    }

    private static void playChimeWithDone(Context ctx, String soundId, boolean useAlarmStream, final Runnable onDone) {
        try {
            stopActivePlayer();
            int resId = soundResId(soundId);
            Uri uri = Uri.parse("android.resource://" + ctx.getPackageName() + "/" + resId);
            MediaPlayer mp = new MediaPlayer();
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(useAlarmStream ? AudioAttributes.USAGE_ALARM : AudioAttributes.USAGE_NOTIFICATION_EVENT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            mp.setAudioAttributes(attrs);
            mp.setDataSource(ctx, uri);
            mp.setOnPreparedListener(MediaPlayer::start);
            mp.setOnCompletionListener(player -> {
                releasePlayer(player);
                if (onDone != null) MAIN.postDelayed(onDone, 120L);
            });
            mp.setOnErrorListener((player, what, extra) -> {
                releasePlayer(player);
                if (onDone != null) MAIN.post(onDone);
                return true;
            });
            activePlayer = mp;
            mp.prepareAsync();
        } catch (Throwable ignored) {
            if (onDone != null) MAIN.post(onDone);
        }
    }

    public static void playClipFile(Context ctx, File file, boolean useAlarmStream, final Runnable onDone) {
        if (file == null || !file.exists()) {
            if (onDone != null) MAIN.post(onDone);
            return;
        }
        PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        final PowerManager.WakeLock wl = pm != null
                ? pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "hourflow:voiceclip")
                : null;
        if (wl != null) {
            try { wl.acquire(35_000L); } catch (Throwable ignored) {}
        }
        try {
            stopActivePlayer();
            MediaPlayer mp = new MediaPlayer();
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(useAlarmStream ? AudioAttributes.USAGE_ALARM : AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build();
            mp.setAudioAttributes(attrs);
            mp.setDataSource(file.getAbsolutePath());
            mp.setOnPreparedListener(MediaPlayer::start);
            mp.setOnCompletionListener(player -> {
                releasePlayer(player);
                releaseWake(wl);
                if (onDone != null) MAIN.post(onDone);
            });
            mp.setOnErrorListener((player, what, extra) -> {
                releasePlayer(player);
                releaseWake(wl);
                if (onDone != null) MAIN.post(onDone);
                return true;
            });
            activePlayer = mp;
            mp.prepareAsync();
        } catch (Throwable ignored) {
            releaseWake(wl);
            if (onDone != null) MAIN.post(onDone);
        }
    }

    private static void stopActivePlayer() {
        if (activePlayer != null) {
            try { activePlayer.stop(); activePlayer.release(); } catch (Throwable ignored) {}
            activePlayer = null;
        }
    }

    private static void releasePlayer(MediaPlayer player) {
        try { player.release(); } catch (Throwable ignored) {}
        if (activePlayer == player) activePlayer = null;
    }

    public static void speak(Context ctx, String text, float rate, float pitch, boolean useAlarmStream) {
        PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        final PowerManager.WakeLock wl = pm != null
                ? pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "hourflow:tts")
                : null;
        if (wl != null) {
            try { wl.acquire(12_000L); } catch (Throwable ignored) {}
        }

        MAIN.post(() -> {
            try {
                if (activeTts != null) {
                    try { activeTts.stop(); activeTts.shutdown(); } catch (Exception ignored) {}
                    activeTts = null;
                }
                activeTts = new TextToSpeech(ctx, status -> {
                    if (status != TextToSpeech.SUCCESS || activeTts == null) {
                        releaseWake(wl);
                        return;
                    }
                    try {
                        activeTts.setLanguage(Locale.getDefault());
                        activeTts.setSpeechRate(Math.max(0.6f, Math.min(1.6f, rate)));
                        activeTts.setPitch(Math.max(0.7f, Math.min(1.4f, pitch)));
                        AudioAttributes attrs = new AudioAttributes.Builder()
                                .setUsage(useAlarmStream ? AudioAttributes.USAGE_ALARM : AudioAttributes.USAGE_ASSISTANT)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build();
                        activeTts.setAudioAttributes(attrs);
                        final String uttId = UUID.randomUUID().toString();
                        activeTts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                            @Override public void onStart(String id) {}
                            @Override public void onDone(String id) { cleanupTts(wl); }
                            @Override public void onError(String id) { cleanupTts(wl); }
                        });
                        activeTts.speak(text, TextToSpeech.QUEUE_FLUSH, null, uttId);
                        MAIN.postDelayed(() -> cleanupTts(wl), 11_000L);
                    } catch (Throwable e) {
                        cleanupTts(wl);
                    }
                });
            } catch (Throwable e) {
                releaseWake(wl);
            }
        });
    }

    private static void cleanupTts(PowerManager.WakeLock wl) {
        MAIN.post(() -> {
            if (activeTts != null) {
                try { activeTts.stop(); activeTts.shutdown(); } catch (Exception ignored) {}
                activeTts = null;
            }
            releaseWake(wl);
        });
    }

    private static void releaseWake(PowerManager.WakeLock wl) {
        if (wl != null && wl.isHeld()) {
            try { wl.release(); } catch (Exception ignored) {}
        }
    }

    public static void vibrate(Context ctx) {
        try {
            Vibrator v = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator()) {
                long[] pattern = new long[] {0, 110, 80, 160};
                if (Build.VERSION.SDK_INT >= 26) {
                    v.vibrate(VibrationEffect.createWaveform(pattern, -1));
                } else {
                    v.vibrate(pattern, -1);
                }
            }
        } catch (Throwable ignored) {}
    }
}
